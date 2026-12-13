# ADR-0006: Storage Access Framework document intake (P0.4)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.4 requires selecting a PDF, DOCX, PPTX, image or plain-text document through the Storage Access
Framework, registering an immutable local copy, detecting its type and size safely, and creating a
project reference. Parsing, OCR, rendering, editing and export are out of scope. The app must not
request broad storage permissions and must never modify the user's original file.

## Decisions
1. Select with `ActivityResultContracts.OpenDocument` and a MIME allowlist
   (`application/pdf`, DOCX and PPTX OOXML types, `image/png`, `image/jpeg`, `image/webp`,
   `image/tiff`, `text/plain`). No `READ_EXTERNAL_STORAGE`/`WRITE_EXTERNAL_STORAGE` and no
   persistable URI permission: the selection is consumed immediately by copying.
2. Treat intake as **copy-on-import**. The selected stream is read once: a bounded 1 KiB header is
   inspected for signatures, then the remainder is streamed to a temporary `.part` file with a hard
   200 MiB cap while a SHA-256 digest is computed. The finished file is atomically moved to
   `filesDir/sources/<generated-id>/original.<ext>` and marked read-only. User-supplied names never
   become path segments.
3. Make strong magic bytes authoritative for PDF, PNG, JPEG, WEBP and TIFF. ZIP containers are
   accepted as DOCX or PPTX only when the declared MIME type or extension disambiguates them;
   generic ZIPs are rejected. Text is accepted only when declared `text/plain` or `.txt` and the
   header contains no NUL bytes. Empty, oversized, unsupported and signature-conflicting selections
   map to typed `IntakeRejection` values.
4. Persist intake metadata in an app-private JSON registry (`sources/index.json`) through the
   `SourceStore` contract. Writes are mutex-serialized with an atomic replace and ignore unknown
   keys. Room integration is deferred to P1.2; the interface keeps that swap local.
5. Keep the UI a Compose screen with immutable `FileIntakeUiState`, a ViewModel that runs intake on
   `Dispatchers.IO`, explicit test tags, content descriptions and Material 3 components. The picker
   result is turned into an `IntakeSource` by `SafSourceReader`, which queries only
   `OpenableColumns.DISPLAY_NAME` and `SIZE`.
6. Split responsibilities: `SourceFormat`/`FileSignatureDetector`/`SourceValidator` are pure
   domain logic; `SourceIntakeService` owns the bounded copy, hashing and read-only storage;
   `LocalSourceStore` owns persistence; `FileIntakeViewModel` owns state and cancellation.

## Consequences
- Copying doubles storage for imported sources but guarantees the original stays immutable even if
  the provider URI is revoked, and avoids long-lived URI permissions.
- The 200 MiB cap and 1 KiB signature window are policy values in `IntakePolicy`; later phases can
  tune them per format without touching the service.
- OOXML registration verifies only the ZIP container and declared type, not the package contents.
  Malformed DOCX/PPTX files are accepted at intake and must be rejected by the P0.6/P0.7 parsers.
- There is no duplicate detection or hash-based deduplication yet; importing the same file twice
  creates two registrations.
- Registrations are not yet attached to a project; P1.2/P1.3 will add that association.
- Text detection is heuristic (declared type plus absence of NUL bytes) and does not validate
  encoding.
- The JSON index is a single-writer file suitable for Phase 0; Room replaces it when relational
  queries and migrations are needed.

## Verification sources
- Storage Access Framework overview:
  `https://developer.android.com/training/data-storage/shared/documents-files`
- `ActivityResultContracts.OpenDocument`:
  `https://developer.android.com/reference/androidx/activity/result/contract/ActivityResultContracts.OpenDocument`
- Tests: `:app:testDebugUnitTest` (62 tests), `:app:testDebugScreenshotTestDefaultTestSuite`
  (6 previews), `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:lintDebug`.
