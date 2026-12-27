#!/usr/bin/env python3
"""Offline tests of full-manifest routing and fail-closed report aggregation."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(file))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


runner = load("runner", "run-gametests.py")
gate = load("gate", "verify-gametest-evidence.py")


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.manifest = [
            {"id": "a", "taskName": "runA", "group": "selected", "expectedTestcases": [{"classname": "X", "name": "a"}]},
            {"id": "b", "taskName": "runB", "group": "separate", "expectedTestcases": [{"classname": "X", "name": "b"}]},
            {"id": "c", "taskName": "runC", "group": "selected", "expectedTestcases": [{"classname": "X", "name": "c"}]},
        ]
        for index in range(2):
            dest = self.root / f"gametest-shard-{index}"
            (dest / "reports").mkdir(parents=True)
            suites = [s for i, s in enumerate(self.manifest) if i % 2 == index]
            summary = dict(dryRun=False, gradleExitCode=0, shardCount=2, shardIndex=index,
                suiteCount=len(suites), runtimeGameTestJvmCount=len(suites), tests=len(suites),
                expectedTestcases=len(suites), suites={s["id"]: {} for s in suites},
                failures=0, errors=0, skipped=0, missingReports=[], duplicateTestcaseIds=0,
                missingTestcaseIds=0, unexpectedTestcaseIds=0, runtimeRootMismatches=[], runtimeRootsMissingJvm=[])
            (dest / "run-summary.json").write_text(json.dumps(summary))
            roots = {s["id"]: f"/fixture/{index}/{s['id']}" for s in suites}
            command = dict(dryRun=False, shardCount=2, shardIndex=index, selectedSuites=list(roots),
                           tasks=[s["taskName"] for s in suites], runRoots=roots)
            (dest / "run-command.json").write_text(json.dumps(command))
            (dest / "processes.json").write_text(json.dumps([
                dict(isGameTestJvm=True, pid=100 + i, cwd=cwd) for i, cwd in enumerate(roots.values())
            ]))
            for suite in suites:
                root = ET.Element("testsuite")
                for case in suite["expectedTestcases"]:
                    ET.SubElement(root, "testcase", case)
                ET.ElementTree(root).write(dest / "reports" / f"{suite['id']}.xml")

    def errors(self):
        return gate.verify(self.root, self.manifest, 2)[0]

    def test_selected_explicit_and_all_shards(self):
        self.assertEqual(["a", "c"], [s["id"] for s in runner.choose_suites(self.manifest, ["selected"], 1, 0)])
        self.assertEqual(["a", "c"], [s["id"] for s in runner.choose_suites(self.manifest, ["all"], 2, 0)])
        self.assertEqual(["b"], [s["id"] for s in runner.choose_suites(self.manifest, ["all"], 2, 1)])
        self.assertEqual(["a", "c", "b"], [s["id"] for s in runner.choose_suites(self.manifest, ["selected", "b", "a"], 1, 0)])
        with self.assertRaises(ValueError):
            runner.choose_suites(self.manifest, ["unknown"], 1, 0)
        with self.assertRaises(ValueError):
            runner.choose_suites(self.manifest, ["selected"], 3, 0)

    def test_complete_real_manifest_partition(self):
        manifest = json.loads(runner.DESCRIPTORS.read_text())
        shards = [s["id"] for i in range(6) for s in runner.choose_suites(manifest, ["all"], 6, i)]
        self.assertCountEqual([s["id"] for s in manifest], shards)
        self.assertEqual(len(shards), len(set(shards)))

    def test_complete_evidence(self):
        errors, summary = gate.verify(self.root, self.manifest, 2)
        self.assertEqual([], errors)
        self.assertEqual(3, summary["observedIds"])
        self.assertTrue(summary["gatePassed"])

    def test_missing_suite(self):
        (self.root / "gametest-shard-1/reports/b.xml").unlink()
        self.assertTrue(self.errors())

    def test_missing_summary(self):
        (self.root / "gametest-shard-1/run-summary.json").unlink()
        self.assertTrue(self.errors())

    def test_dry_run_or_failed_shard(self):
        p = self.root / "gametest-shard-0/run-summary.json"
        summary = json.loads(p.read_text())
        summary["dryRun"] = True
        p.write_text(json.dumps(summary))
        self.assertTrue(self.errors())

    def test_wrong_runtime_root(self):
        p = self.root / "gametest-shard-0/run-summary.json"
        summary = json.loads(p.read_text())
        summary["runtimeRootMismatches"] = ["unexpected"]
        p.write_text(json.dumps(summary))
        self.assertTrue(self.errors())

    def test_process_evidence_missing_or_wrong_even_with_green_summary(self):
        p = self.root / "gametest-shard-1/processes.json"
        p.write_text(json.dumps([dict(isGameTestJvm=True, pid=100, cwd="/wrong")]))
        self.assertTrue(self.errors())

    def test_failure_even_with_green_summary(self):
        p = self.root / "gametest-shard-0/reports/a.xml"
        p.write_text('<testsuite><testcase classname="X" name="a"><failure/></testcase></testsuite>')
        self.assertTrue(self.errors())

    def test_duplicate_even_with_green_summary(self):
        p = self.root / "gametest-shard-0/reports/a.xml"
        p.write_text('<testsuite><testcase classname="X" name="a"/><testcase classname="X" name="a"/></testsuite>')
        self.assertTrue(self.errors())

    def test_malformed_xml(self):
        p = self.root / "gametest-shard-0/reports/a.xml"
        p.write_text('<testsuite><testcase')
        self.assertTrue(self.errors())
        self.assertEqual(1, runner.parse_report(p)["errors"])

    def test_unexpected_report(self):
        p = self.root / "gametest-shard-0/reports/b.xml"
        p.write_text('<testsuite><testcase classname="X" name="b"/></testsuite>')
        self.assertTrue(self.errors())

    def test_skip(self):
        p = self.root / "gametest-shard-0/reports/a.xml"
        p.write_text('<testsuite><testcase classname="X" name="a"><skipped/></testcase></testsuite>')
        self.assertTrue(self.errors())


if __name__ == "__main__":
    unittest.main(verbosity=2)
