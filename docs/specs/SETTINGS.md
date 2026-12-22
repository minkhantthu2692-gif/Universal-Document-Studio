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

## Implementation status (P6.1 and P6.2)
The persisted settings foundation exists: `domain.settings.AppSettings`/`SettingsRepository` and a Preferences DataStore implementation with a versioned JSON envelope (schema version 1). It stores theme mode, dynamic color, shape profile, app icon variant, motion profile, sound effects, haptics and notification preferences with typed defaults and safe fallback for corrupt or unsupported data.

P6.1 adds `AppIconVariant` (`STUDIO`, `MIDNIGHT`, `PAPER`, default `STUDIO`) as an additive schema-1 field, adaptive/monochrome preview assets, three manifest launcher aliases and a safe enable-target-first/rollback `AndroidAppIconSwitcher` that explains launcher caching limits. P6.2 honors the existing `MotionPreference` (`SYSTEM`, `REDUCED`, `EXPRESSIVE`, default `SYSTEM`) without a schema change: `ui.theme` maps it to Material standard/expressive/reduced-snap motion schemes and forces reduced motion when the system animator scale is zero or invalid. `StudioApp` applies persisted theme mode, dynamic color, shape and motion, and navigation transitions follow the active scheme.

`AppearancePreferencesViewModel` and content-only `AppearancePreferencesScreen`/`AppearancePreferencesRoute` implement isolated draft previews, Apply persisting only appearance fields, Cancel, Reset, typed load/save errors and retryable launcher refresh failure, with English/Myanmar strings. The route is reachable from the Settings destination added in UI.2; UI.11 completed the theme/dynamic-color controls and live preview described below. Launcher behavior and Compose interactions remain device-unverified.

P6.7 adds the persisted app language preference and in-app selector; see the
  P6.7 status below. Sound, haptics and notification flags are stored ahead of the features that will honour them. Custom/pure-color palettes, editor, privacy and about
  sections remain unimplemented and belong to later phases. Backup and restore
  is implemented in P6.3, file path/storage controls in P6.4, cache
  management in P6.5, the font manager in P6.6 and app localization in P6.7 as
  described below. See ADR-0022, ADR-0059, ADR-0060, ADR-0061, ADR-0062,
  ADR-0063, ADR-0064 and ADR-0065.

## Implementation status (P6.7)
App UI language is now selectable in Settings. `domain.settings.LanguagePreference` (`SYSTEM`, `ENGLISH`, `MYANMAR`, default `SYSTEM`) is stored additively as `AppSettings.language` in schema-1 settings; legacy data without the field keeps other settings, unknown values fall back and backups include the field. A nested content-only `SettingsRoute.Language` screen (`SETTINGS_LANGUAGE`) is listed under the Settings `Personalization` group next to Appearance and returns to the overview with Back. `LanguageSettingsViewModel` observes persisted settings, saves only the language field when a radio row is chosen, stores immediately (no draft/Apply because the change applies right away), preserves unrelated settings and exposes loading/error/retry plus saving/save-error states with English and Myanmar copy. `ui.localization.ProvideAppLanguage` wraps the app root and provides Android `Resources` from a locale-overridden configuration context through Compose `LocalResources`; app-owned strings, plurals and format arguments switch without restarting, `SYSTEM` follows the device language (other device languages fall back to English), and document text, files, Document IR and export content keep their own language. The screen states that changes apply right away and that document text keeps its own language. App Bundle language splitting is disabled so both resource sets ship in every distribution. Localization covers Compose app-owned resources only: launcher label, notifications, system pickers and platform-formatted sizes/dates still follow the device locale, and there is no `localeConfig`/system per-app language registration. On-device runtime behavior remains device-unverified (the Compose instrumentation run hung on the attached MIUI device).

## Implementation status (P6.6)
A `Fonts` row in the new Settings `Content` group opens the nested content-only `SettingsRoute.Fonts` screen (saved/restored as `SETTINGS_FONTS`). `AndroidFontCatalog` lists platform built-in aliases (no bundled fonts), app-private imported TTF/OTF files and API 29+ system fonts (older APIs show an honest unavailable state). Imported fonts use SAF `content://` streams only, are limited to 16 MiB and 32 files, bounded-inspected for TTF/OTF signatures and metadata, SHA-256 deduplicated, stored atomically under `filesDir/fonts/imported`, verified on listing (corrupt files are skipped and counted) and removable only by imported ID. The bounded `SfntFontInspector` reads `head`/`name`/`OS/2`/`cmap` with representative Latin `U+0041` and Myanmar `U+1000` coverage probes; embedding is conservative (`RESTRICTED` for restricted fsType bits or bitmap/outline-only usage, `PERMITTED` only for `fsType == 0`, otherwise `UNKNOWN`). System entries derive labels from file/style because Android exposes no family name, keep coverage/license unknown and embedding restricted, and expose no raw paths. The screen shows EN/Myanmar previews, metadata, warnings for missing scripts/unknown coverage/restricted embedding/missing preview files, loading/error/retry, import/removal progress, limit notice, live-region notices/messages, an `AlertDialog` removal confirmation, EN/Myanmar copy and test tags. Fonts are catalog/preview only: they are not applied to the editor, export embedding is not implemented, and no export may embed silently. Focused host-JVM tests passed (59 total, including `SfntFontInspectorTest` 13, `ImportedFontLibraryTest` 10, `FontsViewModelTest` 12, `StudioNavigationStateTest` 22 and `StringResourceParityTest` 2); 5 compiled `FontsScreenTest` tests and updated settings/navigation instrumentation tests were not device-executed; 3 Fonts previews and 1 navigation Fonts preview were added and the navigation Settings overview reference was regenerated (94 total previews). Limitations: device SAF/system rendering/TalkBack/process-restore unverified; system labels/license/coverage are derived or unknown; system preview does not pass a TTC index; coverage probes are representative only; TTC/WOFF/WOFF2 and variable-font metadata unsupported; no editor/export integration or cloud sync (ADR-0064).

## Implementation status (P6.5)
A `Cache Management` row in the Settings `Data` group opens the nested content-only `SettingsRoute.CacheManagement` screen (saved/restored as `SETTINGS_CACHE_MANAGEMENT`). `FileCacheManager` in `data.cache` measures and selectively clears only app-private `cacheDir` children: `OCR_WORKING_FILES` (`cacheDir/ocr-tessdata` staged Tesseract traineddata) and `OTHER_TEMPORARY_FILES` (all other cache-root children). Sizes are measured off-main with cancellation, symlink skipping and saturated accounting; clearing removes links without following them and re-measures before reporting success, keeping unreadable or residual categories as failures selected for retry. `OcrWorkingCacheGate` serializes Tesseract staging/recognition (read lock) against OCR cache clearing (write lock), and `ExtractionRuntime` shares the `ocr-tessdata` directory constant. The screen shows category/total sizes, allows selection of non-empty categories only, confirms via `AlertDialog`, clears only selected categories, exposes loading/error/retry, refresh, live-region status and EN/Myanmar copy, and never exposes filesystem paths. Zero sizes use the localized `cache_zero_size` string. Installed OCR packs, originals, `filesDir`, project data and settings are never touched (ADR-0063). Focused host-JVM tests passed (66 total, including `FileCacheManagerTest` 5 and `CacheManagementViewModelTest` 11); 6 compiled `CacheManagementScreenTest` tests and updated settings/navigation instrumentation tests were not device-executed; 3 cache previews and 1 navigation cache preview were added and the Settings overview reference regenerated (90 total previews). Limitations: no disk thumbnail/preview cache exists yet (P3.2 provides only in-memory `BoundedPageCache`), so copy promises only staged OCR/working-file rebuild; `OTHER_TEMPORARY_FILES` is an aggregate; there is no automatic/scheduled eviction or quota; runtime behavior remains device/TalkBack/process-restore unverified.

## Implementation status (P6.4)
A `Storage & Files` card in the Settings `Data` group opens the nested content-only `SettingsRoute.StorageFiles` screen. `FileStorageUsageProvider` measures app-private storage off-main and groups it into imported sources, extracted content, review sessions, OCR packs, AI provider data, project database, app settings, other app files and separate regenerable cache; shared storage and raw paths are excluded. The screen shows the total, non-empty categories, loading/error/retry states and a note that cache is included. `AndroidExportDestinationRepository` persists an optional SAF export folder in `datastore/export_destination.json` (outside `AppSettings` and backups), requests only persistable system-picker grants, rechecks access and exposes only not-set, available-folder-name or revoked-folder-name states. Users can choose/change/remove the folder, and revoked access shows an explicit recovery state. Backup export writes directly to an available folder and falls back to the `CreateDocument` picker when unset, revoked or unusable. Per-project asset locations and folder import are not implemented and are labelled as limitations in the screen; projects currently persist only names and timestamps. SAF runtime behavior remains device-unverified.

## Implementation status (P6.3)
A `Data` category in the Settings overview links to the nested `SettingsRoute.BackupRestore` screen. The screen supports local backup export/import through SAF, settings-only/projects-only/full scopes, optional passphrase encryption, validated archive preview with contents and conflicts, restore-scope selection, explicit skip/replace conflict choice, and restore results. Versioned manifest, per-entry SHA-256 checksums, bounded decompression, safe paths and authenticated encryption are implemented in `domain.backup`/`data.backup` (ADR-0061). The archive currently contains only persisted settings and project records; source files, Document IR, review data, assets, AI credentials and caches are excluded. There is no separate credential backup, scheduled backup or cloud sync. SAF flows and runtime behavior remain device-unverified.

## Implementation status (UI.11)
The Settings overview is now organized into category groups using section headers: `Personalization` contains Appearance and `Optional AI` contains AI & Providers. Only sections backed by real settings screens are listed; no placeholder categories, dead controls or single long form are shown. Nested `SettingsRoute` state, Back behaviour and saved/restored navigation are unchanged.

Appearance now covers theme mode (System/Light/Dark), wallpaper dynamic color (available from Android 12; the switch is disabled with honest unavailable copy on older versions), app icon, shape profile and motion. Draft values drive an isolated live preview (including the motion sample) and are not committed until Apply; Apply persists theme, dynamic color, icon, shape and motion only, preserving unrelated settings such as sound, haptics and notifications; Cancel restores committed values and Reset returns the draft to defaults. `resolveStudioColorScheme` falls back to the bundled Studio palette when dynamic color is unsupported or fails, and save/icon-switch cancellation resets saving state without being reported as a save failure. English/Myanmar strings, host-JVM ViewModel/mapping tests, compiled Compose tests and host screenshots cover the flow. Remaining categories (Editor, Privacy and About) stay absent until their features exist; Language was added in P6.7, Fonts in P6.6, Backup & Restore in P6.3 and Storage & Files in P6.4.

## Implementation status (UI.10)
The Settings destination now shows a short overview listing only backed sections (Appearance and AI & Providers) with nested `SettingsRoute` state, Back to the overview and saved/restored navigation state. The Appearance screen is unchanged. `AiProvidersSettingsScreen`/`AiProvidersSettingsViewModel` provide the optional AI & Providers section over the P5 contracts: multiple keys per provider (encrypted secret input kept out of UI state, rename, delete, set/clear default, stored health metadata only), dynamic model discovery with cached snapshot/expiry, refresh via the provider default key, labelled user-entered model fallback, global defaults and task overrides with resolved effective routes, and persisted request limits (max output tokens, optional session/daily budgets) with validation, reset and scope/confirmation policy copy. Because no concrete provider adapter is registered in this build, the provider/key/model/routing controls show an honest no-provider state while request limits remain available. No live health test, usage counters, request history or cost data is fabricated. Full category reorganization and remaining backed sections remain UI.11; on-device behavior and Android Keystore calls are unverified.

## UI organization (categorized overview implemented in UI.11; remaining sections not implemented)
Settings is a primary destination with a short category list leading to dedicated section screens, never one long scrolling form and never placeholder categories for features that do not exist. The target grouping follows the sections above:
- **Appearance** (theme mode, dynamic color, shape, motion, icon preview; live preview isolated until Apply/Cancel/Reset).
- **Language** (implemented in P6.7: persisted System default/English/Myanmar UI language applied app-wide from Android resources without restart; content language remains independent).
- **Editor** (editing preferences only when the editor models support them).
- **AI & Providers** (optional; provider/key management, dynamic model catalogs, defaults/overrides, health/usage states - only after Phase 5 foundations exist).
- **Storage & Files**, **Cache**, **Privacy**.
- **OCR & Languages** (installed packs, verified install/remove, offline availability; no fake download controls before a downloader exists).
- **Fonts** (implemented in P6.6 as the `Content` group), **Performance**, **About / Diagnostics** as their underlying features are built.

Implementation order starts with Appearance using the real persisted settings and theme wiring (completed in UI.11), then adds each category only when its feature is implemented and tested. Theme preview must not commit until the user applies it; no settings UI may claim a capability that is not wired. See `docs/specs/MOBILE_NAVIGATION.md` and `docs/specs/UI_REDESIGN_PLAN.md`.
