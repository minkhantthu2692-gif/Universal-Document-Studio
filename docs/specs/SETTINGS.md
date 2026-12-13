# Settings and Personalization Specification

## Sections
1. Appearance
2. Language
3. Editor
4. AI & Providers (optional)
5. Storage & Files
6. OCR & Languages
7. Fonts
8. Backup & Restore
9. Cache
10. Privacy
11. About / Diagnostics

## Appearance
- App icon preview / supported icon variants.
- Shape profile: balanced, rounded, expressive.
- Motion profile: system, reduced, expressive.
- Theme: system, light, dark.
- Wallpaper dynamic color when available.
- Custom Material palette.
- Pure-color palette.
- Live theme preview; Apply/Cancel/Reset.

## Language
- English and Myanmar UI.
- Language change applies without restarting where feasible; otherwise explain restart requirement.
- Content language is independent from app UI language.
- Unicode-first text storage.

## File paths
- Show app-private project storage usage.
- Let user choose import/export folders through SAF where supported.
- Avoid raw filesystem paths that the app cannot access.
- Provide per-project asset location and export destination controls.
- Handle revoked URI permissions gracefully.

## Cache management
- Separate regenerable caches from project assets and originals.
- Show cache categories and sizes.
- Clear only selected cache categories.
- Never delete originals, user projects or OCR model packs through a generic “clear cache” action.
- Rebuild thumbnails/previews after clearing.

## Font system
- List bundled/system/imported fonts.
- Preview English and Myanmar sample text.
- Show font metadata and licensing/source where known.
- Support font fallback and missing-font warnings.
- Imported fonts remain local and are not silently embedded into exports.
- Export font embedding only when licensing permits.

## Backup and restore
- Local backup archive with manifest, schema version, checksums and optional encryption.
- Include project data, settings, templates and selected assets based on user choice.
- API keys excluded by default.
- Separate explicit encrypted AI credential backup with passphrase confirmation.
- Validate archive before restore; preview contents; detect conflicts; never overwrite without confirmation.
- Support restore rollback or staging before commit.

## Implementation status (P0.9)
No settings screen or persisted preference exists yet. Theme and shape options are preview-only, and the app follows the system locale. Phase 1 and Phase 6 own these sections.
