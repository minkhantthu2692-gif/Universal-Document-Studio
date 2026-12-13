# Universal Document Studio — Agentic Development Workspace

**Product:** Native Android document extraction, reconstruction, editing, AI assistance and export studio.  
**Baseline:** Kotlin + Jetpack Compose + Material 3 Expressive, local-first, modular, cloud-ready.  
**Working style:** Implement exactly one bounded feature/part at a time. Do not generate the whole application in one pass.

## Start here
1. Read `AGENTS.md` completely.
2. Read `docs/PRODUCT_BRIEF.md` and `docs/ARCHITECTURE.md`.
3. Read `docs/DECISIONS/ADR-0001-baseline.md`.
4. Select only the next unchecked task in `docs/ROADMAP.md`.
5. Read the matching specification in `docs/specs/`.
6. Implement only that task, add tests, update `docs/STATUS.md`, and stop.

For extraction work, also read the real-world specifications: `docs/specs/IMAGE_PREPROCESSING.md`, `DOCUMENT_QUALITY.md`, `OCR_HANDWRITING.md`, `LAYOUT_ANALYSIS.md`, `TABLE_FIGURE_EXTRACTION.md`, `CONFIDENCE_UNCERTAINTY.md`, `HUMAN_CORRECTION.md` and `EXTRACTION_BENCHMARKING.md`.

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
