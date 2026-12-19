# Unified Document Editor UX Specification

## Status

- **Target architecture designed; UI.5 implements the nested sample workspace
  shell, UI.6 implements its selection-driven contextual toolbar and UI.7
  completes production sheet/dialog cleanup, while document loading,
  persistence and extraction/review/export routes remain pending.**
- **As implemented (2026-12-19, UI.5-UI.7):**
  - `ui.workspace.DocumentWorkspaceScreen` is reachable through the nested
    `DocumentsRoute.Workspace` under Documents. The shell still owns the single
    top bar; inside the workspace it shows Back, `Sample document`, an honest
    `Unsaved sample` status and hides primary navigation. Back clears an active
    selection and stays in the workspace; otherwise it returns to the library.
  - The portrait `LazyColumn` canvas hosts P3.3 rich text, P3.4 table, P3.5
    figure/image and P3.6 equation as inline content blocks. Each block has a
    collapsed preview and an expanded editor; exactly one block expands for
    the current `WorkspaceSelection` (`None`, `Text`, `TableCell`, `Image`,
    `Equation`). `WorkspaceContentType` is not a top-level destination.
  - The existing editor screens were refactored into embeddable content
    wrappers with hoistable state while preserving field editing, bold/italic,
    table cell/header/span/row-column operations, image metadata/asset
    assignment, equation fields, load-sample/clear and bounded undo/redo.
    `DocumentWorkspaceState` is remembered in `StudioApp`; edits and selection
    survive destination switches in the process but reset when the process
    ends. The UI states that nothing is saved.
  - UI.6 adds one selection-driven `WorkspaceContextualToolbar` docked in
    `DocumentWorkspaceContent` above the canvas and IME/safe-area padding. It
    is hidden without selection and derives a compact scrollable primary row, a
    short overflow `DropdownMenu` and an inline expandable properties panel
    from pure JVM-tested `WorkspaceToolbarModel`/`WorkspaceToolbarCapabilities`
    for text, table, image/figure and equation selections only. Workspace
    content wrappers receive `showInlineActions = false` to remove duplicate
    inline rows; direct reusable editor screens retain them. Expansion resets
    on content-type change and disabled controls expose reasons where defined.
    No planned formatting, formula/symbol, shape/chart/page or persistence
    controls were added.
  - P3.7 shapes/diagrams and P3.8 charts keep their in-memory models,
    Document IR mapping, model-drawn previews and unwired reusable screens;
    UI.5 does not host them yet. P3.6 still has no formula parser or renderer
    and keeps its labelled text-only preview.
  - P3.9 command history, typing coalescing and `EditorAutosaveSession` remain
    available but are **not wired** to the workspace: there is no document
    loading, draft recovery hosting, repository persistence, project linkage
    or real saved/saving/failed state.
  - P3.2 renderer/virtualization/cache/coordinator now have a reusable Compose
    seam in `ui.render.VirtualizedPageViewer`: portrait scroll, visible plus
    prefetch windows, page-sizing ratios, bounded cache, loading/empty/no-source/
    unavailable-size/render-limit/unsupported/failure/retry states and
    lifecycle-safe raster release. No real source file is mounted by the
    sample workspace; only PDF has a platform renderer and device raster
    behavior is unverified. Focused JVM tests cover viewer layout, selection
    state and navigation Back behavior; Compose instrumentation is compiled
    but not device-run.
  - UI.7 moved the short image asset chooser from an `AlertDialog` to a
    bounded `ImageAssetPickerSheet` `ModalBottomSheet` (heading, radio list,
    scroll cap, caller-owned state) and kept the two-field table span input in
    a short `AlertDialog` whose domain failures stay inline without closing.
    The workspace toolbar overflow remains a `DropdownMenu`; workspace-embedded
    editors still expose no duplicate inline actions. Intake details sheet copy
    was corrected to state that the sample workspace uses in-memory content,
    does not open the imported file, and leaves the original locally unchanged.
  - UI.8 adds a nested `DocumentsRoute.Extraction` flow reachable from the
    Documents library when imported sources exist: separate source selection,
    configuration (native info or installed OCR pack choice) and persisted job
    status/result summary steps. Extraction results are stored as Document IR
    JSON plus a summary; no document loading into the editor exists.
  - UI.9 wires `ui.review.ReviewRoute` as `DocumentsRoute.Review(documentId)`,
    opened from the extraction result summary. The P2.15 review session is
    bootstrapped from the stored Document IR when no saved session exists and
    keeps its atomic autosave. The review screen adds a Source/Processed preview
    section: the original PDF file mounts the P3.2 `VirtualizedPageViewer`,
    while non-PDF, missing preview data and the absent processed image variant
    show honest notes. Low-confidence/missing-first order, filters, field
    corrections, reading-order moves, history and uncalibrated confidence copy
    are preserved. Extracted content is not loaded into the sample editor and
    review decisions are not applied back to stored IR or export yet.
- Source extraction/review/export routes and real document loading/persistence
  remain future work; extraction UI (UI.8) and nested review wiring (UI.9) are
  complete. Production dialog/sheet cleanup (UI.7) is complete. The workspace
  sample blocks continue to use the shared selection-aware contextual toolbar
  (UI.6) rather than duplicate inline action rows.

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
| Text | In-memory model, bold/italic, undo/redo; workspace sample block with UI.6 toolbar (Bold/Italic primary; undo/redo/load sample/clear overflow) | Inline text editing inside the workspace; selection-aware formatting; Myanmar cluster-safe spans and IME-safe selection | P3.3 exists and is hosted as a sample; document loading and richness gaps remain. Underline, font family/size, color, alignment, spacing, lists, indentation and styles are **not** implemented yet; do not display fake controls |
| Table | In-memory model, cell text, header, spans, row/column operations; workspace sample block with UI.6 toolbar (Header/Set span/Split primary; row/column groups in properties panel; undo/redo/load sample overflow) | Table as an in-canvas object; selection of table/cell/row/column drives contextual actions and properties panel | P3.4 exists and is hosted as a sample; cell formatting, borders, alignment, table properties and complex split/merge editing are not implemented yet |
| Image / figure | In-memory model, metadata, fit, rotation, asset chooser, placeholder preview; workspace sample block with UI.6 toolbar (rotate left/right/reset primary; fit/rotation in properties panel; asset/sample/undo overflow) | In-canvas image/figure object with real asset preview and selection handles | P3.5 exists and is hosted as a sample; crop, resize, positioning, wrapping, replacement preview and bounds editing are not implemented yet |
| Equation | In-memory LaTeX/MathML/plain-text editor, bounded undo/redo, text-only preview, source metadata retention; workspace sample block with UI.6 toolbar (undo/redo/load sample primary; empty-disabled clear overflow) | Equation content object with editor for symbols/structure and preview | P3.6 model/screen is hosted as a sample; no parser, formula renderer, symbol palette or structural editing yet; no fake formula control |
| Shapes / diagrams | In-memory shape/connector/group model, bounds/fill/stroke/stroke width/rotation/layer edits, validated endpoints and group children, bounded undo/redo, model-drawn Canvas preview, unwired reusable screen | In-canvas vector object insertion/selection/formatting/grouping | P3.7 model/screen exists (not hosted by UI.5); unified workspace host, gestures, insertion/deletion, multi-select, group-editing UI and path rendering remain planned |
| Charts | In-memory chart model (kind, title, categories, series names/units/values), bounded undo/redo, model-drawn bar/line/pie/scatter/area preview, unwired reusable data-editing screen | Data-driven chart object with embedded chart data editing | P3.8 model/screen exists (not hosted by UI.5); unified workspace host, legend/formatting, data labels, spreadsheet/CSV import and on-device rendering remain planned |
| Page layout | None | Page size, margins, orientation, background, headers/footers | Future task; complex setup uses a dedicated screen/expandable panel |
| Document structure | Document IR only | Section/page ordering, outline and reading order | Follows IR/editor model support |

## Selection model

- Keep one explicit selection state per workspace: no selection, text
  range/cursor, table/cell range, or a single object (image, equation, shape,
  chart) or page. UI.5 implements `WorkspaceSelection` (`None`, `Text`,
  `TableCell`, `Image`, `Equation`) and expands the matching inline block;
  UI.6 derives the single contextual toolbar from that selection and closes
  expansion state when the selection type changes.
- The selection drives one contextual toolbar at a time. Do not show text,
  table, image and page controls simultaneously. The toolbar is hidden for
  `WorkspaceSelection.None`.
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
- Show only implemented controls. Current bold/italic toolbar toggles must
  reflect the selection's actual style state and remain disabled with a
  selection reason without a range; future formatting controls are added only
  with the corresponding model and tests.
- Keyboard avoidance uses IME insets; UI.6 applies `imePadding` to the workspace
  root so the docked toolbar stays above the keyboard without obscuring the
  caret or selection handles (device IME behavior remains unverified).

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
  with typed failures and recovery. The UI.5 workspace and its four hosted
  sample blocks still use process-local/in-memory state only and must not show
  "Saved" until a later task hosts the session and document loading exists;
  in-memory history stays bounded. The route itself is saveable, so after
  process death the workspace opens with fresh sample content rather than
  recovered edits.
- Save state shown in the top bar must come from real state: UI.5 displays
  `Unsaved sample` for in-memory editors; real saving/saved/failed state from
  `EditorAutosaveSession` is not yet displayed anywhere. Never display a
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

## Acceptance criteria (UI.5-UI.9 complete; remaining work pending)

- The shell exposes one document workspace nested under Documents; existing
  sample editors for text/table/image/equation are reachable there with
  honest labels and are not top-level tabs (UI.5 complete).
- One contextual toolbar derives from selection; only implemented actions are
  shown; text/table/image/equation contexts match the current models and the
  toolbar is hidden without selection (UI.6 complete; no shape/chart/page
  contexts yet).
- Back, state restoration, English/Myanmar resources, TalkBack labels,
  screenshot previews and focused JVM state/toolbar-selection tests cover the
  new behavior (UI.5 state/Back/viewer and previews complete; UI.6 adds 19
  focused toolbar tests, 7 compiled Compose tests and 8 workspace previews;
  overflow popup is not captured by host layoutlib; device accessibility and
  IME behavior remain unverified).
- Sheet/dialog usage follows `SHEET_DIALOG_USAGE.md` (UI.7 complete: short
  confirmations/prompts in `AlertDialog`, short asset choice in bounded
  `ModalBottomSheet`, intake sheet bound to the current source with honest
  copy); no persistence, crop/decoding or unimplemented formatting is claimed
  until its own task provides it.
