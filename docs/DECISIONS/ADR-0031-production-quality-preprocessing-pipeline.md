# ADR-0031: Production document-quality and adaptive preprocessing pipeline (P2.9)

- Status: Accepted
- Date: 2026-12-15

## Context

P0.11 measured a pure-Kotlin, host-JVM quality assessor and signal-gated preprocessing planner in
`spike.image` and committed a reproducible degraded-image corpus (`tools/preprocess_spike/corpus/`).
P2.9 is the first production boundary for quality assessment and adaptive preprocessing:
`AGENTS.md`, `docs/specs/DOCUMENT_QUALITY.md` and `docs/specs/IMAGE_PREPROCESSING.md` require
replaceable Compose-free contracts, bounded input and memory, off-main-thread cooperative
cancellation, immutable sources, non-destructive variants with provenance, explicit unsupported
capabilities and typed outcomes without inventing quality, confidence or content.

Layout/table/math/handwriting recognition, OCR wiring changes, editing, export, AI/cloud,
downloads, UI, dependencies and Room schema changes are out of scope. P2.10 (layout analysis and
region classification), later extraction/review tasks and real-device benchmarking remain later
work.

## Decisions

1. **Compose-free domain contracts, concrete data adapters.** `domain.preprocess` defines
   immutable `GrayscaleImage`, bounded `PreprocessLimits` (64 MiB, 12,000 px per side,
   8,000,000 pixels), `ImageProcessingEngineId`, quality enums/thresholds/signals/report/outcomes,
   preprocessing operations/parameters/plan/variants/outcomes, and the replaceable interfaces
   `DocumentQualityEngine`, `DocumentQualityAssessor`, `PreprocessingPlanner`,
   `ImagePreprocessingEngine` and `ImagePreprocessor`. `data.preprocess` holds the decoder boundary
   and concrete engines. No Android, Compose or file-format type crosses the domain contract.
2. **Reuse the P0.11 baseline as a production signal engine, not a new model.**
   `SignalDocumentQualityEngine` (`signal-document-quality` v1) ports the measured contrast,
   relative Laplacian sharpness, background-region noise, illumination spread/uniformity, ink
   coverage and skew calculations, and emits a coarse numeric grade with named reasons plus an
   explicit `QualityUnsupportedSignal` set. `DocumentQualityThresholds` remains configurable but
   provisional and calibrated only on the synthetic committed corpus. No quality percentage or
   calibrated confidence is fabricated.
3. **Signal-gated, typed preprocessing plan.** `PreprocessingOperation` is a closed canonical-order
   enum (`DESKEW`, `ILLUMINATION_NORMALIZATION`, `MEDIAN_DENOISE`, `CONTRAST_STRETCH`,
   `UNSHARP_MASK`) and each operation carries a typed `PreprocessingParameters` subtype instead of a
   string map. `PreprocessingPlan` validates uniqueness, canonical order, parameter/operation
   matching and disjoint planned/skipped lists. `SignalPreprocessingPlanner`
   (`signal-preprocessing-planner` v1) records a reason for every planned and skipped operation,
   plans the smallest evidence-backed set, skips skew outside the +/-8 degree rotation limit rather
   than rotating it, and recommends Sauvola binarization only when contrast is below the provisional
   target. GOOD/clean plans remain empty.
4. **Non-destructive immutable variant generation.** Every operation returns a new
   `GrayscaleImage`; the decoded source image instance and the source file are never modified.
   `LumaPreprocessingEngine` (`luma-preprocessing-pipeline` v1) applies bilinear deskew, block
   illumination normalization, 3x3 median denoise, percentile contrast stretch, box unsharp mask
   and rolling-window Sauvola binarization. It always emits a grey `LUMA_8` variant and emits a
   `BINARY_8` recognition variant exactly when the plan requests binarization. Each variant carries
   a deterministic ID (`grey`/`binary` + source hash prefix + output hash prefix), operation list,
   parameters, source and output SHA-256, dimensions, color space, engine/planner IDs and versions,
   and timestamp. Unsupported features are listed explicitly.
5. **Bounded decoding and output caps.** `PreprocessImageDecoder` separates dimension probing from
   luma decoding. `AndroidBitmapPreprocessImageDecoder` probes with `inJustDecodeBounds`, rejects
   oversized input before allocating a bitmap, extracts Rec. 601 luma into one byte per pixel and
   recycles the bitmap in `finally`. The coordinator and engine reject oversized images and
   over-cap outputs with typed failure reasons instead of silently downscaling or truncating.
6. **Off-main-thread execution and deterministic cancellation.** `LocalDocumentQualityAssessor`
   and `LocalImagePreprocessor` validate missing/directory/empty/oversized files before dispatch,
   run the blocking engine on an injectable dispatcher, enforce output caps, and read the caller's
   coroutine `Job.isActive` directly for cooperative cancellation so cancellation is visible even
   when dispatcher threads are busy. `CancellationException` is rethrown, never returned as an
   empty success.
7. **No dependency, schema or native change.** Only platform `android.graphics.BitmapFactory` plus
   Kotlin standard library/coroutines are used. Room schema version 1, the 144-module runtime
   classpath and the 24 shipped native `.so` files are unchanged.
8. **Groundwork only, no UI or pipeline wiring.** No quality/preprocessing UI, persistence or job
   queueing, OCR/layout integration or document IR change is added. Callers receive immutable
   in-memory variants and can later store them as derived assets or feed them to recognition.

## Consequences

- Callers can assess local image quality, get an explicit plan with reasons, and generate
  non-destructive grey/binary variants with complete provenance through replaceable,
  Compose-free contracts and typed outcomes.
- Results are honest about limits: glare/reflection, perspective/curvature, boundaries, effective
  text height, script/handwriting and content type are explicit unsupported signals; orientation
  and boundary detection, perspective/dewarp, upscaling/super-resolution, region-specific variants
  and calibrated benefit prediction are explicit unsupported features. Thresholds are calibrated
  only on the synthetic P0.11 corpus and must be re-calibrated on real captures before user-facing
  quality claims.
- The P0.11 spike remains separately testable and production code does not depend on `spike.*`.
  Host tests exercise the production engines through a test-only JVM `ImageIO` decoder on the
  committed corpus; the Android decoder is exercised only by an opt-in device-gated test.
- Variants are not yet persisted, queued or consumed by OCR/layout; there is no on-device timing,
  memory, real-world accuracy or OCR-improvement measurement.

## Verification

- `:app:testDebugUnitTest`: 442 tests passed, 0 failures, 0 errors across 55 suites (414 baseline
  + 28 new: 6 model/validation, 7 coordinator, 3 quality corpus/thresholds/limits, 12
  planner/pipeline/operation). Corpus tests confirm all 10 P0.11 samples' expected grades/reasons
  and exact planned operation sets, source SHA-256 immutability, deterministic variant IDs and
  checksums, clean-plan pixel identity, Sauvola equivalence to a naive reference, synthetic
  operation effects, large-skew skipping, typed failures, limits and cancellation.
- `:app:testDebugScreenshotTestDefaultTestSuite`: 18 previews passed, 0 failures; no visual change
  and no reference was modified.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and the 8 existing warnings.
- Release APK: 40,068,133 B (38.21 MiB), +49,152 B from P2.8 (40,018,981 B);
  `releaseRuntimeClasspath` remains 144 modules; `merged_native_libs/release` remains 24 `.so`.
- The opt-in device-gated `AndroidPreprocessInstrumentedTest` compiles; it requires
  `-e preprocessFixture <path>` and skips safely without it. `adb devices -l` showed no device, so
  it was not executed and no on-device decode/preprocessing timing, memory or real-world
  calibration result is claimed.
