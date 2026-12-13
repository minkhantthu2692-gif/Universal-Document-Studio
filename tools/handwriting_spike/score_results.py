#!/usr/bin/env python3
"""Score P0.13 handwriting runs without redistributing third-party text.

Raw engine output and ground truth stay under `.local/`; this script writes only
per-sample error rates, latency and aggregate scores to `results/` for the committed
spike report. Two corpora are scored:

  * IAM-line (English handwriting, TrOCR + Tesseract printed control)
  * BHSD (Burmese handwriting, Tesseract printed `mya` control)
"""

from __future__ import annotations

import json
import pathlib
import statistics
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parent
LOCAL = ROOT / ".local"
RESULTS = ROOT / "results"

CORPORA = [
    {
        "id": "iam",
        "title": "IAM-line, English handwriting (Teklia/IAM-line, MIT card)",
        "metadata": LOCAL / "iam" / "metadata.json",
        "raws": [
            ("raw_tesseract.json", "Tesseract control"),
            ("raw_trocr.json", "TrOCR"),
        ],
        "out": "summary_iam.json",
    },
    {
        "id": "bhsd",
        "title": "BHSD, Burmese handwriting, sentence NAT_01 across 20 writers (CC BY 4.0)",
        "metadata": LOCAL / "bhsd" / "metadata.json",
        "raws": [("raw_burmese.json", "Tesseract mya control")],
        "out": "summary_bhsd.json",
    },
]


def normalize(text: str) -> str:
    text = unicodedata.normalize("NFC", text)
    for hidden in ("\u200b", "\u200c", "\u200d", "\ufeff"):
        text = text.replace(hidden, "")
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


def score_run(run: dict, truth: dict[str, str]) -> dict:
    rows = []
    for result in run["results"]:
        expected = truth[result["sample_id"]]
        rows.append(
            {
                "sample_id": result["sample_id"],
                "cer": error_rate(expected, result["text"], "char"),
                "wer": error_rate(expected, result["text"], "word"),
                "latencyMs": result["elapsedMs"],
                "confidence": result.get("confidence"),
            }
        )
    confidences = [row["confidence"] for row in rows if row["confidence"] is not None]
    return {
        "id": run["id"],
        "engine": run.get("engine", ""),
        "langs": run.get("langs", ""),
        "psm": run.get("psm"),
        "notes": run.get("notes", ""),
        "overallCer": round(statistics.fmean(row["cer"] for row in rows), 4),
        "overallWer": round(statistics.fmean(row["wer"] for row in rows), 4),
        "medianCer": round(statistics.median(row["cer"] for row in rows), 4),
        "exactMatchRate": round(
            sum(1 for row in rows if row["cer"] == 0.0) / len(rows), 4
        ),
        "meanLatencyMs": round(statistics.fmean(row["latencyMs"] for row in rows), 2),
        "meanConfidence": (
            round(statistics.fmean(confidences), 2) if confidences else None
        ),
        "samples": [
            {
                **row,
                "cer": round(row["cer"], 4),
                "wer": round(row["wer"], 4),
            }
            for row in rows
        ],
    }


def score_corpus(spec: dict) -> dict | None:
    metadata_path = spec["metadata"]
    if not metadata_path.exists():
        print(f"skip missing {metadata_path}")
        return None
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    truth = {sample["id"]: sample["text"] for sample in metadata["samples"]}

    engines = []
    for filename, label in spec["raws"]:
        path = LOCAL / filename
        if not path.exists():
            print(f"skip missing {path}")
            continue
        raw = json.loads(path.read_text(encoding="utf-8"))
        engines.append(
            {
                "label": label,
                "engine": raw["engine"],
                "dataset": raw.get("dataset", {}),
                "runs": [score_run(run, truth) for run in raw["runs"]],
            }
        )
    if not engines:
        return None

    payload = {
        "corpus": spec["id"],
        "title": spec["title"],
        "dataset": {
            "id": metadata["dataset"],
            "revision": metadata["revision"],
            "split": metadata["split"],
            "count": metadata["count"],
            "license": metadata["license"],
        },
        "metric": {
            "cer": "NFC-normalized characters with whitespace removed (code points)",
            "wer": "NFC-normalized whitespace tokens",
        },
        "engines": engines,
    }
    (RESULTS / spec["out"]).write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return payload


def table(payload: dict) -> list[str]:
    lines = [
        "| Engine | Run | Samples | Mean CER | Median CER | WER | Exact | Confidence | Mean latency |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for engine in payload["engines"]:
        for run in engine["runs"]:
            confidence = (
                f"{run['meanConfidence']:.0f}%"
                if run["meanConfidence"] is not None
                else "-"
            )
            lines.append(
                f"| {engine['label']} | `{run['id']}` | {len(run['samples'])} | "
                f"{pct(run['overallCer'])} | {pct(run['medianCer'])} | "
                f"{pct(run['overallWer'])} | {pct(run['exactMatchRate'])} | "
                f"{confidence} | {run['meanLatencyMs']:.0f} ms |"
            )
    return lines


def main() -> None:
    RESULTS.mkdir(exist_ok=True)
    scored = [payload for payload in map(score_corpus, CORPORA) if payload]

    if not scored:
        raise SystemExit("no corpora scored")

    sections = ["# P0.13 handwriting benchmark summary", ""]
    for payload in scored:
        sections.append(f"## {payload['title']}")
        sections.append("")
        sections.extend(table(payload))
        sections.append("")

    (RESULTS / "summary.md").write_text("\n".join(sections).rstrip() + "\n", encoding="utf-8")

    for payload in scored:
        print(f"\n## {payload['title']}")
        for engine in payload["engines"]:
            for run in engine["runs"]:
                print(f"{engine['label']} / {run['id']}: CER {pct(run['overallCer'])}")
                for sample in run["samples"]:
                    print(
                        f"  {sample['sample_id']:24s} CER {pct(sample['cer']):>6s} "
                        f"WER {pct(sample['wer']):>6s} {sample['latencyMs']:.0f} ms"
                    )
    print()
    print((RESULTS / "summary.md").read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()
