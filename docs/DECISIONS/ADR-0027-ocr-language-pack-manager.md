# ADR-0027: Local OCR language-pack manager (P2.5)

- Status: Accepted
- Date: 2026-12-15

## Context

P0.8 identified a candidate Myanmar payload (`tessdata_fast/mya`, 4.64 MB, Apache-2.0) but no
language-pack manager existed. `docs/specs/OCR_LANGUAGE_PACKS.md` and `AGENTS.md` require versioned,
checksummed, license-reviewed model packs that install atomically only after integrity and
compatibility checks, stay local, remain usable offline, can be updated or removed with a warning
when a project depends on them, and never download from an unreviewed source. P2.5 is limited to the
local contract and manager: no OCR engine, no document parsing, no downloader, no UI, no cloud/AI,
no editing or export, no Room schema change and no new dependency.

## Decisions

1. **Keep the contract Compose-free and Android-framework-free.** `domain.ocr.OcrLanguagePackRepository`
   exposes a `Flow` of installed packs plus `install`, `remove`, `updateStatus`, `verify` and
   `isOfflineAvailable`. The only Java types are `java.io.File` for a caller-supplied local payload,
   matching the P2.4 image boundary; no Android or Compose type crosses it.
2. **Model auditable pack metadata.** `OcrLanguagePackManifest` carries `packId`, `language`
   (BCP-47 tag plus ISO 15924 script), `engine`, a monotonic `versionCode` plus `versionLabel`,
   `byteSize`, a lowercase SHA-256 `checksum`, `source` (origin, license name/optional URL) and
   `minAppVersionCode`. Value types validate ids, checksums and positive limits in construction, and
   `OcrPackId` is restricted to a filesystem-safe pattern so it can name a payload file.
3. **Trust bytes, not metadata or provenance.** `install` takes a local `File` and re-checks app
   compatibility, exact byte size and SHA-256 before committing anything; the manifest is never
   trusted on its own. A future downloader must write to a caller-owned staging file and use this
   same install path, so a network or unreviewed source cannot bypass verification. This task ships
   no downloader and no pack.
4. **Store in app-private storage with an atomic commit.** `data.ocr.LocalOcrLanguagePackRepository`
   uses `files/<packId>-<first-16-hex-of-sha256>.pack` for payloads, `staging/` for in-flight copies
   and a versioned `pack-index.json` envelope. An install streams and hashes the source into
   `staging/`, moves the verified payload into `files/` atomically (`ATOMIC_MOVE`, fallback
   `REPLACE_EXISTING`), then rewrites the index atomically with kotlinx.serialization. The index is
   the commit point; the previous payload is deleted only after the index commit.
5. **Report typed outcomes instead of throwing expected failures.** Install returns `Installed`
   (with the replaced pack) or `Rejected(reason)` for incompatible version, missing/not-a-file
   source, size mismatch, checksum mismatch and I/O failure. Removal returns `Removed`, `NotFound` or
   `BlockedByDependents`. Update status returns not installed/up-to-date/update available/installed
   newer; verification returns verified/not installed/corrupted. Messages never include payload
   bytes.
6. **Warn on project dependencies without a schema change.** A caller-supplied
   `OcrPackDependencyChecker` reports projects that use a pack. `remove` is blocked and returns the
   dependents unless `OcrPackRemoveRequest.allowDependents` confirms the warning. Projects are not
   yet linked to packs; the default checker reports none, so no Room column or migration is added
   here.
7. **Make offline availability explicit and verifiable.** Installed payloads live on-device, so a
   pack is offline-available once its file is present at the expected size; `verify` re-hashes the
   payload to detect tampering or truncation. No remote health or availability is claimed.
8. **Be cancellable and path-safe.** Copying checks coroutine cancellation per chunk and deletes the
   temporary file on cancellation or failure, leaving no partial install. Stale `*.tmp` files are
   cleared on load. Pack ids are pattern-restricted and resolved payload paths are checked to stay
   inside `files/`; intact differing payloads are never overwritten.
9. **Add no dependency, engine, UI or strings.** The manager uses `java.io`, `java.nio.file`,
   `MessageDigest`, existing kotlinx.serialization and coroutines. No OCR engine, download source,
   document parser, Compose surface, Room change or Android resource is added.

## Consequences

- P2.6 (English) and P2.7 (Myanmar) can depend on an installed pack through `OcrLanguagePackRepository`
  without changing storage; the engine work and any download UX remain separate, review-gated tasks.
- Because the payload move precedes the index commit, a crash between them can orphan a verified
  payload; this is preferred over an index that references missing or mismatched bytes. A corrupt
  index falls back to an empty install list and leaves orphan files, so recovery is manual for now.
- Compatibility is a single monotonic `versionCode` comparison against a caller-injected app version
  code; the repository performs no Android version lookup itself.
- No real pack is bundled or downloaded, so source/license review, checksum pinning of an actual
  payload and download/import UX remain future work. The `tessdata_fast/mya` candidate is still only
  a candidate.
- The manager is host-JVM tested; no instrumented test or on-device storage/flush measurement is
  claimed.

## Verification

- `:app:testDebugUnitTest`: 348 tests passed (322 baseline + 26 OCR: 7 model, 5 index-codec, 14
  repository). Focused checks: compatible install with offline availability, checksum failure, size
  mismatch, incompatible minimum app version, missing source, atomic replacement and old-payload
  removal, identical reinstall reuse, removal with index persistence, dependency-blocked removal
  until confirmed, unknown removal, cancellation with no partial install, tampered-payload
  verification, update status and corrupt-index recovery.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the 18 existing previews unchanged.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and 8 existing warnings.
- Release APK: 11,018,825 B (+32,768 B from P2.4); no dependency, module or Room schema change
  (143 modules). `androidx.graphics.path` remains the only native library.
