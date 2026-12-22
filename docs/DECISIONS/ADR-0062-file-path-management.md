# ADR-0062: File path management and default export destination

- **Date**: 2026-12-22
- **Status**: Completed (P6.4)
- **Related**: ADR-0022, ADR-0044, ADR-0061, `docs/specs/SETTINGS.md`, `docs/specs/BACKUP_RESTORE.md`

## Context

P6.4 requires visible app-private storage usage, user-chosen SAF folders for
import/export where supported, no raw filesystem paths, per-project asset
controls and graceful handling of revoked URI permissions. Projects currently
persist only names and timestamps, folder import is not implemented, and raw
shared-storage paths are inaccessible without broad permissions. The feature
must report those limits instead of presenting decorative controls.

## Decision

1. **Measure only app-private storage.** `FileStorageUsageProvider` walks known
   app-private roots on an IO dispatcher with cancellation checks, symlink
   skipping and saturated size accounting. Usage is grouped into sources,
   extracted content, review sessions, OCR packs, AI data, project database,
   app settings, other app files and regenerable cache. Cache stays a separate
   category so later cache management never treats it as project data. No
   shared storage, other apps or raw paths are inspected or surfaced.

2. **Keep SAF state outside settings and backups.** The default export folder is
   a persistable SAF tree URI stored in its own versioned app-private JSON file
   (`datastore/export_destination.json`), not in `AppSettings` and not in backup
   archives. `ExportDestinationStore` validates `content://` input, bounds the
   URI/folder name and treats malformed or unsupported data as not set. Raw
   paths and URIs stay in the data layer; UI state exposes only `NotSet`,
   `Available(folderName?)` or `PermissionRevoked(folderName?)`.

3. **Request only system-picker grants and fail honestly.** Folder selection
   uses the SAF tree picker and persists only the read/write grant returned by
   the system. Access is rechecked before use, and revoked grants are shown as
   an actionable state rather than silently writing elsewhere. Removal clears
   the saved destination and releases the persisted grant when possible.

4. **Reuse the destination for backups with picker fallback.** When the default
   destination is available, backup export creates the archive directly through
   SAF, using a sanitized bounded file name and deleting a partially created
   document on write failure. If no destination is set, access is revoked or the
   grant cannot be used, the existing `CreateDocument` picker remains the
   fallback. Non-IO write failures refresh destination state before falling
   back; IO failures remain typed write errors.

5. **Expose a content-only Storage & Files screen.** A nested
   `SettingsRoute.StorageFiles` under the Settings `Data` group shows app-private
   usage with loading/error/retry states, the default export folder with
   choose/change/remove actions and distinct available/revoked/not-set states,
   and a limitations card. EN/Myanmar strings and live-region error feedback are
   provided. Per-project asset folders and folder import are not implemented
   because the domain has no asset model or folder-import contract yet; the UI
   states this explicitly. Backup copy points the user to this section.

## Verification

- Focused host-JVM tests passed (63 total): `FileStorageUsageProviderTest` (2),
  `ExportDestinationStoreTest` (6), `AndroidStorageHelpersTest` (3),
  `StorageFilesViewModelTest` (10), `BackupRestoreViewModelTest` (18),
  `StudioNavigationStateTest` (22) and `StringResourceParityTest` (2).
- Added compiled-but-unexecuted `StorageFilesScreenTest` (6) and updated
  `SettingsOverviewScreenTest` and `StudioNavigationShellTest`.
- Screenshot suite passed with 86 previews: 3 Storage & Files previews, a
  navigation Storage & Files preview and a backup destination-hint preview were
  added; 4 backup references and 2 navigation Settings references were
  regenerated for the destination hint/row.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:lintDebug`
  passed (0 errors; 21 warnings and 2 hints elsewhere, none in P6.4 files).

## Limitations

- No device/emulator is attached: SAF picker grants, persisted URI permission
  checks, direct document writes, revocation recovery and Compose interactions
  were not executed on-device.
- Per-project asset locations and folder import are not available; projects
  currently store only names and timestamps.
- Only backup export currently consumes the default export folder. Other export
  flows still use their own destination handling until those flows are wired.
- Usage is an app-private file measurement only; shared storage and other apps
  are excluded, and cache clearing remains a later task.
