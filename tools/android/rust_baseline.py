"""Prepare and summarize synthetic replay tasks for the pinned Android Rime engine."""
# SPDX-License-Identifier: GPL-3.0-or-later
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
from statistics import mean
import sys
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.android.common import CACHE, ROOT, digest, json_write

BASELINE = "93fee9d5f73699af2e99035dc61327d0401993cc"
SNAPSHOT = ROOT / "data/lexicon-expansion/android-runtime"
TASK_ASSET = "generated/rust-baseline-tasks.json"
SCHEMAS = ("study", "study_double_pinyin", "study_flypy")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def tasks():
    cases = (SNAPSHOT / "engine-cases.json").read_bytes()
    details = (SNAPSHOT / "word-details.jsonl").read_bytes()
    lock = json.loads((SNAPSHOT / "snapshot.json").read_bytes())
    for name, data in (("engine-cases.json", cases), ("word-details.jsonl", details)):
        require(lock["files"][name] == sha(data), f"Snapshot mismatch: {name}")
    readings = defaultdict(set)
    for line in details.splitlines():
        row = json.loads(line)
        readings[row["chinese"], row["senses"][0]["english"]].add(row["reading"])
    result = []
    for index, row in enumerate(json.loads(cases), 1):
        codes = readings[row["chinese"], row["english"]]
        require(len(codes) == 1, f"Case {index} needs an explicit reference reading")
        result.append(dict(row, id=f"lexicon-{index:03}", reading=next(iter(codes))))

    def add(label, word, reading, coverage, inputs, **extra):
        for schema, keys in zip(SCHEMAS, inputs, strict=True):
            if keys:
                result.append(dict(id=f"{label}-{schema}", schema=schema, input=keys,
                                   chinese=word, reading=reading, coverage=coverage, **extra))

    add("xian", "西安", "xi an", "separator", ("xi'an", None, None))
    add("nv", "女", "nv", "alias", ("nv", "nv", "nv"))
    add("nihao", "你好", "ni hao", "initials", ("nh", "nh", "nh"))
    add("xianzai-full", "现在", "xian zai", "full-code", (None, "xmzl", "xmzd"))
    add("xianzai-short", "现在", "xian zai", "initials", (None, "xz", "xz"))
    add("xianzai-separated", "现在", "xian zai", "separator", (None, "x'z", "x'z"))
    add("mingchao-history", "明朝", "ming chao", "homophones", ("mingchao", "myik", "mkic"))
    add("mingchao-game", "鸣潮", "ming chao", "homophones", ("mingchao", "myik", "mkic"))
    add("nihao-custom", "拟好", "ni hao", "user-phrase", ("nihao", "nihk", "nihc"))
    add("rangni-direct", "让你", "rang ni", "mixed-code", (None, "rhn", "rhn"))
    add("rangni-segments", "让你", "rang ni", "segments", (None, "rhn", "rhn"),
        segments=[{"chinese": "让", "reading": "rang"}, {"chinese": "你", "reading": "ni"}])
    sentence = ("我今天想去公园", "wo jin tian xiang qu gong yuan")
    keys = ("wojintianxiangqugongyuan", "wojntmxdqugsyr", "wojbtmxlqugsyr")
    add("park-sentence", *sentence, "long-sentence", keys)
    add("park-sentence-segments", *sentence, "long-sentence-segments", keys, segments=[
        {"chinese": word, "reading": reading}
        for word, reading in (("我", "wo"), ("今天", "jin tian"), ("想", "xiang"), ("去", "qu"), ("公园", "gong yuan"))
    ])
    return {"baseline": BASELINE, "pageSize": 9, "pageLimit": 100, "tasks": result}


def prepare():
    asset = ROOT / "android/app/src/androidTest/assets" / TASK_ASSET
    data = tasks()
    json_write(asset, data)
    print(f"{len(data['tasks'])} tasks; SHA-256 {digest(asset)}")


def summarize_rows(rows):
    successes = [r for r in rows if r["success"]]
    return {
        "tasks": len(rows),
        "first": sum(r["rank"] == 1 for r in rows),
        "firstPage": sum(r["rank"] is not None and r["rank"] <= 9 for r in rows),
        "completed": len(successes),
        "meanOperationsCompleted": mean(r["operations"] for r in successes) if successes else None,
        "operationCountsCompleted": dict(sorted(Counter(r["operations"] for r in successes).items())),
        "failedOperations": sum(r["operations"] for r in rows if not r["success"]),
    }


def report(evidence, apk, test_apk, output, receipts):
    apk_sha = digest(apk)
    receipt = json.loads((receipts / "apk-debug.json").read_bytes())
    require(receipt["gitHead"] == BASELINE and receipt["sha256"] == apk_sha, "Unrecognized baseline APK")
    assembly = json.loads((receipts / "assembly-debug.json").read_bytes())
    require(assembly["apkSha256"] == apk_sha and assembly["inputsUnchangedDuringBuild"],
            "Missing baseline assembly provenance")
    test_assembly = json.loads((receipts / "assembly-debugandroidtest.json").read_bytes())
    test_sha = digest(test_apk)
    require(test_assembly["apkSha256"] == test_sha and test_assembly["inputsUnchangedDuringBuild"],
            "Missing baseline test assembly provenance")
    patch_sha = digest(ROOT / "android/native/patches/rime-android.patch")
    with ZipFile(apk) as app, ZipFile(test_apk) as test, ZipFile(evidence) as run:
        raw_tasks = test.read("assets/" + TASK_ASSET)
        task_set = json.loads(raw_tasks)
        require(task_set == tasks(), "Unexpected task set in test APK")
        observations = json.loads(run.read("observations.json"))
        raw_manifest = app.read("assets/generated/manifest.json")
        manifest = json.loads(raw_manifest)
        require(observations["apkSha256"] == apk_sha, "Device used a different app APK")
        require(observations["tasksSha256"] == sha(raw_tasks), "Device used a different task set")
        require(observations["manifestSha256"] == sha(raw_manifest), "Device used a different resource manifest")
        raw_details = app.read("assets/generated/rime/lua/study_details.lua")
        observer = raw_details.replace(b' and ctx:get_property("study_target_english") ~= ""', b"")
        require(observations["readingObserverSha256"] == sha(observer), "Unexpected reading observer")
        require(app.read("assets/generated/notices/english/snapshot.json") == (SNAPSHOT / "snapshot.json").read_bytes(),
                "Unexpected lexicon in baseline APK")
        abi = observations["device"]["abis"][0]
        native_receipt = json.loads((receipts / "native" / abi / "receipt.json").read_bytes())
        rime = next(row for row in native_receipt["files"] if row["file"] == "libstudy_rime.so")
        require(native_receipt["patchSha256"] == patch_sha and
                rime["sha256"] == sha(app.read(f"lib/{abi}/libstudy_rime.so")), "Unexpected native Rime build")
        fixture_hashes = {}
        for state in ("empty", "learned"):
            hashes = {name.removeprefix(state + "/"): sha(run.read(name)) for name in run.namelist()
                      if name.startswith(state + "/")}
            require("CURRENT" in hashes, f"Missing {state} reference database")
            fixture_hashes[state] = hashes
        native = {name: sha(app.read(name)) for name in app.namelist() if name.startswith("lib/") and name.endswith(".so")}

    by_id = {row["id"]: row for row in task_set["tasks"]}
    require(len(by_id) == len(task_set["tasks"]), "Duplicate task identifiers")
    summaries = []
    failures = []
    for state in ("empty", "learned"):
        first, second = observations["replays"][state]
        require(first == second, f"Different replay results for {state}")
        require([row["id"] for row in first] == list(by_id), f"Incomplete replay for {state}")
        for schema in SCHEMAS:
            rows = [r for r in first if by_id[r["id"]]["schema"] == schema]
            ranked = [r for r in rows if "segments" not in by_id[r["id"]]]
            segmented = [r for r in rows if "segments" in by_id[r["id"]]]
            by_coverage = defaultdict(list)
            for row in ranked:
                by_coverage[by_id[row["id"]]["coverage"]].append(row)
            summaries.append({"state": state, "schema": schema, **summarize_rows(ranked),
                              "segmentedTasks": len(segmented),
                              "segmentedCompleted": sum(r["success"] for r in segmented),
                              "byCoverage": {label: summarize_rows(group) for label, group in by_coverage.items()}})
        failures.extend(dict(by_id[r["id"]], state=state, observation=r) for r in first
                        if not r["success"] or (r["rank"] is None and "segments" not in by_id[r["id"]]))
    json_write(output, {
        "baseline": BASELINE, "appSha256": apk_sha, "testApkSha256": test_sha,
        "evidenceSha256": digest(evidence), "tasksSha256": sha(raw_tasks),
        "manifestSha256": sha(raw_manifest), "resourceVersion": manifest["version"],
        "sourceLockSha256": digest(ROOT / "licensing/product-sources.lock.json"),
        "patchSha256": patch_sha,
        "nativeLibraries": native, "fixtureFiles": fixture_hashes,
        "engine": observations["engine"], "device": observations["device"],
        "readingObserverSha256": observations["readingObserverSha256"],
        "pageLimit": task_set["pageLimit"], "identicalReplaysPerState": 2,
        "groups": summaries, "failures": failures,
    })
    for group in summaries:
        print(group["state"], group["schema"], " ".join(
            f"{key}={group[key]}" for key in ("tasks", "first", "firstPage", "completed",
                                            "segmentedTasks", "segmentedCompleted")))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("prepare")
    summary = commands.add_parser("report")
    for name in ("evidence", "apk", "test_apk", "output"):
        summary.add_argument(name, type=Path)
    summary.add_argument("--receipts", type=Path, default=CACHE)
    args = parser.parse_args()
    if args.command == "prepare":
        prepare()
    else:
        report(args.evidence, args.apk, args.test_apk, args.output, args.receipts)
