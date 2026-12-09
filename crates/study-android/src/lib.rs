// SPDX-License-Identifier: GPL-3.0-or-later
//! JNI owns opaque, monotonic IDs, never Java-supplied native pointers.
use jni::{objects::{JObject, JString}, sys::{jint, jlong, jstring}, JNIEnv};
use std::{fs, panic::{catch_unwind, AssertUnwindSafe}, path::Path, sync::{Arc, Mutex, OnceLock}, thread::{self, ThreadId}};
use study_chinese::{ChineseEngine, ChineseIndex};
use study_core::{EnglishLexicon, Event, Session};
use study_userdb::UserStore;

struct Runtime { id: i64, owner: ThreadId, session: Session<ChineseEngine> }
struct Registry { next: i64, runtime: Option<Runtime> }
static REGISTRY: OnceLock<Mutex<Registry>> = OnceLock::new();
fn registry() -> &'static Mutex<Registry> { REGISTRY.get_or_init(|| Mutex::new(Registry { next: 0, runtime: None })) }

fn boundary<T>(env: &mut JNIEnv, work: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> Option<T> {
    match catch_unwind(AssertUnwindSafe(|| work(env))) {
        Ok(Ok(value)) => Some(value),
        Ok(Err(message)) => { let _ = env.throw_new("java/lang/IllegalStateException", message); None },
        Err(_) => { let _ = env.throw_new("java/lang/IllegalStateException", "native-panic-contained"); None }
    }
}

fn string(env: &mut JNIEnv, value: &JString) -> Result<String, String> {
    env.get_string(value).map(Into::into).map_err(|_| "invalid-jni-string".into())
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_create(mut env: JNIEnv, _: JObject, shared: JString, user: JString) -> jlong {
    boundary(&mut env, |env| {
        let (shared, user) = (string(env, &shared)?, string(env, &user)?);
        let shared = Path::new(&shared);
        let mut registry = registry().lock().map_err(|_| "engine-poisoned")?;
        if registry.runtime.is_some() { return Err("engine-already-owned".into()); }
        let index = Arc::new(ChineseIndex::open(shared.join("chinese.index"))?);
        let data = fs::read_to_string(shared.join("english-completions.tsv"))
            .map_err(|_| "english-index-unreadable")?;
        let lexicon = EnglishLexicon::from_index(&data)?;
        let store = UserStore::open(Path::new(&user)).map_err(|error| format!("user-dictionary-open: {error}"))?;
        let engine = ChineseEngine::with_user_store(index, store);
        registry.next = registry.next.checked_add(1).ok_or("handle-exhausted")?;
        let id = registry.next;
        registry.runtime = Some(Runtime { id, owner: thread::current().id(), session: Session::with_english_lexicon(engine, lexicon) });
        Ok(id)
    }).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_dispatch(mut env: JNIEnv, _: JObject, id: jlong, input: JString) -> jstring {
    boundary(&mut env, |env| {
        let text = string(env, &input)?;
        if text.len() > 32_768 { return Err("oversize-event".into()); }
        let event: Event = serde_json::from_str(&text).map_err(|_| "invalid-event")?;
        let mut registry = registry().lock().map_err(|_| "engine-poisoned")?;
        let runtime = registry.runtime.as_mut().filter(|r| r.id == id).ok_or("invalid-engine-handle")?;
        if runtime.owner != thread::current().id() { return Err("wrong-engine-thread".into()); }
        let generation = event.generation;
        let response = match runtime.session.process(event) {
            Ok(snapshot) => serde_json::to_string(&snapshot).map_err(|_| "snapshot-encoding-failed")?,
            Err(error) => serde_json::json!({"ok": false, "generation": generation, "error": error, "commands": []}).to_string()
        };
        env.new_string(response).map(JString::into_raw).map_err(|_| "jni-allocation-failed".into())
    }).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_destroy(mut env: JNIEnv, _: JObject, id: jlong) {
    boundary(&mut env, |_| {
        let mut registry = registry().lock().map_err(|_| "engine-poisoned")?;
        let runtime = registry.runtime.as_ref().filter(|r| r.id == id).ok_or("invalid-engine-handle")?;
        if runtime.owner != thread::current().id() { return Err("wrong-engine-thread".into()); }
        registry.runtime.take();
        Ok(())
    });
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_exportWordFrequency(mut env: JNIEnv, _: JObject, id: jlong, output: JString) -> jint {
    word_frequency(&mut env, id, &output, |engine, path| engine.export_word_frequency(path))
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_importWordFrequency(mut env: JNIEnv, _: JObject, id: jlong, input: JString) -> jint {
    word_frequency(&mut env, id, &input, ChineseEngine::import_word_frequency)
}

fn word_frequency(env: &mut JNIEnv, id: jlong, path: &JString, transfer: impl FnOnce(&mut ChineseEngine, &Path) -> study_core::Result<i32>) -> jint {
    boundary(env, |env| {
        let mut registry = registry().lock().map_err(|_| "engine-poisoned")?;
        let runtime = registry.runtime.as_mut().filter(|r| r.id == id).ok_or("invalid-engine-handle")?;
        if runtime.owner != thread::current().id() { return Err("wrong-engine-thread".into()); }
        transfer(runtime.session.engine_mut(), Path::new(&string(env, path)?))
    }).unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_org_studyime_android_engine_NativeCore_version(mut env: JNIEnv, _: JObject, id: jlong) -> jstring {
    boundary(&mut env, |env| {
        let registry = registry().lock().map_err(|_| "engine-poisoned")?;
        let runtime = registry.runtime.as_ref().filter(|r| r.id == id).ok_or("invalid-engine-handle")?;
        if runtime.owner != thread::current().id() { return Err("wrong-engine-thread".into()); }
        env.new_string("Rust 1.88.0 · Chinese index 1 · User database 1").map(JString::into_raw).map_err(|_| "jni-allocation-failed".into())
    }).unwrap_or(std::ptr::null_mut())
}
