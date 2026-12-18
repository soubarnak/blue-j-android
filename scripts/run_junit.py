#!/usr/bin/env python3
"""Route JUnit tests to Gradle modules and emit merged or compile-error JUnit XML."""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from verify_gradle import build_gradle_env, gradlew_path

MODULE_CONFIG = {
    "core-engine": {
        "task": ":core-engine:test",
        "results_dir": Path("core-engine/build/test-results/test"),
    },
    "app": {
        "task": ":app:testDebugUnitTest",
        "results_dir": Path("app/build/test-results/testDebugUnitTest"),
    },
}

_SRC_TEST_RE = re.compile(r"src/test/(?:java|kotlin)/(.+?)\.(?:java|kt)$")
_DIAG_LINE_RE = re.compile(
    r"(?:"
    r"\.(?:java|kt):\d+:"
    r"|^e:\s+"
    r"|cannot find symbol"
    r"|Unresolved reference"
    r"|\bsymbol:\s+"
    r"|\blocation:\s+"
    r"|Execution failed for task"
    r"|Compilation failed"
    r")"
)


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Run :core-engine and :app JUnit tests via Gradle."
    )
    parser.add_argument(
        "--report",
        "-r",
        "-o",
        "--junit-xml",
        dest="report",
        default="build/test-results/junit-report.xml",
        help="Output path for merged JUnit XML report.",
    )
    parser.add_argument(
        "tests",
        nargs="*",
        help="Test file paths or fully-qualified class names.",
    )
    return parser.parse_args(argv)


def classify_target(raw: str, project_root: Path) -> tuple[str, str]:
    """Return (module_name, fqcn) for a test file path or class name."""
    normalized = raw.replace("\\", "/")
    path_obj = Path(normalized)
    if path_obj.is_absolute():
        try:
            normalized = path_obj.resolve().relative_to(project_root.resolve()).as_posix()
        except ValueError:
            pass

    if normalized.startswith("core-engine/") or normalized == "core-engine":
        module = "core-engine"
    elif normalized.startswith("app/") or normalized == "app":
        module = "app"
    else:
        module = "core-engine"

    match = _SRC_TEST_RE.search(normalized)
    if match:
        fqcn = match.group(1).replace("/", ".")
    elif normalized.endswith((".java", ".kt")):
        fqcn = Path(normalized).stem
    else:
        fqcn = normalized

    return module, fqcn


def clear_stale_results(results_dir: Path, fqcns: list[str]) -> None:
    """Remove prior XML files for targeted classes so compile failures are never masked."""
    if not results_dir.is_dir():
        return
    if not fqcns:
        for xml_file in results_dir.glob("TEST-*.xml"):
            xml_file.unlink(missing_ok=True)
        return
    for fqcn in fqcns:
        for xml_file in results_dir.glob(f"TEST-{fqcn}*.xml"):
            xml_file.unlink(missing_ok=True)


def collect_test_suites(
    routed: dict[str, list[str]], project_root: Path
) -> list[ET.Element]:
    """Collect matching <testsuite> elements from Gradle test-results directories."""
    suites: list[ET.Element] = []
    for module, fqcns in routed.items():
        results_dir = project_root / MODULE_CONFIG[module]["results_dir"]
        if not results_dir.is_dir():
            continue
        xml_files = sorted(results_dir.glob("TEST-*.xml"))
        for xml_file in xml_files:
            if fqcns:
                stem = xml_file.stem
                if not any(
                    stem == f"TEST-{fqcn}" or stem.startswith(f"TEST-{fqcn}$")
                    for fqcn in fqcns
                ):
                    continue
            tree = ET.parse(xml_file)
            root = tree.getroot()
            if root.tag == "testsuite":
                suites.append(root)
            elif root.tag == "testsuites":
                suites.extend(root.findall("testsuite"))
    return suites


def extract_compile_diagnostics(output: str) -> tuple[str, str]:
    """Extract concise summary and full compiler diagnostic lines from Gradle output."""
    lines = output.splitlines()
    diag_lines = [line for line in lines if _DIAG_LINE_RE.search(line)]
    summary = diag_lines[0].strip() if diag_lines else "Gradle compilation failed"
    body = "\n".join(diag_lines) if diag_lines else "\n".join(lines[-40:])
    return summary, body


def write_compile_error_report(
    report_path: Path, routed: dict[str, list[str]], output: str
) -> None:
    """Write a Bong-compatible synthetic <error type='CompileError'> JUnit XML report."""
    summary, body = extract_compile_diagnostics(output)
    all_fqcns = [fqcn for fqcns in routed.values() for fqcn in fqcns]
    classname = all_fqcns[0] if all_fqcns else "CompileError"

    root = ET.Element("testsuites")
    suite = ET.SubElement(
        root,
        "testsuite",
        {
            "name": "CompileError",
            "tests": "1",
            "failures": "0",
            "errors": "1",
            "skipped": "0",
        },
    )
    testcase = ET.SubElement(
        suite,
        "testcase",
        {"classname": classname, "name": "compile"},
    )
    error_el = ET.SubElement(
        testcase,
        "error",
        {"message": summary, "type": "CompileError"},
    )
    error_el.text = body

    report_path.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(root).write(report_path, encoding="utf-8", xml_declaration=True)


def write_merged_report(report_path: Path, suites: list[ET.Element]) -> None:
    """Write collected <testsuite> elements into a single <testsuites> JUnit XML file."""
    root = ET.Element("testsuites")
    for suite in suites:
        root.append(suite)
    report_path.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(root).write(report_path, encoding="utf-8", xml_declaration=True)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    project_root = Path(__file__).resolve().parent.parent
    gradlew = gradlew_path(project_root)
    if not gradlew.is_file():
        print(f"Error: Gradle wrapper not found at {gradlew}", file=sys.stderr)
        return 1

    routed: dict[str, list[str]] = {}
    if args.tests:
        for target in args.tests:
            module, fqcn = classify_target(target, project_root)
            routed.setdefault(module, []).append(fqcn)
    else:
        routed = {"core-engine": [], "app": []}

    cmd = [str(gradlew), "--no-daemon", "--continue"]
    for module, fqcns in routed.items():
        cfg = MODULE_CONFIG[module]
        clear_stale_results(project_root / cfg["results_dir"], fqcns)
        cmd.append(cfg["task"])
        for fqcn in fqcns:
            cmd.extend(["--tests", fqcn])

    proc = subprocess.run(
        cmd,
        cwd=project_root,
        env=build_gradle_env(),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    if proc.stdout:
        sys.stdout.write(proc.stdout)

    report_path = Path(args.report)
    if not report_path.is_absolute():
        report_path = project_root / report_path

    suites = collect_test_suites(routed, project_root)
    if suites:
        write_merged_report(report_path, suites)
    elif proc.returncode != 0:
        write_compile_error_report(report_path, routed, proc.stdout or "")
    else:
        write_merged_report(report_path, [])

    return proc.returncode


if __name__ == "__main__":
    raise SystemExit(main())
