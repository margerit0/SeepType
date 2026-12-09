// SPDX-License-Identifier: GPL-3.0-or-later
use sha2::{Digest, Sha256};
use std::{collections::HashMap, fs, ops::Range, path::Path};
use study_core::Result;

const MAGIC: &[u8] = b"STUDYHAN";
const VERSION: u32 = 1;
const INVALID: &str = "invalid-chinese-index";

#[derive(Clone, Copy, PartialEq, Eq)]
pub(crate) enum Scheme {
    Full,
    Natural,
    Flypy,
}

impl Scheme {
    pub(crate) fn from_id(id: &str) -> Result<Self> {
        match id {
            "study" => Ok(Self::Full),
            "study_double_pinyin" => Ok(Self::Natural),
            "study_flypy" => Ok(Self::Flypy),
            _ => Err("unsupported-chinese-schema".into()),
        }
    }
}

#[derive(Clone, Copy, Debug, Ord, PartialOrd, Eq, PartialEq)]
pub(crate) enum Match {
    Exact,
    Alias,
    Initial,
    Completion,
}

#[derive(Clone, Copy)]
pub(crate) struct Spelling {
    pub syllable: u16,
    pub quality: Match,
}

pub(crate) struct Spellings {
    pub codes: HashMap<String, Vec<Spelling>>,
    pub max_code: usize,
}

pub(crate) struct Node {
    syllable: u16,
    children: Range<usize>,
    pub entries: Range<usize>,
}

pub(crate) struct Entry {
    pub word: String,
    pub english: String,
    pub weight: u32,
}

/// Read-only Chinese resources shared across sessions.
pub struct ChineseIndex {
    spelling: [Spellings; 3],
    pub(crate) syllables: Vec<String>,
    pub(crate) nodes: Vec<Node>,
    pub(crate) entries: Vec<Entry>,
}

impl ChineseIndex {
    pub fn open(path: impl AsRef<Path>) -> Result<Self> {
        let bytes =
            fs::read(path).map_err(|error| format!("open-chinese-index: {:?}", error.kind()))?;
        Self::from_bytes(&bytes)
    }

    pub fn from_bytes(bytes: &[u8]) -> Result<Self> {
        let mut reader = Reader(bytes);
        if reader.take(MAGIC.len())? != MAGIC || reader.u32()? != VERSION {
            return Err("unsupported-chinese-index".into());
        }
        let digest = reader.take(32)?;
        if Sha256::digest(reader.0)[..] != *digest {
            return Err("chinese-index-checksum".into());
        }
        reader.index()
    }

    pub(crate) fn spellings(&self, scheme: Scheme) -> &Spellings {
        &self.spelling[scheme as usize]
    }

    pub(crate) fn child(&self, node: usize, syllable: u16) -> Option<usize> {
        let children = &self.nodes[node].children;
        self.nodes[children.clone()]
            .binary_search_by_key(&syllable, |child| child.syllable)
            .ok()
            .map(|offset| children.start + offset)
    }
}

struct Reader<'a>(&'a [u8]);

impl<'a> Reader<'a> {
    fn take(&mut self, length: usize) -> Result<&'a [u8]> {
        let (head, rest) = self.0.split_at_checked(length).ok_or(INVALID)?;
        self.0 = rest;
        Ok(head)
    }

    fn u16(&mut self) -> Result<u16> {
        Ok(u16::from_le_bytes(self.take(2)?.try_into().unwrap()))
    }

    fn u32(&mut self) -> Result<u32> {
        Ok(u32::from_le_bytes(self.take(4)?.try_into().unwrap()))
    }

    fn count(&mut self, min_bytes: usize) -> Result<usize> {
        let count = self.u32()? as usize;
        if count > self.0.len() / min_bytes {
            return Err(INVALID.into());
        }
        Ok(count)
    }

    fn text(&mut self) -> Result<&'a str> {
        let length = usize::from(self.u16()?);
        let text = std::str::from_utf8(self.take(length)?).map_err(|_| INVALID)?;
        if text.chars().any(|c| c.is_control()) {
            return Err(INVALID.into());
        }
        Ok(text)
    }

    fn code(&mut self) -> Result<&'a str> {
        let code = self.text()?;
        if !(1..=16).contains(&code.len()) || !code.bytes().all(|c| c.is_ascii_lowercase()) {
            return Err(INVALID.into());
        }
        Ok(code)
    }

    fn spellings(&mut self, syllable_count: u16) -> Result<Spellings> {
        let count = self.count(6)?;
        let mut codes = HashMap::<String, Vec<Spelling>>::new();
        let mut previous = ("", 0);
        let mut max_code = 0;
        for _ in 0..count {
            let code = self.code()?;
            let syllable = self.u16()?;
            let quality = match self.take(1)?[0] {
                0 => Match::Exact,
                1 => Match::Alias,
                2 => Match::Initial,
                3 => Match::Completion,
                _ => return Err(INVALID.into()),
            };
            if syllable >= syllable_count || (code, syllable) <= previous {
                return Err(INVALID.into());
            }
            if code != previous.0 {
                codes.insert(code.to_owned(), Vec::new());
            }
            codes
                .get_mut(code)
                .unwrap()
                .push(Spelling { syllable, quality });
            previous = (code, syllable);
            max_code = max_code.max(code.len());
        }
        if max_code == 0 {
            return Err(INVALID.into());
        }
        Ok(Spellings { codes, max_code })
    }

    fn index(&mut self) -> Result<ChineseIndex> {
        let syllable_count = self.u16()?;
        let node_count = self.count(18)?;
        let entry_count = self.count(9)?;
        if syllable_count == 0 || node_count < 2 || entry_count == 0 {
            return Err(INVALID.into());
        }
        let mut syllables = Vec::with_capacity(usize::from(syllable_count));
        let mut previous = "";
        for _ in 0..syllable_count {
            let code = self.code()?;
            if code <= previous {
                return Err(INVALID.into());
            }
            syllables.push(code.to_owned());
            previous = code;
        }
        let spelling = [
            self.spellings(syllable_count)?,
            self.spellings(syllable_count)?,
            self.spellings(syllable_count)?,
        ];
        let nodes = self.nodes(node_count, entry_count, syllable_count)?;
        let mut entries = Vec::with_capacity(entry_count);
        for _ in 0..entry_count {
            let weight = self.u32()?;
            let word = self.text()?;
            let english = self.text()?;
            if weight == 0 || word.is_empty() {
                return Err(INVALID.into());
            }
            entries.push(Entry {
                word: word.into(),
                english: english.into(),
                weight,
            });
        }
        if !self.0.is_empty() {
            return Err(INVALID.into());
        }
        Ok(ChineseIndex {
            spelling,
            syllables,
            nodes,
            entries,
        })
    }

    fn nodes(
        &mut self,
        node_count: usize,
        entry_count: usize,
        syllables: u16,
    ) -> Result<Vec<Node>> {
        let mut nodes: Vec<Node> = Vec::with_capacity(node_count);
        let mut next_child = 1;
        let mut next_entry = 0;
        for index in 0..node_count {
            let syllable = self.u16()?;
            let child_start = self.u32()? as usize;
            let children = self.u32()? as usize;
            let entry_start = self.u32()? as usize;
            let entries = self.u32()? as usize;
            if index >= next_child
                || child_start != next_child
                || children > node_count - next_child
                || entry_start != next_entry
                || entries > entry_count - next_entry
                || syllable >= syllables
                || (index == 0 && entries != 0)
                || (children == 0 && entries == 0)
            {
                return Err(INVALID.into());
            }
            next_child += children;
            next_entry += entries;
            nodes.push(Node {
                syllable,
                children: child_start..next_child,
                entries: entry_start..next_entry,
            });
        }
        if next_child != node_count
            || next_entry != entry_count
            || nodes.iter().any(|node| {
                !nodes[node.children.clone()]
                    .windows(2)
                    .all(|pair| pair[0].syllable < pair[1].syllable)
            })
        {
            return Err(INVALID.into());
        }
        Ok(nodes)
    }
}
