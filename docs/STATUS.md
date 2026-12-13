# Project Status

- Overall status: Phase 0 in progress; P0.4 complete, P0.5 next
- Current phase: Phase 0 - technical validation
- Current task: None active (P0.5 not started)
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
- [x] Storage Access Framework document intake (P0.4)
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

## P0.4 verification
- Added SAF intake in `com.universaldocumentstudio.app.domain.intake`, `data.intake` and `ui.intake`: `SourceFormat`, `IntakePolicy`/`IntakeSource`/`IntakeResult`, `FileSignatureDetector`, `SourceValidator`, `SourceIntakeService`, `SafSourceReader`, `LocalSourceStore`, `FileIntakeViewModel` and `FileIntakeScreen`.
- Accepts PDF, DOCX, PPTX, PNG, JPEG, WEBP, TIFF and plain text; rejects empty, oversized (>200 MiB), unsupported and signature-conflicting selections with typed reasons.
- Copies each selection once into `filesDir/sources/<id>/original.<ext>` with a hard byte limit, SHA-256 digest, atomic move and read-only flag; metadata persists in `sources/index.json`.
- Root screen now opens the intake flow; English and provisional Myanmar strings, semantic labels and test tags added.
- `:app:testDebugUnitTest` passed: 62 tests, 0 failures (30 new intake tests).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed: 6 previews (4 unchanged design previews plus empty/registered/rejected intake previews); references committed.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` and `:app:lintDebug` passed; lint reports 0 errors and 8 warnings (version-update notices plus the existing adaptive-icon `-v26` folder).
- Physical-device verification on a Redmi Note 13 5G (Android 15) over wireless ADB: installed and launched; imported real PDF, TXT and DOCX selections; rejected a ZIP payload declared as PDF; confirmed the registry entries, read-only `0400` original file, and that the stored SHA-256 matches the source byte-for-byte.
- Documentation: `docs/DECISIONS/ADR-0006-saf-document-intake.md` and `docs/DEPENDENCIES.md`.

## Current blockers
- No Android emulator/AVD is available, so instrumented Compose UI tests are compiled but not executed in CI locally.
- On the physical Redmi Note 13 5G, MIUI blocks the Compose test host activity launch (`androidx.activity.ComponentActivity`, "Permission Denied Activity"), so the instrumented suite hangs; manual end-to-end SAF verification was used instead. Automated instrumented runs need an emulator or a non-MIUI device.
- The screenshot test engine is experimental and emits slow-render warnings on this machine; the suite still passes.
- Library compatibility still has to be validated by later Phase 0 spikes.

## Next recommended task
P0.5: PDF parser/rendering compatibility spike. Evaluate on-device PDF text extraction and page rendering against real malformed, scanned and large PDFs before committing to a library.
