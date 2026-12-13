# ADR-0009: Native OOXML parsing for PPTX import (P0.7)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.7 requires a PPTX parsing compatibility spike: evaluate PresentationML package parsing and
candidate libraries, map slides, text, basic shapes, images, chart parts and tables into temporary
Document IR, preserve unknown package parts and report unsupported structures. The app is
local-first, minSdk 26, has an established Document IR v1 and an accepted native DOCX parser
(ADR-0008). PPTX files are untrusted input and can be malformed, oversized, compressed as zip bombs
or contain external entity references. The evaluation is recorded in
`docs/spikes/PPTX_FEASIBILITY.md`.

## Decision
1. **Parse PPTX natively with `java.util.zip.ZipFile` plus streaming SAX.** Do not add Apache
   POI/XSLF, docx4j or a commercial presentation SDK for import. This keeps the app dependency-free
   for PPTX, uses APIs available on minSdk 26 and allows direct source mapping into the IR.
2. **Inspect the central directory before decompression.** Reject empty, non-ZIP, truncated,
   oversized, zip-bomb, path-traversal and malformed packages with typed errors; bound entry count,
   per-entry size, total size, compression ratio, slide count and text characters.
3. **Stream XML with DTDs and external entities disabled** and an empty `EntityResolver`. Never
   resolve external pictures or media.
4. **Map natively supported structures into Document IR v1**: slide order and EMU-derived slide
   size, title/body text with runs and bullets, preset shapes with fill/stroke, group transforms,
   pictures as external assets (MIME, size, SHA-256, PNG dimensions), chart parts as
   `ChartPayload`, and tables as `TablePayload`. Every element carries a `SourceMapping` with
   `SourceKind.PPTX`.
5. **Report, do not invent.** Unresolved layouts/masters/themes, notes, hidden slides, media clips,
   transitions/animations, fields, SmartArt, OLE objects and external images produce typed
   unsupported-feature entries. Unknown parts are reported and can be preserved byte-for-byte with
   SHA-256.
6. **Keep the spike out of the app surface.** No PPTX UI, renderer, editor, exporter, production
   dependency or navigation is added. Code lives in
   `com.universaldocumentstudio.app.spike.pptx` and is consumed by tests only.
7. **P2.3 rebuilds this as a production engine** behind a Compose-free `PptxImportEngine` contract.
   Before extending it, extract one shared OOXML package/relationship layer for DOCX and PPTX, then
   add layout/master and theme resolution (or an explicit unresolved-layout mode), hyperlinks,
   merged cells, notes, chart workbook data, cancellation/progress, WorkManager integration and a
   real-world corpus. Slide rendering/editing fidelity is a P3 concern, not implied by this ADR.

## Consequences
- No APK size, method-count or transitive CVE cost from a PPTX library; the parser is project-owned.
- The project must implement and maintain PresentationML subset semantics; compatibility claims are
  limited to the measured corpus.
- Original package structure, media and unknown parts remain available for review and future
  re-extraction.
- The spike parser is partial and is not a compatibility or rendering guarantee for PowerPoint,
  Google Slides or LibreOffice output beyond the synthetic corpus.
- A compact ZIP-safety layer is duplicated between the DOCX and PPTX spikes; consolidating it is an
  explicit P2.3 prerequisite recorded above.

## Verification
- JVM: 17 PPTX tests (7 extraction/preservation, 10 safety guards); full suite 91 tests, 0 failures;
  IR validator 0 issues and JSON round-trip equality.
- Android: `PptxFeasibilityProbeTest` is implemented and compiled but was **not executed** because
  no device or emulator was attached. No Android performance or memory claim is made.
- `assembleDebug`, `assembleDebugAndroidTest`, screenshot tests and `lintDebug` (0 errors, 8
  warnings) passed.
