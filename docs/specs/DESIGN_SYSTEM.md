# Material 3 Expressive Design System Specification

## Principle
Every app-owned screen and interaction uses Material 3 Expressive visual language and components. Do not mix in a second design system.

## Implementation status (P0.2, refreshed P1.3, P6.1, P6.2, UI.1-UI.6 through 2026-12-19)
- Tokens live in `app/src/main/java/com/universaldocumentstudio/app/ui/theme/`: `Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Motion.kt`, `Theme.kt` and `ThemeMode.kt`.
- Light and dark schemes map the full Material color-role set, including tonal surface containers and inverse roles. Dynamic color is used on Android 12+ only when enabled. The existing color schemes/typography/shape profiles are preserved by the UI redesign (ADR-0044); the redesign changes structure and interaction consistency, not the visual identity.
- Shape profiles are balanced, rounded and expressive; components must consume `MaterialTheme.shapes` rather than arbitrary radii. The internal `StudioSpacing` tokens (4/8/12/16/24/28/20 dp) are the spacing baseline.
- The app root is a navigation shell (P1.1) with one `Scaffold` and top app bar; screens are content-only and do not nest scaffolds. Compact widths use a Material 3 `NavigationBar`; widths at or above 600 dp use a `NavigationRail`.
- **Current destinations (as implemented through UI.6):** four top-level destinations `HOME`, `DOCUMENTS`, `PROJECTS`, `SETTINGS` (UI.2). `Home` shows the real-data overview with quick import, recent imported documents and recent projects (UI.3); project management lives in `Projects`; `Settings` hosts the persisted appearance preferences screen. `Documents` is the SAF intake and library screen with compact library rows, display-name search, sort menu, format filter chips, result counts, honest loading/empty/filtered-empty/error states and a short metadata `ModalBottomSheet` (UI.4; the sheet still honestly states real-document viewing/editing is not available yet). Below the library, one unified "Sample document" entry opens the nested in-memory workspace (UI.5), which hosts rich text, table, image and equation editors as expandable content blocks with one explicit selection, a `Sample document`/`Unsaved sample` top bar and no persistence (three P3.4 `TableEditorTest` cases fail pre-existing). UI.6 adds one selection-driven contextual toolbar docked in that workspace with a compact primary row, overflow `DropdownMenu` and expandable properties panel using Material 3 tonal surfaces, 48 dp controls and semantic selected/disabled states.
- **Target navigation/editor architecture (partially implemented; ADR-0044):** four primary destinations, the nested Documents sample workspace and its selection-aware contextual toolbar (for text/table/image/equation) are implemented; real document loading, source/details and extract/review/export lifecycle routes, shape/chart/page toolbar contexts and broader settings categories remain pending, while production dialog/sheet cleanup is complete (UI.7). Sheets/dialogs follow `SHEET_DIALOG_USAGE.md`; migration preserves existing sample editors via honest labels until document loading exists. See `MOBILE_NAVIGATION.md`, `DOCUMENT_EDITOR_UX.md`, `CONTEXTUAL_TOOLBARS.md`, `UI_COMPONENT_GUIDELINES.md` and `UI_REDESIGN_PLAN.md`.
- The P2.15 `ui.review.ReviewScreen` exists with host previews/tests but is not wired into navigation or the shell. UI.5 adds a reusable `ui.render.VirtualizedPageViewer` seam consuming the P3.2 render layer with Material 3 styling and honest states; it is not yet mounted to a real document source.
- The live design-system preview screen remains available in code and host-side screenshot tests but is not wired into the root navigation; its theme/shape changes are temporary and unsaved. P6.1 now applies persisted theme mode, dynamic color and shape at the app root (`StudioApp`/`SettingsThemeMapping`) and adds an unwired content-only `AppearancePreferencesScreen` with isolated draft icon/shape preview, Apply/Cancel/Reset and retryable launcher failure state; P6.2 also applies persisted motion at the app root and adds isolated draft motion selection, an animated sample with Play/Reset, and draft-effective scheme resolution inside the same unwired screen. Custom palettes and pure-color palettes remain deferred to settings tasks.
- P0.9 added the first interactive Material components beyond the preview: an `OutlinedTextField`, `FilterChip` toggles, text buttons and a measurement card in the debug-only rich text spike. They follow the token, shape and typography rules above; no second design system was introduced.
- P1.3 added the project management section to the Home dashboard with Material 3 `AlertDialog`s for create/rename/delete; dialogs use `OutlinedTextField` with supporting-text validation, show save progress in the confirm button, and block dismissal while saving. Rename/delete text buttons carry per-project `contentDescription` so repeated labels stay unambiguous. UI.1 now uses the shared `ui.components` header/loading/empty/error/list-card primitives for the section's repeated screen patterns.
- English and provisional Myanmar string resources exist for every app-owned screen, including the spike. P6.7 adds a persisted System default/English/Myanmar selector (Settings > Personalization > Language) applied from Android resources at the Compose root without restart; document content stays independent, while system UI surfaces (launcher label, notifications, system pickers) still follow the device locale. See ADR-0065.
- JVM tests enforce token ordering and contrast. Host-side screenshot tests cover light, dark, expressive-shape and 1.3x large-text previews plus intake empty/registered/rejected/library/search/format-filter/filtered-empty/load-error/loading states (UI.4), workspace no-selection/text-selected/equation-selected plus table/image panel, dark image panel, expressive table panel and large-text image panel states (UI.5-UI.6) and navigation workspace compact (UI.5), page-viewer no-source/empty states (UI.5), navigation home compact, documents compact and home wide/rail states, project empty/list states, review previews and editor previews; the rich text spike has no committed screenshot because host Myanmar font coverage is unverified. Instrumented UI tests require an emulator/device that allows the Compose test host activity (the last tested device blocked it) and must not be claimed as run without one.
- **Shared component layer (implemented in UI.1):** `ui.components` provides pure `StudioContentState` precedence plus `StudioSectionHeader`, `StudioLoadingState`, `StudioEmptyState`, `StudioErrorState` and `StudioListCard`, using existing `MaterialTheme` roles and `StudioSpacing`; projects, intake, review and appearance are the first consumers. Complex or genuinely different feature patterns remain local and are consolidated only when a later UI task touches them, per `UI_COMPONENT_GUIDELINES.md`.

## Required foundations
- Material 3 color roles and tonal surfaces.
- Material typography scale with readable hierarchy.
- Expressive shape tokens with a restrained, consistent shape family.
- Material components for buttons, cards, dialogs, navigation, drawers, menus, switches, sliders, chips, tabs, progress and snackbars.
- Consistent elevation, state layers, focus, pressed, disabled and loading states.
- Dynamic color on supported Android versions, with graceful fallback.
- Light, dark and follow-system themes.
- Custom Material palette and pure-color palette modes.
- English and Myanmar string resources.

## Theme modes
1. System
2. Light
3. Dark
4. Wallpaper dynamic color (where supported)
5. Custom Material palette
6. Pure color palette

Theme preview must be live but temporary until Apply. Provide Reset to default.

## Shape system
Offer a small set of controlled shape profiles (for example: balanced, rounded, expressive). Apply tokens consistently to cards, dialogs, buttons, sheets and containers. Avoid per-component arbitrary shape settings.

## Motion
Provide system default, reduced, and restrained/expressive motion profiles. Respect system animator scale and accessibility settings. Never make motion necessary to understand state.

P6.2 honors the persisted `MotionPreference` through `ui.theme.MotionProfile` and Material `MotionScheme`: system uses `MotionScheme.standard()`, expressive uses `MotionScheme.expressive()`, and reduced uses a private snap-only scheme for every spatial and effect spec. `rememberSystemAnimatorScale` reads and observes `Settings.Global.ANIMATOR_DURATION_SCALE` with a safe fallback when inaccessible; `resolveEffectiveMotionProfile` forces reduced when the scale is zero or invalid. `UniversalDocumentStudioTheme` provides the effective state through `LocalStudioMotion`, and `StudioNavigationShell` fades/scales destination content with the active scheme's specs. The appearance screen offers System/Reduced/Expressive draft selection plus an isolated live preview that nests the draft theme, dynamic color and shape with an animated Play/Reset sample; it is reachable under Settings (UI.11), while device runtime transitions, system scale changes and reduced-motion accessibility behavior remain unverified (ADR-0060).

## App icon
Provide in-app icon preview and supported adaptive/monochrome asset variants. Explain Android launcher limitations; do not promise runtime icon replacement on every launcher/device.

P6.1 implements three adaptive foreground/background preview variants (`STUDIO`, `MIDNIGHT`, `PAPER`), a themed monochrome-layer preview, standard/round adaptive icon wrappers and launcher activity aliases switched through `AppIconSwitcher`/`AndroidAppIconSwitcher` with `DONT_KILL_APP` and rollback. The preference is persisted separately from launcher refresh; launchers may cache or delay icon changes, which the screen states. The appearance screen is reachable under Settings (UI.11), and launcher/device behavior remains unverified without a device/emulator (ADR-0059).

## Layout
- Clear hierarchy and compact density.
- Navigation drawer or rail only where appropriate to screen width and navigation complexity.
- Bottom navigation for a small number of primary destinations.
- Dialogs for short decisions; bottom sheets for contextual actions; full screens for complex configuration.
- Avoid nested dialogs and excessive cards.
- Use semantic labels and accessible touch targets.
