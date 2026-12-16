"""Deterministic scoring rules (version 1) for the extraction benchmark.

Scoring is pure: it never reads the clock, never touches the network and never strips
Myanmar combining marks. The only removed characters are BOM (U+FEFF) and ZWSP (U+200B),
matching the existing P0.8/P0.13 comparison convention; ZWNJ/ZWJ and all marks are kept.
"""

from __future__ import annotations

import re
import statistics
import unicodedata
from typing import Any

LATEX_TOKEN = re.compile(r"\\[A-Za-z]+|[A-Za-z0-9]|[^\sA-Za-z0-9]")


def normalize_text(text: str) -> str:
    text = unicodedata.normalize("NFC", text)
    text = text.replace("\ufeff", "").replace("\u200b", "")
    return " ".join(text.split())


def compact_text(text: str) -> str:
    return "".join(normalize_text(text).split())


def edit_distance(left: str, right: str) -> int:
    if len(left) < len(right):
        left, right = right, left
    previous = list(range(len(right) + 1))
    for i, left_item in enumerate(left, start=1):
        current = [i]
        for j, right_item in enumerate(right, start=1):
            current.append(
                min(
                    current[-1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + (left_item != right_item),
                )
            )
        previous = current
    return previous[-1]


def error_rate(expected: str, actual: str, unit: str) -> float:
    if unit == "char":
        sequences = (compact_text(expected), compact_text(actual))
    else:
        sequences = (normalize_text(expected).split(), normalize_text(actual).split())
    expected_seq, actual_seq = sequences
    if not expected_seq:
        return 0.0 if not actual_seq else 1.0
    return edit_distance(expected_seq, actual_seq) / len(expected_seq)


def normalize_latex(latex: str) -> str:
    return "".join(unicodedata.normalize("NFC", latex).split())


def latex_tokens(latex: str) -> list[str]:
    return LATEX_TOKEN.findall(unicodedata.normalize("NFC", latex))


def text_metrics(expected: str | None, predicted: str | None) -> dict[str, float] | None:
    if expected is None:
        return None
    actual = predicted or ""
    cer = error_rate(expected, actual, "char")
    wer = error_rate(expected, actual, "word")
    exact = 1.0 if normalize_text(expected) == normalize_text(actual) else 0.0
    return {"cer": cer, "wer": wer, "exactMatch": exact}


def box_iou(first: list[float], second: list[float]) -> float:
    ax, ay, aw, ah = first
    bx, by, bw, bh = second
    left = max(ax, bx)
    top = max(ay, by)
    right = min(ax + aw, bx + bw)
    bottom = min(ay + ah, by + bh)
    inter_w = max(0.0, right - left)
    inter_h = max(0.0, bottom - top)
    intersection = inter_w * inter_h
    if intersection <= 0:
        return 0.0
    union = aw * ah + bw * bh - intersection
    return 0.0 if union <= 0 else intersection / union


def layout_metrics(
    truth_regions: list[dict[str, Any]], predicted_regions: list[dict[str, Any]] | None
) -> dict[str, float | int | None] | None:
    truth = [
        {
            "box": [float(v) for v in region["bbox"]],
            "order": int(region["reading_order"]),
            "kind": region["kind"],
        }
        for region in truth_regions
    ]
    predicted = [
        {
            "box": [float(v) for v in region["box"]],
            "order": int(region["readingIndex"]),
        }
        for region in (predicted_regions or [])
    ]
    pairs = []
    for ti, t in enumerate(truth):
        for pi, p in enumerate(predicted):
            value = box_iou(t["box"], p["box"])
            if value >= 0.5:
                pairs.append((value, ti, pi))
    pairs.sort(key=lambda item: (-item[0], item[1], item[2]))
    used_t: set[int] = set()
    used_p: set[int] = set()
    matches: list[tuple[int, int, float]] = []
    for value, ti, pi in pairs:
        if ti in used_t or pi in used_p:
            continue
        used_t.add(ti)
        used_p.add(pi)
        matches.append((ti, pi, value))

    matched = len(matches)
    precision = (matched / len(predicted)) if predicted else (1.0 if not truth else 0.0)
    recall = (matched / len(truth)) if truth else (1.0 if not predicted else 0.0)
    mean_iou = (sum(item[2] for item in matches) / matched) if matched else 0.0

    order_pairs = 0
    order_agree = 0
    for i in range(len(matches)):
        ti_a, pi_a, _ = matches[i]
        for j in range(i + 1, len(matches)):
            ti_b, pi_b, _ = matches[j]
            if truth[ti_a]["order"] == truth[ti_b]["order"]:
                continue
            order_pairs += 1
            truth_first = truth[ti_a]["order"] < truth[ti_b]["order"]
            pred_first = predicted[pi_a]["order"] < predicted[pi_b]["order"]
            if truth_first == pred_first:
                order_agree += 1
    reading_order = (order_agree / order_pairs) if order_pairs else None
    return {
        "precision": precision,
        "recall": recall,
        "meanIou": mean_iou,
        "readingOrderAccuracy": reading_order,
        "matchedRegions": matched,
        "truthRegions": len(truth),
        "predictedRegions": len(predicted),
    }


def table_metrics(
    truth_tables: list[dict[str, Any]], predicted_table: dict[str, Any] | None
) -> dict[str, float | int | None] | None:
    if not truth_tables:
        return None
    truth_cells = truth_tables[0]["cells"]
    truth_anchors = {(cell["row"], cell["col"]): cell for cell in truth_cells}
    predicted = predicted_table or {"rows": 0, "columns": 0, "cells": []}
    pred_cells = predicted.get("cells") or []
    pred_anchors = {}
    for cell in pred_cells:
        key = (cell.get("row"), cell.get("col"))
        if key not in pred_anchors:
            pred_anchors[key] = cell

    matched_keys = set(truth_anchors) & set(pred_anchors)
    precision = (len(matched_keys) / len(pred_anchors)) if pred_anchors else (1.0 if not truth_anchors else 0.0)
    recall = (len(matched_keys) / len(truth_anchors)) if truth_anchors else (1.0 if not pred_anchors else 0.0)
    f1 = (2 * precision * recall / (precision + recall)) if (precision + recall) > 0 else 0.0

    structure_matches = 0
    merged_total = 0
    merged_recovered = 0
    text_errors = []
    for key, truth_cell in truth_anchors.items():
        t_row_span = int(truth_cell.get("row_span", 1))
        t_col_span = int(truth_cell.get("col_span", 1))
        pred_cell = pred_anchors.get(key)
        if pred_cell is not None:
            p_row_span = int(pred_cell.get("rowSpan", pred_cell.get("row_span", 1)))
            p_col_span = int(pred_cell.get("colSpan", pred_cell.get("col_span", 1)))
            if (p_row_span, p_col_span) == (t_row_span, t_col_span):
                structure_matches += 1
        is_merged = t_row_span > 1 or t_col_span > 1
        if is_merged:
            merged_total += 1
            if pred_cell is not None:
                p_row_span = int(pred_cell.get("rowSpan", pred_cell.get("row_span", 1)))
                p_col_span = int(pred_cell.get("colSpan", pred_cell.get("col_span", 1)))
                if (p_row_span, p_col_span) == (t_row_span, t_col_span):
                    merged_recovered += 1
        predicted_text = pred_cell.get("text", "") if pred_cell is not None else ""
        text_errors.append(error_rate(str(truth_cell.get("text", "")), str(predicted_text), "char"))

    return {
        "cellDetectionF1": f1,
        "cellPrecision": precision,
        "cellRecall": recall,
        "structureSimilarity": structure_matches / len(truth_anchors) if truth_anchors else 0.0,
        "cellTextCer": statistics.fmean(text_errors) if text_errors else 0.0,
        "mergedSpansRecovered": merged_recovered,
        "mergedSpansTotal": merged_total,
        "mergedSpanRecall": (merged_recovered / merged_total) if merged_total else None,
        "rowsColumnsMatch": 1.0
        if predicted_table is not None
        and predicted.get("rows") == truth_tables[0].get("rows")
        and predicted.get("columns") == truth_tables[0].get("columns")
        else 0.0,
    }


def math_metrics(
    truth_equations: list[dict[str, Any]], predicted_math: dict[str, Any] | None
) -> dict[str, float | int | None] | None:
    if not truth_equations:
        return None
    predicted_latex = (predicted_math or {}).get("latex") or ""
    exact = 0
    normalized = 0
    symbol_scores = []
    for equation in truth_equations:
        truth_latex = equation["latex"]
        if predicted_latex.strip() == truth_latex.strip():
            exact += 1
        if predicted_latex and normalize_latex(predicted_latex) == normalize_latex(truth_latex):
            normalized += 1
        truth_tokens = latex_tokens(truth_latex)
        predicted_tokens = latex_tokens(predicted_latex)
        if truth_tokens:
            error = edit_distance(truth_tokens, predicted_tokens) / len(truth_tokens)
            symbol_scores.append(max(0.0, 1.0 - error))
        else:
            symbol_scores.append(1.0 if not predicted_tokens else 0.0)
    total = len(truth_equations)
    return {
        "exactMatchRate": exact / total,
        "normalizedMatchRate": normalized / total,
        "symbolAccuracy": statistics.fmean(symbol_scores),
        "truthEquations": total,
    }


def rejection_metrics(
    expected: dict[str, Any], result: dict[str, Any]
) -> dict[str, float | int]:
    failures = result.get("failures") or []
    codes = {item.get("code") for item in failures if isinstance(item, dict)}
    accepted = set(expected.get("acceptedCodes", []))
    emitted_content = any(
        result.get(key) not in (None, [], {})
        for key in ("text", "regions", "table", "math")
    )
    if not failures:
        outcome = "accepted_invalid"
    elif codes & accepted and not emitted_content:
        outcome = "rejected"
    elif emitted_content:
        outcome = "fabricated_content"
    else:
        outcome = "wrong_error_code"
    return {
        "rejectionCorrect": 1.0 if outcome == "rejected" else 0.0,
        "rejectionOutcomeCode": outcome,
    }
