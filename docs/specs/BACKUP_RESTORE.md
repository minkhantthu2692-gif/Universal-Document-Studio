# Backup and Restore

## Backup types
1. Project backup: selected project(s), assets, document IR, revisions.
2. Settings backup: appearance, language, editor preferences, path references where portable.
3. Full local backup: selected projects + settings + templates.
4. AI credential backup: separate optional encrypted archive only.

## Archive
- Versioned manifest.
- Checksums per entry.
- Safe relative paths only.
- Compression limits and archive-bomb protection.
- Optional authenticated encryption using a reviewed standard/library.
- No plaintext API keys.
- Do not include temporary caches by default.

## Restore flow
Choose archive → validate → show contents and conflicts → choose restore scope → stage into temporary location → verify → commit → report results.
Never silently overwrite existing projects. Support rollback on failed restore.

## Implementation status (P6.3)
P6.3 implements local backup and restore for the data currently persisted by the app: settings and project records. The Settings overview now has a `Data` group leading to the content-only backup screen, which exports/imports through Storage Access Framework and offers `SETTINGS`, `PROJECTS` and `FULL` scopes, optional passphrase encryption, archive preview, restore-scope narrowing, explicit conflict policy (skip existing or replace existing), summary and rollback reporting. See ADR-0061.

Implemented details:
- Version 1 ZIP container with `manifest.json`, payload checksums, safe relative paths, hard entry/byte limits and streaming reads.
- Optional AES-256-GCM envelope keyed with PBKDF2-HMAC-SHA256 (120,000 iterations); passphrases are never persisted or logged, and decryption failures are typed.
- Preview reports selected scope, settings/project inclusion and conflicts. Conflicts require an explicit policy before restore; restoring merges into existing projects rather than clearing unrelated ones, and a failed or cancelled apply attempts to restore the previous full snapshot under `NonCancellable`.
- No plaintext API keys, source files, Document IR, review sessions, export caches or AI key-vault contents are included. There is no separate encrypted AI credential backup, scheduled backup, cloud sync or automatic backup.

Limitations: SAF flows, Room rollback and runtime Compose/crypto behavior remain device-unverified; archives without their passphrase cannot be recovered.

P6.4 adds an optional default export folder from Settings → Storage & Files. When that SAF folder is available, backup export writes the archive directly into it and still falls back to the `CreateDocument` picker when no folder is set, access is revoked or the grant cannot be used. The destination is stored outside `AppSettings` and is not part of backups (ADR-0062).
