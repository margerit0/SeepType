# SPDX-License-Identifier: GPL-3.0-or-later
"""Compile the Android Chinese dictionaries and spelling rules for study-chinese."""
from __future__ import annotations

import argparse
import csv
import io
import json
from pathlib import Path
import re
import struct
import tarfile

import yaml

from tools.android.common import CACHE, DOWNLOADS, ROOT, fetch, json_write, write
from tools.android.offline_names import load_names
from tools.android.prepare_data import SCHEME_PATCHES, SCHEMES, SNAPSHOT, load_snapshot, sha

MAGIC = b"STUDYHAN"
VERSION = 1
SPELLING = re.compile(r"[a-z]+")
EXACT, ALIAS, INITIAL, COMPLETION = range(4)


def luna_sources():
    lock = ROOT / "licensing/product-sources.lock.json"
    source = next(item for item in json.loads(lock.read_bytes())["sources"] if item["id"] == "rime-luna-pinyin")
    files = ("luna_pinyin_simp.schema.yaml", "luna_pinyin.schema.yaml", "pinyin.yaml")
    extracted = CACHE / "src/rime-luna-pinyin"
    if all((extracted / name).is_file() for name in files):
        data = {name: (extracted / name).read_bytes() for name in files}
    else:
        archive = fetch(source["url"], DOWNLOADS / f"rime-luna-pinyin-{source['commit']}.tar.gz",
                        source["upstream_archive_sha256"])
        with tarfile.open(archive, "r:gz") as bundle:
            data = {name: bundle.extractfile(f"rime-luna-pinyin-{source['commit']}/{name}").read() for name in files}
    for name in files:
        if sha(data[name]) != source["files"][name]:
            raise ValueError(f"Unexpected full-pinyin source: {name}")
    return data


def scheme_rules(schema, local, luna):
    config = yaml.safe_load(local[schema])
    if schema == "study":
        # Follow the two pinned full-pinyin includes to the active patch list.
        config = yaml.safe_load(luna[config["__include"].removesuffix(":/") + ".yaml"])
        config = yaml.safe_load(luna[config["__include"].removesuffix(":/") + ".yaml"])
        pinyin = yaml.safe_load(luna["pinyin.yaml"])
        return [rule for patch in config["speller"]["algebra"]["__patch"]
                for rule in pinyin[patch.removeprefix("pinyin:/")]["__append"]]
    rules = config["speller"]["algebra"]
    patch = yaml.safe_load(SCHEME_PATCHES[schema])["patch"]
    return [*rules[:-1], patch["speller/algebra/@before last"], rules[-1], patch["speller/algebra/@last"]]


def compile_rule(rule):
    operation, pattern, replacement = (rule.split("/") + [""])[:3]
    if operation == "xlit":
        return operation, str.maketrans(pattern, replacement), ""
    if operation not in {"erase", "xform", "derive", "abbrev", "fuzz"}:
        raise ValueError(f"Unsupported spelling rule: {rule}")
    replacement = re.sub(r"\$(\d+)", r"\\g<\1>", replacement)
    return operation, re.compile(pattern), replacement


def spellings(syllable, rules):
    forms = {syllable: EXACT}
    for operation, pattern, replacement in rules:
        if operation in {"erase", "xform", "xlit"}:
            updated = {}
        else:
            updated = forms.copy()
        for code, kind in forms.items():
            if operation == "erase" and pattern.search(code):
                continue
            if operation == "xlit":
                result = code.translate(pattern)
            else:
                result, matched = pattern.subn(replacement, code, count=1)
                if operation in {"derive", "abbrev", "fuzz"}:
                    if not matched:
                        continue
                    kind = max(kind, ALIAS if operation == "derive" else INITIAL)
            updated[result] = min(kind, updated.get(result, INITIAL))
        forms = updated
    return forms


def scheme_mapping(syllables, rules):
    mapping = {}
    for syllable in syllables:
        forms = spellings(syllable, rules)
        # m~ is a completion-only spelling from the Android double-pinyin patch.
        if forms.pop("m~", None) is not None:
            forms.setdefault("m", COMPLETION)
        for code, kind in list(forms.items()):
            if not SPELLING.fullmatch(code):
                raise ValueError(f"Unrepresentable spelling {code!r} for {syllable}")
            if kind in (EXACT, ALIAS):
                for length in range(1, len(code)):
                    forms.setdefault(code[:length], COMPLETION)
        mapping.update(((code, syllable), kind) for code, kind in forms.items())
    return mapping


def dictionary_rows(name, data):
    lines = data.decode("utf-8").splitlines()
    for number, line in enumerate(lines[lines.index("...") + 1:], lines.index("...") + 2):
        if not line or line.startswith("#"):
            continue
        word, reading, weight = line.split("\t")
        syllables = tuple(reading.split(" "))
        if (not word or any(ord(char) < 32 for char in word)
                or not all(SPELLING.fullmatch(part) for part in syllables)
                or not weight.isascii() or not weight.isdecimal() or not 0 < int(weight) <= 0xffffffff):
            raise ValueError(f"Invalid Chinese dictionary row: {name}:{number}")
        yield (word, syllables), int(weight)


class Node:
    def __init__(self, syllable=0):
        self.syllable = syllable
        self.children = {}
        self.entries = []


def pack_index(entries, definitions, mappings, syllables):
    def string(value):
        encoded = value.encode("utf-8")
        return struct.pack("<H", len(encoded)) + encoded

    ids = {syllable: i for i, syllable in enumerate(syllables)}
    root = Node()
    for (word, reading), weight in sorted(entries.items(), key=lambda row: (-row[1], row[0])):
        node = root
        for syllable in map(ids.__getitem__, reading):
            if syllable not in node.children:
                node.children[syllable] = Node(syllable)
            node = node.children[syllable]
        node.entries.append(struct.pack("<I", weight) + string(word) + string(definitions.get((word, reading), "")))
    # Children of each node and dictionary rows for each reading occupy contiguous ranges.
    nodes, packed_nodes, packed_entries = [root], [], []
    entry_start = 0
    for node in nodes:
        children = [node.children[syllable] for syllable in sorted(node.children)]
        packed_nodes.append(struct.pack("<HIIII", node.syllable, len(nodes), len(children), entry_start, len(node.entries)))
        nodes.extend(children)
        packed_entries.extend(node.entries)
        entry_start += len(node.entries)
    parts = [struct.pack("<HII", len(syllables), len(nodes), len(entries)), *(string(s) for s in syllables)]
    for mapping in mappings:
        parts.append(struct.pack("<I", len(mapping)))
        parts.extend(string(code) + struct.pack("<HB", ids[syllable], kind)
                     for (code, syllable), kind in sorted(mapping.items()))
    parts.extend(packed_nodes)
    parts.extend(packed_entries)
    payload = b"".join(parts)
    return MAGIC + struct.pack("<I", VERSION) + bytes.fromhex(sha(payload)) + payload


def build_payload(snap_lock, runtime, names):
    base = runtime["cedict_study.dict.yaml"]
    dictionaries = {"cedict_study.dict.yaml": base,
                    "study_offline_names.dict.yaml": names["rime/study_offline_names.dict.yaml"]}
    for name in ("study_android.dict.yaml", "study_phrases.dict.yaml"):
        dictionaries[name] = (ROOT / "android/rime" / name).read_bytes()
    detail_rows = runtime["word-details.jsonl"]
    definitions = {}
    for line in detail_rows.splitlines():
        row = json.loads(line)
        key = row["chinese"], tuple(row["reading"].split(" "))
        if key in definitions:
            raise ValueError("Repeated Chinese definition key")
        definitions[key] = row["senses"][0]["english"]
    name_rows = list(dictionary_rows("study_offline_names.dict.yaml", dictionaries["study_offline_names.dict.yaml"]))
    name_keys = {key for key, _ in name_rows}
    for row in csv.DictReader(io.StringIO(names["notices/android-names/names.tsv"].decode("utf-8")), delimiter="\t"):
        key = row["zh"], tuple(row["pinyin"].split(" "))
        if key in name_keys and row["english"]:
            definitions.setdefault(key, row["english"])

    entries, counts = {}, {}
    for name, data in dictionaries.items():
        rows = name_rows if name == "study_offline_names.dict.yaml" else list(dictionary_rows(name, data))
        counts[name] = len(rows)
        for key, weight in rows:
            entries[key] = max(weight, entries.get(key, 0))
    if missing := definitions.keys() - entries.keys():
        raise ValueError(f"{len(missing)} Chinese definitions have no dictionary entry")
    syllables = sorted({syllable for _, reading in entries for syllable in reading})
    local = {schema: (ROOT / f"packaging/data/{schema}.schema.yaml").read_bytes() for schema in SCHEMES}
    luna = luna_sources()
    mappings = []
    for schema in SCHEMES:
        rules = [compile_rule(rule) for rule in scheme_rules(schema, local, luna)]
        mappings.append(scheme_mapping(syllables, rules))
    content = pack_index(entries, definitions, mappings, syllables)
    inputs = {**dictionaries, **luna, "snapshot.json": snap_lock, "word-details.jsonl": detail_rows,
              "android-names/names.tsv": names["notices/android-names/names.tsv"],
              "android-names/sources.json": names["notices/android-names/sources.json"],
              "licensing/product-sources.lock.json": (ROOT / "licensing/product-sources.lock.json").read_bytes(),
              "licensing/double-pinyin.lock.json": (ROOT / "licensing/double-pinyin.lock.json").read_bytes(),
              **{f"{schema}.schema.yaml": local[schema] for schema in SCHEMES},
              **{f"{schema}.custom.yaml": SCHEME_PATCHES[schema] for schema in SCHEMES}}
    manifest = {"format": VERSION, "inputs": {name: sha(data) for name, data in sorted(inputs.items())},
                "dictionaryRows": counts, "entries": len(entries), "syllables": len(syllables),
                "definitions": len(definitions), "spellings": dict(zip(SCHEMES, map(len, mappings))),
                "bytes": len(content), "sha256": sha(content)}
    return content, manifest


def prepare(output):
    _, snap_lock, runtime, _ = load_snapshot()
    names, _ = load_names(runtime["cedict_study.dict.yaml"])
    content, manifest = build_payload(snap_lock, runtime, names)
    write(output / "chinese.index", content)
    json_write(output / "chinese-index.json", manifest)
    print(f"{manifest['entries']} entries, {len(content)} bytes, SHA-256 {manifest['sha256']}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=CACHE / "rust-engine-m2")
    prepare(parser.parse_args().output)
