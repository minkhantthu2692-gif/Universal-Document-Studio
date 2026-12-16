"""End-to-end harness tests: smoke run, determinism, device ingest, verify/record, contracts."""

from __future__ import annotations

import copy
import json
import pathlib
import sys
import tempfile
import unittest

BENCH_DIR = pathlib.Path(__file__).resolve().parents[1]
REPO_ROOT = BENCH_DIR.parents[1]
sys.path.insert(0, str(BENCH_DIR))

import bench  # noqa: E402
from bench_lib import BenchError  # noqa: E402
from bench_lib.manifest import load_external_manifest, load_manifest, resolve_external_samples  # noqa: E402
from bench_lib.report import build_summary, evaluate_thresholds  # noqa: E402
from bench_lib.runners import build_request, validate_result_payload  # noqa: E402
from bench_lib.verify import verify_summary  # noqa: E402


class SmokeRunTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.temp = tempfile.TemporaryDirectory()
        cls.out = pathlib.Path(cls.temp.name) / "results"
        code = bench.main(["smoke", "--out", str(cls.out)])
        assert code == 0, "smoke run failed"
        run_dirs = sorted(path for path in cls.out.iterdir() if path.is_dir())
        assert len(run_dirs) == 1
        cls.run_dir = run_dirs[0]
        cls.summary = json.loads((cls.run_dir / "summary.json").read_text(encoding="utf-8"))

    @classmethod
    def tearDownClass(cls) -> None:
        cls.temp.cleanup()

    def test_summary_has_required_sections_and_no_headline_score(self) -> None:
        summary = self.summary
        for key in (
            "schemaVersion",
            "reportVersion",
            "runId",
            "date",
            "scope",
            "config",
            "corpus",
            "tracks",
            "criticalSlices",
            "confidence",
            "performance",
            "robustness",
            "thresholds",
            "limitations",
            "reproduce",
        ):
            self.assertIn(key, summary)
        self.assertNotIn("headlineScore", summary)
        self.assertNotIn("overallAccuracy", summary)
        self.assertIn("not a universal accuracy guarantee", summary["scope"])
        self.assertEqual(summary["corpus"]["samples"], 33)
        self.assertEqual(summary["config"]["runMode"], "host")
        self.assertEqual(summary["config"]["harnessVersion"], "1")
        self.assertEqual(len(summary["config"]["gitCommit"]), 40)
        self.assertNotIn("generator", json.dumps(summary["config"]).lower().replace("login", ""))

    def test_config_capture_records_complete_host_config_without_personal_data(self) -> None:
        config = self.summary["config"]
        self.assertEqual(config["engine"]["id"], "abstain-reference")
        self.assertIsNone(config["model"])
        self.assertEqual(config["preprocessing"]["variant"], "none")
        self.assertIn("hostProfile", config)
        self.assertIsNone(config["deviceProfile"])
        profile = config["hostProfile"]
        self.assertNotIn("hostname", profile)
        self.assertNotIn("username", profile)

    def test_critical_slices_are_always_present(self) -> None:
        critical = self.summary["criticalSlices"]
        for label in (
            "printed_ocr.Mymr",
            "handwriting",
            "table.merged_cells",
            "expectation.known_unsupported",
            "missing_content",
        ):
            self.assertIn(label, critical)
        self.assertEqual(critical["handwriting"]["status"], "unmeasured")
        self.assertEqual(critical["missing_content"]["status"], "unmeasured")
        self.assertEqual(critical["expectation.known_unsupported"]["n"], 4)

    def test_abstain_runner_scores_as_failure_and_never_fabricates_content(self) -> None:
        robustness = self.summary["robustness"]
        self.assertEqual(robustness["failedSamples"], 33)
        self.assertEqual(robustness["failureRate"], 1.0)
        self.assertEqual(robustness["malformed"]["outcomes"].get("wrong_error_code"), 3)
        confidence = self.summary["confidence"]
        self.assertEqual(confidence["status"], "unmeasured")
        self.assertEqual(confidence["calibrationStatus"], "uncalibrated_evidence")
        performance = self.summary["performance"]
        self.assertEqual(performance["status"], "unmeasured")
        self.assertEqual(performance["runMode"], "host")

    def test_no_threshold_is_ratified(self) -> None:
        thresholds = self.summary["thresholds"]
        self.assertTrue(thresholds)
        for rule in thresholds:
            self.assertEqual(rule["status"], "proposed")
            self.assertIsNone(rule["value"])
            self.assertEqual(rule["evaluation"], "report_only_no_ratified_value")

    def test_markdown_report_has_eight_sections_and_no_headline(self) -> None:
        markdown = (self.run_dir / "summary.md").read_text(encoding="utf-8")
        for index in range(1, 9):
            self.assertIn(f"## {index}.", markdown)
        self.assertIn("No single headline score", markdown)
        self.assertIn("proposed", markdown)

    def test_smoke_output_is_deterministic(self) -> None:
        with tempfile.TemporaryDirectory() as other:
            other_out = pathlib.Path(other) / "results"
            self.assertEqual(bench.main(["smoke", "--out", str(other_out)]), 0)
            other_dir = next(path for path in other_out.iterdir() if path.is_dir())
            first = (self.run_dir / "summary.json").read_text(encoding="utf-8")
            second = (other_dir / "summary.json").read_text(encoding="utf-8")
            self.assertEqual(first, second)
            self.assertEqual(
                (self.run_dir / "summary.md").read_text(encoding="utf-8"),
                (other_dir / "summary.md").read_text(encoding="utf-8"),
            )

    def test_verify_against_itself_passes(self) -> None:
        code = bench.main(
            [
                "verify",
                "--candidate",
                str(self.run_dir),
                "--baseline",
                str(self.run_dir),
            ]
        )
        self.assertEqual(code, 0)

    def test_record_and_verify_detect_regression(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            baselines = pathlib.Path(temp) / "baselines"
            code = bench.main(
                [
                    "record",
                    "--run",
                    str(self.run_dir),
                    "--id",
                    "smoke-test",
                    "--out",
                    str(baselines),
                ]
            )
            self.assertEqual(code, 0)
            self.assertTrue((baselines / "smoke-test" / "summary.json").is_file())
            baseline = json.loads((baselines / "smoke-test" / "summary.json").read_text(encoding="utf-8"))

            synthetic_baseline = {
                "runId": "baseline",
                "corpus": {"manifestSha256": "same"},
                "config": {"id": "cfg-a", "runMode": "host", "scoringRulesVersion": 1},
                "tracks": {
                    "printed_ocr": {
                        "slices": {
                            "script=Mymr": {
                                "metrics": {
                                    "cer": {"n": 5, "status": "measured", "mean": 0.2, "median": 0.2, "p95": 0.2}
                                }
                            }
                        }
                    }
                },
                "criticalSlices": {},
            }
            candidate = copy.deepcopy(synthetic_baseline)
            candidate["tracks"]["printed_ocr"]["slices"]["script=Mymr"]["metrics"]["cer"]["mean"] = 0.3
            result = verify_summary(synthetic_baseline, candidate, 0.02)
            self.assertFalse(result["passed"])
            self.assertTrue(any(item["kind"] == "metric_regression" for item in result["regressions"]))

            candidate_unmeasured = copy.deepcopy(synthetic_baseline)
            candidate_unmeasured["tracks"]["printed_ocr"]["slices"]["script=Mymr"]["metrics"]["cer"] = {
                "n": 0,
                "status": "unmeasured",
            }
            result = verify_summary(synthetic_baseline, candidate_unmeasured, 0.02)
            self.assertFalse(result["passed"])

            mismatched = copy.deepcopy(baseline)
            mismatched["corpus"]["manifestSha256"] = "0" * 64
            result = verify_summary(baseline, mismatched, 0.02)
            self.assertFalse(result["passed"])
            self.assertEqual(result["regressions"][0]["kind"], "incomparable_corpus")

    def test_device_mode_ingests_probe_results(self) -> None:
        manifest = load_manifest(REPO_ROOT)
        layout_samples = [sample for sample in manifest["samples"] if sample["track"] == "layout"]
        config_path = REPO_ROOT / "tools/bench/configs/device-projection-layout.json"
        results = []
        for sample in layout_samples:
            structure = json.loads((REPO_ROOT / sample["structure"]["ref"]).read_text(encoding="utf-8"))
            results.append(
                {
                    "sampleId": sample["id"],
                    "configId": "device-projection-layout",
                    "regions": [
                        {
                            "box": region["bbox"],
                            "readingIndex": region["reading_order"],
                            "class": region["kind"],
                        }
                        for region in structure["regions"]
                    ],
                    "timing": {"coldMs": 12.5, "warmMs": [11.0], "peakPssKb": 2048},
                }
            )
        payload = {
            "schemaVersion": 1,
            "configId": "device-projection-layout",
            "results": results,
        }
        profile = {
            "model": "Test Device",
            "androidVersion": "15",
            "apiLevel": 35,
            "abi": "arm64-v8a",
            "ramClass": "mid",
        }
        with tempfile.TemporaryDirectory() as temp:
            temp_path = pathlib.Path(temp)
            (temp_path / "results.json").write_text(json.dumps(payload), encoding="utf-8")
            (temp_path / "profile.json").write_text(json.dumps(profile), encoding="utf-8")
            out = temp_path / "results"
            code = bench.main(
                [
                    "device",
                    "--config",
                    str(config_path),
                    "--results",
                    str(temp_path / "results.json"),
                    "--device-profile",
                    str(temp_path / "profile.json"),
                    "--out",
                    str(out),
                ]
            )
            self.assertEqual(code, 0)
            run_dir = next(path for path in out.iterdir() if path.is_dir())
            summary = json.loads((run_dir / "summary.json").read_text(encoding="utf-8"))
            self.assertEqual(summary["config"]["runMode"], "device")
            self.assertEqual(summary["config"]["deviceProfile"]["model"], "Test Device")
            self.assertIsNone(summary["config"]["hostProfile"])
            self.assertEqual(summary["tracks"]["layout"]["overallStatus"], "measured")
            overall = summary["tracks"]["layout"]["slices"]["overall"]["metrics"]
            self.assertEqual(overall["precision"]["mean"], 1.0)
            self.assertEqual(overall["recall"]["mean"], 1.0)
            self.assertEqual(overall["readingOrderAccuracy"]["mean"], 1.0)
            self.assertEqual(summary["performance"]["runMode"], "device")
            self.assertEqual(summary["performance"]["status"], "measured")

    def test_device_mode_requires_profile_and_emits_request_without_truth(self) -> None:
        config_path = REPO_ROOT / "tools/bench/configs/device-projection-layout.json"
        with tempfile.TemporaryDirectory() as temp:
            request_path = pathlib.Path(temp) / "request.json"
            code = bench.main(
                [
                    "device",
                    "--config",
                    str(config_path),
                    "--emit-request",
                    str(request_path),
                ]
            )
            self.assertEqual(code, 0)
            request = json.loads(request_path.read_text(encoding="utf-8"))
            self.assertEqual(len(request["samples"]), 3)
            serialized = json.dumps(request)
            self.assertNotIn("groundTruth", serialized)
            self.assertNotIn("structure", serialized)
            self.assertNotIn("regions", serialized)
            self.assertEqual(
                bench.main(["device", "--config", str(config_path)]),
                2,
            )

    def test_full_mode_reports_external_samples_as_resolved_or_unresolved(self) -> None:
        external = load_external_manifest(REPO_ROOT)
        resolved, unresolved = resolve_external_samples(REPO_ROOT, external)
        self.assertEqual(len(resolved) + len(unresolved), len(external["samples"]))
        for item in unresolved:
            self.assertIn("fetcher", item["reason"])


class ContractTest(unittest.TestCase):
    def test_request_never_carries_ground_truth(self) -> None:
        manifest = load_manifest(REPO_ROOT)
        config = json.loads(
            (REPO_ROOT / "tools/bench/configs/abstain-reference.smoke.json").read_text(encoding="utf-8")
        )
        request = build_request(REPO_ROOT, config, "digest", manifest["samples"][:2])
        serialized = json.dumps(request)
        self.assertNotIn("groundTruth", serialized)
        self.assertNotIn("structure", serialized)
        self.assertEqual(set(request["samples"][0]), {"id", "track", "file", "media", "labels"})

    def test_result_contract_rejects_unknown_keys_and_unrequested_samples(self) -> None:
        base = {
            "schemaVersion": 1,
            "configId": "cfg",
            "results": [{"sampleId": "a", "configId": "cfg"}],
        }
        self.assertEqual(len(validate_result_payload(base, "cfg", ["a"])), 1)
        with self.assertRaises(BenchError):
            validate_result_payload({**base, "extra": 1}, "cfg", ["a"])
        with self.assertRaises(BenchError):
            validate_result_payload(base, "other", ["a"])
        with self.assertRaises(BenchError):
            validate_result_payload(base, "cfg", ["b"])
        bad = copy.deepcopy(base)
        bad["results"][0]["unknown"] = 1
        with self.assertRaises(BenchError):
            validate_result_payload(bad, "cfg", ["a"])
        bad_confidence = copy.deepcopy(base)
        bad_confidence["results"][0]["confidence"] = [
            {"scope": "page", "value": 50, "scale": "PERCENT_0_100"}
        ]
        self.assertEqual(len(validate_result_payload(bad_confidence, "cfg", ["a"])), 1)
        bad_scale = copy.deepcopy(base)
        bad_scale["results"][0]["confidence"] = [
            {"scope": "page", "value": 50, "scale": "PERCENT"}
        ]
        with self.assertRaises(BenchError):
            validate_result_payload(bad_scale, "cfg", ["a"])

    def test_missing_results_count_as_failures(self) -> None:
        manifest = load_manifest(REPO_ROOT)
        thresholds = bench.load_thresholds(REPO_ROOT)
        captured = json.loads(
            (REPO_ROOT / "tools/bench/configs/abstain-reference.smoke.json").read_text(encoding="utf-8")
        )
        captured = {
            "schemaVersion": 1,
            "harnessVersion": "1",
            "scoringRulesVersion": 1,
            "gitCommit": "0" * 40,
            "corpusManifestSha256": "0" * 64,
            "id": captured["id"],
            "runMode": "host",
            "engine": captured["engine"],
            "model": None,
            "packs": [],
            "preprocessing": captured["preprocessing"],
            "languageHints": captured["languageHints"],
            "parameters": {},
            "tracks": None,
            "seed": 0,
            "runner": captured["runner"],
            "hostProfile": None,
            "deviceProfile": None,
        }
        samples = manifest["samples"][:2]
        summary = build_summary(
            REPO_ROOT,
            samples,
            "digest",
            captured,
            [],
            thresholds,
            "test-run",
            "2026-12-16",
            [],
        )
        self.assertEqual(summary["robustness"]["failedSamples"], 2)
        codes = {
            code
            for entry in summary["sampleScores"]
            for code in entry["failureCodes"]
        }
        self.assertEqual(codes, {"MISSING_RESULT"})

    def test_threshold_lifecycle_evaluation_mechanism(self) -> None:
        thresholds = bench.load_thresholds(REPO_ROOT)
        synthetic = copy.deepcopy(thresholds)
        synthetic["rules"] = [
            {
                "id": "synthetic.gate",
                "track": "demo",
                "slice": {},
                "metric": "cer",
                "operator": "<=",
                "value": 0.2,
                "minSamples": 2,
                "ci": "none",
                "status": "ratified",
                "note": "test only",
            }
        ]
        summary = {
            "tracks": {
                "demo": {
                    "slices": {
                        "overall": {
                            "metrics": {
                                "cer": {"n": 2, "status": "measured", "mean": 0.1, "median": 0.1, "p95": 0.1}
                            }
                        }
                    }
                }
            }
        }
        self.assertEqual(evaluate_thresholds(summary, synthetic)[0]["evaluation"], "pass")
        summary["tracks"]["demo"]["slices"]["overall"]["metrics"]["cer"]["mean"] = 0.3
        self.assertEqual(evaluate_thresholds(summary, synthetic)[0]["evaluation"], "fail")
        summary["tracks"]["demo"]["slices"]["overall"]["metrics"]["cer"] = {"n": 1, "status": "insufficient_n"}
        self.assertEqual(evaluate_thresholds(summary, synthetic)[0]["evaluation"], "insufficient_n")


if __name__ == "__main__":
    unittest.main()
