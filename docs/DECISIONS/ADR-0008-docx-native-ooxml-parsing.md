# ADR-0008: Native OOXML parsing for DOCX import (P0.6)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.6 requires a DOCX parsing compatibility spike: evaluate ZIP/XML package parsing and candidate
libraries, extract paragraphs, runs, styles, headings, tables and media into temporary Document IR,
preserve unknown package parts and report unsupported structures on Android.

The app is local-first, minSdk 26, and must eventually own a format-independent document model with
source mappings, confidence and unknown-part preservation. DOCX files are untrusted input and can be
malformed, oversized, compressed as zip bombs or contain external entity references. The P0.6
evaluation is recorded in `docs/spikes/DOCX_FEASIBILITY.md`.

## Decision
1. **Parse DOCX natively with `java.util.zip.ZipFile` plus streaming SAX** (`javax.xml.parsers`).
   Do not add Apache POI/XMLBeans, docx4j or java-mammoth. This keeps the app dependency-free for
   DOCX, runs unchanged on Android and the JVM, and allows direct source mapping into the IR.
2. **Use the central directory before decompression.** Validate entry names (no absolute paths,
   drive letters, backslashes or `..` segments), per-entry size, total uncompressed size, entry count
   and compression ratio before reading. Reject empty, non-ZIP, truncated, oversized, zip-bomb and
   malformed packages with typed errors.
3. **Stream XML with DTDs and external entities disabled.** Set `disallow-doctype-decl` and entity
   features where the platform supports them, and always install an empty-input `EntityResolver`.
   Never resolve external image relationships.
4. **Map natively supported structures into Document IR v1**, retaining `SourceMapping` with
   `packagePart`, `elementRef`, `SourceKind.DOCX` and `ExtractionMethod.NATIVE_STRUCTURE`:
   paragraphs, runs and inline styles, style-name-based headings, hyperlinks, numbered list
   paragraphs, tables (`gridSpan` -> `columnSpan`, `vMerge` recorded), inline media as external
   assets (storage reference, MIME type, size, SHA-256, PNG dimensions) and section page size.
5. **Preserve instead of dropping.** Every part the reader does not interpret is reported and can be
   copied byte-for-byte, with SHA-256, to a separate preservation directory. Unsupported structures
   are emitted as typed `DocxUnsupportedFeature` entries; no unsupported content is silently
   invented or discarded without a report.
6. **Keep the spike out of the app surface.** This work adds no DOCX UI, navigation, export or
   production wiring. The implementation lives in
   `com.universaldocumentstudio.app.spike.docx` and is consumed by tests only.
7. **P2.2 rebuilds it as a production engine** behind a Compose-free `DocxImportEngine` contract:
   separate package/relationship/style/body layers, cooperative cancellation, bounded memory,
   progress reporting, WorkManager integration, resolved vertical merges, numbering, headers/footers,
   comments/footnotes, alt text and a real-world corpus. Style inheritance, equations, shapes,
   charts and embedded objects remain explicitly unsupported until modeled.

## Consequences
- No APK size, method-count or transitive CVE cost from a DOCX library; the parser is project-owned.
- The project must implement and maintain WordprocessingML subset semantics, and compatibility claims
  must be limited to measured corpus results.
- Raw text, style IDs, table structure and unknown parts remain available for lossless review and
  future re-extraction.
- The spike parser is intentionally partial and not a compatibility guarantee for Word, Google Docs
  or LibreOffice output beyond the synthetic corpus.

## Verification
- JVM: 12 DOCX tests covering basic extraction, mixed-script/unsupported structures, preservation,
  source immutability and package-safety guards; full suite 74 tests, 0 failures.
- Android: `DocxFeasibilityProbeTest` passed on a Redmi Note 13 5G (Android 15, API 35); 2,800
  paragraphs/147k characters imported in 352 ms with about +2.9 MB PSS.
- `assembleDebug`, `assembleDebugAndroidTest`, screenshot tests and `lintDebug` (0 errors, 8
  warnings) passed.
