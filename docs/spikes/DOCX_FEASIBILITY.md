# P0.6 — DOCX OOXML Parsing Feasibility

- Date: 2026-12-13
- Device: Redmi Note 13 5G (`2312DRAABC`), Android 15, API 35
- Toolchain: AGP 9.5.3, Gradle 9.6.0, Kotlin 2.2.10, JVM target 17
- Outcome: **native ZIP + SAX parsing is viable** for Phase 2; no third-party DOCX dependency adopted

This report records the historical P0.6 spike and its measurements. P2.2 is now implemented as a
production, bounded text/style/table extractor; its supported subset and verification are recorded
at the end of this document and in ADR-0024.

## Scope

Evaluate native OOXML package parsing and candidate libraries; import a small sample of paragraphs,
text runs, styles, headings, tables, links and media into a temporary Document IR v1 tree; preserve
unknown package parts; report unsupported structures, Android integration, dependency size,
licensing and performance. This was a spike: no DOCX import UI, no exporter, no PPTX work and no
production wiring.

## Test corpus

Generated deterministically as raw OOXML by `tools/docx_spike/generate_corpus.py` (no third-party
DOCX writer), committed to both `app/src/test/resources/docx/` and
`app/src/androidTest/assets/docx/`:

| Sample | Size | Package contents under test |
|---|---|---|
| `spike_basic.docx` | 4,398 B | Core/app properties, styles, numbering, main document, hyperlink, 2x2 table with `gridSpan`, inline PNG through a relationship, `customXml/item1.xml` and an opaque binary extension part |
| `spike_mixed.docx` | 3,885 B | Myanmar + English runs, custom paragraph style, footnote reference/part, comment part, OMML equation, content control (`w:sdt`), vertical merge table, landscape section |

Negative inputs are generated in tests instead of committed: empty file, random bytes, truncated ZIP,
ZIP without `word/document.xml`, malformed `document.xml`, path-traversal entry, oversized entry,
entry-count limit, compression-ratio bomb, and an XXE/DOCTYPE attempt.

## Approaches evaluated

### 1. Native `java.util.zip` + SAX (chosen)

- Central-directory `ZipFile` with declared-size inspection before decompression, then streaming SAX
  over `word/document.xml`, `word/styles.xml`, `[Content_Types].xml`, relationships and core
  properties.
- No dependency; uses APIs available since API 1 and unchanged on minSdk 26. The same parser code
  ran unmodified in JVM tests and in an instrumented Android probe.
- Communicates directly with the existing domain IR, so source parts, runs and table cells can carry
  `SourceMapping` and unknown parts can be preserved without an intermediate HTML/POJO model.
- Cost: WordprocessingML semantics must be implemented and maintained by the project. The spike
  parser is deliberately partial (1,529 production lines including the package layer, models and
  safety limits).

### 2. Apache POI / `poi-ooxml` + XWPF (rejected)

- Apache-2.0; the most complete Java DOCX object model.
- Plain `poi-ooxml` does not run on Android: it needs `javax.xml.stream` (StAX), which the platform
  does not provide, and some paths reach `java.awt` classes that Android lacks.
- The maintained workaround, `centic9/poi-on-android`, publishes a shaded jar (base 5.2.5 as of its
  latest release) that requires three `System.setProperty` StAX factory overrides at startup and
  still has java.awt-dependent gaps for images/graphics. It also brings XMLBeans, Commons
  Compress/IO, Log4j API and a large method count.
- Rejected for P2.2: dependency size, runtime configuration and a heavier transitive surface are a
  poor trade for a document model this app must own anyway.

### 3. docx4j (rejected)

- Apache-2.0, very complete, but JAXB/StAX-heavy. Its public Android sample pins docx4j 3.3.4
  (2017) and targets API 23/26.
- Rejected: no current Android support path, large transitive JAXB graph, redundant with a
  native model.

### 4. java-mammoth (`org.zwobble.mammoth:mammoth` 1.13.0) (rejected as primary)

- BSD-2-Clause, small and well maintained; converts DOCX to semantic HTML (headings, lists, tables,
  footnotes, images).
- By design it ignores unknown parts, most styling and exact package structure, and its output would
  have to be parsed back into IR, losing source mappings. It also had a directory-traversal issue
  through external image relationships (CVE-2025-11849, fixed in 1.11.0).
- Not adopted. It remains a possible optional "clean preview" adapter, not the import engine.

### 5. `ZipInputStream`-only streaming (not adopted)

Streaming the whole package without a central directory would remove random access and the ability
to reject zip bombs by declared size before decompression. `ZipFile` reads the central directory and
bounds every entry first.

## Android integration

- `java.util.zip.ZipFile` and `javax.xml.parsers.SAXParserFactory` both work on API 26-35; the probe
  passed on Android 15. SAX on Android does not recognise every JAXP security feature, so the parser
  sets `disallow-doctype-decl`, disables external general/parameter entities where available and
  always installs an `EntityResolver` returning empty input. XXE/DOCTYPE behaviour is verified in the
  JVM suite.
- All parsing is callable from a background coroutine/Worker; the spike performs no main-thread work
  and holds no Android `Context`.
- Parsing was cancellable only between stages in this P0.6 spike. P2.2 now adds cooperative
  cancellation checks inside SAX handlers, ZIP iteration, hashing and preservation.

## Extraction results

### Basic sample (Android, cold first import)

- 11 package parts, 2 unknown; import 103 ms including first-use SAX/zip class loading; 10 flow
  elements, 11 paragraphs counted (including 3 table-cell paragraphs), 1 table, 1 image, 502
  characters; IR validator reported 0 issues; IR JSON round-trip equality passed.
- Heading 1/2 detected through `styles.xml` name mapping; bold+italic and underline runs preserved;
  hyperlink target and kind preserved; numbered paragraphs expose `ListInfo(ordered=true)`.
- Table: header row `gridSpan=2` mapped to `columnSpan=2`, second row two cells, `columnCount=2`.
- Image: 4x4 PNG exposed as `docx:word/media/spike.png`, `image/png`, byte size, SHA-256 and
  width/height read from the PNG IHDR header without decoding the image.
- Unknown parts preserved byte-for-byte (`customXml/item1.xml`,
  `word/unknownExtension/sample.bin`) with SHA-256 recorded.

### Mixed-script sample

- 7 elements, 205 characters, 4 unsupported-feature codes (`CONTENT_CONTROL`,
  `FOOTNOTE_REFERENCE`, `OMML_EQUATION`, `VERTICAL_MERGE`); footnotes, comments and customXml
  reported as unknown parts.
- Myanmar text and mixed runs survived unchanged; content-control text was read as a paragraph;
  OMML was flattened to plain text; vertical merge was recorded in cell extensions with `rowSpan`
  left at 1; landscape page size detected from `sectPr/pgSz`.
- IR validator: 0 issues.

### Generated large sample (stress)

- 2,800 paragraphs, 200x4 table, 147,261 characters, 2,001 flow elements, 10,282 B package.
- Import 352 ms; PSS 110,539 KB -> 113,451 KB (+2.9 MB) on the reference device.
- Six consecutive imports of the small sample moved PSS 114,551 -> 115,815 KB (+1.3 MB total, no
  unbounded growth or OOM). No file handles leaked (all packages closed).

## Preserved and unsupported structures

Preserved as unknown parts (copied byte-for-byte on request): `customXml/*`, `word/comments.xml`,
`word/footnotes.xml`, extension parts such as `word/unknownExtension/*`, and any future part the
reader does not consume. Media parts are referenced by `storageRef` and not duplicated.

Not modeled (reported instead of silently dropped):

- headers/footers, footnotes/endnotes, comments and their anchors;
- tracked-change authorship (`w:ins` text is read, `w:del` text is skipped);
- fields, bookmarks, content-control semantics, custom XML bindings;
- text boxes and floating shapes (text is flattened; anchor geometry is lost);
- SmartArt, charts, embedded OLE objects, macros (never executed, but `.docm` is not currently
  rejected by content type);
- equations beyond flattened plain text;
- style inheritance (`basedOn`, theme fonts, latent styles, direct formatting is only partially
  captured);
- numbering definitions (`numFmt`, levels, restarts) — list items are marked ordered with the
  paragraph level only;
- table borders/widths, header-row detection, horizontal/vertical merge resolution beyond
  `columnSpan` and recorded `vMerge`;
- nested tables (skipped), images inside table cells, image alt text (`descr`), anchored images;
- multiple sections and section breaks (only the first/final `pgSz` is used);
- encryption/IRM/password-protected DOCX, digital signatures;
- ZIP64, duplicate entry names and fuzzing beyond the negative cases above.

## Performance and safety notes

- Decompression is bounded per entry (64 MiB default), package total (256 MiB), entry count (4,096)
  and compression ratio (200:1 above 1 MiB). Limits are configurable for tests.
- Entry names are validated against absolute paths, drive letters, backslashes and `..` segments.
  Preservation paths are re-sanitised independently.
- The document text stream is capped (32M characters by default); media is digested in one streaming
  pass with only 32 header bytes retained.
- XML parsing is streaming, so peak memory tracks the IR, not the package size. The 2,800-paragraph
  sample cost roughly 2 MB of IR-related allocations.
- `ZipFile` requires a seekable `File`; SAF input is already copied into app-private storage by P0.4,
  so this is compatible with the existing intake flow.

## Recommendation

P2.2 implements the bounded native ZIP + SAX approach behind `domain.docx.DocxImportEngine`, with
typed outcomes, IO dispatch, cooperative cancellation/progress, source mappings, and unknown-part
preservation. It does not implement image extraction, list numbering semantics, vertical-merge
resolution, headers/footers or comments; those remain later work and are not claimed as supported.
Do not add Apache POI, docx4j or mammoth without a new measured requirement. Build a broader
real-world DOCX corpus (Word, Google Docs, LibreOffice, Myanmar/bilingual, scanned-embedded images
and malformed files) before claiming general compatibility.

## Verification commands

- `:app:testDebugUnitTest` — 74 tests, 0 failures (12 new DOCX tests).
- `:app:connectedDebugAndroidTest` class `DocxFeasibilityProbeTest` — 1/1 passed on the reference
  device (installed manually because MIUI intermittently blocks Gradle's streamed install).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` — passed.
- `:app:testDebugScreenshotTestDefaultTestSuite` — passed (no UI changes).
- `:app:lintDebug` — 0 errors, 8 warnings (version-update notices and the adaptive-icon `-v26` folder).

## P2.2 production implementation

- Production code: `domain.docx.DocxImportEngine` defines the Compose-free typed contract;
  `data.docx.NativeDocxImportEngine` parses native OOXML using platform `ZipFile` and SAX APIs.
- Extracted: paragraphs, runs and inline styles, heading styles, hyperlinks, basic tables and page
  settings. Text/table elements and runs retain source package-part and element references.
- Safety: source/entry-count/per-entry/total-uncompressed/compression-ratio/text limits; actual
  decompressed bytes are counted while streaming. XML DTD and external entity access are blocked.
  Cancellation propagates through hashing, SAX callbacks, archive loops and preservation.
- Unknown package parts (including media) are reported and optionally copied byte-for-byte to a
  separate destination. Existing destinations and source collisions are rejected; failed preservation
  removes files created by that attempt. Images and numbering are not extracted or reconstructed.
- The production instrumented corpus/large-input probe compiles, but is not an on-device measurement
  unless executed and recorded in `docs/STATUS.md`.
- Verification: 285 JVM tests pass; screenshot suite, debug/androidTest/release builds and lint pass
  (0 errors, 8 existing warnings). Release APK: 10,920,521 B; runtime modules: 143. No Android
  device was connected, so the instrumented timing/PSS probe was not run.
- Implementation decision:
  `docs/DECISIONS/ADR-0024-native-docx-text-style-table-extraction.md`.

## P2.4 production follow-up (2026-12-15)

P2.4 now extracts inline DOCX drawings in body paragraphs through the shared bounded image writer
(`domain.image.EmbeddedImageExtractor` / `data.image.NativeEmbeddedImageExtractor`):

- `wp:inline` + `wp:extent` + `wp:docPr` + `a:blip r:embed` becomes an `IMAGE` element with point
  bounds, alt text/title, `w:drawing#{n}` source reference and a package-part source mapping.
- Image bytes are streamed to the caller's `embeddedAssetsTo` directory with MIME type, pixel
  dimensions, SHA-256, size and extraction provenance; repeated imports reuse a byte-identical file.
- Anchored/floating images (`FLOATING_IMAGE`), table-cell images (`EMBEDDED_IMAGE_IN_TABLE`),
  external/linked images (`EXTERNAL_IMAGE`) and unmodeled blips (`EMBEDDED_IMAGE_NOT_EXTRACTED`)
  are reported, not reconstructed. Malformed/oversized images report `EMBEDDED_IMAGE_MALFORMED` or
  `EMBEDDED_IMAGE_TOO_LARGE` without storing an asset.
- SVG/EMF/WMF/ICO bytes are stored by declared type without rasterization or dimensions, TIFF
  dimensions are not parsed, JPEG header scanning is bounded to 1 MiB, and EXIF orientation/cropping
  and decoding are not handled. Extracted media parts remain in the preserved unknown-part set.
- Verification: 322 JVM tests (7 extractor, 4 DOCX/PPTX additions among them) and builds/lint pass;
  no Android device was attached, so the updated instrumentation probe compiles only. Decision:
  `docs/DECISIONS/ADR-0026-native-embedded-image-extraction.md`.
