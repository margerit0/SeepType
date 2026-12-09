// SPDX-License-Identifier: GPL-3.0-or-later
//! Desktop inspection of synthetic migration fixtures.

use serde_json::{json, Value};
use std::path::PathBuf;
use study_userdb::{read_legacy, Library, UserStore};

fn observation(source: Option<[u8; 32]>, library: &Library) -> Value {
    let scores: Vec<_> = library
        .entries
        .iter()
        .map(|entry| library.personalization_score(&entry.key))
        .collect();
    json!({ "sha256": source, "library": library, "scores": scores })
}

fn main() -> Result<(), Box<dyn std::error::Error>> {
    let args: Vec<_> = std::env::args_os().skip(1).collect();
    let [mode, path] = args.as_slice() else {
        return Err("usage: userdb_migration <inspect|activate> <fixture directory>".into());
    };
    let path = PathBuf::from(path);
    let output = match mode.to_str() {
        Some("inspect") => {
            let snapshot = read_legacy(&path)?;
            observation(Some(snapshot.sha256), &snapshot.library)
        }
        Some("activate") => {
            let store = UserStore::open(&path)?;
            observation(store.legacy_source_sha256(), store.library())
        }
        _ => return Err("expected inspect or activate".into()),
    };
    println!("{}", serde_json::to_string(&output)?);
    Ok(())
}
