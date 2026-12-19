# Contextual Editing Toolbar Specification

## Status

- **As implemented through UI.6 (2026-12-19):** the nested Documents sample
  workspace has one explicit `WorkspaceSelection` (`None`, `Text`, `TableCell`,
  `Image`, `Equation`) and one selection-driven
  `ui.workspace.WorkspaceContextualToolbar` docked in the workspace above the
  canvas/bottom safe area and IME insets. It hides when nothing is selected and
  renders a compact horizontally scrollable primary row, a short
  `DropdownMenu` overflow and an inline expandable properties panel for the
  current selection type only. `deriveWorkspaceToolbar` and
  `WorkspaceToolbarCapabilities` are pure JVM-tested functions; actions dispatch
  through `DocumentWorkspaceState` to the existing P3.3-P3.6 models and their
  bounded histories. Expansion state is keyed by content type and resets when
  the selected type changes.
- The workspace-embedded editor content wrappers receive
  `showInlineActions = false`, so their duplicate inline rows are not composed;
  direct reusable editor screens without a workspace keep their inline rows.
  Table span and image asset chooser dialogs are opened from the toolbar as
  short `AlertDialog`s, not as extra toolbar layers.
- P3.7 shape/diagram and P3.8 chart screens remain unwired reusable routes with
  inline controls and are not hosted in the sample workspace; they have no
  toolbar contexts yet. The P2.15 review screen uses its own filters and field
  editors. The P3.6 equation block is hosted but still has no formula parser,
  renderer or symbol/structure controls.
- Implementation task: UI.6 complete; UI.7 dialog/sheet cleanup is also
  complete (asset choice is a bounded `ModalBottomSheet`, table span stays a
  short `AlertDialog` retaining domain errors inline, toolbar overflow remains
  `DropdownMenu`). Next UI task is UI.8 (import and extraction UI); future
  content types (shapes, charts, page) plug into the toolbar contract as their
  routes/models are hosted and expose capabilities.

## Goals

- Make editing controls follow the user's selection instead of crowding a
  permanent ribbon.
- Keep a compact mobile toolbar with only the most likely actions visible.
- Preserve feature discoverability through an overflow menu and an explicit
  expandable panel for secondary formatting/properties.
- Never show controls that do not map to a real model operation.

## Three-layer control model

1. **Primary contextual toolbar** - a compact horizontal row docked above the
   bottom safe area/IME. Shows 3-5 selection-primary actions for the current
   selection type plus an overflow button when more actions exist. It replaces
   the content area's default bottom bar while a selection exists; the primary
   navigation is already hidden inside the editor workspace.
2. **Secondary expandable panel** - opened from an "More formatting"/properties
   affordance. Inline/anchored panel over the canvas containing grouped
   controls (for example alignment/spacing/lists, table borders/alignment,
   image properties, page setup shortcuts). It can scroll, is dismissible, and
   never becomes a second permanent toolbar.
3. **Overflow menu / dedicated screens** - `DropdownMenu` for short command
   lists; dedicated screens for complex workflows (export, chart data, page
   setup, extraction options, AI task configuration) where continuous inline
   editing is not appropriate.

Modal bottom sheets are **not** the general host for toolbars; they are limited
to short contextual pickers and choices per `SHEET_DIALOG_USAGE.md`.

## Anatomy and layout rules

- One toolbar exists at a time. It is positioned so it does not cover the
  selection or caret; when the keyboard is open it sits above the IME inset.
- Standard row: leading selection label/icon (optional), primary `IconButton`s
  or `FilterChip`s with state, overflow `IconButton`, and an expand affordance
  when secondary controls exist. Use `MaterialTheme` tonal surfaces and tokens;
  do not nest custom floating cards.
- Buttons toggle or invoke commands; they reflect actual value state (for
  example bold active). Avoid ambiguous icon-only actions without
  `contentDescription` and tooltips where available.
- Do not include destructive or context-switching actions (delete document,
  navigate away, export) in the selection formatting row; those belong to an
  app bar/overflow or dedicated flow.
- Collapse by priority at narrow widths; never shrink touch targets below
  48 dp. Additional actions move to overflow, not into unlabelled tiny icons.

## Selection-to-toolbar matrix

Only actions with a real model operation are shown. "Planned" entries document
the future host contract; they must not be rendered as active or decorative
controls before their model exists.

| Selection | Present in the model now | Primary toolbar (implemented) | Overflow / secondary (implemented) | Planned (not yet implemented) |
|---|---|---|---|---|
| Text range / cursor | Bold, italic, undo/redo, sample load/clear (P3.3) | Bold and Italic toggles (disabled with selection-reason semantics without a range), More | Undo/redo, load sample, clear; no expandable panel | Underline, font family/size, color, alignment, paragraph spacing, lists, indentation, text styles, clear formatting |
| Table cell/row/column/table | Text edit, header toggle, adjacent span toggle/split, row/column insert/delete (P3.4) | Header toggle, Set span, Split, More, Properties | Overflow: undo/redo, load sample. Properties panel groups Rows (row above/below/delete) and Columns (column left/right/delete) | Cell formatting, borders, alignment, table properties, complex split/merge |
| Image / figure | Alt text/title/caption editing, fit, rotation, asset assignment (P3.5) | Rotate left, Rotate right, Reset rotation, More, Properties | Overflow: undo/redo, choose asset, load image sample, load figure sample. Properties panel: rotation slider; fit chips for `IMAGE` only; unknown-fit note when fit is unknown | Alt/title/caption fields remain in the expanded content block; crop, resize, position, text wrapping, real asset preview |
| Equation | LaTeX/MathML/plain-text editing, undo/redo, load sample/clear (P3.6); hosted as a UI.5 workspace sample block | Undo, Redo, Load sample | Overflow: Clear (disabled with reason when empty); no expandable panel | Formula rendering, symbol palette, structural editing, syntax validation, future parser/renderer |
| Shape / diagram | Shape/connector/group model with bounds, fill/stroke/stroke width, rotation, layer order, validated endpoints and group children, undo/redo (P3.7) | None yet (unwired screen has inline property controls) | None yet (inline controls cover implemented edits) | Contextual toolbar derivation, object insert/delete, gestures, multi-select and group-editing UI; path-data rendering |
| Chart | Chart kind, title, categories, series names/units/values, add/remove category and series, undo/redo (P3.8) | None yet (unwired screen has inline data controls) | None yet (inline controls cover implemented edits) | Contextual toolbar derivation, selection/workspace integration, legends, colours, data labels, formatting and spreadsheet/CSV import |
| Page / no selection | Document-level sample actions only | No toolbar (hidden for `None`) | None yet | Document actions when real, page navigator, page size, margins, orientation, background, headers/footers |

Note: P3.9 provides the shared `CommandHistory` engine, but the sample workspace
still hosts separate in-memory histories inside each content state holder.
UI.6 routes each contextual action to the matching holder and keeps undo/redo
out of the primary text/table/image row (text/table/image undo/redo live in
overflow; equation currently exposes undo/redo as primary actions). Unifying
these histories into a document-level command stack and wiring autosave remain
future work.

## Placement of existing sample controls (UI.6 implementation)

- Existing capabilities and test coverage were preserved: table row/column
  operations, span toggling/splitting, image rotation/fit, asset chooser and
  all sample/clear/undo/redo commands remain reachable from the toolbar,
  overflow or expandable panel. Text/table/image/equation content blocks no
  longer render duplicate inline action rows inside the workspace.
- Selection state is explicit: `DocumentWorkspaceState.toolbarCapabilities()`
  reads the current selection and model state (text range/style, table anchor
  and header, image kind/fit/assets, equation emptiness, history availability)
  and `deriveWorkspaceToolbar` maps it to primary/overflow/panel items.
- Actions call through `DocumentWorkspaceState.performToolbarAction`, which
  dispatches only to the current content type and ignores stale cross-type
  actions; Table Set span and Image Choose asset open the existing short
  dialogs from `DocumentWorkspaceScreen`. Unknown-image-fit and empty-equation
  clear are reflected in the model/panel rather than fabricated controls.
- In-memory sample indication and bounded per-editor history remain visible;
  no persistence or P3.9 autosave session is hosted yet.

## Behaviour and edge cases

- Selection clears or changes -> toolbar updates immediately; no stale action
  operates on an old selection.
- Disabled actions are used only when the context is valid but the command is
  unavailable (for example span toggle on a non-adjacent selection) and include
  a reason through semantics/help text. Unimplemented actions are not shown at
  all.
- Typed model failures (overlapping spans, invalid rotation, unknown asset)
  surface as concise inline/snackbar messages; they do not silently reset the
  toolbar or lose the selection.
- Long-press on a primary action may show a short label/tooltip; do not use
  long-press as the only way to reach a command.
- Toolbar expansion state closes on selection change unless the panel belongs
  to the new selection type.

## Accessibility, localization and motion

- Use Material 3 components; expose role, selected/toggled state and
  `contentDescription` from string resources in English and Myanmar.
- Respect 48 dp targets, focus order, keyboard navigation and switch access.
- Do not encode active formatting only by color; combine state, shape or
  background role changes with semantic state.
- Animate toolbar/panel changes lightly and respect system animator scale and
  reduced-motion settings; never make motion required to understand state.

## Testing checklist

- JVM tests for pure selection-to-toolbar availability derivation and model
  commands, including Myanmar cluster selections and table/image contexts:
  `WorkspaceToolbarModelTest` (19 tests) covers all four contexts, disabled
  reasons, initial selection sync, command mutation/history and stale-action
  rejection; `WorkspaceStateTest` covers workspace state/selection behavior.
- Compose UI/screenshot coverage: compiled `DocumentWorkspaceScreenTest` (7
  tests) covers hidden toolbar/inline suppression, table primary and panel
  toggles, overflow dispatch/dismiss, image panel/asset dialog and table span
  dialog; `WorkspaceScreenshotTest` has 8 host previews (no selection, text,
  table panel, image panel, equation, dark image panel, expressive-shape table
  panel, 1.3x large-text image panel). The overflow-expanded host preview is
  omitted because layoutlib does not capture `DropdownMenu` popup content;
  overflow behavior is covered by the compiled Compose test instead.
- Instrumented/device verification of IME insets, TalkBack labels, focus order
  and Back dismissal: not executed in UI.6 because no device/emulator is
  attached; compiled tests only. Report honestly when no device/emulator is
  available.
- Tests must not assert controls for planned capabilities that are not built.
  UI.6 does not add shape/chart/page toolbar contexts or formula/symbol
  controls.
