# Production Verification Report (P6.8)

Date: 2026-12-22. Scope: performance, security and compatibility verification of
the existing production app. This report records what was checked, what was
fixed and what remains unverified. It adds no feature work.

## 1. Audit summary

### Performance

- Audited production work for main-thread blocking, unbounded buffering,
  missing cancellation and app-private file reads.
- **Fixed:** `BackupCoordinator` ran ZIP traversal, JSON encoding/decoding,
  hashing and optional PBKDF2/AES-GCM work on the caller dispatcher, which is
  the main dispatcher in `BackupRestoreViewModel`. It now uses an injectable
  IO dispatcher for `create`, `preview` and `restore` (including rollback).
- **Fixed:** `BackupRestoreScreen` read the selected SAF archive stream on the
  main dispatcher. The bounded read now runs on `Dispatchers.IO` through the
  new pure `readBoundedStream` helper.
- Existing host-JVM coverage already exercises export/import limits, ZIP/XML
  safety, cancellation, bounded page caches, page virtualization, autosave
  debouncing and background job mapping. No production export or parsing path
  is mounted on the main thread in the audited screens.
- No on-device timing, peak-memory or low/mid-range device measurements were
  collected. The existing device probes compile but did not run.

### Security

- Manifest declares no permissions, no services/receivers/providers, one
  non-exported `MainActivity` and only the three launcher `activity-alias`
  entries are exported. No cleartext-traffic or network-security override is
  set, and no network permission, client or dependency exists.
- `allowBackup="false"`, `fullBackupContent="false"`, and
  `data_extraction_rules.xml` excludes the root for both cloud backup and
  device transfer.
- Production logging is limited to `JobWorker`, which logs only the job type
  and exception class name; messages, stack traces and content are not logged.
- Existing suites cover keystore vault redaction/fail-closed behaviour,
  backup archive checksum/path/size limits and optional authenticated
  encryption, DOCX/PPTX XXE/zip-bomb/path traversal limits, intake signature
  checks, font import limits and cache symlink safety.
- **Fixed:** app-private JSON index/summary reads had no size bound before
  being fully read: `LocalSourceStore` (now 4 MiB limit, reports its existing
  unreadable-index error), `ExportDestinationStore` (now 64 KiB limit, reads
  as not set), `LocalOcrLanguagePackRepository` (now 1 MiB limit, loads as
  empty) and `LocalExtractionResultStore.latestForSource` (now skips summary
  files over 1 MiB).
- **Added:** `ProductionConfigAuditTest` guards the manifest least-privilege
  configuration, backup/data-extraction rules and pinned dependency versions.

### Compatibility

- Build configuration: `compileSdk` 37.1, `targetSdk` 37, `minSdk` 26,
  Java 17 source/target, Compose + Material 3, Room schema unchanged.
- `:app:assembleDebug`, `:app:assembleRelease` and
  `:app:assembleDebugAndroidTest` passed. Release build includes
  `lintVitalRelease`.
- `:app:lintDebug` passed with 0 errors. The 23 remaining warnings/hints are
  pre-existing (`PluralsCandidate` 9, `NewerVersionAvailable` 5,
  `GradleDependency` 3, `AutoboxingStateCreation` 2, `UnusedResources` 2,
  `AndroidGradlePluginVersion` 1, `ObsoleteSdkInt` 1); none are in
  P6.8-changed files, and there are no `NewApi` errors.
- No dynamic dependency versions exist in `gradle/libs.versions.toml` (now
  guarded by `ProductionConfigAuditTest`). No dependency was added or
  changed.
- App Bundle language splitting remains disabled so both English and Myanmar
  resources ship; English/Myanmar resource parity remains covered by
  `StringResourceParityTest`.

## 2. Tests added or updated

- New `BoundedArchiveReaderTest` (5): exact-limit read, empty stream, over
  limit, IO failure mapping and negative limit rejection.
- `BackupCoordinatorTest` (+1, 13 total): verifies create, preview and restore
  run on the injected IO dispatcher thread.
- `LocalSourceStoreTest` (+1, 5 total): oversized index reports
  `SourceStoreException`.
- `ExportDestinationStoreTest` (+1, 7 total): oversized stored data reads as
  not set.
- `LocalOcrLanguagePackRepositoryTest` (+1, 15 total): oversized index loads
  as empty.
- `LocalExtractionResultStoreTest` (+1, 7 total): latest lookup skips an
  oversized valid summary file.
- New `ProductionConfigAuditTest` (3): manifest permissions/exported
  components/backup/cleartext config; backup and device-transfer exclusions;
  pinned dependency versions.

## 3. Commands and results

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest `
  --tests "com.universaldocumentstudio.app.audit.*" `
  --tests "com.universaldocumentstudio.app.data.backup.*" `
  --tests "com.universaldocumentstudio.app.data.intake.LocalSourceStoreTest" `
  --tests "com.universaldocumentstudio.app.data.storage.ExportDestinationStoreTest" `
  --tests "com.universaldocumentstudio.app.data.ocr.LocalOcrLanguagePackRepositoryTest" `
  --tests "com.universaldocumentstudio.app.data.extraction.LocalExtractionResultStoreTest" `
  --tests "com.universaldocumentstudio.app.ui.settings.BackupRestoreViewModelTest" `
  --console=plain
```

Result: BUILD SUCCESSFUL; 83 tests across 9 suites, 0 failed, 0 errors,
0 skipped.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug --console=plain
```

Result: BUILD SUCCESSFUL (lint: 0 errors; 23 pre-existing warnings/hints,
none in P6.8-changed files).

```powershell
.\gradlew.bat :app:testDebugScreenshotTestDefaultTestSuite --console=plain
```

Result: BUILD SUCCESSFUL; all 97 existing previews validated, no reference
changed.

## 4. Unverified items and limitations

- No device or emulator that permits the Compose test host was available, so
  instrumentation tests compiled but did not run. Compose/SAF/WorkManager/
  Keystore/Room runtime behaviour remains device-unverified.
- On-device performance measurements (parse time, peak memory, page render
  time, cancellation latency, large-image handling, export time on low/mid
  range Android devices) were not collected. Host-JVM tests verify functional
  bounds and dispatcher usage only; no timing or memory numbers are claimed.
- There is no continuous benchmark dashboard or timing-regression gate. The
  full `:app:testDebugUnitTest` suite still has the known pre-existing
  `PdfExportEngineTest`/`TableEditorTest` failures and environment OOM, so it
  is not reported as passing.
- Static configuration tests prove the checked files, not merged release
  manifests or runtime behaviour.
