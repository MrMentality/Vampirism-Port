#!/usr/bin/env python3
"""Run isolated GameTest suites described by gametest-suites.json."""

import argparse
import datetime as dt
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import time
import uuid
import xml.etree.ElementTree as ET


REPO = pathlib.Path(__file__).resolve().parents[1]
DESCRIPTORS = REPO / "gradle" / "gametest-suites.json"
EVIDENCE_PARENT = (REPO / "Reports" / "runtime-evidence").resolve()


def descendants(root_pid: int) -> list[int]:
    parents: dict[int, int] = {}
    proc = pathlib.Path("/proc")
    for entry in proc.iterdir():
        if not entry.name.isdigit():
            continue
        try:
            stat_text = (entry / "stat").read_text()
            end = stat_text.rfind(")")
            fields = stat_text[end + 2 :].split()
            parents[int(entry.name)] = int(fields[1])
        except (OSError, ValueError, IndexError):
            continue
    found = {root_pid}
    changed = True
    while changed:
        changed = False
        for pid, ppid in parents.items():
            if ppid in found and pid not in found:
                found.add(pid)
                changed = True
    return sorted(found)


def capture_process_tree(root_pid: int, observations: dict[int, dict]) -> None:
    now = dt.datetime.now(dt.timezone.utc).isoformat()
    for pid in descendants(root_pid):
        proc = pathlib.Path("/proc") / str(pid)
        try:
            argv = (proc / "cmdline").read_bytes().decode(errors="replace").split("\0")
            cmd = " ".join(argv).strip()
            is_gametest = any(arg in ("-Dfabric-api.gametest", "-Dfabric-api.gametest=true") for arg in argv)
            cwd = os.readlink(proc / "cwd")
            exe = os.readlink(proc / "exe")
            stat_text = (proc / "stat").read_text()
            ppid = int(stat_text[stat_text.rfind(")") + 2 :].split()[1])
        except (OSError, ValueError, IndexError):
            continue
        if pid not in observations:
            observations[pid] = {"pid": pid, "ppid": ppid, "exe": exe, "cwd": cwd, "cmd": cmd[:1200], "isGameTestJvm": is_gametest, "firstSeenUtc": now}
        observations[pid]["lastSeenUtc"] = now


def parse_report(path: pathlib.Path) -> dict:
    if not path.is_file():
        return {"exists": False, "tests": 0, "failures": 0, "errors": 0, "skipped": 0, "testcases": []}
    try:
        root = ET.parse(path).getroot()
    except (OSError, ET.ParseError) as exc:
        return {"exists": True, "tests": 0, "failures": 0, "errors": 1, "skipped": 0, "testcases": [],
                "parseError": str(exc)}
    cases = []
    for case in root.iter("testcase"):
        status = "passed"
        issue = None
        for tag in ("failure", "error", "skipped"):
            found = case.find(tag)
            if found is not None:
                status = tag
                issue = {"message": found.attrib.get("message"), "type": found.attrib.get("type"), "text": (found.text or "")[:4000]}
                break
        cases.append({"classname": case.attrib.get("classname"), "name": case.attrib.get("name"), "status": status, "issue": issue})
    return {
        "exists": True,
        "tests": len(cases),
        "failures": sum(c["status"] == "failure" for c in cases),
        "errors": sum(c["status"] == "error" for c in cases),
        "skipped": sum(c["status"] == "skipped" for c in cases),
        "testcases": cases,
    }


def testcase_id(case: dict) -> tuple[str, str]:
    return (case.get("classname") or "", case.get("name") or "")


def compare_testcase_ids(actual, expected) -> tuple[list[tuple[str, str]], list[tuple[str, str]]]:
    """Return expected IDs missing from the report and unexpected report IDs."""
    actual_ids = {testcase_id(case) if isinstance(case, dict) else tuple(case) for case in actual}
    expected_ids = {testcase_id(case) if isinstance(case, dict) else tuple(case) for case in expected}
    return sorted(expected_ids - actual_ids), sorted(actual_ids - expected_ids)


def validate_expected_testcases(suites: list[dict], parser: argparse.ArgumentParser) -> None:
    for suite in suites:
        expected = suite.get("expectedTestcases")
        if not isinstance(expected, list):
            parser.error(f"suite '{suite.get('id')}' must declare expectedTestcases")
        ids = []
        for case in expected:
            if (not isinstance(case, dict)
                    or not isinstance(case.get("classname"), str)
                    or not case["classname"]
                    or not isinstance(case.get("name"), str)
                    or not case["name"]):
                parser.error(f"suite '{suite.get('id')}' has an invalid expected testcase entry")
            ids.append(testcase_id(case))
        if len(ids) != len(set(ids)):
            parser.error(f"suite '{suite.get('id')}' has duplicate expected testcase IDs")


def choose_suites(suites: list[dict], requests: list[str], shard_count: int, shard_index: int) -> list[dict]:
    by_id = {suite["id"]: suite for suite in suites}
    if len(by_id) != len(suites):
        raise ValueError("suite descriptor IDs are not unique")
    chosen_ids: list[str] = []
    for requested in requests:
        if requested == "all":
            chosen_ids.extend(s["id"] for s in suites)
        elif requested == "selected":
            chosen_ids.extend(s["id"] for s in suites if s["group"] == "selected")
        elif requested in by_id:
            chosen_ids.append(requested)
        else:
            raise ValueError(f"unknown suite '{requested}'")
    chosen_ids = list(dict.fromkeys(chosen_ids))
    if not 1 <= shard_count <= len(chosen_ids) or not 0 <= shard_index < shard_count:
        raise ValueError("shard count/index out of range; every shard must execute at least one suite")
    # Distribute full suites, never split IDs or silently omit separate suites.
    return [by_id[suite_id] for i, suite_id in enumerate(chosen_ids) if i % shard_count == shard_index]


def java17_home(explicit: str | None) -> pathlib.Path:
    configured = explicit or os.environ.get("JAVA_HOME")
    executable = pathlib.Path(configured) / "bin/java" if configured else (
        pathlib.Path(resolved) if (resolved := shutil.which("java")) else None)
    if executable is None or not executable.is_file():
        raise ValueError("Java 17 not found; set JAVA_HOME or --java-home")
    executable = executable.resolve()
    try:
        result = subprocess.run([str(executable), "-version"], capture_output=True, text=True, timeout=15)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise ValueError("Could not verify Java 17 executable") from exc
    if result.returncode or not re.search(r'(?m)(?:openjdk|java) version "17(?:[."]|$)', result.stderr + result.stdout):
        raise ValueError(f"GameTest requires Java 17, observed {result.stderr.strip()[:200]}")
    return executable.parent.parent


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("suites", nargs="+", help="'all', 'selected' or suite IDs from gradle/gametest-suites.json")
    parser.add_argument("--evidence-root", help="new child directory under Reports/runtime-evidence")
    parser.add_argument("--dry-run", action="store_true", help="show Gradle task routing without launching test servers")
    parser.add_argument("--online", action="store_true", help="permit Gradle dependency resolution for a fresh environment (default offline)")
    parser.add_argument("--java-home", help="Java 17 installation (defaults to JAVA_HOME, then java on PATH)")
    parser.add_argument("--shard-count", type=int, default=1)
    parser.add_argument("--shard-index", type=int, default=0)
    args = parser.parse_args()

    suites = json.loads(DESCRIPTORS.read_text())
    validate_expected_testcases(suites, parser)
    try:
        chosen = choose_suites(suites, args.suites, args.shard_count, args.shard_index)
        java_home = java17_home(args.java_home)
    except ValueError as exc:
        parser.error(str(exc))
    chosen_ids = [s["id"] for s in chosen]

    if args.evidence_root:
        requested_root = pathlib.Path(args.evidence_root)
        evidence_root = (requested_root if requested_root.is_absolute() else REPO / requested_root).resolve()
    else:
        stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
        evidence_root = EVIDENCE_PARENT / f"gametests-{stamp}-{uuid.uuid4().hex[:8]}"
    if evidence_root == EVIDENCE_PARENT or not evidence_root.is_relative_to(EVIDENCE_PARENT):
        parser.error("evidence root must be a new child of Reports/runtime-evidence")
    if evidence_root.exists() and any(evidence_root.iterdir()):
        parser.error(f"evidence root already contains data: {evidence_root}")
    evidence_root.mkdir(parents=True, exist_ok=True)

    run_roots: dict[str, pathlib.Path] = {}
    for suite in chosen:
        run_root = evidence_root / "run-roots" / suite["id"]
        if run_root.exists():
            parser.error(f"run root already exists; refusing reuse: {run_root}")
        run_root.mkdir(parents=True)
        run_roots[suite["id"]] = run_root.resolve()

    command = [
        str(REPO / "gradlew"),
        *([] if args.online else ["--offline"]),
        "--no-daemon",
        "--max-workers=1",
        "-Dorg.gradle.jvmargs=-Xmx2G -Dfile.encoding=UTF-8",
        "--continue",
        "--console=plain",
    ]
    for suite in chosen:
        command.append(f"-P{suite['runRootProperty']}={run_roots[suite['id']]}")
    if args.dry_run:
        command.append("--dry-run")
    command.extend(suite["taskName"] for suite in chosen)

    command_record = {
        "startedUtc": dt.datetime.now(dt.timezone.utc).isoformat(),
        "repo": str(REPO),
        "evidenceRoot": str(evidence_root),
        "javaHome": str(java_home),
        "onlineDependencyResolution": args.online,
        "shardCount": args.shard_count,
        "shardIndex": args.shard_index,
        "selectedSuites": chosen_ids,
        "tasks": [suite["taskName"] for suite in chosen],
        "runRoots": {key: str(value) for key, value in run_roots.items()},
        "command": command,
        "dryRun": args.dry_run,
    }
    (evidence_root / "run-command.json").write_text(json.dumps(command_record, indent=2) + "\n")
    (evidence_root / "run-command.txt").write_text(" ".join(subprocess.list2cmdline([part]) for part in command) + "\n")

    env = os.environ.copy()
    env["JAVA_HOME"] = str(java_home)
    env["PATH"] = str(pathlib.Path(env["JAVA_HOME"]) / "bin") + os.pathsep + env.get("PATH", "")
    log_path = evidence_root / "gradle-aggregate.log"
    observations: dict[int, dict] = {}
    with log_path.open("w") as log:
        process = subprocess.Popen(command, cwd=REPO, env=env, stdout=log, stderr=subprocess.STDOUT)
        command_record["gradlePid"] = process.pid
        (evidence_root / "run-command.json").write_text(json.dumps(command_record, indent=2) + "\n")
        while process.poll() is None:
            capture_process_tree(process.pid, observations)
            time.sleep(0.25)
        capture_process_tree(process.pid, observations)
        gradle_exit = process.returncode
    (evidence_root / "processes.json").write_text(json.dumps(sorted(observations.values(), key=lambda p:p["pid"]), indent=2) + "\n")

    task_outcomes = {}
    for line in log_path.read_text(errors="replace").splitlines():
        match = re.match(r"> Task :(\S+)(?: (.+))?$", line.strip())
        if match:
            task_outcomes[match.group(1)] = match.group(2) or "SUCCESS"

    runtime_processes = [
        observation for observation in observations.values()
        if observation.get("isGameTestJvm")
    ]
    observed_cwds = {pathlib.Path(observation["cwd"]).resolve() for observation in runtime_processes}
    expected_cwds = {path.resolve() for path in run_roots.values()}
    runtime_root_mismatches = sorted(str(path) for path in observed_cwds.symmetric_difference(expected_cwds))
    runtime_root_missing = sorted(str(path) for path in expected_cwds - observed_cwds)

    reports = {}
    all_case_ids = []
    missing_testcase_count = 0
    unexpected_testcase_count = 0
    for suite in chosen:
        root = run_roots[suite["id"]]
        report_path = root / suite["reportFileName"]
        parsed = parse_report(report_path)
        if parsed["exists"]:
            report_dir = evidence_root / "reports"
            report_dir.mkdir(exist_ok=True)
            copied = report_dir / f"{suite['id']}.xml"
            copied.write_bytes(report_path.read_bytes())
        for case in parsed["testcases"]:
            all_case_ids.append((case["classname"], case["name"]))
        missing_ids, unexpected_ids = compare_testcase_ids(
            parsed["testcases"], suite["expectedTestcases"]
        )
        if args.dry_run:
            missing_ids = unexpected_ids = []
        missing_testcase_count += len(missing_ids)
        unexpected_testcase_count += len(unexpected_ids)
        reports[suite["id"]] = {
            "task": suite["taskName"],
            "taskOutcome": task_outcomes.get(suite["taskName"], "NO_TASK_LINE"),
            "runRoot": str(root),
            "xml": str(report_path),
            "expectedTestcases": len(suite["expectedTestcases"]),
            "missingTestcases": [dict(classname=classname, name=name) for classname, name in missing_ids],
            "unexpectedTestcases": [dict(classname=classname, name=name) for classname, name in unexpected_ids],
            **parsed,
        }
    duplicates = len(all_case_ids) - len(set(all_case_ids))
    failures = sum(report["failures"] for report in reports.values())
    errors = sum(report["errors"] for report in reports.values())
    skipped = sum(report["skipped"] for report in reports.values())
    missing = [suite_id for suite_id, report in reports.items() if not report["exists"]]
    if args.dry_run:
        failures = errors = skipped = duplicates = 0
        missing = []
        missing_testcase_count = unexpected_testcase_count = 0
    summary = {
        "finishedUtc": dt.datetime.now(dt.timezone.utc).isoformat(),
        "dryRun": args.dry_run,
        "shardCount": args.shard_count,
        "shardIndex": args.shard_index,
        "gradleExitCode": gradle_exit,
        "suiteCount": len(chosen),
        "tests": sum(report["tests"] for report in reports.values()),
        "failures": failures,
        "errors": errors,
        "skipped": skipped,
        "missingReports": missing,
        "duplicateTestcaseIds": duplicates,
        "expectedTestcases": sum(len(suite["expectedTestcases"]) for suite in chosen),
        "missingTestcaseIds": missing_testcase_count,
        "unexpectedTestcaseIds": unexpected_testcase_count,
        "runtimeGameTestJvmCount": len(runtime_processes),
        "runtimeRootMismatches": runtime_root_mismatches if not args.dry_run else [],
        "runtimeRootsMissingJvm": runtime_root_missing if not args.dry_run else [],
        "suites": reports,
    }
    (evidence_root / "run-summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    print(f"Evidence: {evidence_root}")
    if args.dry_run:
        print(f"Gradle exit={gradle_exit}; routed suites={len(chosen)}; server JVMs launched=0")
        print("Dry-run routing only; no server or test result was counted.")
        return 0 if gradle_exit == 0 else 1
    print(f"Gradle exit={gradle_exit}; tests={summary['tests']}/{summary['expectedTestcases']}; failures={failures}; errors={errors}; skipped={skipped}; missing reports={len(missing)}; missing IDs={missing_testcase_count}; unexpected IDs={unexpected_testcase_count}; duplicate IDs={duplicates}")
    if (gradle_exit != 0 or failures or errors or skipped or missing or duplicates
            or missing_testcase_count or unexpected_testcase_count
            or runtime_root_mismatches or runtime_root_missing
            or (not args.dry_run and len(runtime_processes) != len(chosen))):
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
