# UI/UX Redesign Plan and Audit

## Purpose and scope

This is the Stage 1-4 deliverable of the UI/UX architecture redesign described
in the repository's redesign task (ADR-0044). It is an **audit and
specification plus incremental implementation plan**: UI.0 changed no
production UI, logic, dependencies, resources, tests or schemas. Implementation
is split into small tasks (UI.1-UI.12) in `docs/ROADMAP.md`; UI.1-UI.12 are
complete. The next original roadmap task is P6.3 backup and restore.

Audit baseline: commit `5ee1506` (2026-12-17), Phase 3 P3.1-P3.5 complete,
P3.6 next in the original roadmap. The audit compared source code and tests
against documentation rather than trusting status prose.

Post-audit update (P3.6, 2026-12-17): the in-memory equation editor model,
Document IR mapping, bounded undo/redo and an unwired reusable text-only
`EquationEditorScreen` now exist (ADR-0045). No top-level navigation,
document workspace, formula renderer, dependency or persistence was added; the
inventory below records this state where it affects the UI plan.

Post-audit update (P3.7, 2026-12-17): an in-memory shape/connector/group
model, Document IR mapping, normalized preview geometry and an unwired
reusable `ShapeEditorScreen` with a model-drawn preview now exist (ADR-0046).
No top-level navigation, document workspace, gestures or persistence was added.

Post-audit update (P3.8, 2026-12-17): an in-memory chart model (kind, title,
categories, series data), Document IR mapping, normalized preview data and an
unwired reusable `ChartEditorScreen` with model-drawn bar/line/pie/scatter/area
previews and a dedicated data editor now exist (ADR-0047). No top-level
navigation, document workspace, dependency or persistence was added.

Post-audit update (P3.9, 2026-12-17): shared command history with typing
coalescing in the rich text screen, a versioned file-backed draft repository
and an `EditorAutosaveSession` with debounced saves, retry and process-death
recovery now exist and are host-JVM tested (ADR-0048). Editor screens remain
in-memory samples and no screen is wired to autosave yet.

Post-audit update (P6.1, 2026-12-18): persisted app icon and shape preferences
now exist with adaptive/monochrome previews, launcher aliases and safe alias
switching; `StudioApp` applies persisted theme mode, dynamic color and shape.
An unwired content-only `AppearancePreferencesScreen`/route provides isolated
draft preview plus Apply/Cancel/Reset and launcher-retry states. The screen is
not added to primary navigation until UI.2/UI.11, so the five-destination shell
remains unchanged (ADR-0059).

Post-audit update (UI.1, 2026-12-18): `ui.components` now provides shared
`StudioContentState` precedence, section-header, labeled loading, empty,
error/retry and tonal list-card composables using existing `MaterialTheme`
tokens and `StudioSpacing`. Projects, intake, review and appearance consume
them without changing navigation, editor behavior, persistence, palette or
dynamic color. Focused JVM state tests, four light/dark/expressive/large-text
previews and intentional reference updates cover the adoption. UI.2 is the
next redesign implementation task; the original roadmap next task was P6.2.

Post-audit update (P6.2, 2026-12-18): persisted motion preferences are honored
through Material standard/expressive/reduced-snap `MotionScheme`s, system
animator-scale observation, app-root scheme application and fade/scale
navigation content transitions. The unwired appearance screen adds System/
Reduced/Expressive draft selection and an isolated draft-effective animated
preview with Play/Reset, while Apply persists icon, shape and motion and
launcher refresh stays icon-only. Navigation destinations, palette, schema and
dependencies are unchanged (ADR-0060). Next original roadmap task is P6.3
(backup and restore); UI.2 remains the next redesign implementation task.

Post-audit update (UI.2-UI.7, 2026-12-19): UI.2 reduced primary navigation to
Home, Documents, Projects and Settings with per-destination state and nested
sample routes; UI.3 rebuilt Home from real imported documents and projects;
UI.4 rebuilt the Documents library from real source metadata with search,
sort, format filters and honest states; UI.5 added the nested document
workspace shell under Documents, hosting the existing in-memory P3.3-P3.6
text/table/image/equation editors as expandable content blocks with an explicit
selection model and honest sample mode, plus a reusable P3.2
`VirtualizedPageViewer` seam; UI.6 added one selection-driven contextual
toolbar for that sample workspace with a compact primary row, overflow menu
and expandable properties panel covering existing text/table/image/equation
operations only, with pure JVM-tested derivation and EN/Myanmar strings.
UI.7 audited production sheets/dialogs/menus against `SHEET_DIALOG_USAGE.md`:
project create/rename/delete and table span remain short `AlertDialog`s with
live project-name validation, write/delete progress/blocking, failure
retention and inline table span domain errors; the asset chooser became a
bounded `ImageAssetPickerSheet` `ModalBottomSheet`; the intake details sheet
follows the selected source ID, clears stale selection and carries honest
EN/Myanmar copy; intake sort and workspace overflow remain `DropdownMenu`, and
review corrections stay inline. Document loading, persistence/P3.9 autosave
hosting, P3.7/P3.8 hosting, extraction/review/export routes and shape/chart/page
toolbar contexts remain unimplemented. UI.8 adds the nested extraction flow
(source selection, installed-pack OCR configuration, persisted job status and
result summary) with a local PDF/DOCX/PPTX/OCR pipeline, registered WorkManager
handler and atomic result store; document loading, review wiring and real save
state remain unimplemented. UI.9 wires the P2.15 review route into the nested
Documents routes from extraction result summaries, bootstraps review sessions
from stored Document IR with atomic autosave, exposes source preview through the
P3.2 viewer for PDF originals and keeps honest notes for unavailable/non-PDF and
unimplemented processed-variant previews. UI.10 adds a Settings overview with
only backed sections (Appearance, AI & Providers) and nested Settings routes,
plus the optional AI & Providers screen over the P5 vault/catalog/routing/
guardrail contracts: multiple keys per provider, dynamic discovery with manual
fallback, global defaults and task overrides, stored health metadata and
persisted request limits. With no provider adapter registered in production the
provider controls show an honest empty state; no health/usage status is faked,
secrets never enter UI state. UI.11 reorganizes the overview into category
groups (`Personalization` -> Appearance, `Optional AI` -> AI & Providers) and
completes Appearance with persisted theme mode and dynamic color controls plus
an isolated live preview; no placeholder categories are listed. UI.12 audited localization/accessibility and fixed real production UI gaps; device TalkBack/large-font/IME verification remains pending (no device).
next redesign task; P6.3 remains the next original roadmap task.

Related specifications:

- `docs/specs/MOBILE_NAVIGATION.md`
- `docs/specs/DOCUMENT_EDITOR_UX.md`
- `docs/specs/CONTEXTUAL_TOOLBARS.md`
- `docs/specs/SHEET_DIALOG_USAGE.md`
- `docs/specs/UI_COMPONENT_GUIDELINES.md`
- `docs/DECISIONS/ADR-0044-ui-ux-architecture-redesign.md`

## 1. Existing UI/UX audit inventory

### A. Implemented features (real and reachable or verified)

- Material 3 Expressive token foundation (`ui.theme`): full light/dark color
  roles, dynamic color on Android 12+ (theme default enabled), typography
  scale, three shape profiles (`BALANCED`, `ROUNDED`, `EXPRESSIVE`), internal
  spacing tokens; host-JVM token/contrast tests and host screenshot previews.
- Navigation shell (`ui.navigation.StudioNavigationShell`): one `Scaffold`,
  `TopAppBar`, compact `NavigationBar`/wide `NavigationRail` at 600 dp, four
  primary destinations (`HOME`, `DOCUMENTS`, `PROJECTS`, `SETTINGS`),
  saveable destination/nested state, and predictable Back behavior (UI.2).
- Home overview (`ui.dashboard`): real-data quick import, recent imported
  documents and recent projects with honest loading/empty/error states, format
  badges and Material 3 expressive presentation (UI.3). Continue editing and
  processing status remain omitted until document loading and job UI exist.
- Unified editor workspace sample (`ui.workspace`): nested
  `DocumentsRoute.Workspace` under Documents with one shell top bar, explicit
  `WorkspaceSelection`, portrait canvas and inline hosting of the existing
  in-memory text/table/image/equation editors. State is process-local and
  honestly labelled as unsaved; there is no document loading or persistence
  (UI.5).
- Contextual workspace toolbar (`ui.workspace`): one selection-driven
  `WorkspaceContextualToolbar` docked in the workspace with a compact
  scrollable primary row, short overflow `DropdownMenu` and inline expandable
  properties panel. Pure `WorkspaceToolbarModel`/`WorkspaceToolbarCapabilities`
  derivation exposes only existing P3.3-P3.6 operations: text Bold/Italic plus
  overflow undo/redo/sample/clear; table Header/Set span/Split plus panel
  row/column actions and overflow undo/redo/sample; image/figure rotation
  primary, panel rotation slider and image-only fit chips, overflow asset/
  sample/undo actions; equation undo/redo/load sample plus empty-disabled clear
  overflow. Workspace-embedded editors hide their duplicate inline rows; direct
  reusable editor screens keep them. Expansion resets on content-type change
  and semantics expose disabled reasons. No shape/chart/page contexts,
  formula/symbol controls, planned formatting or persistence were added (UI.6).
- Local project repository: Room 2.8.5, exported schema, repository interface,
  no destructive fallback; project names validated; host-JVM and device tests
  recorded for earlier phases.
- SAF file intake (`ui.intake.FileIntakeScreen`): file picker, immutable local
  source registration via existing P0.4 code, refresh state, library cards and
  a `ModalBottomSheet` showing document metadata (name, format, size, MIME,
  import time, SHA-256). UI.7 binds the sheet to the current source ID, clears
  stale selection if the source leaves the library, and rewrites the
  EN/Myanmar note honestly about the in-memory sample workspace and unchanged
  locally stored original; the short asset chooser is a bounded
  `ModalBottomSheet` and project/span dialogs keep their short `AlertDialog`
  roles.
- Document IR v2 (`domain.ir`): JSON codec, validation, v1->v2 migration,
  versioned confidence/provenance/uncertainty regions.
- Compose-free extraction/reconstruction foundations: PDF text/geometry
  adapter, DOCX/PPTX native extractors, embedded image extraction, local OCR
  pack manager, English/Myanmar printed OCR contract/engine wiring, layout and
  table analysis contracts/projection engines, quality/preprocessing contracts
  and pure engines, unsupported-only maths and handwriting boundaries,
  normalization adapters/source mapping, review/correction session model and
  atomic file autosave, page rendering/virtualization layer (P3.2).
- `domain.editor` production primitives: Myanmar cluster/text helpers, rich
  text editing model, Document IR text/table/image/figure/equation/shape/chart
  mapping, model-drawn diagram/chart previews, shared command history with
  typing coalescing, and a file-backed autosave draft session with recovery
  (P3.3-P3.9; screens remain sample/unwired as noted in section B).
- Persisted settings foundation: Preferences DataStore versioned JSON for
  theme mode, dynamic color, shape, app icon variant, motion, sound, haptics
  and notifications. P6.1/P6.2 apply persisted theme/dynamic-color/shape/motion
  at the app root and add an unwired content-only appearance screen with
  isolated icon/shape/motion previews (including an animated motion sample),
  Apply/Cancel/Reset and retryable launcher refresh (ADR-0059, ADR-0060); the
  screen is not yet a navigation destination.
- WorkManager deferrable job framework with persisted progress/failure state;
  no production handler registered yet.
- Debug/testing surfaces: host Compose screenshot preview screen (not wired
  into production navigation), debug-only rich-text/confidence-review spikes,
  committed UI screenshot references, unit/instrumented tests.
- Extraction benchmark tooling under `tools/bench/` (outside the app).

### B. Partially implemented features

- **Rich text editor (P3.3):** model and Compose screen exist with bold/italic,
  Myanmar cluster snapping, outside-span remapping, bounded undo/redo and
  sample/clear; hosted as an inline in-memory content block in the UI.5
  workspace with inline controls moved into the UI.6 contextual toolbar, with
  no document loading or formatting beyond bold/italic.
- **Table editor (P3.4):** cell text, header, adjacent span toggle/split,
  row/column insert/delete, undo/redo, IR payload mapping; hosted as an inline
  in-memory content block in UI.5 with its implemented operations moved into
  the UI.6 contextual toolbar and expandable properties panel. Three
  `TableEditorTest` cases fail in the committed tree and remain unresolved.
- **Figure/image editor (P3.5):** alt/title/caption, fit, normalized rotation,
  validated asset choice, undo/redo, typed failures, IR mapping; hosted as an
  inline in-memory content block in UI.5 with rotation/fit/sample/asset actions
  in the UI.6 contextual toolbar and properties panel. Preview is an explicit
  placeholder and does not decode the asset.
- **Equation editor (P3.6):** in-memory LaTeX/MathML/plain-text model, source
  metadata retention, IR mapping, bounded undo/redo and a labelled text-only
  preview; hosted as an inline sample content block in the UI.5 workspace with
  its undo/redo/sample/clear actions in the UI.6 contextual toolbar and still
  has no formula parser or renderer.
- **Shape / diagram editor (P3.7):** in-memory shape/connector/group model,
  bounds/fill/stroke/rotation/layer edits, validated endpoints and group
  children, bounded undo/redo, Document IR mapping and a model-drawn Canvas
  preview; reusable Material 3 route/screen remains unwired and is not hosted
  by UI.5; no gestures, insertion, multi-select or path-data rendering.
- **Chart editor (P3.8):** in-memory chart kind/title/categories/series model,
  validated value/category/series edits, add/remove category and series,
  bounded undo/redo, Document IR mapping and model-drawn bar/line/pie/scatter/
  area preview; reusable Material 3 route/screen remains unwired and is not
  hosted by UI.5, with a dedicated data-editing section; no legend, colour,
  data-label, formatting or spreadsheet/CSV import support.
- **Human correction UI (P2.15):** production review model, `ReviewViewModel`,
  `ReviewScreen` and host previews exist; the route is **not wired** into
  navigation, has no source-page/processed preview or real engine
  re-recognition, and is verified only on host JVM/screenshots.
- **Page rendering (P3.2):** Compose-free renderer, virtualization, bounded
  cache and coordinator exist with a platform PDF renderer; UI.5 adds a
  reusable `VirtualizedPageViewer` Compose seam (portrait scroll, sizing,
  lifecycle-safe raster release, honest states and retry) but it is not mounted
  to a real document source or loading layer yet; non-PDF renderer returns
  typed unsupported.
- **Settings (P1.5, P6.1, P6.2):** values persist; P6.1/P6.2 now apply persisted
  theme mode, dynamic color, shape and motion at the app root and provide an
  unwired content-only appearance screen for icon/shape/motion draft previews,
  Apply, Cancel, Reset and launcher-refresh retry. Motion previews use a nested
  draft-effective scheme and an animated Play/Reset sample. The screen is
  reachable from Settings (UI.11); P6.3-P6.7 added Backup & Restore, Storage &
  Files, Cache Management, Fonts and the Language selector (ADR-0059 to
  ADR-0065). Palette UI and editor/OCR/privacy/about settings UI are still
  absent.
- **Project management (P1.3):** CRUD works inside the Projects destination
  (UI.2); not linked to imported documents, no search/filter/sort, no undo for
  deletion. Home shows only recent project rows (UI.3).
- **File intake (P0.4/post-P0.13):** imports and metadata sheet work; the shell
  copy still says viewing/editing is not implemented and the intake flow is not
  connected to extraction/review/editing.
- **OCR language packs / extraction engines:** domain managers and adapters
  exist with typed results; no UI, no download flow, no pipeline assembling
  extracted content into a project document, and no on-device OCR/layout
  accuracy claim.
- **Jobs:** framework and persisted progress exist; no handler or user-visible
  job/progress UI yet.
- **Localization:** English and Myanmar resources exist (Myanmar provisional)
  and P6.7 adds a persisted System default/English/Myanmar selector applied at
  the Compose root from Android resources without restart (content language
  stays independent; system UI surfaces still follow the device locale);
  Myanmar host font/screenshot coverage is limited; on-device Myanmar
  IME/TalkBack is unverified (ADR-0065).
- **Accessibility/adaptive behavior:** responsive bar/rail and screenshot
  previews exist; TalkBack, focus order, large-text device behavior and
  predictive Back are unverified because Compose test-host execution was
  blocked on the last physical device and hosts no emulator.

### C. Planned or documented but not implemented

- Phase 4 exporters (PDF/DOCX/PPTX/HTML/Markdown, fidelity reporting).
- Phase 5 optional BYOK AI: encrypted key vault, provider adapters, dynamic
  model catalogs, multiple keys, global/task defaults, health status, usage
  guardrails, writing/translation/Q&A/figure-table-chart assistance.
- Phase 6: app icon/shape/motion preferences persistence, theme/shape/motion
  root wiring, the unwired appearance screen, backup/restore, file path
  management, cache management, font manager and the app language selector
  are implemented (P6.1-P6.7); palette UI, performance/security testing (P6.8)
  and optional cloud sync remain later work.
- Full OCR/quality/preprocessing pipeline wiring, extraction-to-project
  document assembly, additional OCR language downloads, real handwriting/maths
  recognition, full layout/region and complex table recognition, full
  deterministic confidence calibration.
- Document loading/persistence in the editor, project-document linking,
  search/sort/filter/selection mode, export flow, settings screens, AI UI.
- Target UI architecture from the new specifications: four primary destinations
  are implemented (UI.2); a nested Documents sample workspace and reusable
  page-viewer seam now exist (UI.5); a selection-driven contextual toolbar for
  the sample workspace's text/table/image/equation blocks is implemented (UI.6)
  and production sheet/dialog/menu cleanup is implemented (UI.7). Document
  loading, extraction/review/export routes, shape/chart/page toolbar contexts
  and remaining shell surfaces are still planned.

### D. Existing UI problems identified

1. **Navigation conflates areas and content types.** Five equal top-level
   destinations include `EDITOR`, `TABLE` and `IMAGE`, which are document
   content types. `DOCUMENTS` is only an intake screen. Projects are buried in
   Home. There is no Settings destination.
2. **No document workspace.** The sample editors have no document context,
   no source/metadata surface, no extraction/review path, no export path and no
   linkage to imported files or projects.
3. **Orphaned review flow.** The P2.15 review screen has tests and previews
   but is unreachable from the app; its capabilities are invisible to users.
4. **Stale or misleading copy.** The intake metadata sheet still says
   viewing/editing is not implemented while several editor screens exist; the
   Home dashboard has old descriptions; documentation in several files claims
   outdated phase states (see section 3).
5. **In-memory editing presented as a destination.** Tab switching clears
   non-current screen composition state, and there is no autosave/save
   indication. Sample editors can be mistaken for persistent work; document
   loading and hosting the P3.9 autosave session in the workspace are required
   before persistence claims.
6. **Inconsistent control patterns.** Each editor invents its own inline row
   of buttons/chips; there is no selection-aware toolbar, expandable properties
   panel or overflow convention. Undo/redo is duplicated per content type.
7. **Repeated hand-built state patterns.** Empty/loading/error layouts and
   section headers are implemented separately across intake, projects and
   review; cards are used inconsistently. There is no shared component layer.
8. **Dialog/sheet taxonomy is ad hoc.** Existing `AlertDialog`s and the
   metadata `ModalBottomSheet` are mostly reasonable individually, but there is
   no usage rule preventing future workflows from becoming sheets or nested
   dialogs; the asset chooser/span input would not scale to complex editing.
9. **Documents destination lacks library capabilities.** No search, sort,
   filter, selection mode, file-type indicators beyond existing cards,
   rename/move/delete/share via library, or a real document details/workspace
   destination. Imported-document metadata is only in a sheet.
10. **Home is not action-oriented.** It does not surface recent documents or
    continue-editing because document loading does not exist; quick actions and
    project summaries are limited to what is built.
11. **Settings and theme persistence are disconnected.** Persisted settings
    are unused by the theme; theme/shape previews exist only in an unwired
    host/debug screen; there is no Settings destination or section hierarchy.
12. **Localization/accessibility gaps are unverified rather than proven.**
    Strings exist in both locales, but in-app language choice is absent,
    Myanmar copy is provisional, and device TalkBack/focus/IME/reduced-motion
    checks cannot be claimed from host previews.
13. **Dashboard/card risk.** Current screens are not heavily decorated, but
    the redesign must avoid replacing structure with extra cards, icons,
    gradients or AI-dashboard styling; the existing palette and typography are
    to be preserved.

### E. Missing navigation or interaction patterns

- Four-destination primary navigation and nesting of document lifecycle under
  Documents; Projects and Settings destinations.
- Per-destination state preservation and a real nested Back stack; deep-link
  resolution to parent stacks if deep links are added later.
- Unified document workspace: source/details, extraction configuration,
  progress, review, editor and export as sibling/parent-child flows.
- Unified selection model and contextual toolbar for text, table, image and
  future equation/shape/chart/page content in one canvas.
- Source/processed comparison view for extraction and review; virtualized page
  viewer consuming the P3.2 renderer.
- Editor save/load state, autosave feedback, unsaved-change protection and
  honest sample-mode indicators until the workspace hosts the P3.9 autosave
  session and document loading exists.
- Document library interaction patterns: search, sort/filter, selection mode,
  bulk actions, empty/error states and details.
- Settings category list/detail hierarchy with live isolated theme preview and
  Apply/Cancel/Reset semantics.
- Extraction workflow separation: source selection vs extraction options;
  honest quality/OCR/language capability messaging; no fake download/install
  or recognition completion.
- AI optionality: contextual task entry and Settings-only provider management;
  no AI tab or setup requirement for core work.
- Export flow with format/options/destination/progress/result.
- Shared state headers, empty/error/loading components and consistent
  feedback/snackbar patterns.
- Accessibility interaction patterns: focus order, semantics, non-color-only
  selection, large text, reduced motion and IME-safe toolbars.

### F. Technical limitations affecting the redesign

- P3.3-P3.9 editor models and screens are in-memory samples (P3.9 provides a
  separate draft autosave session/repository that no screen hosts yet); there
  is no document-loading layer, no repository for editable document
  workspaces, no workspace save feedback and no project-to-document link.
- P3.2 rendering had no Compose consumer at audit time; UI.5 adds a reusable
  `VirtualizedPageViewer` seam but not real document wiring, and only PDF has a
  platform page renderer; other formats return typed unsupported. Page viewer
  integration must respect bounded caches/virtualization and cannot assume
  raster previews for every format.
- P2.15 review is disconnected from extraction and editors; no extraction
  pipeline assembles normalized results into a project document; most engine
  results are Compose-free and not wired into UI workflows.
- Settings persistence exists but is not consumed by `UniversalDocumentStudioTheme`
  or any UI; theme preview screen is not wired and is debug/host-test oriented.
- Dynamic color is a theme default, not user-controlled; no in-app locale
  switching; no custom/pure-color palettes or app-icon selection UI.
- At UI.0 audit time there were no export, AI, backup/restore, font manager,
  cache manager or cloud layers; the redesign documents integration points
  without building fake surfaces.
- Pre-existing quality issues outside UI.0: three failing `TableEditorTest`
  cases (P3.4); known flaky/hanging `LocalLayoutAnalyzerTest.cancellationPropagatesAndStopsBlockingEngine`
  preventing a claimed full unit-test pass; previously recorded instrumented
  initialization/render failures (`PlatformPdfTextExtractorTest`,
  `PlatformPdfPageRendererInstrumentedTest`) and MIUI Compose test-host
  restriction; no attached device/emulator for current UI verification.
- The five-destination enum, string resources, navigation tests and screenshot
  references are tightly coupled to the current shell; changing destinations
  intentionally updates those tests/references in the same task.
- Navigation Compose is not in the build (144 runtime modules baseline). If
  nested routing needs it, dependency/license/size verification and an ADR are
  required before adoption.

## 2. Recommended navigation architecture (summary)

- Primary destinations: **Home, Documents, Projects, Settings**; compact
  `NavigationBar`, wide `NavigationRail` at >= 600 dp.
- Documents owns the document library and nested workspace (Source/details,
  Extract, Review, Editor, Export); editor content types are inside one
  workspace, never primary tabs.
- Contextual features (AI assistant, export, OCR setup, provider settings,
  review) are entered from their relevant document/settings context. Templates
  are not a destination unless committed later. No cloud UI in the initial
  release.
- Existing sample editors remain reachable during migration via honest sample
  entries; legacy top-level destinations are removed only after workspace
  reachability.
- Full rules: `docs/specs/MOBILE_NAVIGATION.md`.

## 3. Documentation consistency fixes made in UI.0

The audit found stale status statements; this task corrected them in the
synchronized docs without changing code:

- `README.md`: Phase 3 status refreshed to P3.1-P3.5 complete/P3.6 next; UI
  redesign documentation linked; stale "two destinations" wording removed.
- `docs/PRODUCT_BRIEF.md`: implementation status updated from P0-era to
  current Phase 3 state with honest UI redesign status.
- `docs/ARCHITECTURE.md`: status header and navigation/UI boundaries updated;
  in-memory editor and review surfaces accurately described; new UI specs/ADR
  referenced.
- `docs/ROADMAP.md`: Phase 2/Phase 3 status line corrected; UI workstream
  (UI.0-UI.12) added.
- `docs/ROADMAP_TASK_PROMPTS.md`: status line, UI prompts added.
- `docs/specs/DESIGN_SYSTEM.md`: implementation status refreshed from the
  outdated "two destinations" description to the actual five-destination shell
  and target architecture; links to component/navigation specs.
- `docs/specs/SETTINGS.md`: current persisted-settings status retained; target
  Settings destination organization aligned with `SETTINGS.md` categories and
  the navigation spec.
- `docs/specs/DOCUMENT_IR.md`: corrected the stale "no production editor maps
  to it yet" statement (P3.3-P3.5 map payloads in memory; persistence pending).
- `docs/specs/HUMAN_CORRECTION.md`: added review UI placement/status note.
- `docs/TESTING/TEST_STRATEGY.md`: added UI redesign testing expectations.
- `docs/specs/AGENTIC_WORKFLOW.md`: documentation-consistency references for UI
  work.
- `docs/DEPENDENCIES.md`: recorded that UI.0 added no dependency and Navigation
  Compose remains unevaluated/not adopted.
- `docs/STATUS.md` and `docs/CHANGELOG.md`: UI.0 record and next task.

## 4. Future feature integration strategy

Each future capability gets a documented home and interaction pattern before a
screen exists. Implementation requires its domain contract/model and tests
first; no empty placeholder destinations.

| Future capability | Navigation location | Intended pattern | Prerequisites |
|---|---|---|---|
| Advanced OCR / handwriting | Extract config, Review, Settings > OCR & Languages | Offline pack management; per-region review; plain-language unsupported/low-confidence states | Real engines + calibration evidence; pack downloader; pipeline wiring |
| Image enhancement/preprocessing | Extract/Review | Quality summary with recommended adaptive steps; original/processed comparison | Pipeline persistence, variant storage/UI consumer |
| Layout/table/figure reconstruction | Review / Editor | Low-confidence-first review; table structure editing; source overlay | Normalized IR merge/assembly, review UI wiring |
| Contextual editing toolbar | Editor workspace (docked above safe area/IME) | Selection-driven compact primary row, short `DropdownMenu` overflow and inline expandable properties panel; only implemented content operations | UI.5 selection model; UI.6 implements text/table/image/equation contexts with pure JVM-tested derivation; shape/chart/page contexts wait until those editors are hosted and expose selectable capabilities |
| Equation editor | Editor workspace | Selection-aware equation object editor and preview | P3.6 model/screen exists and is hosted as an inline sample content block in UI.5; undo/redo/sample/clear are in the UI.6 contextual toolbar; future parser/renderer and symbol/structure controls pending |
| Shapes/diagrams | Editor workspace | Object insertion/selection/formatting; expandable properties | P3.7 model, IR mapping, model-drawn preview and unwired sample screen exist; UI.5 hosts only text/table/image/equation; workspace host for shapes, insertion/multi-select/gestures and path rendering planned |
| Chart creation/editing | Editor workspace | In-canvas chart object; dedicated data-editing panel/screen | P3.8 model, IR mapping, model-drawn preview and unwired sample data-editing screen exist; UI.5 hosts only text/table/image/equation; workspace host for charts, legend/formatting, data labels and spreadsheet/CSV import planned |
| Chart/figure/table AI assistance | Contextual document action | Scope preview, task config overrides, accept/reject flow; no auto-upload | P5.x vault/providers/usage guardrails |
| DOCX/PPTX support/export | Import + Export | Source selection/extract config; workspace export with fidelity report | Export adapters P4.x + pipeline |
| Backup/restore | Settings > Backup & Restore | Dedicated screens, validation/preview, explicit encrypted key backup | P6.3 storage/encryption design |
| OCR language packs UI | Settings > OCR & Languages + Extract picker | Installed/available states, verified install/remove, offline availability | Download source/licensing/checksum flow |
| Font manager | Settings > Fonts | List/preview/import, fallback and license metadata | P6.6 implements the Settings `Content` catalog/preview/import subset with honest system-metadata limits; editor application and export embedding remain pending, and export may not embed silently |
| Optional cloud sync | Future | No UI until an approved phase defines accounts/conflicts/encryption | Cloud-ready repository interfaces only |

## 5. Prioritized redesign implementation roadmap

Task ordering follows the redesign guidance and adjusts for real dependencies.
Tasks are intentionally small; each is its own session/commit and must preserve
existing functionality and tests.

| Task | Scope | Depends on | Exit criteria |
|---|---|---|---|
| UI.1 (complete) | Theme and component foundation audit: consolidate shared screen/state primitives (empty/loading/error/section header/row patterns), screen content conventions, theme token usage; keep current palette and behavior | UI.0 | Shared components + previews/screenshot coverage; no visual identity change; no navigation change |
| UI.2 (complete) | Main navigation redesign: Home/Documents/Projects/Settings destinations; move project management to Projects; nest/label sample editors under Documents; preserve per-destination state and Back; intentional test/screenshot updates | UI.1; Settings tab only after a real section exists (UI.11) | Four primary destinations (Settings appears with its first backed section; no dead tab), reachable preserved functionality, honest sample labels, nav state/back tests, EN/MY strings |
| UI.3 (complete) | Home screen cleanup: recent documents/projects/quick import only from real data; remove stale copy; concise Material 3 expressive layout | UI.2 + real document data available for each shown item | No fabricated recents/status; honest empty/loading/error states; 8 focused VM tests, 4 Home previews, updated nav Home references |
| UI.4 (complete) | Documents screen redesign: real-data library rows with format badges, display-name search, newest/name/size sort, format filter chips, result counts, honest loading/empty/filtered-empty/error states, preserved details sheet and SAF import entry; selection mode and document delete/rename/open omitted because the repository exposes only list/find/add | UI.2; document repository/linking | Only real actions exposed; mobile list density; 9 focused JVM tests; 9 intake previews (51 total) |
| UI.5 (complete) | Unified document editor workspace shell: nested workspace route, virtualized canvas/source viewer seam, explicit selection model, honest sample mode; host existing P3.3-P3.6 editors | UI.2; P3.9 autosave session (host wiring still not done); P3.2 viewer seam | Nested workspace with shell-owned top bar and portrait canvas; P3.3-P3.6 hosted inline with no top-level tabs; honest unsaved-sample state; reusable viewer seam; 28 focused JVM tests, 57 screenshot previews, compiled instrumentation |
| UI.6 (complete) | Contextual editing toolbar: selection-driven primary toolbar + overflow + expandable panel; integrate existing text/table/image/equation controls | UI.5; content models | One toolbar hidden without selection; only implemented actions shown (no formula rendering/symbol controls); pure derivation 19 JVM tests + 7 compiled Compose tests; EN/MY strings and semantics; 8 workspace previews (61 total) |
| UI.7 (complete) | BottomSheet/dialog/menu cleanup across production screens: classify/remediate project/span dialogs, asset chooser, intake details sheet and compact menus; remove stale copy | UI.2-UI.6 | Audit complete; project validation/progress/failure retention; span domain failures retained inline; asset chooser bounded `ModalBottomSheet`; intake details bound to current source with honest copy; JVM + compiled Compose tests; 63 screenshot previews |
| UI.8 (complete) | Import and extraction UI: separate source selection from extraction configuration; progress/error/status; OCR language choices and quality/preprocessing options that exist | UI.2/UI.4; extraction-to-project pipeline; P4 job handlers | Honest states only; no fake recognition/download claims; device checks reported |
| UI.9 (complete) | Extraction review UI wiring: connect P2.15 review into workspace; source/processed comparison and field/reading-order flows | UI.5; source viewer consumer | Review reachable; confidence labelled uncalibrated; autosave/recovery verified |
| UI.10 (complete) | AI and provider settings UI: provider/key management, dynamic models, defaults/overrides, health/usage states | Phase 5 vault/provider/catalog contracts; minimal Settings overview added for hosting; full UI.11 shell still pending | Optional setup; no fake health/usage; keys never logged/plaintext; honest no-provider state; 12 host-JVM ViewModel tests, compiled Compose tests, 75 previews |
| UI.11 (complete) | Settings reorganization: categorized overview (`Personalization` -> Appearance, `Optional AI` -> AI & Providers); completed Appearance with persisted theme mode/dynamic color/icon/shape/motion, isolated live preview and Apply/Cancel/Reset; only backed sections listed | UI.1/UI.2; persisted settings wiring | Categorized overview with no placeholder categories; live preview isolated from committed settings; 14 ViewModel + mapping tests, compiled Compose tests, 75 previews |
| UI.12 (complete) | Localization and accessibility review: EN/MY parity, TalkBack/live-region/label fixes, 48 dp/FlowRow large-text fixes, IME inset consumption, separator/format localization, screenshot/build/lint/test verification | All preceding UI tasks | Device/emulator verification pending (reported); screenshots updated for intentional changes; no color-only state |

Notes:
- P3.7-P3.9 are complete Phase 3 items and are not replaced by UI.1-UI.12.
  UI.5 completed the workspace shell without hosting the P3.9 autosave session;
  a later task must host it before making persistence, autosave or recovery
  claims, and sample-mode labels must stay until then.
- UI.3/UI.4/UI.8/UI.9/UI.10 must not create placeholder data or fake controls to
  satisfy their layouts; if a prerequisite is missing, implement only the
  honest subset and document what remains.
- Every task verifies build/tests/lint, updates `STATUS.md`/`CHANGELOG.md` and
  its specs, reports device limitations honestly, and stops.

## 6. Recommended next implementation task

**UI.12 - Localization and accessibility review (complete).** Audited production-reachable UI for EN/Myanmar resource parity, TalkBack semantics, 48 dp targets, large text, reduced motion and IME insets. Fixed real gaps only: progress labels/live regions for dynamic status, labeled Appearance dynamic-color switch, shell consumeWindowInsets+imePadding, scrollable intake details sheet, VirtualizedPageViewer description dedupe, FlowRow/min-size large-text fixes for review/appearance/badge controls, localized format labels, review field edit label, workspace table-preview singular strings, AI catalog notice plurals and resource separators. Added StringResourceParityTest (2 JVM tests) and updated 8 intentional screenshot refs. Limitations: no device/emulator for TalkBack/large-font/IME/process-death verification; workspace toolbar trailing actions can still squeeze at very large font. The next task in the original roadmap sequence remains P6.3.