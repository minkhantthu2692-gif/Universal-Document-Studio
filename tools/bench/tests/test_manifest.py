"""Manifest, external manifest and threshold contract tests."""

from __future__ import annotations

import copy
import pathlib
import sys
import unittest

BENCH_DIR = pathlib.Path(__file__).resolve().parents[1]
REPO_ROOT = BENCH_DIR.parents[1]
sys.path.insert(0, str(BENCH_DIR))

import bench  # noqa: E402
from bench_lib import BenchError  # noqa: E402
from bench_lib.manifest import (  # noqa: E402
    ManifestError,
    load_external_manifest,
    load_manifest,
    validate_manifest,
)

PRIVATE_MARKERS = ("private", "personal", "secret", "password", "api_key", "token")


class ManifestTest(unittest.TestCase):
    def test_committed_smoke_manifest_is_valid_and_covers_tracks(self) -> None:
        manifest = load_manifest(REPO_ROOT)
        self.assertEqual(manifest["schemaVersion"], 1)
        self.assertEqual(manifest["pathBase"], "repo-root")
        ids = [sample["id"] for sample in manifest["samples"]]
        self.assertEqual(len(ids), len(set(ids)))
        tracks = {sample["track"] for sample in manifest["samples"]}
        for required in (
            "digital_text",
            "printed_ocr",
            "preprocessing",
            "layout",
            "table",
            "math",
            "figure_chart",
            "malformed",
        ):
            self.assertIn(required, tracks)
        for sample in manifest["samples"]:
            self.assertNotIn(sample["provenance"]["kind"], ("private", "personal"))
            self.assertTrue(sample["groundTruth"] is not None or sample["structure"] is not None)
            for marker in PRIVATE_MARKERS:
                self.assertNotIn(marker, sample["file"].lower())
        layout = [s for s in manifest["samples"] if s["track"] == "layout"]
        self.assertEqual(len(layout), 3)
        tables = {s["labels"]["layout"] for s in manifest["samples"] if s["track"] == "table"}
        self.assertEqual(tables, {"borderless", "merged_cells"})
        self.assertEqual(
            sum(1 for s in manifest["samples"] if s["labels"]["expectation"] == "known_unsupported"),
            4,
        )

    def test_tampered_hash_and_private_provenance_are_rejected(self) -> None:
        manifest = load_manifest(REPO_ROOT)
        tampered = copy.deepcopy(manifest)
        tampered["samples"][0]["sha256"] = "0" * 64
        with self.assertRaises(ManifestError):
            validate_manifest(REPO_ROOT, tampered)

        private = copy.deepcopy(manifest)
        private["samples"][0]["provenance"] = {
            "kind": "private",
            "license": "none",
            "consent": None,
        }
        with self.assertRaises(ManifestError):
            validate_manifest(REPO_ROOT, private)

        missing_consent = copy.deepcopy(manifest)
        missing_consent["samples"][0]["provenance"] = {
            "kind": "consented",
            "license": "CC-BY-4.0",
            "consent": None,
        }
        with self.assertRaises(ManifestError):
            validate_manifest(REPO_ROOT, missing_consent)

        traversal = copy.deepcopy(manifest)
        traversal["samples"][0]["file"] = "../outside.png"
        with self.assertRaises(ManifestError):
            validate_manifest(REPO_ROOT, traversal)

    def test_external_manifest_indexes_pinned_licenses_only(self) -> None:
        external = load_external_manifest(REPO_ROOT)
        self.assertEqual(len(external["samples"]), 40)
        for sample in external["samples"]:
            self.assertEqual(sample["provenance"]["kind"], "licensed")
            self.assertIsNone(sample["provenance"]["consent"])
            self.assertIn(".local", sample["localMetadata"])
            self.assertIn(sample["track"], ("handwriting",))

    def test_thresholds_are_all_proposed_without_values(self) -> None:
        thresholds = bench.load_thresholds(REPO_ROOT)
        self.assertEqual(thresholds["schemaVersion"], 1)
        self.assertGreaterEqual(thresholds["minAggregateSamples"], 2)
        self.assertTrue(thresholds["rules"])
        for rule in thresholds["rules"]:
            self.assertEqual(rule["status"], "proposed")
            self.assertIsNone(rule["value"])
            self.assertGreaterEqual(rule["minSamples"], 10)

    def test_proposed_threshold_with_value_is_rejected(self) -> None:
        thresholds = bench.load_thresholds(REPO_ROOT)
        thresholds["rules"][0]["value"] = 0.1
        with self.assertRaises(BenchError):
            bench.validate_thresholds(thresholds)

    def test_generated_smoke_fixtures_have_expected_signatures(self) -> None:
        pdf = (REPO_ROOT / "tools/bench/corpora/digital_text/digital_text_pdf.pdf").read_bytes()
        self.assertTrue(pdf.startswith(b"%PDF-1.4"))
        self.assertTrue(pdf.rstrip().endswith(b"%%EOF"))
        zip_bytes = (REPO_ROOT / "tools/bench/corpora/digital_text/digital_text_docx.docx").read_bytes()
        self.assertTrue(zip_bytes.startswith(b"PK\x03\x04"))
        malformed = (REPO_ROOT / "tools/bench/corpora/malformed/malformed_truncated.png").read_bytes()
        self.assertTrue(malformed.startswith(b"\x89PNG\r\n\x1a\n"))
        self.assertGreater(len(malformed), 20)


if __name__ == "__main__":
    unittest.main()
