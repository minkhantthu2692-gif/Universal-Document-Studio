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

## Implementation status (P2.5–P2.7)
The local pack manager is implemented and both English and Myanmar printed-OCR paths consume it, including optional mixed-script companions.

- `domain.ocr` (Compose-free, Android-free): `OcrLanguage` (language tag plus ISO 15924 script), `OcrEngineId`, validated `OcrPackId` (filesystem-safe) and `OcrPackChecksum` (lowercase SHA-256), `OcrPackSource` (origin, license name/URL) and `OcrLanguagePackManifest` (id, language, engine, monotonic version code, version label, byte size, checksum, source/license, minimum app version code).
- `domain.ocr.OcrLanguagePackRepository`: installed-pack Flow, verified atomic `install`, `remove` (blocked by dependents unless confirmed), `updateStatus` (not installed/up-to-date/update available/installed newer), `verify` (re-hash) and `isOfflineAvailable`. Install takes a caller-supplied local `File`; the manifest is never trusted alone, so a future downloader must stage bytes and use the same verified path.
- `data.ocr.LocalOcrLanguagePackRepository`: app-private layout of `files/<packId>-<sha256-16>.pack`, `staging/` and an atomically written versioned `pack-index.json`. It streams and hashes off the main thread, checks compatibility/size/checksum before committing, validates ids and resolved paths, reuses byte-identical payloads, removes a replaced payload only after the index commit, cleans stale staging files and is coroutine-cancellable without leaving a partial install.
- Project-dependency warnings use an injected `OcrPackDependencyChecker`; projects are not yet linked to packs and no Room schema changed. A corrupt index falls back to an empty install list and leaves orphan payload files.
- P2.6 added `payloadFile(packId)` so a verified engine input can be read without exposing the storage layout. `Tesseract4Android` stages a disposable copy as `<dataRoot>/tessdata/<code>.traineddata`; the repository remains the only source of truth and the model file is never bundled or committed.
- P2.7 mapped `my`/`mya` to the Tesseract `mya` code and added explicit companion packs for mixed Burmese/English: a request names a primary pack plus optional companions, each is verified and staged, and a missing/tampered companion returns a typed outcome instead of being silently dropped. The staged cache is keyed by all involved pack ids/checksums, and page provenance records the companions. No pack or downloader is shipped.
- Still required before shipping any real pack: source/license review, download/import UX, the actual `tessdata` payload and its checksum/version, and an on-device Burmese benchmark. P0.8's `tessdata_fast/mya` candidate (4.64 MB) remains a candidate only; nothing is downloaded or bundled in this task.
