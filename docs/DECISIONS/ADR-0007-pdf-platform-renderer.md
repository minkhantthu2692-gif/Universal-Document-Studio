# ADR-0007: Platform PDF renderer and extraction capabilities (P0.5)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.5 requires evaluating PDF preview rendering and candidate text/geometry/asset parsers against a
test corpus, and recording Android compatibility, memory behaviour, limitations and licensing. No
production PDF feature UI may be built. The app supports minSdk 26 and must eventually extract text,
geometry and embedded assets while preserving source mapping and uncertainty.

The Android platform PDF surface is split by API level and Mainline extension version:

- API 26-29: legacy `PdfRenderer` with page count, page size and bitmap rendering only.
- API 30-34: `PdfRendererPreV` exposes the newer surface when S SDK extension >= 13.
- API 35+: rewritten `PdfRenderer` with text, search, selection, links, image alt text, passwords,
  forms and render params. Some methods remain feature-flagged.

The P0.5 probe measured these capabilities on a Redmi Note 13 5G (Android 15, API 35, S extension 13)
using synthetic and public real-world PDFs. Full results are in
`docs/spikes/PDF_FEASIBILITY.md`.

## Decisions
1. **Use the platform PDF renderer for preview and baseline extraction.** Adopt `PdfRenderer` for
   rendering, page metadata, text extraction, search, selection and links on supported API levels.
   Do not add a third-party PDF parser in Phase 0.
2. **Implement a Compose-free capability facade in P2.1.** The facade must select the
   implementation from `Build.VERSION.SDK_INT` and `SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S)`:
   rewritten `PdfRenderer` on 35+, `PdfRendererPreV` on 30-34 with S extension >= 13, legacy
   `PdfRenderer` otherwise. It must catch missing/flagged APIs at runtime and report a typed
   capability result, never a silent empty document.
3. **Text/geometry contract.** `getTextContents()` is the page-text source, but its bounds were empty
   on every tested PDF. Line/word geometry must be obtained through `searchText()` and
   `selectContent()` over the text stream. Preserve raw text, line bounds, source page, extraction
   method and confidence in the IR; handle CR/LF indices explicitly and bound selection calls per
   page.
4. **Asset policy.** The platform API exposes image alt text only, not image bytes or embedded fonts.
   P2.1/P2.4 must not claim original asset extraction. Use page-region raster crops only as derived
   assets with recorded preprocessing/provenance. A maintained PDFium wrapper or PDFBox evaluation
   is deferred to P2.4 if original assets or font-level geometry are required.
5. **API 26-29 policy.** Render-only preview is allowed. Text extraction must report an explicit
   unsupported-capability state or route to OCR; it must never appear as an empty document. Raising
   minSdk to 30 is a separate product decision.
6. **Memory and rendering policy.** Extract and render off the main thread; open one page at a time;
   cap render width/height; recycle bitmaps defensively because the API 35 `render` method did not
   close the bitmap on the tested device; close pages/renderers promptly; extract page-by-page and
   drop text references before moving on; run untrusted PDF work in an isolated process for
   production.
7. **Security policy.** Treat PDFs as untrusted input. Enforce byte/page/render-pixel caps, timeouts,
   process-level cancellation, redacted logging and no document text in logs. Password-protected
   files require explicit user input; do not persist passwords.
8. **Dependency policy.** Do not adopt `com.tom-roush:pdfbox-android` now: its latest release is
   January 2023, it pulls BouncyCastle 1.72 with known CVEs and it increases APK size significantly.
   Do not adopt `androidx.pdf` for the engine yet: it is alpha/beta, minSdk 28 and primarily wraps
   platform APIs plus viewer UI. Re-evaluate maintained PDFium wrappers only when a concrete
   capability requires them.

## Alternatives considered
- **PDFBox-Android:** Apache 2.0 and pure Java, but stale since 2023 and has vulnerable transitive
  dependencies. It could provide text positions and image objects, but it is not appropriate for a
  trusted production path without a maintained fork and a security review.
- **PDFium JNI wrapper:** same native engine family as the platform, potentially exposing image bytes
  and richer text. Adds native library size, ABI packaging, update responsibility and licensing
  review. Deferred until asset/font requirements are confirmed.
- **`androidx.pdf`:** provides a viewer and sandboxed loader, but minSdk 28 and a pre-1.0 API surface;
  it does not remove the need for the app's extraction and IR mapping.
- **Raise minSdk to 30:** would remove the legacy tier and guarantee the newer surface on all devices
  (subject to extension availability), but is a product coverage decision. Not made in P0.5.

## Consequences
- Preview can ship without a third-party parser and with no additional APK size for PDF.
- Text extraction quality is tier- and device-dependent. API 26-29 devices need OCR or an explicit
  limitation; API 30-34 devices need extension version 13+; Android 15 feature flags must be probed.
- Geometry is line/word-level through selection/search, which is workable but slower and more
  complex than a rich parser would be. Font/style fidelity remains an open risk.
- Embedded image and font extraction is not solved. P2.4 must either add a maintained engine or
  document a derived-raster fallback.
- Native memory can remain elevated after document close and reach tens of megabytes on complex
  documents. Isolated-process execution, per-page extraction and render caps are mandatory for
  production.
- The spike's synthetic corpus is not a fidelity benchmark. P2.16 must add real-world scanned,
  low-quality, complex-layout and Myanmar PDFs before claiming extraction quality.

## Verification
- Instrumented probe passed on the Redmi Note 13 5G (Android 15, S extension 13):
  `am instrument -e class com.universaldocumentstudio.app.spike.pdf.PdfFeasibilityProbeTest`.
- Corpus: 13 synthetic samples plus two external public PDFs (W3C dummy, arXiv 1706.03762v7).
- Observed: text extraction, search/selection geometry, links, AES-256 password handling, malformed
  input rejection, bounded rendering and PSS measurements. API 30-34 `PdfRendererPreV` is
  compile-verified only; no API 30-34 device/emulator was available.
- Harness and generator:
  `app/src/androidTest/java/com/universaldocumentstudio/app/spike/pdf/PdfFeasibilityProbeTest.kt`
  and `tools/pdf_spike/generate_corpus.py`.
