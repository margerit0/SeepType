"""Verify ABI, shared-library closure, ELF page alignment and APK zip layout."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from tools.android.common import CACHE, ROOT, digest, json_write, safe
from tools.android.build_env import cargo, ndk, tool_env

LEGACY_LIBRARY = re.compile(r"rime|lua|leveldb|c\+\+_shared", re.IGNORECASE)
LEGACY_SYMBOL = re.compile(r"\brime::|(?:^|\s)(?:Rime[A-Z]\w*|lua[A-Z]?_\w*|leveldb::)", re.MULTILINE)
RUST_IDENTITY = ("Java_org_studyime_android_engine_NativeCore_dispatch",
                 "study_chinese::", "study_userdb::read_legacy")
TARGETS = ("aarch64-linux-android", "x86_64-linux-android")


def cargo_graphs():
    graphs = {}
    for target in TARGETS:
        graph = subprocess.check_output(
            [str(cargo()), "tree", "--locked", "--offline", "-p", "study-android", "--target", target,
             "--edges", "normal,build", "--prefix", "none", "--charset", "ascii"],
            cwd=ROOT, env=tool_env(), text=True, encoding="utf-8",
        ).splitlines()
        names = {line.split()[0] for line in graph if line}
        if not {"study-chinese", "study-userdb"}.issubset(names) or any(
                name.startswith(("study-rime", "librime", "lua", "mlua", "leveldb", "cxx")) for name in names):
            raise ValueError(f"Unexpected Android Cargo dependency graph for {target}")
        graphs[target] = sorted(set(graph))
    return graphs


def verify_rust_symbols(path):
    nm = ndk() / "toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-nm.exe"
    symbols = subprocess.check_output([str(nm), "-C", str(path)], text=True, encoding="utf-8")
    if LEGACY_SYMBOL.search(symbols) or not all(symbol in symbols for symbol in RUST_IDENTITY):
        raise ValueError(f"Native symbols do not match the Rust engine and migration reader: {path}")
    if re.search(r"\bU\s+(?:dlopen|android_dlopen_ext|dlsym)\b", symbols):
        raise ValueError(f"Unexpected dynamic loading entry point in engine: {path}")
    return {"symbolsSha256": hashlib.sha256(symbols.encode("utf-8")).hexdigest(),
            "identities": list(RUST_IDENTITY)}


def elf(data):
    if data[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Expected a little-endian 64-bit ELF")
    machine = struct.unpack_from("<H", data, 18)[0]
    phoff = struct.unpack_from("<Q", data, 32)[0]
    phentsize, phnum = struct.unpack_from("<HH", data, 54)
    headers = [struct.unpack_from("<IIQQQQQQ", data, phoff + index * phentsize) for index in range(phnum)]
    loads = [header for header in headers if header[0] == 1]
    if not loads or not all(header[7] >= 16384 and (header[2] - header[3]) % 16384 == 0 for header in loads):
        raise ValueError("ELF is not 16 KB page compatible")
    dynamic = next(header for header in headers if header[0] == 2)
    entries = [struct.unpack_from("<QQ", data, offset) for offset in range(dynamic[2], dynamic[2] + dynamic[5], 16)]
    strings_address = next(value for tag, value in entries if tag == 5)
    strings_segment = next(header for header in loads if header[3] <= strings_address < header[3] + header[5])
    strings = strings_segment[2] + strings_address - strings_segment[3]
    needed = []
    for tag, value in entries:
        if tag == 1:
            end = data.index(0, strings + value)
            needed.append(data[strings + value:end].decode("utf-8"))
    return {"machine": machine, "loadAlignments": [header[7] for header in loads], "needed": needed}


def verify(apk=None):
    allowed = {"libc.so", "libm.so", "libdl.so", "liblog.so"}
    records = []
    for abi, machine in (("arm64-v8a", 183), ("x86_64", 62)):
        directory = ROOT / "android/app/src/main/jniLibs" / abi
        for name in ("libstudy_android.so",):
            path = directory / name
            result = elf(path.read_bytes())
            if result["machine"] != machine or set(result["needed"]) - allowed:
                raise ValueError(f"Wrong ABI or unresolved runtime dependency in {abi}/{name}: {result}")
            records.append({"abi": abi, "file": name, "sha256": digest(path),
                            **result, **verify_rust_symbols(path)})
    output = {"scope": "ELF ABI, static symbols, link closure, and alignment; device execution is a separate check",
              "passed": True, "libraries": records, "cargoGraphs": cargo_graphs()}
    if apk:
        apk = Path(apk)
        binary = apk.read_bytes()
        entries = []
        with zipfile.ZipFile(apk) as bundle:
            asset_root = "assets/generated/"
            asset_manifest = json.loads(bundle.read(asset_root + "manifest.json"))
            index_name = "han/chinese.index"
            index = bundle.read(asset_root + index_name)
            index_receipt = json.loads(bundle.read(asset_root + "notices/chinese/index.json"))
            index_sha = hashlib.sha256(index).hexdigest()
            if (asset_manifest.get("runtime") != "study-chinese-v1"
                    or not index.startswith(b"STUDYHAN")
                    or asset_manifest["files"][index_name] != index_sha
                    or index_receipt["sha256"] != index_sha
                    or any(name.startswith(asset_root + "rime/") for name in bundle.namelist())):
                raise ValueError("APK resources do not match the Rust engine index")
            hashes = asset_manifest["files"] | asset_manifest["detailFiles"]
            assets = {name.removeprefix(asset_root) for name in bundle.namelist()
                      if name.startswith(asset_root) and not name.endswith("/")}
            if assets != hashes.keys() | {"manifest.json"}:
                raise ValueError("APK resource inventory differs from the generated manifest")
            for name, expected in hashes.items():
                if hashlib.sha256(bundle.read(asset_root + name)).hexdigest() != expected:
                    raise ValueError("APK resource hash mismatch: " + name)
            for item in bundle.infolist():
                if not item.filename.endswith(".so"):
                    continue
                name_length, extra_length = struct.unpack_from("<HH", binary, item.header_offset + 26)
                offset = item.header_offset + 30 + name_length + extra_length
                if item.compress_type != zipfile.ZIP_STORED or offset % 16384:
                    raise ValueError("Native APK entry is not uncompressed/16 KB aligned: " + item.filename)
                content = bundle.read(item)
                native = elf(content)
                abi = item.filename.split("/")[1]
                if native["machine"] != {"arm64-v8a": 183, "x86_64": 62}.get(abi):
                    raise ValueError("APK library ABI differs from its directory: " + item.filename)
                if LEGACY_LIBRARY.search(Path(item.filename).name):
                    raise ValueError("APK contains a legacy native runtime: " + item.filename)
                entries.append({"file": item.filename, "sha256": hashlib.sha256(content).hexdigest(), "dataOffset": offset, "alignment": 16384, **native})
        expected = {f"lib/{record['abi']}/{record['file']}" for record in records}
        if not expected.issubset({entry["file"] for entry in entries}):
            raise ValueError("APK is missing a verified StudyIME native library")
        # AGP may package the exact input or strip it. Require a byte match
        # against one of those two forms of the current native build.
        expected_hashes = {}
        input_hashes = {}
        strip = ndk() / "toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe"
        for record in records:
            source = ROOT / "android/app/src/main/jniLibs" / record["abi"] / record["file"]
            stripped = safe(CACHE / "verification-stripped" / record["abi"] / record["file"])
            stripped.parent.mkdir(parents=True, exist_ok=True)
            subprocess.run([str(strip), "--strip-unneeded", "-o", str(stripped), str(source)], check=True)
            filename = f"lib/{record['abi']}/{record['file']}"
            expected_hashes[filename] = digest(stripped)
            input_hashes[filename] = record["sha256"]
        for entry in entries:
            name = entry["file"]
            if name in expected_hashes and entry["sha256"] not in (expected_hashes[name], input_hashes[name]):
                raise ValueError("APK contains a different native build: " + entry["file"])
        platform = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libjnigraphics.so"}
        for entry in entries:
            abi = entry["file"].split("/")[1]
            provided = {Path(item["file"]).name for item in entries if item["file"].split("/")[1] == abi}
            if set(entry["needed"]) - platform - provided:
                raise ValueError("Unresolved APK runtime dependency: " + entry["file"])
        output["apk"] = {"path": str(apk.resolve()), "sha256": digest(apk), "bytes": apk.stat().st_size,
                         "resourceVersion": asset_manifest["version"], "chineseIndexSha256": index_sha,
                         "nativeEntries": entries, "verifiedStrippedInputs": expected_hashes, "verifiedInputs": input_hashes}
    json_write(CACHE / "evidence" / ("apk-native-layout.json" if apk else "native-abi.json"), output)
    print(json.dumps({"passed": True, "ownedLibraries": len(records), "apkLibraries": len(entries) if apk else None, "apkChecked": bool(apk)}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path)
    args = parser.parse_args()
    verify(args.apk)
