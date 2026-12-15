# Technical Architecture

## Implementation status (P2.9)
- Implemented: theme/design tokens (`ui.theme`), Document IR v1 (`domain.ir`), SAF intake with an immutable local source store (`domain.intake`, `data.intake`, `ui.intake`), the production navigation shell with a Home dashboard and Documents intake destination (`ui.navigation`, `ui.dashboard`), the local project repository with Room persistence (`domain.project`, `data.project`), project management on the Home dashboard (`ui.projects`), the deferrable-job framework with WorkManager (`domain.job`, `data.job`), the persisted settings foundation with Preferences DataStore (`domain.settings`, `data.settings`), the Compose-free PDF text extraction contract/platform adapter (`domain.pdf`, `data.pdf`), the Compose-free DOCX import contract/native extractor (`domain.docx`, `data.docx`), the Compose-free PPTX import contract/native extractor (`domain.pptx`, `data.pptx`), the Compose-free embedded-image contract/native writer (`domain.image`, `data.image`), the Compose-free OCR language-pack contract/local manager (`domain.ocr`, `data.ocr`) the Compose-free English/Myanmar printed-OCR contract/coordinator (`domain.ocr` `PrintedOcrRecognizer`) with a Tesseract adapter that supports mixed-script companion packs and a pure text-quality classifier (`data.ocr.tesseract`, `domain.ocr.OcrTextQuality`), the Compose-free layout/table contracts with projection engines (`domain.layout`, `data.layout` `ProjectionLayoutAnalysisEngine`/`ProjectionTableStructureEngine`, `AndroidBitmapLayoutImageDecoder`), and the Compose-free quality/preprocessing contracts with a signal assessor, adaptive planner and non-destructive luma/binary variant pipeline (`domain.preprocess`, `data.preprocess` `SignalDocumentQualityEngine`, `SignalPreprocessingPlanner`, `LumaPreprocessingEngine`, `AndroidBitmapPreprocessImageDecoder`).
- Spike-only, not production: PDF platform probe (`androidTest/spike/pdf`), the P0.6 DOCX spike (`spike.docx`), the P0.7 PPTX spike (`spike.pptx`), the P0.8 Myanmar OCR benchmark harness (`tools/ocr_bench`) and the rich text prototype (`spike.text`, `ui.spike.richtext`, debug-only activity). Parser and editor engines are hardened behind bounded domain contracts incrementally in Phase 2; printed Myanmar OCR now goes through the production contract, while handwriting, full region/reading-order analysis, span-aware tables, maths and confidence review remain later tasks.
- Not implemented: document-to-project linking, file management actions, editor, exporters, full layout/region classification, span-aware table recognition, maths/handwriting recognition, AI/BYOK, the settings screen and theme apply flow, job UI/handlers and backup. P2.8 and P2.9 expose layout/table and quality/preprocessing contracts but no UI or OCR/layout pipeline consumes them yet; preprocessing variants are not yet persisted or queued. Settings are persisted but not yet honoured by the theme or any feature.
- The rich text spike keeps text/style state in an app-owned, Compose-free model and projects it into Compose; that boundary is recorded in ADR-0011.
- Persistence boundary: `domain.project.ProjectRepository` exposes only immutable domain types over `Flow`; Room (`StudioDatabase`, `ProjectDao`, `ProjectEntity`) stays inside `data.project` and its schema is exported to `app/schemas` with no destructive fallback (ADR-0019). `ui.projects.ProjectsViewModel` consumes the interface only and is built from a process-wide `StudioDatabase.getInstance`; dialog, validation and save state are immutable UI state (ADR-0020).
- Job boundary: `domain.job.JobRepository` exposes `enqueue`, `observe`, `cancel` and `observeAll` over domain types; WorkManager (`JobWorker`, `WorkManagerJobRepository`, `JobStateMapper`) stays inside `data.job`. WorkManager's own database is the durable job store, so progress and typed failure reasons survive process death without a second Room table (ADR-0021). Handlers implement `JobHandler` and register by stable type key; no production handler exists yet, so an enqueued job reports `NO_HANDLER`.
- Settings boundary: `domain.settings.SettingsRepository` exposes an immutable `AppSettings` Flow with atomic `update`/`reset`; DataStore (`DataStoreSettingsRepository`, `SettingsCodec`) stays inside `data.settings`. Settings are a versioned JSON envelope in Preferences DataStore (schema version 1) with defaults for missing, malformed or unsupported data; they are persisted but not yet applied to the theme (ADR-0022).

## Architecture style
Modular Clean Architecture + unidirectional data flow + processing pipelines + adapter-based engines.

## Layers
- Presentation: Compose screens, navigation, Material 3 Expressive design system, ViewModels.
- Domain: use cases, entities, repository interfaces, engine/provider contracts.
- Data: Room/local repositories, file metadata, settings, encrypted key vault.
- Engines: format parsers, OCR, layout analysis, reconstruction, renderer, editor primitives, exporters.
- Infrastructure: Android SAF, WorkManager, Keystore, networking, cache, logging/redaction.

## Key boundaries
- UI never parses files directly.
- Parser engines never depend on Compose.
- Document IR is independent of PDF/DOCX/PPTX.
- PDF preview/extraction uses a Compose-free platform capability facade; API 26-29 is render-only and must report text extraction as unavailable rather than returning empty content (ADR-0007).
- `domain.pdf.PdfTextExtractor` exposes only Java/Kotlin domain values and typed outcomes. `data.pdf.PlatformPdfTextExtractor` uses API 35+ `PdfRenderer`, API 30-34 `PdfRendererPreV` only with S SDK extension 13+, and typed unsupported results on render-only tiers. It extracts page text and selection-derived line bounds with page/line caps, reports capped results, and opens one page at a time (ADR-0023).
- `domain.docx.DocxImportEngine` exposes typed outcomes and progress without Compose or Android framework types. `data.docx.NativeDocxImportEngine` performs bounded `ZipFile`/SAX work on IO, maps paragraphs, run styles, tables and inline images to Document IR source mappings, preserves unknown parts byte-for-byte, and propagates cancellation. ZIP metadata and actual decompression, XML text, source size and embedded-image bytes/dimensions/pixels are capped; DTD/external entity resolution is blocked. Numbering remains reported unsupported, and anchored/table-cell images are reported rather than reconstructed (ADR-0024, ADR-0026).
- `domain.pptx.PptxImportEngine` mirrors that contract for PPTX. `data.pptx.NativePptxImportEngine` maps slide order/size, title/body text, preset shapes, connectors, non-media pictures and group transforms into fixed-layout pages on IO, with element/paragraph/run source references, typed unsupported codes for charts/tables/notes/layouts/themes/media/motion, and byte-for-byte unknown-part preservation. It uses a PPTX-specific hardened package layer; the shared OOXML layer recommended by ADR-0009 is deferred, and layout/theme resolution, chart data and table cells remain later work (ADR-0025, ADR-0026).
- `domain.image.EmbeddedImageExtractor` is the replaceable, Compose-free image-writing boundary. `data.image.NativeEmbeddedImageExtractor` streams bytes to a temporary file while hashing, reads only a bounded header for PNG/JPEG/GIF/BMP/WebP metadata, accepts TIFF/declared types without dimensions, enforces byte/dimension/pixel limits, writes a collision-safe external file without overwriting, and reuses only byte-identical existing files. Format engines own placement bounds, source mappings, provenance and per-import total-byte accounting (ADR-0026).
- `domain.ocr.OcrLanguagePackRepository` is the replaceable, Compose-free language-pack boundary. `data.ocr.LocalOcrLanguagePackRepository` keeps pack payloads and an atomically written versioned index in app-private storage, re-verifies app compatibility, byte size and SHA-256 of a caller-supplied local file before committing, installs through an atomic payload move plus index commit, reuses identical payloads, validates ids/paths, blocks removal while a caller-supplied dependency checker reports dependent projects, and reports offline availability/integrity through `verify`. A future downloader stages bytes and uses the same verified install path; the printed-OCR engines consume it but no download or UI is wired yet (ADR-0027).
- `domain.ocr.PrintedOcrRecognizer`/`PrintedOcrEngine` is the replaceable, Compose-free printed-OCR boundary. `LocalPrintedOcrRecognizer` checks file bounds, re-verifies the primary and companion packs, resolves payloads through `payloadFile`, runs the engine on an IO dispatcher and enforces the output cap; `data.ocr.tesseract.TesseractPrintedOcrEngine` stages only verified traineddata into an app-private cache keyed by all involved packs, maps `en`/`eng`→`eng` and `my`/`mya`→`mya`, initializes Tesseract with a combined specification such as `mya+eng`, bounds dimensions/pixels/region, and returns text, boxes, percent confidence plus companion provenance or typed unsupported/failure outcomes. `domain.ocr.OcrTextQuality` classifies the result as recognized/low-confidence/unreadable/unknown-confidence without inventing a score. No engine state or native type crosses the domain boundary (ADR-0028, ADR-0029).
- `domain.preprocess.DocumentQualityEngine`, `PreprocessingPlanner` and `ImagePreprocessingEngine` are the replaceable boundaries for quality assessment, adaptive planning and non-destructive variant generation. `LocalDocumentQualityAssessor`/`LocalImagePreprocessor` validate files and output caps, run off the main thread and read the coroutine job state for cooperative cancellation. `SignalDocumentQualityEngine` measures contrast, relative Laplacian sharpness, background noise, illumination spread/uniformity, ink coverage and skew, emits a grade with named reasons and lists explicit unsupported signals; thresholds are provisional and calibrated only on the synthetic corpus. `SignalPreprocessingPlanner` selects the smallest signal-gated operation set with typed parameters and planned/skipped reasons. `LumaPreprocessingEngine` runs pure immutable operations (deskew, illumination normalization, median denoise, percentile stretch, unsharp mask, rolling-window Sauvola), always emits a grey variant and emits a recognition binary variant only when planned, with deterministic IDs, source/output SHA-256, parameters and provenance; unsupported orientation/boundary/dewarp/upscaling/region-specific features are explicit and no calibrated confidence is fabricated (ADR-0031).
- `domain.layout.LayoutAnalysisEngine`/`TableStructureEngine` are the replaceable, Compose-free boundaries for layout and table structure. `data.layout.ProjectionLayoutAnalysisEngine` emits only `COLUMN` regions with explicit zero-based reading order, tight line bounds, typed diagnostics and an explicit unsupported-feature set; `ProjectionTableStructureEngine` requires a caller-supplied region, recovers whitespace-projection grid slots with `TableCellSpan.Unknown` and `hasInk` observations, reports merged spans/cell text as unsupported, and returns `RULED_OR_BORDERED_TABLE_UNSUPPORTED` for near-full ruling strokes. `LocalLayoutAnalyzer`/`LocalTableStructureAnalyzer` validate files and output caps and run engines off the main thread with cooperative cancellation. `AndroidBitmapLayoutImageDecoder` probes dimensions before decoding, enforces byte/dimension/pixel caps, extracts one-byte-per-pixel luma and never writes the source image. All confidence is explicit `Unknown`; no calibrated score is fabricated (ADR-0030).
- AI providers implement a common contract and are selected through a task router.
- Repository interfaces isolate local storage from future cloud storage.
- Exporters consume IR and emit format-specific outputs.
- Original source files are immutable; project working state is separate.

## Processing pipeline
1. File intake: SAF URI, MIME/type detection, size and archive safety checks.
2. Source registration: keep the original immutable; create separate project references and derived assets.
3. Quality assessment: measure resolution, blur, noise, contrast, lighting, skew and content type to choose a processing strategy.
4. Adaptive preprocessing: selectively apply orientation, boundary detection, deskew, dewarp, lighting normalization, denoising and thresholding; record every applied step and its parameters.
5. Native parse: format-native structure and embedded assets before OCR or inference.
6. Layout analysis: text regions, reading order, paragraphs, headings, tables, figures, equations, headers/footers, handwriting and annotations.
7. Recognition routing: dispatch regions to replaceable engines by capability (printed OCR, handwriting, table, math, figure/chart) and user/provider choice.
8. Normalize: convert detected and recognized content into the versioned Universal Document IR, preserving raw text, source coordinates, method and confidence.
9. Validate and classify: distinguish detected, recognized, reconstructed, inferred, uncertain and missing content; report unsupported parts.
10. Human review: surface low-confidence regions and allow text, region, table, reading-order and layout correction before final reconstruction.
11. Reconstruct: build the editable model and page/object layout accepted during review.
12. Export: format adapter, validation and fidelity report.

## Extraction and recognition subsystem
Recognition is a set of replaceable engine contracts, not a single OCR dependency. Engines are selected per region and capability from measured quality, script/language, content type, offline availability, user choice and benchmark evidence.

Required contracts:
- `DocumentQualityAssessor`: quality signals, degradation classification and recommended strategy.
- `ImagePreprocessor`: non-destructive variant generation with recorded operations and provenance.
- `LayoutAnalyzer`: regions, reading order, structural roles and confidence.
- `PrintedOcrEngine`: raw and normalized text, bounding boxes, script/language and confidence.
- `HandwritingRecognitionEngine`: handwriting regions, alternatives and confidence.
- `TableRecognitionEngine`: cell structure, merged cells, headers and borderless-table handling.
- `MathRecognitionEngine`: expressions, symbols and source representation.
- `FigureChartAnalyzer`: figure/chart regions, chart type and extracted data where supported.
- `RecognitionRouter`: capability- and constraint-based dispatch without silent provider/engine switching.

Rules:
- Original source assets and processed variants are stored separately with provenance; preprocessing never overwrites the source.
- Raw engine output, normalized output, confidence, source mapping and extraction method are retained.
- Unsupported or uncertain content is preserved or flagged; it is never silently invented.
- Burmese and mixed-script recognition require dedicated benchmarks before support is claimed.
- Engine selection must respect offline-first operation, licensing, model size, device performance and privacy. AI providers are optional and never required for core extraction.

## Layout model
- Flow layout for reflowable text and paragraphs.
- Fixed layout for PDF pages, PPTX slides, figures, shapes and charts.
- Hybrid documents can contain both modes.
- Internal geometry uses points (pt), top-left origin, with original units retained in source metadata.

## Performance
- Parse ZIP/XML streams rather than loading entire packages into memory.
- Render visible pages plus a small prefetch window.
- Bounded LRU bitmap/thumbnail caches.
- PDF: cap render width/height, extract page-by-page, drop text references promptly, recycle bitmaps defensively and close pages/renderers; isolate untrusted PDF work in a separate process for production (ADR-0007).
- DOCX: enumerate ZIP entries under count/size/ratio caps, count actual decompressed bytes while streaming, parse XML with SAX and cancellation checks, cap extracted characters, and never overwrite source or existing preserved files. Preserve unknown package parts in a separate caller-selected directory; the source package remains immutable (ADR-0024). Inline images stream through the bounded image writer into the caller's external asset directory; extracted media stays in the preserved unknown-part inventory (ADR-0026).
- PPTX: apply the same ZIP/decompression/XML caps plus a slide-count cap, resolve slide order from presentation relationships, transform group child coordinates into slide coordinates, and report unextracted charts/tables/media rather than loading them. Non-media picture frames stream through the image writer only; the source package remains immutable (ADR-0025, ADR-0026).
- Images: never decode a full raster to read metadata. Read at most a 1 MiB header, enforce per-image and per-import byte limits plus dimension/pixel-count caps, hash while streaming to a temporary file, and move into place only after validation. Reuse an existing file only when its length and SHA-256 match; otherwise fail instead of overwriting, and delete temporary output on failure or cancellation (ADR-0026).
- OCR language packs: stream and hash locally imported bytes into a staging directory, reject size or SHA-256 mismatch and incompatible app versions before committing, move the payload into `files/` atomically, then rewrite the versioned index atomically so the index is the commit point. Installation is coroutine-cancellable and leaves no partial payload; stale staging files are cleared on load. Pack removal is blocked while a dependency checker reports dependent projects (ADR-0027).
- Printed OCR: check image byte size and decoded dimensions/pixel count before decoding, reject rather than downscale oversized input, run the engine off the main thread, enforce a character cap on raw text and an element cap on structured output, copy only the verified traineddata into an app-private cache keyed by pack id plus checksum prefix, and recycle native handles in `finally`. English and Myanmar paths are wired (ADR-0010, ADR-0028, ADR-0029).
- Layout/table: cap image bytes, dimensions and pixel count before allocating a bitmap; reject oversized or over-cap results instead of downscaling or truncating; keep one-byte-per-pixel luma and binary buffers bounded by the pixel cap; recycle bitmaps in `finally`; run engines off the main thread with cooperative cancellation; never modify the source image; only emit region kinds/spans/confidence the engine can actually justify (ADR-0030).
- Quality/preprocessing: probe dimensions before allocating a bitmap, reject oversized images and over-cap output variants, keep one-byte luma/binary buffers bounded by the pixel cap, recycle bitmaps in `finally`, run off the main thread with cooperative cancellation, never modify the source image, list unsupported signals/features explicitly and never invent quality, confidence or content or claim restored detail (ADR-0031).
- Use WorkManager for deferrable persistent jobs; coroutines for in-process cancellable work.
- Jobs are one-time, tagged requests with a bounded attempt budget and a per-attempt timeout below WorkManager's execution limit. Progress is stage-based, persisted by WorkManager and cancellable; handlers must cooperate with cancellation and never embed document content in job input.
- WorkManager's retention is not app history: a pruned finished job is observed as “no record”, and a future history feature needs its own persisted record.
- Autosave is debounced and transactional.
- Avoid foreground services unless justified by a user-visible long-running task and current Android policy.

## Cloud readiness
Initial implementation is local-only. Define repository interfaces and stable IDs; do not ship cloud UI or cloud dependencies until a future approved phase. Future sync must define conflict resolution, encryption, account identity and offline merge behavior.
