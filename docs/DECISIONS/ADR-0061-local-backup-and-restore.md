# ADR-0061: Local backup and restore

- **Date**: 2026-12-22
- **Status**: Completed (P6.3)
- **Related**: ADR-0022, ADR-0044, `docs/specs/BACKUP_RESTORE.md`, `docs/specs/SETTINGS.md`

## Context

P6.3 requires a local backup archive with a versioned manifest, per-entry
checksums, safe paths, bounded decompression, optional authenticated
encryption, no plaintext API keys, an explicit restore scope and conflict
policy, and rollback when applying a restore fails. The document extraction and
editor storage from earlier phases are not yet complete user-editable project
assets, so P6.3 must not claim to back up data the app does not persist yet.

## Decision

1. **Back up only data the app currently owns.** `BackupScope` supports
   `SETTINGS`, `PROJECTS` and `FULL`. Payloads are the persisted `AppSettings`
   envelope and serializable project records (`id`, `name`, timestamps) from the
   Room repository. Source files, Document IR, review sessions, export files,
   AI key-vault metadata/secrets and caches are excluded and documented as a
   limitation. No plaintext API key can enter an archive.

2. **Use a versioned ZIP container with a manifest.** Format version `1`
   stores `manifest.json` plus one payload per included kind (`settings.json`,
   `projects.json`). The manifest records scope, creation time, app version and
   each payload's path, kind, byte size and lowercase SHA-256. Readers reject
   unknown/newer versions, missing or extra payloads, duplicate or unsafe
   paths, invalid checksums/sizes, non-ZIP input and malformed payload JSON.

3. **Bound all archive input.** Limits cap archive bytes (72 MiB), total
   uncompressed bytes (64 MiB), individual payload bytes (16 MiB), manifest
   bytes (256 KiB) and entry count (16). Reading is streaming and fails with
   typed `BackupFailureReason` values rather than allocating unbounded data.

4. **Optional authenticated encryption without a new dependency.** When the
   user enables encryption, the complete ZIP is encrypted with AES-256-GCM
   using a PBKDF2-HMAC-SHA256 key (120,000 iterations, random 16-byte salt and
   12-byte IV) behind a `UDSB1` magic header and crypto version. Passphrases are
   bounded to 8-256 characters, never persisted or logged, and a wrong
   passphrase/authentication failure is reported as `DECRYPTION_FAILED`. The
   archive format is an application compatibility contract; changing it
   requires a new crypto/format version and migration.

5. **Preview and restore are separate, explicit steps.** `BackupCoordinator`
   validates and decodes the entire archive before touching local state. A
   preview lists the selected restore scope, included settings/project count and
   conflicts (settings present with different values, or an existing project id
   that differs). A restore scope may narrow the archive scope but never widen
   it. If conflicts exist and no policy is supplied, restore returns
   `ConflictsRequireDecision`; the UI requires an explicit skip-existing or
   replace-existing choice. Unconflicted projects are merged with existing
   projects rather than clearing unrelated local projects.

6. **Replace through the repository boundary with rollback.** `BackupDataStore`
   snapshots current data and atomically replaces it (`RepositoryBackupDataStore`
   reads settings and uses a Room transaction across project rows). Before a
   restore the coordinator snapshots the full current state; a failed or
   cancelled apply attempts to restore that exact snapshot under
   `NonCancellable`, reporting whether rollback succeeded. Restore summaries
   report applied/skipped projects and settings honestly.

7. **Expose the flow under Settings using SAF.** A new nested
   `SettingsRoute.BackupRestore` is reachable from a `Data` group in the Settings
   overview. The content-only `BackupRestoreScreen` uses `CreateDocument` for
   archive export and `OpenDocument` for import, bounded archive reads, fixed
   passphrase reveal, progress/loading/error/retry/notice states, preview, scope
   and conflict controls, and honest English/Myanmar copy. Restore actions are
   enabled only for a validated pending archive; successful restores clear the
   pending preview, and non-ZIP files are rejected before preview.

## Verification

- Focused host-JVM tests passed (69 total): `BackupArchiveFormatTest` (10),
  `BackupCoordinatorTest` (12), `BackupRestoreViewModelTest` (15),
  `StudioNavigationStateTest` (22), `RoomProjectRepositoryTest` (8) and
  `StringResourceParityTest` (2).
- Added compiled-but-unexecuted instrumentation tests for the screen and
  overview/navigation, including the backup screen's control wiring, passphrase
  error/reveal, conflict-policy gating, retry, restore-scope selection, summary
  and notice dismissal.
- Screenshot suite passed with 81 previews; added 4 backup previews (default,
  encrypted dark, conflicts, restore summary) plus the navigation backup route
  preview and regenerated the changed Settings overview reference.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug`
  passed (0 errors; 21 warnings and 2 hints elsewhere, none in changed backup
  files).

## Limitations

- Only settings and project records are archived. Source files, Document IR,
  review sessions, revisions, assets/templates, AI credentials and caches are
  not included, and there is no separate encrypted AI credential backup yet.
- No device/emulator is attached: SAF document creation/opening, real Room
  replacement rollback, Compose interactions and Android runtime crypto were
  not executed on-device. Host tests exercise the coordinator and archive format
  with fakes and real JCE crypto.
- Passphrase recovery is impossible by design; losing it makes an encrypted
  archive unrecoverable. Backups are not automatically scheduled or synced.
- Restore replaces project rows only; linked assets and document content do not
  exist in this backup version.
