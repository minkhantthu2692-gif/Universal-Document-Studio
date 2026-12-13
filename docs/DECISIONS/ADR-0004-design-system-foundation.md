# ADR-0004: Design System Foundation and Screenshot Testing (P0.2)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.2 requires Material 3 Expressive design tokens, system/light/dark modes, color-role mapping, typography, shape tokens and a small preview screen. It must not build all app screens or the custom palette editor. The workspace also needs visual regression coverage but has no Android emulator/AVD available.

## Decisions
1. Define explicit light and dark Material 3 `ColorScheme` values for the full role set, including `inverse*`, `surface*`, `surfaceContainer*`, `outlineVariant` and `scrim`. Use wallpaper dynamic color only on API 31+ when the user enables it; otherwise use the static Studio schemes.
2. Define the full 15-role Material 3 typography scale with system fonts. Do not bundle custom fonts in P0.2.
3. Define three shape profiles — balanced, rounded and expressive — as ordered `ShapeTokens`. All components consume `MaterialTheme.shapes`; there are no per-component arbitrary radii.
4. Keep spacing in a small `StudioSpacing` token object.
5. Theme mode remains system/light/dark. The preview screen owns temporary state only and clearly states that choices are not saved. Apply/persistence is deferred to the settings roadmap tasks; no custom palette editor is added yet.
6. Enforce contrast in JVM tests: 4.5:1 for text role pairs and 3:1 for outline against surface. Verify token ordering and typography line-height sanity. Add a 1.3x font-scale screenshot preview.
7. Use Compose Preview Screenshot Testing with AGP test suites, engine `0.0.1-alpha16`, because it supports AGP 9.5 and runs host-side without an emulator. Commit reference images under `app/src/screenshotTestDefaultDebug/reference/`.
8. Keep instrumented Compose UI tests for selection, reset, dynamic-color availability and rendered tokens. They compile into the debug test APK but require an emulator to execute.

## Consequences
- `android.experimental.enableScreenshotTest=true` and `android.experimental.testSuiteSupport=true` remain in `gradle.properties`; both are experimental and may change with AGP upgrades.
- Screenshot references are renderer-dependent. Regenerate them with `updateDebugScreenshotTestDefaultTestSuite` after intentional visual changes or engine upgrades, then review the images before committing.
- The screenshot engine emits slow-render and JDK 25 native-access warnings on this machine but completes successfully.
- Dynamic color previews depend on the device wallpaper and platform version; screenshot previews intentionally disable dynamic color for determinism.
- Palette editing, persisted Apply/Cancel of theme and shape choices, motion profiles and app-icon preferences remain future settings tasks. The current Reset control only restores temporary preview defaults.
- Instrumented UI tests remain unexecuted locally until an emulator or device is available.

## Verification sources
- Compose Preview Screenshot Testing with AGP test suites: `https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites`
- Material 3 color, typography and shape roles: Android Material 3 documentation.
- Google Maven metadata for `androidx.test.ext:junit` 1.3.0, `androidx.test:runner` 1.7.0 and `screenshot-validation-api` 0.0.1-alpha16.
