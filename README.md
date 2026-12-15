# Universal Document Studio — Agentic Development Workspace

**Product:** Native Android document extraction, reconstruction, editing, AI assistance and export studio.  
**Baseline:** Kotlin + Jetpack Compose + Material 3 Expressive, local-first, modular, cloud-ready.  
**Working style:** Implement exactly one bounded feature/part at a time. Do not generate the whole application in one pass.

## Current status (2026-12-15)
- Phase 0 (technical validation) and Phase 1 (app foundation) are complete; Phase 2 is in progress with P2.1 (PDF text and geometry), P2.2 (DOCX paragraphs, styles and tables), P2.3 (PPTX slides, text and basic shapes), P2.4 (embedded image extraction), P2.5 (OCR language pack manager), P2.6 (English OCR integration), P2.7 (Myanmar OCR integration) and P2.8 (table/layout detection and review) complete; P2.9 (document quality assessment and adaptive preprocessing pipeline) is next. Authoritative detail is in `docs/STATUS.md`.
- Working today: a production Material 3 navigation shell with a Home dashboard and a Documents intake destination (responsive bottom bar or rail, saveable selection and Back handling), a launch splash, Material 3 theme/tokens with host-side screenshot previews, Document IR v1 with codec/validator/round-trip tests, SAF file intake with immutable local originals and a metadata details sheet for imported documents, a local project repository backed by Room 2.8.5 with a committed exported schema and no destructive fallback, project management on the Home dashboard, a WorkManager-backed deferrable-job framework, persisted settings, a production Compose-free PDF text/line-geometry adapter, production DOCX paragraph/run/style/table and PPTX slide/text/basic-shape extractors, bounded inline/embedded image extraction into external IR assets with MIME, pixel dimensions, SHA-256, size, placement bounds and source mappings, a local OCR language-pack manager with verified atomic install, update/remove state, offline availability and dependency-warning removal, and a local English/Myanmar printed-OCR path (Tesseract4Android/Tesseract 5.5.1) that consumes verified packs, supports mixed `mya+eng` companion packs, returns text, word/block bounds, percent confidence, companion provenance and typed outcomes, and classifies output as recognized/low-confidence/unreadable/unknown-confidence, and replaceable Compose-free layout/table detection contracts with projection engines (body-column reading order, whitespace-projection table grids with explicit `Unknown` spans, typed unsupported outcomes for ruled tables and all confidence explicit `Unknown`), all with archive/XML/image limits, cancellation and unknown-part preservation. Full layout/region classification, span-aware tables, maths, handwriting and confidence/human-correction work remain later tasks or spike-only. Imported cards show registry metadata only; viewing and editing are not available yet, and no production job handler is registered. P2.1-P2.5 add no dependency; P2.6 adds Tesseract4Android 4.9.0 with native ABIs; P2.7 and P2.8 add no dependency, and final APK/runtime measurements are in `docs/DEPENDENCIES.md`.
- Not built yet: in-app document viewing/editing, full layout/region classification, span-aware table recognition and cell OCR, maths/handwriting recognition, the document editor, export, AI/BYOK, the settings screen/theme apply flow and backup. P2.8 layout/table engines are host-JVM verified only, with no UI consumer and no on-device measurement; merged spans, ruled tables and non-column region types are reported as unsupported/unknown rather than inferred. PDF extraction is not OCR: API 26-29 explicitly reports text unavailable, API 30-34 requires S extension 13+, and API-35 on-device performance/bounds verification remains pending. DOCX numbering semantics and full style inheritance, DOCX anchored/table-cell images, and PPTX media/charts/tables/theme/layout application are not supported by P2.2-P2.4 and are reported or preserved rather than inferred. SVG/EMF/WMF/ICO images are stored without rasterization, and image decoding/EXIF orientation/cropping remain later work.
- On-device Burmese printed-OCR accuracy, latency, memory and confidence calibration are **not** claimed: the Myanmar path is wired and desktop-WASM benchmarked only, and a device benchmark is still required. Myanmar IME/rich-text, handwriting, merged-cell spans and maths recognition remain **not** supported and benchmark-/device-gated (ADR-0010, ADR-0011, ADR-0013, ADR-0014). Measured handwriting CER (desktop only) is 24.9% for in-domain English TrOCR and 70.9% for the printed `mya` model on real Burmese handwriting.
- The confidence/human-correction review prototype (P0.14) uses synthetic sample data only; its confidence values are illustrative and uncalibrated, and it does not parse or render documents (ADR-0016).
- The P1.2 Room tests now pass on a Redmi Note 13 5G (in-memory CRUD plus `MigrationTestHelper` opening version 1 from the committed schema); schema version 1 still has no historical migration to exercise, and no on-device performance was measured (ADR-0019).
- The P1.3 project UI main path was manually verified on that device: create in a Material 3 dialog, card with timestamp, persistence across cold restart and confirmed deletion. TalkBack, focus order, Myanmar IME entry and failure/retry paths remain unverified; projects are not yet linked to imported documents, and deletion has no undo (ADR-0020).
- The P1.4 job paths now pass on device with `work-testing` (handler success, missing handler, permanent failure, exhausted retry). No handler is registered yet, so enqueued jobs report `NO_HANDLER`; cancellation, real backoff timing and process-death progress persistence remain unverified (ADR-0021).
- The P1.5 real-file DataStore tests now pass on device (defaults, update persistence, reset). No screen or theme wiring consumes the repository, so persisted settings have no visible effect and sound/haptic/notification flags are inert until their features exist. DataStore adds +678,678 B and +17 modules, not yet re-measured with shrinking (ADR-0022).
- Compose test-host suites still cannot run on the Redmi Note 13 5G because MIUI blocks the test host activity; all other instrumented suites (12/12) passed over USB on 2026-12-14. There is no emulator/AVD.

## Start here
1. Read `AGENTS.md` completely.
2. Read `docs/PRODUCT_BRIEF.md` and `docs/ARCHITECTURE.md`.
3. Read `docs/DECISIONS/ADR-0001-baseline.md`.
4. Select only the next unchecked task in `docs/ROADMAP.md`.
5. Read the matching specification in `docs/specs/`.
6. Implement only that task, add tests, update `docs/STATUS.md`, and stop.

For extraction work, also read the real-world specifications: `docs/specs/IMAGE_PREPROCESSING.md`, `DOCUMENT_QUALITY.md`, `OCR_HANDWRITING.md`, `LAYOUT_ANALYSIS.md`, `TABLE_FIGURE_EXTRACTION.md`, `CONFIDENCE_UNCERTAINTY.md`, `HUMAN_CORRECTION.md` and `EXTRACTION_BENCHMARKING.md`.

## Repository and build
- GitHub: `https://github.com/minkhantthu2692-gif/Universal-Document-Studio.git` (remote `origin`, branch `main`).
- Build: `./gradlew :app:assembleDebug` with JDK 17+ and Android SDK Platform 37.1 installed. Provide `local.properties` with `sdk.dir` for local builds (never commit it).
- Toolchain baseline: AGP 9.5.3, Gradle 9.6.0, built-in Kotlin, Compose BOM 2026.12.00, `compileSdk` 37.1, `targetSdk` 37, `minSdk` 26. See `docs/DECISIONS/ADR-0002-toolchain-baseline.md`.
- Tests: `./gradlew :app:testDebugUnitTest :app:lintDebug`; compile instrumented tests with `:app:assembleDebugAndroidTest`; run host-side screenshot tests with `:app:testDebugScreenshotTestDefaultTestSuite`. Regenerate references with `:app:updateDebugScreenshotTestDefaultTestSuite` after reviewing intentional visual changes.

## Non-negotiable principles
- Native Android app; no WebView-based app shell.
- Material 3 Expressive components and visual language throughout. Do not mix unrelated design systems.
- Local-first today; cloud storage/database may be added later behind repository interfaces.
- AI setup is optional. All core document features must work without an API key or network.
- BYOK model catalogs are fetched from provider APIs where supported; never hard-code a provider's model list.
- Provider-specific multiple API keys, global AI defaults, per-task overrides, health/status, usage controls and encrypted backup/restore.
- Do not silently send document content to an AI provider. Show scope and obtain user action.
- Preserve original files and unsupported document parts wherever possible.
- Prefer native parsing before OCR/AI inference.
- Avoid main-thread file parsing, OCR, rendering, AI requests and exports.
- Do not claim perfect PDF/DOCX/PPTX fidelity. Report unsupported or uncertain elements.
