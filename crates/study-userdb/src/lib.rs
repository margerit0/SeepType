// SPDX-License-Identifier: GPL-3.0-or-later
//! Device-local learning data and one-time migration from Android Rime.

mod leveldb;
mod storage;
mod tsv;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::BTreeMap;
use std::fmt;
use std::io;
use std::path::Path;

pub use storage::{UserStore, LEGACY_DB_NAME};

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Stage {
    Lock,
    ReadLegacy,
    OpenActive,
    WritePending,
    VerifyPending,
    Activate,
    SyncActive,
    Learn,
    Transfer,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Failure {
    Io(io::ErrorKind),
    Invalid(&'static str),
    UnsupportedCompression,
    SourceChanged,
    Busy,
    ClockExhausted,
}

impl From<io::Error> for Failure {
    fn from(error: io::Error) -> Self {
        Self::Io(error.kind())
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Error {
    pub stage: Stage,
    pub failure: Failure,
}

impl fmt::Display for Error {
    fn fmt(&self, out: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(out, "{:?}: {:?}", self.stage, self.failure)
    }
}

impl std::error::Error for Error {}

pub type Result<T> = std::result::Result<T, Error>;

fn invalid(reason: &'static str) -> Failure {
    Failure::Invalid(reason)
}

fn at(stage: Stage, failure: impl Into<Failure>) -> Error {
    Error {
        stage,
        failure: failure.into(),
    }
}

fn sha256(bytes: &[u8]) -> [u8; 32] {
    Sha256::digest(bytes).into()
}

#[derive(Clone, Debug, Deserialize, Eq, Ord, PartialEq, PartialOrd, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Key {
    pub reading: String,
    pub word: String,
}

impl Key {
    fn valid(&self) -> bool {
        !self.word.is_empty()
            && !self.word.chars().any(|ch| ch.is_ascii_control())
            && self.reading.split(' ').all(|syllable| {
                !syllable.is_empty() && syllable.bytes().all(|byte| byte.is_ascii_lowercase())
            })
    }
}

#[derive(Clone, Debug, Deserialize, PartialEq, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Entry {
    pub key: Key,
    pub commits: i32,
    pub weight: f64,
    pub tick: u64,
}

impl Entry {
    fn decayed_weight(&self, tick: u64) -> f64 {
        let age = tick.saturating_sub(self.tick);
        self.weight * (-(age as f64) / 200.0).exp()
    }
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Library {
    pub tick: u64,
    pub entries: Vec<Entry>,
    /// Metadata retained from the original DB, including its original /tick.
    pub legacy_metadata: BTreeMap<String, String>,
    pub legacy_empty_key_tick: Option<String>,
}

impl Library {
    pub fn entry(&self, key: &Key) -> Option<&Entry> {
        self.index(key).ok().map(|index| &self.entries[index])
    }

    /// The history component of ranking. This is intentionally independent of
    /// dictionary weights and can be evaluated before the decoder is wired up.
    pub fn personalization_score(&self, key: &Key) -> f64 {
        self.entry(key)
            .filter(|entry| entry.commits >= 0)
            .map_or(0.0, |entry| {
                f64::from(entry.commits).ln_1p() + entry.decayed_weight(self.tick).max(0.0).ln_1p()
            })
    }

    fn index(&self, key: &Key) -> std::result::Result<usize, usize> {
        self.entries.binary_search_by(|entry| entry.key.cmp(key))
    }

    fn validate(&self) -> std::result::Result<(), Failure> {
        if self
            .entries
            .iter()
            .any(|entry| !entry.key.valid() || !entry.weight.is_finite() || entry.weight > 10_000.0)
            || self
                .entries
                .windows(2)
                .any(|pair| pair[0].key >= pair[1].key)
        {
            return Err(invalid("invalid-library-entry"));
        }
        Ok(())
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct LegacySnapshot {
    pub sha256: [u8; 32],
    pub library: Library,
}

/// Caller supplies a quiescent legacy DB. Reading never opens its write lock.
pub fn read_legacy(path: &Path) -> Result<LegacySnapshot> {
    decode_legacy(path).map_err(|failure| at(Stage::ReadLegacy, failure))
}

fn decode_legacy(path: &Path) -> std::result::Result<LegacySnapshot, Failure> {
    let (sha256, rows) = leveldb::read(path)?;
    let mut library = Library::default();
    for (key, value) in rows {
        let key = String::from_utf8(key).map_err(|_| invalid("invalid-legacy-key-utf8"))?;
        let value = String::from_utf8(value).map_err(|_| invalid("invalid-legacy-value-utf8"))?;
        if key.is_empty() {
            library.legacy_empty_key_tick = Some(value);
        } else if let Some(metadata) = key.strip_prefix('\u{1}') {
            library.legacy_metadata.insert(metadata.to_owned(), value);
        } else {
            library.entries.push(decode_entry(&key, &value)?);
        }
    }
    if let Some(tick) = library
        .legacy_metadata
        .get("/tick")
        .or(library.legacy_empty_key_tick.as_ref())
    {
        library.tick = tick.parse().map_err(|_| invalid("invalid-legacy-tick"))?;
    } else if !library.entries.is_empty() {
        return Err(invalid("missing-legacy-tick"));
    }
    library
        .entries
        .sort_by(|left, right| left.key.cmp(&right.key));
    library.validate()?;
    Ok(LegacySnapshot { sha256, library })
}

fn decode_entry(key: &str, value: &str) -> std::result::Result<Entry, Failure> {
    let (reading, word) = key
        .split_once('\t')
        .ok_or_else(|| invalid("invalid-legacy-record-key"))?;
    let key = Key {
        reading: reading.trim_end_matches(' ').to_owned(),
        word: word.to_owned(),
    };
    let (mut commits, mut weight, mut tick) = (None, None, None);
    for (name, value) in value
        .split_ascii_whitespace()
        .filter_map(|field| field.split_once('='))
    {
        match name {
            "c" if commits.is_none() => {
                commits = Some(
                    value
                        .parse::<i32>()
                        .map_err(|_| invalid("invalid-legacy-commits"))?,
                )
            }
            "d" if weight.is_none() => {
                weight = Some(
                    value
                        .parse::<f64>()
                        .map_err(|_| invalid("invalid-legacy-weight"))?
                        .min(10_000.0),
                )
            }
            "t" if tick.is_none() => {
                tick = Some(
                    value
                        .parse::<u64>()
                        .map_err(|_| invalid("invalid-legacy-entry-tick"))?,
                )
            }
            "c" | "d" | "t" => return Err(invalid("duplicate-legacy-record-field")),
            _ => {}
        }
    }
    Ok(Entry {
        key,
        commits: commits.ok_or_else(|| invalid("missing-legacy-commits"))?,
        weight: weight.ok_or_else(|| invalid("missing-legacy-weight"))?,
        tick: tick.ok_or_else(|| invalid("missing-legacy-entry-tick"))?,
    })
}
