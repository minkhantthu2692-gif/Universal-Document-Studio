# ADR-0018: Production navigation shell and dashboard (P1.1)

- Status: Accepted
- Date: 2026-12-14

## Context

Phase 0 left the app with exactly one screen: the SAF intake screen, rendered directly from
`StudioApp`. There were no top-level destinations, no navigation chrome and no dashboard. P1.1 must
introduce a maintainable production navigation shell and dashboard without implementing document
viewing, parsing, editing, export, AI, settings or placeholder destinations for later phases.

`docs/specs/DESIGN_SYSTEM.md` requires Material 3 Expressive navigation, a bottom bar for a small
number of primary destinations and a rail only where screen width and complexity justify it. It also
requires accessibility, English/Myanmar strings and no second design system. `AGENTS.md` requires
pinning verified dependencies, avoiding a dependency for a function already supported by
Android/Kotlin, and recording significant dependency decisions.

The workspace has no `androidx.navigation` dependency and no Room/settings infrastructure. A
state-based shell for two static destinations needs no back-stack graph, deep links or argument
passing yet, so adding Navigation Compose now would add an unverified version, a dependency and an
API surface before the navigation requirements (nested graphs, deep links, type-safe routes) exist.

## Decision

1. **Use a small app-owned navigation state instead of a navigation library.** `StudioDestination`
   lists only Home and Documents. `StudioNavigationState` is immutable, exposes `select`,
   `canNavigateBack` and `navigateBack`, and is persisted with a `Saver` inside `rememberSaveable`.
   This keeps selection across configuration changes and avoids a new dependency in P1.1.
2. **Make the shell the single `Scaffold`.** `StudioNavigationShell` owns the `Scaffold`, the
   Material 3 top app bar and the bottom bar or rail. Screens are content-only composables so nested
   scaffolds and double-applied window insets are avoided. The intake screen was refactored to a
   `Box` + scrolling `Column` without changing its SAF, validation, progress or detail-sheet logic.
3. **Responsive but simple navigation.** Below 600 dp the shell shows a `NavigationBar`; at or above
   600 dp it shows a `NavigationRail` beside the content. Home is the only root destination; reaching
   Documents enables Back, which returns to Home. Back on Home uses the platform default.
4. **Dashboard is honest and local-first.** `DashboardScreen` shows the app identity, an import call
   to action, a privacy card and an explicit statement that viewing and editing are unavailable. It
   shows no fabricated statistics, counts or "recent document" data, and no affordances for
   unimplemented phases. The import action only switches to the existing Documents destination.
5. **Accessibility and localization are part of the shell.** Destinations have selected-state
   semantics, labels and test tags; the app bar title follows the destination; nav icon
   `contentDescription` is null because the adjacent label already names the destination. English and
   Myanmar strings cover every new string. Two local Material vector drawables avoid an icon
   dependency.
6. **Add no dependency, schema or placeholder screen.** No Room, settings, document viewer or other
   Phase 1+ feature is added. Later destinations are added only when their task implements them.

## Consequences

- The app now has a real top-level structure while keeping the existing intake behavior intact.
- A state-based shell is sufficient for two static destinations but is not a general back stack. When
  nested navigation, deep links or type-safe routes are actually required, a later ADR may introduce
  Navigation Compose and migrate this state; the content slots already make that change local.
- Because the shell owns the top app bar, direct intake previews no longer include the title bar and
  their screenshot references were regenerated. Root-level screenshots now show the shell.
- The rail breakpoint, Back behavior and TalkBack traversal are host/screenshot verified only until a
  device or emulator can run the instrumented shell test.
- No new runtime dependency or module is added; the release APK grows by UI code and resources only.

## Verification

- `:app:testDebugUnitTest` passed: 183 tests, 0 failures (178 baseline + 5 navigation-state tests).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed 16 deterministic previews, including three new
  navigation previews and four regenerated intake references.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and 8 pre-existing warnings. Release APK
  9,698,298 B.
- The instrumented `StudioNavigationShellTest` compiles but was not executed: no device/emulator was
  attached and the known MIUI Compose test-host restriction remains. No on-device rendering,
  accessibility or Back-navigation claim is made.
