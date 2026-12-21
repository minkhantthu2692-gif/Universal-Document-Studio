# Mobile Navigation Specification

## Status

- **Target architecture designed; not implemented.** This document describes
  the approved destination and nesting rules from ADR-0044.
- **As implemented (2026-12-18, commit `3689195`):** a single `Scaffold` in
  `ui.navigation.StudioNavigationShell` with four primary destinations:
  `HOME`, `DOCUMENTS`, `PROJECTS`, `SETTINGS` (`StudioDestination`).
  Compact widths use a `NavigationBar`; widths >= 600 dp use a `NavigationRail`.
  `StudioNavigationState` stores the current destination plus the `DocumentsRoute`
  (library or sample editor), persists both with `rememberSaveable` via
  `StudioNavigationStateSaver`, and supports predictable Back from nested
  sample editors to the Documents library and then to Home. Project management
  moved from Home to the dedicated Projects destination. Sample editors
  (rich text, table, image) live under Documents and are explicitly labelled
  in-memory only. There is no document workspace, no Settings category forms
  (UI.11) and no navigation deep link.
- **Home cleanup (UI.3, 2026-12-19):** Home now shows only real-data quick
  import, recent imported documents and recent projects with honest
  loading/empty/error states and Material 3 expressive presentation. Continue
  editing and processing status remain omitted until document loading and job
  UI exist; Home rows route to the existing Documents/Projects destinations.
- **Documents library (UI.4, 2026-12-19):** Documents now lists imported
  sources from `SourceStore` with display-name search, newest/name/size sort,
  format filter chips, result counts, file-type badges, honest
  loading/empty/filtered-empty/error/retry states and the SAF import entry.
  Rows open the existing short metadata `ModalBottomSheet`. Selection mode and
  per-document delete/rename/open actions are not implemented because the
  source repository exposes only list/find/add. Sample-workspace entry remains
  below the library.
- **Unified sample workspace (UI.5, 2026-12-19):** `DocumentsRoute` now has
  `LIBRARY` and `WORKSPACE`. Opening the unified sample entry pushes the
  nested workspace under Documents; primary navigation is hidden while there,
  the shell top bar shows Back/`Sample document`/`Unsaved sample`, and the
  portrait canvas hosts the existing in-memory text, table, image and equation
  editors as inline content blocks instead of top-level tabs. One explicit
  `WorkspaceSelection` expands one block; Back clears selection first and then
  exits the workspace to the library. State is process-local and resets when
  the process ends; no real document loading or P3.9 autosave hosting exists.
- **Contextual toolbar (UI.6, 2026-12-19):** the nested sample workspace now
  renders one selection-driven `WorkspaceContextualToolbar` for its text,
  table, image/figure and equation blocks (primary action row, overflow
  `DropdownMenu`, expandable properties panel; hidden without selection). No
  new primary destination or content tab was added; shape/chart/page contexts
  remain unwired.
- **Post-audit status (P3.6):** an in-memory equation editor model and a
  reusable `EquationEditorRoute/Screen` exist; UI.5 hosts it as a sample
  content block and it is not a primary destination (ADR-0045). UI.6 exposes
  its existing undo/redo/load-sample/clear actions through the workspace
  contextual toolbar; no formula parser or renderer exists.
- Implementation tasks: UI.2 (primary navigation), UI.5 (editor workspace,
  complete), UI.6 (contextual toolbar, complete), UI.7 (dialog/sheet cleanup,
  complete), UI.8 (import and extraction UI, complete), UI.9 (review wiring,
  complete), UI.10 (AI and provider settings section with a minimal Settings
  overview, complete) and UI.11 (categorized Settings overview and completed
  Appearance with theme/dynamic color/live preview, complete). UI.12
  (localization and accessibility review) is next.
  See `docs/specs/UI_REDESIGN_PLAN.md`.

## Principles

- Native Android portrait-first navigation built from Material 3 Expressive
  components.
- Keep primary navigation small. Bottom navigation and the rail exist for
  application areas, not for individual tools or content types.
- Prefer one clear path per task. Complex features live inside their parent
  area as nested screens, expandable panels or contextual actions.
- Preserve user state when switching primary destinations. Re-entering a
  destination restores its previous category/tab/scroll position where that
  state exists.
- Make Android Back behaviour predictable: pop the innermost nested route
  first; at a non-Home primary destination with no nested route, return to
  Home. Never leave an in-progress editor or review decision without an
  explicit state; Back dismisses transient controls before leaving content.
- Use adaptive navigation: compact widths use a `NavigationBar`, medium and
  expanded widths use a `NavigationRail` at the existing 600 dp breakpoint.
  A navigation drawer is not required for four destinations and must not be
  added without a new information-architecture decision.

## Target destination structure

| Destination | Role | In scope | Not in scope |
|---|---|---|---|
| Home | Daily overview and shortcuts | Continue editing (when a real recent document exists), recent documents, quick import, create/open document, recent projects, active processing status | Full document library management, project administration, settings forms |
| Documents | Document library and entry point to a document workspace | Document list, search, sort, filter, selection mode, import entry, document details, nested document workspace | Global app appearance, AI provider configuration, full project administration |
| Projects | Project organization | Project list, create/rename/delete, project document membership, project-scoped recent activity | Raw file management, editor content-type tabs |
| Settings | Configuration by category | Only sections backed by real persisted settings at first (see `SETTINGS.md`) | Placeholder categories for unimplemented features |

### Documents workspace (nested)

```
Documents
├── Library (search, sort, filter, selection, import)
└── Document workspace
    ├── Source / details (metadata, original preview, provenance)
    ├── Extract / progress (source selection, extraction options, job status)
    ├── Review (human correction for extracted content, when wired)
    ├── Editor (unified content workspace; text/table/image/equation/shape/chart/page)
    └── Export (format, options, destination, progress, result)
```

Routes are conceptual in this specification; concrete route names, arguments
and a navigation library are chosen when UI.2/UI.5 are implemented. A route is
added only when its screen has a real implementation. During migration, the
existing in-memory sample editors remain reachable from an explicitly labelled
sample/demo surface under Documents so no working code is removed. The
Settings destination appears only when at least one category/section backed by
real UI exists (UI.11 may run before or with UI.2); do not add a dead Settings
tab just to reach four labels.

## Feature placement map

| Feature | Location | Interaction pattern |
|---|---|---|
| Document import | Documents library and Home quick import | SAF picker, then an honest selected-file/import summary or dedicated extraction screen; no combined multi-step BottomSheet |
| Extraction/extraction settings | Document workspace > Extract | Dedicated screen for format, processing scope, OCR language choices and quality/preprocessing options that actually exist |
| Image quality/preprocessing | Document workspace > Extract / Review | Preview plus measured status, recommended options and original/processed comparison when the pipeline exists |
| OCR language packs | Settings > OCR & Languages; referenced during extraction | Installed/available pack list, verified install/remove; extraction offers only offline-available packs and explains missing languages |
| Extraction review | Document workspace > Review | Dedicated nested route (`DocumentsRoute.Review`, UI.9) reachable from extraction results; summary, filters, field corrections, PDF source preview via P3.2 viewer, honest processed-variant note, reading order and history |
| Text editor | Document workspace > Editor | Inline canvas with selection-aware contextual toolbar |
| Table editor | Document workspace > Editor | In-canvas table selection with contextual toolbar and expandable properties; complex table structure corrections may use a panel/screen |
| Figure/image editor | Document workspace > Editor | In-canvas object selection with contextual toolbar; crop/fit/rotation controls expand as needed |
| Equation editor | Document workspace > Editor | Content object inside the document; P3.6 in-memory text-only editor is hosted as a workspace sample block (UI.5) with undo/redo/load sample/clear in the UI.6 contextual toolbar; no formula renderer or symbol controls yet |
| Shapes/diagrams, charts | Document workspace > Editor | Content objects planned in the same workspace; P3.7/P3.8 reusable screens remain unwired and are not hosted by UI.5 |
| Page layout, headers/footers | Document workspace > Editor | Page selection or page-navigator entry; complex page setup uses an expandable panel or dedicated screen |
| Projects | Projects destination; create/rename/delete dialogs | List/detail pattern; project filters stay in Projects |
| AI assistant and providers | Settings > AI & Providers for configuration; contextual entry from a document/selection when a real AI task exists | Optional; UI.10 adds the AI & Providers screen over vault/catalog/routing/guardrail contracts; no provider adapter is registered in this build, so it shows an honest empty-provider state plus request limits; no AI tab, no AI setup required for core work |
| Export | Document workspace action/Documents item action | Dedicated export screen (or bounded configuration step) with progress and fidelity report |
| Backup/restore | Settings > Backup & Restore | Dedicated screens for export/import/validation and explicit encrypted key backup |
| Fonts, cache, storage, privacy, performance, about | Settings categories | Category list -> dedicated section screens |
| Templates | Future Documents/Home entry only if templates become a committed feature | Not a primary destination; no empty destination now |
| Cloud sync | Future optional enhancement | No inactive cloud destination or UI in the initial release |

## Current-to-target mapping

| Current code surface | Target location | Migration status |
|---|---|---|
| `HOME` (dashboard + projects section) | Home for recent/quick actions; Projects section moves to Projects destination | UI.2/UI.3; projects functionality preserved during move |
| `DOCUMENTS` (`FileIntakeScreen`) | Documents library/import plus workspace/extraction/review | UI.2/UI.4 library complete; UI.5 adds nested sample workspace and reusable page-viewer seam; UI.8 adds nested extraction route (source/configuration/status); UI.9 adds nested review route keyed by extracted document id; selection/actions and real document loading pending; SAF import preserved |
| `EDITOR` sample | Document workspace > Editor sample block | UI.5: hosted inline in `DocumentWorkspaceScreen`; not a top-level tab; in-memory only |
| `TABLE` sample | Document workspace > Editor sample block | UI.5: hosted inline in `DocumentWorkspaceScreen`; not a top-level tab; in-memory only |
| `IMAGE` sample | Document workspace > Editor sample block | UI.5: hosted inline in `DocumentWorkspaceScreen`; not a top-level tab; in-memory only |
| `ui.editor.EquationEditorRoute` | Document workspace > Editor sample block | UI.5: hosted inline in `DocumentWorkspaceScreen`; not a top-level destination (ADR-0044, ADR-0045) |
| `ui.editor.ShapeEditorRoute` / `ChartEditorRoute` | Document workspace > Editor (future content blocks) | P3.7/P3.8 routes exist; not hosted by UI.5 and not top-level destinations |
| `ui.review.ReviewRoute` (wired) | Documents > Review | UI.9 nested route from extraction result summaries; host/compiled tests; device behavior unverified |
| Settings destination | Settings overview -> nested Appearance / AI & Providers screens | UI.11 organizes the overview into `Personalization` (Appearance) and `Optional AI` (AI & Providers) groups using only backed sections; Appearance now covers theme, dynamic color, icon, shape and motion with isolated live preview and Apply/Cancel/Reset; further backed sections remain absent until implemented |
| Debug preview/spike screens | Not production navigation | Remain debug/host-preview surfaces only |

## State, Back and process death

- Per-destination state (list filter/sort/scroll, workspace selection) should be
  held in a ViewModel or saved state holder rather than non-saveable composition
  state. `StudioNavigationStateSaver` persists only the current destination and
  nested Documents route; the Documents query/sort/filter state lives in the
  activity-scoped `FileIntakeViewModel` (survives destination switches and
  configuration, not process death) while list scroll uses saveable
  `LazyListState` under the shell's `SaveableStateProvider`.
- UI.5 keeps a `DocumentWorkspaceState` remembered in `StudioApp` for the
  current process: edits and the explicit selection survive destination
  switches, but are not saveable and reset after process death. The persistable
  route can reopen the workspace on a fresh unsaved sample; it never implies
  saved edits. Returning to the library preserves the library's previous filter
  and scroll position.
- Back order: transient overlay/selection -> sheet/dialog -> nested editor
  selection -> workspace/library -> Home. In UI.5, Back inside the workspace
  with an active selection clears that selection and stays; otherwise it
  returns to the Documents library. The final Back at Home follows normal
  Android activity behaviour.
- Editor and review persistence is owned by their repositories/state holders
  (P3.9 `EditorAutosaveSession` and the existing review autosave; the UI.5
  workspace is not wired to the session yet). Navigation must not imply work
  was saved when it only lives in memory; sample workspaces display that
  state honestly as `Unsaved sample`.
- Deep links (for a document/workspace section) are not required by this
  iteration. If added later, they resolve to the parent stack (Documents ->
  workspace -> section) instead of replacing the primary shell.

## Badges, labels and localization

- Navigation labels come from string resources in English and Myanmar. Labels
  are short nouns matching the product vocabulary: Home, Documents, Projects,
  Settings.
- Badges are allowed only for real aggregate state (for example a real pending
  review/processing count). Do not fabricate counts or use badges for
  decorative emphasis.
- Selected items expose Material state semantics; icons are not the only
  indication of selection. All items have at least 48 dp touch targets and
  remain reachable with TalkBack and switch access.

## Implementation prerequisites and verification

- Before UI.2, inventory all existing navigation strings/tests
  (`StudioNavigationShellTest`, `StudioNavigationState` tests and host
  screenshots) and update them with the intentional destination changes.
- If Navigation Compose is proposed for nested routes, verify current version,
  license, minSdk and transitive size, record an ADR, and update
  `docs/DEPENDENCIES.md`; the dependency baseline is 144 runtime modules and no
  navigation library is adopted yet.
- Tests for redesign work must cover destination selection, per-destination
  state restoration, Back from nested routes, English/Myanmar labels, and
  screenshots for compact bar and wide rail. Accessibility/device behaviour
  must be verified on a device/emulator; do not claim it from host previews.
