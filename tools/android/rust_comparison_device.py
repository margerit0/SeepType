# SPDX-License-Identifier: GPL-3.0-or-later
"""Measure paired M4 UI performance with disposable data on a dedicated Android emulator."""

import argparse
import json
from pathlib import Path
import re
import subprocess
import time

from tools.android.common import digest, json_write

PACKAGE = "org.studyime.android.debug"
RUNNER = PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"
COMPONENT = PACKAGE + "/org.studyime.android.ime.StudyInputMethodService"
LATIN = "com.android.inputmethod.latin/.LatinIME"
PSS = re.compile(r"TOTAL PSS:\s*(\d+)|^\s*TOTAL\s+(\d+)", re.MULTILINE)


def measure(adb, port, serial, avd, apk, test_apk, output, label, cold_samples, warm_only, storage_only):
    base = [str(adb), "-P", str(port), "-s", serial]

    def command(*args, timeout=30):
        return subprocess.run([*base, *map(str, args)], check=True, capture_output=True,
                              text=True, encoding="utf-8", timeout=timeout).stdout

    def shell(*args, **kwargs):
        return command("shell", *args, **kwargs)

    require_avd = command("emu", "avd", "name").splitlines()[0]
    if require_avd != avd or shell("getprop", "ro.kernel.qemu").strip() != "1":
        raise ValueError(f"Expected exclusive emulator {avd}, found {require_avd}")
    output.mkdir(parents=True, exist_ok=True)
    command("install", "-r", apk, timeout=120)
    command("install", "-r", test_apk, timeout=120)
    report = {"apkSha256": digest(apk), "testApkSha256": digest(test_apk), "apkBytes": apk.stat().st_size,
              "device": {"fingerprint": shell("getprop", "ro.build.fingerprint").strip(), "serial": serial,
                         "cpuAbi": shell("getprop", "ro.product.cpu.abi").strip(),
                         "display": next(line.strip() for line in shell("dumpsys", "display").splitlines()
                                         if "DisplayDeviceInfo{" in line)},
              "cold": [], "passed": False}
    for package, expected in ((PACKAGE, report["apkSha256"]), (PACKAGE + ".test", report["testApkSha256"])):
        installed = shell("pm", "path", package).strip().removeprefix("package:")
        if shell("sha256sum", installed).split()[0] != expected:
            raise RuntimeError(f"Unexpected installed APK for {package}")

    def capture_start(first):
        shell("ime", "set", LATIN)
        if first:
            if shell("pm", "clear", PACKAGE).strip() != "Success":
                raise RuntimeError("Could not clear dedicated debug app data")
        else:
            shell("am", "force-stop", PACKAGE)
        shell("am", "start", "-W", "-n", PACKAGE + "/org.studyime.android.ProbeActivity",
              "--es", "field", "text", "--es", "schema", "study")
        shell("ime", "enable", COMPONENT)
        shell("ime", "set", COMPONENT)
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            time.sleep(.15)
            dump = shell("dumpsys", "activity", "service", COMPONENT, "study-metrics")
            metrics = next((json.loads(line.strip()) for line in dump.splitlines()
                            if line.strip().startswith('{"boundary"')), None)
            if metrics is not None and metrics["showInputViewToReadyDrawMs"]["samples"]:
                break
        else:
            raise RuntimeError("IME never produced a ready draw")
        ready = metrics["showInputViewToReadyDrawMs"]
        if ready["samples"] != 1 or metrics["showRequests"] != 1 or metrics["pendingReadyDraw"]:
            raise RuntimeError("Expected one first-show/ready-draw pair")
        pid = shell("pidof", PACKAGE).strip()
        if not pid.isdigit():
            raise RuntimeError("Expected one live IME PID")
        memory = shell("dumpsys", "meminfo", PACKAGE)
        pss = PSS.search(memory)
        if not pss:
            raise RuntimeError("Missing ready-state PSS")
        return {"pid": pid, "readyDrawMs": ready["max"], "timings": metrics,
                "readyPssKiB": int(next(value for value in pss.groups() if value is not None))}

    evidence_path = output / f"{label}-device.json"
    if warm_only or storage_only:
        recorded = json.loads(evidence_path.read_bytes())
        if any(recorded[key] != report[key] for key in ("apkSha256", "testApkSha256", "device")):
            raise RuntimeError("APKs or device differ from the cold samples")
        if "firstDeploy" not in recorded or not recorded["cold"]:
            raise RuntimeError("Follow-up measurement requires prior cold samples")
        report["firstDeploy"] = recorded["firstDeploy"]
        report["cold"] = recorded["cold"]
    try:
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("wm", "dismiss-keyguard")
        shell("settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
        if storage_only:
            report = recorded
            capture_start(True)
            report["freshPrivateDiskKiB"] = int(command("exec-out", "run-as", PACKAGE, "du", "-sk", ".").split()[0])
            return
        if warm_only:
            capture_start(False)
        else:
            report["firstDeploy"] = capture_start(True)
            report["freshPrivateDiskKiB"] = int(command("exec-out", "run-as", PACKAGE, "du", "-sk", ".").split()[0])
            json_write(evidence_path, report)
            for index in range(cold_samples):
                sample = capture_start(False)
                if sample["pid"] in {row["pid"] for row in [report["firstDeploy"], *report["cold"]]}:
                    raise RuntimeError("Cold start reused a process")
                report["cold"].append(sample)
                print(f"{label} cold {index + 1}/{cold_samples} {sample['readyDrawMs']} ms", flush=True)
                json_write(evidence_path, report)
        shell("ime", "set", LATIN)
        shell("am", "force-stop", PACKAGE)
        shell("ime", "enable", COMPONENT)
        instrumentation = shell("am", "instrument", "-w", "-e", "class", "org.studyime.android.PerformanceTest",
                                "-e", "evidenceRunId", "m4-" + label, RUNNER, timeout=300)
        (output / f"{label}-ui.log").write_text(instrumentation, encoding="utf-8")
        raw = command("exec-out", "run-as", PACKAGE, "cat", "files/performance-report.json")
        (output / f"{label}-performance-report.json").write_text(raw, encoding="utf-8")
        warm = json.loads(raw)
        if not warm["passed"] or warm["runId"] != "m4-" + label or "OK (1 test)" not in instrumentation:
            raise RuntimeError("Warm UI instrumentation did not pass")
        report["warm"] = warm["warmTimings"]
        report["steadyPssKiB"] = {}
        for when in ("before", "after"):
            memory = command("exec-out", "run-as", PACKAGE, "cat", f"files/performance/memory-{when}.txt")
            (output / f"{label}-memory-{when}.txt").write_text(memory, encoding="utf-8")
            pss = PSS.search(memory)
            if not pss:
                raise RuntimeError(f"Missing {when} warm PSS")
            report["steadyPssKiB"][when] = int(next(value for value in pss.groups() if value is not None))
        report["passed"] = True
    finally:
        json_write(evidence_path, report)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", type=Path, required=True)
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--avd", required=True)
    parser.add_argument("--label", choices=("rime", "rust"), required=True)
    parser.add_argument("--cold-samples", type=int, choices=range(3, 21), default=20, metavar="3–20")
    followup = parser.add_mutually_exclusive_group()
    followup.add_argument("--warm-only", action="store_true", help="Retry warm UI and retain verified cold samples")
    followup.add_argument("--storage-only", action="store_true", help="Measure private disk usage after clean deployment")
    for name in ("apk", "test_apk", "output"):
        parser.add_argument(name, type=Path)
    measure(**vars(parser.parse_args()))
