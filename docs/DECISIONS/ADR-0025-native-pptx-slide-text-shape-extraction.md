# ADR-0025: Native PPTX slide, text and basic-shape extraction (P2.3)

- Status: Accepted
- Date: 2026-12-15

## Context

P2.3 promotes the P0.7 PresentationML feasibility work into a production extraction engine. The
scope is limited to slide order and size, title/body text with runs and bullets, preset-shape
geometry with fill/stroke, connectors, group transforms and source mappings. It must preserve the
original package, report unsupported structures, bound archive/XML work, and remain cancellable
without introducing a parser dependency or UI. ADR-0009 recommended first extracting a shared OOXML
package/relationship layer for DOCX and PPTX; this task deliberately keeps DOCX untouched.

## Decisions

1. **Keep the extraction contract Compose-free and Android-framework-free.** The domain API is
   `PptxImportEngine.extract(PptxImportRequest)`, returning typed `Success`, `Unsupported` or
   `Failure` outcomes. Progress is reported as validating, extracting and completed stages.
   `PptxReadLimits`, `PptxPackagePart`, `PptxUnsupportedFeature`, `PptxImportStats` and
   `PreservedPptxPart` make limits, preserved parts and unsupported findings explicit.
2. **Use platform ZIP and SAX APIs on an IO dispatcher.** `data.pptx.NativePptxImportEngine`
   coordinates `ZipFile`, streaming SAX parsing, source hashing, document parsing and IR mapping on
   `Dispatchers.IO`. No third-party PPTX library or dependency is added.
3. **Use a PPTX-specific hardened package layer for now.** `data.pptx.PptxPackage` implements the
   entry, relationship, content-type, XML and preservation checks needed by P2.3. Extracting the
   shared OOXML layer recommended by ADR-0009 is deferred so this task does not refactor the DOCX
   engine; the duplication is intentional and localized for a later consolidation task.
4. **Map only observed slide structure.** Slides follow `p:sldIdLst` order through presentation
   relationships; explicit `p:sldSz` sizes are preserved in EMU and converted to points. Title
   placeholders become headings, other text shapes become text-bearing shapes, non-placeholder
   preset geometry carries bounds plus `prstGeom` extension and fill/stroke, connectors map to
   `ShapeKind.LINE`, and groups emit child geometry transformed through the group chain into slide
   coordinates. Every page and element carries package-part and element/paragraph/run references.
5. **Report incomplete capability instead of inventing content.** Pictures, media clips, charts,
   tables, notes, layouts, themes, hidden slides, transitions, animations, fields, SmartArt, OLE
   objects and unsupported graphic frames are reported as typed codes. Theme/layout resolution is
   not applied; the default for an absent slide size is explicit and reported as
   `SLIDE_SIZE_DEFAULTED`. Image bytes, chart data, table cells and layout/theme inheritance remain
   outside this task.
6. **Apply the P2.2 archive/XML safety model.** Defaults cap source size at 200 MiB, entries at
   4,096, one entry at 64 MiB, total uncompressed bytes at 256 MiB, compression ratio at 200:1 above
   1 MiB, extracted XML characters at 32 million and slides at 2,000. Runtime decompressed bytes are
   counted as well as ZIP metadata. Entry names reject traversal, absolute paths, drive letters,
   backslashes and duplicate names; DTDs and external entities are disabled and blocked.
7. **Propagate cancellation and keep failures content-safe.** Cancellation checks run through ZIP
   loops, hashing, SAX events and preservation; wrapped SAX exceptions and coroutine cancellation
   are unwrapped to typed outcomes. Failure details are bounded and contain exception classes, not
   document text or source content.
8. **Preserve source immutability and unknown parts.** Unknown parts are reported and copied
   byte-for-byte into a caller-selected directory with size and SHA-256; the source package,
   `[Content_Types].xml` and `_rels/.rels` are never overwritten. Conflicting destinations fail
   rather than replacing existing files, and partial outputs from a failed copy are removed.

## Consequences

- The current engine is a slide/text/basic-shape extractor, not a full-fidelity PPTX renderer or
  editor. Images, media, charts, tables, notes, comments, layout/master inheritance, theme colors,
  backgrounds, effects, freeform geometry, hyperlinks and advanced PresentationML remain
  unimplemented or unsupported and are reported or preserved.
- The source PPTX is never modified. No new library, version, Room schema, UI, OCR, editing, export,
  AI or cloud behavior is added.
- Android instrumentation compiles, but this task makes no on-device latency or PSS claim unless a
  device run is recorded in the P2.3 status section.
- A later task may consolidate the duplicated OOXML package/relationship code from `data.docx` and
  `data.pptx` without changing the domain contracts.

## Verification

- `:app:testDebugUnitTest`: 308 tests passed (285 baseline + 23 PPTX); screenshot suite passed with
  existing previews unchanged.
- `:app:assembleDebugAndroidTest`, `:app:assembleDebug`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and 8 existing warnings.
- Release APK: 10,953,289 B; no dependency or module change (143 modules).
- No device was attached, so the Android instrumentation probe compiled but was not executed.
