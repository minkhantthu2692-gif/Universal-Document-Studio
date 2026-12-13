# ADR-0015: Launch splash and intake feedback

- Status: Accepted
- Date: 2026-12-14

## Context

A user reported that the installed debug build showed only the intake screen and that nothing
responded except the system file picker. Investigation found no crash, no ANR and no failure in the
intake path:

- `MainActivity` hosted `StudioApp`, which rendered only `FileIntakeRoute`. That is the intended
  Phase 0 root screen (ADR-0006); no editor, viewer or navigation exists yet.
- Imported-document cards had no click handler. They were informational, so a tap produced no
  response by design.
- Refresh did reload the local registry, but with no visible progress and no state change when the
  list was unchanged, so it looked inert.
- The only launch surface was the platform default (Android 12+ system splash); there was no
  consistent splash on API 26-30 and no branded loading state.

The misleading part was not missing functionality but a missing explanation: controls appeared
interactive without responding, and the build gave no feedback that viewing/editing is not built.

## Decisions

1. **Adopt `androidx.core:core-splashscreen` 1.2.0** (Apache-2.0) so API 26-30 get the same splash
   contract as Android 12+. It adds `androidx.appcompat:appcompat-resources` 1.7.0 and the two
   `androidx.vectordrawable` modules transitively. Add the dependency to the version catalog and the
   dependency register; no other dependency changes.
2. **Reuse existing assets.** The splash uses `@drawable/ic_launcher_foreground` and the existing
   `@color/window_background` (light `#FFF9F9FF`, night `#FF111318`). No new icon, illustration or
   brand color is introduced.
3. **Wire the splash through the activity theme.** `Theme.UniversalDocumentStudio.Splash` parents
   `Theme.SplashScreen`, sets the background/icon and declares
   `postSplashScreenTheme=Theme.UniversalDocumentStudio`. `MainActivity` calls
   `installSplashScreen()` before `super.onCreate`. Timing stays system-controlled: no artificial
   delay and no keep-on-screen gate, because the local JSON index read is short and the screen shows
   its own loading indicator if it is still pending.
4. **Make loading explicit.** Add `isRefreshing` to `FileIntakeUiState`, start the first registry
   load in that state, show a `LinearProgressIndicator` in the library section, disable Choose and
   Refresh while it runs, and suppress the "No documents imported yet" message until the first load
   finishes. This is real state, not a timer.
5. **Make document cards respond with real data only.** A card tap opens a Material 3
   `ModalBottomSheet` showing the registered display name, `SourceFormat`, formatted size, MIME type,
   locale-formatted import time and the full SHA-256. The sheet states explicitly that viewing and
   editing are not available in this build. No viewer, editor, preview, retry or destructive action
   is implied, and no placeholder document content is fabricated.
6. **Keep the English and Myanmar resources in sync** and add an instrumented test that taps a card
   and asserts the sheet, plus a host screenshot preview for the library state. Instrumented Compose
   tests remain unexecutable on the available Redmi Note 13 5G because MIUI blocks the test host
   `ComponentActivity`; manual device verification is used instead (documented in STATUS).

## Consequences

- Taps on imported documents now produce a truthful, accessible response instead of silence.
- Users can see where a document came from (registry metadata and SHA-256) without any parsing or
  rendering being implied.
- The app still cannot view or edit a document; that remains later roadmap work, and the sheet says
  so.
- The measured release APK grows from 9,482,192 B to 9,591,330 B (+109,138 B, about 0.10 MiB) and
  the runtime module count from 106 to 110. The register records this.
- The splash background follows the light/night color resources. Dynamic color and user theme
  preferences are not applied to the launch window because user settings are not persisted yet.
- The import time is formatted with the device locale and time zone; it is metadata display, not a
  document timestamp.
- Compose instrumented UI coverage depends on a non-MIUI device/emulator or a MIUI setting change.
  The new test compiles; execution is blocked by the known device restriction, not by the test code.
