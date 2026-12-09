// SPDX-License-Identifier: GPL-3.0-or-later
//! Platform-independent Chinese input for the StudyIME session protocol.

mod decode;
mod index;
mod vocabulary;

pub use index::ChineseIndex;

use decode::{decode, Decoded};
use index::Scheme;
use std::{path::Path, sync::Arc};
use study_core::{
    Candidate, Config, Context, Engine, Inspection, Result, BACKSPACE, RETURN, SPACE,
};
use study_userdb::{Key, Stage, UserStore};
use vocabulary::UserWords;

const PAGE_SIZE: usize = 9;
const MAX_INPUT_BYTES: usize = 128;
const HOME: u32 = 0xff50;
const LEFT: u32 = 0xff51;
const RIGHT: u32 = 0xff53;
const PAGE_UP: u32 = 0xff55;
const PAGE_DOWN: u32 = 0xff56;
const END: u32 = 0xff57;
const ESCAPE: u32 = 0xff1b;
const DELETE: u32 = 0xffff;

pub struct ChineseEngine {
    index: Arc<ChineseIndex>,
    schema: Scheme,
    config: Config,
    user: Option<UserStore>,
    user_words: UserWords,
    input: String,
    caret: usize,
    confirmed: Vec<Decoded>,
    just_selected: bool,
    candidates: Vec<Decoded>,
    page: usize,
    highlight: usize,
    commit: Option<String>,
}

impl ChineseEngine {
    pub fn new(index: Arc<ChineseIndex>) -> Self {
        Self {
            index,
            schema: Scheme::Full,
            config: Config::default(),
            user: None,
            user_words: UserWords::default(),
            input: String::new(),
            caret: 0,
            confirmed: Vec::new(),
            just_selected: false,
            candidates: Vec::new(),
            page: 0,
            highlight: 0,
            commit: None,
        }
    }

    pub fn with_user_store(index: Arc<ChineseIndex>, store: UserStore) -> Self {
        let user_words = UserWords::build(&index, store.library());
        Self {
            user: Some(store),
            user_words,
            ..Self::new(index)
        }
    }

    pub fn export_word_frequency(&self, path: &Path) -> Result<i32> {
        self.user
            .as_ref()
            .ok_or("user-dictionary-unavailable")?
            .export_tsv(path)
            .map_err(|error| error.to_string())
    }

    pub fn import_word_frequency(&mut self, path: &Path) -> Result<i32> {
        let store = self.user.as_mut().ok_or("user-dictionary-unavailable")?;
        let observed = store.import_tsv(path);
        if observed.is_ok()
            || observed
                .as_ref()
                .is_err_and(|error| error.stage == Stage::SyncActive)
        {
            // Existing candidate snapshots stay valid until the next edit.
            self.user_words = UserWords::build(&self.index, store.library());
        }
        observed.map_err(|error| error.to_string())
    }

    fn confirmed_end(&self) -> usize {
        self.confirmed.last().map_or(0, |d| d.end)
    }

    fn confirmed_text(&self) -> String {
        self.confirmed.iter().map(|d| d.text.as_str()).collect()
    }

    fn refresh(&mut self) {
        self.candidates = decode(
            &self.index,
            &self.user_words,
            self.schema,
            &self.input,
            self.confirmed_end(),
        );
        self.page = 0;
        self.highlight = 0;
    }

    fn require_commit_slot(&self) -> Result<()> {
        if self.commit.is_some() {
            return Err("unclaimed-chinese-commit".into());
        }
        Ok(())
    }

    fn emit(&mut self, text: String) {
        self.reset();
        self.commit = Some(text);
    }

    fn reset(&mut self) {
        self.input.clear();
        self.caret = 0;
        self.confirmed.clear();
        self.just_selected = false;
        self.candidates.clear();
        self.page = 0;
        self.highlight = 0;
    }

    fn finish(&mut self) -> Result<()> {
        if self.input.is_empty() {
            return Ok(());
        }
        self.require_commit_slot()?;
        let mut text = self.confirmed_text();
        let mut start = self.confirmed_end();
        if let Some(candidate) = self.candidate(self.highlight) {
            text.push_str(&candidate.text);
            start = candidate.end;
            while start < self.input.len() {
                let next = decode(
                    &self.index,
                    &self.user_words,
                    self.schema,
                    &self.input,
                    start,
                );
                let Some(candidate) = next.first() else { break };
                text.push_str(&candidate.text);
                start = candidate.end;
            }
        }
        text.push_str(&self.input[start..]);
        self.emit(text);
        Ok(())
    }

    fn previous_key(&self) -> usize {
        self.input[..self.caret]
            .char_indices()
            .next_back()
            .map_or(0, |(pos, _)| pos)
    }

    fn next_key(&self) -> usize {
        self.caret
            + self.input[self.caret..]
                .chars()
                .next()
                .map_or(0, char::len_utf8)
    }

    fn erase(&mut self, backwards: bool) {
        let start = if backwards {
            self.previous_key()
        } else {
            self.caret
        };
        let end = if backwards {
            self.caret
        } else {
            self.next_key()
        };
        if backwards && self.just_selected {
            self.confirmed.pop();
        } else if start != end {
            self.confirmed.retain(|d| d.end <= start);
            self.input.replace_range(start..end, "");
            self.caret = start;
        }
        self.just_selected = false;
        self.refresh();
    }

    fn page_start(&self) -> usize {
        self.page * PAGE_SIZE
    }

    fn candidate(&self, index: usize) -> Option<&Decoded> {
        if index >= PAGE_SIZE {
            return None;
        }
        self.candidates.get(self.page_start() + index)
    }

    fn english_reason(&self, candidate: &Decoded) -> &'static str {
        if !self.config.english() {
            "disabled"
        } else if candidate.start() != 0
            || candidate.end != self.input.len()
            || self.caret != self.input.len()
        {
            "partial-composition"
        } else if candidate.english(&self.index).is_empty() {
            "no-definition"
        } else {
            "ready"
        }
    }

    fn learn_selection(&mut self, index: usize, text: &str) -> Result<()> {
        if !self.config.learning() || self.user.is_none() {
            return Ok(());
        }
        let parts = || self.confirmed.iter().chain(self.candidate(index));
        let reading = parts()
            .map(|candidate| candidate.reading.as_str())
            .collect::<Vec<_>>()
            .join(" ");
        let whole = Key {
            word: text.into(),
            reading,
        };
        let mut keys = parts()
            .filter(|candidate| candidate.reading.contains(' '))
            .map(|candidate| Key {
                word: candidate.text.clone(),
                reading: candidate.reading.clone(),
            })
            .collect::<Vec<_>>();
        keys.push(whole);
        keys.sort();
        keys.dedup();
        let store = self.user.as_mut().unwrap();
        if let Err(error) = store.learn_batch(keys) {
            if error.stage != Stage::SyncActive {
                return Err(error.to_string());
            }
        }
        self.user_words = UserWords::build(&self.index, store.library());
        Ok(())
    }
}

impl Engine for ChineseEngine {
    fn read(&mut self) -> Result<Context> {
        let mut preedit = self.confirmed_text();
        let start = self.confirmed_end();
        let preedit_cursor = if let Some(candidate) = self.candidates.first() {
            candidate.append_preedit(&self.index, &self.input, self.caret, &mut preedit)
        } else {
            let cursor = preedit.len() + self.caret - start;
            preedit.push_str(&self.input[start..]);
            cursor
        };
        let first = self.page_start();
        let last = (first + PAGE_SIZE).min(self.candidates.len());
        Ok(Context {
            input: self.input.clone(),
            preedit,
            caret: self.caret,
            preedit_cursor,
            page: self.page,
            page_size: PAGE_SIZE,
            highlighted: self.highlight,
            last_page: last == self.candidates.len(),
            candidates: self.candidates[first..last]
                .iter()
                .map(|d| Candidate {
                    chinese: d.text.clone(),
                    english: if self.config.english() {
                        d.english(&self.index).into()
                    } else {
                        String::new()
                    },
                })
                .collect(),
        })
    }

    fn key(&mut self, code: u32, modifiers: u32) -> Result<bool> {
        if code > 0x10ffff || modifiers > 0xffff {
            return Err("invalid-key".into());
        }
        if self.config.ascii() || modifiers != 0 {
            return Ok(false);
        }
        match code {
            BACKSPACE | DELETE if !self.input.is_empty() => self.erase(code == BACKSPACE),
            ESCAPE if !self.input.is_empty() => self.reset(),
            HOME if !self.input.is_empty() => self.caret(0)?,
            END if !self.input.is_empty() => self.caret(self.input.len())?,
            LEFT if !self.input.is_empty() => self.caret(self.previous_key())?,
            RIGHT if !self.input.is_empty() => self.caret(self.next_key())?,
            PAGE_UP | PAGE_DOWN => return self.page(code == PAGE_UP),
            SPACE | RETURN if !self.input.is_empty() => {
                self.require_commit_slot()?;
                self.emit(self.input.clone());
            }
            _ => {
                let Some(key) = char::from_u32(code) else {
                    return Ok(false);
                };
                if key.is_ascii_lowercase() || key == 'ü' || (key == '\'' && self.caret > 0) {
                    if self.input.len() + key.len_utf8() > MAX_INPUT_BYTES {
                        self.finish()?;
                        if key == '\'' {
                            return Ok(false);
                        }
                    }
                    self.input.insert(self.caret, key);
                    self.caret += key.len_utf8();
                    self.just_selected = false;
                    self.refresh();
                } else {
                    if !key.is_control() && code < 0xff00 {
                        self.finish()?;
                    }
                    return Ok(false);
                }
            }
        }
        Ok(true)
    }

    fn clear(&mut self) -> Result<()> {
        self.reset();
        Ok(())
    }

    fn select(&mut self, index: usize) -> Result<bool> {
        let Some(candidate) = self.candidate(index) else {
            return Ok(false);
        };
        if candidate.end == self.input.len() {
            self.require_commit_slot()?;
            let mut text = self.confirmed_text();
            text.push_str(&candidate.text);
            self.learn_selection(index, &text)?;
            self.emit(text);
        } else {
            let index = self.page_start() + index;
            let candidate = self.candidates.swap_remove(index);
            self.caret = self.caret.max(candidate.end);
            self.confirmed.push(candidate);
            self.just_selected = true;
            self.refresh();
        }
        Ok(true)
    }

    fn page(&mut self, backwards: bool) -> Result<bool> {
        if backwards && self.page > 0 {
            self.page -= 1;
        } else if !backwards && self.page_start() + PAGE_SIZE < self.candidates.len() {
            self.page += 1;
        } else {
            return Ok(false);
        }
        self.highlight = 0;
        Ok(true)
    }

    fn caret(&mut self, position: usize) -> Result<()> {
        if !self.input.is_char_boundary(position) {
            return Err("invalid-caret".into());
        }
        if position != self.caret {
            let start = self.confirmed_end();
            self.caret = position;
            self.just_selected = false;
            if position < start {
                self.confirmed.retain(|d| d.end <= position);
                self.refresh();
            }
        }
        Ok(())
    }

    fn schema(&mut self, schema: &str) -> Result<()> {
        let schema = Scheme::from_id(schema)?;
        if !self.input.is_empty() && schema != self.schema {
            return Err("schema-change-requires-empty-composition".into());
        }
        self.schema = schema;
        Ok(())
    }

    fn configure(&mut self, config: &Config) -> Result<()> {
        if !self.input.is_empty() && self.config.ascii() != config.ascii() {
            return Err("mode-change-requires-empty-composition".into());
        }
        self.config = config.clone();
        Ok(())
    }

    fn inspect(&mut self, index: usize) -> Result<Inspection> {
        let candidate = self
            .candidate(index)
            .ok_or("chinese-candidate-unavailable")?;
        let inspection = Inspection {
            chinese: candidate.text.clone(),
            english: if self.config.english() {
                candidate.english(&self.index).into()
            } else {
                String::new()
            },
            reason: self.english_reason(candidate).into(),
            reading: candidate.reading.clone(),
        };
        self.highlight = index;
        Ok(inspection)
    }

    fn commit_english(&mut self) -> Result<bool> {
        let Some(candidate) = self.candidate(self.highlight) else {
            return Ok(false);
        };
        if self.english_reason(candidate) != "ready" {
            return Ok(false);
        }
        self.require_commit_slot()?;
        self.emit(candidate.english(&self.index).into());
        Ok(true)
    }

    fn forget(&mut self, index: usize) -> Result<bool> {
        let Some(candidate) = self.candidate(index) else {
            return Ok(false);
        };
        let key = Key {
            word: candidate.text.clone(),
            reading: candidate.reading.clone(),
        };
        let Some(store) = self.user.as_mut() else {
            return Ok(false);
        };
        let changed = match store.forget(&key) {
            Ok(changed) => changed,
            Err(error) if error.stage == Stage::SyncActive => true,
            Err(error) => return Err(error.to_string()),
        };
        if changed {
            self.user_words = UserWords::build(&self.index, store.library());
            self.refresh();
        }
        Ok(changed)
    }

    fn finish_composition(&mut self) -> Result<bool> {
        if self.input.is_empty() {
            return Ok(false);
        }
        self.finish()?;
        Ok(true)
    }

    fn take_commit(&mut self) -> Result<Option<String>> {
        Ok(self.commit.take())
    }
}
