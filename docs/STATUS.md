# Project Status

- Overall status: Phase 0 in progress; P0.3 complete, P0.4 next
- Current phase: Phase 0 - technical validation
- Current task: None active (P0.4 not started)
- Last updated: 2026-12-13

## Completed
- [x] Product decisions captured
- [x] Agentic workflow and Git/GitHub rules defined
- [x] Initial architecture and module boundaries documented
- [x] Real-world extraction specifications added (preprocessing, quality, OCR/handwriting, layout, tables/figures, confidence, human correction, benchmarking)
- [x] Feature specifications outlined
- [x] GitHub repository initialized locally and `origin` configured
- [x] Android repository initialized with compiling app (P0.1)
- [x] Material 3 Expressive design tokens and theme preview shell (P0.2)
- [x] Universal Document IR v1 schema approved (P0.3)
- [ ] Dependency compatibility prototype completed

## P0.1 verification
- `:app:assembleDebug` passed (AGP 9.5.3, Gradle 9.6.0, JDK 25 runtime, JVM target 17).
- APK verified: package `com.universaldocumentstudio.app`, version 0.1.0, minSdk 26, targetSdk 37, launchable `MainActivity`.
- Toolchain baseline recorded in `docs/DECISIONS/ADR-0002-toolchain-baseline.md`.

## P0.2 verification
- Added tokenized color roles, full Material typography scale, spacing tokens and balanced/rounded/expressive shape profiles.
- Added a live preview shell for system/light/dark modes, dynamic color, shape profiles, color roles, typography and shape tokens. Preview state is intentionally temporary and labeled as unsaved.
- `:app:testDebugUnitTest` passed: 10 tests, 0 failures, including contrast checks (4.5:1 text, 3:1 outline) and token ordering.
- `:app:assembleDebug` and `:app:assembleDebugAndroidTest` passed.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 4 host-side previews (light, dark, expressive shapes, 1.3x large text); references committed under `app/src/screenshotTestDefaultDebug/reference/`.
- `:app:lintDebug` passed: 0 errors, 4 warnings (newer Gradle/Kotlin/screenshot-engine versions available; adaptive-icon `-v26` folder required by AAPT).
- Design-system decisions recorded in `docs/DECISIONS/ADR-0004-design-system-foundation.md`.

## P0.3 verification
- Added `com.universaldocumentstudio.app.domain.ir` with no Compose or Android UI imports: `DocumentIr`, source/settings/metadata/revision types, sections, pages, assets and element payload families.
- Added common element fields (`id`, `type`, `parentId`, `order`, `layoutMode`, `bounds`, `style`, `sourceMapping`, `confidence`, `editability`, `extensions`), source coordinates/units, raw OCR text, style extensions and external asset references.
- Added `DocumentIrJson`, `DocumentIrCodec`, schema-version gating, `SchemaMigration`/`IrMigrator` and typed errors for missing/newer versions and missing migrations.
- Added `DocumentIrValidator` for duplicate IDs, unknown parent/asset references, payload/type mismatches, invalid confidence and invalid bounds/page sizes.
- `:app:testDebugUnitTest` passed: 32 tests, 0 failures (22 new IR tests).
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 6 warnings (version-update notices plus the existing adaptive-icon `-v26` folder).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 4 previews unchanged.
- Documentation: `docs/specs/DOCUMENT_IR.md`, `docs/DECISIONS/ADR-0005-document-ir-v1.md`, `docs/DEPENDENCIES.md` and `gradle/libs.versions.toml`.

## Current blockers
- No Android emulator/AVD is available, so the instrumented Compose UI tests are compiled but not executed locally; runtime launch, interaction and accessibility checks remain pending.
- The screenshot test engine is experimental and emits slow-render warnings on this machine; the suite still passes.
- Library compatibility still has to be validated by later Phase 0 spikes.

## Next recommended task
P0.4: file intake via Storage Access Framework. Register an immutable source, detect size/type safely and create a project reference; no parsing or editor UI.
