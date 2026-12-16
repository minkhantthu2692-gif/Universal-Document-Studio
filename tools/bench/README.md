# Unified extraction benchmark harness (P2.16)

Implements the P0.15 design (`docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md`, ADR-0017) as a
manifest-driven, offline host harness with a committed synthetic smoke corpus, a pinned external
manifest, JSON schemas, proposed-only thresholds and an opt-in Android device probe.

Nothing here ships in the APK. No private or personal document is used or committed. No accuracy
threshold is ratified in P2.16: every gate stays `proposed` with a `null` value and only reports.

## Layout

| Path | Purpose |
|---|---|
| `bench.py` | Orchestrator: `validate`, `smoke`, `full`, `device`, `verify`, `record` |
| `bench_lib/` | Manifest validation, scoring rules v1, config capture, runner contract, report, verify |
| `manifest.json` | Committed smoke corpus index (33 samples, paths relative to repo root) |
| `manifest.external.json` | Pinned external handwriting corpora (IAM-line test 20, BHSD NAT_01 20), resolved only from git-ignored `.local/` |
| `corpora/` | Tiny generated smoke fixtures and hashed ground-truth files (`gt/`) |
| `generators/` | Deterministic generator for new fixtures and manifest builder |
| `configs/` | Named configurations (`abstain-reference.smoke.json`, `host-tesseract-js-mya-eng-fast-psm6.json`, `device-projection-layout.json`) |
| `runners/host/` | Host adapters: abstention contract runner (Python) and Tesseract.js adapter (Node) |
| `runners/android/` | Device probe instructions; the probe test lives in `app/src/androidTest/.../bench/` |
| `schema/` | JSON Schema for manifest, external manifest, runner result and thresholds |
| `thresholds.json` | Proposed gates (`value: null`, `status: proposed`) and aggregate/verify settings |
| `baselines/` | Recorded smoke baseline (summary/config only) |
| `results/` | Generated run output, git-ignored |
| `tests/` | Python `unittest` suite for scoring, manifests, contracts and modes |

## Reproduce

Requires Python 3.12 (stdlib only for the harness; Pillow only if you regenerate the synthetic
fixtures). Node and `tesseract.js` are needed only for the optional Tesseract.js config.

```bash
# Contract check: validates manifests, thresholds and schema JSON
python tools/bench/bench.py validate

# Smoke run with the abstention reference runner (no models, no network); writes tools/bench/results/<run-id>/
python tools/bench/bench.py smoke --out tools/bench/results

# Verify a run against the recorded smoke baseline (fails on regression beyond tolerance)
python tools/bench/bench.py verify \
  --candidate tools/bench/results/<run-id>/summary.json \
  --baseline tools/bench/baselines/smoke-abstain-reference/summary.json

# Record a committed baseline summary (summary.json, summary.md, config.json only)
python tools/bench/bench.py record --run tools/bench/results/<run-id> --id <baseline-id>

# Optional host-only Tesseract.js smoke run; requires the local .local/tessdata/fast files
python tools/bench/bench.py smoke \
  --config tools/bench/configs/host-tesseract-js-mya-eng-fast-psm6.json \
  --out tools/bench/results

# Python harness tests
python -m unittest discover -s tools/bench/tests -v

# Regenerate synthetic fixtures and manifest (deterministic; needs Pillow)
python tools/bench/generators/generate_smoke_fixtures.py
python tools/bench/generators/build_manifest.py
```

On Windows PowerShell, replace `python` with `python.exe` if needed and use backslashes or keep
forward slashes; the harness resolves paths itself.

## Corpus and provenance policy

- `manifest.json` imports the existing P0.8 printed-OCR (10), P0.11 preprocessing (10) and P0.12
  layout/table/math (7) corpora by reference, plus small generated fixtures: 2 `digital_text`
  (minimal PDF/DOCX), 1 `figure_chart` (marked `known_unsupported`) and 3 `malformed`
  (`known_unsupported`). Total referenced bytes are about 3.0 MiB, below the ~10 MiB smoke budget.
- Every sample carries a SHA-256 checked by the validator against the file bytes. Every
  `groundTruth`/`structure` reference points to a small hashed file under `corpora/gt/`.
- `provenance.kind` is one of `synthetic`, `licensed` or `consented`. `consented` requires a
  non-empty consent record; `licensed` requires dataset, revision and fetcher; `synthetic`
  requires a generator. `private`/`personal` kinds and paths escaping the repository are rejected.
- Committed samples are labelled `CC0-1.0` (repository-generated synthetic fixtures only).
- `manifest.external.json` never contains images or transcriptions. Each entry records the pinned
  dataset, revision, license, fetcher, image SHA-256 and source sample id. `bench.py full` reads
  `tools/handwriting_spike/.local/{iam,bhsd}/metadata.json` created by the existing pinned
  fetchers; if the local metadata/image is absent the sample is listed as unresolved and reported
  as `unmeasured`, never silently skipped. A local file hash mismatch fails closed.
- The `handwriting` track has no committed smoke samples, so the smoke report shows it
  `unmeasured` in the critical-slices table. Handwriting style is labelled `und` for the external
  sets because style has not been independently annotated.
- `figure_chart` has no analyzer yet and is a deliberate `known_unsupported` control.
  Missing-content scoring is not instrumented yet and is shown as `unmeasured`.

## Runner contract

`bench.py` calls a runner with `--request <json> --response <json>` (host runner cwd is the repo
root). The request contains `schemaVersion`, `configId`, the full config, `manifestSha256` and
`samples` with only `id`, `track`, `file`, `media` and `labels`. Ground truth and structure truth
are never passed to a runner, so a runner cannot echo answers.

The response must match `schema/result.schema.json`:

```json
{
  "schemaVersion": 1,
  "configId": "config-id",
  "results": [
    {
      "sampleId": "sample-id",
      "configId": "config-id",
      "text": { "raw": "...", "nfc": "...", "methodHint": "..." },
      "regions": [{ "box": [x, y, w, h], "readingIndex": 0, "class": "COLUMN" }],
      "table": { "rows": 1, "columns": 1, "cells": [{ "row": 0, "col": 0, "rowSpan": 1, "colSpan": 1, "text": "..." }] },
      "math": { "latex": "...", "normalized": null },
      "elements": [{ "kind": "layout", "supported": false, "reasonCode": "..." }],
      "confidence": [{ "scope": "page", "value": 95.0, "scale": "PERCENT_0_100" }],
      "timing": { "coldMs": 12.0, "warmMs": [11.0], "peakPssKb": 2048 },
      "failures": [{ "code": "DECODE_FAILED", "message": "..." }]
    }
  ]
}
```

All content fields are optional/nullable. A missing result for a requested sample is recorded as
`MISSING_RESULT` and counts as a failure. Unknown keys, duplicate or unrequested sample ids,
wrong config ids and unknown scales are rejected. `abstain_runner.py` is a reference contract
adapter that always abstains; it is not an extraction engine. `tesseract_js_runner.js` wraps
Tesseract.js WASM with the config's verified model files.

## Configuration capture

Every run records: harness version, scoring rules version, git commit, manifest SHA-256, config
id, engine id/version, model file paths/SHA-256/byte sizes (verified against the config; missing or
mismatched files fail closed), packs, preprocessing variant/parameters, language hints, seed,
runner kind, and — separated — a host profile (OS, architecture, Python/Node version, logical CPU
count; no username or hostname) or a device profile (model, Android version, API level, ABI, RAM
class). Device mode refuses to run without a complete device profile. Host and device results are
never merged or compared by `verify`.

## Scoring rules v1

Implemented in `bench_lib/scoring.py` with Python stdlib only (no scoring library dependency).

- Text: NFC, remove BOM (U+FEFF) and ZWSP (U+200B) matching the P0.8/P0.13 convention; keep all
  Myanmar combining marks and ZWNJ/ZWJ; collapse whitespace and trim. CER is edit distance over
  whitespace-free code points divided by truth length. WER is edit distance over whitespace
  tokens divided by truth token count. Exact match is 1 when normalized strings are equal.
- Layout: one-to-one greedy matching of regions with bbox IoU >= 0.5 (highest IoU first);
  precision, recall, mean IoU over matched regions (0 when truth exists but nothing matches) and
  pairwise reading-order accuracy over matched regions with distinct truth order. Reading-order
  accuracy is `unmeasured` with fewer than two matched regions.
- Table: truth cells keyed by `(row, col)`. Cell detection precision/recall/F1 over anchor keys;
  structure similarity is the fraction of truth cells whose anchor and row/col spans match
  exactly; cell-text CER uses missing cells as empty predictions; merged-span recovery is
  reported as `recovered/total` and `mergedSpanRecall`. Borderless and merged samples remain
  separate slices via the `layout` label.
- Math: truth equations are scored against the single predicted expression. At most one equation
  can match per sample when truth has several; rates divide by the number of truth equations.
  Exact match compares trimmed LaTeX; normalized match removes all whitespace; symbol accuracy is
  1 minus token edit error over LaTeX command/single-character tokens, floored at 0.
- Handwriting: same text metrics, sliced by script and style, never averaged with printed OCR.
- Malformed: `rejectionCorrect` is 1 only when a failure with an accepted code is reported and no
  text/regions/table/math content is emitted; other outcomes are `accepted_invalid`,
  `wrong_error_code` or `fabricated_content`.
- Confidence: only probability-scale entries (`PROBABILITY_0_1` or `PERCENT_0_100`, valid range)
  are scored; `LOGIT_UNBOUNDED` and invalid values are skipped and counted. Pairs pair each entry
  with the sample's exact-success correctness. ECE uses 10 equal-width bins, Brier is mean squared
  error, coverage is the fraction at or above the 0.60 review threshold (a product policy, not
  accuracy). Status is always `uncalibrated_evidence`.
- Performance: scalar timing fields and `warmMs` values from the runner; nearest-rank p95; host
  and device are reported separately. Timings are never synthesized.
- Aggregation: no headline score. Per track, slices for overall, script, degradation, layout,
  difficulty, expectation and handwriting style. Metrics with fewer numeric values than
  `minAggregateSamples` (3) are `insufficient_n`; zero values are `unmeasured`. Critical slices
  (`printed_ocr.Mymr`, `handwriting`, `table.merged_cells`, `expectation.known_unsupported`,
  `missing_content`) are always printed, even at n=0.

## Thresholds and verify

`thresholds.json` holds per-track/slice gates with `status` `proposed` or `ratified`. A proposed
or null gate only reports (`report_only_no_ratified_value`); validation rejects a proposed gate
that carries a value. A ratified gate would be evaluated only when the observed slice is measured
with at least `minSamples`. The `ci` field records the intended CI rule, but bootstrap CI
computation is not implemented in P2.16 and must be added before any gate is ratified.

`verify` requires the same manifest SHA-256, the same run mode and the same scoring rules
version. It fails if a measured metric becomes `unmeasured`/missing, if it worsens beyond the
tolerance (default `regressionTolerance: 0.02`, absolute) in the direction for its metric, or if a
critical slice that was not `unmeasured` in the baseline becomes `unmeasured`.

## Device probe

`bench.py device` scores a results file from the opt-in probe
(`app/src/androidTest/java/com/universaldocumentstudio/app/bench/BenchmarkDeviceProbeTest.kt`):

```bash
python tools/bench/bench.py device \
  --config tools/bench/configs/device-projection-layout.json \
  --emit-request build/bench-device-request.json
# push the request plus the referenced tools/... sample files to the device, then run:
# adb shell am instrument -w \
#   -e benchRequest /sdcard/Download/uds-bench/request.json \
#   -e benchResponse /sdcard/Download/uds-bench/response.json \
#   -e benchCorpusRoot /sdcard/Download/uds-bench \
#   -e class com.universaldocumentstudio.app.bench.BenchmarkDeviceProbeTest \
#   com.universaldocumentstudio.app.test/androidx.test.runner.AndroidJUnitRunner
# pull response.json back, write a device profile JSON, then:
python tools/bench/bench.py device \
  --config tools/bench/configs/device-projection-layout.json \
  --results <response.json> --device-profile <profile.json> --out tools/bench/results
```

The probe runs the production layout analyzer twice per layout sample (cold and warm wall time)
and records `Debug.MemoryInfo.totalPss`. It compiles in `:app:assembleDebugAndroidTest`; it was not
executed because no device or emulator was attached. No Android latency, memory or accuracy
claim is made.

## Known limitations

- Smoke corpus is small, synthetic, single-font and not real-world evidence; many slices are
  `insufficient_n`.
- `math` predicts one expression per sample, so multi-equation truth can never reach 1.0.
- `figure_chart` has no analyzer; `missing_content` has no fixture; `handwriting` needs external
  fetchers and model files.
- `tesseract_js_runner.js` requires local git-ignored model files and `tesseract.js` node_modules;
  its timings are desktop WASM, not Android.
- Bootstrap confidence intervals and a ratified threshold are future work; no gate passes a
  release yet.
- The Android device probe is compile-verified only in P2.16.
