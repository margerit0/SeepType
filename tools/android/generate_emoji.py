"""Rebuild the offline Emoji index. Requires pypinyin==0.55.0 and PyYAML."""

from collections import defaultdict
from itertools import product
import re
import unicodedata
import xml.etree.ElementTree as ET

from pypinyin import lazy_pinyin
import yaml

from tools.android.common import ROOT, fetch, write


VERSION = "18.0"
CLDR = "49"
CACHE = ROOT / ".cache/emoji"
CLDR_URL = f"https://raw.githubusercontent.com/unicode-org/cldr/release-{CLDR}"
SOURCES = {
    "emoji-test.txt": (
        f"https://www.unicode.org/Public/{VERSION}.0/emoji/emoji-test.txt",
        "8f3735cda1f92a779d78af67cf86066bb1f07143dc22f2ac29394d9bc57ab21a",
    ),
    "zh.xml": (
        f"{CLDR_URL}/common/annotations/zh.xml",
        "820de5034133077d2baa31464de0c91e748ae3c659880c2918bf6a55e560a282",
    ),
    "zh-derived.xml": (
        f"{CLDR_URL}/common/annotationsDerived/zh.xml",
        "4fff4592df54051e4b8ebe49f17e3b6bd9c951303f99abeb989446b80ef64a1f",
    ),
}

# Read Latin abbreviations as letters so they have input codes in all schemes.
LETTERS = dict(zip("abcdefghijklmnopqrstuvwxyz", (
    "诶", "比", "西", "迪", "伊", "艾弗", "吉", "艾尺", "艾", "杰", "凯", "艾勒", "艾姆",
    "恩", "欧", "皮", "丘", "阿尔", "艾斯", "踢", "优", "维", "达不溜", "艾克斯", "歪", "贼德",
)))
TOKENS = dict(zip("0123456789", "零一二三四五六七八九"))
TOKENS.update({"10": "十", "18": "十八", "#": "井号", "*": "星号", **LETTERS})


def pinyin(label):
    label = unicodedata.normalize("NFKC", label).lower()
    label = re.sub(r"[a-z#*]|[0-9]+", lambda match: TOKENS[match[0]], label)
    label = re.sub(r"[^\u3400-\u9fff]", "", label)
    syllables = tuple(lazy_pinyin(label))
    if not syllables or any(not re.fullmatch(r"[a-z]+", syllable) for syllable in syllables):
        raise ValueError(f"No Mandarin reading for {label!r}: {syllables!r}")
    return syllables


def qualified_emoji(path):
    result = []
    for line in path.read_text(encoding="utf-8").splitlines():
        codepoints, _, status = line.split("#", 1)[0].partition(";")
        if status.strip() in {"fully-qualified", "component"}:
            result.append("".join(chr(int(code, 16)) for code in codepoints.split()))
    return result


def emoji_readings(emoji, sources):
    canonical = {glyph.replace("\ufe0f", ""): glyph for glyph in emoji}
    names = {}
    keywords = defaultdict(dict)
    for filename in ("zh.xml", "zh-derived.xml"):
        for node in ET.parse(sources[filename]).findall("./annotations/annotation"):
            glyph = canonical.get(node.attrib["cp"].replace("\ufe0f", ""))
            if glyph is None:
                continue
            if node.attrib.get("type") == "tts":
                names[glyph] = node.text
            elif filename == "zh.xml":
                for keyword in node.text.split("|"):
                    keyword = keyword.strip()
                    if re.fullmatch(r"[\u3400-\u9fff]{2,}", keyword):
                        keywords[keyword][glyph] = None

    readings = defaultdict(dict)
    for line in (ROOT / "tools/android/emoji_aliases.tsv").read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            label, *glyphs = line.split("\t")
            for glyph in glyphs:
                if glyph not in emoji:
                    raise ValueError(f"Unknown Emoji in alias for {label!r}: {glyph!r}")
                readings[pinyin(label)][glyph] = None
    for glyph in emoji:
        name = names[glyph]
        readings[pinyin(name)][glyph] = None
        if name.startswith("旗: "):
            readings[pinyin(name.removeprefix("旗: ") + "国旗")][glyph] = None
    # Short names and existing aliases win over keywords. Skip generic keywords
    # that refer to many Emoji so they do not fill the candidate bar.
    for keyword, glyphs in keywords.items():
        if len(glyphs) <= 3:
            readings[pinyin(keyword)].update(glyphs)
    return readings


def double_pinyin_codes(schema, syllables):
    path = ROOT / "packaging/data" / f"{schema}.schema.yaml"
    rules = yaml.safe_load(path.read_text(encoding="utf-8"))["speller"]["algebra"]
    # Abbreviation rules yield partial codes. Reuse the schema's transforms and
    # derivations before indexing complete two-key spellings.
    rules = [rule.split("/") for rule in rules if not rule.startswith("abbrev/")]
    codes = {}
    for syllable in syllables:
        forms = {syllable}
        for operation, pattern, *args in rules:
            if operation == "erase":
                forms = {form for form in forms if not re.search(pattern, form)}
            elif operation == "xlit":
                table = str.maketrans(pattern, args[0])
                forms = {form.translate(table) for form in forms}
            elif operation in {"derive", "xform"}:
                replacement = re.sub(r"\$(\d+)", r"\\g<\1>", args[0])
                transformed = {re.sub(pattern, replacement, form) for form in forms}
                forms = forms | transformed if operation == "derive" else transformed
            else:
                raise ValueError(f"Unsupported Rime spelling rule: {operation}")
        codes[syllable] = sorted(form for form in forms if re.fullmatch("[a-z]{2}", form))
    return codes


def build():
    sources = {name: fetch(url, CACHE / name, sha256) for name, (url, sha256) in SOURCES.items()}
    emoji = qualified_emoji(sources["emoji-test.txt"])
    readings = emoji_readings(emoji, sources)
    syllables = {syllable for reading in readings for syllable in reading}
    output = [
        "// Generated by tools/android/generate_emoji.py.",
        f"// Derived from Unicode Emoji {VERSION} and Simplified Chinese CLDR {CLDR} annotations.",
        "// Copyright © 1991-2026 Unicode, Inc. SPDX-License-Identifier: Unicode-3.0",
        "// See licensing/third-party/unicode-data/LICENSE.",
        "",
    ]
    for table, schema in (("FULL", "study"), ("NATURAL", "study_double_pinyin"), ("FLYPY", "study_flypy")):
        codes = ({syllable: [syllable] for syllable in syllables} if schema == "study"
                 else double_pinyin_codes(schema, syllables))
        index = defaultdict(dict)
        for reading, glyphs in readings.items():
            for code in product(*(codes[syllable] for syllable in reading)):
                index["".join(code)].update(glyphs)
        missing = set(emoji) - {glyph for glyphs in index.values() for glyph in glyphs}
        if missing:
            empty_codes = sorted(s for s, forms in codes.items() if not forms)
            raise ValueError(f"{schema} lacks codes for {sorted(missing)!r}, syllables: {empty_codes!r}")
        output.append(f"pub(super) static {table}: &[(&str, &[&str])] = &[")
        for code, glyphs in sorted(index.items()):
            values = ", ".join(f'"{glyph}"' for glyph in glyphs)
            output.append(f'    ("{code}", &[{values}]),')
        output.extend(["];", ""])
        print(f"{schema}: {len(index)} spellings for {len(emoji)} Emoji")
    write(ROOT / "crates/study-core/src/emoji_index.rs", "\n".join(output))


if __name__ == "__main__":
    build()
