// SPDX-License-Identifier: GPL-3.0-or-later
use crate::{at, invalid, Entry, Key, Result, Stage, UserStore};
use std::collections::BTreeMap;
use std::fs::File;
use std::io::{BufWriter, Read, Write};
use std::path::Path;

const LIMIT: u64 = 32 * 1024 * 1024;

fn rows(input: &str) -> Result<BTreeMap<Key, i32>> {
    let bad_row = || at(Stage::Transfer, invalid("invalid-word-frequency-row"));
    let mut records = BTreeMap::<Key, i32>::new();
    for row in input.strip_prefix('\u{feff}').unwrap_or(input).lines() {
        if row.is_empty() || row.starts_with('#') {
            continue;
        }
        let mut fields = row.split('\t');
        let (Some(word), Some(reading), Some(count), None) =
            (fields.next(), fields.next(), fields.next(), fields.next())
        else {
            return Err(bad_row());
        };
        let key = Key {
            reading: reading.into(),
            word: word.into(),
        };
        if !key.valid() || count.is_empty() || !count.bytes().all(|byte| byte.is_ascii_digit()) {
            return Err(bad_row());
        }
        let count = count.parse().map_err(|_| bad_row())?;
        let stored = records.entry(key).or_default();
        *stored = (*stored).max(count);
    }
    Ok(records)
}

impl UserStore {
    pub fn export_tsv(&self, path: &Path) -> Result<i32> {
        fn write_rows(store: &UserStore, path: &Path) -> std::io::Result<i32> {
            let mut output = BufWriter::new(File::create(path)?);
            writeln!(
                output,
                "# StudyIME user dictionary export\n# word\tpinyin\tcount"
            )?;
            let mut count = 0;
            for entry in store
                .library()
                .entries
                .iter()
                .filter(|entry| entry.commits >= 0)
            {
                writeln!(
                    output,
                    "{}\t{}\t{}",
                    entry.key.word, entry.key.reading, entry.commits
                )?;
                count += 1;
            }
            output.flush()?;
            Ok(count)
        }
        write_rows(self, path).map_err(|error| at(Stage::Transfer, error))
    }

    pub fn import_tsv(&mut self, path: &Path) -> Result<i32> {
        let mut data = Vec::new();
        File::open(path)
            .and_then(|file| file.take(LIMIT + 1).read_to_end(&mut data))
            .map_err(|error| at(Stage::Transfer, error))?;
        if data.len() as u64 > LIMIT {
            return Err(at(Stage::Transfer, invalid("word-frequency-too-large")));
        }
        let input = std::str::from_utf8(&data)
            .map_err(|_| at(Stage::Transfer, invalid("invalid-word-frequency-utf8")))?;
        let records = rows(input)?;
        let count = records.len() as i32;
        if records.is_empty() {
            return Ok(count);
        }

        let mut library = self.library().clone();
        let previous = std::mem::take(&mut library.entries);
        let mut entries: BTreeMap<_, _> = previous
            .into_iter()
            .map(|entry| (entry.key.clone(), entry))
            .collect();
        let mut changed = false;
        for (key, commits) in records {
            let weight = (f64::from(commits) + 1.0) / 1e8;
            let entry = entries.entry(key.clone()).or_insert_with(|| {
                changed = true;
                Entry {
                    key,
                    commits,
                    weight,
                    tick: 0,
                }
            });
            if entry.commits < commits {
                entry.commits = commits;
                entry.weight = entry.weight.max(weight);
                changed = true;
            }
        }
        if changed {
            library.entries = entries.into_values().collect();
            self.replace(library)?;
        }
        Ok(count)
    }
}
