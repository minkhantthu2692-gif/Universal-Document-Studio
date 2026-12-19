# Bottom Sheet and Dialog Usage Specification

## Status

- **Target usage rules designed; production sheet/dialog cleanup implemented in
  UI.7 (2026-12-19).**
- UI.7 audit of production Compose sources (excluding debug-only spike/preview
  screens):
  - `ui.intake.FileIntakeScreen` keeps its short metadata `ModalBottomSheet`,
    opened from Documents rows. The sheet now tracks the selected source by ID,
    closes if that source leaves the current registrations, and uses honest
    current copy: viewing/editing imported documents is still unavailable, the
    sample workspace uses in-memory content and does not open the file, and the
    original is stored locally and unchanged. The compact sort picker remains a
    `DropdownMenu`.
  - `ui.projects.ProjectsSection` keeps short `AlertDialog`s for create, rename
    and delete. Create/rename mirror `ProjectNames` validation live so confirm
    disables on blank/too-long input, show the error only after the field is
    touched (or after a write failure) and retain typed input. Write/delete in
    progress shows a confirm-button progress indicator/label and blocks field,
    confirm, cancel and dismissal; typed failures keep the dialog open with an
    error and re-enable actions for retry. Delete remains a short confirmation
    naming the project.
  - `ui.editor.TableEditorScreen` keeps the two-field span input as a short
    `AlertDialog`. Preamble validation disables Apply; domain failures
    (for example overlap/out-of-bounds) are returned from the table model and
    shown inline in the open dialog with the entered values retained. The
    dialog closes only after a successful apply or explicit cancel.
  - `ui.editor.ImageEditorScreen` moved asset selection from `AlertDialog` to a
    bounded `ModalBottomSheet` (`ImageAssetPickerSheet`): heading, radio-button
    list of the short in-memory asset list, scroll within a 360 dp height cap,
    and caller-owned sheet state. Selecting an asset closes the sheet; no
    preview/upload or complex workflow was added.
  - `ui.review.ReviewScreen` keeps inline correction fields; it has no sheet or
    dialog. `WorkspaceContextualToolbar` keeps its overflow as a `DropdownMenu`
    for rare actions, with workspace-embedded editors retaining no duplicate
    inline actions.
  - No production flow uses a sheet or dialog as app navigation or for a
    multi-step/complex workflow; those remain planned flows below.
- Cleanup task: UI.7 (implemented); feature screens created later must follow
  this document from the start.

## Selection rules

| Need | Use | Avoid |
|---|---|---|
| Confirm delete/discard/leave with unsaved work; short warning | `AlertDialog` | Full-screen navigation; bottom sheet |
| Single short value (table span size, rename, short label) | `AlertDialog` (or inline field when part of a form) | Multi-section form in a dialog |
| Short list of choices/actions (insert type, fit mode if not inline, simple picker, asset chooser from a short list, overflow of a few actions) | `ModalBottomSheet` or `DropdownMenu` (overflow) | Using a sheet as app navigation or as a permanent toolbar |
| Quick temporary picker (for example page navigator, language pack selection) | `ModalBottomSheet` with bounded content | Complex configuration or wizard |
| Continuous editing/formatting (font, alignment, table borders, image properties) | Inline expandable panel + contextual toolbar | Bottom sheet as the main editing surface |
| Multi-step/complex workflow (import/extraction configuration, export, chart data, page setup, AI provider setup, OCR pack management, backup/restore) | Dedicated screen/nested route | Bottom sheet, nested dialogs |
| Short action group/overflow | `DropdownMenu` anchored to its trigger | Duplicating the same actions on screen and in the menu |
| Feedback after an action | `Snackbar`/inline status | Dialog |

Bottom sheets must never replace the navigation architecture. A sheet is
dismissed by swipe/Back/scrim using Material behaviour, and dismissal must not
silently discard committed edits or interrupt a running write.

## Dialog rules

- One dialog at a time; never open a dialog from another dialog. If a flow needs
  multiple steps, it belongs on a dedicated screen.
- `AlertDialog` contains a concise title, a short body (validation/supporting
  text where needed), and explicit confirm/dismiss buttons. Confirm uses a short
  verb, not "OK" where a verb is clearer.
- Destructive actions require explicit consequence text (for example what is
  deleted) and an unambiguous destructive label. Do not make destructive the
  default focused action without a clear reason.
- Disable dismissal/confirm only while a real write is in progress and show
  progress in the confirm button; re-enable on typed failure and keep the
  dialog open with a helpful message.
- Rename/delete/edit dialogs prefill current values and validate before
  enabling confirm. Repeated labels across list items must have distinct
  semantics (for example per-project content descriptions).
- Dialog state comes from immutable UI state; it must not own persistence.
- Keyboard/IME insets and scrolling: tall content scrolls inside the dialog;
  never push buttons off-screen. Preserve typed input on validation failure.

## Bottom sheet rules

- Bounded content, short scannable list/choice. If the sheet needs sections,
  long forms, multi-step validation or continuous previews, use a dedicated
  screen or expandable panel instead.
- Show a clear title and, when appropriate, drag handle. Keep primary actions
  within reach; long lists scroll inside the sheet with a limited height.
- Sheets that show document metadata (current intake sheet) may remain as a
  short details summary, but full document details/library management belongs
  to the Documents workspace. Remove stale "not implemented" copy only when the
  replacement state is true.
- A sheet picker returns the chosen value to the caller; it does not start a
  complex background workflow invisibly. If a choice triggers processing, the
  resulting progress/status appears in a visible job/status surface.
- Use sheet state tied to the caller's UI state; recomposition must not reopen a
  dismissed sheet. Prevent duplicate sheet instances during rapid taps.

## Existing flow classification and UI.7 result

| Existing flow | UI.7 control | Result |
|---|---|---|
| Project create | `AlertDialog` with name field, live validation and write progress | Kept: live validation disables confirm when invalid, touched/write errors shown, typed input and failure retained, dismissal blocked while saving |
| Project rename | Prefilled `AlertDialog` with the same validation/failure handling | Kept: same short dialog and behavior; distinct per-row actions remain |
| Project delete | `AlertDialog` confirmation naming the project with saving state | Kept: explicit project name in consequence text, confirm-button progress, actions/dismissal blocked while saving, failure stays open for retry |
| Imported document details | `ModalBottomSheet` with short metadata summary and honest sample-workspace/local-original note | Kept: bound to the current source ID, stale selection cleared, EN/Myanmar note rewritten to current behavior |
| Table span input | `AlertDialog` with two numeric fields, opened from the UI.6 toolbar Set span action | Kept: short numeric dialog validates before Apply and displays domain failures inline without closing; revisit only if span/merge workflows grow |
| Image asset chooser | `ModalBottomSheet` with heading and bounded radio list, opened from the UI.6 toolbar Choose asset action | Moved from `AlertDialog`: short list choice, 360 dp scroll cap, caller-owned state, closes on selection; no previews/upload added |
| Documents sort | `DropdownMenu` anchored to the compact sort trigger | Kept: short choice menu with current selection semantics |
| Workspace toolbar overflow | `DropdownMenu` anchored to the toolbar overflow | Kept: rare actions only; no duplicate inline actions in workspace-embedded editors |
| Review corrections | Inline/screen sections | Kept inline with no sheet/dialog; only a future discard/confirm need would use a short dialog |

## Planned flows (do not build until the underlying feature exists)

| Planned flow | Required pattern |
|---|---|
| Import source selection and extraction configuration | Dedicated screen or step surface in the workspace; source selection separated from configuration |
| OCR language pack download/install/remove | Settings > OCR & Languages section; explicit verification/removal confirmation; no long sheet |
| Extraction review | Workspace nested route/screen; filters and field editors inline |
| Export configuration/progress/completion | Dedicated export screen with destination picker (SAF), options and result report |
| AI provider/key/default/overrides | Settings > AI & Providers screens; short dialogs only for confirmation/removal/label entry |
| Chart data editing | Dedicated panel/screen with structured table input |
| Page setup/headers/footers | Expandable panel for quick properties, dedicated screen for full setup |
| Backup/restore encrypted key export | Dedicated screens with explicit passphrase confirmation dialog; never log secrets |
| Cache/storage category cleanup | Settings section with selection and confirmation; never generic deletion of projects/originals |

## Accessibility, localization and testing

- Sheets/dialogs have accessible titles, focus trapping per Material behaviour,
  dismiss semantics, 48 dp targets and ordered TalkBack focus. Back and
  predictive back dismiss a sheet/dialog before leaving the underlying screen
  when dismissal is safe.
- Use English/Myanmar string resources with format arguments; no concatenated
  translated fragments. Avoid vague labels such as "Yes/No" when a verb is
  clearer ("Delete", "Cancel").
- Test validation, disabled states during writes, failure retention, dismissal
  and restore with JVM state tests where state is pure, Compose tests where
  available, and host screenshots for visual states. Device-only IME/TalkBack/
  predictive-back behavior must be reported as unverified until run on a
  device/emulator.
- UI.7 audited every production sheet/dialog/menu after UI.2-UI.6 changes;
  `STATUS.md` and `CHANGELOG.md` record what changed. Verification: focused
  `ProjectsViewModelTest` passed (12/12, including live validation and delete
  failure retention); compiled Compose coverage now includes
  `ProjectsScreenTest` (4 tests: validation gating, saving progress/blocking for
  name and delete, delete failure/retry), expanded `FileIntakeScreenTest` (6
  tests, adding stale-source sheet closure) and updated
  `DocumentWorkspaceScreenTest` (7 tests, including asset picker sheet and
  domain span-failure retention). Instrumentation compiled but was not executed
  because no device/emulator is attached. Host screenshot suite passed with 63
  previews, adding `ImageAssetPickerContent` and `SourceDetailsContent`
  content previews; host layoutlib does not capture popup/dialog/sheet windows,
  and device-only IME/TalkBack/predictive-back behavior remains unverified.
