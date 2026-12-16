"""Scoring aggregation, report building (summary.json / summary.md) and threshold evaluation."""

from __future__ import annotations

import json
import math
import pathlib
from typing import Any

from . import STRUCTURE_TRACKS, TEXT_TRACKS
from .manifest import load_json
from .scoring import (
    layout_metrics,
    math_metrics,
    rejection_metrics,
    table_metrics,
    text_metrics,
)

COUNT_METRICS = {
    "matchedRegions",
    "truthRegions",
    "predictedRegions",
    "mergedSpansRecovered",
    "mergedSpansTotal",
    "truthEquations",
}
FACETS = ("script", "degradation", "layout", "difficulty", "expectation", "handwritingStyle")
REVIEW_THRESHOLD = 0.60
CONFIDENCE_BINS = 10


def percentile(sorted_values: list[float], fraction: float) -> float:
    if not sorted_values:
        return 0.0
    index = max(0, min(len(sorted_values) - 1, math.ceil(fraction * len(sorted_values)) - 1))
    return sorted_values[index]


def metric_stats(values: list[float], min_samples: int) -> dict[str, Any]:
    numeric = [float(v) for v in values if v is not None]
    if not numeric:
        return {"n": 0, "status": "unmeasured"}
    if len(numeric) < min_samples:
        return {"n": len(numeric), "status": "insufficient_n"}
    ordered = sorted(numeric)
    mean = sum(ordered) / len(ordered)
    middle = len(ordered) // 2
    median = (
        ordered[middle]
        if len(ordered) % 2
        else (ordered[middle - 1] + ordered[middle]) / 2
    )
    return {
        "n": len(ordered),
        "status": "measured",
        "mean": round(mean, 6),
        "median": round(median, 6),
        "p95": round(percentile(ordered, 0.95), 6),
    }


def load_truth(repo_root: pathlib.Path, sample: dict[str, Any]) -> dict[str, Any]:
    track = sample["track"]
    if "_groundTruthText" in sample:
        return {"text": sample["_groundTruthText"]}
    if track in TEXT_TRACKS:
        ref = sample["groundTruth"]
        return {"text": (repo_root / ref["ref"]).read_text(encoding="utf-8")}
    if track in STRUCTURE_TRACKS:
        ref = sample["structure"]
        return {"structure": load_json(repo_root / ref["ref"])}
    if track == "malformed":
        ref = sample["groundTruth"]
        return {"expected": load_json(repo_root / ref["ref"])}
    raise ValueError(f"unsupported track: {track}")


def score_sample(
    repo_root: pathlib.Path, sample: dict[str, Any], result: dict[str, Any]
) -> dict[str, Any]:
    track = sample["track"]
    failures = result.get("failures") or []
    failure_codes = [item["code"] for item in failures if isinstance(item, dict)]
    elements = result.get("elements") or []
    unsupported = sum(1 for item in elements if not item.get("supported", False))
    truth = load_truth(repo_root, sample)
    metrics: dict[str, Any] = {}
    correctness: bool | None = None
    outcomes: dict[str, Any] = {}

    if track in TEXT_TRACKS:
        text = result.get("text")
        predicted = ""
        if isinstance(text, dict):
            predicted = text.get("nfc")
            if predicted is None:
                predicted = text.get("raw") or ""
        scored = text_metrics(truth["text"], predicted)
        metrics = scored or {}
        correctness = bool(scored and scored["cer"] == 0.0)
    elif track == "layout":
        scored = layout_metrics(truth["structure"].get("regions", []), result.get("regions"))
        metrics = scored or {}
        correctness = bool(
            scored
            and scored["precision"] == 1.0
            and scored["recall"] == 1.0
            and scored.get("readingOrderAccuracy") in (None, 1.0)
        )
    elif track == "table":
        scored = table_metrics(truth["structure"].get("tables", []), result.get("table"))
        metrics = scored or {}
        correctness = bool(
            scored
            and scored["cellDetectionF1"] == 1.0
            and scored["structureSimilarity"] == 1.0
            and scored["cellTextCer"] == 0.0
        )
    elif track == "math":
        scored = math_metrics(truth["structure"].get("equations", []), result.get("math"))
        metrics = scored or {}
        correctness = bool(scored and scored["normalizedMatchRate"] == 1.0)
    elif track == "figure_chart":
        metrics = {}
        correctness = None
    elif track == "malformed":
        scored = rejection_metrics(truth["expected"], result)
        outcomes["rejectionOutcomeCode"] = scored.pop("rejectionOutcomeCode")
        metrics = scored
        correctness = bool(scored["rejectionCorrect"] == 1.0)
    else:
        raise ValueError(f"unsupported track: {track}")

    if correctness is not None and failure_codes:
        correctness = False

    return {
        "sampleId": sample["id"],
        "track": track,
        "metrics": metrics,
        "outcomes": outcomes,
        "failureCodes": failure_codes,
        "abstained": bool(failure_codes),
        "unsupportedElements": unsupported,
        "totalElements": len(elements),
        "correctness": correctness,
        "confidenceEntries": result.get("confidence") or [],
        "timing": result.get("timing"),
    }


def _aggregate_entries(entries: list[dict[str, Any]], min_samples: int) -> dict[str, Any]:
    if not entries:
        return {"n": 0, "status": "unmeasured", "metrics": {}}
    metric_names: set[str] = set()
    for entry in entries:
        metric_names.update(entry["metrics"].keys())
    metrics = {}
    for name in sorted(metric_names - COUNT_METRICS):
        values = [
            entry["metrics"].get(name)
            for entry in entries
            if isinstance(entry["metrics"].get(name), (int, float))
            and not isinstance(entry["metrics"].get(name), bool)
        ]
        metrics[name] = metric_stats(values, min_samples)
    status = "measured" if len(entries) >= min_samples else "insufficient_n"
    return {"n": len(entries), "status": status, "metrics": metrics}


def _matches(labels: dict[str, Any], filter_spec: dict[str, Any]) -> bool:
    for key, value in filter_spec.items():
        actual = labels.get(key)
        if isinstance(actual, list):
            if value not in actual:
                return False
        elif actual != value:
            return False
    return True


def _slices_for(
    samples_by_id: dict[str, dict[str, Any]],
    entries: list[dict[str, Any]],
    min_samples: int,
) -> dict[str, Any]:
    slices: dict[str, Any] = {}
    slices["overall"] = {
        "filter": {},
        **_aggregate_entries(entries, min_samples),
        "mergedSpans": {
            "recovered": sum(int(e["metrics"].get("mergedSpansRecovered", 0) or 0) for e in entries),
            "total": sum(int(e["metrics"].get("mergedSpansTotal", 0) or 0) for e in entries),
        },
    }
    for facet in FACETS:
        values: set[str] = set()
        for entry in entries:
            labels = samples_by_id[entry["sampleId"]]["labels"]
            value = labels.get(facet)
            if isinstance(value, list):
                values.update(str(item) for item in value)
            elif value is not None:
                values.add(str(value))
        for value in sorted(values):
            filtered = [
                entry
                for entry in entries
                if _matches(samples_by_id[entry["sampleId"]]["labels"], {facet: value})
                or (
                    isinstance(samples_by_id[entry["sampleId"]]["labels"].get(facet), list)
                    and value in samples_by_id[entry["sampleId"]]["labels"][facet]
                )
            ]
            key = f"{facet}={value}"
            slices[key] = {
                "filter": {facet: value},
                **_aggregate_entries(filtered, min_samples),
            }
    return slices


def _confidence_summary(entries: list[dict[str, Any]], min_samples: int) -> dict[str, Any]:
    pairs: list[tuple[float, float]] = []
    invalid = 0
    non_probabilistic = 0
    for entry in entries:
        if entry["correctness"] is None:
            continue
        for item in entry["confidenceEntries"]:
            scale = item.get("scale")
            value = item.get("value")
            if not isinstance(value, (int, float)):
                invalid += 1
                continue
            if scale == "PROBABILITY_0_1" and 0.0 <= value <= 1.0:
                probability = float(value)
            elif scale == "PERCENT_0_100" and 0.0 <= value <= 100.0:
                probability = float(value) / 100.0
            elif scale in {"PROBABILITY_0_1", "PERCENT_0_100"}:
                invalid += 1
                continue
            else:
                non_probabilistic += 1
                continue
            pairs.append((probability, 1.0 if entry["correctness"] else 0.0))
    base = {
        "calibrationStatus": "uncalibrated_evidence",
        "reviewThreshold": REVIEW_THRESHOLD,
        "pairs": len(pairs),
        "invalidSkipped": invalid,
        "nonProbabilisticSkipped": non_probabilistic,
        "note": (
            "Confidence is uncalibrated evidence unless a ratified gate exists on a stated "
            "corpus. The 0.60 review threshold is product policy, not measured accuracy."
        ),
    }
    if not pairs:
        return {**base, "status": "unmeasured"}
    if len(pairs) < min_samples:
        return {**base, "status": "insufficient_n"}
    bins = []
    ece = 0.0
    for index in range(CONFIDENCE_BINS):
        lower = index / CONFIDENCE_BINS
        upper = (index + 1) / CONFIDENCE_BINS
        members = [
            (conf, correct)
            for conf, correct in pairs
            if lower <= conf < upper or (index == CONFIDENCE_BINS - 1 and conf == 1.0)
        ]
        if not members:
            continue
        mean_conf = sum(item[0] for item in members) / len(members)
        accuracy = sum(item[1] for item in members) / len(members)
        ece += (len(members) / len(pairs)) * abs(accuracy - mean_conf)
        bins.append(
            {
                "lower": round(lower, 2),
                "upper": round(upper, 2),
                "n": len(members),
                "meanConfidence": round(mean_conf, 6),
                "accuracy": round(accuracy, 6),
            }
        )
    brier = sum((conf - correct) ** 2 for conf, correct in pairs) / len(pairs)
    coverage = sum(1 for conf, _ in pairs if conf >= REVIEW_THRESHOLD) / len(pairs)
    return {
        **base,
        "status": "measured",
        "n": len(pairs),
        "ece": metric_stats([ece], 1),
        "brier": metric_stats([brier], 1),
        "coverageAtReviewThreshold": metric_stats([coverage], 1),
        "reliability": bins,
    }


def _performance_summary(entries: list[dict[str, Any]], run_mode: str, min_samples: int) -> dict[str, Any]:
    values: dict[str, list[float]] = {}
    for entry in entries:
        timing = entry.get("timing")
        if not isinstance(timing, dict):
            continue
        for key, value in timing.items():
            if key == "warmMs":
                for item in value or []:
                    if isinstance(item, (int, float)):
                        values.setdefault("warmMs", []).append(float(item))
            elif isinstance(value, (int, float)):
                values.setdefault(key, []).append(float(value))
    if not values:
        return {
            "runMode": run_mode,
            "status": "unmeasured",
            "metrics": {},
            "note": "No timing or memory values were reported by the runner.",
        }
    return {
        "runMode": run_mode,
        "hostSeparatedFromDevice": True,
        "status": "measured" if any(len(v) >= min_samples for v in values.values()) else "insufficient_n",
        "metrics": {key: metric_stats(values[key], min_samples) for key in sorted(values)},
        "note": (
            "Host/WASM timings are desktop measurements, not Android latency, memory, model-load "
            "or thermal results."
            if run_mode == "host"
            else "Device timings are on-device measurements for the recorded device profile only."
        ),
    }


def _robustness_summary(entries: list[dict[str, Any]]) -> dict[str, Any]:
    total = len(entries)
    failed = sum(1 for entry in entries if entry["failureCodes"])
    elements_total = sum(entry["totalElements"] for entry in entries)
    elements_unsupported = sum(entry["unsupportedElements"] for entry in entries)
    malformed = [entry for entry in entries if entry["track"] == "malformed"]
    outcome_counts: dict[str, int] = {}
    for entry in malformed:
        code = entry["outcomes"].get("rejectionOutcomeCode", "unknown")
        outcome_counts[code] = outcome_counts.get(code, 0) + 1
    controls = []
    for entry in entries:
        sample = entry.get("_sample")
        if sample is None:
            continue
        if sample["labels"].get("expectation") != "known_unsupported":
            continue
        controls.append(
            {
                "sampleId": entry["sampleId"],
                "track": entry["track"],
                "failureCodes": entry["failureCodes"],
                "abstained": entry["abstained"],
                "rejectionOutcomeCode": entry["outcomes"].get("rejectionOutcomeCode"),
                "metrics": entry["metrics"],
            }
        )
    return {
        "totalSamples": total,
        "failedSamples": failed,
        "failureRate": round(failed / total, 6) if total else None,
        "sampleFailurePolicy": "A sample is failed when the runner reports at least one failure; missing results count as MISSING_RESULT.",
        "totalElements": elements_total,
        "unsupportedElements": elements_unsupported,
        "unsupportedElementRate": round(elements_unsupported / elements_total, 6)
        if elements_total
        else None,
        "unsupportedElementStatus": "measured" if elements_total else "unmeasured",
        "malformed": {
            "n": len(malformed),
            "outcomes": outcome_counts,
            "status": "measured" if malformed else "unmeasured",
        },
        "knownUnsupportedControls": sorted(controls, key=lambda item: item["sampleId"]),
    }


def _observe_metric(summary: dict[str, Any], rule: dict[str, Any]) -> dict[str, Any] | None:
    track = rule["track"]
    metric = rule["metric"]
    if track == "*":
        if metric == "ece":
            stats = summary.get("confidence", {}).get("ece")
            return stats if isinstance(stats, dict) else None
        return None
    track_summary = summary.get("tracks", {}).get(track)
    if track_summary is None:
        return None
    filter_spec = rule.get("slice") or {}
    if not filter_spec:
        slice_key = "overall"
    elif len(filter_spec) == 1:
        key, value = next(iter(filter_spec.items()))
        slice_key = f"{key}={value}"
    else:
        return None
    slice_summary = track_summary.get("slices", {}).get(slice_key)
    if slice_summary is None:
        return None
    return slice_summary.get("metrics", {}).get(metric)


def evaluate_thresholds(summary: dict[str, Any], thresholds: dict[str, Any]) -> list[dict[str, Any]]:
    evaluated = []
    for rule in thresholds["rules"]:
        observed = _observe_metric(summary, rule)
        entry: dict[str, Any] = {
            "id": rule["id"],
            "track": rule["track"],
            "slice": rule["slice"],
            "metric": rule["metric"],
            "operator": rule["operator"],
            "value": rule["value"],
            "minSamples": rule["minSamples"],
            "ci": rule["ci"],
            "status": rule["status"],
            "observed": observed if observed is not None else {"n": 0, "status": "unmeasured"},
        }
        if rule["status"] != "ratified" or rule["value"] is None:
            entry["evaluation"] = "report_only_no_ratified_value"
            entry["note"] = rule.get("note", "")
        elif observed is None or observed.get("status") != "measured":
            entry["evaluation"] = "insufficient_n"
        else:
            mean = observed["mean"]
            target = rule["value"]
            passed = mean <= target if rule["operator"] == "<=" else mean >= target
            entry["evaluation"] = "pass" if passed else "fail"
        evaluated.append(entry)
    return evaluated


def _critical_slices(
    samples: list[dict[str, Any]],
    entries: list[dict[str, Any]],
    min_samples: int,
) -> dict[str, Any]:
    by_id = {sample["id"]: sample for sample in samples}
    definitions = [
        ("printed_ocr.Mymr", "printed_ocr", {"script": "Mymr"}),
        ("handwriting", "handwriting", {}),
        ("table.merged_cells", "table", {"layout": "merged_cells"}),
        ("expectation.known_unsupported", None, {"expectation": "known_unsupported"}),
        ("missing_content", None, None),
    ]
    result: dict[str, Any] = {}
    for label, track, filter_spec in definitions:
        if filter_spec is None:
            result[label] = {
                "n": 0,
                "status": "unmeasured",
                "metrics": {},
                "note": "No missing-content fixtures are instrumented in P2.16.",
            }
            continue
        filtered = []
        for entry in entries:
            if track is not None and entry["track"] != track:
                continue
            if _matches(by_id[entry["sampleId"]]["labels"], filter_spec):
                filtered.append(entry)
        aggregate = _aggregate_entries(filtered, min_samples)
        result[label] = {
            "n": aggregate["n"],
            "status": aggregate["status"],
            "metrics": aggregate["metrics"],
            "track": track,
            "filter": filter_spec,
        }
    return result


def build_summary(
    repo_root: pathlib.Path,
    samples: list[dict[str, Any]],
    manifest_digest: str,
    config_captured: dict[str, Any],
    raw_results: list[dict[str, Any]],
    thresholds: dict[str, Any],
    run_id: str,
    date: str,
    reproduce_commands: list[str],
    unresolved_external: list[dict[str, str]] | None = None,
) -> dict[str, Any]:
    min_samples = int(thresholds.get("minAggregateSamples", 3))
    results_by_id: dict[str, dict[str, Any]] = {}
    for result in raw_results:
        results_by_id[result["sampleId"]] = result
    entries = []
    for sample in samples:
        result = results_by_id.get(sample["id"])
        if result is None:
            result = {
                "sampleId": sample["id"],
                "configId": config_captured["id"],
                "failures": [
                    {
                        "code": "MISSING_RESULT",
                        "message": "Runner returned no result for this sample.",
                    }
                ],
                "text": None,
                "regions": None,
                "table": None,
                "math": None,
                "elements": None,
                "confidence": None,
                "timing": None,
            }
        scored = score_sample(repo_root, sample, result)
        scored["_sample"] = sample
        entries.append(scored)
    entries.sort(key=lambda item: item["sampleId"])
    by_id = {sample["id"]: sample for sample in samples}

    tracks: dict[str, Any] = {}
    for track in sorted({sample["track"] for sample in samples}):
        track_entries = [entry for entry in entries if entry["track"] == track]
        slices = _slices_for(by_id, track_entries, min_samples)
        track_summary: dict[str, Any] = {
            "n": len(track_entries),
            "overallStatus": slices["overall"]["status"],
            "slices": slices,
        }
        if track == "table":
            track_summary["mergedSpans"] = slices["overall"]["mergedSpans"]
        tracks[track] = track_summary

    robustness = _robustness_summary(entries)
    # Remove the private sample pointer before serializing sample scores.
    public_entries = []
    for entry in entries:
        public_entries.append(
            {
                "sampleId": entry["sampleId"],
                "track": entry["track"],
                "metrics": {
                    key: (round(value, 6) if isinstance(value, float) else value)
                    for key, value in entry["metrics"].items()
                },
                "outcomes": entry["outcomes"],
                "failureCodes": entry["failureCodes"],
                "abstained": entry["abstained"],
                "unsupportedElements": entry["unsupportedElements"],
                "totalElements": entry["totalElements"],
            }
        )

    script_counts: dict[str, int] = {}
    degradation_counts: dict[str, int] = {}
    provenance_counts: dict[str, int] = {}
    licenses: set[str] = set()
    track_counts: dict[str, int] = {}
    for sample in samples:
        track_counts[sample["track"]] = track_counts.get(sample["track"], 0) + 1
        for script in sample["labels"]["script"]:
            script_counts[script] = script_counts.get(script, 0) + 1
        for degradation in sample["labels"]["degradation"]:
            degradation_counts[degradation] = degradation_counts.get(degradation, 0) + 1
        kind = sample["provenance"]["kind"]
        provenance_counts[kind] = provenance_counts.get(kind, 0) + 1
        licenses.add(sample["provenance"]["license"])

    summary: dict[str, Any] = {
        "schemaVersion": 1,
        "reportVersion": 1,
        "runId": run_id,
        "date": date,
        "scope": (
            "These numbers apply only to this corpus, this configuration and this date; "
            "they are evidence, not a universal accuracy guarantee."
        ),
        "config": config_captured,
        "corpus": {
            "manifestSha256": manifest_digest,
            "samples": len(samples),
            "tracks": dict(sorted(track_counts.items())),
            "scripts": dict(sorted(script_counts.items())),
            "degradations": dict(sorted(degradation_counts.items())),
            "provenanceKinds": dict(sorted(provenance_counts.items())),
            "licenses": sorted(licenses),
            "externalResolved": sum(1 for s in samples if s.get("_resolvedExternal")),
            "externalUnresolved": unresolved_external or [],
        },
        "tracks": tracks,
        "criticalSlices": _critical_slices(samples, entries, min_samples),
        "confidence": _confidence_summary(entries, min_samples),
        "performance": _performance_summary(entries, config_captured["runMode"], min_samples),
        "robustness": robustness,
        "sampleScores": public_entries,
        "limitations": [
            "The committed smoke corpus is synthetic, small and single-font; no real-world accuracy claim is made.",
            "No threshold is ratified in P2.16; every gate is proposed with a null value and only reports.",
            "Host/WASM timings are desktop measurements and are not Android latency, memory, thermal or model-load results.",
            "Committed handwriting smoke fixtures are absent; the handwriting track stays unmeasured until the external fetchers run.",
            "Math truth can contain several equations, while a runner result carries one expression; at most one equation can match per sample.",
            "Confidence is uncalibrated evidence; calibration gates are proposed only.",
            "The figure_chart track and missing-content slice have no scoring engine yet and are shown unmeasured or as known-unsupported controls.",
        ],
        "reproduce": reproduce_commands,
    }
    if unresolved_external:
        summary["limitations"].append(
            f"{len(unresolved_external)} external sample(s) were unresolved; run the pinned fetchers into .local/."
        )
    summary["thresholds"] = evaluate_thresholds(summary, thresholds)
    return summary


def _fmt_stats(stats: dict[str, Any]) -> str:
    if not isinstance(stats, dict):
        return "unmeasured"
    status = stats.get("status")
    if status == "unmeasured":
        return "unmeasured"
    if status == "insufficient_n":
        return f"insufficient_n (n={stats.get('n', 0)})"
    return (
        f"{stats['mean']:.4f} (n={stats['n']}, median {stats['median']:.4f}, "
        f"p95 {stats['p95']:.4f})"
    )


def render_markdown(summary: dict[str, Any]) -> str:
    config = summary["config"]
    corpus = summary["corpus"]
    lines: list[str] = []
    lines.append(f"# Extraction Benchmark Report — `{summary['runId']}`")
    lines.append("")
    lines.append(f"> {summary['scope']}")
    lines.append("")
    lines.append("## 1. Corpus")
    lines.append("")
    lines.append(f"- Manifest SHA-256: `{corpus['manifestSha256']}`")
    lines.append(f"- Samples: {corpus['samples']} (external resolved: {corpus['externalResolved']})")
    lines.append(
        "- Tracks: "
        + ", ".join(f"`{key}`={value}" for key, value in corpus["tracks"].items())
    )
    lines.append(
        "- Scripts: " + ", ".join(f"{key}={value}" for key, value in corpus["scripts"].items())
    )
    lines.append(
        "- Degradations: "
        + ", ".join(f"{key}={value}" for key, value in corpus["degradations"].items())
    )
    lines.append(
        "- Provenance kinds: "
        + ", ".join(f"{key}={value}" for key, value in corpus["provenanceKinds"].items())
    )
    lines.append("- Licenses: " + ", ".join(corpus["licenses"]))
    if corpus["externalUnresolved"]:
        lines.append("- Unresolved external samples:")
        for item in corpus["externalUnresolved"]:
            lines.append(f"  - `{item['id']}`: {item['reason']}")
    lines.append("")
    lines.append("## 2. Configuration")
    lines.append("")
    lines.append(f"- Config: `{config['id']}` — {config.get('description', '')}")
    lines.append(
        f"- Engine: `{config['engine']['id']}` version `{config['engine']['version']}`"
    )
    lines.append(f"- Run mode: `{config['runMode']}` (host and device results are never merged)")
    lines.append(f"- Git commit: `{config['gitCommit']}`")
    lines.append(
        f"- Harness version: {config['harnessVersion']}; scoring rules version: {config['scoringRulesVersion']}"
    )
    lines.append(f"- Preprocessing: `{config['preprocessing'].get('variant')}`")
    lines.append(f"- Language hints: {', '.join(config['languageHints'])}; seed: {config['seed']}")
    model = config.get("model")
    if model:
        for entry in model.get("files", []):
            lines.append(
                f"- Model `{entry.get('language', '?')}`: `{entry['path']}`, "
                f"{entry.get('bytes', 0)} B, SHA-256 `{entry['sha256']}`"
            )
    else:
        lines.append("- Model: none")
    if config["runMode"] == "host":
        profile = config.get("hostProfile") or {}
        lines.append(
            f"- Host profile: {profile.get('system')} / {profile.get('machine')}, "
            f"Python {profile.get('python')}, Node {profile.get('node')}, host-only timing"
        )
    else:
        profile = config.get("deviceProfile") or {}
        lines.append(
            f"- Device profile: {profile.get('model')}, Android {profile.get('androidVersion')} "
            f"(API {profile.get('apiLevel')}), ABI {profile.get('abi')}, RAM {profile.get('ramClass')}"
        )
    lines.append("")
    lines.append("## 3. Per-track and per-slice metrics")
    lines.append("")
    lines.append("No single headline score is reported. Every row shows `n` and mean/median/p95.")
    lines.append("")
    for track, track_summary in summary["tracks"].items():
        lines.append(f"### Track `{track}` (n={track_summary['n']})")
        lines.append("")
        if track_summary.get("mergedSpans"):
            spans = track_summary["mergedSpans"]
            lines.append(
                f"- Merged spans recovered/total: {spans['recovered']}/{spans['total']}"
            )
            lines.append("")
        lines.append("| Slice | n | Status | Metrics |")
        lines.append("|---|---:|---|---|")
        for slice_key, slice_value in track_summary["slices"].items():
            metrics_text = "; ".join(
                f"`{name}`: {_fmt_stats(stats)}"
                for name, stats in slice_value["metrics"].items()
            )
            if not metrics_text:
                metrics_text = "—"
            lines.append(
                f"| `{slice_key}` | {slice_value['n']} | {slice_value['status']} | {metrics_text} |"
            )
        lines.append("")
    lines.append("### Critical slices (always shown, even when unmeasured)")
    lines.append("")
    lines.append("| Slice | n | Status | Metrics |")
    lines.append("|---|---:|---|---|")
    for label, value in summary["criticalSlices"].items():
        metrics_text = "; ".join(
            f"`{name}`: {_fmt_stats(stats)}" for name, stats in value["metrics"].items()
        )
        if not metrics_text:
            metrics_text = value.get("note", "—")
        lines.append(f"| `{label}` | {value['n']} | {value['status']} | {metrics_text} |")
    lines.append("")
    lines.append("## 4. Confidence calibration")
    lines.append("")
    confidence = summary["confidence"]
    lines.append(f"- Calibration status: `{confidence['calibrationStatus']}`")
    lines.append(f"- Status: `{confidence['status']}`; pairs: {confidence['pairs']}")
    if confidence["status"] == "measured":
        lines.append(f"- ECE: {_fmt_stats(confidence['ece'])}")
        lines.append(f"- Brier: {_fmt_stats(confidence['brier'])}")
        lines.append(
            f"- Coverage at review threshold {confidence['reviewThreshold']}: "
            f"{_fmt_stats(confidence['coverageAtReviewThreshold'])}"
        )
        lines.append("")
        lines.append("| Bin | n | Mean confidence | Accuracy |")
        lines.append("|---|---:|---:|---:|")
        for entry in confidence["reliability"]:
            lines.append(
                f"| [{entry['lower']:.1f}, {entry['upper']:.1f}) | {entry['n']} | "
                f"{entry['meanConfidence']:.4f} | {entry['accuracy']:.4f} |"
            )
    lines.append("")
    lines.append(confidence["note"])
    lines.append("")
    lines.append("## 5. Robustness and gates")
    lines.append("")
    robustness = summary["robustness"]
    lines.append(
        f"- Failed samples: {robustness['failedSamples']}/{robustness['totalSamples']} "
        f"(failure rate: {robustness['failureRate'] if robustness['failureRate'] is not None else 'unmeasured'})"
    )
    lines.append(
        f"- Unsupported elements: {robustness['unsupportedElements']}/{robustness['totalElements']} "
        f"(rate: {robustness['unsupportedElementRate'] if robustness['unsupportedElementRate'] is not None else 'unmeasured'})"
    )
    lines.append(
        f"- Malformed track outcomes: "
        + (", ".join(f"{k}={v}" for k, v in sorted(robustness["malformed"]["outcomes"].items())) or "unmeasured")
    )
    if robustness["knownUnsupportedControls"]:
        lines.append("- Known-unsupported controls:")
        for control in robustness["knownUnsupportedControls"]:
            outcome = control.get("rejectionOutcomeCode")
            lines.append(
                f"  - `{control['sampleId']}` ({control['track']}): failed="
                f"{bool(control['failureCodes'])}"
                + (f", rejection={outcome}" if outcome else "")
            )
    else:
        lines.append("- Known-unsupported controls: none in this run")
    lines.append("")
    lines.append("| Gate | Status | Value | Observed | Evaluation |")
    lines.append("|---|---|---:|---|---|")
    for rule in summary["thresholds"]:
        observed = rule.get("observed") or {"status": "unmeasured"}
        lines.append(
            f"| `{rule['id']}` | {rule['status']} | "
            f"{rule['value'] if rule['value'] is not None else 'null'} | "
            f"{_fmt_stats(observed)} | {rule['evaluation']} |"
        )
    lines.append("")
    lines.append("## 6. Host versus device")
    lines.append("")
    performance = summary["performance"]
    lines.append(f"- Run mode: `{performance['runMode']}`")
    lines.append(f"- Status: `{performance['status']}`")
    if performance["metrics"]:
        for key, stats in performance["metrics"].items():
            lines.append(f"- `{key}`: {_fmt_stats(stats)}")
    lines.append(f"- {performance['note']}")
    lines.append("")
    lines.append("## 7. Known limitations and reproduce")
    lines.append("")
    for limitation in summary["limitations"]:
        lines.append(f"- {limitation}")
    lines.append("")
    lines.append("```bash")
    for command in summary["reproduce"]:
        lines.append(command)
    lines.append("```")
    lines.append("")
    lines.append("## 8. Scope")
    lines.append("")
    lines.append(summary["scope"])
    lines.append("")
    return "\n".join(lines)


def write_result_dir(
    directory: pathlib.Path,
    config_captured: dict[str, Any],
    raw_results: list[dict[str, Any]],
    summary: dict[str, Any],
    write_raw: bool,
) -> None:
    directory.mkdir(parents=True, exist_ok=True)
    (directory / "config.json").write_text(
        json.dumps(config_captured, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    (directory / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    (directory / "summary.md").write_text(render_markdown(summary), encoding="utf-8")
    if write_raw:
        (directory / "raw-results.json").write_text(
            json.dumps(
                {"schemaVersion": 1, "configId": config_captured["id"], "results": raw_results},
                ensure_ascii=False,
                indent=2,
                sort_keys=True,
            )
            + "\n",
            encoding="utf-8",
        )
