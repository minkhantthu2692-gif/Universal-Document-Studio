# Changelog

## 2026-12-13 — P0.10 dependency, license and size audit
- Resolved the actual build graphs (106 release runtime modules, 115 unit-test, 103 instrumented-test) and audited them instead of the catalog: versions, transitive convergence, native code and shipped vs test-only artifacts.
- Measured licenses from local POM/Gradle-module metadata and artifact license files: 86 runtime modules declare Apache-2.0, 5 more ship Apache-2.0 license text, 15 publish no local license metadata. No GPL/AGPL, proprietary or commercially restricted runtime dependency; JUnit 4.13.2 is test-only EPL-1.0.
- Measured fresh APK size: release 9,482,192 B (9.0 MiB) unminified/unsplit (8,592.3 KB compressed DEX, 530.6 KB `resources.arsc`, 34.8 KB native), debug 14,013,118 B. `apkanalyzer` attributes 9.32 MB of 11.35 MB DEX bytes to `androidx`, of which Compose is 7.65 MB and Material 3 2.63 MB.
- Recorded available updates reported by lint (Gradle 9.9.4, Kotlin 2.5.0, serialization 1.13.0, coroutines 1.11.0, screenshot engine alpha17) and deferred all of them; P0.10 changed no version and added no dependency.
- Recorded the `kotlin-stdlib` 2.2.20 vs Kotlin plugin 2.2.10 drift and the absence of a CVE scan, Gradle dependency verification, R8/resource shrinking and per-ABI splits as explicit follow-ups.
- Rewrote `docs/DEPENDENCIES.md` as the measured register; no application code or tests changed. Verified `assembleDebug`, `assembleRelease` and `lintDebug` (0 errors, 8 warnings).

## 2026-12-13 — Documentation synchronized with Phase 0 state
- Refreshed README, `docs/ARCHITECTURE.md`, `docs/PRODUCT_BRIEF.md` and `docs/SECURITY_PRIVACY.md` with the current Phase 0 implementation status instead of purely aspirational or P0.1-era statements.
- Replaced the stale "not implemented in P0.1" notes in the OCR, layout, table/figure, preprocessing, quality, confidence, correction and benchmarking specs with the measured P0.8/P0.9 state, and added implementation-status sections to the performance, export, AI/BYOK, settings, backup/restore and OCR language-pack specs.
- Updated the design-system spec for the intake root screen and the P0.9 components, recorded the adopted-dependency state in the register, added status to the roadmap task prompts, and required doc consistency in the agentic workflow.
- No application code, tests or behavior changed.

## 2026-12-13 — P0.9 rich text editing and Unicode/IME spike
- Added a spike-only, Compose-free Myanmar text layer: extended grapheme segmentation for Myanmar medials, marks and U+1039 stacking, ZWSP/ZWNJ/ZWJ and emoji handling, cluster-boundary snapping, script runs, zero-width counting and NFC/NFD helpers.
- Added an app-owned rich text document with non-overlapping bold/italic spans, material style toggling across whole clusters, diff-based text replacement that preserves unchanged spans, and a bounded undo/redo snapshot stack.
- Added a debug-only Material 3 Compose rich text screen and activity with a `KeyboardType.Text` text field, Bold/Italic filter chips, undo/redo, sample/clear actions and live code-unit, code-point, cluster, zero-width, script-run and snapped-selection measurements. The release app and navigation are unchanged and no dependency was added.
- Added 32 JVM tests (123 total, 0 failures) and an instrumented Compose probe. The probe compiled but was not executed: no device or emulator was attached.
- Measured on the host JVM that `BreakIterator` splits a Myanmar vowel sign and a virama stack that are visually one cluster, and that NFC composes U+1025 U+102E into U+1026, shifting offsets; recorded why the app owns segmentation and normalizes only at ingestion.
- Recorded in ADR-0011 and `docs/spikes/RICH_TEXT_EDITING.md`; Myanmar IME composition, caret/backspace, TalkBack, latency and on-device rendering remain unmeasured and are a P3.3 gate.
- Verified `assembleDebug`, `assembleDebugAndroidTest` and `lintDebug` (0 errors, 8 warnings).

## 2026-12-13 — P0.8 Myanmar OCR model feasibility benchmark
- Added a reproducible synthetic Myanmar/English OCR corpus and harness under `tools/ocr_bench/`: headless-Chrome rendering with Noto Sans Myanmar, 10 clean/degraded PNGs with ground truth, a Tesseract.js LSTM runner and a CER/WER scorer. No production OCR code, UI or dependency was added.
- Surveyed candidates: Tesseract 5 via Tesseract4Android 4.9.0 is the only ready-made offline Myanmar recognizer; ML Kit Text Recognition v2, PaddleOCR PP-OCRv5/v6 and EasyOCR do not support Burmese recognition.
- Measured Tesseract `tessdata_fast/mya` on desktop WASM: 30.8% mean CER / 38.1% WER over nine Myanmar samples, 61.7% mean confidence, with spurious mark lines and missing combining marks; `mya+eng` reached 14.0% CER on the mixed sample and the English control was exact. `tessdata_best` could not initialize in this WASM build.
- Recorded that Android latency/memory were not measured (no device attached), that the corpus is synthetic, and that OCR support must not be claimed until a real-world corpus meets the provisional P2.7 gate.
- Added `docs/spikes/MYANMAR_OCR_FEASIBILITY.md`, ADR-0010 and `tools/ocr_bench/BENCHMARK.md`.

## 2026-12-13 — P0.7 PPTX OOXML feasibility spike
- Added a spike-only native PPTX pipeline (`java.util.zip.ZipFile` + streaming SAX) that maps slide order and EMU slide size, title/body runs and bullets, preset shapes, group transforms, pictures, chart parts and tables into Document IR v1 fixed-layout pages with source mappings. No production UI, renderer, editor, exporter or dependency was added.
- Added a reproducible raw-PresentationML corpus generator and one committed 22-part sample covering layouts/master/theme rels, notes, a hidden slide, Myanmar text, a video relationship, transition/animation, a bar chart, a table and grouped shapes; negative inputs are generated in tests.
- Reported unsupported features as typed codes (layouts/themes not applied, notes not imported, hidden slides, media clips, transitions, animations, fields, SmartArt, OLE, external images) and preserved unknown parts byte-for-byte with SHA-256.
- Added package safety limits and typed errors for non-ZIP/truncated/empty input, path traversal, absolute/backslash entry names, entry-count/size abuse, compression-ratio bombs, oversized slide counts, missing/malformed presentation or slide parts, and DTD/external entities.
- Added 17 JVM tests (91 total, 0 failures) plus an instrumented Android probe. The probe compiled but was not executed because no device/emulator was attached; no Android performance or memory claim is made.
- Rejected Apache POI/XSLF, docx4j and commercial SDKs for import; recorded the decision in ADR-0009 and findings in `docs/spikes/PPTX_FEASIBILITY.md`.
- Verified `assembleDebug`, `assembleDebugAndroidTest`, screenshot tests and `lintDebug` (0 errors, 8 warnings).

## 2026-12-13 — P0.6 DOCX OOXML feasibility spike
- Added a spike-only native DOCX pipeline (`java.util.zip.ZipFile` + streaming SAX) that maps paragraphs, runs/inline styles, style-based headings, hyperlinks, numbered paragraphs, tables with `gridSpan`/`vMerge`, inline images and section page size into Document IR v1 with source mappings. No production UI, export or dependency was added.
- Added a reproducible raw-OOXML corpus generator and two committed samples covering styles, tables, links, media, unknown parts, Myanmar/English text, content controls, footnotes, comments, OMML and vertical merges; negative inputs are generated in tests.
- Added package safety limits and typed errors for non-ZIP/truncated/empty input, path traversal, entry-count/size abuse, compression-ratio bombs and missing/malformed main parts; DTDs and external entities are disabled. Unknown/unmodeled parts are reported and preservable byte-for-byte with SHA-256.
- Added 12 JVM tests (74 total, 0 failures) for extraction, IR validation/round-trip, preservation, source immutability and safety guards; added an instrumented Android probe.
- Verified on the Redmi Note 13 5G (Android 15, API 35): basic import 103 ms cold, mixed 11 ms, generated 2,800-paragraph/147k-character DOCX 352 ms with +2.9 MB PSS; six repeated imports +1.3 MB and no OOM.
- Rejected Apache POI/poi-on-android, docx4j and java-mammoth as the production parser; recorded the decision in ADR-0008 and findings in `docs/spikes/DOCX_FEASIBILITY.md`.
- Verified `assembleDebug`, `assembleDebugAndroidTest`, screenshot tests and `lintDebug` (0 errors, 8 warnings).

## 2026-12-13 — P0.5 PDF feasibility spike
- Added a test-only instrumented PDF probe covering rendering, text, search/selection geometry, links, AES-256 passwords, malformed input, memory and repeated open/render/close cycles.
- Added a reproducible synthetic corpus generator and four committed PDF assets (text, links, image-only, encrypted); runtime generation covers multipage, large-page, image-only and corrupt inputs.
- Probed two external public PDFs (W3C dummy and arXiv 1706.03762v7) without committing them.
- On Redmi Note 13 5G (Android 15, API 35, S extension 13), rendering and text extraction passed; `getTextContents()` bounds were empty, while `searchText()`/`selectContent()` returned line geometry (56/56 lines on the arXiv page, 149 ms). Platform image APIs expose alt text only, not image bytes.
- Recorded API tiers: API 35+ full renderer (feature-flagged text), API 30-34 `PdfRendererPreV` with S extension >= 13 (compile-verified only), API 26-29 render-only. Complex text extraction raised PSS by about 16 MB; render peak about 18 MB above baseline. Bitmaps were not closed by `render` despite API docs, so the probe recycles defensively.
- Added `docs/spikes/PDF_FEASIBILITY.md` and ADR-0007. No production PDF UI or dependency was added; PDFBox-Android was desk-rejected and a maintained PDFium wrapper is deferred to P2.4.

## 2026-12-13 — P0.4 SAF document intake
- Added Storage Access Framework intake for PDF, DOCX, PPTX, PNG, JPEG, WEBP, TIFF and plain-text documents, with a MIME allowlist and no broad storage permission or persistable URI grant.
- Added magic-byte signature detection, OOXML disambiguation, plain-text heuristics and typed rejection reasons for empty, oversized, unsupported and signature-conflicting files.
- Added `SourceIntakeService` to copy each selection once into app-private storage with a 200 MiB cap, SHA-256 digest, atomic move and read-only flag.
- Added a JSON-backed source registry and SAF metadata reader; Room persistence remains deferred to P1.2.
- Added the intake Compose screen, ViewModel, test tags, English/Myanmar strings and host-side screenshot previews for empty, registered and rejected states.
- Added 30 JVM tests for signature detection, validation, storage and intake orchestration; added ADR-0006 and updated the dependency register with Coroutines 1.9.0 and Lifecycle 2.11.1.
- Verified 62 unit tests, 6 screenshot previews, `assembleDebug`, `assembleDebugAndroidTest` and `lintDebug`.
- Verified on a physical Redmi Note 13 5G (Android 15) over wireless ADB: PDF/TXT/DOCX imports, signature-mismatch rejection, read-only storage and SHA-256 integrity. MIUI blocks the Compose test host activity, so instrumented UI tests remain emulator/non-MIUI only.

## 2026-12-13 — P0.3 Document IR v1 schema and serialization
- Added the versioned, UI-independent Document IR v1 model: document, source info, settings, sections, pages, assets, metadata, revisions, common element fields and typed payloads for text, list, image, figure, shape, connector, group, table, chart, equation and annotation families.
- Added source mapping, confidence, editability, style references and `extensions` preservation fields, with assets referenced by external storage keys rather than embedded bytes.
- Added Kotlinx Serialization JSON codec, schema-version gate, migration registry and typed IR errors.
- Added a structural validator for duplicate IDs, unknown parent/asset references, payload/type mismatches, out-of-range confidence and invalid bounds/sizes.
- Added 22 JVM tests covering round-trip, unknown-field tolerance, large documents, version rejection, migration application and validation.
- Added ADR-0005 and updated the Document IR specification, dependencies register and dependency catalog (`org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0`).
- Verified `testDebugUnitTest`, `assembleDebug`, `assembleDebugAndroidTest`, `lintDebug` and screenshot tests.

## 2026-12-13 — P0.2 Material 3 Expressive design foundation
- Added complete Material 3 color-role mappings for light and dark schemes, including tonal surface containers and inverse roles.
- Added the full Material typography scale, spacing tokens and balanced/rounded/expressive shape profiles.
- Replaced the placeholder home screen with a live design-system preview for theme mode, dynamic color, shape profile, color roles, typography and shape tokens.
- Added English/Myanmar preview strings and explicit accessibility semantics.
- Added JVM token/contrast tests, instrumented Compose UI tests and host-side Compose preview screenshot tests with committed references.
- Enabled AGP test suites for screenshot testing and documented the decision in ADR-0004.
- Verified `assembleDebug`, 10 unit tests, `lintDebug`, `assembleDebugAndroidTest` and 4 screenshot tests.

## 2026-12-13 — P0.1 Android project skeleton
- Added the Gradle wrapper, version catalog and `:app` Android application module using AGP 9.5.3, Gradle 9.6.0 and Compose BOM 2026.12.00.
- Added the `com.universaldocumentstudio.app` namespace, minimal Compose entry screen, Material 3 theme scaffold, adaptive icons and English/Myanmar strings.
- Added backup/data-extraction rules, launch theme, unit test for theme mode and `.gitignore` entries for local/build output.
- Verified `assembleDebug`, `testDebugUnitTest` and `lintDebug`.

## 2026-12-13 — Real-world extraction requirements and workflow
- Added specifications for adaptive image preprocessing, document quality assessment, OCR/handwriting, layout analysis, table/figure extraction, confidence/uncertainty, human correction and extraction benchmarking.
- Updated architecture with capability-based extraction engine contracts and a non-destructive, provenance-tracked pipeline.
- Updated product brief, roadmap (P0.11-P0.15, P2.9-P2.16), dependency register and agent rules.
- Added mandatory Git/GitHub workflow to `AGENTS.md` and `docs/specs/AGENTIC_WORKFLOW.md`.
- Added ADR-0003 for real-world extraction architecture and ADR-0002 for the P0.1 toolchain baseline.

## 2026-12-13 — Workspace baseline
- Captured product decisions and technical direction.
- Added agent workflow and scope-control rules.
- Added architecture, roadmap, feature specifications and acceptance criteria.
