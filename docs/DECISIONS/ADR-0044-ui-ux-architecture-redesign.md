# ADR-0044: Mobile UI/UX architecture and redesign specification

- **Date**: 2026-12-17
- **Related**: ADR-0018, ADR-0037, ADR-0041, ADR-0042, ADR-0043

## Context

The app sells itself as a native, local-first document studio, but the UI has
grown faster than its information architecture. The current shell exposes five
equal top-level destinations (`HOME`, `DOCUMENTS`, `EDITOR`, `TABLE`, `IMAGE`) [superseded by UI.2: four destinations `HOME`, `DOCUMENTS`, `PROJECTS`, `SETTINGS`],
which mixes primary application areas with content types that belong inside a
document. Project management lives inside the Home dashboard, the P2.15 review
surface exists in code but is not reachable from navigation, and P3.3-P3.5
editors are in-memory sample screens with no document workspace around them.

At the same time, the application has real foundations that the redesign must
not discard: the Material 3 Expressive tokens and existing light/dark palette,
dynamic color on Android 12+, responsive bottom bar/rail behaviour, immutable
UI state and ViewModel patterns, local-first project persistence, and honest
reporting of unsupported extraction features.

The repository also needs one authoritative UI/UX specification that future
feature work can extend without redesigning navigation for every new feature.

## Decision

1. **Primary navigation is limited to four destinations: Home, Documents,
   Projects and Settings.** Bottom navigation (compact widths) and the
   navigation rail (widths >= 600 dp) contain only these destinations. AI
   assistant, templates, export, review, OCR setup and provider configuration
   are contextual entries, not primary tabs. This is the target architecture;
   the current five-destination shell remains until the navigation redesign
   task (UI.2) implements it.

2. **A document workspace is nested under Documents.** Opening a document leads
   to a workspace that hosts its lifecycle: source/metadata, extraction and
   review, the unified editor and export. Editor content types (text, table,
   image/figure, equation, shape, chart, page layout) are not top-level
   destinations.

3. **The editor is one unified workspace with one selection-aware contextual
   toolbar.** The toolbar shows a small primary contextual set plus overflow;
   larger formatting/property controls expand into a secondary panel or a
   dedicated screen. Bottom sheets are reserved for short contextual choices,
   dialogs for short confirmations or single-value inputs, and dedicated
   screens for complex workflows. The complete rules live in
   `docs/specs/DOCUMENT_EDITOR_UX.md`, `docs/specs/CONTEXTUAL_TOOLBARS.md` and
   `docs/specs/SHEET_DIALOG_USAGE.md`.

4. **Existing in-memory editors and the review surface are preserved during the
   migration.** P3.3-P3.5 functionality is not removed. While UI.2/UI.5 are not
   complete, the sample editors remain reachable through explicitly labelled
   sample/demo entries under Documents with honest in-memory wording. The
   unwired `ReviewRoute` is connected in UI.9 once the document workspace and
   source-page preview are available. Legacy top-level editor destinations are
   removed only after their content is reachable inside the workspace.

5. **Editor persistence and state ownership stay with the established domain
   boundaries.** Editor screens own immutable UI state through state
   holders/ViewModels, never persistence. P3.9 remains the owner of
   command-based undo/redo, typing coalescing and transactional autosave.
   Review autosave stays in the existing review repository. Per-destination UI
   state must survive destination switching; ephemeral in-memory sample editors
   must say so instead of implying saved work.

6. **No new navigation or UI dependency is adopted by this documentation
   decision.** ADR-0018 already anticipates evaluating Navigation Compose only
   when nested routes, arguments and back stacks are actually implemented
   (UI.2/UI.5). If adopted later, a dedicated ADR and dependency-register entry
   are required first.

7. **Shared component and copy conventions become mandatory.** Screens remain
   content-only inside the shell's single `Scaffold`; components consume
   `MaterialTheme` color, typography and shape tokens plus the internal
   `StudioSpacing` tokens; repeated empty/loading/error/list/header patterns
   are consolidated into shared composables. All user-facing text comes from
   English/Myanmar string resources with concise, functional wording.

8. **No fake functionality is introduced by the redesign.** Every screen and
   control must correspond to implemented state or be clearly labelled as
   sample/demo. Future features receive documented navigation locations and
   interaction patterns now, but their screens are implemented only when their
   underlying domain capability exists.

9. **The existing visual identity is preserved.** The existing Material 3
   color schemes, dynamic color behaviour, typography and shape profiles stay;
   the redesign changes structure, hierarchy, spacing discipline and
   interaction consistency rather than introducing a new theme.

## Consequences

- New specifications: `docs/specs/MOBILE_NAVIGATION.md`,
  `docs/specs/DOCUMENT_EDITOR_UX.md`, `docs/specs/CONTEXTUAL_TOOLBARS.md`,
  `docs/specs/SHEET_DIALOG_USAGE.md`,
  `docs/specs/UI_COMPONENT_GUIDELINES.md` and `docs/specs/UI_REDESIGN_PLAN.md`.
- `docs/ROADMAP.md` gains an explicit UI redesign workstream (UI.0 documentation
  complete, P6.2 complete and UI.1 shared component foundation complete;
  UI.2-UI.12 pending) alongside the original roadmap. UI.2 is the next
  redesign implementation task; P6.3 remains the next original roadmap task.
- Current UI tests and screenshot references are unchanged because UI.0
  changes documentation only. No source, build, dependency, schema or string
  resource was modified.
- Future UI tasks must update these specs when implementation reveals a
  constraint, and must not present planned controls as working features.
- Limitations recorded by the audit, including three pre-existing
  `TableEditorTest` failures, the known flaky layout cancellation test, the
  unwired review route and the lack of device verification for several
  features, remain unchanged by this decision.
- Post-decision status (2026-12-17, P3.6): the in-memory equation editor model,
  Document IR mapping and unwired text-only screen now exist (ADR-0045).
  P3.7 is the next original Phase 3 task; this decision's navigation and
  workspace rules are unchanged.
- Post-decision status (2026-12-18, UI.1): `ui.components` now implements the
  shared state/header/loading/empty/error/list-card foundation for decision 7,
  and projects, intake, review and appearance consume it using existing
  Material theme roles and `StudioSpacing`. Complex feature-specific dialogs
  and review/editor cards remain local until later tasks justify consolidation.
  Palette, dynamic color, navigation, editor behavior, persistence and
  dependencies are unchanged. UI.2 is the next redesign implementation task;
  no new ADR was required for this implementation of ADR-0044.
- Post-decision status (2026-12-18, P6.2): persisted motion preferences are now
  honored through Material standard/expressive/reduced-snap motion schemes,
  system animator-scale observation and navigation fade/scale transitions, and
  the unwired appearance screen adds isolated draft motion selection and
  preview (ADR-0060). Navigation destinations, editor behavior and the
  navigation/settings decision remain unchanged; the appearance route stays
  unwired until UI.2/UI.11. UI.2 is the next redesign implementation task and
  P6.3 is the next original roadmap task.
- Post-decision status (2026-12-19, UI.4): UI.2 implemented the four primary
  destinations (Home, Documents, Projects, Settings) with per-destination state
  and nested Documents sample-editor routes; UI.3 rebuilt Home from real data;
  UI.4 rebuilt the Documents library from real imported-source metadata with
  search, sort, format filters, honest states and preserved import/details
  sheet/sample entries. Selection mode and per-document actions remain omitted
  because the source repository exposes only list/find/add. The unified editor
  workspace shell, contextual toolbar and later workspace routes remain
  unimplemented; UI.5 is the next redesign task and P6.3 the next original
  roadmap task. No ADR change was required.
- Post-decision status (2026-12-19, UI.5): Documents now owns a nested
  `DocumentsRoute.Workspace` sample workspace with one shell-owned top bar,
  portrait canvas, explicit `WorkspaceSelection`, honest `Unsaved sample` state
  and inline hosting of the existing P3.3-P3.6 text/table/image/equation sample
  editors; Back clears selection first then returns to the library. The
  workspace keeps process-local in-memory state only, with no document
  loading, persistence, P3.9 autosave hosting or project linkage; P3.7/P3.8
  routes remain unwired. A reusable P3.2 `VirtualizedPageViewer` Compose seam
  consumes the rendering layer but is not mounted to a real document source.
  Contextual toolbar (UI.6), source/extraction/review/export routes and real
  save state remain unimplemented; UI.6 is the next redesign task and P6.3 the
  next original roadmap task. No ADR change was required.
- Post-decision status (2026-12-19, UI.6): the nested sample workspace now has
  one selection-driven `WorkspaceContextualToolbar` with compact scrollable
  primary actions, short `DropdownMenu` overflow and inline expandable
  properties panel for the existing P3.3-P3.6 text/table/image/equation
  operations only. Workspace-embedded editors hide duplicate inline rows, while
  direct reusable editor screens keep them; pure JVM-tested derivation and
  model-command dispatch prevent stale cross-type actions. No shape/chart/page
  toolbar contexts, formula parser/renderer, planned formatting, persistence,
  new destination or dependency was added. Dialog/sheet cleanup (UI.7),
  source/extraction/review/export routes and real save state remain
  unimplemented; UI.7 is the next redesign task and P6.3 the next original
  roadmap task. No ADR change was required.
- Post-decision status (2026-12-19, UI.7): production sheets/dialogs/menus
  were audited against `SHEET_DIALOG_USAGE.md`: project create/rename/delete
  dialogs keep live validation, saving progress/blocking and failure
  retention; table span stays a short `AlertDialog` with inline domain-failure
  retention; the image asset chooser moved to a bounded
  `ImageAssetPickerSheet` `ModalBottomSheet`; intake details remain a short
  sheet bound to the selected source ID with stale-source cleanup and honest
  EN/Myanmar copy; intake sort and workspace overflow remain `DropdownMenu` and
  review corrections stay inline. No complex workflow moved into a sheet or
  dialog, and no destination, schema or dependency was added. Source/
  extraction/review/export routes and real save state remain unimplemented;
  UI.8 is the next redesign task and P6.3 the next original roadmap task. No
  ADR change was required.
- Post-decision status (2026-12-19, UI.8-UI.9): UI.8 added the nested
  extraction route with source/configuration/status steps, a local
  PDF/DOCX/PPTX/OCR pipeline, registered WorkManager handler and atomic result
  store. UI.9 wired the P2.15 review route as nested `DocumentsRoute.Review`
  from extraction results, bootstrapped review sessions from stored Document IR
  with existing atomic autosave, added P3.2 source preview for PDF originals and
  honest notes for unavailable/non-PDF and absent processed-variant previews.
  No new dependency, schema, processed-variant store or document-to-editor
  loading was added. UI.10 added a minimal Settings overview listing only
  backed sections (Appearance and AI & Providers) with nested `SettingsRoute`
  state and Back, plus the optional AI & Providers screen over the P5 vault,
  catalog, routing and guardrail services (multiple keys, dynamic discovery
  with manual fallback, defaults/overrides, stored health metadata, request
  limits, honest no-provider state because no provider adapter is registered).
  UI.11 reorganized the overview into `Personalization` (Appearance) and
  `Optional AI` (AI & Providers) groups using only backed sections, and
  completed Appearance with persisted theme mode and dynamic color controls
  driving an isolated live preview with Apply/Cancel/Reset; no placeholder
  categories were added. UI.12 is the next redesign task and P6.3 the next
  original roadmap task.
