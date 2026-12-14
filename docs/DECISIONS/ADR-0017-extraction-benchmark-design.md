# ADR-0017: Unified extraction benchmark corpus and harness design (P0.15)

- Status: Accepted
- Date: 2026-12-14

## Context

Phase 0 produced four separate extraction spikes: P0.8 printed Myanmar OCR, P0.11 adaptive
preprocessing, P0.12 layout/table/equation and P0.13 handwriting. Each has its own corpus,
generator, runner, scorer and result file. They established useful baselines (printed Myanmar mean
CER 30.8% at P0.8, preprocessing 20.2% -> 19.7% at P0.11, clean multi-column F1 1.0 with 0/2 merged
spans at P0.12, TrOCR 24.9% English / Tesseract `mya` 70.9% Burmese handwriting CER at P0.13), but
they are not comparable with each other, mostly host-only, and none measures confidence calibration
or device cost in one place.

`docs/specs/EXTRACTION_BENCHMARKING.md` already requires documented, reproducible benchmarking with
CER/WER, layout/table/math/handwriting metrics, confidence calibration, performance, robustness,
Myanmar-specific reporting and published limitations. What was missing is one concrete corpus and
harness design that all later engines must satisfy before adoption. P2.16 is the implementation.

## Decision

1. **Adopt one manifest-driven benchmark design, not four ad-hoc harnesses.** A single
   `tools/bench/manifest.json` (schema-versioned) indexes samples across tracks
   `digital_text`, `printed_ocr`, `preprocessing`, `layout`, `table`, `math`, `handwriting`,
   `figure_chart` and `malformed`, with provenance, license, SHA-256, script/degradation/difficulty
   labels and ground-truth references.
2. **Separate host and device runners behind one result contract.** Host runners cover
   Tesseract.js/ONNX/projection adapters; a plain `AndroidJUnitRunner` probe measures the real
   on-device adapters. Host timings are labelled host-only and are never presented as Android
   latency, memory or thermal results. This also avoids the MIUI Compose-host limitation that blocks
   `createComposeRule` tests.
3. **Score a fixed metric set per area**: CER/WER/exact match, region precision/recall/IoU and
   reading order, table cell/structure/text and merged/borderless splits, math exact/normalized/
   symbol, handwriting by style/script, confidence reliability/ECE/Brier and coverage, and
   latency/PSS/model-size/cancellation. Robustness (failure, unsupported-element and rejection
   correctness) is a first-class metric.
4. **Never report one headline accuracy.** Results are per track, script, degradation and device,
   with `n` and median/p95 or a stated CI. Sparse or unmeasured slices are printed as
   `insufficient_n`/`unmeasured`, never averaged away; Burmese, handwriting, merged cells and
   known-unsupported controls are always visible.
5. **Keep provenance and privacy mandatory.** Synthetic, licensed and consented data are labelled;
   external corpora are pinned by revision and hash and fetched into git-ignored `.local/`; only
   provenance and aggregate results are committed. No private, personal or user document is used,
   committed or logged.
6. **Make thresholds a gated lifecycle, not invented numbers.** `thresholds.json` holds per-track/
   slice gates with `proposed`/`ratified` status, minimum sample count and CI rule. P0.15 ratifies no
   absolute accuracy value; a `proposed` gate only reports, and support is not claimed until P2.16
   ratifies a gate on sufficient data.
7. **Require reproducibility.** Every result records the commit, tool versions, manifest hash,
   engine/model/pack hashes, preprocessing variant, seeds, scoring-rule version and device profile;
   scoring performs no network or clock-dependent work; output is NFC-normalised and byte-stable.
8. **Do not implement, adopt or download anything in P0.15.** No engine, model, library, dependency,
   corpus or production UI is added. The existing spike tools remain as historical evidence and are
   imported by P2.16 rather than rewritten now.
9. **Define CI modes separately.** A fast, offline `smoke` run gates pull requests; `full` (licensed
   corpora) and `device` (attached hardware) are manual/periodic; `verify` fails on regression beyond
   the recorded tolerance; `record` writes a new baseline summary.

## Consequences

- Later engine decisions have one place to compare accuracy, calibration, robustness and device
  cost, instead of incomparable spike reports.
- A configuration can no longer look good by omitting hard samples or by averaging away a failed
  Burmese/handwriting/merged-cell slice.
- The design intentionally defers implementation cost and corpus sourcing to P2.16; no APK-size or
  shipped-behaviour change results from P0.15.
- Some existing spike numbers will need regeneration into the unified schema; they must be preserved
  as historical evidence rather than silently replaced.
- License and consent bookkeeping become a required part of corpus maintenance.

## Verification

- Design recorded in `docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md`; this ADR agrees with it.
- `docs/specs/EXTRACTION_BENCHMARKING.md` implementation status updated to P0.15 (design) and P2.16
  (implementation).
- STATUS, ROADMAP, task prompts, README and CHANGELOG updated to record Phase 0 completion.
- No code, test, dependency, manifest, corpus or production UI changed; no benchmark was run, so no
  new accuracy, latency or memory claim is made.
