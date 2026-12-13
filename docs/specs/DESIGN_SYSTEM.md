# Material 3 Expressive Design System Specification

## Principle
Every app-owned screen and interaction uses Material 3 Expressive visual language and components. Do not mix in a second design system.

## Implementation status (P0.2)
- Tokens live in `app/src/main/java/com/universaldocumentstudio/app/ui/theme/`: `Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Theme.kt` and `ThemeMode.kt`.
- Light and dark schemes map the full Material color-role set, including tonal surface containers and inverse roles. Dynamic color is used on Android 12+ only when enabled.
- Shape profiles are balanced, rounded and expressive; components must consume `MaterialTheme.shapes` rather than arbitrary radii.
- The current app screen is a live design-system preview. Theme/shape changes are temporary and explicitly unsaved; the Reset control only restores temporary preview defaults. Persistence, committed Apply/Cancel semantics, custom palettes and pure-color palettes are deferred to settings tasks.
- JVM tests enforce token ordering and contrast. Host-side screenshot tests cover light, dark, expressive-shape and 1.3x large-text previews. Instrumented UI tests require an emulator/device.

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
