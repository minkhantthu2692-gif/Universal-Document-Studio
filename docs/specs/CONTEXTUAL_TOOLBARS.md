# Contextual Editing Toolbar Specification

## Status

- **Target interaction model designed; not implemented as a shared toolbar.**
- **As implemented through UI.5 (2026-12-19):** the nested Documents sample
  workspace now has one explicit `WorkspaceSelection` (`None`, `Text`,
  `TableCell`, `Image`, `Equation`) and expands exactly one content block, but
  each P3.3-P3.6 editor still renders its own inline rows of
  `FilterChip`/`TextButton` controls inside that block. There is no shared
  contextual toolbar surface, overflow or expandable properties panel yet. The
  P3.7 shape/diagram and P3.8 chart screens remain unwired reusable routes with
  inline controls and are not hosted in the sample workspace. The P2.15 review
  screen uses its own filters and field editors.
- Implementation task: UI.6 (next; workspace shell UI.5 complete). Future
  content types (shapes, charts, page) plug in as their routes/models are
  hosted. The P3.6 equation screen is hosted as a sample block but has no
  formula renderer or parser.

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
| Text range / cursor | Bold, italic, undo/redo, sample load/clear (P3.3) | Bold, italic, overflow | Bounded undo/redo; expand for future formatting | Underline, font family/size, color, alignment, paragraph spacing, lists, indentation, text styles, clear formatting |
| Table cell/row/column/table | Text edit, header toggle, adjacent span toggle/split, row/column insert/delete (P3.4) | Header, span/split, add row/column | Insert/delete row/column, undo/redo; expand for table properties | Cell formatting, borders, alignment, table properties, complex split/merge |
| Image / figure | Alt text/title/caption editing, fit, rotation, asset assignment (P3.5) | Fit, rotate/reset, overflow | Alt/title/caption, asset chooser, undo/redo; expand for properties | Crop, resize, position, text wrapping, replace with real preview |
| Equation | LaTeX/MathML/plain-text editing, undo/redo, load sample/clear (P3.6); hosted as a UI.5 workspace sample block | None yet (inline actions remain inside the expanded block) | None yet | Formula rendering, symbol palette, structural editing, syntax validation, contextual toolbar integration (UI.6, future parser/renderer) |
| Shape / diagram | Shape/connector/group model with bounds, fill/stroke/stroke width, rotation, layer order, validated endpoints and group children, undo/redo (P3.7) | None yet (unwired screen has inline property controls) | None yet (inline controls cover implemented edits) | Contextual toolbar derivation, object insert/delete, gestures, multi-select and group-editing UI; path-data rendering |
| Chart | Chart kind, title, categories, series names/units/values, add/remove category and series, undo/redo (P3.8) | None yet (unwired screen has inline data controls) | None yet (inline controls cover implemented edits) | Contextual toolbar derivation, selection/workspace integration, legends, colours, data labels, formatting and spreadsheet/CSV import |
| Page / no selection | Document-level sample actions only | Document actions (undo/redo/etc.) when real | Page navigator | Page size, margins, orientation, background, headers/footers |

Note: Undo/redo belongs to the document/workspace context, not duplicated
inside every content toolbar once UI.6 hosts the shared toolbar. P3.9 provides
the shared `CommandHistory` engine, but the UI.5 workspace still hosts separate
in-memory histories inside each inline block; moving/removing those duplicates
is UI.6 work, and autosave is still not wired.

## Placement of existing sample controls

When UI.6 migrates the existing inline controls into the shared toolbar:

- Keep the current capabilities and their test coverage; do not drop row/column
  operations, span toggling, rotation, fit or asset chooser.
- Selection state must be explicit so the toolbar can be derived rather than
  hardcoded per screen. For table/cell operations, the selected cell/row/column
  level determines available actions.
- Actions call through model intents/state holders; screens do not mutate domain
  models directly or compute persistence.
- In-memory sample indication and bounded history remain visible until the
  workspace hosts the P3.9 autosave session and document loading exists.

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
  commands, including Myanmar cluster selections and table/image contexts.
- Compose UI/screenshot previews for no selection, text selection, table cell
  selection, image selection, overflow expanded and secondary panel; light,
  dark, expressive shape and large-text previews where practical.
- Instrumented/device verification of IME insets, TalkBack labels, focus order
  and Back dismissal; report honestly when no device/emulator is available.
- Tests must not assert controls for planned capabilities that are not built.
