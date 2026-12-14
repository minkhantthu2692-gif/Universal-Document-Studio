# Extraction Benchmark Corpus and Harness Design (P0.15)

- Status: Phase 0 design, accepted as the blueprint for P2.16
- Date: 2026-12-14
- Related: ADR-0017, `docs/specs/EXTRACTION_BENCHMARKING.md`,
  `docs/spikes/MYANMAR_OCR_FEASIBILITY.md`, `docs/spikes/IMAGE_PREPROCESSING_FEASIBILITY.md`,
  `docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md`,
  `docs/spikes/HANDWRITING_RECOGNITION_FEASIBILITY.md`, `docs/spikes/CONFIDENCE_CORRECTION_UX.md`

## Purpose

P0.15 designs one reproducible benchmark for document extraction, so every later engine, model,
preprocessing step or threshold is judged on the same documented data and configuration before the
product claims support. It generalizes the four Phase 0 spikes (P0.8 printed Myanmar OCR, P0.11
adaptive preprocessing, P0.12 layout/table/equation, P0.13 handwriting) into a single corpus
manifest, runner contract, metric set, result schema and reporting format.

This task is design only:

- No engine, model, library, dependency or production UI is added or adopted.
- No corpus is fetched, generated or committed here; the existing spike corpora stay where they are.
- No new accuracy number is produced or claimed.
- Implementation is P2.16 (harness and golden corpus).

## What the Phase 0 spikes already provide

| Spike | Existing assets | Reusable idea | Gap for a unified benchmark |
| --- | --- | --- | --- |
| P0.8 `tools/ocr_bench` | 10 PNGs + `metadata.json`, generator, Tesseract.js runner, NFC CER/WER scorer, committed summaries | manifest + ground truth + per-sample transcript | desktop-only, one font, four texts, OCR only, no unified schema |
| P0.11 `tools/preprocess_spike` | 10 PNGs + metadata, generator, runner, variant scorer, `signals.csv`/`timing.csv` | signal-gated variant matrix, per-variant deltas | preprocessing is scored against OCR only; no device timing |
| P0.12 `tools/layout_spike` | 7 PNGs + metadata + LaTeX/table ground truth, host baseline, `metrics.csv` | region/table/equation metrics and ink-derived truth | host-only, synthetic, 0/2 merged spans, no shared result schema |
| P0.13 `tools/handwriting_spike` | pinned fetch scripts, Tesseract/TrOCR runners, CER/WER scorer, committed provenance + scores | pinned external revision + `.local` data + score summaries | desktop-only, small n, no device cost, not merged with printed OCR |

The common shortcomings are: different manifest and result shapes, different normalisation and
scoring code, host timings that cannot be compared to Android, no confidence-calibration metric, no
shared robustness reporting and no single place to state "this configuration is gated/unsupported".

## Design principles

1. **Reproducible first.** Every run records the git commit, tool versions, corpus manifest hash,
   engine/model/pack hashes, preprocessing variant, seeds and scoring rules. Scoring never needs the
   network.
2. **Provenance is part of the data.** Each sample states where it came from, under which license,
   who produced the ground truth and how, and its SHA-256. Synthetic, ink-derived, human-transcribed,
   licensed and consented data are labelled distinctly.
3. **No private or personal documents.** Synthetic degradations, licensed samples and explicitly
   consented captures only. No PII, keys or user files in the repository or in results.
4. **Engine-agnostic contract.** A runner turns `(sample, config)` into a normalized result
   (transcript, IR/regions, tables, equations, confidence, timings). Adapters wrap Tesseract,
   Tesseract.js, ONNX/TrOCR, projection baselines or future TFLite models without the harness
   depending on any of them.
5. **No single headline score.** Results are reported per track, script, degradation and device.
   A strong average never hides a failed critical slice (Burmese, handwriting, merged cells,
   missing content).
6. **Honest scope.** A reported number is scoped to the corpus, configuration, device and date.
   It is evidence, not a universal accuracy guarantee.
7. **Device truth for device claims.** Host/WASM timings are labelled host-only. Android latency,
   PSS, model load, cancellation and thermal claims require the on-device run.
8. **Coverage and failure are metrics.** Unsupported elements, abstentions and crashes are counted,
   not dropped. An engine that silently skips a hard sample cannot look better by omission.

## Corpus design

### Tracks

Each sample belongs to exactly one primary track; tags add secondary attributes.

| Track id | Content | Ground truth |
| --- | --- | --- |
| `digital_text` | digital PDF/DOCX/PPTX text, reading order, styles | text + element/order summary |
| `printed_ocr` | scanned/rasterised printed text (English, Myanmar, mixed) | NFC transcript |
| `preprocessing` | degraded variants of a source page, scored through a fixed recognizer | source transcript + degradation labels |
| `layout` | single/two/three-column pages, irregular regions | region boxes + reading order |
| `table` | ruled and borderless tables, merged cells | grid, spans, cell text |
| `math` | inline/display equations | LaTeX ground truth |
| `handwriting` | handwritten and mixed print/handwriting lines/pages | NFC transcript by writer/style |
| `figure_chart` | charts, diagrams, stamps, annotations | element class + summary (not pixel fidelity) |
| `malformed` | truncated, corrupt, oversized, path-traversal, wrong-signature inputs | expected typed rejection |

### Sample stratification

Every track is further labelled so the report can slice without re-tagging:

- **script**: `Latn`, `Mymr`, `mixed`, `symbol`, `und` (undetermined), never auto-merged.
- **degradation**: `none`, `blur`, `motion_blur`, `noise`, `jpeg`, `low_res`, `low_contrast`,
  `shadow`, `glare`, `rotate`, `perspective`, `curved`, `partial`, and combinations.
- **layout**: `single_column`, `multi_column`, `irregular`, `borderless`, `merged_cells`.
- **handwriting style**: `print`, `cursive`, `mixed`.
- **difficulty**: `clean`, `typical`, `hard`.
- **expectation**: `supported_candidate`, `known_unsupported` (a deliberate negative control).

### Storage and licensing policy

- **Committed smoke fixtures**: small, synthetic or CC0/clearly licensed, target total under
  ~10 MiB. Enough to run a fast CI smoke pass.
- **Generated corpora**: deterministic generators (headless Chrome + pinned font, raw OOXML writers,
  image degradations) committed as scripts, not as large binaries.
- **External licensed corpora**: fetch into a git-ignored `.local/` directory using scripts pinned to
  a dataset revision and expected SHA-256. Only provenance (sample IDs, dimensions, digests, license)
  and aggregate scores are committed.
- **Consented real captures**: allowed only with recorded consent and no PII; stored under
  `.local/`, never in git.
- **No private documents at any point.** A sample without provenance is rejected by the manifest
  validator.

### Manifest (design)

`tools/bench/manifest.json` is the single corpus index. Schema version is explicit so the harness can
fail closed.

```json
{
  "schemaVersion": 1,
  "generatedBy": "tools/bench/generators/*",
  "samples": [
    {
      "id": "printed-ocr.mymr.stacked.clean.001",
      "track": "printed_ocr",
      "file": "corpora/smoke/mm_stacked_clean.png",
      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
      "media": { "mime": "image/png", "width": 1000, "height": 1400 },
      "provenance": {
        "kind": "synthetic",
        "generator": "tools/bench/generators/generate_ocr_corpus.py@1",
        "license": "CC0-1.0",
        "consent": null
      },
      "labels": {
        "script": ["Mymr"],
        "degradation": ["none"],
        "layout": "single_column",
        "difficulty": "clean",
        "expectation": "supported_candidate"
      },
      "groundTruth": {
        "kind": "generator_text",
        "ref": "gt/printed-ocr.mymr.stacked.clean.001.nfc.txt",
        "format": "text/nfc",
        "sha256": "0000000000000000000000000000000000000000000000000000000000000000"
      },
      "structure": null,
      "notes": ""
    }
  ]
}
```

Rules:

- `id` is stable, lower-case, dot-separated and unique; renaming a sample is a manifest version bump.
- `sha256` covers the exact file bytes; ground-truth files are hashed too.
- `groundTruth.kind` is one of `generator_text`, `ink_derived`, `human_transcribed`,
  `published`, `expected_error` (for malformed inputs).
- `structure` carries region boxes/reading order, table grid/spans or equation LaTeX when relevant.
- `expectation: known_unsupported` samples assert honest failure, not accuracy.
- The committed `manifest.json` always resolves (no dangling files); external samples are listed in a
  separate `manifest.external.json` that only resolves after the pinned fetcher runs.

## Harness design

### Layout

```
tools/bench/
  manifest.json                # committed corpus index (smoke + generated)
  manifest.external.json       # committed index for pinned/licensed data (resolved in .local)
  fetchers/                    # pinned dataset fetchers (hash-verified, no scoring network)
  generators/                  # deterministic corpus generators
  schema/                      # JSON Schema for manifest and results (P2.16)
  configs/                     # named configurations (engine + pack + preprocessing + device)
  runners/
    host/                      # Python/Node adapters: Tesseract.js, TrOCR ONNX, projection baseline
    android/                   # plain AndroidJUnitRunner probe exercising the app's real adapters
  bench.py                     # orchestrator: run, score, record, verify, report
  thresholds.json              # per-track gates with status proposed/ratified
  results/<run-id>/            # generated; only summary.json/summary.md + config are committed
```

`results/<run-id>/` run id = `date-config-corpusHash-shortCommit`, e.g.
`2026-12-14-tess-mya-fast-ocrSmoke1-9c49cfe`.

### Runner contract

A runner is selected by configuration, never hard-coded in scoring:

```text
Runner(sample, config) -> RunResult
RunResult = {
  sampleId, configId,
  text?: { raw, nfc, methodHint },
  regions?: [{ box, readingIndex, class }],
  table?: { rows, columns, spans, cells: [{row, col, text}] },
  math?: { latex, normalized },
  elements?: [{ kind, supported, reasonCode }],
  confidence?: [{ scope, value, scale }],
  timing?: { coldMs, warmMs[], p50Ms, p95Ms, peakPssKb, modelLoadMs, cancelMs },
  failures?: [{ code, message }]
}
```

Adapters must:

- never invent text, cells, equations or confidence; abstain explicitly (`failures`/`elements`);
- report engine, model, pack and preprocessing provenance with version and hash;
- run the whole sample set in one process without leaking state between samples;
- support cancellation and report cancellation latency;
- produce byte-stable normalized output for identical inputs/configs (no timestamps in scored
  fields).

### Configuration capture

Every result embeds a `config` block: git commit, harness version, corpus/manifest hash, engine id
and version, model/pack id/version/hash/size, preprocessing variant and parameters, language/script
hints, RNG seed, scoring rules version, and — for device runs — device model, Android version, API,
ABI, RAM class, and run mode. A result without a complete config is invalid, not "best effort".

### Determinism and normalisation

- Text is compared after Unicode NFC; the report also shows the raw result so a normalisation bug is
  visible. Levenshtein is computed over code points, with an explicit whitespace policy (collapse
  runs, trim) recorded per track.
- Myanmar marks are never stripped for scoring; stacked medial/virama sequences count as written.
- Sorted, stable JSON output; floating-point formatting is fixed; lists have deterministic order.
- Time and memory are measured, never fabricated; repeated runs report n and median/p95, not a
  single cherry-picked pass.
- Generators and fetchers are pinned by revision and verify SHA-256; scoring performs no network or
  clock-dependent work.

### Metric set

| Area | Metrics | Split rules |
| --- | --- | --- |
| Text | CER, WER, exact match | per script, degradation, difficulty |
| Layout | region precision/recall/IoU, reading-order accuracy | per layout class; reading order only when truth exists |
| Table | cell detection F1, structure similarity, cell-text CER | ruled vs borderless vs merged separately; merged spans reported `recovered/total` |
| Math | exact match, normalized match, symbol accuracy | inline vs display; unreadable crops counted as abstentions |
| Handwriting | CER, WER, exact match | per style and script; never average with printed OCR |
| Confidence | reliability/ECE, Brier (when probabilistic), coverage at review threshold | per engine and track; correlation with correctness |
| Performance | cold/warm latency p50/p95, peak PSS, model size, startup/load, cancellation | host vs device separated; batch vs single |
| Robustness | failure rate, unsupported-element rate, rejection correctness | malformed track asserts typed rejection, not accuracy |

Confidence is only described as calibrated when ECE and reliability are reported on a stated corpus
and the result clears the ratified bar; otherwise confidence is "uncalibrated evidence". This keeps
the P0.8/P0.13 finding (Tesseract confidence uncalibrated) intact.

### Aggregation

- Report micro and macro views; macro-average across tracks so a huge easy track cannot dominate.
- Always print `n`, mean, median and p95 (or bootstrap 95% CI when `n` is large enough and the
  method is stated); mark cells with too few samples as `insufficient_n` rather than averaging.
- Critical slices (`Mymr`, `handwriting`, `merged_cells`, `known_unsupported`, missing content) are
  always shown even at `n = 0` as `unmeasured`.
- Never collapse tracks into one "accuracy %".

### Thresholds and gating

`thresholds.json` holds per-track/per-slice gates with a lifecycle:

```json
{
  "schemaVersion": 1,
  "rules": [
    {
      "track": "printed_ocr",
      "slice": { "script": "Mymr" },
      "metric": "cer",
      "operator": "<=",
      "value": null,
      "minSamples": 30,
      "ci": "bootstrap-95-upper",
      "status": "proposed",
      "note": "Value ratified in P2.16 after the smoke corpus establishes variance."
    }
  ]
}
```

Gating rules:

- A `null`/`proposed` gate cannot pass a release; it only reports.
- Ratification requires min sample count, a stated CI rule and a documented review; no support claim
  is made from a single run or a synthetic-only corpus.
- Relative regression gate: a configuration regresses if it is worse than the recorded baseline
  beyond the reported CI/tolerance on the same manifest, or if a critical slice drops to
  `unmeasured`.
- Any engine that crashes, silently drops hard samples or omits confidence on required outputs is
  ineligible regardless of its mean accuracy.

### Run modes and CI

| Mode | Data | Where | Purpose |
| --- | --- | --- | --- |
| `smoke` | committed small fixtures | host, no network, < 5 min | PR gate; manifest/score/format regression |
| `full` | pinned licensed/consented corpora in `.local` | host, manual/nightly | real accuracy and preprocessing matrix |
| `device` | smoke + selected full samples | attached Android device via AndroidJUnitRunner | latency, PSS, model load, cancellation, thermal |
| `verify` | previous run's config + corpus hash | host/device | fail on regression beyond tolerance |
| `record` | any | host/device | write a new committed baseline summary |

CI runs `smoke` only. `full` and `device` are manual/periodic because they need licensed data,
network fetches and hardware; the repo must never require a private document or a live provider.
The MIUI Compose-host limitation (`Permission Denied Activity`, result code 102) does not block the
benchmark because device probes use plain `AndroidJUnitRunner`, as the P0.5 PDF probe demonstrated.

### Reporting format

`results/<run-id>/summary.md` is the human report and `summary.json` the machine record. The report
template requires:

1. corpus description (tracks, n, scripts, degradations, provenance/license);
2. configuration (commit, engine/model/pack hashes, preprocessing, device/API/ABI/RAM, seeds);
3. per-track and per-slice metrics with n and CI/median/p95;
4. confidence-calibration section (or "uncalibrated/unmeasured");
5. robustness/unsupported-element section and every known-unsupported control result;
6. host-vs-device separation; unmeasured cells stated, never blanked;
7. known limitations and the exact commands to reproduce;
8. a scope sentence: the numbers apply only to this corpus, configuration and date.

## Migration of existing spikes

P2.16 imports existing assets instead of rewriting them up front:

- `tools/ocr_bench` → `printed_ocr` track (Myanmar/English/mixed), keep Tesseract.js adapter.
- `tools/preprocess_spike` → `preprocessing` track, port the variant matrix and signal CSV.
- `tools/layout_spike` → `layout`, `table`, `math` tracks, port the projection baseline and LaTeX
  truth.
- `tools/handwriting_spike` → `handwriting` track, keep pinned fetch + TrOCR/Tesseract adapters.

Existing committed results stay as historical evidence. P2.16 may regenerate them into the unified
schema; it must not silently replace a measured number.

## Non-goals

- No engine, model, pack, library or dependency is selected or added.
- No production extraction UI, pipeline or WorkManager integration.
- No real document, private capture or API key is used or committed.
- No absolute accuracy threshold is ratified here; only the mechanism and lifecycle are defined.
- No device latency/PSS/model-size claim is made by this design.

## Open questions deferred to P2.16

- Exact smoke-corpus size and the committed byte budget per track.
- Scoring library choice for CER/WER, IoU and structure similarity (must be license-reviewed).
- Whether raw transcripts are committed or only hashes + summary for each licensed corpus.
- Bootstrap CI parameters and the minimum n per slice before a gate may be ratified.
- Device matrix (at least one low/mid-range profile) and how PSS is sampled reproducibly.
- How mixed print/handwriting is split between the `printed_ocr` and `handwriting` tracks.

## Acceptance for P0.15

- This design document and ADR-0017 exist and agree.
- `docs/specs/EXTRACTION_BENCHMARKING.md` implementation status points to the design and defers
  implementation to P2.16.
- STATUS, ROADMAP, task prompts, README and CHANGELOG record Phase 0 completion.
- No engine, dependency, corpus, harness code or production UI is added.
