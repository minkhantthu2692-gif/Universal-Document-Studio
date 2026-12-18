# ADR-0060: Animation and transition preferences

- **Date**: 2026-12-18
- **Status**: Completed (P6.2)
- **Related**: ADR-0018, ADR-0022, ADR-0044, ADR-0059, `docs/specs/DESIGN_SYSTEM.md`, `docs/specs/SETTINGS.md`

## Context

`MotionPreference` (`SYSTEM`, `REDUCED`, `EXPRESSIVE`, default `SYSTEM`) was
already persisted in the schema-1 `AppSettings` settings envelope, but no
feature consumed it. The app root applied theme mode, dynamic color and shape
through `UniversalDocumentStudioTheme`, while Compose's default motion behavior
ignored the saved choice. The unwired appearance screen offered icon and shape
selection only.

The product requires system-default, reduced and expressive motion profiles
that respect the system animator scale and accessibility settings, never use
motion as the only way to understand state, and keep preview values isolated
from committed settings until Apply. Material 3 `1.5.0` provides
`MaterialTheme.motionScheme` (`MotionScheme.standard()` and
`MotionScheme.expressive()`), but no public snap-only scheme for reduced
motion.

## Decision

1. **Reuse the existing persisted preference.** `MotionPreference` remains a
   schema-1, codec-compatible field with default `SYSTEM`. No settings schema
   version bump, codec format change, repository interface change or new
   dependency is needed.

2. **Resolve effective motion in one UI-layer contract.**
   `ui.theme.MotionProfile` mirrors the three choices (`SYSTEM`, `REDUCED`,
   `EXPRESSIVE`). `resolveEffectiveMotionProfile` returns `REDUCED` when the
   request is `REDUCED` or when the system animator duration scale is `NaN` or
   `<= 0f`; otherwise it returns the requested profile. This keeps the user's
   saved preference intact (for example `EXPRESSIVE`) while still honoring a
   disabled system animator scale.

3. **Observe the system animator scale safely.**
   `rememberSystemAnimatorScale` reads
   `Settings.Global.ANIMATOR_DURATION_SCALE`, registers a `ContentObserver` to
   refresh when the scale changes, and unregisters it on disposal. If the
   platform setting cannot be read or observed (`SecurityException`), it falls
   back to `1f`. Compose's own duration-scale handling continues to apply to
   Material animations in addition to this explicit reduced-motion fallback.

4. **Use Material motion schemes plus explicit reduced snapping.**
   `motionSchemeFor` maps `SYSTEM` to `MotionScheme.standard()`, `EXPRESSIVE`
   to `MotionScheme.expressive()`, and `REDUCED` to a private
   `ReducedMotionScheme` whose six spatial/effects specs all return `snap()`.
   `UniversalDocumentStudioTheme` accepts a `MotionProfile`, resolves it
   against the observed system scale, applies it through
   `MaterialTheme(motionScheme = ...)`, and provides the effective profile and
   scale through `LocalStudioMotion`. `StudioApp` passes the persisted
   preference mapped by `SettingsThemeMapping`.

5. **Apply the active scheme to navigation transitions.**
   `StudioNavigationShell` wraps destination content in `AnimatedContent`.
   Enter uses `defaultEffectsSpec()` fade and `defaultSpatialSpec()` scale
   from `0.96f`; exit uses `fastEffectsSpec()` fade and `fastSpatialSpec()`
   scale to `0.96f`. Reduced motion turns these into immediate snap
   transitions. Selection state, destination title and labels remain visible
   without relying on motion. Navigation destinations and shell structure are
   unchanged.

6. **Expose isolated motion selection and preview.**
   `AppearanceSelection` gains a draft `motionProfile` defaulting to `SYSTEM`.
   `AppearancePreferencesViewModel` supports `selectMotionProfile`; Apply
   persists icon, shape and motion while preserving unrelated settings, and
   Cancel/Reset restore all committed appearance values including motion.
   Launcher refresh remains icon-only and is not triggered by shape or motion
   changes. The content-only `AppearancePreferencesScreen` adds a
   System/Reduced/Expressive segmented choice and a preview that computes the
   draft-effective profile against the observed system scale, nests a
   `MaterialTheme` with that preview scheme, and offers Play/Reset of an
   animated sample. The committed app theme is not changed until Apply. English
   and Myanmar strings and test tags cover the new controls.

7. **Keep the appearance route unwired.** The screen remains content-only and
   outside primary navigation until UI.2/UI.11. No palette UI, sound, haptic or
   notification behavior, navigation destination, Room/IR schema or editor
   change is included. Device runtime behavior and accessibility remain
   subject to device verification.

## Verification

- Host-JVM focused settings/theme suites: 31/31 passed (27 previous plus 4
  new). `MotionTest` covers positive-scale profile preservation, zero/NaN/
  negative system scale forcing reduced, and all six reduced spatial/effect
  specs resolving to `SnapSpec`. `SettingsThemeMappingTest` adds motion
  mapping; `AppearancePreferencesViewModelTest` covers motion draft,
  Reset/Cancel, motion persistence and shape/motion-only Apply without launcher
  refresh.
- `AppearancePreferencesScreenTest`: 7 instrumented Compose tests compile in
  `:app:assembleDebugAndroidTest`, including motion choice and preview
  Play/Reset state toggling. Runtime execution requires a device/emulator and
  was not performed.
- Host screenshot suite passed with 42 previews; the light/dark appearance
  references were intentionally regenerated for the extended options,
  preview sample and localized copy at 1520 dp.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug`
  passed (0 errors; 11 pre-existing dependency/version/icon/TableEditor
  findings, none in new P6.2 files).
- Full `:app:testDebugUnitTest` was not run because known pre-existing P4.1
  PDF and `TableEditorTest` failures remain.

## Limitations

- System animator-scale observation, runtime navigation/preview transitions,
  reduced-motion accessibility behavior, TalkBack, focus and IME behavior were
  not device-verified because no device/emulator is attached. Static host
  screenshots and compiled instrumented tests do not prove runtime motion.
- Any future custom animation must explicitly consume `LocalStudioMotion` or
  `MaterialTheme.motionScheme`; applying a scheme at the root does not
  override arbitrary hand-written timings.
- Motion remains supplementary to text, labels, selection state and other
  non-motion feedback.

## Consequences

- Users can select and preview motion in the appearance UI, and persisted
  motion takes effect across the app root and navigation transitions.
- Reduced motion and a disabled/invalid system animator scale produce immediate
  transitions through a snap-only scheme while preserving the user's saved
  preference.
- The appearance route still needs UI.2/UI.11 wiring before users can reach the
  screen in production navigation.
- Future settings work can follow the same pattern of draft state, isolated
  preview and explicit Apply for the remaining preferences.
