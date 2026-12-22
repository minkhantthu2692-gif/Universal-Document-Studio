# ADR-0065: English/Myanmar app localization

- **Date**: 2026-12-22
- **Status**: Completed (P6.7)
- **Related**: ADR-0022, ADR-0044, ADR-0059, ADR-0060, `docs/specs/SETTINGS.md`, `docs/specs/DESIGN_SYSTEM.md`, `docs/ARCHITECTURE.md`, `docs/SECURITY_PRIVACY.md`

## Context

English and Myanmar Android string resources already existed with a parity
test, but the app only followed the system locale and had no in-app language
selector. P6.7 requires a persisted English/Myanmar UI language preference
that applies app-wide using Android resources, keeps document/content
language independent, applies without a restart where feasible, and adds no
unnecessary dependency. The app is a single-activity Compose application on
API 26+; it does not use AppCompat, and Compose 1.13 resolves
`stringResource`/`pluralStringResource` through `LocalResources`.

## Decision

1. **Persist an additive preference.** `domain.settings.LanguagePreference`
   (`SYSTEM`, `ENGLISH`, `MYANMAR`) is stored as a schema-1 `AppSettings`
   field (`system`/`english`/`myanmar`) with `SYSTEM` default. Existing stored
   data without the field keeps all other settings; unknown values fall back
   to defaults through the existing codec rules. No schema version bump,
   Room/Document IR change or backup format change was needed; backup restore
   carries the preference because settings are part of the archive.

2. **Apply locale at the Compose root through Android resources.**
   `ui.localization.ProvideAppLanguage` resolves an explicit preference to an
   `en` or `my` `Locale`, builds a configuration context from the current
   activity configuration with only locale/layout direction overridden, and
   provides its `Resources` through `LocalResources`. `StudioApp` wraps the
   theme and navigation shell so every app-owned string, plural and format
   resource follows the preference and recomposes immediately when settings
   change (no activity restart). `SYSTEM` performs no override and keeps the
   device locale, with unsupported device languages falling back to the
   default English resources. The host context, configuration, window/theme
   behavior and font scale stay untouched, and both supported languages are
   left-to-right. No AppCompat or other dependency was added.

3. **Keep content independent from UI language.** Only app-owned Android
   string resources are localized. Document text, imported files, Document IR
   content, OCR/export output and persisted data are never converted or
   retranslated by this setting; the screen states this explicitly.

4. **Bundle both locales.** `app/build.gradle.kts` disables App Bundle
   language splitting (`bundle.language.enableSplit = false`) because the
   runtime selector needs both bundled resource sets in every distribution.
   This also answers lint's `AppBundleLocaleChanges` warning without
   suppression.

5. **Expose a nested content-only Language screen.**
   `SettingsRoute.Language` (saved/restored as `SETTINGS_LANGUAGE`) is listed
   in the Settings overview `Personalization` group next to Appearance and
   returns to the overview with Back. `LanguageSettingsViewModel` observes
   persisted settings, saves only the language field on selection (preserving
   unrelated settings), exposes loading/error/retry and saving/save-failure
   states, and ignores no-op or blocked changes. `LanguageSettingsScreen` is a
   content-only radio list (System default / English / မြန်မာ) with 64 dp
   minimum rows, Material 3 tokens, live-region save error, test tags, and
   English/Myanmar copy including a short note that changes apply immediately
   and document text keeps its own language.

6. **Audit before changing copy.** Production UI was checked for hardcoded
   user-visible English and resource gaps: all app-owned strings use Android
   resources and `StringResourceParityTest` holds. No additional copy gaps
   were found beyond the new Language feature strings.

## Verification

- Focused host-JVM tests passed (127 tests, 0 failed, 0 skipped):
  `AppLanguageTest` (4), `LanguageSettingsViewModelTest` (6),
  `StringResourceParityTest` (2), `AppSettingsTest` (2), `SettingsCodecTest`
  (8), `DataStoreSettingsRepositoryTest` (6), `StudioNavigationStateTest`
  (22), `AiProvidersSettingsViewModelTest` (12) and the other settings
  ViewModel suites.
- Added compiled instrumentation coverage: `LanguageSettingsScreenTest` (5),
  `AppLanguageProviderTest` (2) and updated `SettingsOverviewScreenTest` and
  `StudioNavigationShellTest`. A focused `connectedDebugAndroidTest` run on
  the attached `2312DRAABC` device hung until timeout (the known MIUI Compose
  test-host restriction), so these tests compiled but did not execute; the
  hung processes were stopped.
- Screenshot suite passed with 97 previews: 2 Language screen previews and 1
  navigation Language preview were added; the Settings overview reference was
  regenerated for the new Language row.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug`
  passed (0 errors; 23 pre-existing warnings/hints elsewhere, none in
  P6.7-changed files after the bundle language-split fix).

## Limitations

- Runtime behavior on a device (on-device Myanmar font rendering, TalkBack,
  process-death restore and the compose test-host path) remains
  device-unverified because the Compose instrumentation run hung on the
  attached MIUI device.
- The selector localizes Compose app-owned resources only. System UI surfaces
  that use the system locale (launcher label, notifications, system file
  picker, formatted file sizes/dates from platform formatters) still follow
  the device language; there is no per-app system language registration
  (`localeConfig`/`LocaleManager`) and no restart dialog because no restart is
  required for app screens.
- Myanmar copy remains provisional and was not reviewed by a native speaker;
  host screenshot rendering of Myanmar glyphs in layoutlib is imperfect.
- Document content language is independent by design and is not changed by
  this setting; there is no content-translation feature in P6.7.
