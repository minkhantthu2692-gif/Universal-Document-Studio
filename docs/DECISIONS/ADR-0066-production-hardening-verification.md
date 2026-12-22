# ADR-0066: Production performance, security and compatibility verification

- **Date**: 2026-12-22
- **Status**: Completed (P6.8)
- **Related**: ADR-0061, ADR-0062, ADR-0063, ADR-0065, `docs/specs/PERFORMANCE.md`, `docs/SECURITY_PRIVACY.md`, `docs/TESTING/TEST_STRATEGY.md`, `docs/TESTING/PRODUCTION_VERIFICATION.md`

## Context

P6.8 is the final Phase 6 task: verify performance, security and compatibility
of the existing production surfaces and fix only real gaps found by the audit.
No device that permits the Compose test host was available, so verification is
limited to host-JVM tests, static configuration checks, the debug and release
builds and lint; on-device measurements remain unverified.

The audit checked main-thread work, unbounded reads, manifest permissions and
exported components, backup and data-extraction rules, network and cleartext
configuration, dependency version pinning, logging of sensitive data and API
level/build compatibility. Existing coverage already held for manifest
permissions (none), backup exclusions, ZIP/XML safety, keystore handling,
export limits and cancellation. The audit found three real gaps:

1. `BackupCoordinator` ran archive ZIP traversal, JSON encoding/decoding,
   hashing and optional PBKDF2/AES-GCM encryption on the caller's dispatcher.
   The production `BackupRestoreViewModel` calls it from `viewModelScope`,
   which is the main dispatcher.
2. `BackupRestoreScreen` read the user-selected SAF backup archive on the main
   dispatcher before previewing it.
3. Several app-private JSON index/summary reads (`LocalSourceStore`,
   `ExportDestinationStore`, `LocalOcrLanguagePackRepository`,
   `LocalExtractionResultStore`) had no file-size bound, so a corrupt or
   unexpectedly large local file could be read fully into memory.

## Decision

1. **Dispatch backup archive work off the caller dispatcher.**
   `BackupCoordinator` takes an injectable `ioDispatcher` (default
   `Dispatchers.IO`) and runs `create`, `preview` and `restore`, including
   rollback, inside `withContext(ioDispatcher)`. Snapshot data stores keep
   their own IO dispatch. Cancellation and exact-snapshot rollback behaviour
   are unchanged.
2. **Use one bounded archive stream reader.**
   `data.backup.readBoundedStream` reads an `InputStream` up to the existing
   `BackupLimits.MAX_ARCHIVE_BYTES` and returns a typed success, too-large or
   failed result. `BackupRestoreScreen` opens the SAF stream and calls it
   inside `withContext(Dispatchers.IO)`.
3. **Bound app-private index and summary reads.**
   `LocalSourceStore` rejects an index over 4 MiB with `SourceStoreException`
   (its existing unreadable-index path); `ExportDestinationStore` reads an
   over-64 KiB file as "not set"; `LocalOcrLanguagePackRepository` loads an
   over-1 MiB index as empty (its existing corrupt-index behaviour); and
   `LocalExtractionResultStore.latestForSource` skips summary files over
   1 MiB. Valid data and write formats are unchanged.
4. **Pin security and reproducibility configuration with static tests.**
   `ProductionConfigAuditTest` checks that the manifest declares no
   permissions or non-launcher exported components, that backup and
   device-transfer rules exclude all app data, that cleartext/network security
   overrides are absent, and that `libs.versions.toml` has no dynamic version
   ranges.

No dependency, permission, network access, schema, preference, UI layout,
English/Myanmar copy or export format changed.

## Verification

- Focused host-JVM tests passed (83 tests across 9 suites, 0 failed, 0 skipped):
  `BackupArchiveFormatTest` (10), `BackupCoordinatorTest` (13),
  `BackupRestoreViewModelTest` (18), `BoundedArchiveReaderTest` (5),
  `ExportDestinationStoreTest` (7), `LocalExtractionResultStoreTest` (7),
  `LocalOcrLanguagePackRepositoryTest` (15), `LocalSourceStoreTest` (5) and
  `ProductionConfigAuditTest` (3).
- `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`
  and `:app:lintDebug` passed. Lint reported 0 errors and the same 23
  pre-existing warnings/hints (plurals candidates, dependency/version
  updates, autoboxing, unused resources, SDK/plugin updates); none are in
  P6.8-changed files.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the existing 97
  previews and no reference changes.
- The full `:app:testDebugUnitTest` suite was not run because the known
  pre-existing `PdfExportEngineTest`/`TableEditorTest` failures and
  environment OOM remain. Instrumentation tests compiled but were not run
  because no device/emulator accepts the Compose test host.

## Consequences and limitations

- Backup creation, preview and restore no longer block the main thread in
  production callers; the backup ViewModel and screen behaviour is otherwise
  unchanged.
- Corrupt oversized local index/summary files degrade through existing
  failure, empty-state or skip paths instead of unbounded reads.
- Static configuration tests guard against permission, backup, export and
  dependency-range regressions but do not prove runtime behaviour.
- On-device performance (parse/render/export timing, peak memory, cancellation
  latency, low/mid-range device behaviour), real Keystore, SAF, WorkManager,
  TalkBack, large text and process-death recovery remain unverified. No
  continuous performance benchmark or timing regression gate exists.
