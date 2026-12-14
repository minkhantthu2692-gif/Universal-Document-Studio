# Project Status

- Overall status: Phase 1 complete; P2.1 next
- Current phase: Phase 2 - extraction (not started)
- Current task: None active (P1.5 complete)
- Last updated: 2026-12-14

## Completed
- [x] Product decisions captured
- [x] Agentic workflow and Git/GitHub rules defined
- [x] Initial architecture and module boundaries documented
- [x] Real-world extraction specifications added (preprocessing, quality, OCR/handwriting, layout, tables/figures, confidence, human correction, benchmarking)
- [x] Feature specifications outlined
- [x] GitHub repository initialized locally and `origin` configured
- [x] Android repository initialized with compiling app (P0.1)
- [x] Material 3 Expressive design tokens and theme preview shell (P0.2)
- [x] Universal Document IR v1 schema approved (P0.3)
- [x] Storage Access Framework document intake (P0.4)
- [x] PDF renderer/parser feasibility spike (P0.5)
- [x] DOCX OOXML parsing compatibility spike (P0.6)
- [x] PPTX OOXML parsing compatibility spike (P0.7)
- [x] Myanmar OCR model feasibility benchmark (P0.8)
- [x] Rich text editing and Unicode/IME spike (P0.9)
- [x] Dependency compatibility prototype completed (P0.10 audit)
- [x] Image quality and adaptive preprocessing feasibility spike (P0.11)
- [x] Layout analysis, table and math engine feasibility spike (P0.12)
- [x] Handwriting recognition feasibility spike (P0.13)
- [x] Confidence/uncertainty and human-correction UX prototype (P0.14)
- [x] Extraction benchmark corpus and harness design (P0.15)
- [x] Navigation shell and dashboard (P1.1)
- [x] Local project repository and Room schema (P1.2)
- [x] Project management (P1.3)
- [x] Background job framework and progress state (P1.4)
- [x] App settings foundation (P1.5)

## P0.1 verification
- `:app:assembleDebug` passed (AGP 9.5.3, Gradle 9.6.0, JDK 25 runtime, JVM target 17).
- APK verified: package `com.universaldocumentstudio.app`, version 0.1.0, minSdk 26, targetSdk 37, launchable `MainActivity`.
- Toolchain baseline recorded in `docs/DECISIONS/ADR-0002-toolchain-baseline.md`.

## P0.2 verification
- Added tokenized color roles, full Material typography scale, spacing tokens and balanced/rounded/expressive shape profiles.
- Added a live preview shell for system/light/dark modes, dynamic color, shape profiles, color roles, typography and shape tokens. Preview state is intentionally temporary and labeled as unsaved.
- `:app:testDebugUnitTest` passed: 10 tests, 0 failures, including contrast checks (4.5:1 text, 3:1 outline) and token ordering.
- `:app:assembleDebug` and `:app:assembleDebugAndroidTest` passed.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 4 host-side previews (light, dark, expressive shapes, 1.3x large text); references committed under `app/src/screenshotTestDefaultDebug/reference/`.
- `:app:lintDebug` passed: 0 errors, 4 warnings (newer Gradle/Kotlin/screenshot-engine versions available; adaptive-icon `-v26` folder required by AAPT).
- Design-system decisions recorded in `docs/DECISIONS/ADR-0004-design-system-foundation.md`.

## P0.3 verification
- Added `com.universaldocumentstudio.app.domain.ir` with no Compose or Android UI imports: `DocumentIr`, source/settings/metadata/revision types, sections, pages, assets and element payload families.
- Added common element fields (`id`, `type`, `parentId`, `order`, `layoutMode`, `bounds`, `style`, `sourceMapping`, `confidence`, `editability`, `extensions`), source coordinates/units, raw OCR text, style extensions and external asset references.
- Added `DocumentIrJson`, `DocumentIrCodec`, schema-version gating, `SchemaMigration`/`IrMigrator` and typed errors for missing/newer versions and missing migrations.
- Added `DocumentIrValidator` for duplicate IDs, unknown parent/asset references, payload/type mismatches, invalid confidence and invalid bounds/page sizes.
- `:app:testDebugUnitTest` passed: 32 tests, 0 failures (22 new IR tests).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 6 warnings (version-update notices plus the existing adaptive-icon `-v26` folder).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 4 previews unchanged.
- Documentation: `docs/specs/DOCUMENT_IR.md`, `docs/DECISIONS/ADR-0005-document-ir-v1.md`, `docs/DEPENDENCIES.md` and `gradle/libs.versions.toml`.

## P0.4 verification
- Added SAF intake in `com.universaldocumentstudio.app.domain.intake`, `data.intake` and `ui.intake`: `SourceFormat`, `IntakePolicy`/`IntakeSource`/`IntakeResult`, `FileSignatureDetector`, `SourceValidator`, `SourceIntakeService`, `SafSourceReader`, `LocalSourceStore`, `FileIntakeViewModel` and `FileIntakeScreen`.
- Accepts PDF, DOCX, PPTX, PNG, JPEG, WEBP, TIFF and plain text; rejects empty, oversized (>200 MiB), unsupported and signature-conflicting selections with typed reasons.
- Copies each selection once into `filesDir/sources/<id>/original.<ext>` with a hard byte limit, SHA-256 digest, atomic move and read-only flag; metadata persists in `sources/index.json`.
- Root screen now opens the intake flow; English and provisional Myanmar strings, semantic labels and test tags added.
- `:app:testDebugUnitTest` passed: 62 tests, 0 failures (30 new intake tests).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 6 previews (4 unchanged design previews plus empty/registered/rejected intake previews); references committed.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 8 warnings (version-update notices plus the existing adaptive-icon `-v26` folder).
- Physical-device verification on a Redmi Note 13 5G (Android 15) over wireless ADB: installed and launched; imported real PDF, TXT and DOCX selections; rejected a ZIP payload declared as PDF; confirmed the registry entries, read-only `0400` original file, and that the stored SHA-256 matches the source byte-for-byte.
- Documentation: `docs/DECISIONS/ADR-0006-saf-document-intake.md` and `docs/DEPENDENCIES.md`.

## P0.5 verification
- Added a test-only instrumented feasibility probe at `app/src/androidTest/java/com/universaldocumentstudio/app/spike/pdf/PdfFeasibilityProbeTest.kt`; no production PDF UI or parser was added.
- Added a reproducible synthetic corpus generator (`tools/pdf_spike/generate_corpus.py`) and four committed PDF assets: two-page text, links, image-only and AES-256 encrypted. The probe also generates text, 40-page, image-only, large-page and corrupt PDFs at runtime.
- Probed two external public PDFs without committing them: W3C dummy (1 page) and arXiv 1706.03762v7 (15 pages, 2.2 MB).
- On the Redmi Note 13 5G (Android 15, API 35, S extension 13), the probe passed: page count/size, text extraction, search, line selection, links, rendering, AES-256 password handling and graceful rejection of empty/random/truncated PDFs.
- `getTextContents()` returned text but empty bounds on every sample; `searchText()`/`selectContent()` returned valid line bounds (56/56 lines on the arXiv first page, 149 ms). Image APIs expose alt text only, not image bytes or embedded fonts.
- Rendering was fast: 0-6 ms for a 595x842 page and 20 ms for a 2000x3000 page at 1080x1620. Complex text extraction raised PSS by about 16 MB; render peak was about 18 MB above baseline and stayed about 13 MB above baseline after close. Six open/render/close cycles stayed around 123-124 MB with no OOM.
- API tiers recorded: API 35+ full rewritten renderer (feature-flagged text), API 30-34 `PdfRendererPreV` with S extension >= 13 (compile-verified only), API 26-29 legacy render-only. API 26-29 must degrade explicitly or use OCR/another parser.
- Documentation: `docs/spikes/PDF_FEASIBILITY.md`, `docs/DECISIONS/ADR-0007-pdf-platform-renderer.md` and `docs/DEPENDENCIES.md`.
- No new production dependency was added. PDFBox-Android was desk-rejected (last release 2023, vulnerable transitive BouncyCastle); a maintained PDFium wrapper is deferred to P2.4 if original assets/fonts are required.

## P0.6 verification
- Added a spike-only, Compose-free DOCX pipeline in `com.universaldocumentstudio.app.spike.docx`: package reader (`java.util.zip.ZipFile`), SAX document/styles/core-properties parsers and a Document IR v1 mapper. No production DOCX UI, export or dependency was added.
- Added a deterministic raw-OOXML corpus generator (`tools/docx_spike/generate_corpus.py`) and two committed samples (basic paragraphs/styles/heading/link/list/table/PNG/unknown parts; mixed Myanmar-English/footnote/comment/OMML/content-control/vertical-merge/landscape). Negative cases are generated in tests.
- Mapping: heading styles via `styles.xml`, runs with bold/italic/underline/font/size/colour, hyperlinks, numbered paragraphs, tables with `gridSpan` and recorded `vMerge`, inline images as external assets (MIME, size, SHA-256, PNG dimensions), page size in points and core metadata. Every element carries a source mapping.
- Unknown/unmodeled parts are reported and can be preserved byte-for-byte with SHA-256; unsupported structures are reported as typed codes. Safety limits reject path traversal, entry-count/size abuse, compression-ratio bombs and missing/malformed main parts; DTDs and external entities are disabled.
- `:app:testDebugUnitTest` passed: 74 tests, 0 failures (12 new DOCX tests). IR validator reported 0 issues and the basic IR round-tripped through the JSON codec.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:testDebugScreenshotTestDefaultTestSuite` and `:app:lintDebug` passed; lint reports 0 errors, 8 warnings (version-update notices plus the adaptive-icon `-v26` folder).
- Instrumented `DocxFeasibilityProbeTest` passed on the Redmi Note 13 5G (Android 15, API 35): basic 4.4 KB DOCX imported in 103 ms cold, mixed sample in 11 ms; generated 2,800-paragraph/147k-character DOCX imported in 352 ms with PSS 110.5 MB -> 113.5 MB; six repeated imports grew PSS 114.6 MB -> 115.8 MB with no OOM.
- Library evaluation: Apache POI/poi-on-android rejected (StAX/java.awt workarounds, shaded jar, large transitive surface), docx4j rejected (stale Android support, JAXB weight), java-mammoth 1.13.0 rejected as primary (HTML intermediate, lost unknown parts/mappings, past traversal CVE). No dependency added.
- Android instrumentation APK installation required manual `adb install` because MIUI intermittently rejects Gradle's streamed install with `INSTALL_FAILED_USER_RESTRICTED`.
- Documentation: `docs/spikes/DOCX_FEASIBILITY.md` and `docs/DECISIONS/ADR-0008-docx-native-ooxml-parsing.md`.

## P0.7 verification
- Added a spike-only, Compose-free PPTX pipeline in `com.universaldocumentstudio.app.spike.pptx`: native package reader (`java.util.zip.ZipFile`), SAX presentation/slide/chart parser and a Document IR v1 mapper. No production PPTX UI, renderer, editor, exporter or dependency was added.
- Added a deterministic raw-PresentationML corpus generator (`tools/pptx_spike/generate_corpus.py`) and one committed 10,244 B/22-part sample covering slide order and 16:9 size, master/layout/theme rels, title/body text, bullets, filled shape, picture, grouped shapes, bar chart, table, notes, hidden slide, media clip, transition/animation and `customXml`. Negative cases are generated in tests.
- Mapping: slides become fixed-layout pages with `ppt/slides/slideN.xml` source mappings; title placeholders become headings; runs keep bold/italic/underline/size/colour; preset shapes keep geometry, fill and stroke; group child coordinates are transformed into slide coordinates; pictures become external assets (MIME, size, SHA-256, PNG dimensions); chart parts map kind/title/categories/series/values; tables map rows/cells.
- Unsupported features are reported as typed codes (`SLIDE_LAYOUT_NOT_APPLIED`, `THEME_NOT_APPLIED`, `NOTES_SLIDE_NOT_IMPORTED`, `HIDDEN_SLIDE`, `MEDIA_CLIP`, `SLIDE_TRANSITION`, `ANIMATION`, `SLIDE_FIELD`, `SMARTART`, `OLE_EMBEDDED`, `EXTERNAL_IMAGE`). Unknown parts (layouts, masters, themes, notes, custom XML) are reported and preservable byte-for-byte with SHA-256.
- Package safety: 4,096 entries, 64 MiB per entry, 256 MiB total, 200:1 compression ratio above 1 MiB, 32M text characters and 2,000 slides; entry-name traversal/absolute/backslash checks; DTDs and external entities disabled.
- `:app:testDebugUnitTest` passed: 91 tests, 0 failures (17 new PPTX tests: 7 extraction/preservation, 10 safety guards). IR validator reported 0 issues and the document round-tripped through the JSON codec.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:testDebugScreenshotTestDefaultTestSuite` and `:app:lintDebug` passed; lint reports 0 errors, 8 warnings (version-update notices plus the adaptive-icon `-v26` folder).
- `PptxFeasibilityProbeTest` (corpus assertions, 80-slide/1,600-text-element generated deck, six repeated imports with PSS sampling) compiled but was **not executed**: no Android device/emulator was attached and the previous wireless endpoint was offline. No Android performance or memory claim is made for PPTX.
- Library evaluation: Apache POI/XSLF and docx4j rejected for the same Android StAX/`java.awt`/XMLBeans/JAXB reasons recorded for DOCX; commercial SDKs rejected for licensing and IR control. No dependency added.
- Documentation: `docs/spikes/PPTX_FEASIBILITY.md` and `docs/DECISIONS/ADR-0009-pptx-native-ooxml-parsing.md`.

## P0.8 verification
- Added a reproducible synthetic Myanmar OCR corpus and harness under `tools/ocr_bench/` (not shipped in the APK): `generate_corpus.py` renders with headless Chrome/Noto Sans Myanmar (HarfBuzz shaping), `benchmark_tesseract.js` runs Tesseract LSTM via tesseract.js, and `score_results.py` computes NFC CER/WER. No production OCR code, UI or dependency was added.
- Corpus: 10 committed PNGs (clean Myanmar, mixed Myanmar/English, stacked marks, English control, small text, low resolution, blur, JPEG/noise, 3° rotation, low contrast) plus `metadata.json` with ground truth. No private documents used.
- Candidate survey: Tesseract 5 + Tesseract4Android 4.9.0 (Apache-2.0, Tesseract 5.5.1, custom `tessdata`) is the only ready-made offline Myanmar recognizer found. ML Kit Text Recognition v2 supports Latin/Chinese/Devanagari/Japanese/Korean only; PaddleOCR PP-OCRv5/v6 and EasyOCR do not ship a Burmese model.
- Benchmark (desktop WASM, not Android): `tessdata_fast/mya` 4.64 MB + `eng` 4.11 MB; Myanmar `psm 3`/`psm 6` mean CER 30.8%, WER 38.1%, confidence 61.7% over 9 samples; `mya+eng` CER 14.0% on the single mixed sample; English control CER 0.0%. `psm 6` produced identical text. `tessdata_best` failed to initialize in this tesseract.js build (`DotProductSSE`), so it was not scored.
- Error analysis: spurious lines formed from detached medials/marks, missing/variant combining marks, and uncalibrated confidence. The clean render was worse than the blurred variant, showing preprocessing changes segmentation materially; no blanket preprocessing rule is adopted.
- No Android latency, memory, model download or Tesseract4Android packaging measurement is claimed; no device/emulator was attached.
- Documentation: `docs/spikes/MYANMAR_OCR_FEASIBILITY.md`, `docs/DECISIONS/ADR-0010-myanmar-ocr-candidate.md` and `tools/ocr_bench/BENCHMARK.md`.

## P0.9 verification
- Added a spike-only, Compose-free rich text layer in `com.universaldocumentstudio.app.spike.text`: Myanmar-aware cluster segmentation (medials/marks, U+1039 stacking, ZWSP/ZWNJ/ZWJ, emoji ZWJ and regional-indicator pairs), cluster-boundary snapping, script classification/runs, zero-width counting and NFC/NFD helpers; plus a plain-text document with non-overlapping bold/italic spans, cluster-safe style toggling, diff-based text replacement and a bounded undo/redo stack. No production editor, persistence or dependency was added.
- Added a debug-only Material 3 Compose rich text screen and activity (`ui.spike.richtext` / `spike.text.RichTextSpikeActivity`): `OutlinedTextField` with `KeyboardType.Text`, Bold/Italic `FilterChip`s, Undo/Redo, sample/clear actions and live code-unit, code-point, cluster, zero-width, script-run and snapped-selection measurements. It is not reachable from the release app or `MainActivity`.
- Added 32 JVM tests (123 total, 0 failures) for segmentation, snapping, script runs, normalization, span normalization/toggling/remapping and history bounds; added an instrumented Compose probe for cluster counting, snapped bold and undo/redo state.
- Measured on the host JVM: မြန်မာ is 6 code units but 3 clusters; `BreakIterator` split a Myanmar vowel sign (`0,2,4,5,6`) and a virama stack (`0,2,3`), so the app must own its segmentation rules. NFC composes U+1025 U+102E into U+1026, changing offsets by one.
- Not measured: no device or emulator was attached, so the instrumented probe compiled but did not run. Myanmar IME composition, caret/backspace behaviour, autocorrect, TalkBack, typing latency, recomposition cost and on-device rendering remain unverified.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 8 warnings. Screenshot tests were not rerun because no committed preview changed and no new reference was added.
- Documentation: `docs/spikes/RICH_TEXT_EDITING.md` and `docs/DECISIONS/ADR-0011-rich-text-editing.md`.

## P0.10 verification
- Audited the resolved build rather than the catalog: `releaseRuntimeClasspath` resolved 106 modules, `debugUnitTestRuntimeClasspath` 115 and `debugAndroidTestRuntimeClasspath` 103 through Gradle. No version conflict, forced version or dependency substitution is in use.
- Licenses measured from local POM/Gradle-module metadata and packaged artifacts: 86 runtime modules declare Apache-2.0, 5 more ship an Apache-2.0 `LICENSE.txt`, and 15 publish neither locally (small AndroidX POMs without `<licenses>`, `kotlinx-coroutines`, `org.jetbrains:annotations`, `jspecify`, and the empty Guava `listenablefuture` stub). No GPL/AGPL, proprietary or commercially restricted runtime dependency; JUnit 4.13.2 is EPL-1.0 and test-only.
- APK size baseline from fresh builds: release 9,482,192 B (9.0 MiB) unminified/unsplit with 8,592.3 KB compressed DEX, 530.6 KB `resources.arsc` and 34.8 KB native libs; debug 14,013,118 B with 13 DEX files. `apkanalyzer` attributes 9.32 MB of 11.35 MB DEX bytes to `androidx` (Compose 7.65 MB, Material 3 2.63 MB), 0.93 MB to Kotlin, 0.67 MB to kotlinx and 0.37 MB to app code.
- Update check (lint, configured repositories): Gradle 9.6.0 -> 9.9.4, Kotlin 2.2.10 -> 2.5.0, serialization 1.9.0 -> 1.13.0, coroutines 1.9.0 -> 1.11.0, screenshot engine alpha16 -> alpha17. Compose BOM 2026.12.00, Material 3 1.5.0, Activity 1.13.0, Core 1.19.1, Lifecycle 2.11.1 and AndroidX Test versions are current. All updates were deliberately deferred to dedicated tasks; P0.10 changed no version.
- Noted compatibility drift: Compose 1.13.1 selects `kotlin-stdlib` 2.2.20 while the Kotlin plugin is pinned at 2.2.10; no conflict was reported but both must be aligned on upgrade. Only one native library ships (`androidx.graphics.path`, 4 ABIs).
- Gaps recorded, not solved: no automated CVE/advisory scan or Gradle dependency verification; release build has R8/resource shrinking/per-ABI splits disabled; 15 modules lack local license metadata and need confirmation when a `NOTICES` file is generated; screenshot engine remains alpha.
- `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and 8 warnings (7 version-update notices, 1 unnecessary `-v26` resource folder). No code, test or dependency changed.
- Documentation: `docs/DEPENDENCIES.md` rewritten as the measured P0.10 audit. No ADR was needed because no decision changed.

## Documentation status
All documentation was reviewed and synchronized at P0.9 (2026-12-13); the dependency register, README, STATUS, CHANGELOG and ROADMAP were refreshed at P0.10 and P0.11, and P0.12 updated the layout/table/math specs, spike report, ADR-0013, CHANGELOG, ROADMAP and task prompts. P0.13 updated the OCR/handwriting spec, spike report, ADR-0014, CHANGELOG, ROADMAP, README, dependency register and task prompts. The post-P0.13 startup/intake feedback fix added ADR-0015 and updated the design-system spec, README, dependency register, CHANGELOG and STATUS. P0.14 added ADR-0016, the confidence/correction UX spike report, and updated the confidence and human-correction specs, README, CHANGELOG, ROADMAP and task prompts. P0.15 added ADR-0017, the extraction-benchmark design report, and updated the benchmarking spec, README, CHANGELOG, ROADMAP and task prompts; Phase 0 is now complete. P1.1 added ADR-0018 and updated the design-system spec, architecture, README, CHANGELOG, ROADMAP and task prompts. P1.2 added ADR-0019 and updated the architecture, dependency register, test strategy, README, CHANGELOG, ROADMAP and task prompts. P1.3 added ADR-0020 and updated the design-system spec, architecture, test strategy, README, CHANGELOG, ROADMAP and task prompts. P1.4 added ADR-0021 and updated the architecture, test strategy, dependency register, README, CHANGELOG, ROADMAP and task prompts. P1.5 added ADR-0022 and updated the settings spec, architecture, test strategy, dependency register, README, CHANGELOG, ROADMAP and task prompts; Phase 1 is now complete. `docs/STATUS.md` is authoritative for current state, `docs/ROADMAP.md` for ordering, and ADRs preserve historical decisions unchanged.

## Current blockers
- No Android emulator/AVD is available, so the full instrumented suite is compiled but not executed in CI locally.
- On the physical Redmi Note 13 5G, MIUI blocks the Compose test host activity launch (`androidx.activity.ComponentActivity`, "Permission Denied Activity"), so the Compose instrumented suite hangs; manual end-to-end SAF verification was used instead. Plain `AndroidJUnitRunner` tests that do not launch `createComposeRule` work on this device, as demonstrated by the P0.5 PDF probe.
- `PdfRendererPreV` for API 30-34 is compile-verified only; no API 30-34 device or emulator was available to execute it.
- The P0.7 PPTX probe is compile-verified only: no device/emulator was attached during the task. Its Android timing and memory numbers are therefore unmeasured.
- The P0.5 corpus is synthetic plus two public PDFs. Real-world scanned, low-quality, complex-layout and Myanmar PDFs still need a dedicated fidelity and performance corpus.
- The P0.6 DOCX corpus is synthetic raw OOXML plus a generated stress package. Real-world Word, Google Docs, LibreOffice, bilingual, tracked-change, header/footer and malformed DOCX files are still needed before claiming compatibility. Headers/footers, notes, comments, numbering definitions, style inheritance, vertical-merge resolution and content-control semantics are not modeled yet.
- The DOCX and PPTX spikes parse on the caller thread; P2.2/P2.3 must add cooperative cancellation, progress and WorkManager integration.
- The PPTX spike is partial: layout/master inheritance, theme colours/fonts, backgrounds, effects, freeform geometry, hyperlinks, merged-table resolution, notes content, chart workbook data and strict z-order are not modeled. The corpus is synthetic; real PowerPoint/Google Slides/LibreOffice files are still needed before claiming compatibility.
- The P0.8 Myanmar OCR benchmark is synthetic (one font, four ground-truth texts) and ran on desktop WASM, not native Android. Tesseract's 30.8% mean CER is far above a shippable threshold; real scans, multiple fonts, camera captures and handwriting still need a dedicated corpus. `tessdata_best` and Tesseract4Android native timing remain unmeasured.
- PaddleOCR/EasyOCR were not run because their published language/model sets exclude Burmese; ML Kit recognition excludes Myanmar by design.
- The screenshot test engine is experimental and emits slow-render warnings on this machine; the suite still passes.
- MIUI intermittently rejects streamed APK installs over USB/wireless ADB (`INSTALL_FAILED_USER_RESTRICTED`); retry or install manually with `adb install -r -t`.
- The P0.9 rich text spike is host-JVM verified only: no device was available, so Myanmar IME composition, caret movement, backspace over marks, TalkBack, typing latency and on-device rendering are unmeasured. P3.3 requires a device-lab check with at least two Myanmar Unicode IMEs first.
- The P0.12 layout/table/equation baseline is host-JVM verified only and its corpus is synthetic, single-font, horizontal and clean. Skew, perspective, overlapping/vertical text, ruled and nested tables, merged-cell spans, Burmese/mixed-script layout and all maths recognition remain unmeasured. No layout, table or maths model was benchmarked on Android.
- The P0.13 handwriting benchmark is desktop-only and small: 20 in-domain IAM English lines plus one Burmese sentence from 20 BHSD writers. Mixed print/handwriting, real scans, multiple styles/fonts, the full BHSD writer-disjoint test split and all Android latency, memory and model-pack cost remain unmeasured. No handwriting engine was adopted; the strongest open Myanmar candidate is non-commercial and not Android-ready.
- The app still cannot view, parse or edit an imported document. An imported-document tap only opens a metadata sheet that states this limitation; no document content is rendered or fabricated. Viewing/editing remains later roadmap work.
- The launch splash uses the light/night window background and a static icon; it does not apply dynamic color or a user-selected theme because user settings are not persisted yet.
- The new Compose instrumented intake test compiles but cannot run on the available Redmi Note 13 5G for the same MIUI reason as the existing Compose suite; the splash, card tap, sheet dismissal and Refresh were verified manually on that device.
- The P0.14 confidence/correction prototype is host-JVM and screenshot verified only: no device/emulator was attached, so on-device rendering, TalkBack, IME and the debug activity were not executed. Confidence calibration, real engine integration, persistence and versioned IR provenance remain unmeasured; sample data is synthetic.
- P0.15 is design-only: no unified benchmark harness, golden corpus, threshold value or engine was implemented or adopted. The existing spike corpora remain synthetic/small, and no accuracy, latency, memory or calibration number is added by P0.15. Implementation is P2.16.
- The P1.1 navigation shell is host-side and screenshot verified only: the instrumented shell test compiles but cannot run on the available Redmi Note 13 5G for the same MIUI Compose test-host reason, and no emulator is available. On-device rendering, TalkBack, the 600 dp rail transition and system Back behaviour remain unverified on hardware.
- The P1.2 Room work is JVM- and compile-verified only: the JVM suite uses a fake DAO, and the instrumented `ProjectDatabaseTest`/`ProjectSchemaTest` were not executed because no device or emulator was attached. Real SQLite behaviour, the in-memory database, `MigrationTestHelper` schema opening and schema JSON loading from test assets therefore remain unverified on device; no on-device latency or storage claim is made.
- The P1.2 schema is version 1 with no historical migration, so migration correctness is unexercised until the first schema change.
- The P1.3 project management UI is JVM- and screenshot-verified only: no emulator was available and MIUI blocks the Compose test host activity, so on-device dialog rendering, TalkBack traversal, focus handling, Myanmar name entry through an IME and the save/retry paths against real Room were not executed. The project list is not yet linked to imported documents, and deleting a project has no undo.
- The P1.4 job framework is JVM- and compile-verified only: no device/emulator was attached, so real WorkManager scheduling, retry backoff, cancellation, progress persistence across process death and the instrumented `WorkManagerJobRepositoryTest` were not executed. No production job handler exists yet, so every enqueued job currently ends in `NO_HANDLER`; no progress or failure text is localized until a job surface exists. The handler registry is process-wide mutable state pending dependency injection, and finished WorkManager records are eventually pruned, after which `observe` emits null.
- The P1.5 settings foundation is JVM- and compile-verified only: the real-file instrumented `DataStoreSettingsPersistenceTest` compiles but was not executed because no device/emulator was attached. No screen or theme wiring consumes the repository yet, so persisted settings have no visible effect; sound, haptics and notification preferences are inert until their features exist. The DataStore dependency costs +678,678 B and +17 modules, and the size has not been re-measured with R8/shrinking enabled.
- Library compatibility still has to be validated by later Phase 0 spikes.

## P0.11 verification
- Added `com.universaldocumentstudio.app.spike.image` (LumaImage, QualityAssessor, PreprocessingOps, PreprocessingPlanner, PreprocessingPipeline) with no Android, Compose or image-library imports; everything runs on the host JVM.
- Quality signals: contrast, relative sharpness (variance of Laplacian / luma variance), background-region noise (median RMS of mostly-white 16x16 blocks), illumination spread and uniformity, ink coverage, projection-profile skew, coarse grade and named reasons. Glare and perspective are deliberately not claimed.
- Operations: percentile stretch, illumination normalisation, 3x3 median denoise, unsharp mask, bilinear rotation, Sauvola binarization (recognition variant only). Planner is signal-gated and records reasons and parameters; it refuses unsharp on noisy input, stretch on already-high contrast and rotation beyond 8 degrees, and applies nothing on GOOD input.
- Corpus: 10 PNGs under `tools/preprocess_spike/corpus/` (clean, shadow, glare, low contrast, JPEG/noise, Gaussian blur, motion blur, 4 degree rotation, low resolution, perspective) plus metadata and ground truth; generated by headless Chrome with Noto Sans Myanmar.
- Benchmark bridge: `PreprocessingCorpusBenchmarkTest` writes `signals.csv`, `timing.csv`, grey variants and binary variants to `app/build/preprocess-spike/`.
- Desktop OCR (Tesseract.js `mya+eng`, `psm 6`, `tessdata_fast`, 20 recognitions): mean CER 20.2% -> 19.7%. Denoise helps JPEG noise (-7.2 pp), downscaling helps low resolution (-6.7 pp), illumination normalisation helps shadows (-3.4 pp); contrast stretch on already-good text and rotation correction do not help and can hurt (clean +4.3 pp, low contrast +4.3 pp, perspective +3.4 pp, blur +1.0 pp).
- `:app:testDebugUnitTest` passed: 142 tests, 0 failures (19 new image-spike tests). No Android device/emulator was attached, so no on-device runtime, memory or rendering claim is made.
- No dependency, manifest or production UI changed. Documentation: `docs/spikes/IMAGE_PREPROCESSING_FEASIBILITY.md`, `docs/DECISIONS/ADR-0012-image-quality-preprocessing.md`, updated implementation status in `docs/specs/IMAGE_PREPROCESSING.md` and `docs/specs/DOCUMENT_QUALITY.md`.

## P0.12 verification
- Added a reproducible 7-sample synthetic corpus under `tools/layout_spike/corpus/` (1000x1400 PNGs + `metadata.json`): single/two/three-column pages, a 4x5 borderless table, a 3x4 table with two merged cells, and block/mixed equation samples with LaTeX ground truth. Generated by `tools/layout_spike/generate_corpus.py` with headless Chrome + Noto Sans Myanmar; ground truth is ink-derived.
- Added a pure-Kotlin, host-JVM baseline under `com.universaldocumentstudio.app.spike.layout`: `LayoutModel`, `Binarizer` (Otsu + projections + ink bands), `LayoutAnalyzer` (body-band columns, per-column lines, column-major order), `TableStructureDetector` (whitespace-projection grid) and `EquationRegionDetector` (centred/few-line/fraction-bar prior). No Android, Compose or image-library imports; reuses `spike.image.LumaImage`.
- Measured on the host JVM (`app/build/layout-spike/metrics.csv`): multi-column region F1 1.0 with mean IoU 0.9988-1.0 and reading-order accuracy 1.0 on 1/2/3-column samples (20/42/75 lines); borderless table 4x5 exact (column/row separator recall 1.0/1.0); merged sample keeps its 3x4 grid but recovers **0/2 spans**; equation prior 4/5 crops with 1.0 precision and 0 false positives on 2 text blocks (0.8 recall). The miss is the wide-operator integral with a small off-centre fraction.
- Host-JVM timing only (two runs, JIT-sensitive): layout 4.3-23.5 ms warm (43.9-53.4 ms first call incl. JIT), table 0.55-5.3 ms, equation 1.9-36.1 ms. No device/emulator was attached, so no Android runtime, thermal or PSS measurement is claimed; the BooleanArray mask is about 1.34 MiB for 1000x1400 as a computed estimate, not a measured heap.
- `:app:testDebugUnitTest` passed: 159 tests, 0 failures (11 new layout test methods: `LayoutSpikeTest` + `LayoutCorpusBenchmarkTest`).
- Desk-researched only (not executed here): Tesseract 5/Tesseract4Android, PaddleOCR PP-Structure/PP-DocLayout, DocLayout-YOLO, Table Transformer, pix2tex and cloud maths OCR. No model size, Android memory, latency or real-data accuracy is claimed. Cloud maths OCR is rejected for the initial release.
- No dependency, manifest or production UI changed. Documentation: `docs/spikes/LAYOUT_TABLE_MATH_FEASIBILITY.md`, `docs/DECISIONS/ADR-0013-layout-table-math-feasibility.md`, and updated status in `docs/specs/LAYOUT_ANALYSIS.md` and `docs/specs/TABLE_FIGURE_EXTRACTION.md`.

## P0.13 verification
- Added a reproducible handwriting harness under `tools/handwriting_spike/` (not shipped): two pinned-corpus fetchers, Tesseract `eng`/`mya` runners, a TrOCR ONNX runner and a CER/WER scorer. No production handwriting UI, engine, model or dependency was added.
- Corpora: 20 `Teklia/IAM-line` `test` rows at revision `fbdad975` (HF card MIT; underlying IAM research terms) and Burmese sentence `NAT_01` from BHSD `Writer01`..`Writer20` at revision `7e5b96a1` (CC BY 4.0). Dataset images and transcriptions stay in git-ignored `.local/`; only provenance (sample IDs, dimensions, SHA-256) and scores are committed.
- Measured (desktop, not Android): TrOCR small handwritten q8 (MIT, revision `02bea33c`, 60.7 MB ONNX + 4.3 MB tokenizer) scored 24.9% mean CER / 23.0% median / 1 exact match on 20 in-domain IAM lines; the printed Tesseract `eng` control scored 26.3% (psm 13) and 30.3% (psm 7), and TrOCR beat it on only 12/20 lines. The printed `mya` model scored **70.9%** mean CER (psm 7; median 75.6%, 2/20 empty, mean confidence 28%) on the Burmese handwriting sentence, versus 80.6% at psm 13.
- Desk-researched only (not executed here): `ethanhan12/burmese_line_level_ocr` (PyTorch CRNN, **CC BY-NC-SA 4.0**, author-reported 21.75% CER on BHSD validation), ML Kit Digital Ink (Burmese `my` but stroke-only, not images), MyScript (commercial), Kraken/PaddleOCR/EasyOCR (no ready Myanmar handwriting model), cloud OCR (rejected for the initial release) and a future BHSD-trained TFLite/ONNX model. Mixed print/handwriting remains unmeasured.
- No Android device/emulator was attached, so no on-device latency, memory, model-pack or thermal claim is made. No app code, manifest, dependency or production UI changed.
- Documentation: `docs/spikes/HANDWRITING_RECOGNITION_FEASIBILITY.md`, `docs/DECISIONS/ADR-0014-handwriting-recognition-feasibility.md`, `tools/handwriting_spike/BENCHMARK.md`, and updated status in `docs/specs/OCR_HANDWRITING.md`, README and the dependency register.

## Post-P0.13 startup and intake feedback fix
- Investigation result: the reported "only the file picker works" behavior was not a crash or regression. `MainActivity` renders only the Phase 0 intake screen; document cards had no click handler, and Refresh reloaded the local registry without visible progress. The app was incomplete and its affordances were misleading, not broken.
- Added `androidx.core:core-splashscreen` 1.2.0, `Theme.UniversalDocumentStudio.Splash`, `installSplashScreen()` and existing `window_background`/launcher-art reuse, so API 26+ now gets a consistent launch splash before the intake screen.
- Added explicit `isRefreshing` state, a `LinearProgressIndicator`, disabled Choose/Refresh while loading and suppressed the premature empty message. Tapping a document card now opens a Material 3 details sheet with registered name, format, size, MIME type, locale-formatted import time, full SHA-256 and an explicit note that viewing/editing is not available in this build. English and Myanmar strings were added.
- `:app:testDebugUnitTest` passed (159 tests, 0 failures). `:app:testDebugScreenshotTestDefaultTestSuite` passed (8 previews; new `library` reference committed). `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:assembleRelease` passed. `:app:lintDebug` reports 0 errors and 8 pre-existing warnings. Release APK: 9,591,330 B (9.1 MiB), +109,138 B vs the P0.10 9,482,192 B baseline; runtime modules 110 (+4).
- Manual Redmi Note 13 5G (Android 15) verification: cold start showed the new splash in light and dark system modes and then the intake screen; existing imported documents were listed; tapping one showed the details sheet; Back dismissed it and stayed on Documents; Refresh completed without error. The new Compose instrumented test installs and starts but is blocked by MIUI's `Permission Denied Activity` on `androidx.activity.ComponentActivity` (result code 102), consistent with the existing suite limitation.
- Documentation: ADR-0015, `docs/specs/DESIGN_SYSTEM.md`, `docs/DEPENDENCIES.md`, README, CHANGELOG and this section.

## P0.14 verification
- Added a spike-only, Compose-free, serializable model under `com.universaldocumentstudio.app.spike.review`: `Confidence` (explicit `Unknown` versus `Reported(value, scale)` for probability, percent and unbounded logit), `ProvenanceState`, engine/model/pack/preprocessing `EngineProvenance`, per-element plus optional per-field confidence, `ReviewField`/`ReviewItem`, `CorrectionEvent`, immutable `ReviewSession`, filters and `ConfidenceAggregator`. Document IR v1 was not changed.
- Aggregation uses the worst critical value, never the mean, and becomes `Unknown` when any critical value is unknown or non-comparable; the mean is informational only. `MISSING` content must have an empty current value, so invented text cannot be attached. An item is verified only after an explicit `CONFIRMED`/`CORRECTED` decision, so uncertain content cannot be silently treated as verified.
- Added a debug-only Material 3 screen (`ui.spike.review.ConfidenceReviewSpikeScreen`, hosted by `spike.review.ConfidenceReviewSpikeActivity`) and English/Myanmar strings. It shows summary counts, low-confidence/inferred/missing-first ordering, plain-language confidence, provenance filters, original/processed placeholders, confirm, text correction, mark-as-missing and a before/after correction history. Sample data is synthetic and labelled; no document is parsed or rendered.
- `:app:testDebugUnitTest` passed: 178 tests, 0 failures (159 baseline + 19 new review tests: provenance transitions, missing/uncertain distinction, explicit unknown, scale normalization, worst-case aggregation, ordering, filters, export-readiness gating and JSON round-trip).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 8 pre-existing warnings. `:app:testDebugScreenshotTestDefaultTestSuite` passed 13 deterministic previews (4 design + 4 intake + 5 review); the five review references are committed.
- No Android device/emulator was attached, so no on-device rendering, accessibility, IME, latency or memory claim is made, and the debug activity was not executed on device. Confidence calibration, real engine integration and production persistence remain unmeasured.
- Documentation: `docs/spikes/CONFIDENCE_CORRECTION_UX.md`, `docs/DECISIONS/ADR-0016-confidence-correction-ux.md`, updated implementation status in `docs/specs/CONFIDENCE_UNCERTAINTY.md` and `docs/specs/HUMAN_CORRECTION.md`, plus README, CHANGELOG, ROADMAP and task prompts. No dependency was added.

## P0.15 verification
- Design-only task completed: `docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md` and ADR-0017 define one reproducible benchmark that generalizes P0.8 (printed Myanmar OCR), P0.11 (adaptive preprocessing), P0.12 (layout/table/equation) and P0.13 (handwriting). No engine, model, library, dependency, corpus, harness or production UI was added or adopted.
- Corpus design: nine tracks (`digital_text`, `printed_ocr`, `preprocessing`, `layout`, `table`, `math`, `handwriting`, `figure_chart`, `malformed`), script/degradation/layout/style/difficulty/expectation labels, a schema-versioned `manifest.json` with provenance/license/SHA-256/ground-truth fields, committed small synthetic smoke fixtures, deterministic generators, and pinned licensed/consented external corpora fetched into git-ignored `.local/`. Private documents are excluded by rule.
- Harness design: a runner contract `(sample, config) -> RunResult` for transcript/regions/tables/math/confidence/timing/failures; host adapters and a plain `AndroidJUnitRunner` device probe; full config capture (commit, model/pack hashes, preprocessing, device/API/ABI/RAM, seeds); NFC-normalised, byte-stable output; per-area metrics (CER/WER, layout P/R/IoU and reading order, table cell/structure/text with merged/borderless splits, math exact/normalized/symbol, handwriting by style/script, confidence reliability/ECE/Brier/coverage, latency/PSS/model-size/cancellation, robustness); no single headline score; `smoke`/`full`/`device`/`verify`/`record` modes; a required report template.
- Thresholds are defined as a `proposed`/`ratified` lifecycle with minimum sample counts and a CI rule; P0.15 ratifies no absolute accuracy value and makes no new accuracy, latency, memory or calibration claim.
- No code or build configuration changed: `:app:testDebugUnitTest` re-confirmed 178 tests, 0 failures; `:app:lintDebug` reports 0 errors and 8 pre-existing warnings. No device/emulator was attached.
- Documentation: ADR-0017, `docs/spikes/EXTRACTION_BENCHMARK_DESIGN.md`, updated implementation status in `docs/specs/EXTRACTION_BENCHMARKING.md`, plus README, CHANGELOG, ROADMAP and task prompts. Phase 0 is complete.

## P1.1 verification
- Added a production navigation shell in `com.universaldocumentstudio.app.ui.navigation`: `StudioDestination` (Home and Documents only), immutable `StudioNavigationState` with a saveable `Saver`, and `StudioNavigationShell`. Compact widths use a Material 3 `NavigationBar`; widths at or above 600 dp use a `NavigationRail`. The shell owns the single `Scaffold` and top app bar, so screens do not nest scaffolds.
- Added the Home dashboard (`ui.dashboard.DashboardScreen`): app identity, an import call to action, a local-first privacy card and an explicit note that viewing/editing are unavailable. It shows no fabricated counts and no entries for later roadmap phases.
- Refactored `FileIntakeScreen` into content-only composition so the shell owns window insets; SAF picking, signature validation, refresh progress and the metadata bottom sheet are unchanged.
- Selection survives configuration changes via `rememberSaveable`; system Back from Documents returns to Home, and Back on Home uses the platform default. Selected destination semantics, app-bar titles and nav-item test tags are provided for accessibility and tests.
- Added English and Myanmar strings and two Material vector navigation icons. No dependency, Room schema, settings or placeholder destination was added.
- `:app:testDebugUnitTest` passed: 183 tests, 0 failures (178 baseline + 5 new navigation-state tests).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed 16 deterministic previews: the 13 existing previews, 3 new navigation previews (home compact, documents compact, home wide with rail), and 4 regenerated intake references after the top app bar moved into the shell.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and 8 pre-existing warnings. Release APK 9,698,298 B (9.25 MiB), +106,968 B vs the 9,591,330 B post-P0.13 baseline; no new runtime module.
- The instrumented `StudioNavigationShellTest` compiles but was not executed: no device/emulator was attached, and the known MIUI Compose test-host restriction still blocks the suite on the Redmi Note 13 5G. On-device rendering, TalkBack, the rail breakpoint and Back behaviour therefore remain unverified on hardware.
- Documentation: ADR-0018, updated `docs/specs/DESIGN_SYSTEM.md`, `docs/ARCHITECTURE.md`, README, CHANGELOG, ROADMAP and task prompts.

## P1.2 verification
- Added a domain-only project contract in `com.universaldocumentstudio.app.domain.project`: immutable `Project` (opaque id, name, created/updated timestamps), `ProjectRepository` (`observeProjects`, `observeProject`, `getProject`, `createProject`, `renameProject`, `deleteProject` over `Flow`) and `ProjectNames.normalize` with typed `InvalidProjectNameException`/`ProjectNameRejection` (trim, reject blank, maximum 120 characters). No Android or Room types cross the boundary.
- Added Room persistence in `com.universaldocumentstudio.app.data.project`: `ProjectEntity` with internal `toDomain`/`toEntity` mappers, `ProjectDao` (SQL ordering `updatedAtEpochMillis DESC, id ASC`, `ABORT` insert, rename/delete returning affected rows) and `StudioDatabase` (version 1, `exportSchema = true`, `studio.db`, no destructive fallback).
- Added `RoomProjectRepository` with an injectable `ioDispatcher`, clock and id generator; validation runs before any write, so blank/oversized names never reach SQLite. No UI observes the repository yet; the shell, dashboard and intake screen are unchanged.
- Adopted Room 2.8.5 (runtime, ktx, compiler) with KSP 2.3.15; `room-testing` is `androidTestImplementation` only. Schema export writes to `app/schemas` and the directory is exposed to `androidTest` assets via the AGP 9 `assets.directories` API (the deprecated `srcDir` call was replaced). Committed schema: `app/schemas/com.universaldocumentstudio.app.data.project.StudioDatabase/1.json`.
- Tests: 13 new JVM tests — `ProjectNamesTest` (4), `RoomProjectRepositoryTest` (8, fake DAO) and `ProjectSchemaExportTest` (1, validates the exported JSON table, columns, primary key and index). Instrumented `ProjectDatabaseTest` (in-memory CRUD/ordering) and `ProjectSchemaTest` (MigrationTestHelper opens version 1) compile; version 1 has no historical migration yet.
- `:app:testDebugUnitTest` passed: 196 tests, 0 failures, 0 errors (24 suites; 183 baseline + 13 new).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the existing 16 previews unchanged (no visual change).
- `:app:assembleDebugAndroidTest` passed and the test APK packages `assets/com.universaldocumentstudio.app.data.project.StudioDatabase/1.json`; `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed with 0 errors and 8 pre-existing warnings.
- Release APK 9,932,210 B (9.47 MiB), +233,912 B vs the 9,698,298 B P1.1 baseline; `releaseRuntimeClasspath` resolves 119 modules (+9: `room-runtime`, `room-runtime-android`, `room-common`, `room-common-jvm`, `room-ktx`, `sqlite`, `sqlite-android`, `sqlite-framework`, `sqlite-framework-android`).
- Documentation: ADR-0019, `docs/DEPENDENCIES.md`, `docs/ARCHITECTURE.md`, `docs/TESTING/TEST_STRATEGY.md`, README, CHANGELOG, ROADMAP and task prompts.

## P1.3 verification
- Added `ui.projects`: immutable `ProjectsUiState`/`ProjectDialog`, grouped `ProjectsActions`, `ProjectsSection` (list, empty, loading, load-error/retry states with create/rename/delete) and `ProjectsViewModel`. Dialogs are Material 3 `AlertDialog`s with an `OutlinedTextField`; delete requires confirmation that names the project; rename/delete buttons carry per-project `contentDescription`.
- State and validation are testable without a device: the ViewModel depends only on `ProjectRepository`, pre-validates names through `ProjectNames.normalize`, keeps the dialog open on validation or write failure, blocks dismissal while saving, and re-subscribes on retry.
- Wired the section into the Home dashboard via `DashboardRoute`; `StudioDestination` still has only Home and Documents. `StudioDatabase.getInstance` now provides the process-wide Room instance used by the ViewModel factory; tests keep using in-memory databases.
- Added English and provisional Myanmar strings for every new label, empty state, error and dialog action. The section states that documents can be added to a project in a later build and shows no fabricated counts.
- `:app:testDebugUnitTest` passed: 206 tests, 0 failures, 0 errors across 25 suites (196 baseline + 10 `ProjectsViewModelTest` cases).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed 18 previews: 16 unchanged plus `projects empty` and `projects list`; both new references were reviewed and the Myanmar project name renders correctly on the host.
- `:app:assembleDebugAndroidTest`, `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and the 8 pre-existing warnings. A new `PluralsCandidate` warning was fixed by rewording the name-length string instead of suppressing it.
- Release APK 9,977,658 B (9.51 MiB), +45,448 B vs the 9,932,210 B P1.2 baseline; `releaseRuntimeClasspath` still resolves 119 modules (no new dependency).
- Documentation: ADR-0020, `docs/specs/DESIGN_SYSTEM.md`, `docs/ARCHITECTURE.md`, `docs/TESTING/TEST_STRATEGY.md`, README, CHANGELOG, ROADMAP and task prompts.

## P1.4 verification
- Added a domain-only job contract in `com.universaldocumentstudio.app.domain.job`: opaque `JobId`, validated `JobSpec` (handler type, small string input, attempt budget, per-attempt timeout), sealed `JobState` (`Queued`, `Running(progress)`, `Succeeded`, `Failed(reason, message)`, `Cancelled`), bounded `JobProgress`, sealed `JobFailureReason` with stable wire codes (`RETRYABLE`, `PERMANENT`, `TIMEOUT`, `NO_HANDLER`, `RETRY_EXHAUSTED`, `UNKNOWN`), `JobResult`, `JobHandler`/`JobExecutionContext` and the `JobRepository` (`enqueue`, `observe`, `cancel`, `observeAll`) contract. No Android or WorkManager type crosses the boundary.
- Added WorkManager 2.12.0 persistence in `com.universaldocumentstudio.app.data.job`: `WorkManagerJobRepository` enqueues one tagged `OneTimeWorkRequest` per job, observes through `getWorkInfosByTagFlow`, cancels by tag on an injectable IO dispatcher, and maps through the pure `JobStateMapper`. `JobWorker` resolves a registered handler, runs it under `withTimeout`, forwards `setProgress` (persisted by WorkManager), retries only while the attempt budget remains, and returns typed failures without logging input or document content. `JobHandlers` is a thread-safe process-wide registry; no production handler is registered, so jobs fail explicitly with `NO_HANDLER`.
- `observe` returns `Flow<JobState?>`: null means no persisted record (never enqueued or pruned), which is distinct from a job failure. Job input is capped at 32 entries/3,000 characters and must contain identifiers or settings, not document content.
- Added 21 JVM tests: `JobStateMapperTest` (6), `JobProgressMapperTest` (5), `JobFailureReasonMapperTest` (2) and `WorkRequestValidationTest` (8). The instrumented `WorkManagerJobRepositoryTest` covers handler success, missing handler, permanent failure and an exhausted retry budget but compiles only.
- No UI, string, parsing, OCR, AI, export or settings code was added; no user-visible surface consumes jobs yet.
- `:app:testDebugUnitTest` passed: 227 tests, 0 failures, 0 errors across 29 suites (206 baseline + 21 new).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with all 18 existing previews unchanged.
- `:app:assembleDebugAndroidTest`, `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and the 8 pre-existing warnings (no new warning).
- Release APK 10,225,459 B (9.75 MiB), +247,801 B vs the 9,977,658 B P1.3 baseline; `releaseRuntimeClasspath` resolves 126 modules (+7: `work-runtime`, `work-runtime-ktx`, `concurrent-futures-ktx` 1.1.0, `lifecycle-livedata` 2.11.1, `lifecycle-livedata-core-ktx` 2.11.1, `lifecycle-service` 2.11.1, `tracing-ktx` 1.2.0). The merged release manifest contains WorkManager's `androidx.startup.InitializationProvider`.
- Documentation: ADR-0021, `docs/ARCHITECTURE.md`, `docs/TESTING/TEST_STRATEGY.md`, `docs/DEPENDENCIES.md`, README, CHANGELOG, ROADMAP and task prompts.

## P1.5 verification
- Added `domain.settings`: immutable serializable `AppSettings` with typed `ThemePreference`, `ShapePreference` and `MotionPreference` enums, dynamic color, sound-effects, haptics and notification flags, and defaults matching current app behaviour (system theme, dynamic color on, balanced shapes, system motion, sound off, haptics on, notifications off). Added the `SettingsRepository` contract (`settings` Flow, atomic `update(transform)`, `reset`) with no Android, DataStore or JSON types.
- Added `data.settings`: a versioned JSON envelope (`SettingsCodec`, version 1) with unknown-field tolerance and defaults for malformed JSON, unknown enum values and unsupported versions; `DataStoreSettingsRepository` uses Preferences DataStore 1.3.0 with a corruption replacement handler, IO-dispatched atomic writes, distinct Flow emissions and a process-wide `settings` store via `create(context)`.
- No settings screen, theme wiring, strings or placeholder UI were added. The active theme still uses hard-coded defaults; sound, haptics and notification preferences are persisted ahead of the features that will honour them. Custom/pure-color palettes and the remaining SETTINGS.md sections remain future work.
- `:app:testDebugUnitTest` passed: 241 tests, 0 failures, 0 errors across 32 suites (227 baseline + 14 new: 2 `AppSettingsTest`, 6 `SettingsCodecTest`, 6 `DataStoreSettingsRepositoryTest` with an in-memory DataStore).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with all 18 previews unchanged.
- `:app:assembleDebugAndroidTest`, `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and the 8 pre-existing warnings (no new warning).
- Release APK 10,904,137 B (10.40 MiB), +678,678 B vs the 10,225,459 B P1.4 baseline; `releaseRuntimeClasspath` resolves 143 modules (+17: DataStore 1.3.0 artifacts, `okio`/`okio-jvm` 3.17.0, `atomicfu`/`atomicfu-jvm` 0.28.0, and tracing upgraded to 2.0.1). No new native library.
- Documentation: ADR-0022, `docs/specs/SETTINGS.md`, `docs/ARCHITECTURE.md`, `docs/TESTING/TEST_STRATEGY.md`, `docs/DEPENDENCIES.md`, README, CHANGELOG, ROADMAP and task prompts.

## Next recommended task
P2.1: PDF text and geometry extraction. Build only the production PDF extraction contract and platform implementation behind a replaceable engine, with page/text/geometry source mapping, typed unsupported cases and tests; do not add OCR, editing, export or AI.
