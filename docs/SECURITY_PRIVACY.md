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
