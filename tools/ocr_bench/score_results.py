#!/usr/bin/env python3
"""Score the Tesseract.js P0.8 run against the committed corpus ground truth.

CER is computed over NFC-normalized characters with all whitespace removed, so it measures
Myanmar cluster/mark accuracy rather than word segmentation. WER uses whitespace tokens and
is reported separately because Myanmar phrase spacing is inconsistent between engines.
"""

from __future__ import annotations

import json
import pathlib
import statistics
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parent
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


def error_rate(expected: str, actual: str, unit: str) -> float:
    if unit == "char":
        expected, actual = compact(expected), compact(actual)
    else:
        expected, actual = normalize(expected), normalize(actual)
    if not expected:
        return 0.0 if not actual else 1.0
    return edit_distance(expected, actual) / len(expected)


def pct(value: float) -> str:
    return f"{value * 100:.1f}%"


def main() -> None:
    metadata = json.loads((CORPUS / "metadata.json").read_text(encoding="utf-8"))
    truth = {sample["id"]: sample["ground_truth"] for sample in metadata["samples"]}
    raw = json.loads((RESULTS / "raw_tesseract.json").read_text(encoding="utf-8"))

    summary = {
        "engine": raw["engine"],
        "models": raw["models"],
        "runs": [],
    }
    lines = [
        "| Configuration | Samples | CER (chars) | WER (whitespace) | Mean confidence | Mean latency |",
        "|---|---:|---:|---:|---:|---:|",
    ]
    for run in raw["runs"]:
        rows = []
        for result in run["results"]:
            expected = truth[result["sample_id"]]
            rows.append(
                {
                    **result,
                    "cer": error_rate(expected, result["text"], "char"),
                    "wer": error_rate(expected, result["text"], "word"),
                }
            )
        cer = statistics.fmean(row["cer"] for row in rows)
        wer = statistics.fmean(row["wer"] for row in rows)
        confidence = statistics.fmean(row["confidence"] for row in rows)
        latency = statistics.fmean(row["elapsedMs"] for row in rows)
        summary["runs"].append(
            {
                "id": run["id"],
                "langs": run["langs"],
                "psm": run["psm"],
                "notes": run["notes"],
                "overallCer": round(cer, 4),
                "overallWer": round(wer, 4),
                "meanConfidence": round(confidence, 2),
                "meanLatencyMs": round(latency, 2),
                "samples": [
                    {
                        "sample_id": row["sample_id"],
                        "script": row["script"],
                        "degradation": row["degradation"],
                        "cer": round(row["cer"], 4),
                        "wer": round(row["wer"], 4),
                        "confidence": row["confidence"],
                        "latencyMs": row["elapsedMs"],
                        "text": normalize(row["text"]),
                    }
                    for row in rows
                ],
            }
        )
        lines.append(
            f"| `{run['id']}` ({run['langs']}, psm {run['psm']}) | {len(rows)} | "
            f"{pct(cer)} | {pct(wer)} | {confidence:.1f}% | {latency:.0f} ms |"
        )

    (RESULTS / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    (RESULTS / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")

    for run in summary["runs"]:
        print(f"\n{run['id']}: CER {pct(run['overallCer'])} WER {pct(run['overallWer'])}")
        for sample in run["samples"]:
            print(
                f"  {sample['sample_id']:22s} CER {pct(sample['cer']):>6s} "
                f"WER {pct(sample['wer']):>6s} conf {sample['confidence']:5.1f}%"
            )
    print("\n" + "\n".join(lines))


if __name__ == "__main__":
    main()
