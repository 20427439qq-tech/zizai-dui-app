#!/usr/bin/env python3
"""Read-only iOS toolchain check. Does not inspect Apple accounts or credentials."""
import json
import platform
import shutil
import subprocess


def run(args):
    try:
        p = subprocess.run(args, capture_output=True, text=True, timeout=30)
        return {"ok": p.returncode == 0, "output": (p.stdout + p.stderr).strip()}
    except (OSError, subprocess.TimeoutExpired) as error:
        return {"ok": False, "output": type(error).__name__}


result = {
    "macOS": platform.mac_ver()[0],
    "architecture": platform.machine(),
    "xcode": run(["xcodebuild", "-version"]),
    "developerDirectory": run(["xcode-select", "-p"]),
    "iPhoneOSSDK": run(["xcrun", "--sdk", "iphoneos", "--show-sdk-version"]),
    "simulatorSDK": run(["xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"]),
    "runtimes": run(["xcrun", "simctl", "list", "runtimes", "-j"]),
    "freeDiskGiB": round(shutil.disk_usage("/").free / 1024 ** 3, 1),
    "deviceSigning": "deferred by user; simulator first",
}
try:
    result["availableRuntimes"] = [
        {"name": r.get("name"), "version": r.get("version"), "identifier": r.get("identifier")}
        for r in json.loads(result["runtimes"]["output"]).get("runtimes", [])
        if r.get("isAvailable") is True
    ]
except (ValueError, TypeError):
    result["availableRuntimes"] = []
result["canCompileIOS"] = all(result[key]["ok"] for key in ["xcode", "iPhoneOSSDK", "simulatorSDK"])
result["canStartSimulator"] = bool(result["availableRuntimes"])
print(json.dumps(result, ensure_ascii=False, indent=2))
