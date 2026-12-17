# Unified Document Editor UX Specification

## Status

- **Target architecture designed; not implemented as a unified workspace.**
- **As implemented (2026-12-17, commit `5ee1506`):**
  - P3.3 rich text editor (`ui.editor.RichTextEditorRoute/Screen`): in-memory
    sample content, bold/italic, cluster-aware selection snapping, bounded
    undo/redo, load-sample/clear actions; no document loading or persistence.
  - P3.4 table editor: in-memory table sample, cell text, header toggle,
    adjacent axis-aligned span toggle/split, row/column insert/delete, bounded
    undo/redo; three `TableEditorTest` cases fail pre-existing.
  - P3.5 figure/image editor: in-memory model with alt text, title/caption,
    fit, normalized rotation, validated asset assignment, undo/redo; the
    preview is an explicitly labelled placeholder and does not decode bytes.
  - P3.6 equation editor: in-memory LaTeX/MathML/plain-text model, source
    metadata preservation, undo/redo and a labelled text-only preview with no
    formula renderer or parser; the reusable `EquationEditorRoute/Screen` is
    intentionally unwired pending UI.5/UI.6 and has its own inline actions.
  - P3.7 shapes/diagrams: in-memory shape/connector/group model, model-drawn
    preview, bounds/fill/stroke/rotation/layer edits, validated connector
    endpoints and group children, bounded undo/redo and Document IR mapping;
    reusable `ShapeEditorRoute/Screen` is intentionally unwired (not a
    destination). No gesture drag/resize, insertion, multi-select or path-data
    rendering yet.
  - P3.8 charts: in-memory chart model with kind, title, categories and series
    data, validated value/category/series edits, bounded undo/redo and Document
    IR mapping; model-drawn bar/line/pie/scatter/area preview; reusable
    `ChartEditorRoute/Screen` with a dedicated data editor is intentionally
    unwired (not a destination). Legends, colours, data labels, formatting and
    spreadsheet/CSV import are not implemented.
  - P3.9 command history and autosave: shared `CommandHistory` engine used by
    all six editor history wrappers with typing coalescing in the rich text
    screen; `EditorAutosaveSession`, `EditorDraftRepository`,
    `FileEditorDraftRepository` and `EditorDraftCodec` provide debounced
    transactional autosave, typed load/save failures and process-death
    recovery on the host JVM. The sample screens are not wired to autosave and
    continue to label sample mode honestly.
  - P3.3-P3.5 are exposed as three equal top-level destinations (`EDITOR`,
    `TABLE`, `IMAGE`) with no surrounding document workspace. P3.6-P3.8
    are not destinations, preserving ADR-0044.
  - P3.2 provides a Compose-free page renderer/virtualization layer with no
    Compose consumer yet. P2.15 provides a review screen that is not wired into
    navigation.
- The editor workspace, content host, selection model and contextual toolbar
  are defined here and in `CONTEXTUAL_TOOLBARS.md`; they are implemented by
  UI.5/UI.6; P3.9 provides the shared history and autosave infrastructure they
  will host.

## Core decision

The editor is **one document workspace** containing different content types.
Text, tables, images/figures, equations, shapes/diagrams, charts, page layout
and headers/footers are not separate top-level destinations and must not become
separate main tabs. Content is edited in place or through contextual panels
over the document canvas.

## Workspace anatomy

```
Document workspace (nested under Documents)
├── Workspace top bar: Back, document title, real save/processing state, undo/redo, overflow
├── Canvas: virtualized flow/fixed-page content with selection overlay
├── Contextual toolbar (bottom, above IME/safe area) for the current selection
├── Expandable secondary panel (formatting/properties) or dedicated screens
└── Optional navigator: page thumbnails/outline/properties via sheet or screen
```

- The workspace has one top app bar and one canvas. Do not nest `Scaffold`s or
  duplicate top bars inside content editors.
- The canvas is portrait-first and single-column by default. Fixed-layout pages
  scale to the viewport width; do not build a desktop three-panel layout or a
  horizontal page canvas.
- Page/content virtualisation uses the P3.2 renderer/virtualizer and bounded
  caches for large documents. Parsing, rendering, OCR and export work never run
  on the main thread.
- On compact heights/small screens, secondary formatting controls expand over
  part of the canvas or open a dedicated screen; they do not permanently
  consume canvas space.
- An outline/page navigator can open in a modal sheet when it is only a short
  picker; page setup/properties use an expandable panel or dedicated screen.

## Content types and current coverage

| Content type | Current implementation | Target in unified workspace | Planned task / notes |
|---|---|---|---|
| Text | In-memory model, bold/italic, undo/redo | Inline text editing inside the workspace; selection-aware formatting; Myanmar cluster-safe spans and IME-safe selection | P3.3 exists; document loading and richness gaps remain. Underline, font family/size, color, alignment, spacing, lists, indentation and styles are **not** implemented yet; do not display fake controls |
| Table | In-memory model, cell text, header, spans, row/column operations | Table as an in-canvas object; selection of table/cell/row/column drives contextual actions and properties panel | P3.4 exists; cell formatting, borders, alignment, table properties and complex split/merge editing are not implemented yet |
| Image / figure | In-memory model, metadata, fit, rotation, asset chooser, placeholder preview | In-canvas image/figure object with real asset preview and selection handles | P3.5 exists; crop, resize, positioning, wrapping, replacement preview and bounds editing are not implemented yet |
| Equation | In-memory LaTeX/MathML/plain-text editor, bounded undo/redo, text-only preview, source metadata retention; reusable screen unwired | Equation content object with editor for symbols/structure and preview | P3.6 model/screen exists; no parser, formula renderer, symbol palette, structural editing or workspace host yet; no fake formula control |
| Shapes / diagrams | In-memory shape/connector/group model, bounds/fill/stroke/stroke width/rotation/layer edits, validated endpoints and group children, bounded undo/redo, model-drawn Canvas preview, unwired reusable screen | In-canvas vector object insertion/selection/formatting/grouping | P3.7 model/screen exists (unwired); unified workspace host, gestures, insertion/deletion, multi-select, group-editing UI and path rendering remain planned |
| Charts | In-memory chart model (kind, title, categories, series names/units/values), bounded undo/redo, model-drawn bar/line/pie/scatter/area preview, unwired reusable data-editing screen | Data-driven chart object with embedded chart data editing | P3.8 model/screen exists (unwired); unified workspace host, legend/formatting, data labels, spreadsheet/CSV import and on-device rendering remain planned |
| Page layout | None | Page size, margins, orientation, background, headers/footers | Future task; complex setup uses a dedicated screen/expandable panel |
| Document structure | Document IR only | Section/page ordering, outline and reading order | Follows IR/editor model support |

## Selection model

- Keep one explicit selection state per workspace: no selection, text
  range/cursor, table/cell range, or a single object (image, equation, shape,
  chart) or page.
- The selection drives one contextual toolbar at a time. Do not show text,
  table, image and page controls simultaneously.
- The selected content has visible, non-color-only feedback (selection frame,
  handles, cell highlight, page indicator) and accessible state descriptions.
- Tapping outside the selection clears it or selects the containing page/block,
  following the object hierarchy. Navigating between pages clears an object
  selection that is no longer visible.
- Multi-object selection, drag handles and gesture choreography are planned
  only when the underlying content model supports them; do not implement
  gestures that cannot be applied to the model.
- Selection derivation and toolbar availability are pure functions of
  selection plus content capabilities, so they are JVM-testable.

## Text editing rules

- Preserve `TextFieldValue` selection/composition while projecting styled runs;
  snap programmatic selections to Myanmar grapheme clusters and remap spans
  when text is replaced.
- Keep formatting runs separate from raw text and preserve Document IR
  metadata on write-back. Text roles (paragraph, heading, header, footer,
  footnote) map to IR text payloads where the model supports them.
- Show only implemented inline controls. Current bold/italic controls must
  reflect the selection's actual style state; future formatting controls are
  added only with the corresponding model and tests.
- Keyboard avoidance uses IME insets; the contextual toolbar stays above the
  keyboard without obscuring the caret or selection handles.

## Table, image, equation, chart, shape and page editing

- Table: cell/row/column/table selection levels; simple span operations must
  refuse overlaps, out-of-bounds and cutting merged spans with typed errors.
  Complex structure operations use the contextual toolbar plus properties
  panel, not a long dialog.
- Image/figure: object selection shows real preview only after the asset
  decoder exists; until then the existing placeholder must stay clearly
  labelled. Edit metadata without altering original asset bytes.
- Equation: P3.6 provides the in-memory LaTeX/MathML/plain-text editor and
  bounded undo/redo. It does not parse, validate or render formulas; the
  text-only preview must stay clearly labelled, and symbol/structural controls
  must wait until a parser/renderer model supports them.
- Chart: P3.8 provides the in-memory chart kind/title/categories/series model,
  Document IR mapping and an unwired dedicated data-editing screen; IR v2 does
  not model legends, colours, data labels or formatting. Chart data editing
  stays a dedicated panel/screen rather than a cramped sheet.
- Shapes: P3.7 provides the shape/connector/group model, Document IR mapping
  and an unwired sample screen with a model-drawn preview; gestures,
  insertion and multi-object selection remain future work and the screen is
  not a top-level destination. Selection uses a dashed frame plus a text
  label, not colour alone.
- Page: selecting a page/layout affordance opens page settings in an
  expandable panel or dedicated screen; environment settings are not mixed into
  text formatting.

## State, history and persistence

- Screens receive immutable UI state and dispatch intents; ViewModels/state
  holders own selection, expansion and transient UI state. Persistence lives
  behind domain repositories.
- P3.9 provides `CommandHistory`, typing coalescing (`RichTextEditorScreen`
  currently uses it), `EditorAutosaveSession` and the atomic file draft store
  with typed failures and recovery. The sample screens still use in-memory
  history only and must not show "Saved" until UI.5/UI.6 host the session and
  document loading exists; in-memory history stays bounded.
- Save state shown in the top bar must come from real state: for example
  `Unsaved sample` for in-memory editors, or real saving/saved/failed state
  from `EditorAutosaveSession` once a screen hosts it. Never display a
  fabricated saved timestamp or progress.
- Loading a document from the repository, linking documents to projects and
  wiring draft recovery into the workspace are prerequisite work for removing
  the sample labels; until then sample mode remains explicit.

## Review integration

- Extraction review is a sibling nested route in the document workspace, not
  an editor content tab. It shows source/processed comparison, summary counts,
  low-confidence/missing items first, field corrections, reading-order moves
  and audit history as specified in `HUMAN_CORRECTION.md`.
- The P2.15 `ReviewRoute` is wired when the workspace shell and source preview
  are available (UI.9). Confidence is uncalibrated policy and must be labelled
  in plain language, never as accuracy percentages unless an engine reports a
  real calibrated value in the future.

## Interaction boundaries

- Use a single contextual toolbar for selection actions
  (`CONTEXTUAL_TOOLBARS.md`).
- Use modal bottom sheets only for short pickers/action groups
  (`SHEET_DIALOG_USAGE.md`).
- Use dedicated screens or expandable panels for export configuration, AI task
  configuration, chart data editing, page setup, OCR/extraction setup and
  provider management.
- Use `AlertDialog` only for short confirmations or single-field inputs.

## Accessibility, localization and performance

- All controls have semantic labels, state descriptions, touch targets of at
  least 48 dp, focus/keyboard support and ordered TalkBack traversal.
- English and Myanmar strings use resources; never concatenate translated
  sentence fragments or hardcode user-facing text in composables.
- Selection, focus and disabled states are never conveyed by color alone.
- Respect reduced-motion settings; editing remains usable without animation.
- Virtualize content and previews, bound bitmap caches, cancel async work when
  leaving the workspace, and never block the main thread.

## Acceptance criteria for UI.5/UI.6

- The shell exposes one document workspace nested under Documents; existing
  sample editors are reachable there with honest labels and are not top-level
  tabs.
- One contextual toolbar derives from selection; only implemented actions are
  shown; text/table/image contexts match the current models.
- Back, state restoration, English/Myanmar resources, TalkBack labels,
  screenshot previews and focused JVM state/toolbar-selection tests cover the
  new behavior.
- No persistence, crop/decoding or unimplemented formatting is claimed until
  its own task provides it.
