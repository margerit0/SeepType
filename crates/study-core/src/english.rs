// SPDX-License-Identifier: GPL-3.0-or-later
use crate::Result;

#[derive(Default)]
pub struct EnglishLexicon(Vec<Entry>);

struct Entry {
    key: String,
    rank: u16,
    display: Option<String>,
}

impl EnglishLexicon {
    pub fn from_index(index: &str) -> Result<Self> {
        let mut entries = Vec::new();
        let mut previous = "";
        for row in index.lines() {
            let (key, tail) = row.split_once('\t').ok_or("invalid-english-index")?;
            if key <= previous || !key.bytes().all(|c| c.is_ascii_lowercase() || c == b'\'') {
                return Err("invalid-english-index".into());
            }
            let (rank, display) = match tail.split_once('\t') {
                Some((rank, display)) => (rank, Some(display)),
                None => (tail, None),
            };
            if let Some(display) = display {
                let letters = display.bytes().filter(u8::is_ascii_alphabetic)
                    .map(|c| c.to_ascii_lowercase());
                if !display.bytes().all(|c| c.is_ascii_alphabetic() || matches!(c, b' ' | b'.' | b'-'))
                    || !letters.eq(key.bytes()) {
                    return Err("invalid-english-index".into());
                }
            }
            entries.push(Entry {
                key: key.to_string(),
                rank: rank.parse().map_err(|_| "invalid-english-index")?,
                display: display.map(str::to_string),
            });
            previous = key;
        }
        Ok(Self(entries))
    }

    pub(crate) fn exact_candidate(&self, raw: &str, lower: &str, include_words: bool) -> Option<String> {
        let index = self.0.binary_search_by(|entry| entry.key.as_str().cmp(lower)).ok()?;
        let entry = &self.0[index];
        if !include_words && entry.display.is_none() { return None; }
        Some(entry.display.as_deref().unwrap_or(raw).to_string())
    }

    pub(crate) fn complete(&self, raw: &str, lower: &str, include_words: bool) -> Vec<String> {
        let start = self.0.partition_point(|entry| entry.key.as_str() < lower);
        let mut matches: Vec<_> = self.0[start..].iter()
            .take_while(|entry| entry.key.starts_with(lower))
            .filter(|entry| {
                if entry.key == lower {
                    // Ordinary suggestions already include the raw spelling.
                    entry.display.as_deref().is_some_and(|display| !include_words || display != raw)
                } else {
                    if entry.display.is_some() { lower.len() >= 3 } else { include_words }
                }
            })
            .collect();
        matches.sort_unstable_by(|a, b| {
            (a.key.as_str() != lower, a.rank, &a.key).cmp(&(b.key.as_str() != lower, b.rank, &b.key))
        });
        let uppercase = raw.bytes().filter(u8::is_ascii_alphabetic).count() > 1
            && !raw.bytes().any(|c| c.is_ascii_lowercase());
        matches.into_iter().take(3).map(|entry| {
            if let Some(display) = &entry.display {
                return display.clone();
            }
            let suffix = &entry.key[lower.len()..];
            if uppercase { raw.to_string() + &suffix.to_ascii_uppercase() } else { raw.to_string() + suffix }
        }).collect()
    }
}
