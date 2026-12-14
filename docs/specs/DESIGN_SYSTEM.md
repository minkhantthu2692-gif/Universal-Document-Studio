# Material 3 Expressive Design System Specification

## Principle
Every app-owned screen and interaction uses Material 3 Expressive visual language and components. Do not mix in a second design system.

## Implementation status (P0.2, refreshed P1.3)
- Tokens live in `app/src/main/java/com/universaldocumentstudio/app/ui/theme/`: `Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Theme.kt` and `ThemeMode.kt`.
- Light and dark schemes map the full Material color-role set, including tonal surface containers and inverse roles. Dynamic color is used on Android 12+ only when enabled.
- Shape profiles are balanced, rounded and expressive; components must consume `MaterialTheme.shapes` rather than arbitrary radii.
- The app root is a navigation shell (P1.1) with two destinations: a Home dashboard and the existing SAF intake screen as Documents. Compact widths use a Material 3 `NavigationBar`; widths at or above 600 dp use a `NavigationRail`. The shell owns the single `Scaffold` and top app bar, so screens stay content-only and do not nest scaffolds. The dashboard is local-first and does not claim viewing/editing that is not implemented. The intake destination keeps its inline refresh progress and the Material 3 modal bottom sheet with registered metadata; the sheet states that viewing/editing is not implemented. The live design-system preview screen remains available in code and host-side screenshot tests but is not wired into the root navigation; its theme/shape changes are temporary and unsaved. Persistence, committed Apply/Cancel semantics, custom palettes and pure-color palettes are deferred to settings tasks.
- P0.9 added the first interactive Material components beyond the preview: an `OutlinedTextField`, `FilterChip` toggles, text buttons and a measurement card in the debug-only rich text spike. They follow the token, shape and typography rules above; no second design system was introduced.
- P1.3 added the project management section to the Home dashboard: a `titleLarge` heading with a text-button action, `surfaceContainerHigh` project cards, an inline empty state, a `LinearProgressIndicator` while loading, an error line with retry, and Material 3 `AlertDialog`s for create/rename/delete. Dialogs use `OutlinedTextField` with supporting-text validation, show save progress in the confirm button, and block dismissal while saving. Rename/delete text buttons carry per-project `contentDescription` so repeated labels stay unambiguous.
- English and provisional Myanmar string resources exist for every app-owned screen, including the spike. An in-app language selector is not built; it follows the system locale.
- JVM tests enforce token ordering and contrast. Host-side screenshot tests cover light, dark, expressive-shape and 1.3x large-text previews plus intake empty/registered/rejected/library states, navigation home compact, documents compact and home wide/rail states, and projects empty/list states; the rich text spike has no committed screenshot because host Myanmar font coverage is unverified. Instrumented UI tests require an emulator/device that allows the Compose test host activity.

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

## App icon
Provide in-app icon preview and supported adaptive/monochrome asset variants. Explain Android launcher limitations; do not promise runtime icon replacement on every launcher/device.

## Layout
- Clear hierarchy and compact density.
- Navigation drawer or rail only where appropriate to screen width and navigation complexity.
- Bottom navigation for a small number of primary destinations.
- Dialogs for short decisions; bottom sheets for contextual actions; full screens for complex configuration.
- Avoid nested dialogs and excessive cards.
- Use semantic labels and accessible touch targets.
