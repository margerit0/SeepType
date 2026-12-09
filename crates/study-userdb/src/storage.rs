// SPDX-License-Identifier: GPL-3.0-or-later
use crate::{at, invalid, read_legacy, sha256, Entry, Failure, Key, Library, Result, Stage};
use fs2::FileExt;
use serde::{Deserialize, Serialize};
use std::fs::{self, File, OpenOptions};
use std::io::{self, Write};
use std::path::{Path, PathBuf};

pub const LEGACY_DB_NAME: &str = "cedict_study.userdb";
const DIRECTORY: &str = "rust-userdb";
const ACTIVE: &str = "active.db";
const PENDING: &str = "pending.db";
const MAGIC: &[u8] = b"SEEPTYPE-USERDB\n";
const FORMAT: u32 = 1;

#[derive(Debug, Deserialize, PartialEq, Serialize)]
#[serde(deny_unknown_fields)]
struct Database {
    format: u32,
    legacy_source_sha256: Option<[u8; 32]>,
    library: Library,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
enum Checkpoint {
    DiscoveredLegacy,
    WriteStarted,
    Verified,
    BeforeActivate,
    Renamed,
    Activated,
}

pub struct UserStore {
    directory: PathBuf,
    database: Database,
    // Kept open for the entire lifetime so writes and initialization share
    // the same OS lock. The lock file itself is never unlinked.
    _lock: File,
}

impl UserStore {
    /// Open the shared user directory (Android's noBackupFilesDir/rime/user).
    /// A legacy engine holding that directory open must have stopped first.
    /// On contention, callers may retry after the current owner closes.
    pub fn open(root: &Path) -> Result<Self> {
        Self::open_with(root, &mut |_| Ok(()))
    }

    fn open_with(root: &Path, hook: &mut impl FnMut(Checkpoint) -> io::Result<()>) -> Result<Self> {
        fs::create_dir_all(root).map_err(|error| at(Stage::Lock, error))?;
        let directory = root.join(DIRECTORY);
        create_directory(&directory).map_err(|error| at(Stage::Lock, error))?;
        let lock = OpenOptions::new()
            .read(true)
            .write(true)
            .create(true)
            .truncate(false)
            .open(directory.join("lock"))
            .map_err(|error| at(Stage::Lock, error))?;
        FileExt::try_lock_exclusive(&lock).map_err(|error| {
            let failure = if error.raw_os_error() == fs2::lock_contended_error().raw_os_error() {
                Failure::Busy
            } else {
                error.into()
            };
            at(Stage::Lock, failure)
        })?;
        sync_directory(root).map_err(|error| at(Stage::Lock, error))?;

        let database = if exists(&directory.join(ACTIVE))
            .map_err(|error| at(Stage::OpenActive, error))?
        {
            read_database(&directory.join(ACTIVE)).map_err(|error| at(Stage::OpenActive, error))?
        } else {
            let legacy = root.join(LEGACY_DB_NAME);
            let (origin, library) =
                if exists(&legacy).map_err(|error| at(Stage::ReadLegacy, error))? {
                    checkpoint(hook, Checkpoint::DiscoveredLegacy, Stage::ReadLegacy)?;
                    let snapshot = read_legacy(&legacy)?;
                    (Some(snapshot.sha256), snapshot.library)
                } else {
                    (None, Library::default())
                };
            let database = Database {
                format: FORMAT,
                legacy_source_sha256: origin,
                library,
            };
            persist(&directory, &database, hook)?;
            checkpoint(hook, Checkpoint::Renamed, Stage::Activate)?;
            database
        };
        sync_directory(&directory).map_err(|error| at(Stage::SyncActive, error))?;
        checkpoint(hook, Checkpoint::Activated, Stage::SyncActive)?;
        Ok(Self {
            directory,
            database,
            _lock: lock,
        })
    }

    pub fn library(&self) -> &Library {
        &self.database.library
    }

    pub fn legacy_source_sha256(&self) -> Option<[u8; 32]> {
        self.database.legacy_source_sha256
    }

    /// Commit a Chinese selection and advance the shared logical clock.
    /// A SyncActive error means publication occurred but directory sync failed.
    pub fn learn(&mut self, key: Key) -> Result<()> {
        self.learn_batch([key])
    }

    /// Publish the complete selection and any explicitly chosen subphrases together.
    pub fn learn_batch(&mut self, keys: impl IntoIterator<Item = Key>) -> Result<()> {
        let mut keys = keys.into_iter().peekable();
        if keys.peek().is_none() {
            return Ok(());
        }
        let mut library = self.database.library.clone();
        for key in keys {
            if !key.valid() {
                return Err(at(Stage::Learn, invalid("invalid-learning-key")));
            }
            let tick = library
                .tick
                .checked_add(1)
                .ok_or_else(|| at(Stage::Learn, Failure::ClockExhausted))?;
            library.tick = tick;
            match library.index(&key) {
                Ok(index) => {
                    let entry = &mut library.entries[index];
                    entry.commits = entry.commits.saturating_abs().saturating_add(1);
                    entry.weight = (1.0 + entry.decayed_weight(tick)).min(10_000.0);
                    entry.tick = tick;
                }
                Err(index) => library.entries.insert(
                    index,
                    Entry { key, commits: 1, weight: 1.0, tick },
                ),
            }
        }
        self.replace(library)
    }

    /// Forget one reading of an existing entry, retaining its signed count.
    /// A SyncActive error means publication occurred but directory sync failed.
    pub fn forget(&mut self, key: &Key) -> Result<bool> {
        let Ok(index) = self.database.library.index(key) else {
            return Ok(false);
        };
        if self.database.library.entries[index].commits < 0 {
            return Ok(false);
        }
        let mut library = self.database.library.clone();
        let entry = &mut library.entries[index];
        entry.commits = (-entry.commits).min(-1);
        entry.weight = entry.decayed_weight(library.tick);
        entry.tick = library.tick;
        self.replace(library)?;
        Ok(true)
    }

    pub(crate) fn replace(&mut self, library: Library) -> Result<()> {
        let database = Database {
            format: FORMAT,
            legacy_source_sha256: self.legacy_source_sha256(),
            library,
        };
        persist(&self.directory, &database, &mut |_| Ok(()))?;
        // Rename has taken effect even if the following directory sync fails.
        self.database = database;
        sync_directory(&self.directory).map_err(|error| at(Stage::SyncActive, error))?;
        Ok(())
    }
}

fn exists(path: &Path) -> io::Result<bool> {
    match fs::symlink_metadata(path) {
        Ok(_) => Ok(true),
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(false),
        Err(error) => Err(error),
    }
}

fn create_directory(path: &Path) -> io::Result<()> {
    match fs::create_dir(path) {
        Ok(()) => Ok(()),
        Err(error)
            if error.kind() == io::ErrorKind::AlreadyExists
                && fs::symlink_metadata(path)?.is_dir() =>
        {
            Ok(())
        }
        Err(error) => Err(error),
    }
}

fn checkpoint(
    hook: &mut impl FnMut(Checkpoint) -> io::Result<()>,
    event: Checkpoint,
    stage: Stage,
) -> Result<()> {
    hook(event).map_err(|error| at(stage, error))
}

fn persist(
    directory: &Path,
    database: &Database,
    hook: &mut impl FnMut(Checkpoint) -> io::Result<()>,
) -> Result<()> {
    let pending = directory.join(PENDING);
    // An earlier attempt may have left an incomplete file. Only the active
    // file can be opened as a database; each attempt starts a new pending file.
    match fs::remove_file(&pending) {
        Ok(()) => {}
        Err(error) if error.kind() == io::ErrorKind::NotFound => {}
        Err(error) => return Err(at(Stage::WritePending, error)),
    }
    let payload = serde_json::to_vec(database)
        .map_err(|_| at(Stage::WritePending, invalid("encode-database")))?;
    let mut file = File::create_new(&pending).map_err(|error| at(Stage::WritePending, error))?;
    file.write_all(MAGIC)
        .map_err(|error| at(Stage::WritePending, error))?;
    checkpoint(hook, Checkpoint::WriteStarted, Stage::WritePending)?;
    file.write_all(&sha256(&payload))
        .and_then(|_| file.write_all(&payload))
        .and_then(|_| file.sync_all())
        .map_err(|error| at(Stage::WritePending, error))?;
    drop(file);
    let verified = read_database(&pending).map_err(|error| at(Stage::VerifyPending, error))?;
    if verified != *database {
        return Err(at(
            Stage::VerifyPending,
            invalid("pending-database-differs"),
        ));
    }
    checkpoint(hook, Checkpoint::Verified, Stage::VerifyPending)?;
    checkpoint(hook, Checkpoint::BeforeActivate, Stage::Activate)?;
    atomic_replace(&pending, &directory.join(ACTIVE)).map_err(|error| at(Stage::Activate, error))
}

fn read_database(path: &Path) -> std::result::Result<Database, Failure> {
    if !fs::symlink_metadata(path)?.is_file() {
        return Err(invalid("database-not-regular"));
    }
    let bytes = fs::read(path)?;
    let contents = bytes
        .strip_prefix(MAGIC)
        .ok_or_else(|| invalid("invalid-database-header"))?;
    let (digest, payload) = contents
        .split_at_checked(32)
        .ok_or_else(|| invalid("short-database"))?;
    if digest != sha256(payload) {
        return Err(invalid("database-checksum"));
    }
    let database: Database =
        serde_json::from_slice(payload).map_err(|_| invalid("invalid-database-payload"))?;
    if database.format != FORMAT {
        return Err(invalid("unsupported-database-format"));
    }
    database.library.validate()?;
    Ok(database)
}

#[cfg(unix)]
fn atomic_replace(source: &Path, target: &Path) -> io::Result<()> {
    fs::rename(source, target)
}

#[cfg(unix)]
fn sync_directory(path: &Path) -> io::Result<()> {
    File::open(path)?.sync_all()
}

#[cfg(windows)]
fn atomic_replace(source: &Path, target: &Path) -> io::Result<()> {
    use std::os::windows::ffi::OsStrExt;
    use windows_sys::Win32::Storage::FileSystem::{
        MoveFileExW, MOVEFILE_REPLACE_EXISTING, MOVEFILE_WRITE_THROUGH,
    };

    let source: Vec<u16> = source.as_os_str().encode_wide().chain([0]).collect();
    let target: Vec<u16> = target.as_os_str().encode_wide().chain([0]).collect();
    // Both paths are local to the same directory. The caller has already
    // synced and closed the source file.
    let flags = MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH;
    if unsafe { MoveFileExW(source.as_ptr(), target.as_ptr(), flags) } == 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(())
}

#[cfg(windows)]
fn sync_directory(_path: &Path) -> io::Result<()> {
    // Publication uses MoveFileExW with WRITE_THROUGH on Windows.
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::leveldb::tests::fixture;
    use std::process::Command;
    use std::sync::atomic::{AtomicUsize, Ordering};

    const ROWS: &[(&str, &str)] = &[
        ("\u{1}/tick", "400"),
        ("", "399"),
        ("\u{1}/db_type", "userdb"),
        ("gong yuan \t公园", "c=0 d=0.25 t=12"),
        ("hai \t还", "c=2147483647 d=0.1234567890123456 t=200"),
        ("huan \t还", "c=-2147483648 d=0.3 t=300"),
    ];
    const CHECKPOINTS: [Checkpoint; 6] = [
        Checkpoint::DiscoveredLegacy,
        Checkpoint::WriteStarted,
        Checkpoint::Verified,
        Checkpoint::BeforeActivate,
        Checkpoint::Renamed,
        Checkpoint::Activated,
    ];

    struct Scratch(PathBuf);

    impl Scratch {
        fn new() -> Self {
            static NEXT: AtomicUsize = AtomicUsize::new(0);
            let path = std::env::temp_dir().join(format!(
                "study-userdb-{}-{}",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
            fs::create_dir(&path).unwrap();
            Self(path)
        }

        fn legacy(&self) -> PathBuf {
            self.0.join(LEGACY_DB_NAME)
        }

        fn active(&self) -> PathBuf {
            self.0.join(DIRECTORY).join(ACTIVE)
        }
    }

    impl Drop for Scratch {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    fn park() -> Key {
        Key {
            word: "公园".into(),
            reading: "gong yuan".into(),
        }
    }

    fn verify_retry(scratch: &Scratch, phase: Checkpoint, source: &crate::LegacySnapshot) {
        let activated = matches!(phase, Checkpoint::Renamed | Checkpoint::Activated);
        assert_eq!(scratch.active().is_file(), activated);
        assert_eq!(&read_legacy(&scratch.legacy()).unwrap(), source);
        if activated {
            // Removing access to the old view must not prevent a restart.
            fs::write(scratch.legacy().join("CURRENT"), b"broken").unwrap();
        }
        let mut store = UserStore::open(&scratch.0).unwrap();
        assert_eq!(store.legacy_source_sha256(), Some(source.sha256));
        assert_eq!(store.library(), &source.library);
        store.learn(park()).unwrap();
        drop(store);
        let store = UserStore::open(&scratch.0).unwrap();
        assert_eq!(store.library().tick, source.library.tick + 1);
        assert_eq!(store.library().entry(&park()).unwrap().commits, 1);
    }

    #[test]
    fn storage_full_is_retryable_at_each_checkpoint() {
        for phase in CHECKPOINTS {
            let scratch = Scratch::new();
            fixture(&scratch.legacy(), ROWS);
            let source = read_legacy(&scratch.legacy()).unwrap();
            let result = UserStore::open_with(&scratch.0, &mut |event| {
                if event == phase {
                    return Err(io::Error::from(io::ErrorKind::StorageFull));
                }
                Ok(())
            });
            assert_eq!(
                result.err().unwrap().failure,
                Failure::Io(io::ErrorKind::StorageFull)
            );
            verify_retry(&scratch, phase, &source);
        }
    }

    #[test]
    fn migration_child() {
        let Some(root) = std::env::var_os("STUDY_USERDB_CRASH_ROOT") else {
            return;
        };
        let phase = std::env::var("STUDY_USERDB_CRASH_PHASE").unwrap();
        UserStore::open_with(Path::new(&root), &mut |event| {
            if format!("{event:?}") == phase {
                std::process::exit(86);
            }
            Ok(())
        })
        .unwrap();
        panic!("checkpoint was not reached");
    }

    #[test]
    fn abrupt_process_exit_is_retryable_at_each_checkpoint() {
        for phase in CHECKPOINTS {
            let scratch = Scratch::new();
            fixture(&scratch.legacy(), ROWS);
            let source = read_legacy(&scratch.legacy()).unwrap();
            let child = Command::new(std::env::current_exe().unwrap())
                .args(["--exact", "storage::tests::migration_child"])
                .env("STUDY_USERDB_CRASH_ROOT", &scratch.0)
                .env("STUDY_USERDB_CRASH_PHASE", format!("{phase:?}"))
                .output()
                .unwrap();
            assert_eq!(child.status.code(), Some(86), "{phase:?}: {child:?}");
            verify_retry(&scratch, phase, &source);
        }
    }

    #[test]
    fn initialization_and_later_writes_share_the_exclusive_lock() {
        let scratch = Scratch::new();
        fixture(&scratch.legacy(), ROWS);
        let assert_busy = || {
            let error = std::thread::scope(|scope| {
                scope
                    .spawn(|| UserStore::open(&scratch.0).err().unwrap())
                    .join()
                    .unwrap()
            });
            assert_eq!((error.stage, error.failure), (Stage::Lock, Failure::Busy));
        };
        let store = UserStore::open_with(&scratch.0, &mut |phase| {
            if phase == Checkpoint::DiscoveredLegacy {
                assert_busy();
                assert!(!scratch.active().exists());
            }
            Ok(())
        })
        .unwrap();
        assert_busy();
        drop(store);
        assert!(UserStore::open(&scratch.0).is_ok());
    }

    #[test]
    fn a_bad_old_or_active_database_fails_closed() {
        let scratch = Scratch::new();
        fs::create_dir(scratch.legacy()).unwrap();
        let error = UserStore::open(&scratch.0).err().unwrap();
        assert_eq!(error.stage, Stage::ReadLegacy);
        assert!(!scratch.active().exists());
        fs::remove_dir(scratch.legacy()).unwrap();
        let store = UserStore::open(&scratch.0).unwrap();
        assert_eq!(store.library(), &Library::default());
        assert_eq!(store.legacy_source_sha256(), None);
        drop(store);
        fixture(&scratch.legacy(), ROWS);
        fs::write(scratch.active(), b"broken").unwrap();
        let error = UserStore::open(&scratch.0).err().unwrap();
        assert_eq!(error.stage, Stage::OpenActive);
        assert_eq!(fs::read(scratch.active()).unwrap(), b"broken");
    }

    #[test]
    fn learning_saturates_counts_and_preserves_distinct_readings() {
        let scratch = Scratch::new();
        fixture(&scratch.legacy(), ROWS);
        let mut store = UserStore::open(&scratch.0).unwrap();
        let hai = Key {
            reading: "hai".into(),
            word: "还".into(),
        };
        let huan = Key {
            reading: "huan".into(),
            word: "还".into(),
        };
        assert_eq!(store.library().entry(&huan).unwrap().commits, i32::MIN);
        assert_eq!(store.library().personalization_score(&huan), 0.0);
        store.learn(hai.clone()).unwrap();
        assert_eq!(store.library().entry(&hai).unwrap().commits, i32::MAX);
        assert_eq!(store.library().entry(&huan).unwrap().commits, i32::MIN);
        store.learn(huan.clone()).unwrap();
        assert_eq!(store.library().entry(&huan).unwrap().commits, i32::MAX);
        assert_eq!(store.library().entry(&hai).unwrap().tick, 401);
        assert_eq!(store.library().entry(&huan).unwrap().tick, 402);
        assert_eq!(store.library().legacy_metadata["/tick"], "400");
        assert!(store.forget(&hai).unwrap());
        assert!(!store.forget(&hai).unwrap());
        drop(store);
        let store = UserStore::open(&scratch.0).unwrap();
        assert_eq!(store.library().tick, 402);
        assert_eq!(store.library().entry(&hai).unwrap().commits, -i32::MAX);
        assert_eq!(store.library().entry(&huan).unwrap().commits, i32::MAX);
    }

    #[test]
    fn score_depends_on_both_history_fields() {
        let mut library = Library {
            tick: 400,
            ..Library::default()
        };
        let key = park();
        library.entries.push(Entry {
            key: key.clone(),
            commits: 2,
            weight: 1.0,
            tick: 350,
        });
        let old = library.personalization_score(&key);
        library.entries[0].tick = 400;
        let recent = library.personalization_score(&key);
        assert!(recent > old);
        library.entries[0].weight = 2.0;
        assert!(library.personalization_score(&key) > recent);
    }
}
