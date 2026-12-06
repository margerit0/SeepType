"""Exercise the new candidates and compare the same 500 full-pinyin pages before and after."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
from pathlib import Path
import shutil
import tempfile

from build_snapshot import BASE, COUNT, DICTIONARY, LUA, SINGLE, SNAPSHOT, sha, weighted_dictionary
from tools.lexicon.pipeline import atomic_write
from tools.lexicon_expand.common import CACHE, DATA, ROOT, read_json, read_jsonl, require, write_json, write_jsonl
from tools.lexicon_expand.verify_integration import allowed_annotations, exercise
from tools.packaging.engine_client import EngineProbe
from tools.packaging.package import chinese_data, source_lock
from tools.packaging.verify_double_pinyin import SCHEMAS

EXE = ROOT / ".cache/packaging/build/bin/StudyIME.EngineProbe.exe"
DLL = ROOT / ".cache/rime-build/dist/lib/rime.dll"
RESULTS = SNAPSHOT / "validation"


def prepare_workspace(work):
    files, _ = chinese_data(source_lock())
    for name, data in files.items():
        if name.startswith("data/shared/"):
            atomic_write(work / "shared" / name.removeprefix("data/shared/"), data)
    for schema in SCHEMAS:
        name = schema + ".schema.yaml"
        shutil.copyfile(ROOT / "packaging/data" / name, work / "shared" / name)
    shutil.copyfile(SNAPSHOT / DICTIONARY, work / "shared/cedict_study.dict.yaml")
    template = work / "template"
    (template / "lua").mkdir(parents=True)
    for name in ("default.custom.yaml", "rime.lua"):
        shutil.copyfile(ROOT / "packaging/data" / name, template / name)
    shutil.copyfile(ROOT / "src/study/lua/study_core.lua", template / "lua/study_core.lua")


def open_probe(work, name, snapshot, schema):
    user = work / name
    shutil.copytree(work / "template", user)
    shutil.copyfile(snapshot / LUA, user / "lua/lexicon.lua")
    probe = EngineProbe(EXE, DLL, work / "shared", user, schema=schema)
    try:
        info = probe.receive(timeout=60)
        require(info["lua_module"] and info["pointer_bits"] == 64, "Expected x64 Rime with Lua")
        probe.command("schema " + schema)
        probe.command("user_learning 0")
        probe.command("option learning_mode 1")
        probe.command("option ascii_mode 0")
        return probe, info
    except BaseException:
        probe.close()
        raise


def check_entries(work, schema, rows, model, allowed):
    probe, info = open_probe(work, schema, SNAPSHOT, schema)
    results = []
    output = RESULTS / (schema + ".jsonl")
    output.parent.mkdir(parents=True, exist_ok=True)
    try:
        with output.open("wb") as stream:
            for i, row in enumerate(rows, 1):
                result = exercise(probe, schema, row, model, allowed)
                compact = {k: result[k] for k in ("chinese", "code", "input", "candidate_index", "page",
                                                   "selected_annotation", "actual_english_commit",
                                                   "chinese_commit_matches", "passed")}
                stream.write((json.dumps(compact, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8"))
                if i % 100 == 0:
                    stream.flush()
                    print(schema, i, "/", len(rows), flush=True)
                if not result["passed"]:
                    stream.flush()
                    raise ValueError(f"{schema} {row['chinese']} {result}")
                results.append(compact)
    finally:
        probe.close()
    return {"schema": schema, "startup": info, "passed": len(results), "failed": 0,
            "first_page": sum(r["page"] == 0 for r in results),
            "checks_sha256": sha(output)}


def coverage_queries():
    candidates = [(weight, zh, code) for zh, group in weighted_dictionary().items() if len(zh) == 2
                  for code, weight in group.items() if len(code.split()) == 2]
    queries = {}
    for _, word, code in sorted(candidates, key=lambda r: (-r[0], r[1], r[2])):
        queries.setdefault(code.replace(" ", ""), word)
        if len(queries) == 500:
            break
    return queries


def pages(work, snapshot, queries):
    probe, _ = open_probe(work, "sample-" + snapshot.name, snapshot, "study")
    observed = {}
    try:
        for query in queries:
            probe.command("clear")
            page = probe.command("type " + query)
            require(page["load"] == "ready" and page["page"] == 0 and 0 < len(page["candidates"]) <= 5,
                    "Unexpected candidate page: " + query)
            observed[query] = [(c["text"], c["comment"]) for c in page["candidates"]]
    finally:
        probe.close()
    return observed


def check_coverage(work, new):
    queries = coverage_queries()
    before = pages(work, BASE, queries)
    after = pages(work, SNAPSHOT, queries)
    counts = Counter()
    detail = []
    for query in queries:
        left, right = before[query], after[query]
        require([c for c, _ in left] == [c for c, _ in right], "Changed candidate order: " + query)
        for i, ((zh, old), (_, english)) in enumerate(zip(left, right)):
            require(english == new.get(zh, old) and (zh not in new or not old),
                    "Unexpected annotation changed: " + zh)
            counts["candidate_slots"] += 1
            counts["first_slots" if i == 0 else "other_slots"] += 1
            for name, value in (("before", old), ("after", english)):
                is_word = bool(SINGLE.fullmatch(value))
                counts[name + "_words"] += is_word
                counts[name + ("_first_words" if i == 0 else "_other_words")] += is_word
        detail.append({"input": query, "before": left, "after": right})
    write_jsonl(RESULTS / "coverage-pages.jsonl", detail)
    return {"inputs": len(queries), **counts, "order_identical": True,
            "pages_sha256": sha(RESULTS / "coverage-pages.jsonl")}


def verify(activate):
    summary = read_json(SNAPSHOT / "summary.json")
    for path, expected in summary["artifacts"].items():
        require(sha(SNAPSHOT / path) == expected, "Snapshot artifact changed: " + path)
    require(sha(BASE / DICTIONARY) == sha(SNAPSHOT / DICTIONARY), "Chinese candidate dictionary changed")
    model = read_json(SNAPSHOT / "runtime-model.json")
    new = {s["chinese"]: s["english"] for s in read_jsonl(SNAPSHOT / "new-accepted-senses.jsonl")}
    rows = [r for r in read_jsonl(SNAPSHOT / "all-trigger-readings.jsonl") if r["chinese"] in new]
    require(len(new) == len(rows) == COUNT, "Incomplete coverage batch")
    allowed = allowed_annotations(model)
    RESULTS.mkdir(exist_ok=True)
    CACHE.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="candidate-validation-", dir=CACHE) as tmp:
        work = Path(tmp).resolve()
        require(work.parent == CACHE.resolve(), "Invalid temporary workspace")
        prepare_workspace(work)
        with ThreadPoolExecutor(max_workers=4) as workers:
            checks = [workers.submit(check_entries, work, s, rows, model, allowed) for s in SCHEMAS]
            comparison = workers.submit(check_coverage, work, new)
            schemes = [f.result() for f in checks]
            coverage = comparison.result()
    now = datetime.now(timezone.utc).isoformat(timespec="seconds")
    report = {
        "checked_at": now, "passed": True, "checked_new_chinese_candidates": len(new),
        "completed_checks": sum(s["passed"] for s in schemes), "schemas": schemes,
        "first_page_coverage": coverage, "snapshot_summary_sha256": sha(SNAPSHOT / "summary.json"),
        "probe_sha256": sha(EXE), "rime_sha256": sha(DLL), "verification_script_sha256": sha(Path(__file__)),
        "scope": "Isolated x64 Rime. Every new candidate was selected in Chinese and committed in English.",
    }
    write_json(SNAPSHOT / "verification.json", report)
    if activate:
        pointer = DATA / "current-development.json"
        previous = read_json(pointer)
        relative = SNAPSHOT.relative_to(ROOT).as_posix()
        require(previous["snapshot_directory"] in {BASE.relative_to(ROOT).as_posix(), relative},
                "The current development pointer has moved to a different snapshot")
        write_json(pointer, {
            "schema_version": 1, "updated_at": now, "status": "integrated-and-engine-validated-development-lexicon",
            "snapshot_directory": relative, "accepted_records": summary["accepted_records"],
            "source_candidates_integrated_this_update": len(new), "new_adopted_records": len(new),
            "duplicate_versions_merged": 0, "accepted_senses_path": relative + "/accepted-senses.jsonl",
            "runtime_model_path": relative + "/runtime-model.json", "runtime_lua_path": relative + "/" + LUA,
            "runtime_dictionary_path": relative + "/" + DICTIONARY, "verification_path": relative + "/verification.json",
            "verification_sha256": sha(SNAPSHOT / "verification.json"), "runtime_checks_passed": report["completed_checks"],
            "packaged": False, "installed": False, "release_ready": False,
        })
    print("Checks", report["completed_checks"], "first-page coverage", coverage, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--activate", action="store_true", help="Select this verified development snapshot")
    verify(parser.parse_args().activate)
