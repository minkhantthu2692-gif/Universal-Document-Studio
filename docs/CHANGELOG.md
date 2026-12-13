# Changelog

## 2026-12-13 — P0.11 image quality and adaptive preprocessing feasibility spike
- Added a reproducible degraded-image corpus (10 PNGs under `tools/preprocess_spike/corpus/`): clean, shadow, glare, low contrast, JPEG/noise, Gaussian blur, motion blur, 4 degree rotation, low resolution and perspective, rendered by headless Chrome with Noto Sans Myanmar and degraded with Pillow/NumPy.
- Added a pure-Kotlin quality assessor under `com.universaldocumentstudio.app.spike.image` (contrast, relative sharpness, background-region noise, illumination spread and uniformity, ink coverage, projection-profile skew, coarse grade and named reasons) with no Android, Compose or image-library imports.
- Added preprocessing operations (percentile stretch, illumination normalisation, 3x3 median denoise, unsharp mask, bilinear rotation, Sauvola binarization as a recognition-only variant) and a signal-gated planner that records reasons and parameters, refuses unsharp on noisy input, stretch on already-high contrast and rotation beyond 8 degrees, and applies nothing on GOOD input.
- Added a host corpus benchmark bridge writing `signals.csv`, `timing.csv`, grey variants and binary variants, plus a desktop OCR before/after comparison (Tesseract.js `mya+eng`, `psm 6`, `tessdata_fast`, 20 recognitions): mean CER 20.2% -> 19.7%. Denoise helped JPEG noise (-7.2 pp), downscaling helped low resolution (-6.7 pp) and illumination normalisation helped shadows (-3.4 pp); contrast stretch on already-good text and rotation correction did not help and could hurt.
- Recorded explicitly what should not be applied: no blanket preprocessing, no stretch on already-high-contrast text, no unsharp on noisy input, no perspective claim, no glare detection claim, no upscaling claim, no precise quality percentage in the UI.
- Added `docs/spikes/IMAGE_PREPROCESSING_FEASIBILITY.md` and `docs/DECISIONS/ADR-0012-image-quality-preprocessing.md`; updated implementation status in `docs/specs/IMAGE_PREPROCESSING.md` and `docs/specs/DOCUMENT_QUALITY.md`. No dependency, manifest or production UI changed; 19 new JVM tests (142 total, 0 failures).

## 2026-12-13 — P0.10 dependency, license and size audit
- Resolved the actual build graphs (106 release runtime modules, 115 unit-test, 103 instrumented-test) and audited them instead of the catalog: versions, transitive convergence, native code and shipped vs test-only artifacts.
- Measured licenses from local POM/Gradle-module metadata and artifact license files: 86 runtime modules declare Apache-2.0, 5 more ship Apache-2.0 license text, 15 publish no local license metadata. No GPL/AGPL, proprietary or commercially restricted runtime dependency; JUnit 4.13.2 is test-only EPL-1.0.
- Measured fresh APK size: release 9,482,192 B (9.0 MiB) unminified/unsplit (8,592.3 KB compressed DEX, 530.6 KB `resources.arsc`, 34.8 KB native), debug 14,013,118 B. `apkanalyzer` attributes 9.32 MB of 11.35 MB DEX bytes to `androidx`, of which Compose is 7.65 MB and Material 3 2.63 MB.
- Recorded available updates reported by lint (Gradle 9.9.4, Kotlin 2.5.0, serialization 1.13.0, coroutines 1.11.0, screenshot engine alpha17) and deferred all of them; P0.10 changed no version and added no dependency.
- Recorded the `kotlin-stdlib` 2.2.20 vs Kotlin plugin 2.2.10 drift and the absence of a CVE scan, Gradle dependency verification, R8/resource shrinking and per-ABI splits as explicit follow-ups.
- Rewrote `docs/DEPENDENCIES.md` as the measured register; no application code or tests changed. Verified `assembleDebug`, `assembleRelease` and `lintDebug` (0 errors, 8 warnings).

## 2026-12-13 — Documentation synchronized with Phase 0 state
- Refreshed README, `docs/ARCHITECTURE.md`, `docs/PRODUCT_BRIEF.md` and `docs/SECURITY_PRIVACY.md` with the current Phase 0 implementation status instead of purely aspirational or P0.1-era statements.
- Replaced the stale \"not implemented in P0.1\" notes in the OCR, layout, table/figure, preprocessing, quality, confidence, correction and benchmarking specs with the measured P0.8/P0.9 state, and added implementation-status sections to the performance, export, AI/BYOK, settings, backup/restore and OCR language-pack specs.
- Updated the design-system spec for the intake root screen and the P0.9 components, recorded the adopted-dependency state in the register, added status to the roadmap task prompts, and required doc consistency in the agentic workflow.
- No application code, tests or behavior changed.

## 2026-12-13 — P0.9 rich text editing and Unicode/IME spike
- Added a spike-only, Compose-free Myanmar text layer: extended grapheme segmentation for Myanmar medials, marks and U+1039 stacking, ZWSP/ZWNJ/ZWJ and emoji handling, cluster-boundary snapping, script runs, zero-width counting and NFC/NFD helpers.
- Added an app-owned rich text document with non-overlapping bold/italic spans, material style toggling across whole clusters, diff-based text replacement that preserves unchanged spans, and a bounded undo/redo snapshot stack.
- Added a debug-only Material 3 Compose rich text screen and activity with a `KeyboardType.Text` text field, Bold/Italic filter chips, undo/redo, sample/clear actions and live code-unit, code-point, cluster, zero-width, script-run and snapped-selection measurements. The release app and navigation are unchanged and no dependency was added.
"""