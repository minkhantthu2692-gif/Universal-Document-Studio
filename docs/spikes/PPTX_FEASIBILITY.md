# P0.7 — PPTX OOXML Parsing Feasibility

- Date: 2026-12-13
- Device: not executed — no Android device was attached for this task (see Verification)
- Toolchain: AGP 9.5.3, Gradle 9.6.0, Kotlin 2.2.10, JVM target 17
- Outcome: **native ZIP + SAX parsing is viable** for Phase 2; no third-party PPTX dependency adopted

## Scope

Evaluate PresentationML package parsing: presentation order and slide size, per-slide
relationships, text runs, preset shapes, pictures, embedded chart parts and tables, mapped into a
temporary Document IR v1 fixed-layout tree. Preserve unknown package parts, report unsupported
features and record memory/performance behaviour. This is a spike: no PPTX UI, slide editor,
renderer, exporter or production wiring was added.

## Test corpus

Generated deterministically as raw PresentationML by `tools/pptx_spike/generate_corpus.py`
(no third-party PPTX writer), committed to both `app/src/test/resources/pptx/` and
`app/src/androidTest/assets/pptx/`:

| Sample | Size | Package contents under test |
|---|---|---|
| `spike_basic.pptx` | 10,244 B (22 parts) | Presentation with 3 slides in explicit `sldIdLst` order, 16:9 `sldSz`, slide master/layout/theme references, title and body placeholders with bullet paragraphs, a filled `roundRect` with text, a 4x4 PNG through a slide relationship, a bar chart part, a grouped pair of shapes with child transforms, a 3x2 table, a notes-slide relationship, a hidden slide with Myanmar text, a connector, a video relationship, a slide transition/timing block and a `customXml` part |

Negative inputs are generated in tests instead of committed: non-ZIP/random bytes, truncated ZIP,
missing `presentation.xml`, missing slide part, path traversal, absolute and backslash entry names,
per-entry/total size limits, compression-ratio bomb, DOCTYPE/external-entity attempt and slide-count
limit.

## Approaches evaluated

### 1. Native `java.util.zip` + streaming SAX (chosen)

- Same platform-only approach as the accepted DOCX spike: inspect the ZIP central directory before
  decompression, then stream `presentation.xml`, per-slide XML, chart XML, relationships, content
  types and core properties.
- No dependency, works on minSdk 26 and identically on the JVM; direct source mapping into Document
  IR; unknown parts (layouts, masters, themes, notes, custom XML) can be preserved byte-for-byte.
- Requires project-owned PresentationML subset semantics. The spike is deliberately partial; a
  production renderer/editor (P2.3/P3) must add layout inheritance, theme resolution, fills, effects,
  connectors/geometry and full z-order.

### 2. Apache POI `XSLF` / `poi-ooxml` (rejected)

- Complete Java object model, but the same Android blockers recorded for DOCX in ADR-0008: StAX and
  `java.awt` dependencies, XMLBeans/Commons weight and a large method-count/transitive surface. A
  maintained shaded port still requires runtime `System.setProperty` overrides and has gaps for
  graphics.
- Rejected for P2.3: a presentation object model this app must own for editing would be duplicated,
  while the dependency cost is significant.

### 3. docx4j / Aspose-style commercial SDKs (rejected)

- docx4j shares the JAXB/StAX Android limitations already documented for DOCX. Commercial SDKs add
  licensing cost and still do not provide the required IR, source mapping or unknown-part control.
- Not evaluated further for a compatibility spike.

### 4. `ZipInputStream`-only streaming (not adopted)

Without the central directory there is no declared-size check before decompression, so zip bombs
cannot be rejected cheaply and relationships to arbitrary parts require random access.

## Android integration

- `ZipFile` + `SAXParserFactory` are available on API 26-35; the JVM tests exercise the same code.
  Android execution is compiled into `PptxFeasibilityProbeTest` but was **not run** in this task
  because no device/emulator was attached (see Verification).
- DTDs and external general/parameter entities are disabled where supported and an empty
  `EntityResolver` is always installed, matching the DOCX parser. The XXE/DOCTYPE negative test runs
  on the JVM.
- Parsing performs no Android or main-thread work and holds no `Context`. It is callable from a
  background coroutine/Worker, but this spike has no cooperative cancellation; P2.3 must add it.
- The spike duplicates a compact package-safety layer rather than refactoring the completed P0.6
  code. P2.3 should extract one shared OOXML package/relationship layer for DOCX and PPTX.

## Extraction results

### Mapping

- **Presentation**: slide order from `p:sldIdLst` (not file-name order), slide size from `p:sldSz`
  converted from EMU to points, core/app metadata; every page/element carries
  `SourceKind.PPTX` and `NATIVE_STRUCTURE` mappings to the slide part, shape and paragraph.
- **Text**: title placeholders become `HEADING` with `TextRole.TITLE`; other shape paragraphs become
  `PARAGRAPH` with `TextRole.BODY`. Runs keep bold/italic/underline, size (hundredths of a point to
  points) and direct colour; paragraph alignment and `buChar`/`buAutoNum` bullets map to
  `ListInfo`/inline style.
- **Shapes**: preset geometry maps to `ShapeKind` (`rect`/`roundRect` -> rectangle, `ellipse`,
  `line`, otherwise `OTHER`) with solid fill, stroke colour/width and the raw preset name in
  `extensions`. Placeholder geometry alone is not emitted as a shape when imported text is present.
- **Groups**: `p:grpSp` becomes `GROUP`; children are transformed from group child coordinates into
  slide coordinates using `chOff`/`chExt` and parented to the group.
- **Pictures**: `r:embed` is resolved through slide relationships; the media part is hashed and
  described by MIME type, byte size and PNG IHDR dimensions as an external `DocumentAsset`
  (`pptx:<part>`). Media bytes are not embedded in the IR.
- **Charts**: chart parts are parsed for kind (bar/pie/line/area/scatter), title, categories and
  series names/values from the cached `strCache`/`numCache`, into `ChartPayload`.
- **Tables**: `a:tbl` rows/cells map to `TablePayload` with paragraph text; column count from the
  widest row, `headerRowCount = 0` because PresentationML has no header semantic.

### Measured results (JVM, committed corpus)

- 3 pages, 960 x 540 pt landscape, 19 elements: 3 headings, 6 paragraphs, 5 shape elements,
  2 images, 1 chart, 1 table and 1 group; 13 shapes seen including picture/graphic frames, and
  9 text elements.
- Chart: `BAR`, title `Revenue`, categories `Q1/Q2/Q3`, series `Current [10,20,30]` and
  `Previous [5,15,25]`.
- Table: 3 rows x 2 columns, cell text preserved.
- Group: child shapes are translated correctly (`Grouped note` x=66 pt, width=118.11 pt;
  `Second grouped note` x=196.85 pt).
- Unknown parts: 7 (slide layout, master, theme, their rels, notes slide, `customXml`), preserved
  byte-for-byte with SHA-256 in `PptxImporterTest`; the source package hash is unchanged after
  import.
- IR validator reports 0 issues and the document round-trips through the JSON codec.

### Device probe (prepared, not executed)

`PptxFeasibilityProbeTest` covers the committed corpus (chart/table/image/group assertions,
preservation), a generated 80-slide x 20-shape deck, six repeated imports with PSS sampling and
optional external samples. It writes `p0-7-report.json` to the app files directory. It compiled but
could not be run: `adb devices` showed no attached device and the previously used wireless endpoint
`192.168.1.3:42287` was offline. Therefore this task makes **no Android performance or memory
claim** for PPTX.

## Preserved and unsupported structures

Preserved as unknown parts on request: slide layouts, masters, themes, notes slides and their rels,
`customXml/*`, and any future unconsumed part. Media parts are referenced, not duplicated.

Reported instead of silently dropped:

| Code | Meaning |
|---|---|
| `SLIDE_LAYOUT_NOT_APPLIED` | Layout/master placeholders, backgrounds and inherited geometry are not resolved |
| `THEME_NOT_APPLIED` | Theme colours/fonts are not applied; only direct formatting is kept |
| `NOTES_SLIDE_NOT_IMPORTED` | Speaker notes are preserved but not mapped to IR |
| `HIDDEN_SLIDE` | `show="0"` slides are imported like visible slides |
| `MEDIA_CLIP` | Audio/video poster frame is imported; the clip itself is not extracted |
| `SLIDE_TRANSITION` / `ANIMATION` | Reported, not modeled |
| `SLIDE_FIELD` | Date/slide-number field text is flattened to cached text |
| `SMARTART`, `OLE_EMBEDDED`, `EXTERNAL_IMAGE` | Reported; not expanded/fetched |

Not modeled: layout inheritance and placeholder resolution, theme colour maps and font schemes,
backgrounds, gradient/image/pattern fills, effects (shadow/glow/3D), line joins/caps/dashes,
freeform/custom geometry, text autofit/wrap and vertical anchoring, paragraph indents/spacing,
hyperlinks, tables' borders/merged cells, chart axes/formatting/embedded workbooks, notes content,
comments, digital signatures, encryption/IRM, macros, animations, transitions, slide shows and
strict-OOXML variants. Shape z-order is approximate: group children are emitted before their GROUP
element, so list order is not a strict paint order. Tables inherit no style. Text in grouped shapes
is attached to shape elements rather than inferred reading order.

## Performance and safety notes

- Limits: 4,096 entries, 64 MiB per entry, 256 MiB total uncompressed, 200:1 compression ratio above
  1 MiB, 32M text characters and 2,000 slides. All are configurable for tests.
- Entry names are rejected for absolute paths, drive letters, backslashes and `..`; preservation
  paths are sanitised again.
- Media is digested in one streaming pass with only 32 header bytes retained for PNG dimensions.
- XML parsing is streaming and bounded by the emitted IR, not package size; the probe generates
  its 80-slide deck in code without an XML DOM.
- A single `ZipFile`/SAX pipeline must still be hardened with cooperative cancellation, progress and
  `WorkManager` integration in P2.3.

## Recommendation

Use native ZIP + SAX for P2.3, behind a Compose-free `PptxImportEngine` facade. Reuse this spike's
package reader, relationship resolution and IR mapping, but first extract a shared OOXML
package/relationship layer with the DOCX engine, then add layout/master inheritance (or an explicit
"unresolved layout" presentation mode), theme resolution, notes, hyperlinks, merged cells, chart
workbook data, cancellation/progress and a real-world corpus (PowerPoint, Google Slides,
LibreOffice, Myanmar/bilingual, 4:3/16:9/custom sizes, malformed files). Do not add Apache POI or a
commercial SDK for import. Do not claim slide-rendering fidelity from this spike.

## Verification commands

- `:app:testDebugUnitTest` — 91 tests, 0 failures (17 new PPTX tests: 7 extraction/preservation,
  10 safety guards).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` — passed.
- `:app:testDebugScreenshotTestDefaultTestSuite` — passed (no UI changes).
- `:app:lintDebug` — 0 errors, 8 warnings (pre-existing version-update notices and the adaptive-icon
  `-v26` folder).
- `PptxFeasibilityProbeTest` — compiled but not executed; no device was attached.

## P2.3 production follow-up (2026-12-15)

P2.3 promoted this spike into `domain.pptx.PptxImportEngine` / `data.pptx.NativePptxImportEngine`
with a PPTX-specific hardened package layer. Production behaviour differs from the spike in the
following ways:

- Pictures, charts and tables are **reported, not extracted**: `EMBEDDED_IMAGE_NOT_EXTRACTED`,
  `EXTERNAL_IMAGE`, `MEDIA_CLIP`, `CHART_NOT_EXTRACTED` and `TABLE_NOT_EXTRACTED` replace the
  spike's temporary assets, chart payloads and table payloads. Embedded image bytes, chart data and
  table cells remain P2.4 and later work.
- Title placeholders become `HEADING`/`TextRole.TITLE`; other placeholders emit text without an
  invented shape frame. Non-placeholder geometry, connectors and group transforms are preserved.
- An absent `p:sldSz` defaults to 720x540 pt and is reported as `SLIDE_SIZE_DEFAULTED`.
- Parsing runs on `Dispatchers.IO` with cooperative cancellation, stage progress, typed outcomes and
  preservation that never overwrites the source. ZIP metadata, runtime decompression, XML characters
  and slide count are capped.
- The shared OOXML package/relationship layer recommended above is **deferred** to keep P2.3 scoped;
  the PPTX package layer is intentionally duplicated and recorded in ADR-0025.
- Verification: 308 JVM tests (23 PPTX), screenshot suite, debug/androidTest/release builds and lint
  passed. The plain `AndroidJUnitRunner` probe compiles but no device was attached, so timing/PSS
  remain unmeasured.

## P2.4 production follow-up (2026-12-15)

P2.4 replaces the P2.3 `EMBEDDED_IMAGE_NOT_EXTRACTED` reporting for non-media pictures with bounded
external asset extraction through the shared `domain.image`/`data.image` writer:

- A `p:pic` frame with an embedded image relationship becomes a fixed-layout `IMAGE` element with
  group-transformed point bounds, alt text/title from `cNvPr`, `p:pic#{id}` source reference and a
  package-part mapping. Assets are deduplicated per package part and carry MIME, pixel dimensions,
  SHA-256, size and `embedded-image-extraction` provenance.
- Media-clip frames still report `MEDIA_CLIP` and are not extracted. `EXTERNAL_IMAGE`, malformed
  headers and byte/dimension/pixel overages are reported (`EMBEDDED_IMAGE_MALFORMED`,
  `EMBEDDED_IMAGE_TOO_LARGE`) without storing an asset. Extracted media parts remain in the
  immutable unknown-part inventory.
- Header metadata is read only from PNG/JPEG/GIF/BMP/WebP; SVG/EMF/WMF/ICO are stored by declared
  type without rasterization or dimensions, TIFF dimensions are unparsed, JPEG scanning is bounded
  to 1 MiB, and decoding/EXIF orientation/cropping remain later work.
- Verification: 322 JVM tests and builds/lint pass; no device was attached, so the updated
  `PptxImportProbeTest` compiles only and no on-device timing/PSS is claimed. Decision:
  `docs/DECISIONS/ADR-0026-native-embedded-image-extraction.md`.
