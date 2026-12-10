// SPDX-License-Identifier: GPL-3.0-or-later
use sha2::{Digest, Sha256};
use std::{
    collections::HashMap,
    path::PathBuf,
    sync::{Arc, OnceLock},
};
use study_chinese::{ChineseEngine, ChineseIndex};
use study_core::{Action, Config, Engine, Event, Session, Snapshot, BACKSPACE, RETURN, SPACE};
use study_userdb::{Key, UserStore};

const FULL: &str = "study";
const NATURAL: &str = "study_double_pinyin";
const FLYPY: &str = "study_flypy";

struct Scratch(PathBuf);

impl Drop for Scratch {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

fn index_path() -> PathBuf {
    std::env::var_os("STUDY_CHINESE_INDEX")
        .map(PathBuf::from)
        .unwrap_or_else(|| {
            PathBuf::from(env!("CARGO_MANIFEST_DIR"))
                .join("../../.cache/android/rust-engine-m2/chinese.index")
        })
}

fn index() -> Arc<ChineseIndex> {
    static INDEX: OnceLock<Arc<ChineseIndex>> = OnceLock::new();
    Arc::clone(INDEX.get_or_init(|| {
        Arc::new(ChineseIndex::open(index_path()).expect("Run prepare_chinese_index before replay"))
    }))
}

struct Replay {
    session: Session<ChineseEngine>,
    snapshot: Snapshot,
}

impl Replay {
    fn new(schema: &str) -> Self {
        Self::with_engine(schema, ChineseEngine::new(index()))
    }

    fn with_engine(schema: &str, engine: ChineseEngine) -> Self {
        let mut session = Session::new(engine);
        let config = Config {
            schema: schema.into(),
            ..Config::default()
        };
        let snapshot = session
            .process(Event {
                generation: 1,
                action: Action::Start { config },
            })
            .unwrap();
        Self { session, snapshot }
    }

    fn run(&mut self, action: Action) {
        self.snapshot = self
            .session
            .process(Event {
                generation: 1,
                action,
            })
            .unwrap();
    }

    fn key(&mut self, code: u32) {
        self.run(Action::Key { code, modifiers: 0 });
    }

    fn type_keys(&mut self, keys: &str) {
        for key in keys.chars() {
            self.key(key.into());
            assert!(
                self.snapshot.commands.is_empty(),
                "{keys}: {:?}",
                self.snapshot.commands
            );
        }
    }

    fn page(&mut self, backwards: bool) {
        self.run(Action::Page {
            backwards,
            revision: self.snapshot.revision,
        });
    }

    fn find(&mut self, word: &str, reading: &str) -> Option<usize> {
        while self.snapshot.context.page > 0 {
            self.page(true);
        }
        loop {
            for index in 0..self.snapshot.context.candidates.len() {
                if self.snapshot.context.candidates[index].chinese == word {
                    self.run(Action::Inspect {
                        index,
                        revision: self.snapshot.revision,
                    });
                    if self
                        .snapshot
                        .target
                        .as_ref()
                        .is_some_and(|target| target.reading == reading)
                    {
                        assert!(self.snapshot.commands.is_empty());
                        return Some(index);
                    }
                }
            }
            if self.snapshot.context.last_page {
                return None;
            }
            self.page(false);
        }
    }

    fn select(&mut self, word: &str, reading: &str) {
        let index = self.find(word, reading).unwrap_or_else(|| {
            panic!(
                "{} / {} missing for {}",
                word, reading, self.snapshot.context.input
            )
        });
        self.run(Action::Select {
            index,
            revision: self.snapshot.revision,
        });
    }

    fn committed(&mut self, expected: &str) {
        assert_eq!(self.snapshot.commands.len(), 1);
        assert_eq!(self.snapshot.commands[0].kind, "commit");
        assert_eq!(self.snapshot.commands[0].text, expected);
        assert!(self.snapshot.context.input.is_empty());
        self.run(Action::Read);
        assert!(self.snapshot.commands.is_empty());
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn i01_pinyin_spellings_and_boundaries() {
    for (schema, keys, word, reading) in [
        (FULL, "xi'an", "西安", "xi an"),
        (FULL, "nv", "女", "nv"),
        (FULL, "nü", "女", "nv"),
        (FULL, "nh", "你好", "ni hao"),
        (FULL, "jv", "句", "ju"),
        (FULL, "shj", "时间", "shi jian"),
        (NATURAL, "xmzl", "现在", "xian zai"),
        (FLYPY, "xmzd", "现在", "xian zai"),
        (NATURAL, "al", "爱", "ai"),
        (FLYPY, "ad", "爱", "ai"),
        (NATURAL, "ai", "爱", "ai"),
        (FLYPY, "ai", "爱", "ai"),
        (NATURAL, "aa", "啊", "a"),
        (FLYPY, "ee", "饿", "e"),
        (NATURAL, "ah", "昂", "ang"),
        (FLYPY, "eg", "鞥", "eng"),
        (NATURAL, "nv", "女", "nv"),
        (FLYPY, "lt", "略", "lve"),
        (NATURAL, "xz", "现在", "xian zai"),
        (FLYPY, "xz", "现在", "xian zai"),
        (NATURAL, "x'z", "现在", "xian zai"),
        (FLYPY, "x'z", "现在", "xian zai"),
    ] {
        let mut run = Replay::new(schema);
        run.type_keys(keys);
        run.select(word, reading);
        run.committed(word);
    }
    let mut run = Replay::new(FULL);
    run.type_keys("xian");
    assert!(run.find("西安", "xi an").is_some());
    assert!(run.find("先", "xian").is_some());
    run.run(Action::Clear);
    run.type_keys("xi'an");
    // The initial x can still select a prefix. It cannot consume xi'an as
    // one syllable across the explicit separator.
    run.select("先", "xian");
    assert_eq!(run.snapshot.context.preedit, "先i'an");
    assert!(run.snapshot.commands.is_empty());
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn i02_direct_and_partial_selection_submit_once() {
    for schema in [NATURAL, FLYPY] {
        let mut run = Replay::new(schema);
        run.type_keys("rhn");
        run.select("让你", "rang ni");
        run.committed("让你");

        run.type_keys("rhn");
        run.select("让", "rang");
        assert_eq!(run.snapshot.context.input, "rhn");
        assert_eq!(run.snapshot.context.preedit, "让n");
        assert_eq!(run.snapshot.context.preedit_cursor, "让n".len());
        assert!(run.snapshot.commands.is_empty());
        run.select("你", "ni");
        run.committed("让你");

        run.type_keys("rh'n");
        run.select("让", "rang");
        assert_eq!(run.snapshot.context.preedit, "让n");
        run.key(BACKSPACE);
        assert_eq!(run.snapshot.context.input, "rh'n");
        assert_eq!(run.snapshot.context.preedit, "rang'n");
        run.key(BACKSPACE);
        assert_eq!(run.snapshot.context.input, "rh'");
        run.key(BACKSPACE);
        assert_eq!(run.snapshot.context.input, "rh");
        run.select("让", "rang");
        run.committed("让");
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn double_pinyin_prefers_words_with_a_complete_first_syllable() {
    for (schema, hao) in [(FLYPY, "hc"), (NATURAL, "hk")] {
        let dir = std::env::temp_dir().join(format!("study-mixed-{schema}-{}", std::process::id()));
        std::fs::create_dir(&dir).unwrap();
        let scratch = Scratch(dir);
        let mut store = UserStore::open(&scratch.0).unwrap();
        for _ in 0..5 {
            store
                .learn_batch([("和", "he"), ("才", "cai"), ("吗", "ma")].map(|(word, reading)| Key {
                    word: word.into(),
                    reading: reading.into(),
                }))
                .unwrap();
        }

        // Personalizing the three characters separately must not promote their
        // inferred sentence over words matching the leading two-key syllable.
        let mut run = Replay::with_engine(schema, ChineseEngine::with_user_store(index(), store));
        let keys = format!("{hao}m");
        for typed in [&keys, &format!("{hao}'m"), &format!("{hao}m'")] {
            run.type_keys(typed);
            let candidates = &run.snapshot.context.candidates;
            assert_eq!(candidates[0].chinese, "号码", "{schema} {typed}");
            assert_eq!(candidates[1].chinese, "毫米", "{schema} {typed}");
            run.run(Action::Clear);
        }
        run.type_keys(&keys);
        if schema == FLYPY {
            assert!(run.find("和才吗", "he cai ma").is_some());
        }
        run.select("毫米", "hao mi");
        run.committed("毫米");
        run.type_keys(&keys);
        assert_eq!(run.snapshot.context.candidates[0].chinese, "毫米");
        run.run(Action::Clear);

        if schema == FLYPY {
            run.type_keys("h'c'm");
            run.select("和才吗", "he cai ma");
            run.committed("和才吗");
        }

        let mut run = Replay::new(schema);
        run.type_keys(&keys);
        assert_eq!(run.snapshot.context.candidates[0].chinese, "号码");
        assert_eq!(run.snapshot.context.candidates[1].chinese, "毫米");
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn complete_double_pinyin_delays_rare_words_and_unlearned_sentences() {
    for (schema, jia) in [(FLYPY, "jx"), (NATURAL, "jw")] {
        let dir = std::env::temp_dir().join(format!("study-complete-{schema}-{}", std::process::id()));
        std::fs::create_dir(&dir).unwrap();
        let scratch = Scratch(dir);
        let mut store = UserStore::open(&scratch.0).unwrap();
        for _ in 0..5 {
            store
                .learn_batch([("的", "de"), ("啊", "a"), ("加", "jia")].map(|(word, reading)| Key {
                    word: word.into(),
                    reading: reading.into(),
                }))
                .unwrap();
        }

        let keys = format!("da{jia}");
        for mut run in [
            Replay::new(schema),
            Replay::with_engine(schema, ChineseEngine::with_user_store(index(), store)),
        ] {
            for typed in [&keys, &format!("da'{jia}")] {
                run.type_keys(typed);
                let candidates = &run.snapshot.context.candidates;
                assert_eq!(candidates[0].chinese, "大家", "{schema} {typed}");
                assert!(candidates.iter().all(|c| c.chinese != "大驾" && c.chinese != "的啊加"));
                assert!(run.find("大驾", "da jia").is_some());
                assert!(run.snapshot.context.page > 0);
                run.run(Action::Clear);
            }
            run.type_keys(&keys);
            run.select("大驾", "da jia");
            run.committed("大驾");
            run.type_keys("xz");
            run.select("现在", "xian zai");
            run.committed("现在");
        }
        let store = UserStore::open(&scratch.0).unwrap();
        let mut run = Replay::with_engine(schema, ChineseEngine::with_user_store(index(), store));
        run.type_keys(&keys);
        assert!(run.snapshot.context.candidates.iter().any(|c| c.chinese == "大驾"));
        run.run(Action::Clear);

        run.type_keys(&format!("d'a'{jia}"));
        run.select("的啊加", "de a jia");
        run.committed("的啊加");
        run.type_keys(&keys);
        assert_eq!(run.snapshot.context.candidates[0].chinese, "大家");
        assert!(run.snapshot.context.candidates.iter().any(|c| c.chinese == "的啊加"));
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn double_pinyin_keeps_the_complete_prefix_while_typing_the_next_syllable() {
    for (schema, jia, hao) in [(FLYPY, "jx", "hc"), (NATURAL, "jw", "hk")] {
        let dir = std::env::temp_dir().join(format!("study-pending-{schema}-{}", std::process::id()));
        std::fs::create_dir(&dir).unwrap();
        let scratch = Scratch(dir);
        let mut store = UserStore::open(&scratch.0).unwrap();
        for _ in 0..5 {
            store
                .learn_batch(
                    [("的", "de"), ("啊", "a"), ("加", "jia"), ("和", "he")].map(|(word, reading)| {
                        Key {
                            word: word.into(),
                            reading: reading.into(),
                        }
                    }),
                )
                .unwrap();
        }

        for mut run in [
            Replay::with_engine(schema, ChineseEngine::with_user_store(index(), store)),
            Replay::new(schema),
        ] {
            for keys in [format!("da{jia}h"), format!("da{jia}'h"), format!("da{jia}h'")] {
                run.type_keys(&keys);
                let candidates = &run.snapshot.context.candidates;
                assert_eq!(candidates[0].chinese, "大家伙", "{schema} {keys}");
                assert!(candidates.iter().any(|c| c.chinese == "大家"));
                assert!(candidates.iter().all(|c| c.chinese != "的啊加和"));
                run.select("大家", "da jia");
                assert!(run.snapshot.commands.is_empty());
                assert!(run.snapshot.context.preedit.starts_with("大家h"));
                run.run(Action::Clear);
            }
            run.type_keys(&format!("da{jia}{hao}"));
            assert_eq!(run.snapshot.context.candidates[0].chinese, "大家好");
            run.select("大家好", "da jia hao");
            run.committed("大家好");
        }
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn i03_raw_space_return_and_editor_delete() {
    let mut run = Replay::new(FULL);
    for key in [SPACE, RETURN] {
        run.type_keys("nihao");
        run.key(key);
        run.committed("nihao");
    }
    run.key(SPACE);
    run.committed(" ");
    for (key, kind) in [(RETURN, "action"), (BACKSPACE, "delete")] {
        run.key(key);
        assert_eq!(run.snapshot.commands.len(), 1);
        assert_eq!(run.snapshot.commands[0].kind, kind);
    }
    run.type_keys("nü");
    run.run(Action::Caret { position: 0 });
    run.key(BACKSPACE);
    assert_eq!(run.snapshot.context.input, "nü");
    assert!(run.snapshot.commands.is_empty());
    run.run(Action::Caret {
        position: "nü".len(),
    });
    run.key(BACKSPACE);
    assert_eq!(run.snapshot.context.input, "n");
    run.key(BACKSPACE);
    assert!(run.snapshot.context.input.is_empty());
    assert!(run.snapshot.commands.is_empty());
    run.key(BACKSPACE);
    assert_eq!(run.snapshot.commands[0].kind, "delete");
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn phrases_sentences_homophones_and_readings() {
    for (schema, keys) in [(FULL, "mingchao"), (NATURAL, "myik"), (FLYPY, "mkic")] {
        let mut run = Replay::new(schema);
        run.type_keys(keys);
        assert!(run.find("明朝", "ming chao").is_some());
        run.select("鸣潮", "ming chao");
        run.committed("鸣潮");
    }
    let mut run = Replay::new(FULL);
    run.type_keys("h");
    assert!(run.find("还", "hai").is_some());
    run.select("还", "huan");
    run.committed("还");
    run.type_keys("qingxuwending");
    run.select("情绪稳定", "qing xu wen ding");
    run.committed("情绪稳定");
    run.type_keys("xiazai");
    assert_eq!(run.snapshot.context.candidates[0].chinese, "下载");
    run.select("下载", "xia zai");
    run.committed("下载");

    for (schema, keys) in [
        (FULL, "nihaogongyuan"),
        (NATURAL, "nihkgsyr"),
        (FLYPY, "nihcgsyr"),
    ] {
        let mut run = Replay::new(schema);
        run.type_keys(keys);
        run.select("你好公园", "ni hao gong yuan");
        run.committed("你好公园");
    }
    for (schema, keys) in [
        (FULL, "wojintianxiangqugongyuan"),
        (NATURAL, "wojntmxdqugsyr"),
        (FLYPY, "wojbtmxlqugsyr"),
    ] {
        let mut run = Replay::new(schema);
        run.type_keys(keys);
        assert!(run
            .snapshot
            .context
            .candidates
            .iter()
            .any(|candidate| candidate.chinese == "我"));
        for (word, reading) in [
            ("我", "wo"),
            ("今天", "jin tian"),
            ("想", "xiang"),
            ("去", "qu"),
        ] {
            run.select(word, reading);
            assert!(run.snapshot.commands.is_empty());
        }
        run.select("公园", "gong yuan");
        run.committed("我今天想去公园");
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn editing_paging_and_deferred_schema() {
    let mut run = Replay::new(FULL);
    run.type_keys("nin");
    run.run(Action::Caret { position: 2 });
    run.key(BACKSPACE);
    assert_eq!(
        (
            run.snapshot.context.input.as_str(),
            run.snapshot.context.caret
        ),
        ("nn", 1)
    );
    run.type_keys("i");
    run.run(Action::Caret { position: 3 });
    run.key(BACKSPACE);
    run.type_keys("hao");
    assert_eq!(run.snapshot.context.input, "nihao");
    let config = Config {
        schema: FLYPY.into(),
        show_english: false,
        ..Config::default()
    };
    run.run(Action::Configure { config });
    assert_eq!(run.snapshot.schema, FULL);
    assert_eq!(run.snapshot.pending_schema.as_deref(), Some(FLYPY));
    run.select("你好", "ni hao");
    run.committed("你好");
    assert_eq!(run.snapshot.schema, FLYPY);
    run.type_keys("xmzd");
    run.select("现在", "xian zai");
    run.committed("现在");

    let mut run = Replay::new(FULL);
    run.type_keys("shi");
    let first = run.snapshot.context.clone();
    assert_eq!(first.candidates.len(), 9);
    assert!(!first.last_page);
    run.page(true);
    assert_eq!(run.snapshot.context, first);
    let old_revision = run.snapshot.revision;
    run.page(false);
    let second = run.snapshot.context.clone();
    assert_eq!(second.page, 1);
    assert_ne!(second.candidates, first.candidates);
    run.run(Action::Select {
        index: 0,
        revision: old_revision,
    });
    assert_eq!(run.snapshot.notice, "stale-candidate");
    assert_eq!(run.snapshot.context, second);
    assert!(run.snapshot.commands.is_empty());
    run.page(true);
    assert_eq!(run.snapshot.context, first);
    while !run.snapshot.context.last_page {
        run.page(false);
    }
    let last = run.snapshot.context.clone();
    assert!(!last.candidates.is_empty());
    run.page(false);
    assert_eq!(run.snapshot.context, last);

    run.run(Action::Clear);
    run.type_keys("ni'haoz");
    run.select("你好", "ni hao");
    assert_eq!(run.snapshot.context.preedit, "你好z");
    run.run(Action::Caret { position: 2 });
    assert_eq!(run.snapshot.context.input, "ni'haoz");
    assert!(run.snapshot.context.preedit.starts_with("ni'hao"));
    assert_eq!(run.snapshot.context.preedit_cursor, 2);
    run.run(Action::Clear);
    run.type_keys("xiexie");
    run.run(Action::Literal { text: "。".into() });
    assert_eq!(
        run.snapshot
            .commands
            .iter()
            .map(|command| command.text.as_str())
            .collect::<String>(),
        "谢谢。"
    );
    assert!(run.snapshot.context.input.is_empty());
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn literal_finishes_a_confirmed_prefix_with_an_unmatched_suffix() {
    let mut run = Replay::new(FULL);
    run.type_keys("nihaov");
    run.select("你好", "ni hao");
    assert!(run.snapshot.context.candidates.is_empty());
    assert!(run.snapshot.commands.is_empty());
    run.run(Action::Literal { text: "。".into() });
    let commands = &run.snapshot.commands;
    assert_eq!(commands.len(), 2);
    assert_eq!(commands[0].text, "你好v");
    assert_eq!(commands[1].text, "。");
    assert!(run.snapshot.context.input.is_empty());
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn fixed_lexicon_cases() {
    let snapshot = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../../data/lexicon-expansion/android-runtime");
    let details = std::fs::read_to_string(snapshot.join("word-details.jsonl")).unwrap();
    let mut readings = HashMap::new();
    for row in details
        .lines()
        .map(|line| serde_json::from_str::<serde_json::Value>(line).unwrap())
    {
        let word = row["chinese"].as_str().unwrap();
        let reading = row["reading"].as_str().unwrap();
        let english = row["senses"][0]["english"].as_str().unwrap();
        readings
            .entry((word.to_owned(), english.to_owned()))
            .or_insert_with(Vec::new)
            .push(reading.to_owned());
    }
    let cases: Vec<serde_json::Value> =
        serde_json::from_slice(&std::fs::read(snapshot.join("engine-cases.json")).unwrap())
            .unwrap();
    assert!(!cases.is_empty());
    let mut failures = Vec::new();
    for case in &cases {
        let word = case["chinese"].as_str().unwrap();
        let english = case["english"].as_str().unwrap();
        let schema = case["schema"].as_str().unwrap();
        let keys = case["input"].as_str().unwrap();
        let [reading] = readings[&(word.to_owned(), english.to_owned())].as_slice() else {
            panic!("Expected a unique reading for {word}/{english}");
        };
        let mut run = Replay::new(schema);
        run.type_keys(keys);
        let selected = run.find(word, reading).and_then(|index| {
            let target = run.snapshot.target.as_ref().unwrap();
            (target.english == english && target.reason == "ready").then_some(index)
        });
        if let Some(index) = selected {
            run.run(Action::Select {
                index,
                revision: run.snapshot.revision,
            });
            run.committed(word);
        } else {
            failures.push(format!("{schema} {keys} {word} / {reading} / {english}"));
        }
    }
    assert!(
        failures.is_empty(),
        "{} / {} cases failed:\n{}",
        failures.len(),
        cases.len(),
        failures.join("\n")
    );
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn reading_specific_inspection_and_english_eligibility() {
    let mut run = Replay::new(FULL);
    run.type_keys("gongyuan");
    run.find("公园", "gong yuan").unwrap();
    let target = run.snapshot.target.clone().unwrap();
    assert_eq!(target.english, "park");
    run.run(Action::English {
        token: target.token,
    });
    run.committed("park");
    run.type_keys("nihaoma");
    run.find("你好", "ni hao").unwrap();
    let target = run.snapshot.target.clone().unwrap();
    assert_eq!(target.reason, "partial-composition");
    run.run(Action::English {
        token: target.token,
    });
    assert_eq!(run.snapshot.context.input, "nihaoma");
    assert!(run.snapshot.commands.is_empty());
    run.run(Action::Clear);
    run.type_keys("funingna");
    run.find("芙宁娜", "fu ning na").unwrap();
    assert_eq!(run.snapshot.target.as_ref().unwrap().english, "Furina");
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn long_initials_are_bounded_and_repeatable() {
    let keys = "nrsdsht".repeat(12);
    for schema in [FULL, NATURAL, FLYPY] {
        let mut engine = ChineseEngine::new(index());
        engine.schema(schema).unwrap();
        for key in keys.chars() {
            assert!(engine.key(key.into(), 0).unwrap());
        }
        let context = engine.read().unwrap();
        assert_eq!(context.input, keys);
        assert!(!context.candidates.is_empty());
        let mut pages = 1;
        while engine.page(false).unwrap() {
            pages += 1;
            assert!(!engine.read().unwrap().candidates.is_empty());
        }
        assert!(pages <= 100);
        engine.clear().unwrap();
        for key in keys.chars() {
            engine.key(key.into(), 0).unwrap();
        }
        assert_eq!(context, engine.read().unwrap());
    }
}

#[test]
#[ignore = "requires the compiled Android Chinese index"]
fn index_rejects_truncation_version_checksum_and_invalid_structure() {
    let mut bytes = std::fs::read(index_path()).unwrap();
    assert!(ChineseIndex::from_bytes(&bytes).is_ok());
    assert!(ChineseIndex::from_bytes(&bytes[..43]).is_err());
    bytes[8] = 0xff;
    assert_eq!(
        ChineseIndex::from_bytes(&bytes).err().unwrap(),
        "unsupported-chinese-index"
    );
    bytes[8] = 1;
    bytes[44..46].fill(0);
    assert_eq!(
        ChineseIndex::from_bytes(&bytes).err().unwrap(),
        "chinese-index-checksum"
    );
    let checksum = Sha256::digest(&bytes[44..]);
    bytes[12..44].copy_from_slice(&checksum);
    assert_eq!(
        ChineseIndex::from_bytes(&bytes).err().unwrap(),
        "invalid-chinese-index"
    );
}
