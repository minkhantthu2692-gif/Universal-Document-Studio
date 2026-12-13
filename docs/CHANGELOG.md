# Changelog

## 2026-12-13 — P0.3 Document IR v1 schema and serialization
- Added the versioned, UI-independent Document IR v1 model: document, source info, settings, sections, pages, assets, metadata, revisions, common element fields and typed payloads for text, list, image, figure, shape, connector, group, table, chart, equation and annotation families.
- Added source mapping, confidence, editability, style references and `extensions` preservation fields, with assets referenced by external storage keys rather than embedded bytes.
- Added Kotlinx Serialization JSON codec, schema-version gate, migration registry and typed IR errors.
- Added a structural validator for duplicate IDs, unknown parent/asset references, payload/type mismatches, out-of-range confidence and invalid bounds/sizes.
- Added 22 JVM tests covering round-trip, unknown-field tolerance, large documents, version rejection, migration application and validation.
- Added ADR-0005 and updated the Document IR specification, dependencies register and dependency catalog (`org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0`).
- Verified `testDebugUnitTest`, `assembleDebug`, `assembleDebugAndroidTest`, `lintDebug` and screenshot tests.

## 2026-12-13 — P0.2 Material 3 Expressive design foundation
- Added complete Material 3 color-role mappings for light and dark schemes, including tonal surface containers and inverse roles.
- Added the full Material typography scale, spacing tokens and balanced/rounded/expressive shape profiles.
- Replaced the placeholder home screen with a live design-system preview for theme mode, dynamic color, shape profile, color roles, typography and shape tokens.
- Added English/Myanmar preview strings and explicit accessibility semantics.
- Added JVM token/contrast tests, instrumented Compose UI tests and host-side Compose preview screenshot tests with committed references.
- Enabled AGP test suites for screenshot testing and documented the decision in ADR-0004.
- Verified `assembleDebug`, 10 unit tests, `lintDebug`, `assembleDebugAndroidTest` and 4 screenshot tests.

## 2026-12-13 — P0.1 Android project skeleton
- Added the Gradle wrapper, version catalog and `:app` Android application module using AGP 9.5.3, Gradle 9.6.0 and Compose BOM 2026.12.00.
- Added the `com.universaldocumentstudio.app` namespace, minimal Compose entry screen, Material 3 theme scaffold, adaptive icons and English/Myanmar strings.
- Added backup/data-extraction rules, launch theme, unit test for theme mode and `.gitignore` entries for local/build output.
- Verified `assembleDebug`, `testDebugUnitTest` and `lintDebug`.

## 2026-12-13 — Real-world extraction requirements and workflow
- Added specifications for adaptive image preprocessing, document quality assessment, OCR/handwriting, layout analysis, table/figure extraction, confidence/uncertainty, human correction and extraction benchmarking.
- Updated architecture with capability-based extraction engine contracts and a non-destructive, provenance-tracked pipeline.
- Updated product brief, roadmap (P0.11-P0.15, P2.9-P2.16), dependency register and agent rules.
- Added mandatory Git/GitHub workflow to `AGENTS.md` and `docs/specs/AGENTIC_WORKFLOW.md`.
- Added ADR-0003 for real-world extraction architecture and ADR-0002 for the P0.1 toolchain baseline.

## 2026-12-13 — Workspace baseline
- Captured product decisions and technical direction.
- Added agent workflow and scope-control rules.
- Added architecture, roadmap, feature specifications and acceptance criteria.
