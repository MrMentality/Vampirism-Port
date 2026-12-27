#!/usr/bin/env python3
"""Fail-closed full GameTest gate over the independent CI shard evidence."""
import argparse
from collections import Counter
import json
from pathlib import Path
import xml.etree.ElementTree as ET

MANIFEST = Path(__file__).with_name("gametest-suites.json")


def verify(root: Path, manifest: list[dict], shard_count: int) -> tuple[list[str], dict]:
    errors: list[str] = []
    expected = {suite["id"]: Counter((case["classname"], case["name"])
                                    for case in suite["expectedTestcases"]) for suite in manifest}
    global_expected = sum(expected.values(), Counter())
    if (len(expected) != len(manifest) or any(v != 1 for v in global_expected.values())
            or not 1 <= shard_count <= len(manifest)):
        return ["invalid/duplicate expected suite or testcase manifest"], {}
    observed_suites: Counter = Counter()
    observed_cases: Counter = Counter()
    failed = 0
    for index in range(shard_count):
        shard = root / f"gametest-shard-{index}"
        assigned = [suite["id"] for i, suite in enumerate(manifest) if i % shard_count == index]
        try:
            summary = json.loads((shard / "run-summary.json").read_text())
            if (summary["dryRun"] is not False or summary["gradleExitCode"] != 0
                    or summary["shardCount"] != shard_count or summary["shardIndex"] != index
                    or summary["suiteCount"] != len(assigned)
                    or summary["runtimeGameTestJvmCount"] != len(assigned)
                    or any(summary[field] for field in ("failures", "errors", "skipped", "missingReports",
                        "duplicateTestcaseIds", "missingTestcaseIds", "unexpectedTestcaseIds",
                        "runtimeRootMismatches", "runtimeRootsMissingJvm"))
                    or set(summary["suites"]) != set(assigned)
                    or summary["tests"] != sum(expected[s].total() for s in assigned)
                    or summary["expectedTestcases"] != summary["tests"]):
                errors.append(f"shard {index}: runner did not report complete successful runtime evidence")
        except (OSError, ValueError, TypeError, KeyError) as exc:
            errors.append(f"shard {index}: missing/invalid runner summary: {exc}")
        try:
            command = json.loads((shard / "run-command.json").read_text())
            processes = json.loads((shard / "processes.json").read_text())
            roots = command["runRoots"]
            expected_tasks = [suite["taskName"] for i, suite in enumerate(manifest) if i % shard_count == index]
            observed_runs = [row for row in processes if row.get("isGameTestJvm") is True]
            if (command["dryRun"] is not False or command["shardCount"] != shard_count
                    or command["shardIndex"] != index or command["selectedSuites"] != assigned
                    or command["tasks"] != expected_tasks or set(roots) != set(assigned)
                    or len(set(roots.values())) != len(assigned)
                    or Counter(row["cwd"] for row in observed_runs) != Counter(roots.values())
                    or len({row["pid"] for row in observed_runs}) != len(assigned)):
                errors.append(f"shard {index}: runner command/process evidence does not match assigned suite JVMs")
        except (OSError, ValueError, TypeError, KeyError) as exc:
            errors.append(f"shard {index}: missing/invalid command/process evidence: {exc}")
        reports = list((shard / "reports").glob("*.xml"))
        report_ids = {p.stem for p in reports}
        if report_ids != set(assigned):
            errors.append(f"shard {index}: missing {sorted(set(assigned)-report_ids)}, unexpected {sorted(report_ids-set(assigned))}")
        for report in reports:
            sid = report.stem
            observed_suites[sid] += 1
            cases: Counter = Counter()
            try:
                for case in ET.parse(report).getroot().iter("testcase"):
                    key = (case.get("classname", ""), case.get("name", ""))
                    cases[key] += 1
                    if any(case.find(tag) is not None for tag in ("failure", "error", "skipped")):
                        failed += 1
                        errors.append(f"{sid}: nonpassing testcase {key}")
                observed_cases.update(cases)
                if cases != expected.get(sid):
                    errors.append(f"{sid}: missing/unexpected/duplicate testcase IDs")
            except (OSError, ET.ParseError) as exc:
                errors.append(f"{sid}: malformed/missing XML: {exc}")
    if observed_suites != Counter(expected.keys()):
        errors.append("aggregate suites incomplete, unexpected or duplicated")
    if observed_cases != global_expected:
        errors.append("aggregate testcase IDs incomplete, unexpected or duplicated")
    return errors, {"expectedSuites": len(expected), "observedSuites": observed_suites.total(),
                    "expectedIds": global_expected.total(), "observedIds": observed_cases.total(),
                    "nonpassing": failed, "gatePassed": not errors}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("shards", type=Path)
    parser.add_argument("--shard-count", type=int, required=True)
    args = parser.parse_args()
    errors, summary = verify(args.shards, json.loads(MANIFEST.read_text()), args.shard_count)
    print(json.dumps({**summary, "errors": errors}, indent=2))
    return int(bool(errors))


if __name__ == "__main__":
    raise SystemExit(main())
