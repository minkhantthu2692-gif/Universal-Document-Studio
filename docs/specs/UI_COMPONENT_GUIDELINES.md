# UI Component Guidelines

## Status

- **Foundation implemented:** Material 3 Expressive theme/tokens in
  `ui.theme` (`Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Theme.kt`),
  the navigation shell (`ui.navigation`), Home dashboard/projects, SAF intake,
  P2.15 review surface and P3.3-P3.6 sample editor screens (the P3.6 equation
  route is unwired). Screen-specific patterns are hand-built in each feature
  today.
- **Target shared component layer:** not yet implemented. UI.1 establishes the
  shared screen/state/component conventions below; later UI tasks consume them.
- Do not add a second design system or a third-party component library for
  problems Material 3 components already solve.

## Foundations (already available)

- **Color:** use Material 3 color roles from `MaterialTheme.colorScheme`
  (`surface`, `surfaceContainer*`, `primary`, `secondary`, `tertiary`,
  `onSurface*`, `error*`, tonal pairs). Existing light/dark schemes and
  Android 12+ wallpaper dynamic color are preserved. Do not introduce one-off
  literals or decorative gradients; custom palettes/pure-color palettes remain
  planned settings features (see `SETTINGS.md`).
- **Typography:** use `MaterialTheme.typography` tokens (for example
  `titleLarge`, `titleMedium`, `bodyMedium`, `labelLarge`). Keep hierarchy
  through typography and spacing rather than extra cards, icons or colors.
- **Shape:** consume `MaterialTheme.shapes` (`extraSmall` through
  `extraLarge`) generated from the selected `ShapeProfile`
  (`BALANCED`/`ROUNDED`/`EXPRESSIVE`). No arbitrary corner radii per screen.
- **Spacing:** use the app's existing density tokens in `ui.theme.Spacing.kt`
  (`StudioSpacing`: 4/8/12/16/24/28/20 dp). When a shared token is internal,
  expose it deliberately via a theme/component API instead of duplicating
  magic numbers.
- **Insets:** the root `StudioNavigationShell` owns window insets and the
  single `Scaffold`. Content screens must not add nested `Scaffold`s,
  `TopAppBar`s or double-apply status/navigation bars. Screens that need a
  local app bar inside a nested workspace (editor/workspace) must be hosted by
  a shell that delegates that bar once.
- **Elevation:** use tonal surfaces and purposeful elevation/tonal steps; avoid
  excessive shadows, stacked cards and glass/decorative effects.

## Screen structure conventions

- A screen is a content-only composable taking immutable UI state plus
  callbacks (`onIntent` or named callbacks). It does not access repositories,
  databases or file APIs directly.
- State holders/ViewModels expose immutable state (usually a data class or
  sealed state) with loading, content, empty and error variants where the
  feature has asynchronous data. Events flow one way; UI never mutates domain
  objects directly.
- Use `LazyColumn`/`LazyRow` for lists, bounded scrolling for detail content,
  and `Modifier.testTag` on stable interactive elements. Avoid one giant
  composable and giant ViewModels.
- Put user-visible strings in `values/strings.xml` and
  `values-my/strings.xml`. Do not hardcode text in composables or concatenate
  translated fragments; use format arguments/plurals resources.

## Shared component inventory and conventions

The audit found repeated but slightly different implementations of common
patterns (empty/error/loading text, card-wrapped rows, project and review
dialogs, editor button rows). UI.1 should introduce small shared composables
for the repeated patterns rather than restyling per screen.

| Area | Convention | Current state / next action |
|---|---|---|
| App bars | One `TopAppBar` per visible hierarchy level, from the hosting shell/workspace. Title, navigation icon, concise primary actions, overflow `DropdownMenu` for rare actions | Shell owns one top bar; nested workspace bar planned for UI.5 |
| Bottom navigation / rail | Material 3 `NavigationBar`/`NavigationRail`; only primary destinations; selected state not icon-only | Present for current 5 destinations; change to 4 planned in UI.2 |
| Navigation drawer | Not used for four destinations; do not add without IA need | Not implemented; not planned |
| Buttons | `Button`/`FilledTonalButton`/`OutlinedButton`/`TextButton` by emphasis; one primary action per surface; loading state on the confirm button; no icon-only action without semantics | Existing usage varies; standardize in UI.1 |
| Icon buttons | Material `IconButton` with `contentDescription`, 48 dp target; do not use icons without accessible labels for meaningful actions | Existing screens mostly comply; audit in UI.1 |
| Cards | Use a card only when grouping a distinct item is useful; avoid wrapping every section and avoid oversized rounded cards. Prefer list rows plus dividers/surface containers for dense mobile lists | Home/project cards exist; density cleanup UI.3/UI.4 |
| Lists | Vertical list rows with clear title/supporting text, trailing metadata/action; appropriate density for portrait; selection mode with checkboxes/selected tonal state | Documents list planned UI.4 |
| Search fields | Material 3 search bar/text field with leading search icon, clear action, visible result count and empty state; no auto-search claims without data | Planned UI.4 |
| Text fields | `OutlinedTextField` with label, supporting/error text, validation and keyboard/IME type; preserve cursor/composition in editor fields | Existing in projects/editors/review; shared validation conventions UI.1 |
| Chips | `FilterChip`/`AssistChip` only for short toggles or filters with clear selected semantics; not for primary navigation | Used in intake filters/editors; align in UI.1/UI.6 |
| Dialogs | `AlertDialog` for short confirmations and single-value prompts; title, concise body, explicit confirm/dismiss; block dismissal only while a real mutation is in progress | Existing create/rename/delete and span dialogs; audit in UI.7 |
| Bottom sheets | `ModalBottomSheet` for short contextual choices/pickers/action groups; not navigation, not long forms, not complex editing workflows | Existing metadata sheet; see `SHEET_DIALOG_USAGE.md` |
| Menus | `DropdownMenu` for compact overflow/secondary commands; group labels where needed; avoid duplicate actions present both on screen and in overflow | Planned toolbar/overflow usage in UI.6 |
| Toolbars | One selection-aware contextual toolbar per editor workspace with overflow and optional expandable panel | See `CONTEXTUAL_TOOLBARS.md`; UI.6 |
| Selection controls | `Checkbox`/`Switch`/`RadioButton`/chips with label and semantic role; never color-only selection | Existing review/project toggles; standardize UI.1 |
| Progress indicators | `LinearProgressIndicator` for determinate/indeterminate jobs, `CircularProgressIndicator` for short waits; always paired with an honest label/state | Existing intake/projects/review; shared async-state component UI.1 |
| Empty states | Concise title, one helpful sentence and the single next action when meaningful; no promotional copy | Feature-specific today; shared state component UI.1 |
| Error states | Plain-language summary, retry affordance when safe, technical detail only in expandable/secondary position; never hide failed writes | Feature-specific today; shared state component UI.1 |
| Loading states | Skeleton/progress with accessible semantics; avoid flashing empty state before first load | Feature-specific today; shared state component UI.1 |
| Snackbars | `SnackbarHost` for transient, non-blocking feedback with optional undo only when an undo command actually exists | No global host yet; decide in UI.1 |

## Mobile density and layout

- Design for a portrait phone first; adapt with rail/drawer only when width
  justifies it. Do not build desktop sidebars, multi-pane horizontal workspaces,
  ribbons or web-dashboard tile grids.
- Use modest content padding and a single vertical scroll per screen; avoid
  large decorative headers, empty hero areas, excessive illustrations and
  unnecessary cards.
- Avoid duplicate surfaces showing the same action (for example the same
  action in a top bar button, toolbar and sheet).
- Keep hierarchy scannable: screen title -> section heading -> primary content
  -> supporting metadata -> actions.

## Content and microcopy

- Remove promotional/placeholder descriptions and repeated headings. Prefer
  direct labels ("Import", "Rename", "Retry", "Save") and short sentences that
  explain state or the next step.
- When a feature is not available, state it once in a concise form. Do not add
  repeated "not implemented yet" paragraphs. Sample/in-memory editors must be
  labelled as such at the point of action.
- Never fabricate completion status, save state, counts, usage, provider health
  or recognition coverage.
- Use English/Myanmar resources for every string and avoid concatenating
  translated sentence fragments.

## Accessibility and motion

- Touch targets are at least 48 dp with spacing that avoids accidental taps.
- Every interactive control has a content description/role/state; headings use
  semantics headings where useful; reading order matches visual order; fonts
  respect system scale; contrast uses theme roles.
- Focus/keyboard/switch access and TalkBack must be verified on a device or
  emulator. Host screenshot previews do not prove accessibility.
- Motion uses Material defaults while respecting system animator scale and
  reduced-motion settings; no state is communicated by motion alone.

## Testing conventions for shared components

- Add host-side screenshot previews for light, dark, expressive shape and
  large-text variants using the existing preview/reference workflow.
- Add JVM tests for state/holders and pure component logic; add Compose
  instrumented tests only for behavior that requires a UI runtime and report
  device limitations honestly.
- Component changes must update all intentional screenshot reference changes
  in the same task, review them, and keep unrelated references untouched.
