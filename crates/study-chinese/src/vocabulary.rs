// SPDX-License-Identifier: GPL-3.0-or-later
use crate::index::{ChineseIndex, Entry};
use std::collections::HashMap;
use study_userdb::Library;

#[derive(Clone, Copy, Eq, Ord, PartialEq, PartialOrd)]
pub(crate) enum EntryId {
    Base(usize),
    User(usize),
}

#[derive(Clone, Copy)]
pub(crate) struct Branch {
    base: Option<usize>,
    user: Option<usize>,
}

#[derive(Default)]
struct UserNode {
    children: HashMap<u16, usize>,
    entries: Vec<usize>,
}

#[derive(Default)]
pub(crate) struct UserWords {
    nodes: Vec<UserNode>,
    entries: Vec<(Entry, i32)>,
    boosts: HashMap<usize, i32>,
}

impl UserWords {
    pub(crate) fn build(base: &ChineseIndex, library: &Library) -> Self {
        let mut words = Self {
            nodes: vec![UserNode::default()],
            ..Self::default()
        };
        for record in library.entries.iter().filter(|entry| entry.commits >= 0) {
            let Some(syllables) = record
                .key
                .reading
                .split(' ')
                .map(|syllable| {
                    base.syllables
                        .binary_search_by(|text| text.as_str().cmp(syllable))
                        .ok()
                        .map(|index| index as u16)
                })
                .collect::<Option<Vec<_>>>()
            else {
                // Preserve unfamiliar legacy codes in the database and TSV.
                continue;
            };
            let score = (library.personalization_score(&record.key) * 44.0).round() as i32;
            if let Some(entry) = base_entry(base, syllables.iter().copied(), &record.key.word) {
                if score > 0 {
                    words.boosts.insert(entry, score);
                }
                continue;
            }
            let mut node = 0;
            for syllable in syllables {
                let next = words.nodes.len();
                let child = *words.nodes[node].children.entry(syllable).or_insert(next);
                if child == next {
                    words.nodes.push(UserNode::default());
                }
                node = child;
            }
            words.nodes[node].entries.push(words.entries.len());
            words.entries.push((
                Entry {
                    word: record.key.word.clone(),
                    english: String::new(),
                    weight: 10_000,
                },
                score,
            ));
        }
        words
    }

    pub(crate) fn active(&self) -> bool {
        !self.entries.is_empty() || !self.boosts.is_empty()
    }
}

pub(crate) fn base_entry(
    base: &ChineseIndex,
    syllables: impl Iterator<Item = u16>,
    text: &str,
) -> Option<usize> {
    let node = syllables
        .into_iter()
        .try_fold(0, |node, syllable| base.child(node, syllable))?;
    base.nodes[node]
        .entries
        .clone()
        .find(|&entry| base.entries[entry].word == text)
}

pub(crate) struct Vocabulary<'a> {
    pub base: &'a ChineseIndex,
    pub user: &'a UserWords,
}

impl Vocabulary<'_> {
    pub(crate) fn root(&self) -> Branch {
        Branch {
            base: Some(0),
            user: (!self.user.nodes.is_empty()).then_some(0),
        }
    }

    pub(crate) fn child(&self, parent: Branch, syllable: u16) -> Option<Branch> {
        let base = parent.base.and_then(|node| self.base.child(node, syllable));
        let user = parent
            .user
            .and_then(|node| self.user.nodes[node].children.get(&syllable).copied());
        (base.is_some() || user.is_some()).then_some(Branch { base, user })
    }

    pub(crate) fn entries(&self, branch: Branch) -> impl Iterator<Item = EntryId> + '_ {
        let base = branch
            .base
            .into_iter()
            .flat_map(|node| self.base.nodes[node].entries.clone())
            .map(EntryId::Base);
        let user = branch
            .user
            .into_iter()
            .flat_map(|node| &self.user.nodes[node].entries)
            .copied()
            .map(EntryId::User);
        base.chain(user)
    }

    pub(crate) fn entry(&self, id: EntryId) -> (&Entry, i32) {
        match id {
            EntryId::Base(index) => (
                &self.base.entries[index],
                self.user.boosts.get(&index).copied().unwrap_or(0),
            ),
            EntryId::User(index) => {
                let (entry, score) = &self.user.entries[index];
                (entry, *score)
            }
        }
    }
}
