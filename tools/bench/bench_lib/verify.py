"""Relative regression verification against a recorded baseline summary."""

from __future__ import annotations

from typing import Any

LOWER_IS_BETTER = {
    "cer",
    "wer",
    "cellTextCer",
    "failureRate",
    "ece",
    "brier",
    "eligibleAbstentionRate",
}
HIGHER_IS_BETTER = {
    "exactMatch",
    "exactMatchRate",
    "normalizedMatchRate",
    "symbolAccuracy",
    "precision",
    "recall",
    "meanIou",
    "readingOrderAccuracy",
    "cellDetectionF1",
    "cellPrecision",
    "cellRecall",
    "structureSimilarity",
    "mergedSpanRecall",
    "rowsColumnsMatch",
    "rejectionCorrect",
}
CRITICAL_LABELS = (
    "printed_ocr.Mymr",
    "handwriting",
    "table.merged_cells",
    "expectation.known_unsupported",
    "missing_content",
)


def verify_summary(
    baseline: dict[str, Any], candidate: dict[str, Any], tolerance: float
) -> dict[str, Any]:
    regressions: list[dict[str, Any]] = []
    compared = 0
    if baseline.get("corpus", {}).get("manifestSha256") != candidate.get("corpus", {}).get("manifestSha256"):
        return {
            "passed": False,
            "tolerance": tolerance,
            "comparedMetrics": 0,
            "regressions": [
                {
                    "kind": "incomparable_corpus",
                    "detail": "baseline and candidate used different corpus manifest hashes",
                }
            ],
        }
    baseline_config = baseline.get("config", {})
    candidate_config = candidate.get("config", {})
    if baseline_config.get("runMode") != candidate_config.get("runMode"):
        regressions.append(
            {
                "kind": "incomparable_run_mode",
                "detail": "baseline and candidate run modes differ (host vs device)",
            }
        )
    if baseline_config.get("scoringRulesVersion") != candidate_config.get("scoringRulesVersion"):
        regressions.append(
            {
                "kind": "incomparable_scoring_rules",
                "detail": "baseline and candidate scoring rules versions differ",
            }
        )

    baseline_tracks = baseline.get("tracks", {})
    candidate_tracks = candidate.get("tracks", {})
    for track, baseline_track in baseline_tracks.items():
        candidate_track = candidate_tracks.get(track)
        if candidate_track is None:
            regressions.append({"kind": "track_missing", "track": track})
            continue
        for slice_key, baseline_slice in baseline_track.get("slices", {}).items():
            candidate_slice = candidate_track.get("slices", {}).get(slice_key)
            if candidate_slice is None:
                for metric, stats in baseline_slice.get("metrics", {}).items():
                    if stats.get("status") == "measured":
                        regressions.append(
                            {
                                "kind": "slice_missing",
                                "track": track,
                                "slice": slice_key,
                                "metric": metric,
                            }
                        )
                continue
            for metric, baseline_stats in baseline_slice.get("metrics", {}).items():
                candidate_stats = candidate_slice.get("metrics", {}).get(metric)
                if baseline_stats.get("status") != "measured":
                    continue
                if candidate_stats is None or candidate_stats.get("status") != "measured":
                    regressions.append(
                        {
                            "kind": "became_unmeasured",
                            "track": track,
                            "slice": slice_key,
                            "metric": metric,
                            "baseline": baseline_stats.get("mean"),
                        }
                    )
                    continue
                compared += 1
                delta = candidate_stats["mean"] - baseline_stats["mean"]
                if metric in LOWER_IS_BETTER:
                    worse_by = delta
                elif metric in HIGHER_IS_BETTER:
                    worse_by = -delta
                else:
                    continue
                if worse_by > tolerance:
                    regressions.append(
                        {
                            "kind": "metric_regression",
                            "track": track,
                            "slice": slice_key,
                            "metric": metric,
                            "baseline": baseline_stats["mean"],
                            "candidate": candidate_stats["mean"],
                            "worseBy": round(worse_by, 6),
                            "tolerance": tolerance,
                        }
                    )

    baseline_critical = baseline.get("criticalSlices", {})
    candidate_critical = candidate.get("criticalSlices", {})
    for label in CRITICAL_LABELS:
        baseline_slice = baseline_critical.get(label)
        candidate_slice = candidate_critical.get(label)
        if baseline_slice is None or candidate_slice is None:
            continue
        if (
            baseline_slice.get("status") != "unmeasured"
            and candidate_slice.get("status") == "unmeasured"
        ):
            regressions.append(
                {
                    "kind": "critical_slice_became_unmeasured",
                    "slice": label,
                }
            )
        for metric, baseline_stats in baseline_slice.get("metrics", {}).items():
            if baseline_stats.get("status") != "measured":
                continue
            candidate_stats = candidate_slice.get("metrics", {}).get(metric)
            if candidate_stats is None or candidate_stats.get("status") != "measured":
                regressions.append(
                    {
                        "kind": "critical_metric_became_unmeasured",
                        "slice": label,
                        "metric": metric,
                    }
                )
    return {
        "passed": not regressions,
        "tolerance": tolerance,
        "comparedMetrics": compared,
        "baselineRunId": baseline.get("runId"),
        "candidateRunId": candidate.get("runId"),
        "baselineConfig": baseline_config.get("id"),
        "candidateConfig": candidate_config.get("id"),
        "regressions": regressions,
    }
