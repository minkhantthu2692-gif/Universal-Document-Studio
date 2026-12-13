# Material 3 Expressive Design System Specification

## Principle
Every app-owned screen and interaction uses Material 3 Expressive visual language and components. Do not mix in a second design system.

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
