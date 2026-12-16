"""Extraction benchmark harness library (P2.16)."""

from __future__ import annotations

class BenchError(RuntimeError):
    """Raised for harness, runner, configuration or verification failures."""


HARNESS_VERSION = "1"
SCORING_RULES_VERSION = 1
SUPPORTED_TRACKS = (
    "digital_text",
    "printed_ocr",
    "preprocessing",
    "layout",
    "table",
    "math",
    "handwriting",
    "figure_chart",
    "malformed",
)
TEXT_TRACKS = ("digital_text", "printed_ocr", "preprocessing", "handwriting")
STRUCTURE_TRACKS = ("layout", "table", "math", "figure_chart")
