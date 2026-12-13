# OCR Language Pack Manager

## Requirements
- Built-in default OCR languages are clearly listed.
- Unsupported languages show “Download language pack” rather than a fake enabled state.
- Pack metadata: language/script, version, size, checksum, source/license, supported engine, minimum app version.
- Download with progress, pause/cancel where supported, retry and integrity verification.
- Install atomically only after checksum and compatibility checks.
- Offline availability and installed status.
- Update/remove controls with warning if a project depends on a pack.
- Model files remain local; no document image is uploaded for OCR.
- Download source and license must be reviewed before shipping.

## Myanmar-specific validation
Test Unicode Myanmar, stacked characters, combining marks, Myanmar-English mixed lines, rotated scans, tables, low-resolution scans and multiple columns. Preserve raw OCR output, normalized text, bounding boxes and confidence.
