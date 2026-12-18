# ADR-0049: Android Keystore-backed API key vault (P5.1)

- Status: Accepted
- Date: 2026-12-18
- Related: ADR-0001, ADR-0022, `docs/specs/AI_BYOK.md`, `docs/SECURITY_PRIVACY.md`, `docs/specs/BACKUP_RESTORE.md`

## Context

Phase 5 is optional BYOK AI, and AI setup must never be required for import,
extraction, editing or export. The baseline requires API keys to be encrypted
at rest with Android Keystore-backed encryption and never logged, persisted in
plaintext or exported by default. P5.1 supplies only the secure credential
storage boundary; provider adapters, model catalogs, multiple-key selection
rules, health checks, usage guardrails and any AI settings UI belong to later
Phase 5 and UI.10 tasks. No network code, dependency or database schema is
allowed in this task.

## Decision

1. **Replaceable, Compose-free domain contract.** `domain.ai.ApiKeyVault`
   exposes a non-secret metadata `Flow<List<ApiKeyCredential>>`, `save`,
   `reveal` and `delete` with typed outcomes instead of exceptions for expected
   failures. `ApiKeyCredential` contains only credential id, provider id,
   user label, creation time and update time. Health status, last-tested time
   and default selection are deliberately absent until real state exists in
   P5.4/P5.6, so no placeholder field is shown or persisted. Every provider can
   hold multiple independent credential records; default-key selection is a
   later task.

2. **Secrets cannot leak through formatting.** `ApiKeySecret` wraps the raw
   string, redacts `toString()` as `ApiKeySecret(***)`, exposes only a masked
   display hint (`••••` plus the last four characters for keys of at least
   twelve characters, otherwise `••••`), copies UTF-8 bytes for encryption and
   copies characters for validation. Validation rejects empty secrets, keys
   longer than 4,096 bytes and any character outside printable ASCII
   `0x21..0x7E`, so spaces, newlines, control characters and non-ASCII input
   cannot become authorization-header injection. Labels are trimmed, bounded
   to 80 printable characters and reject control characters. Provider ids are
   lowercase stable identifiers (`[a-z0-9][a-z0-9._-]{0,63}`); credential ids
   accept `[A-Za-z0-9][A-Za-z0-9._-]{0,99}` and are generated as UUIDs when
   the caller omits one. Error messages never include secret values.

3. **AES-256-GCM through Android Keystore.** `data.ai.SecretCipher` is the
   replaceable encryption boundary. `data.ai.AndroidKeystoreSecretCipher`
   creates a non-exportable AES-256 key lazily under alias
   `uds.ai.api_key_vault.v1` with `PURPOSE_ENCRYPT | PURPOSE_DECRYPT`, GCM,
   no padding, randomized encryption (Keystore-supplied random IV) and no
   per-operation user-authentication requirement, so a later user-approved
   request can use the credential in the background. Sealed payloads carry the
   `UDSK` magic, format version 1, IV length (12-16 bytes) and IV before the
   ciphertext and 128-bit GCM tag. `open` never creates a key: if the Keystore
   entry is missing, decryption fails with a typed unavailable result instead
   of generating a key that cannot decrypt old records. Tampered or malformed
   payloads fail with typed authentication or format failures.

4. **Atomic, app-private file storage with fail-closed index.**
   `data.ai.FileApiKeyVault` stores a versioned JSON index
   (`credentials.json`, 1 MiB limit) and one sealed blob per credential under
   `secrets/<uuid>.enc`. A save validates input, seals the secret, writes the
   blob via a synced temporary file and atomic move, rewrites the index
   atomically and only then deletes the previous blob; the index is the commit
   point. Updating an existing credential id preserves its creation time,
   resets the updated time to the current clock (never backwards) and replaces
   the secret. A credential limit of 128 records bounds metadata growth.
   Blank, malformed, duplicate-id, invalid-field, oversized or unsupported-
   version indexes fail closed: metadata reads as empty and save/reveal/delete
   return storage failures without overwriting or deleting any stored file.
   Unreferenced blobs and stale temporary files are cleaned only after a valid
   load; a corrupt index never triggers cleanup. Blob names are re-validated
   and resolved inside `secrets/` to block path traversal.

5. **Backup, export and logging remain closed by default.** The app manifest
   already disables backup (`allowBackup=false`, `fullBackupContent=false` and
   data-extraction rules exclude root), so vault files are excluded from
   normal backup. No plaintext or encrypted credential export API is added;
   explicit passphrase-encrypted export belongs to the backup task. No
   logging, analytics or exception text includes secrets.

6. **Tests split by platform.** Host-JVM tests verify model validation,
   secret redaction/masking, the index codec and the vault with a test-only
   AES-GCM `SecretCipher` (round trip, update/replacement, multiple keys per
   provider, restart persistence, delete, invalid-input rejection, cipher
   failure, tampered/missing blobs, unavailable cipher, corrupt/unsupported
   index fail-closed behavior, orphan cleanup, credential limit and negative
   clock). An instrumented test compiles for the real Android Keystore cipher
   and vault integration; it requires a device or emulator and is not executed
   when none is attached.

7. **No UI, provider, network or dependency.** There is no AI settings screen,
   provider adapter, model catalog, health check, usage guardrail or
   navigation change. No new dependency, Room schema, Document IR schema or
   manifest permission is added. `FileApiKeyVault.create(context)` is the
   future production factory; nothing calls it yet, so AI remains absent from
   the working app.

## Consequences

- API keys have a tested, Keystore-encrypted storage boundary that later Phase
  5 and UI.10 tasks can consume without storing plaintext or logging secrets.
- Device-specific Keystore behavior (key generation, IV handling, StrongBox
  absence, key loss after restore) is compile-verified only until the
  instrumented suite runs on a device or emulator.
- Multiple keys per provider are structurally supported, but selecting a
  default key, health/status metadata, model discovery, request previews,
  usage guardrails and encrypted credential backup remain later tasks.
- A corrupt index currently surfaces as an empty metadata list to Flow
  collectors while writes and reveals fail closed; a future UI must show that
  storage failure honestly rather than claiming there are no credentials.
