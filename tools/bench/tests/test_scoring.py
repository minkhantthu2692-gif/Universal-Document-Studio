"""Unit tests for deterministic scoring rules (scoring rules version 1)."""

from __future__ import annotations

import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))

from bench_lib.scoring import (  # noqa: E402
    edit_distance,
    error_rate,
    latex_tokens,
    layout_metrics,
    math_metrics,
    normalize_text,
    rejection_metrics,
    table_metrics,
    text_metrics,
)


class TextScoringTest(unittest.TestCase):
    def test_nfc_and_format_character_policy_keeps_myanmar_marks(self) -> None:
        # U+1025 + U+102E composes to U+1026 under NFC; combining marks are not stripped.
        self.assertEqual(normalize_text("  \ufeffဥ\u102e  စာ\u200b  "), "ဦ စာ")
        self.assertIn("\u1039", normalize_text("က္က"))
        self.assertIn("\u200d", normalize_text("က\u200dက"))

    def test_cer_and_wer(self) -> None:
        expected = "abc def"
        self.assertEqual(error_rate(expected, "abc def", "char"), 0.0)
        self.assertEqual(error_rate(expected, "abc xyz", "char"), 0.5)
        self.assertEqual(error_rate(expected, "abc xyz", "word"), 0.5)
        self.assertEqual(error_rate("", "", "char"), 0.0)
        self.assertEqual(error_rate("", "x", "char"), 1.0)
        self.assertEqual(edit_distance("kitten", "sitting"), 3)

    def test_text_metrics_exact_and_empty_prediction(self) -> None:
        exact = text_metrics("ဥ\u102e", "ဦ")
        self.assertEqual(exact["cer"], 0.0)
        self.assertEqual(exact["wer"], 0.0)
        self.assertEqual(exact["exactMatch"], 1.0)
        missing = text_metrics("abc", None)
        self.assertEqual(missing["cer"], 1.0)
        self.assertEqual(missing["exactMatch"], 0.0)


class LayoutScoringTest(unittest.TestCase):
    def test_exact_regions_and_reading_order(self) -> None:
        truth = [
            {"kind": "HEADING", "bbox": [0, 0, 100, 20], "reading_order": 0},
            {"kind": "COLUMN", "bbox": [0, 30, 100, 50], "reading_order": 1},
        ]
        predicted = [
            {"box": [0, 0, 100, 20], "readingIndex": 0, "class": "HEADING"},
            {"box": [0, 30, 100, 50], "readingIndex": 1, "class": "COLUMN"},
        ]
        metrics = layout_metrics(truth, predicted)
        self.assertEqual(metrics["precision"], 1.0)
        self.assertEqual(metrics["recall"], 1.0)
        self.assertEqual(metrics["meanIou"], 1.0)
        self.assertEqual(metrics["readingOrderAccuracy"], 1.0)

    def test_swapped_reading_order_and_partial_overlap(self) -> None:
        truth = [
            {"kind": "HEADING", "bbox": [0, 0, 100, 20], "reading_order": 0},
            {"kind": "COLUMN", "bbox": [0, 30, 100, 50], "reading_order": 1},
        ]
        predicted = [
            {"box": [0, 0, 100, 20], "readingIndex": 1, "class": "HEADING"},
            {"box": [0, 30, 100, 50], "readingIndex": 0, "class": "COLUMN"},
            {"box": [200, 200, 10, 10], "readingIndex": 2, "class": "COLUMN"},
        ]
        metrics = layout_metrics(truth, predicted)
        self.assertAlmostEqual(metrics["precision"], 2 / 3)
        self.assertEqual(metrics["recall"], 1.0)
        self.assertEqual(metrics["readingOrderAccuracy"], 0.0)

    def test_no_prediction_is_zero_recall_not_missing(self) -> None:
        truth = [{"kind": "COLUMN", "bbox": [0, 0, 10, 10], "reading_order": 0}]
        metrics = layout_metrics(truth, None)
        self.assertEqual(metrics["recall"], 0.0)
        self.assertEqual(metrics["precision"], 0.0)
        self.assertIsNone(metrics["readingOrderAccuracy"])


class TableScoringTest(unittest.TestCase):
    def setUp(self) -> None:
        self.truth = [
            {
                "rows": 2,
                "columns": 2,
                "cells": [
                    {"row": 0, "col": 0, "row_span": 1, "col_span": 2, "text": "Header"},
                    {"row": 1, "col": 0, "row_span": 1, "col_span": 1, "text": "A"},
                    {"row": 1, "col": 1, "row_span": 1, "col_span": 1, "text": "B"},
                ],
            }
        ]

    def test_perfect_table(self) -> None:
        predicted = {
            "rows": 2,
            "columns": 2,
            "cells": [
                {"row": 0, "col": 0, "rowSpan": 1, "colSpan": 2, "text": "Header"},
                {"row": 1, "col": 0, "rowSpan": 1, "colSpan": 1, "text": "A"},
                {"row": 1, "col": 1, "rowSpan": 1, "colSpan": 1, "text": "B"},
            ],
        }
        metrics = table_metrics(self.truth, predicted)
        self.assertEqual(metrics["cellDetectionF1"], 1.0)
        self.assertEqual(metrics["structureSimilarity"], 1.0)
        self.assertEqual(metrics["cellTextCer"], 0.0)
        self.assertEqual(metrics["mergedSpansRecovered"], 1)
        self.assertEqual(metrics["mergedSpansTotal"], 1)

    def test_unrecovered_span_is_reported_not_hidden(self) -> None:
        predicted = {
            "rows": 2,
            "columns": 2,
            "cells": [
                {"row": 0, "col": 0, "text": "Header"},
                {"row": 1, "col": 0, "text": "A"},
                {"row": 1, "col": 1, "text": "X"},
            ],
        }
        metrics = table_metrics(self.truth, predicted)
        self.assertEqual(metrics["mergedSpansRecovered"], 0)
        self.assertEqual(metrics["mergedSpansTotal"], 1)
        self.assertAlmostEqual(metrics["structureSimilarity"], 2 / 3)
        self.assertGreater(metrics["cellTextCer"], 0.0)


class MathScoringTest(unittest.TestCase):
    def test_multi_equation_truth_counts_against_total(self) -> None:
        truth = [{"latex": "E = mc^{2}"}, {"latex": "\\frac{a}{b}"}]
        predicted = {"latex": "E = mc^{2}"}
        metrics = math_metrics(truth, predicted)
        self.assertEqual(metrics["exactMatchRate"], 0.5)
        self.assertEqual(metrics["normalizedMatchRate"], 0.5)
        self.assertGreaterEqual(metrics["symbolAccuracy"], 0.0)

    def test_exact_and_tokenisation(self) -> None:
        metrics = math_metrics([{"latex": "E = mc^{2}"}], {"latex": "E = mc^{2}"})
        self.assertEqual(metrics["exactMatchRate"], 1.0)
        self.assertEqual(metrics["normalizedMatchRate"], 1.0)
        self.assertEqual(metrics["symbolAccuracy"], 1.0)
        self.assertEqual(latex_tokens("\\frac{a}{b}"), ["\\frac", "{", "a", "}", "{", "b", "}"])


class RejectionScoringTest(unittest.TestCase):
    def test_typed_rejection_outcomes(self) -> None:
        expected = {"acceptedCodes": ["DECODE_FAILED", "TRUNCATED_IMAGE"]}
        rejected = rejection_metrics(
            expected,
            {"failures": [{"code": "DECODE_FAILED"}], "text": None},
        )
        self.assertEqual(rejected["rejectionCorrect"], 1.0)
        accepted = rejection_metrics(expected, {"failures": None, "text": None})
        self.assertEqual(accepted["rejectionCorrect"], 0.0)
        self.assertEqual(accepted["rejectionOutcomeCode"], "accepted_invalid")
        wrong = rejection_metrics(
            expected, {"failures": [{"code": "OTHER"}], "text": None}
        )
        self.assertEqual(wrong["rejectionOutcomeCode"], "wrong_error_code")
        fabricated = rejection_metrics(
            expected,
            {"failures": [{"code": "DECODE_FAILED"}], "text": {"raw": "invented"}},
        )
        self.assertEqual(fabricated["rejectionOutcomeCode"], "fabricated_content")


if __name__ == "__main__":
    unittest.main()
