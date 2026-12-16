# ADR-0038: Unified extraction benchmark harness and golden smoke corpus (P2.16)

- Status: Accepted
- Date: 2026-12-16
- Related: ADR-0017, `docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md`,
  `docs/specs/EXTRACTION_BENCHMARKING.md`, `tools/bench/README.md`

## Context

P0.15 designed one reproducible benchmark across the Phase 0 extraction spikes, with a
manifest-driven corpus, a single runner contract, per-area metrics, confidence calibration,
robustness, proposed/ratified thresholds and smoke/full/device/verify/record modes. It added no
code. P2.16 implements that design without inventing accuracy values or ratifying gates.

## Decision

1. **Implement the harness as stdlib-only Python under `tools/bench/`.** `bench.py` orchestrates
   `validate`, `smoke`, `full`, `device`, `verify` and `record`; `bench_lib/` holds manifest
   validation, scoring rules v1, config capture, runner contract validation, report rendering and
   verify. No third-party Python scoring library is added: Levenshtein, IoU, token, ECE and
   percentile calculations are small deterministic stdlib functions. License review is therefore
   trivial and CI needs no install steps beyond Python.
2. **Split the corpus into a committed smoke manifest and a metadata-only external manifest.**
   `manifest.json` imports the existing P0.8/P0.11/P0.12 corpora by reference (file paths stay
   where they are; ground truth is extracted into small hashed files under `corpora/gt/`) and
   adds deterministic generated fixtures for `digital_text`, `figure_chart` and `malformed`.
   33 samples reference about 2.72 MiB, under the ~10 MiB smoke budget.
   `manifest.external.json` indexes the 20 pinned IAM-line and 20 BHSD handwriting samples from
   committed provenance with no images or transcriptions. `full` resolves them only from the
   existing pinned fetchers' git-ignored `.local/` output; unresolved samples are reported as
   `unmeasured`.
3. **Use a two-file subprocess runner protocol.** Host runners receive a request JSON
   (`--request`) with config, manifest hash and samples limited to id/track/file/media/labels —
   ground truth is never passed — and write a schema-v1 result JSON (`--response`). Unknown keys,
   wrong config ids, duplicate/unrequested sample ids and bad confidence scales are rejected.
   Missing results become `MISSING_RESULT` failures rather than being dropped. The committed
   `abstain-reference` runner is an explicit contract-check adapter that always abstains; the
   optional `tesseract_js_runner.js` wraps Tesseract.js with verified model hashes and is
   host-only. `config.tracks` limits a configuration to its supported tracks.
4. **Keep thresholds proposed and gates report-only.** `thresholds.json` carries ten proposed
   gates with `value: null`, minimum sample counts (10 or 30) and intended CI rules. Validation
   rejects a proposed gate that carries a value; evaluation reports
   `report_only_no_ratified_value`. A future ratified gate is evaluated only when its slice has at
   least `minSamples`; bootstrap CI computation is deliberately not implemented in P2.16 and is
   documented as required before ratification.
5. **Resolve the P0.15 open questions conservatively.** Aggregate statistics need
   `minAggregateSamples` (3), otherwise `insufficient_n`; sockets/critical slices print
   `unmeasured` at n=0. Raw engine output and transcripts stay in git-ignored `results/` or
   `.local/`; only summary.json, summary.md and config.json are recorded. Mixed
   print/handwriting is not in the corpus yet; when added it belongs to the `handwriting` track
   with `handwritingStyle: mixed`. External handwriting style is labelled `und` because style was
   not annotated. Device PSS is sampled with `Debug.MemoryInfo.totalPss` after two probe runs;
   no device was attached in P2.16, so the device probe is compile-verified only.
6. **Record an honest smoke baseline and verify relative regressions.** The committed baseline is
   the `abstain-reference` run: all 33 samples failed by typed abstention, confidence and
   performance are `unmeasured`, and every gate is `report_only_no_ratified_value`. `verify`
   requires the same manifest hash, run mode and scoring-rules version and fails on a metric that
   becomes unmeasured or worsens beyond the 0.02 absolute tolerance, or on a critical slice that
   drops to unmeasured.
7. **Add an opt-in plain `AndroidJUnitRunner` probe, not a Compose test.**
   `BenchmarkDeviceProbeTest` reads an emitted request, resolves sample files under a device
   corpus root, runs the production layout analyzer cold and warm, and writes schema-v1 results
   with measured wall time and PSS. It skips safely without arguments and is not executed in
   P2.16.

## Consequences

- Every future engine, model or preprocessing change has one offline manifest, result contract
  and report format to satisfy; hard slices cannot be averaged away or dropped silently.
- The smoke run is cheap and deterministic, but the abstention baseline proves only the harness
  contract, not extraction accuracy. Real accuracy still requires `full`, `device` and a model
  adapter on licensed data.
- Committed corpus additions must update the manifest, ground-truth hashes and generators; the
  manifest validator fails closed on mismatches or missing provenance.
- No production app code, dependency, Room schema, APK size or user-visible behaviour changes.
- A device run and at least one low/mid-range device profile remain unexecuted, and no
  threshold can gate support until values are ratified with a stated CI rule.

## Verification

- Python `unittest` suite under `tools/bench/tests/` (scoring, manifest/external validation,
  thresholds lifecycle, runner contract, smoke/device/verify/record modes).
- Kotlin `ExtractionBenchmarkCorpusTest` validates committed manifests, hashes, proposed-only
  thresholds and the recorded baseline on the host JVM without claiming accuracy.
- `:app:assembleDebugAndroidTest` compiles the device probe (not executed; no device attached).
- No dependency, Room, production UI or APK behavior change was made.
