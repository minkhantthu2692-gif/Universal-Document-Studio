# Bottom Sheet and Dialog Usage Specification

## Status

- **Target usage rules designed; cleanup not yet implemented.**
- Audit of production Compose sources (2026-12-17, commit `5ee1506`, excluding
  debug-only spike/preview screens):
  - `ui.intake.FileIntakeScreen` uses one `ModalBottomSheet` to show imported
    document metadata, opened from UI.4 library rows. It still contains an
    honest "viewing and editing is not available in this build yet" note that
    must be rewritten when the workspace exists, and the sheet is currently the
    only detailed view for an imported document. UI.4 also uses `DropdownMenu`
    for compact sort choices and `FilterChip` for format filters.
  - `ui.projects.ProjectsSection` uses `AlertDialog`s for create, rename and
    delete confirmation with loading/validation state.
  - `ui.editor.TableEditorScreen` uses an `AlertDialog` for the span edit/split
    input.
  - `ui.editor.ImageEditorScreen` uses an `AlertDialog` for asset selection.
  - `ui.review.ReviewScreen` uses inline fields/groups, not sheets/dialogs, for
    corrections; the review route is not yet wired.
  - `ui.intake.FileIntakeScreen` uses a `DropdownMenu` for the compact sort
    picker (UI.4). Debug-only preview and spike screens use their own scaffolds
    but are not production surfaces.
- Cleanup task: UI.7; feature screens created later must follow this document
  from the start.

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

## Existing flow classification and target

| Existing flow | Current control | Target |
|---|---|---|
| Project create | `AlertDialog` with text field + validation | Keep as short dialog; may move to Projects destination in UI.2 |
| Project rename | `AlertDialog` with prefilled field | Keep as short dialog |
| Project delete | `AlertDialog` confirmation with saving state | Keep confirmation; add honest consequence wording if missing |
| Imported document details | `ModalBottomSheet` with metadata + honest unavailable note, opened from UI.4 library rows | Keep short metadata summary until workspace Source/details (UI.5); rewrite note then |
| Table span input | `AlertDialog`, opened from the UI.6 contextual toolbar Set span action | Keep if single short numeric choice; if span/merge workflows grow, move to expandable table properties panel (revisit in UI.7) |
| Image asset chooser | `AlertDialog`, opened from the UI.6 contextual toolbar overflow Choose asset action | Keep for short list; if asset browsing/upload/preview grows, use a dedicated picker screen/sheet with previews and validation |
| Review corrections | Inline/screen sections | Keep inline/dedicated route; only use dialog for discard/confirm when needed |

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
- UI.7 must audit every production sheet/dialog after UI.2-UI.6 changes and
  update `STATUS.md`/`CHANGELOG.md` with what was actually changed.
