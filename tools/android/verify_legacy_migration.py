"""Compare synthetic databases against the old LevelDB iterator on private copies."""
# SPDX-License-Identifier: GPL-3.0-or-later
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import ZipFile

DB_NAME = "cedict_study.userdb"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def hashes(directory):
    return {path.name: digest(path) for path in sorted(directory.iterdir())}


def unpack(archive, output, cases):
    with ZipFile(archive) as source:
        for case in cases:
            target = output / case / DB_NAME
            target.mkdir(parents=True)
            for entry in source.namelist():
                group, _, name = entry.partition("/")
                if group == case and re.fullmatch(r"CURRENT|MANIFEST-[0-9]+|[0-9]+\.(?:ldb|sst|log)", name):
                    (target / name).write_bytes(source.read(entry))
            require((target / "CURRENT").is_file(), f"Missing Android fixture: {case}")


def old_library(raw):
    """Decode fields emitted by the pinned Rime writer using its numeric range rules."""
    metadata, entries, empty_tick = {}, [], None
    for line in raw.splitlines():
        key, value = (bytes.fromhex(column).decode("utf-8") for column in line.split("\t"))
        if not key:
            empty_tick = value
        elif key.startswith("\x01"):
            metadata[key[1:]] = value
        else:
            reading, word = key.split("\t")
            fields = dict(item.split("=", 1) for item in value.split())
            commits = int(fields["c"])
            tick = int(fields["t"])
            require(-(1 << 31) <= commits < (1 << 31) and 0 <= tick < (1 << 64), "Out of range legacy value")
            entries.append({"key": {"reading": reading.rstrip(" "), "word": word},
                            "commits": commits, "weight": min(10000.0, float(fields["d"])), "tick": tick})
    entries.sort(key=lambda row: (row["key"]["reading"], row["key"]["word"]))
    return {"tick": int(metadata.get("/tick", empty_tick or "0")), "entries": entries,
            "legacy_metadata": metadata, "legacy_empty_key_tick": empty_tick}


def verify(args):
    out = args.output.resolve()
    out.mkdir(parents=True)
    m0_cases = ("empty", "learned")
    history_cases = ("older", "recent", "paused")
    unpack(args.baseline, out, m0_cases)
    unpack(args.histories, out, history_cases)
    migrator = str(args.migrator.resolve())

    def reference(mode, path):
        if args.wsl:
            linux_path = subprocess.check_output(
                ["wsl.exe", "--exec", "wslpath", "-a", str(path)], text=True, encoding="utf-8").strip()
            command = ["wsl.exe", "--user", "root", "--exec", args.reference, mode, linux_path]
        else:
            command = [str(Path(args.reference).resolve()), mode, str(path)]
        return subprocess.check_output(command, text=True, encoding="utf-8")

    for case in ("wal", "table"):
        root = out / case
        root.mkdir()
        reference(case, root / DB_NAME)
    # Cut the newest WAL inside the last write batch. The previous fragmented
    # batch must survive and the /tick update in the torn batch must disappear.
    torn = out / "torn" / DB_NAME
    shutil.copytree(out / "table" / DB_NAME, torn)
    latest = max(torn.glob("*.log"), key=lambda path: int(path.stem))
    with latest.open("r+b") as log:
        remaining = log.seek(0, 2) - 7
        require(remaining > 0, "Missing final WAL batch")
        log.truncate(remaining)

    results, views, scores = {}, {}, {}
    for case in (*m0_cases, *history_cases, "wal", "table", "torn"):
        root = out / case
        source = root / DB_NAME
        original = hashes(source)
        reference_copy = out / "reference" / case
        shutil.copytree(source, reference_copy)
        expected = old_library(reference("dump", reference_copy))
        observed = json.loads(subprocess.check_output([migrator, "inspect", source]))
        require(expected == observed["library"], f"Different logical view: {case}")
        for _ in range(2):
            actual = json.loads(subprocess.check_output([migrator, "activate", root]))
            require(actual == observed, f"Different active database: {case}")
        require(original == hashes(source), f"Source bytes changed: {case}")
        views[case] = expected
        scores[case] = observed["scores"]
        results[case] = {
            "legacyFiles": original, "entries": len(expected["entries"]), "tick": expected["tick"],
            "legacySha256": bytes(observed["sha256"]).hex(),
            "logicalSha256": hashlib.sha256(
                json.dumps(expected, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
            ).hexdigest(),
            "forgotten": sum(row["commits"] < 0 for row in expected["entries"]),
        }

    def entry(case, reading, word):
        return next((row for row in views[case]["entries"] if row["key"] == {
            "reading": reading, "word": word}), None)

    require(views["empty"]["entries"] == [], "Empty fixture contains user entries")
    require(entry("learned", "ni hao", "拟好")["commits"] == 1, "Missing Android custom phrase")
    require(entry("learned", "hai", "还")["commits"] == entry("learned", "huan", "还")["commits"] == 1,
            "Missing Android polyphonic pair")
    require(entry("learned", "gong yuan", "公园")["commits"] < 0, "Missing Android forgotten record")
    require(views["older"] == views["paused"], "Pausing learning altered the logical library")
    old, recent = (entry(case, "gong yuan", "公园") for case in ("older", "recent"))
    require(old["commits"] == recent["commits"] == 2 and
            old["weight"] != recent["weight"] and old["tick"] != recent["tick"],
            "History fixtures must share count and differ in both history values")
    history = {}
    for case, record in (("older", old), ("recent", recent)):
        index = views[case]["entries"].index(record)
        history[case] = {**record, "score": scores[case][index]}
    require(history["recent"]["score"] > history["older"]["score"],
            "Migrated history does not affect the Rust score")
    require(not any(name.endswith(".ldb") for name in results["wal"]["legacyFiles"]),
            "WAL-only case contains a table")
    require(any(name.endswith(".ldb") for name in results["table"]["legacyFiles"]),
            "Compacted case contains no table")
    for case in ("wal", "table", "torn"):
        require(entry(case, "ming chao", "明朝") is None, "A physical tombstone was resurrected")
        require(entry(case, "gong yuan", "公园")["commits"] == -8, "An older value won over a WAL update")
        require(entry(case, "hai", "还")["weight"] == 10000.0, "Old weight clamp was lost")
        require(any(len(row["key"]["word"]) == 22000 for row in views[case]["entries"]),
                "Complete fragmented WAL batch was lost")
    require(views["torn"]["tick"] == 400 and entry("torn", "ce shi", "测试") is None,
            "Part of a torn batch survived")
    require(views["table"]["tick"] == 410 and entry("table", "ce shi", "测试") is not None,
            "Complete final batch was lost")

    rejected = {}
    for kind in ("missing-table", "corrupt-table", "corrupt-wal", "invalid-current"):
        root = out / kind
        source = root / DB_NAME
        shutil.copytree(out / "table" / DB_NAME, source)
        if kind == "missing-table":
            next(source.glob("*.ldb")).unlink()
        elif kind == "invalid-current":
            (source / "CURRENT").write_bytes(b"../MANIFEST-000001\n")
        else:
            extension = "*.ldb" if kind == "corrupt-table" else "*.log"
            target = max(source.glob(extension), key=lambda path: path.stat().st_size)
            with target.open("r+b") as stream:
                first = stream.read(1)
                stream.seek(0)
                stream.write(bytes([first[0] ^ 1]))
        original = hashes(source)
        result = subprocess.run([migrator, "activate", root], capture_output=True, text=True, encoding="utf-8")
        require(result.returncode == 1 and "ReadLegacy" in result.stderr, f"Corruption was accepted: {kind}")
        require(not (root / "rust-userdb" / "active.db").exists(), f"Activated a corrupt fixture: {kind}")
        require(original == hashes(source), f"Corrupt source was modified: {kind}")
        rejected[kind] = result.stderr.strip()

    reference_sha = digest(Path(args.reference)) if not args.wsl else subprocess.check_output(
        ["wsl.exe", "--exec", "sha256sum", "--", args.reference], text=True, encoding="utf-8").split()[0]
    report = {"baselineArchiveSha256": digest(args.baseline), "historyArchiveSha256": digest(args.histories),
              "rustHostSha256": digest(args.migrator), "referenceSha256": reference_sha, "cases": results,
              "historyComparison": history, "rejected": rejected}
    (out / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for case, result in results.items():
        print(case, result["entries"], result["tick"], result["forgotten"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", required=True, type=Path)
    parser.add_argument("--histories", required=True, type=Path)
    parser.add_argument("--reference", required=True)
    parser.add_argument("--wsl", action="store_true", help="Run the reference binary in WSL")
    parser.add_argument("--migrator", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path, help="A new evidence directory")
    verify(parser.parse_args())
