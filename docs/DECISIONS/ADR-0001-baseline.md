# ADR-0001: Product and Architecture Baseline

- Status: Accepted
- Date: 2026-12-13

## Decisions
1. Native Android application using Kotlin and Jetpack Compose.
2. Material 3 Expressive is the exclusive UI design system.
3. Local-first persistence using Room/SQLite and app-private file storage.
4. Cloud integration deferred; repositories remain replaceable.
5. Hybrid document editor: flow-based rich text plus fixed-page/object canvas.
6. Versioned Universal Document IR is the canonical editing model.
7. Native parsing before OCR or AI.
8. AI is optional BYOK with dynamic model discovery where provider APIs support it.
9. Multiple API keys per provider; global defaults and per-task overrides.
10. OCR packs are local, downloadable, versioned and integrity-checked.
11. English and Myanmar localization; Unicode-first content handling.
12. Implement one bounded feature at a time.

## Consequences
- More up-front architecture work, but better extensibility.
- Some complex format features may initially remain preserved-but-not-editable.
- Model discovery differs by provider; user-entered model IDs are a fallback only when discovery is unavailable.
- Cloud sync is not part of the initial release.
