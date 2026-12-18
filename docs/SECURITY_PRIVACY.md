# Security and Privacy Baseline

- API keys encrypted at rest using Android Keystore-backed key encryption.
- Never log secrets, authorization headers or full private document content.
- AI data transfer is opt-in per action with scope preview.
- API credentials excluded from normal backup.
- Separate encrypted credential backup with explicit passphrase flow.
- SAF for user-selected files; least-privilege access.
- Validate MIME type, extension and actual file signature where possible.
- Protect ZIP/XML parsers against zip bombs, path traversal, oversized entries and malformed XML.
- Keep originals immutable.
- Avoid analytics containing document text, filenames or sensitive metadata.
- Clear temporary files safely after jobs finish or are cancelled.
- Document provider data handling differences to users.

## Implementation status (P5.4)
- Implemented: least-privilege SAF intake, MIME/signature checks, app-private immutable originals with SHA-256, ZIP/XML safety limits with typed errors in the DOCX/PPTX spikes, and the Keystore-backed API key vault (`domain.ai`, `data.ai`): AES-256-GCM keys never leave Android Keystore, secrets are never persisted or logged in plaintext, validation rejects whitespace/control/non-ASCII keys, corrupt metadata indexes fail closed, and vault files are excluded from backup by the existing manifest/rules. The P5.2 provider adapter contract passes keys only at call time through `AiProviderAuth` with a redacted `toString`, bounds request content and timeout, and requires short control-free error messages that contain no secrets (ADR-0050). The P5.3 model catalog cache (`data.ai.FileAiModelCatalogStore`) stores only provider ids, optional API version, discovered model metadata, user-entered model ids, favorites, recent ids and timestamps in a versioned bounded JSON file; it contains no credentials, secrets or document content, validates and bounds decoded data, fails closed to empty state on corrupt/oversized/unsupported files, and is excluded from backup by the existing whole-root extraction rules (ADR-0051). P5.4 extends the encrypted key vault with per-provider default selection and label rename on metadata only: selecting, clearing or renaming never decrypts, replaces or logs a secret, duplicate defaults per provider fail closed, deleting a default promotes no other key silently, and the version 2 index still reads version 1 files (ADR-0052).
- Not implemented: concrete AI provider clients/adapters and network transfer, health/status diagnostics, AI UI, encrypted credential backup/export, request preview and redaction, cache cleanup jobs and analytics policy. No network code exists yet, so none of the transfer/retention rules are exercised. Real Keystore behavior is device-unverified because no device was attached for the instrumented test.
- The rich text and OCR spikes store no documents, keys or personal data and add no network access.
