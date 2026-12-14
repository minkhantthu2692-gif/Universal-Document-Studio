# ADR-0026: Native embedded-image extraction (P2.4)

- Status: Accepted
- Date: 2026-12-15

## Context

P2.4 promotes the P0.6/P0.7 image observations and the P2.2/P2.3 picture reporting into production
embedded-image extraction. DOCX and PPTX packages store raster bytes in media parts and reference
them from drawings/pictures. The task must write those bytes outside the Document IR as assets with
MIME type, pixel dimensions, SHA-256 and size, preserve placement bounds and source mappings where
the format provides them, reject malformed or oversized images without inventing content, and keep
the source package and preserved unknown parts immutable. It must not add OCR, decoding/rendering,
editing, export, AI, UI, a new dependency or a Room schema change.

## Decisions

1. **Keep the contract Compose-free and replaceable.** `domain.image.EmbeddedImageExtractor` takes
   an input stream, destination directory, base name, declared MIME type, `EmbeddedImageLimits` and
   a cancellation check, and returns `ExtractedEmbeddedImage`. Typed
   `MalformedEmbeddedImageException` and `OversizedEmbeddedImageException` let format engines map
   failures to stable unsupported codes. No Android framework or Compose type crosses the boundary.
2. **Use a native streaming writer with bounded header metadata.** `data.image.NativeEmbeddedImageExtractor`
   uses `java.io` and `MessageDigest` only. It streams to a temporary file while computing SHA-256,
   keeps at most the first 1 MiB for a header probe, and never decodes the full raster. Probes cover
   PNG (IHDR), JPEG (SOF markers), GIF, BMP and WebP (VP8/VP8L/VP8X). TIFF and declared `image/*`
   types are accepted with null dimensions; unknown signatures without a declared image type fail.
3. **Apply explicit limits and safe storage.** Defaults cap one image at 32 MiB, one import at
   128 MiB total, one dimension at 20,000 px and one raster at 100,000,000 pixels. The final file is
   named `{base}-{first-16-hex-of-sha256}.{ext}`. An existing file is reused only when its length and
   SHA-256 match; any other collision fails rather than overwriting. Temporary output is deleted on
   malformed/oversized input, I/O failure or cancellation.
4. **Let format engines own placement and provenance.** `DocxImportRequest` and
   `PptxImportRequest` now require `embeddedAssetsTo`; `DocxReadLimits`/`PptxReadLimits` carry
   `imageLimits`, and `PptxImportStats` reports `imageCount`. DOCX emits an `IMAGE` element for an
   inline body drawing with bounds from `wp:extent` converted from EMU to points, alt text/title
   from `wp:docPr`, a `w:drawing#{n}` source reference and a media-part mapping. PPTX emits an
   `IMAGE` element for a `p:pic` with group-transformed bounds, `cNvPr` alt text/title and a
   `p:pic#{id}` source reference. Assets are deduplicated per package part and carry
   `embedded-image-extraction` provenance with the package part and the `docx-native`/`pptx-native`
   engine name.
5. **Report unsupported placement/content instead of guessing.** DOCX anchored images report
   `FLOATING_IMAGE`, images inside table cells report `EMBEDDED_IMAGE_IN_TABLE`, external/linked
   images report `EXTERNAL_IMAGE`, and a blip outside a modeled drawing reports
   `EMBEDDED_IMAGE_NOT_EXTRACTED`. PPTX media-clip frames report `MEDIA_CLIP`. Malformed and
   oversized media report `EMBEDDED_IMAGE_MALFORMED` and `EMBEDDED_IMAGE_TOO_LARGE` with no asset.
6. **Preserve source immutability and the package inventory.** Extracted media parts remain in the
   preserved unknown-part set; package inventory is computed when the package opens. Assets are
   written only to the caller-selected external directory. The source file, `[Content_Types].xml`,
   relationship parts and unknown-part bytes are never modified.
7. **Add no dependency or full-image decoder.** Image metadata is read from headers, not by creating
   a `Bitmap`, and no image library, native code or schema change is introduced. This keeps the
   package small and avoids decoding untrusted rasters during import.

## Consequences

- The product can now surface inline DOCX and non-media PPTX pictures as Document IR image elements
  and external assets without OCR, rendering or editing. The IR remains transport-neutral; storage
  is referenced by name inside the caller's asset directory.
- SVG/EMF/WMF/ICO are stored by declared type without rasterization or dimensions; TIFF dimensions,
  EXIF orientation, image decoding, cropping, colour profiles and floating/table-cell DOCX images
  remain unsupported. JPEG header scanning is bounded to the first 1 MiB, so an unusual JPEG whose
  frame header appears later is reported malformed.
- The current corpus is synthetic (75 B, 4x4 PNG). Real Office interoperability, unusual media
  parts, mixed-script alt text, on-device timing and PSS remain unmeasured.
- `DocxImportRequest` and `PptxImportRequest` gained a required parameter. All production callers,
  tests and probes were updated; there is no backward-compatible overload because extraction must
  never silently write assets into an unspecified location.
- Instrumentation compiles but was not run in this environment; no on-device performance claim is
  made.

## Verification

- `:app:testDebugUnitTest`: 322 tests passed (308 baseline + 14 image-related: 7 extractor, 4 DOCX,
  3 PPTX).
- Focused checks: committed PNG bytes/MIME/4x4 dimensions/SHA-256/bounds in both formats, malformed
  and truncated headers, per-image byte/dimension/pixel limits, destination collision/no-overwrite,
  repeated-import reuse, temp-file cleanup, cancellation, and PNG/JPEG/GIF/BMP/WebP header probing.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with existing previews unchanged;
  `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed (0 errors, 8 existing warnings).
- Release APK: 10,986,057 B (+32,768 B from P2.3); no dependency, module or Room schema change
  (143 modules). `androidx.graphics.path` remains the only native library.
