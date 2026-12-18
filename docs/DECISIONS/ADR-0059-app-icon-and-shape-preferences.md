# ADR-0059: App icon and shape preferences

## Status
Completed (2026-12-18). Implemented as P6.1.

## Context
The persisted settings foundation (`AppSettings`, ADR-0022) already stores theme mode,
dynamic color, shape profile, motion profile, sound, haptics and notifications, but the
running app did not consume those values. The Material 3 design system and Settings
specification require an app icon preview with supported adaptive/monochrome variants,
launcher limitations explained honestly, and live icon/shape preview with isolated
Apply/Cancel/Reset. The target navigation and Settings destination are later redesign
tasks (ADR-0044, UI.2/UI.11), so P6.1 must add the real preference behavior and a
content-only screen without forcing a sixth destination into the current five-entry
navigation shell.

## Decision
Add persisted app-icon selection, safe launcher-alias switching, theme/shape application
at the app root, and an unwired content-only appearance screen with isolated draft state.

### Persistence and domain
- `AppIconVariant` has `STUDIO`, `MIDNIGHT` and `PAPER`; its serialized names are stable.
- `AppSettings` adds `appIconVariant` with default `STUDIO`. `SettingsCodec` remains
  schema version 1 because the new field is additive and defaults safely for legacy JSON;
  tests also pin unknown-enum fallback to defaults.
- `AppIconSwitcher` is a Compose/Android-free contract returning `Success` or a typed
  `Failure` with `DENIED`, `FAILED` or `ROLLBACK_FAILED`. Persisting the preference is
  separate from launcher refresh so a launcher failure never loses the user's choice.

### Icons and launcher switching
- `MainActivity` is non-exported and three launcher activity aliases declare the
  MAIN/LAUNCHER entry: `.LauncherStudio` (default enabled), `.LauncherMidnight` and
  `.LauncherPaper`.
- Studio reuses the existing adaptive foreground/background; midnight and paper add
  adaptive foreground vectors and backgrounds with both standard and round adaptive icon
  XML wrappers. The existing `ic_launcher_monochrome` layer remains the themed-icon
  preview asset.
- `AndroidAppIconSwitcher` reads effective alias states (treating the default alias as
  enabled when no override exists), enables the target alias first, then disables the
  other aliases with `DONT_KILL_APP`, and restores the previous component states if a
  `SecurityException` or `RuntimeException` occurs. Launchers may still cache or delay
  icon updates; the UI reports this limitation rather than promising immediate change.

### Appearance state holder and screen
- `AppearanceSelection` holds icon and shape values. `AppearancePreferencesUiState`
  separates committed persisted values from the draft used for preview and derives
  `hasPendingChanges`, `canApply`, `canCancel` and `canReset`.
- `AppearancePreferencesViewModel` observes the repository with retryable load failures,
  edits only the draft, restores committed values on Cancel and sets defaults on Reset
  without persisting. Apply updates only `appIconVariant` and `shapeProfile` so unrelated
  settings are preserved, then refreshes the launcher icon only when the icon changed or
  a previous icon refresh failed. A shape-only Apply does not touch component states.
- A launcher failure is surfaced after the preference is saved, with an explicit retry
  action; cancellation propagates from repository and switcher calls. Typed save
  failures keep the screen state available for retry.
- `AppearancePreferencesScreen`/`AppearancePreferencesRoute` are content-only and do not
  create a `Scaffold`. The screen shows all three adaptive icon previews, a monochrome
  layer preview, the three shape profiles and a shape preview using a nested
  `MaterialTheme(shapes = studioShapes(...))`, plus Reset/Cancel/Apply. English and
  Myanmar strings cover all labels, descriptions, loading/errors and actions.
- The screen and route are intentionally **not wired** into primary navigation yet. The
  current shell now has four destinations (UI.2 complete); AppearancePreferencesScreen still unwired until UI.11, and no dead Settings tab or
  placeholder category is added.

### App-root theme application
- `StudioApp` now collects `DataStoreSettingsRepository` settings and maps persisted
  `ThemePreference`/`ShapePreference` values to `ThemeMode`/`ShapeProfile`, passing
  persisted theme mode, dynamic-color preference and shape profile into
  `UniversalDocumentStudioTheme`. Custom/pure palettes and motion preferences remain
  unimplemented and are not implied.

### Scope boundaries and limitations
- No navigation redesign, Settings destination, motion UI, custom/pure palette UI,
  localization selector, new dependency, Room schema change or document/editor change.
- Icon switching is verified by host-JVM logic/UI-test compilation and screenshot
  previews only; no device/emulator was attached, so actual launcher behavior, alias
  refreshes, process behavior and TalkBack/IME interaction remain device-unverified.
- Launcher caching and OEM differences mean the selected preview and the currently shown
  launcher icon can disagree temporarily; the screen states this explicitly.

## Consequences
- Users can preview adaptive icon and shape choices, persist them safely and retry a
  launcher refresh without losing preferences.
- Theme mode, dynamic color and shape now follow persisted settings at the app root.
- Future UI.2/UI.11 work can host the existing route under Settings without restructuring
  its state or persistence; remaining appearance settings stay future work.

## Test coverage
- Host-JVM settings/codec/repository tests cover the new field, round trip, additive
  version-1 compatibility, unknown icon fallback and persistence/reset behavior.
- Host-JVM `SettingsThemeMappingTest` covers theme/shape mapping.
- Host-JVM `AppearancePreferencesViewModelTest` (10 tests) covers initial load, draft-only
  selection, Cancel, Reset, selective Apply persistence, shape-only no switcher call,
  icon-switch failure/retry, save failure and load failure/retry.
- `AppearancePreferencesScreenTest` (6 instrumented Compose tests) compiles in
  `:app:assembleDebugAndroidTest` and covers option selection, Cancel, Reset, Apply callback,
  icon-switch retry and load-error retry; it was not executed because no device/emulator
  is available.
- Host screenshot tests commit light and dark appearance previews (including the saved
  icon-switch failure state) under `app/src/screenshotTestDefaultDebug/reference/`.
