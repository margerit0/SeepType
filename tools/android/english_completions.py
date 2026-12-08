"""Export an English candidate index from pinned vocabulary and AI hotwords."""

import csv
from functools import lru_cache
import io
import json
import re

from tools.android.common import ROOT, digest
from tools.dictionary.wordfreq import frequency_groups

ASSET = "rime/english-completions.tsv"
AI_HOTWORDS = ROOT / "android/rime/ai-hotwords.txt"
# Place topical completions among familiar vocabulary, using wordfreq's rank scale.
AI_HOTWORD_RANK = 450
ENGLISH_FREQUENCIES = {
    "source_file": "wordfreq-3.1.1/wordfreq/data/large_en.msgpack.gz",
    "source_sha256": "dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c",
}
SINGLE_WORD = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)*")
HOTWORD = re.compile(r"[A-Za-z]+(?:[ .-][A-Za-z]+)*")
HOTWORD_SEPARATORS = str.maketrans("", "", " .-")


@lru_cache(maxsize=1)
def build_index():
    expansion = ROOT / "data/lexicon-expansion"
    sources = json.loads((expansion / "sources.lock.json").read_bytes())["sources"]
    cefr = next(item for item in sources if item["id"] == "cefrj-1.5-d4e45b75")
    path = ROOT / cefr["local_file"]
    if digest(path) != cefr["local_sha256"]:
        raise ValueError("Pinned CEFR-J wordlist changed")
    rows = csv.DictReader(io.StringIO(path.read_bytes().decode("utf-8-sig"), newline=""))
    words = {part.lower() for row in rows for variant in row["headword"].split("/")
             if SINGLE_WORD.fullmatch(part := variant.strip())}
    wordfreq = json.loads((ROOT / "data/chinese/sources.lock.json").read_bytes())["wordfreq"]
    ranks = {}
    groups = frequency_groups({**wordfreq, **ENGLISH_FREQUENCIES})
    for rank, group in enumerate(groups):
        for word in group:
            if word in words:
                ranks[word] = rank
    entries = {word: str(ranks.get(word, len(groups))) for word in words}
    for line in AI_HOTWORDS.read_text(encoding="ascii").splitlines():
        if not line or line.startswith("#"):
            continue
        if not HOTWORD.fullmatch(line):
            raise ValueError(f"Invalid AI hotword: {line!r}")
        key = line.lower().translate(HOTWORD_SEPARATORS)
        if key in entries:
            raise ValueError(f"Duplicate English candidate key: {key}")
        entries[key] = f"{AI_HOTWORD_RANK}\t{line}"
    return "".join(f"{key}\t{entries[key]}\n" for key in sorted(entries)).encode("ascii")
