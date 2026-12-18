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

## Implementation status (P5.1)
The P5.1 key vault stores encrypted API keys in app-private storage that is excluded from normal backup, but no credential backup/export or restore flow exists yet. Phase 6 owns this specification; any credential export must be explicit, opt-in and encrypted.
