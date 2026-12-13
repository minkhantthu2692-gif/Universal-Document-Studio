#!/usr/bin/env python3
"""Score the desktop OCR before/after comparison for P0.11.

CER is computed over NFC-normalized characters with all whitespace removed, matching the P0.8
scoring convention. Timings are desktop WASM wall times and are not Android measurements.
"""

from __future__ import annotations

import json
import pathlib
import statistics
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parent
OCR_ROOT = ROOT.parent / "ocr_bench"
CORPUS = ROOT / "corpus"
RESULTS = ROOT / "results"


def normalize(text: str) -> str:
    text = unicodedata.normalize("NFC", text)
    text = text.replace("\u200b", "").replace("\ufeff", "")
    return " ".join(text.split())


def compact(text: str) -> str:
    return "".join(normalize(text).split())


def edit_distance(left: str, right: str) -> int:
    if len(left) < len(right):
        left, right = right, left
    previous = list(range(len(right) + 1))
    for i, left_char in enumerate(left, start=1):
        current = [i]
        for j, right_char in enumerate(right, start=1):
            current.append(
                min(
                    current[-1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + (left_char != right_char),
                )
            )
        previous = current
    return previous[-1]


def cer(expected: str, actual: str) -> float:
    expected, actual = compact(expected), compact(actual)
    if not expected:
        return 0.0 if not actual else 1.0
    return edit_distance(expected, actual) / len(expected)


def main() -> None:
    metadata = json.loads((CORPUS / "metadata.json").read_text(encoding="utf-8"))
    truth = {sample["id"]: sample["ground_truth"] for sample in metadata["samples"]}
    raw = json.loads((RESULTS / "raw_ocr_variants.json").read_text(encoding="utf-8"))

    before_by_id = {row["image"].removesuffix(".png"): row for row in raw["before"]}
    after_by_id = {row["image"].removesuffix(".png"): row for row in raw["after"]}

    rows = []
    for sample_id, expected in truth.items():
        before = before_by_id[sample_id]
        after = after_by_id[sample_id]
        before_cer = cer(expected, before["text"])
        after_cer = cer(expected, after["text"])
        rows.append(
            {
                "id": sample_id,
                "degradation": next(
                    s["degradation"] for s in metadata["samples"] if s["id"] == sample_id
                ),
                "before_cer": before_cer,
                "after_cer": after_cer,
                "delta": after_cer - before_cer,
                "before_conf": before["confidence"],
                "after_conf": after["confidence"],
                "before_ms": before["elapsedMs"],
                "after_ms": after["elapsedMs"],
            }
        )

    mean_before = statistics.fmean(row["before_cer"] for row in rows)
    mean_after = statistics.fmean(row["after_cer"] for row in rows)
    improved = sum(1 for row in rows if row["after_cer"] < row["before_cer"])
    worsened = sum(1 for row in rows if row["after_cer"] > row["before_cer"])
    unchanged = len(rows) - improved - worsened

    # Pull planned operations from the Kotlin signals CSV when it exists.
    signals_csv = ROOT.parent.parent / "app" / "build" / "preprocess-spike" / "signals.csv"
    ops_by_id = {}
    if signals_csv.exists():
        import csv

        with signals_csv.open(encoding="utf-8", newline="") as handle:
            for row in csv.DictReader(handle):
                ops_by_id[row["image"]] = row.get("operations", "")

    lines = [
        "# P0.11 OCR before/after comparison",
        "",
        "- Engine: Tesseract.js WASM, `mya+eng`, `psm 6`, `tessdata_fast`.",
        "- Host: Windows desktop, Node " + raw["engine"]["host"].split("Node")[-1].strip(),
        "- Variants: grey preprocessing plan from the Kotlin spike; no binary variant passed to Tesseract.",
        "- CER is NFC-normalized and whitespace-free.",
        "",
        "| Sample | Degradation | Before CER | After CER | Delta | Ops |",
        "|---|---|---:|---:|---:|---|",
    ]
    for row in rows:
        lines.append(
            f"| `{row['id']}` | {row['degradation']} | {row['before_cer']*100:.1f}% | "
            f"{row['after_cer']*100:.1f}% | {(row['after_cer']-row['before_cer'])*100:+.1f} pp | "
            f"{ops_by_id.get(row['id'], '') or 'none'} |"
        )
    lines += [
        "",
        f"**Mean CER:** {mean_before*100:.1f}% before -> {mean_after*100:.1f}% after "
        f"({(mean_after-mean_before)*100:+.1f} pp).",
        f"**Samples:** {improved} improved, {worsened} worsened, {unchanged} unchanged.",
        "",
        "| Sample | Before conf | After conf | Before ms | After ms |",
        "|---|---:|---:|---:|---:|",
    ]
    for row in rows:
        lines.append(
            f"| `{row['id']}` | {row['before_conf']:.1f}% | {row['after_conf']:.1f}% | "
            f"{row['before_ms']:.0f} | {row['after_ms']:.0f} |"
        )
    lines += [
        "",
        "Timings are desktop WASM wall times including decoding; not Android measurements.",
    ]

    RESULTS.mkdir(parents=True, exist_ok=True)
    (RESULTS / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    (RESULTS / "summary.json").write_text(
        json.dumps(
            {
                "engine": raw["engine"],
                "meanBeforeCer": round(mean_before, 4),
                "meanAfterCer": round(mean_after, 4),
                "improved": improved,
                "worsened": worsened,
                "unchanged": unchanged,
                "samples": rows,
            },
            ensure_ascii=False,
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    print("\n".join(lines))


if __name__ == "__main__":
    RESULTS.mkdir(parents=True, exist_ok=True)
    main()
