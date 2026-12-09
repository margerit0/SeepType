# SPDX-License-Identifier: GPL-3.0-or-later
"""Package the fixed Android M4 replay, then validate and compare the evidence."""

import argparse
from collections import defaultdict
from io import BytesIO
import json
from math import ceil
from pathlib import Path
from statistics import mean
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from tools.android.common import ROOT, digest, json_write, safe
from tools.android.prepare_chinese_index import EXACT, compile_rule, scheme_rules, spellings
from tools.android.rust_baseline import SCHEMAS, require, sha, summarize_rows, tasks

ASSET = ROOT / "android/app/src/androidTest/assets/generated/rust-m4-input.zip"
RECIPES = Path(__file__).with_name("reference") / "rust-m4-recipes.tsv"


def acceptance_tasks(reference):
    local = {schema: (ROOT / f"packaging/data/{schema}.schema.yaml").read_bytes() for schema in SCHEMAS[1:]}
    codes = {schema: [compile_rule(rule) for rule in scheme_rules(schema, local, {})] for schema in local}
    baseline_keys = {(row["schema"], row["input"], row["chinese"], row["reading"]) for row in reference}
    for line in RECIPES.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        label, coverage, words, readings = line.split("\t")
        segments = [dict(chinese=word, reading=reading)
                    for word, reading in zip(words.split("|"), readings.split("|"), strict=True)]
        word, reading = words.replace("|", ""), readings.replace("|", " ")
        for schema in SCHEMAS:
            if schema == "study":
                keys = reading.replace(" ", "")
            else:
                keys = "".join(next(code for code, kind in spellings(syllable, codes[schema]).items()
                                    if kind == EXACT and len(code) == 2) for syllable in reading.split())
            require((schema, keys, word, reading) not in baseline_keys, f"Recipe overlaps M0: {label} {schema}")
            row = dict(id=f"{label}-{schema}", coverage=coverage, schema=schema,
                       input=keys, chinese=word, reading=reading, suite="acceptance")
            if len(segments) > 1:
                row["segments"] = segments
            yield row


def prepare(fixture, baseline_report):
    pinned = json.loads(baseline_report.read_bytes())
    spec = tasks()
    reference = spec["tasks"]
    spec["tasks"] = [*(dict(row, suite="reference") for row in reference), *acceptance_tasks(reference)]
    require(len({row["id"] for row in spec["tasks"]}) == len(spec["tasks"]), "Duplicate task id")
    entries = {"tasks.json": json.dumps(spec, ensure_ascii=False).encode("utf-8")}
    require(digest(fixture) == pinned["evidenceSha256"], "Wrong M0 evidence archive")
    with ZipFile(fixture) as archive:
        for state, files in pinned["fixtureFiles"].items():
            require("CURRENT" in files, f"Missing M0 {state} fixture")
            for name, expected in files.items():
                key = f"{state}/{name}"
                value = archive.read(key)
                require(sha(value) == expected, f"Wrong fixture file: {key}")
                entries[key] = value
    safe(ASSET).parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(ASSET, "w") as archive:
        for name, data in entries.items():
            archive.writestr(ZipInfo(name), data, compress_type=ZIP_DEFLATED)
    print(f"{len(spec['tasks']) - len(reference)} acceptance, {len(reference)} M0 tasks. SHA-256 {digest(ASSET)}")


def percentiles(values):
    ordered = sorted(values)
    return {"samples": len(ordered), **{
        f"p{p}": round(ordered[ceil(len(ordered) * p / 100) - 1] / 1_000_000, 3) for p in (50, 95, 99)
    }}


def outcomes(rows):
    return [{key: value for key, value in row.items() if key != "keyNanos"} for row in rows]


def compare(before_path, after_path, old_apk, new_apk, test_apk, output):
    reports = [json.loads(path.read_bytes()) for path in (before_path, after_path)]
    with ZipFile(test_apk) as test:
        bundle = test.read(f"assets/generated/{ASSET.name}")
    with ZipFile(BytesIO(bundle)) as archive:
        spec = json.loads(archive.read("tasks.json"))
    reference = tasks()["tasks"]
    require(spec["tasks"] == [*(dict(row, suite="reference") for row in reference), *acceptance_tasks(reference)],
            "Undeclared replay tasks in test APK")
    by_id = {row["id"]: row for row in spec["tasks"]}
    expected_task_ids = list(by_id)
    dictionaries = []
    for run, apk, engine in zip(reports, (old_apk, new_apk), ("Rime", "Rust"), strict=True):
        require("Rust" in run["engine"] and ("Rime" in run["engine"]) == (engine == "Rime"),
                f"Expected {engine}: {run['engine']}")
        require(run["apkSha256"] == digest(apk) and run["testApkSha256"] == digest(test_apk)
                and run["inputSha256"] == sha(bundle), "Installed APK or input mismatch")
        with ZipFile(apk) as bundle_apk:
            raw_manifest = bundle_apk.read("assets/generated/manifest.json")
            require(run["manifestSha256"] == sha(raw_manifest), "Deployed manifest mismatch")
            manifest = json.loads(raw_manifest)
            dictionaries.append([manifest[key] for key in ("chineseSnapshot", "windowsLexiconCommit", "offlineNames")]
                                + [bundle_apk.read("assets/generated/notices/english/snapshot.json")])
            if engine == "Rime":
                details = bundle_apk.read("assets/generated/rime/lua/study_details.lua")
                observer = details.replace(b' and ctx:get_property("study_target_english") ~= ""', b"")
                require(run["readingObserverSha256"] == sha(observer), "Legacy reading observer mismatch")
        for state in ("empty", "learned"):
            first, second = run["states"][state]
            require([row["id"] for row in first] == expected_task_ids, f"Incomplete {engine} {state} replay")
            require(outcomes(first) == outcomes(second), f"Nonrepeatable {engine} {state} replay")
            for row in first + second:
                require(len(row["keyNanos"]) <= len(by_id[row["id"]]["input"])
                        and all(nanos >= 0 for nanos in row["keyNanos"]), "Invalid key sample")
    require(all(reports[0][key] == reports[1][key] for key in ("fingerprint", "abi")), "Device mismatch")
    require(dictionaries[0] == dictionaries[1], "Different dictionary snapshots")

    summaries, differences = [], []
    for state in ("empty", "learned"):
        grouped = defaultdict(list)
        matched_replays = list(zip(*(run["states"][state] for run in reports), strict=True))
        for left, right in zip(*matched_replays[0], strict=True):
            task = by_id[left["id"]]
            grouped[task["suite"], task["schema"]].append((left, right, task))
            fields = ("rank", "success", "operations", "reason", "firstPage")
            if any(left[key] != right[key] for key in fields):
                differences.append({"state": state, **task, **{
                    name: {key: row[key] for key in fields}
                    for name, row in zip(("old", "new"), (left, right), strict=True)
                }})
        timing_lookup = [{row["id"]: row for row in rows} for pair in matched_replays for rows in pair]
        for (suite, schema), group in sorted(grouped.items()):
            full = [item for item in group if "segments" not in item[2]]
            segmented = [item for item in group if "segments" in item[2]]
            comparison = {"suite": suite, "state": state, "schema": schema}
            comparison["segments"] = {"tasks": len(segmented)}
            for index, label in enumerate(("old", "new")):
                comparison[label] = summarize_rows([pair[index] for pair in full])
                comparison["segments"][label] = summarize_rows([pair[index] for pair in segmented])
                comparison[label]["keyJniMs"] = percentiles([
                    nanos for _, _, task in group for run in timing_lookup[index::2]
                    for nanos in run[task["id"]]["keyNanos"]
                ])
            for name, items in (("complete", full), ("segments", segmented)):
                operation_deltas = [new["operations"] - old["operations"]
                                    for old, new, _ in items if old["success"] and new["success"]]
                comparison[name + "PairedOperations"] = {
                    "samples": len(operation_deltas),
                    "meanDelta": mean(operation_deltas) if operation_deltas else None,
                    "improved": sum(delta < 0 for delta in operation_deltas),
                    "regressed": sum(delta > 0 for delta in operation_deltas),
                }
            if suite == "acceptance":
                old, new = comparison["old"], comparison["new"]
                comparison["gates"] = {
                    "first": (new["first"] - old["first"]) * 100 >= -5 * len(full),
                    "firstPage": (new["firstPage"] - old["firstPage"]) * 100 >= -5 * len(full),
                    "complete": new["completed"] * 100 >= 95 * len(full),
                    "segments": comparison["segments"]["new"]["completed"] * 100 >= 95 * len(segmented),
                    **{name + "Operations": comparison[name + "PairedOperations"]["meanDelta"] is not None
                       and comparison[name + "PairedOperations"]["meanDelta"] <= 0
                       for name in ("complete", "segments")},
                }
            summaries.append(comparison)
    acceptance = [group for group in summaries if group["suite"] == "acceptance"]
    equal_weight = {
        label: {metric: mean(group[label][metric] / group[label]["tasks"] for group in acceptance)
                for metric in ("first", "firstPage", "completed")} | {
                    "segmentsCompleted": mean(group["segments"][label]["completed"] / group["segments"]["tasks"]
                                              for group in acceptance)}
        for label in ("old", "new")
    }
    json_write(output, {"inputSha256": sha(bundle), "equalWeightAcceptanceRates": equal_weight,
                        "acceptancePassed": all(all(group["gates"].values()) for group in acceptance),
                        "engines": [{key: value for key, value in run.items() if key != "states"} for run in reports],
                        "groups": summaries, "differences": differences})
    for group in summaries:
        print(group["suite"], group["state"], group["schema"],
              "-".join(str(group["old"][key]) + "/" + str(group["new"][key]) for key in ("first", "firstPage", "completed")),
              f"segments {group['segments']['old']['completed']}/{group['segments']['new']['completed']}",
              group.get("gates", ""))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    inputs = commands.add_parser("prepare")
    inputs.add_argument("fixture", type=Path)
    inputs.add_argument("baseline_report", type=Path)
    output = commands.add_parser("compare")
    for arg in ("before_path", "after_path", "old_apk", "new_apk", "test_apk", "output"):
        output.add_argument(arg, type=Path)
    args = vars(parser.parse_args())
    command = args.pop("command")
    (prepare if command == "prepare" else compare)(**args)
