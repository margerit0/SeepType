"""Build the Chinese-candidate coverage snapshot from the fixed translation table."""
import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import re
import sys

SNAPSHOT = Path(__file__).resolve().parent
sys.path.insert(0, str(SNAPSHOT.parents[3]))

from tools.lexicon.pipeline import atomic_write, parse_source
from tools.lexicon_expand.catalog import input_reading
from tools.lexicon_expand.common import (
    ROOT, canonical, digest, english, read_json, read_jsonl, require, word_key,
    write_json, write_jsonl,
)
from tools.lexicon_expand.integration import reading_rows
from tools.lexicon_expand.runtime import choices_from_tsv, compile_model, lua_bytes

BASE = SNAPSHOT.parent / "candidate-coverage-5000-20261206"
DICTIONARY = "runtime-preview/cedict_study.dict.yaml"
LUA = "runtime-preview/lua/lexicon.lua"
SINGLE = re.compile(r"[A-Za-z]+(?:[-'][A-Za-z]+)*")
COUNT = 5000


def sha(path):
    return digest(path.read_bytes())


def weighted_dictionary():
    weights = defaultdict(dict)
    for line in (BASE / DICTIONARY).read_text(encoding="utf-8").splitlines():
        fields = line.split("\t")
        if len(fields) == 3 and fields[2].isdigit():
            word, code, weight = fields
            weights[word][code] = int(weight)
    return weights


def load_additions(weights, previous, source_file):
    lock = read_json(SNAPSHOT / "source.json")
    table = SNAPSHOT / "mappings.tsv"
    require(sha(table) == lock["mappings_sha256"], "Translation table differs from the frozen selection")
    originals = None
    if source_file:
        require(sha(source_file) == lock["text_sha256"], "Unexpected CC-CEDICT edition")
        originals = source_file.read_text(encoding="utf-8-sig").splitlines()
    added = []
    seen = set(previous)
    with table.open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            zh, en, pinyin = row["chinese"], row["english"], row["pinyin"]
            source = parse_source(row["source_text"])
            line = int(row["source_line"])
            if originals is not None:
                require(originals[line - 1] == row["source_text"], f"Source line differs for {zh}")
            require(source["chinese"] == zh and pinyin == source["pinyin"].lower().replace("u:", "v"),
                    f"Source headword or pronunciation mismatch for {zh}")
            code = input_reading(zh, pinyin)
            require(zh not in seen and set(weights[zh]) == {code},
                    f"Existing annotation, duplicate, or ambiguous input reading for {zh}")
            seen.add(zh)
            require(int(row["weight"]) == weights[zh][code], f"Candidate weight differs for {zh}")
            require(SINGLE.fullmatch(en) and row["meaning_zh"].strip(), f"Invalid mapping for {zh}")
            english(en)
            require(row["pos"] in {"n", "v", "adj", "adv", "det", "pron", "conj", "prep", "num", "interj"},
                    f"Unknown part of speech for {zh}")
            ident = digest(canonical([zh, pinyin, en]))[:24]
            key = word_key(en)
            added.append({
                "id": "sense-coverage-" + ident, "target_id": "en-" + digest(key.encode())[:20],
                "chinese": zh, "pinyin": pinyin, "english": en, "display_english": en,
                "commit_english": en, "meaning_zh": row["meaning_zh"], "pos": row["pos"],
                "verdict": "accepted", "packs": ["chinese-candidate-coverage"],
                "method": row["selection"], "human_approved": False, "release_ready": False,
                "source": {"id": lock["source_id"], "line": line,
                           "line_sha256": digest(row["source_text"].encode())},
            })
    require(len(added) == COUNT, f"Expected {COUNT} distinct new Chinese candidates")
    return added


def build(source_file=None):
    before = read_json(BASE / "summary.json")
    for name in ("accepted-senses.jsonl", "runtime-model.json", "retained-legacy-runtime.jsonl",
                 "primary-choices.tsv", "trigger-additions.jsonl", "all-trigger-readings.jsonl", DICTIONARY):
        require(sha(BASE / name) == before["artifacts"][name], "Baseline hash mismatch: " + name)
    prior_model = read_json(BASE / "runtime-model.json")["entries"]
    old = read_jsonl(BASE / "accepted-senses.jsonl")
    weights = weighted_dictionary()
    new = load_additions(weights, prior_model, source_file)
    old_en = {word_key(s["commit_english"]) for e in prior_model.values() for s in e["senses"]}
    frequencies = Counter(word_key(s["english"]) for s in new)
    choices = choices_from_tsv(BASE / "primary-choices.tsv")
    fallbacks = read_jsonl(BASE / "retained-legacy-runtime.jsonl")
    model = compile_model(old + new, choices, fallbacks, retain_legacy_words={s["chinese"] for s in fallbacks})
    require(len(model["entries"]) == len(prior_model) + COUNT and
            all(model["entries"][zh] == entry for zh, entry in prior_model.items()), "Baseline model changed")
    raw = (BASE / "accepted-senses.jsonl").read_bytes()
    require(raw.endswith(b"\n"), "Incomplete baseline")
    write_jsonl(SNAPSHOT / "new-accepted-senses.jsonl", new)
    atomic_write(SNAPSHOT / "accepted-senses.jsonl", raw + (SNAPSHOT / "new-accepted-senses.jsonl").read_bytes())
    write_json(SNAPSHOT / "runtime-model.json", model)
    atomic_write(SNAPSHOT / LUA, lua_bytes(model))
    # All selected readings already occur in the Chinese dictionary. Its weights and order stay identical.
    for name in (DICTIONARY, "primary-choices.tsv", "retained-legacy-runtime.jsonl", "trigger-additions.jsonl"):
        atomic_write(SNAPSHOT / name, (BASE / name).read_bytes())
    previous_readings = read_jsonl(BASE / "all-trigger-readings.jsonl")
    new_readings = reading_rows(new, [], {(s["chinese"], input_reading(s["chinese"], s["pinyin"])) for s in new})
    readings = sorted(previous_readings + new_readings, key=lambda r: (r["chinese"], r["code"]))
    write_jsonl(SNAPSHOT / "all-trigger-readings.jsonl", readings)
    write_json(SNAPSHOT / "baseline-compatibility.json", {
        "all_defaults_preserved": True, "all_old_runtime_options_preserved": True,
        "checks": [{"chinese": r["chinese"], "code": r["code"]} for r in previous_readings],
        "chinese_dictionary_byte_identical": True,
    })
    write_json(SNAPSHOT / "integration-plan.json", {"baseline_directory": BASE.relative_to(ROOT).as_posix(),
               "baseline_sha256": digest(raw), "baseline_records": len(old), "new_candidates": COUNT})
    outputs = ("accepted-senses.jsonl", "new-accepted-senses.jsonl", "runtime-model.json", LUA, DICTIONARY,
               "primary-choices.tsv", "retained-legacy-runtime.jsonl", "trigger-additions.jsonl",
               "all-trigger-readings.jsonl", "baseline-compatibility.json", "integration-plan.json",
               "source.json", "mappings.tsv", "build_snapshot.py")
    summary = {
        "schema_version": 1, "status": "development-data-snapshot", "baseline_records": len(old),
        "accepted_records": len(old) + len(new), "new_adopted_records": len(new),
        "previous_runtime_chinese_entries": len(prior_model), "runtime_chinese_entries": len(model["entries"]),
        "runtime_trigger_readings": len(readings), "new_supplemental_readings": 0,
        "new_english_spellings": len(frequencies.keys() - old_en), "distinct_batch_spellings": len(frequencies),
        "candidates_using_preexisting_english": sum(n for en, n in frequencies.items() if en in old_en),
        "candidates_using_new_english": sum(n for en, n in frequencies.items() if en not in old_en),
        "baseline_byte_prefix_preserved": True, "baseline_runtime_defaults_preserved": True,
        "release_ready": False, "artifacts": {name: sha(SNAPSHOT / name) for name in outputs},
    }
    write_json(SNAPSHOT / "summary.json", summary)
    print({k: v for k, v in summary.items() if k != "artifacts"})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-file", type=Path, help="Check every frozen line against the publisher's full file")
    build(parser.parse_args().source_file)
