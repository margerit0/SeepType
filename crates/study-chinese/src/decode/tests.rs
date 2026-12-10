// SPDX-License-Identifier: GPL-3.0-or-later
use super::{decode, ChineseIndex, EntryId, Match, Scheme, UserWords, COMMON_WORD_WEIGHT, PAGE_SIZE};
use std::{collections::HashSet, path::PathBuf};
use study_userdb::{Entry as LearnedEntry, Key, Library};

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn everyday_double_pinyin_first_page() {
    let path = std::env::var_os("STUDY_CHINESE_INDEX")
        .map(PathBuf::from)
        .unwrap_or_else(|| {
            PathBuf::from(env!("CARGO_MANIFEST_DIR"))
                .join("../../.cache/android/rust-engine-m2/chinese.index")
        });
    let index = ChineseIndex::open(path).expect("Run prepare_chinese_index before replay");
    let words: Vec<_> = include_str!("../../tests/fixtures/everyday-words.tsv")
        .lines()
        .filter(|line| !line.starts_with('#'))
        .map(|line| line.split_once('\t').unwrap())
        .collect();
    assert_eq!(words.len(), 100);
    assert_eq!(
        words.iter().map(|(word, _)| word).collect::<HashSet<_>>().len(),
        100
    );

    // Simulate five selections of each character, all observed at the same tick.
    let mut learned = Library {
        tick: 150,
        ..Library::default()
    };
    for (word, reading) in [
        ("的", "de"), ("啊", "a"), ("加", "jia"), ("和", "he"), ("才", "cai"),
        ("吗", "ma"), ("是", "shi"), ("一", "yi"), ("有", "you"), ("没", "mei"),
        ("想", "xiang"), ("不", "bu"), ("人", "ren"), ("在", "zai"), ("到", "dao"),
        ("多", "duo"), ("对", "dui"), ("了", "le"), ("我", "wo"), ("你", "ni"),
        ("他", "ta"), ("去", "qu"), ("来", "lai"), ("看", "kan"), ("下", "xia"),
        ("上", "shang"), ("里", "li"), ("中", "zhong"), ("也", "ye"), ("得", "de"),
    ] {
        learned.entries.push(LearnedEntry {
            key: Key {
                word: word.into(),
                reading: reading.into(),
            },
            commits: 5,
            weight: 5.0,
            tick: learned.tick,
        });
    }
    learned.entries.sort_unstable_by(|a, b| a.key.cmp(&b.key));

    let mut issues = Vec::new();
    for (schema_name, schema) in [("natural", Scheme::Natural), ("flypy", Scheme::Flypy)] {
        let mut codes = vec![""; index.syllables.len()];
        for (code, spellings) in &index.spellings(schema).codes {
            for spelling in spellings.iter().filter(|s| s.quality == Match::Exact) {
                let slot = &mut codes[usize::from(spelling.syllable)];
                assert!(
                    slot.is_empty(),
                    "multiple canonical codes for {}",
                    spelling.syllable
                );
                *slot = code;
            }
        }
        for (state, user) in [
            ("empty", UserWords::default()),
            ("learned characters", UserWords::build(&index, &learned)),
        ] {
            let (mut first, mut first_page, mut inferred_pages, mut rare_pages) = (0, 0, 0, 0);
            let mut homophones = Vec::new();
            let mut pending_cases = 0;
            for &(word, reading) in &words {
                let input: String = reading
                    .split(' ')
                    .map(|syllable| {
                        let id = index.syllables.binary_search_by(|s| s.as_str().cmp(syllable)).unwrap();
                        let code = codes[id];
                        assert_eq!(code.len(), 2, "{schema_name} {syllable}");
                        code
                    })
                    .collect();
                let candidates = decode(&index, &user, schema, &input, 0);
                let rank = candidates.iter().position(|candidate| {
                    candidate.text == word
                        && candidate.reading == reading
                        && candidate.end == input.len()
                });
                first += usize::from(rank == Some(0));
                if rank.is_some_and(|rank| rank < PAGE_SIZE) {
                    first_page += 1;
                    if rank != Some(0) {
                        homophones.push((word, candidates[0].text.clone()));
                    }
                } else {
                    issues.push(format!("{schema_name} / {state} / {input}: {word} rank {rank:?}"));
                }
                let mut inferred = false;
                let mut rare = false;
                for candidate in candidates.iter().take(PAGE_SIZE) {
                    let [entry] = candidate.words.as_slice() else {
                        inferred = true;
                        issues.push(format!(
                            "{schema_name} / {state} / {input}: inferred {}",
                            candidate.text
                        ));
                        continue;
                    };
                    if candidate.end == input.len()
                        && entry.syllables.iter().all(|span| span.quality <= Match::Alias)
                        && matches!(entry.entry, EntryId::Base(id)
                            if index.entries[id].weight < COMMON_WORD_WEIGHT)
                    {
                        rare = true;
                        issues.push(format!(
                            "{schema_name} / {state} / {input}: rare {}",
                            candidate.text
                        ));
                    }
                }
                inferred_pages += usize::from(inferred);
                rare_pages += usize::from(rare);

                for initial in ['h', 'm', 'n', 'z'] {
                    let pending = format!("{input}{initial}");
                    let candidates = decode(&index, &user, schema, &pending, 0);
                    pending_cases += 1;
                    for candidate in candidates.iter().take(PAGE_SIZE) {
                        if candidate.words.len() > 1
                            && candidate
                                .words
                                .iter()
                                .flat_map(|word| word.syllables.iter())
                                .any(|span| span.start < input.len() && span.quality > Match::Alias)
                        {
                            issues.push(format!(
                                "{schema_name} / {state} / {pending}: inferred from split pairs {}",
                                candidate.text
                            ));
                        }
                    }
                }
            }
            eprintln!(
                "{schema_name} / {state}: {first}/100 first, {first_page}/100 first page, \
                {inferred_pages}/100 pages with inferred sentences, {rare_pages}/100 with rare complete words"
            );
            eprintln!("Other first choices (target, observed): {homophones:?}");
            eprintln!("{pending_cases} cases with a pending initial checked");
        }
    }
    assert!(issues.is_empty(), "{}", issues.join("\n"));
}
