# ADR-0064: Font manager

- **Date**: 2026-12-22
- **Status**: Completed (P6.6)
- **Related**: ADR-0022, ADR-0044, ADR-0062, `docs/specs/SETTINGS.md`, `docs/ARCHITECTURE.md`, `docs/SECURITY_PRIVACY.md`

## Context

P6.6 needs a Settings-local font catalog for platform built-ins, device system
fonts and locally imported TTF/OTF files, with English and Myanmar previews,
license/coverage/embedding information, safe import/removal and fallback
warnings. The app must not bundle font binaries, request broad storage
permissions or silently embed fonts in exports. Android does not expose a
system font's family name or license metadata through
`android.graphics.fonts.Font`; `font.file` is nullable, and `SystemFonts` is
available only on API 29+ while the app supports API 26+.

## Decision

1. **Keep a Compose-free font contract.** `domain.fonts` defines bounded
   `FontDescriptor`, `FontLicense`, source/format/coverage/embedding enums,
   `BuiltInPlatformFonts`, catalog snapshots and typed catalog/import/remove
   outcomes over the `FontCatalog` interface. Filesystem paths and Android
   types never enter UI state. Built-in entries are platform family aliases
   (`sans-serif`, `serif`, `monospace`) with no bundled font files, conservative
   `RESTRICTED` embedding metadata and unknown coverage/license.

2. **Inspect imported fonts with a bounded SFNT parser.**
   `domain.fonts.SfntFontInspector` accepts TrueType/OpenType signatures, rejects
   empty or over-16-MiB input, validates table directory bounds, requires a
   valid `head` and `name` table, and reads optional `OS/2` weight/embedding and
   `cmap` coverage fields with bounded record/length limits. Coverage probes
   Latin `U+0041` and Myanmar `U+1000`. Embedding is `RESTRICTED` for the
   restricted fsType bit or bitmap/outline-only usage values, `PERMITTED` only
   when `fsType == 0`, and `UNKNOWN` for other unhandled bits; the UI never
   claims embedding is allowed without explicit metadata.

3. **Store imported fonts in app-private storage with strict admission.**
   `data.fonts.ImportedFontLibrary` accepts only `content://` streams through
   `AndroidFontCatalog`, reads at most 16 MiB, deduplicates by SHA-256 and stores
   files as `filesDir/fonts/imported/<sha256>.<ttf|otf>` using a synced temp file
   and atomic move (with a safe replacement fallback). At most 32 imported fonts
   are retained. Listing verifies filename regex, canonical containment, hash,
   format signature and metadata, counts corrupt/skipped files for an honest
   warning, and only imported IDs are removable. Font bytes are never logged or
   uploaded.

4. **Adapt system fonts honestly.** `data.fonts.AndroidSystemFontSource` uses
   `SystemFonts.getAvailableFonts()` on API 29+, returning an explicit
   unavailable state on older versions or runtime failure. Because Android does
   not expose family names, labels are derived from the font file stem and
   weight/slant; IDs hash file name, TTC index, weight and italic, with a
   guarded API-31 source-identifier fallback (style fallback on API 29-30) for
   nullable files. Coverage and license remain
   unknown, embedding is conservatively `RESTRICTED`, and no raw path is exposed.
   `AndroidSystemFontFiles.resolve` re-enumerates system fonts for preview;
   system fonts are never removable.

5. **Expose a nested content-only Fonts screen.**
   `SettingsRoute.Fonts` is saved/restored as `SETTINGS_FONTS`, listed from the
   Settings overview and returns to the overview with Back. `FontsViewModel`
   serializes catalog changes, reloads after import/removal, preserves valid
   selection, exposes loading/error/retry, import/removal progress, limit and
   typed notices/messages. `FontsScreen` uses Material 3 sections and cards,
   localized English/Myanmar preview samples, known metadata and warnings for
   missing scripts, unknown coverage, restricted embedding or a missing preview
   file, an `AlertDialog` for removal confirmation, and test tags. The SAF
   picker accepts TTF/OTF MIME hints without storage permissions.

6. **Do not imply editor or export integration.** This task builds a catalog and
   preview only. Selected fonts are not applied to the document editor, and
   export embedding is not implemented; future exporters may embed only fonts
   with permitted metadata and never silently. No dependency, Room/IR schema,
   settings persistence schema or manifest permission was added.

## Verification

- Focused host-JVM tests passed (59 total, 0 failed, 0 skipped):
  `SfntFontInspectorTest` (13), `ImportedFontLibraryTest` (10),
  `FontsViewModelTest` (12), `StudioNavigationStateTest` (22) and
  `StringResourceParityTest` (2).
- Added compiled-but-unexecuted `FontsScreenTest` (5 tests) and updated compiled
  `SettingsOverviewScreenTest` and `StudioNavigationShellTest`; compiled with
  `compileDebugAndroidTestKotlin`, not executed because no device/emulator is
  attached.
- Screenshot suite passed with 94 previews: 3 Fonts previews and 1 navigation
  Fonts preview were added; the navigation Settings overview reference was
  regenerated for the new Content/Fonts row.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug`
  passed after the final edits.

## Limitations

- No device/emulator is attached: SAF import, real system-font enumeration,
  imported/system font rendering, TalkBack, large text, process-death restore
  and runtime preview behavior remain device-unverified.
- System font labels are file-name/style approximations, not authoritative
  family names; coverage/license are unknown and embedding is conservatively
  restricted. System preview does not pass a TTC index to `Typeface.Builder`.
- Coverage inspection probes only representative Latin and Myanmar code points
  and does not prove complete script or shaping support. SFNT parsing handles
  TTF/OTF fonts only; TTC collections, WOFF/WOFF2 and variable-font metadata are
  not supported.
- Imported fonts are not applied to the editor or export pipeline; no export
  embedding, cloud sync or cross-device font transfer exists. Preview requires
  the font file to remain available in app-private storage or system fonts.
