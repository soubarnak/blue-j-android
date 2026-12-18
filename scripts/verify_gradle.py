#!/usr/bin/env python3
"""Run Gradle wrapper tasks with auto-detected ANDROID_HOME."""

from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path


def detect_android_home() -> str | None:
    """Return a valid Android SDK directory from env or standard locations."""
    for var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(var)
        if val and Path(val).is_dir():
            return val

    candidates = [
        Path.home() / "Android" / "Sdk",
        Path("/opt/android-sdk"),
        Path("/usr/lib/android-sdk"),
    ]
    existing = [p for p in candidates if p.is_dir()]
    for p in existing:
        if (p / "platforms" / "android-36").is_dir():
            return str(p)
    for p in existing:
        if (p / "platforms").is_dir():
            return str(p)
    return str(existing[0]) if existing else None


def build_gradle_env() -> dict[str, str]:
    """Build subprocess environment with ANDROID_HOME and ANDROID_SDK_ROOT set."""
    env = os.environ.copy()
    sdk = detect_android_home()
    if sdk:
        env["ANDROID_HOME"] = sdk
        env["ANDROID_SDK_ROOT"] = sdk
    return env


def gradlew_path(project_root: Path) -> Path:
    """Return the platform-appropriate Gradle wrapper executable."""
    name = "gradlew.bat" if os.name == "nt" else "gradlew"
    return project_root / name


def main(argv: list[str] | None = None) -> int:
    args = list(sys.argv[1:] if argv is None else argv)
    if not args:
        args = [":core-engine:test", ":app:compileDebugKotlin"]

    project_root = Path(__file__).resolve().parent.parent
    gradlew = gradlew_path(project_root)
    if not gradlew.is_file():
        print(f"Error: Gradle wrapper not found at {gradlew}", file=sys.stderr)
        return 1

    cmd = [str(gradlew), "--no-daemon", *args]
    proc = subprocess.run(cmd, cwd=project_root, env=build_gradle_env())
    return proc.returncode


if __name__ == "__main__":
    raise SystemExit(main())
