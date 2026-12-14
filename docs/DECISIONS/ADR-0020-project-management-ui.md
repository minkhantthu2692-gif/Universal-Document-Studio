# ADR-0020: Project management UI on the Home dashboard (P1.3)

- Status: Accepted
- Date: 2026-12-14

## Context

P1.2 added `ProjectRepository` and Room persistence but no production code observed it. P1.3 must
expose project management to the user without adding document parsing, viewing/editing, export, AI
or settings, and without turning the dashboard into a placeholder for later phases.

Constraints from `AGENTS.md` and `docs/specs/DESIGN_SYSTEM.md`: immutable UI state and
unidirectional data flow, no Room types in the UI layer, Material 3 components for dialogs and
actions, accessible labels and touch targets, English/Myanmar strings, no fabricated data, and one
bounded task per commit. The shell from P1.1 owns the single `Scaffold` and top app bar, so screens
must stay content-only.

## Decision

1. **Projects live in the Home dashboard, not a new destination.** `DashboardRoute` collects project
   state and `DashboardScreen` renders the existing import card, a `ProjectsSection`, and the privacy
   card. Adding a third top-level destination would imply a project workspace that does not exist yet.
   `StudioDestination` is unchanged.
2. **All dialog and list state is immutable UI state in the ViewModel.** `ProjectsUiState` holds the
   project list, loading/failure flags, the open `ProjectDialog` (`None`, `Create`, `Rename`,
   `Delete`), the name field, the typed `ProjectNameRejection` and the save flags. There are no
   one-shot events, so rotation, recomposition and tests all observe the same state.
3. **Validation stays in the domain and is pre-checked for display.** `confirmName` calls
   `ProjectNames.normalize` before any write and maps `InvalidProjectNameException.reason` to a
   supporting-text error; the dialog stays open. The repository validates again, so a second UI
   caller cannot bypass the rule.
4. **Room stays behind the repository and a process-wide database instance.** `ProjectsViewModel`
   depends on `ProjectRepository` only; `ProjectsViewModel.factory` builds
   `RoomProjectRepository(StudioDatabase.getInstance(context))`. `StudioDatabase.getInstance` is a
   `@Volatile` singleton because Room recommends one instance per process; tests still use
   `inMemoryDatabaseBuilder` and never touch the holder.
5. **Destructive actions require an explicit confirmation dialog** that names the project and states
   the deletion cannot be undone. Rename and delete are text buttons with per-project
   `contentDescription`, so TalkBack announces the target rather than a repeated "Rename"/"Delete".
   Progress is shown in the dialog's confirm button while saving, and failures keep the dialog open
   with a retryable message.
6. **No dependency, navigation library, file deletion or document linking.** Dialogs use
   `AlertDialog` and `OutlinedTextField` from Material 3. Imported source files are untouched by this
   task; importing, viewing and editing remain the Documents destination's existing behavior.
7. **Honest copy.** The section says documents can be added to a project in a later build, shows no
   counts or document lists, and does not present an empty project as a workspace.

## Consequences

- The Home dashboard is now the project management surface. If project workspaces grow into a real
  destination in a later phase, `ProjectsSection` and the ViewModel can move without changing the
  data layer.
- A single state holder owns list and dialog state, so the UI cannot drift into local mutable
  variables; screenshot previews can render every state deterministically.
- Because dialogs are state-driven, dismissing while a write is in flight is blocked (`isSaving`
  disables dismiss and cancel), which keeps the outcome consistent with the visible dialog.
- `Delete` is immediate and permanent for the project row. There is no undo, so the confirmation copy
  says so explicitly. Future document links will need a cascade rule or a soft-delete decision.
- The new strings extend the provisional Myanmar resource set; no language selector was added.

## Verification

- `:app:testDebugUnitTest` passed: 206 tests, 0 failures, 0 errors (196 baseline + 10 new
  `ProjectsViewModelTest` cases covering initial load, create, blank/oversized validation, rename,
  delete confirmation, dismissal, load failure/retry, write failure and unknown ids).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed 18 deterministic previews: 16 unchanged, plus
  `projects empty` and `projects list` (the latter includes a Myanmar project name). Both new
  references were reviewed.
- `:app:assembleDebugAndroidTest` passed, so the existing instrumented suites still compile.
- `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and
  the 8 pre-existing warnings. A `PluralsCandidate` warning introduced by the first draft of the
  name-length string was fixed by rewording, not suppressed.
- Release APK 9,977,658 B (9.51 MiB), +45,448 B vs the 9,932,210 B P1.2 measurement; no new runtime
  module (119 unchanged).
- The instrumented Compose UI path was not executed: no emulator is available and the Redmi Note 13
  5G blocks the Compose test host activity. On-device rendering, TalkBack, IME behavior for Myanmar
  project names and dialog focus were therefore not verified; the JVM state machine and host
  screenshots are the evidence for this task.
