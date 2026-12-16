# Extraction Benchmark Report — `2026-12-16-abstain-reference-825ff6b5-8cce7a2`

> These numbers apply only to this corpus, this configuration and this date; they are evidence, not a universal accuracy guarantee.

## 1. Corpus

- Manifest SHA-256: `825ff6b5b836ad999b9b1e93740aa097b7ed0cee131247c8b93da612f755f463`
- Samples: 33 (external resolved: 0)
- Tracks: `digital_text`=2, `figure_chart`=1, `layout`=3, `malformed`=3, `math`=2, `preprocessing`=10, `printed_ocr`=10, `table`=2
- Scripts: Latn=6, Mymr=8, mixed=14, symbol=2, und=3
- Degradations: blur=2, glare=1, jpeg=2, low_contrast=2, low_res=3, motion_blur=1, noise=2, none=18, perspective=1, rotate=2, shadow=1
- Provenance kinds: synthetic=33
- Licenses: CC0-1.0

## 2. Configuration

- Config: `abstain-reference` — Contract-check reference runner. It never emits text, regions, tables, maths or confidence; every sample returns typed abstention failures. Not an extraction engine.
- Engine: `abstain-reference` version `1`
- Run mode: `host` (host and device results are never merged)
- Git commit: `8cce7a24e370cb86d4250f99eb1349c316197d1c`
- Harness version: 1; scoring rules version: 1
- Preprocessing: `none`
- Language hints: und; seed: 0
- Model: none
- Host profile: Windows / AMD64, Python 3.12.10, Node v24.21.0, host-only timing

## 3. Per-track and per-slice metrics

No single headline score is reported. Every row shows `n` and mean/median/p95.

### Track `digital_text` (n=2)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `difficulty=clean` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `expectation=supported_candidate` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `layout=single_column` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `overall` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `script=Latn` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |

### Track `figure_chart` (n=1)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 1 | insufficient_n | — |
| `difficulty=clean` | 1 | insufficient_n | — |
| `expectation=known_unsupported` | 1 | insufficient_n | — |
| `layout=single_column` | 1 | insufficient_n | — |
| `overall` | 1 | insufficient_n | — |
| `script=Latn` | 1 | insufficient_n | — |

### Track `layout` (n=3)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 3 | measured | `meanIou`: 0.0000 (n=3, median 0.0000, p95 0.0000); `precision`: 0.0000 (n=3, median 0.0000, p95 0.0000); `readingOrderAccuracy`: unmeasured; `recall`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `difficulty=clean` | 3 | measured | `meanIou`: 0.0000 (n=3, median 0.0000, p95 0.0000); `precision`: 0.0000 (n=3, median 0.0000, p95 0.0000); `readingOrderAccuracy`: unmeasured; `recall`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `expectation=supported_candidate` | 3 | measured | `meanIou`: 0.0000 (n=3, median 0.0000, p95 0.0000); `precision`: 0.0000 (n=3, median 0.0000, p95 0.0000); `readingOrderAccuracy`: unmeasured; `recall`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `layout=multi_column` | 2 | insufficient_n | `meanIou`: insufficient_n (n=2); `precision`: insufficient_n (n=2); `readingOrderAccuracy`: unmeasured; `recall`: insufficient_n (n=2) |
| `layout=single_column` | 1 | insufficient_n | `meanIou`: insufficient_n (n=1); `precision`: insufficient_n (n=1); `readingOrderAccuracy`: unmeasured; `recall`: insufficient_n (n=1) |
| `overall` | 3 | measured | `meanIou`: 0.0000 (n=3, median 0.0000, p95 0.0000); `precision`: 0.0000 (n=3, median 0.0000, p95 0.0000); `readingOrderAccuracy`: unmeasured; `recall`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `script=mixed` | 3 | measured | `meanIou`: 0.0000 (n=3, median 0.0000, p95 0.0000); `precision`: 0.0000 (n=3, median 0.0000, p95 0.0000); `readingOrderAccuracy`: unmeasured; `recall`: 0.0000 (n=3, median 0.0000, p95 0.0000) |

### Track `malformed` (n=3)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `difficulty=hard` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `expectation=known_unsupported` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `layout=single_column` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `overall` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `script=und` | 3 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |

### Track `math` (n=2)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |
| `difficulty=clean` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |
| `expectation=supported_candidate` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |
| `layout=single_column` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |
| `overall` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |
| `script=symbol` | 2 | insufficient_n | `exactMatchRate`: insufficient_n (n=2); `normalizedMatchRate`: insufficient_n (n=2); `symbolAccuracy`: insufficient_n (n=2) |

### Track `preprocessing` (n=10)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=blur` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=glare` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=jpeg` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=low_contrast` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=low_res` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=motion_blur` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=noise` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=none` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=perspective` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=rotate` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=shadow` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `difficulty=clean` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `difficulty=hard` | 8 | measured | `cer`: 1.0000 (n=8, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=8, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=8, median 1.0000, p95 1.0000) |
| `difficulty=typical` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `expectation=supported_candidate` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `layout=single_column` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `overall` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `script=mixed` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |

### Track `printed_ocr` (n=10)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=blur` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=jpeg` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=low_contrast` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=low_res` | 2 | insufficient_n | `cer`: insufficient_n (n=2); `exactMatch`: insufficient_n (n=2); `wer`: insufficient_n (n=2) |
| `degradation=noise` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `degradation=none` | 4 | measured | `cer`: 1.0000 (n=4, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=4, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=4, median 1.0000, p95 1.0000) |
| `degradation=rotate` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `difficulty=clean` | 4 | measured | `cer`: 1.0000 (n=4, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=4, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=4, median 1.0000, p95 1.0000) |
| `difficulty=typical` | 6 | measured | `cer`: 1.0000 (n=6, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=6, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=6, median 1.0000, p95 1.0000) |
| `expectation=supported_candidate` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `layout=single_column` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `overall` | 10 | measured | `cer`: 1.0000 (n=10, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=10, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=10, median 1.0000, p95 1.0000) |
| `script=Latn` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |
| `script=Mymr` | 8 | measured | `cer`: 1.0000 (n=8, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=8, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=8, median 1.0000, p95 1.0000) |
| `script=mixed` | 1 | insufficient_n | `cer`: insufficient_n (n=1); `exactMatch`: insufficient_n (n=1); `wer`: insufficient_n (n=1) |

### Track `table` (n=2)

- Merged spans recovered/total: 0/2

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `degradation=none` | 2 | insufficient_n | `cellDetectionF1`: insufficient_n (n=2); `cellPrecision`: insufficient_n (n=2); `cellRecall`: insufficient_n (n=2); `cellTextCer`: insufficient_n (n=2); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=2); `structureSimilarity`: insufficient_n (n=2) |
| `difficulty=clean` | 2 | insufficient_n | `cellDetectionF1`: insufficient_n (n=2); `cellPrecision`: insufficient_n (n=2); `cellRecall`: insufficient_n (n=2); `cellTextCer`: insufficient_n (n=2); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=2); `structureSimilarity`: insufficient_n (n=2) |
| `expectation=supported_candidate` | 2 | insufficient_n | `cellDetectionF1`: insufficient_n (n=2); `cellPrecision`: insufficient_n (n=2); `cellRecall`: insufficient_n (n=2); `cellTextCer`: insufficient_n (n=2); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=2); `structureSimilarity`: insufficient_n (n=2) |
| `layout=borderless` | 1 | insufficient_n | `cellDetectionF1`: insufficient_n (n=1); `cellPrecision`: insufficient_n (n=1); `cellRecall`: insufficient_n (n=1); `cellTextCer`: insufficient_n (n=1); `mergedSpanRecall`: unmeasured; `rowsColumnsMatch`: insufficient_n (n=1); `structureSimilarity`: insufficient_n (n=1) |
| `layout=merged_cells` | 1 | insufficient_n | `cellDetectionF1`: insufficient_n (n=1); `cellPrecision`: insufficient_n (n=1); `cellRecall`: insufficient_n (n=1); `cellTextCer`: insufficient_n (n=1); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=1); `structureSimilarity`: insufficient_n (n=1) |
| `overall` | 2 | insufficient_n | `cellDetectionF1`: insufficient_n (n=2); `cellPrecision`: insufficient_n (n=2); `cellRecall`: insufficient_n (n=2); `cellTextCer`: insufficient_n (n=2); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=2); `structureSimilarity`: insufficient_n (n=2) |
| `script=Latn` | 2 | insufficient_n | `cellDetectionF1`: insufficient_n (n=2); `cellPrecision`: insufficient_n (n=2); `cellRecall`: insufficient_n (n=2); `cellTextCer`: insufficient_n (n=2); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=2); `structureSimilarity`: insufficient_n (n=2) |

### Critical slices (always shown, even when unmeasured)

| Slice | n | Status | Metrics |
|---|---:|---|---|
| `expectation.known_unsupported` | 4 | measured | `rejectionCorrect`: 0.0000 (n=3, median 0.0000, p95 0.0000) |
| `handwriting` | 0 | unmeasured | — |
| `missing_content` | 0 | unmeasured | No missing-content fixtures are instrumented in P2.16. |
| `printed_ocr.Mymr` | 8 | measured | `cer`: 1.0000 (n=8, median 1.0000, p95 1.0000); `exactMatch`: 0.0000 (n=8, median 0.0000, p95 0.0000); `wer`: 1.0000 (n=8, median 1.0000, p95 1.0000) |
| `table.merged_cells` | 1 | insufficient_n | `cellDetectionF1`: insufficient_n (n=1); `cellPrecision`: insufficient_n (n=1); `cellRecall`: insufficient_n (n=1); `cellTextCer`: insufficient_n (n=1); `mergedSpanRecall`: insufficient_n (n=1); `rowsColumnsMatch`: insufficient_n (n=1); `structureSimilarity`: insufficient_n (n=1) |

## 4. Confidence calibration

- Calibration status: `uncalibrated_evidence`
- Status: `unmeasured`; pairs: 0

Confidence is uncalibrated evidence unless a ratified gate exists on a stated corpus. The 0.60 review threshold is product policy, not measured accuracy.

## 5. Robustness and gates

- Failed samples: 33/33 (failure rate: 1.0)
- Unsupported elements: 33/33 (rate: 1.0)
- Malformed track outcomes: wrong_error_code=3
- Known-unsupported controls:
  - `figure-chart.latn.clean.bar-chart.001` (figure_chart): failed=True
  - `malformed.und.path-traversal-docx.001` (malformed): failed=True, rejection=wrong_error_code
  - `malformed.und.truncated-png.001` (malformed): failed=True, rejection=wrong_error_code
  - `malformed.und.wrong-signature-pdf.001` (malformed): failed=True, rejection=wrong_error_code

| Gate | Status | Value | Observed | Evaluation |
|---|---|---:|---|---|
| `printed-ocr.mymr.cer` | proposed | null | 1.0000 (n=8, median 1.0000, p95 1.0000) | report_only_no_ratified_value |
| `printed-ocr.mixed.cer` | proposed | null | insufficient_n (n=1) | report_only_no_ratified_value |
| `printed-ocr.latn.cer` | proposed | null | insufficient_n (n=1) | report_only_no_ratified_value |
| `preprocessing.cer` | proposed | null | 1.0000 (n=10, median 1.0000, p95 1.0000) | report_only_no_ratified_value |
| `layout.reading-order` | proposed | null | unmeasured | report_only_no_ratified_value |
| `table.merged-cells.structure` | proposed | null | insufficient_n (n=1) | report_only_no_ratified_value |
| `math.normalized-match` | proposed | null | insufficient_n (n=2) | report_only_no_ratified_value |
| `handwriting.mymr.cer` | proposed | null | unmeasured | report_only_no_ratified_value |
| `confidence.ece` | proposed | null | unmeasured | report_only_no_ratified_value |
| `malformed.rejection-accuracy` | proposed | null | unmeasured | report_only_no_ratified_value |

## 6. Host versus device

- Run mode: `host`
- Status: `unmeasured`
- No timing or memory values were reported by the runner.

## 7. Known limitations and reproduce

- The committed smoke corpus is synthetic, small and single-font; no real-world accuracy claim is made.
- No threshold is ratified in P2.16; every gate is proposed with a null value and only reports.
- Host/WASM timings are desktop measurements and are not Android latency, memory, thermal or model-load results.
- Committed handwriting smoke fixtures are absent; the handwriting track stays unmeasured until the external fetchers run.
- Math truth can contain several equations, while a runner result carries one expression; at most one equation can match per sample.
- Confidence is uncalibrated evidence; calibration gates are proposed only.
- The figure_chart track and missing-content slice have no scoring engine yet and are shown unmeasured or as known-unsupported controls.

```bash
python tools/bench/bench.py smoke --config tools/bench/configs/abstain-reference.smoke.json --out tools/bench/results
```

## 8. Scope

These numbers apply only to this corpus, this configuration and this date; they are evidence, not a universal accuracy guarantee.
