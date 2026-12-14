# ADR-0024: Native DOCX text, style and table extraction (P2.2)

- Status: Accepted
- Date: 2026-12-14

## Context

P2.2 promotes the P0.6 DOCX feasibility work into a production extraction engine. The scope is
limited to paragraphs, runs/styles, hyperlinks, headings and tables. It must preserve the original
package, retain source mappings, report unsupported structures, bound archive/XML work, and remain
cancellable without introducing a parser dependency or UI.

## Decisions

1. **Keep the extraction contract Compose-free and Android-framework-free.** The domain API is
   `DocxImportEngine.extract(DocxImportRequest)`, returning typed `Success`, `Unsupported` or
   `Failure` outcomes. Progress is reported as validating, extracting and completed stages.
2. **Use platform ZIP and SAX APIs.** `data.docx.NativeDocxImportEngine` coordinates `ZipFile`,
   streaming SAX parsing, source hashing and IR mapping on an IO dispatcher. No third-party DOCX
   library or dependency is added.
3. **Map only observed document structure.** Paragraphs, run styles, heading styles, hyperlinks,
   table cells/spans, page settings and source-part/element references are mapped to Document IR.
   The reader does not invent text, geometry, list markers, image bytes or unsupported structures.
4. **Report incomplete capability.** Numbering semantics and embedded image content are reported
   as unsupported; unknown package parts, including media, are preserved. Nested tables, style
   inheritance and other unsupported OOXML remain outside this task.
5. **Validate archive metadata and actual decompression.** Defaults cap source size at 200 MiB,
   entries at 4,096, one entry at 64 MiB, total uncompressed bytes at 256 MiB, compression ratio
   at 200:1 above 1 MiB and extracted text at 32 million characters. Actual stream bytes are
   counted as well as ZIP metadata. Entry paths and preservation targets are checked for traversal,
   collisions and source/existing-file overwrite.
6. **Harden XML and propagate cancellation.** DTDs and external entity resolution are disabled;
   the entity resolver never accesses external content. Cancellation checks run through ZIP loops,
   SAX events, hashing and preservation. Wrapped SAX exceptions are unwrapped so typed package
   limits and coroutine cancellation are not mislabeled as malformed XML.
7. **Preserve source immutability.** Unknown parts are copied byte-for-byte into a separate
   caller-selected directory, with size and SHA-256 recorded. Conflicting destinations fail rather
   than overwriting the original or existing files; partial outputs created during a failed copy
   are removed.
8. **Keep failures and logs content-safe.** Outcomes expose bounded failure categories and
   exception-class details only; document text and source content are not included in failure
   details or logs.

## Consequences

- The current engine is a text/style/table extractor, not a full-fidelity DOCX renderer or editor.
  Numbering, image extraction, headers/footers, comments, full style inheritance, nested tables and
  advanced OOXML remain unimplemented; unsupported or unknown parts are flagged/preserved.
- The source DOCX is never modified. The preservation destination may be reused only when its
  target paths do not collide with existing files.
- The implementation adds no library, Room schema, UI, OCR, editing, export or AI behavior.
- Android instrumentation compiles, but this task makes no on-device latency or PSS claim unless a
  device run is recorded in the P2.2 status section.

## Verification

- `:app:testDebugUnitTest`: 285 tests passed; screenshot suite passed with existing previews
  unchanged.
- `:app:assembleDebugAndroidTest`, `:app:assembleDebug`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and 8 existing warnings.
- Release APK: 10,920,521 B; `releaseRuntimeClasspath`: 143 modules.
- No device was attached, so the Android instrumentation probe compiled but was not executed.
