# ADR-0023: Platform PDF text and geometry extraction (P2.1)

- Status: Accepted
- Date: 2026-12-14

## Context

P2.1 adds the production PDF text/geometry boundary without introducing OCR, layout reconstruction,
editing, export, AI, a UI or a new parser dependency. The app supports API 26+, while the platform's
text surface is tiered. P0.5 found that `getTextContents()` exposes text but may not provide bounds;
`selectContent()` can provide line selection geometry on supported devices.

## Decisions

1. **Keep the domain contract Android- and Compose-free.** `domain.pdf.PdfTextExtractor` accepts a
   local source file and bounded request, and returns typed `Success`, `Unsupported` or `Failure`.
   A successful image-only document has pages with no runs; that is distinct from an unsupported
   platform tier or a failed parse.
2. **Use platform capability tiers.** API 35+ uses the rewritten `PdfRenderer` surface. API 30-34
   uses `PdfRendererPreV` only when the S SDK extension is at least 13. API 26-29 and devices where
   the text API is unavailable return `TEXT_API_UNAVAILABLE`; no empty-text success or OCR fallback
   is fabricated.
3. **Map text and source geometry honestly.** The page text stream is split into non-blank lines
   while retaining original CR/LF offsets for `selectContent()` boundaries. Selection rectangles are
   unioned in page points and mapped to a zero-based source page. If selection returns no usable
   bounds, text is retained with a null bound and a text-stream extraction method; coordinates are
   never inferred.
4. **Bound work and expose partial results.** Requests cap pages and per-page lines. Reaching either
   cap marks the document truncated; a line-capped page also marks itself truncated. Only one
   platform page is open at a time.
5. **Keep processing off the main thread and cancellable.** Extraction runs on an IO dispatcher,
   checks coroutine cancellation between pages and lines, rethrows cancellation, and closes pages,
   renderers and descriptors defensively.
6. **Keep failures and logs safe.** Invalid, empty, inaccessible and password-protected inputs map to
   typed results. Failure detail contains only a bounded exception class name; document text and
   passwords are never logged or returned as error detail.
7. **Do not add a PDF dependency or alter Room.** Platform APIs meet the current baseline. A richer
   engine for embedded assets, font/style data or improved geometry remains a separately scoped
   decision if future requirements justify it.

## Consequences

- API 26-29 can render but cannot extract text through this engine. API 30-34 extraction depends on
  S extension 13+. The API 30-34 implementation is compile-verified only.
- Geometry is selection-derived line geometry, not font, glyph, paragraph, layout or OCR geometry.
  `getTextContents()` bounds were empty in the P0.5 device probe.
- A runtime device was not connected during P2.1 final verification. The instrumented suite compiled,
  but fresh device timing/PSS measurements and the API-35 bounds probe remain unverified. P0.5
  measurements remain historical feasibility evidence, not P2.1 performance claims.
- P2.1 does not change the Room schema, dependency graph, UI or app permissions.

## Verification

- `:app:testDebugUnitTest` passed (279 tests, 0 failures).
- `:app:testDebugScreenshotTestDefaultTestSuite`, `:app:assembleDebugAndroidTest`,
  `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed.
- Release APK: 10,920,521 B; runtime dependency graph remains 143 modules.
- Instrumentation was attempted against device `9d95m7vg7xydnnib`, but ADB reported `device not
  found`; no device-only result is claimed.
