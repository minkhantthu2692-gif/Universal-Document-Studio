# Universal Document Studio — Agentic Development Workspace

**Product:** Native Android document extraction, reconstruction, editing, AI assistance and export studio.  
**Baseline:** Kotlin + Jetpack Compose + Material 3 Expressive, local-first, modular, cloud-ready.  
**Working style:** Implement exactly one bounded feature/part at a time. Do not generate the whole application in one pass.

## Current status (2026-12-19)
- Phases 0-5 are complete (P0.1-P0.15, P1.1-P1.5, P2.1-P2.16, P3.1-P3.9, P4.1-P4.5, P5.1-P5.10). P6.1 app icon and shape preferences and P6.2 animation and transition preferences are complete; the next original roadmap task is P6.3 backup and restore. The UI/UX redesign workstream (ADR-0044) has completed UI.0-UI.10: shared components, four-destination navigation (Home, Documents, Projects, Settings), real-data Home and Documents library, nested sample document workspace with a selection-driven contextual toolbar and reusable virtualized page viewer, production sheet/dialog cleanup, the Import and extraction flow with persisted WorkManager extraction jobs and locally stored Document IR results, nested extraction review wiring with review-session bootstrap, PDF source preview through the P3.2 viewer and existing atomic autosave, and the optional AI & Providers settings section under a minimal Settings overview with encrypted multi-key management, dynamic model discovery/manual fallback, routing defaults/overrides and persisted request limits (honest no-provider state until provider adapters exist). Authoritative detail is in `docs/STATUS.md`.
- Working today: a production Material 3 Expressive shell with Home, Documents, Projects and Settings destinations; SAF intake with immutable local originals and a details sheet; a native extraction pipeline for PDF (text), DOCX, PPTX and PNG/JPEG/WEBP (installed-pack OCR) that validates and stores Document IR plus a summary; an extraction screen separate from source selection with format capability, OCR pack choice, persisted job status, cancel/retry and result summary; a unified in-memory sample workspace hosting the P3.3-P3.6 text, table, image and equation editors with an honest unsaved-sample state; local Room projects; PDF/DOCX/PPTX/HTML/Markdown export engines; optional-AI key vault/provider/catalog/routing/guardrail/service contracts with no provider UI or network adapter yet; and persisted theme, dynamic color, shape, icon and motion settings applied at the app root.
- Not built yet or unverified: real document loading into the workspace, P3.9 autosave hosting in the workspace, stored processed-image variants, applying review decisions back to stored IR or export, project-document linking, export UI, shape/chart workspace hosting, AI/provider settings UI, broader settings categories and backup/restore. On-device Burmese OCR accuracy, TalkBack/focus/IME/large-text/reduced-motion behavior and Compose instrumented tests remain device-unverified; no emulator is attached and MIUI blocked the Compose test host on the last physical device.

## Start here
1. Read `AGENTS.md` completely.
2. Read `docs/PRODUCT_BRIEF.md` and `docs/ARCHITECTURE.md`.
3. Read `docs/DECISIONS/ADR-0001-baseline.md`.
4. Select only the next unchecked task in `docs/ROADMAP.md`.
5. Read the matching specification in `docs/specs/`.
6. Implement only that task, add tests, update `docs/STATUS.md`, and stop.

For extraction work, also read the real-world specifications: `docs/specs/IMAGE_PREPROCESSING.md`, `DOCUMENT_QUALITY.md`, `OCR_HANDWRITING.md`, `LAYOUT_ANALYSIS.md`, `TABLE_FIGURE_EXTRACTION.md`, `CONFIDENCE_UNCERTAINTY.md`, `HUMAN_CORRECTION.md` and `EXTRACTION_BENCHMARKING.md`.

For UI/UX work, read ADR-0044 and `docs/specs/MOBILE_NAVIGATION.md`, `DOCUMENT_EDITOR_UX.md`, `CONTEXTUAL_TOOLBARS.md`, `SHEET_DIALOG_USAGE.md`, `UI_COMPONENT_GUIDELINES.md`, `DESIGN_SYSTEM.md`, `SETTINGS.md` and `UI_REDESIGN_PLAN.md`. The specifications describe the target and mark what is implemented, partial and planned.

## Repository and build
- GitHub: `https://github.com/minkhantthu2692-gif/Universal-Document-Studio.git` (remote `origin`, branch `main`).
- Build: `./gradlew :app:assembleDebug` with JDK 17+ and Android SDK Platform 37.1 installed. Provide `local.properties` with `sdk.dir` for local builds (never commit it).
- Toolchain baseline: AGP 9.5.3, Gradle 9.6.0, built-in Kotlin, Compose BOM 2026.12.00, `compileSdk` 37.1, `targetSdk` 37, `minSdk` 26. See `docs/DECISIONS/ADR-0002-toolchain-baseline.md`.
- Tests: `./gradlew :app:testDebugUnitTest :app:lintDebug`; compile instrumented tests with `:app:assembleDebugAndroidTest`; run host-side screenshot tests with `:app:testDebugScreenshotTestDefaultTestSuite`. Regenerate references with `:app:updateDebugScreenshotTestDefaultTestSuite` after reviewing intentional visual changes.

## Non-negotiable principles
- Native Android app; no WebView-based app shell.
- Material 3 Expressive components and visual language throughout. Do not mix unrelated design systems.
- Local-first today; cloud storage/database may be added later behind repository interfaces.
- AI setup is optional. All core document features must work without an API key or network.
- BYOK model catalogs are fetched from provider APIs where supported; never hard-code a provider's model list.
- Provider-specific multiple API keys, global AI defaults, per-task overrides, health/status, usage controls and encrypted backup/restore.
- Do not silently send document content to an AI provider. Show scope and obtain user action.
- Preserve original files and unsupported document parts wherever possible.
- Prefer native parsing before OCR/AI inference.
- Avoid main-thread file parsing, OCR, rendering, AI requests and exports.
- Do not claim perfect PDF/DOCX/PPTX fidelity. Report unsupported or uncertain elements.
