# Test Strategy

## Unit
IR serialization/migrations, parser normalization, style mapping, geometry conversion, editor commands, provider routing, usage estimation, cache policy, backup manifest validation.

## Integration
File intake → parser → IR → repository; IR → renderer; IR → exporter; AI request preview → provider adapter using mocked transport; backup → validation → staged restore.

## UI
Theme switching and preview, shape/motion preferences, English/Myanmar localization, navigation, contextual toolbars, loading/error/empty states, SAF flows, API key masking, model search/filter/recently-used.

Rich text testing separates a Compose-free Unicode/span model with JVM tests from a debug-only Compose probe for input, chips, history and measurements; Myanmar IME and caret behaviour must be verified on a device.

Host-side Compose preview screenshots cover deterministic light, dark, expressive-shape and large-text renders. Instrumented Compose tests cover selection state, reset behavior and control availability; they require an emulator or device. JVM tests enforce design-token ordering and color-role contrast.

Navigation uses immutable JVM-tested state (`StudioNavigationState`), host screenshot previews for the compact bottom bar and wide rail, and an instrumented shell test for destination switching; the instrumented test requires an emulator or device that allows the Compose test host activity.

Project management UI separates a JVM-tested state holder from composables: `ProjectsViewModelTest` drives `ProjectsViewModel` against a fake `ProjectRepository` on a test main dispatcher and covers initial load, create with normalization, blank and oversized name rejection, rename prefill/save, delete confirmation, dialog dismissal, load failure with retry, write failure keeping the dialog open, and unknown ids. Host screenshot previews cover the empty and populated project lists on the Home dashboard; on-device dialog, focus, IME and TalkBack behavior still require a device.

On 2026-12-14 the non-Compose instrumented suites were executed over USB on the Redmi Note 13 5G: `ProjectDatabaseTest`, `ProjectSchemaTest`, `WorkManagerJobRepositoryTest` and `DataStoreSettingsPersistenceTest` all passed (12/12). Compose test-host suites remain blocked by MIUI, so they still require an emulator or a device that permits the Compose host activity.

Settings persistence is tested at two layers. `AppSettingsTest` pins the defaults; `SettingsCodecTest` covers full round-trip, blank/malformed JSON, unknown fields, unknown enum values and unsupported schema versions; `DataStoreSettingsRepositoryTest` drives the repository through an in-memory `DataStore<Preferences>` and covers defaults, update/emission, transform input, a throwing transform leaving state intact, reset and repair of corrupt data. The instrumented `DataStoreSettingsPersistenceTest` uses a temporary real preferences file and covers defaults, persistence and reset; it compiles but requires a device. No UI test exists because no screen consumes settings yet, and no theme application is claimed.

Job scheduling is layered so most of it is testable without a device: `WorkRequestValidationTest` covers `JobSpec`/`JobId` bounds (type, attempts, timeout, input size), and `JobStateMapperTest`, `JobProgressMapperTest` and `JobFailureReasonMapperTest` cover the pure WorkManager-to-domain mapping, including clamps, text sanitization and unknown wire codes. The instrumented `WorkManagerJobRepositoryTest` initializes WorkManager with a synchronous executor and `work-testing` and covers a registered-handler success, `NO_HANDLER`, permanent failure and an exhausted retry budget; it compiles in `:app:assembleDebugAndroidTest` but requires a device. Real scheduling, retry backoff, cancellation and persistence across process death remain device-only checks; no production handler exists yet, so no end-to-end job behavior is claimed.

Project persistence is layered: `ProjectNamesTest` covers name normalization and typed rejections on the JVM; `RoomProjectRepositoryTest` drives the repository through a fake `ProjectDao` (ordering, timestamps, rename/delete semantics, no-write-on-invalid-name) so it needs no device; `ProjectSchemaExportTest` asserts the committed exported schema's version, table, columns, primary key and index, so a schema change that is not committed or is left without a migration fails the JVM build. On device, `ProjectDatabaseTest` exercises real Room with an in-memory database and `ProjectSchemaTest` opens version 1 through `MigrationTestHelper` from the test-asset schemas. Both require an emulator or a device that accepts plain `AndroidJUnitRunner` tests; they compile in `:app:assembleDebugAndroidTest` even when they cannot run. Every future schema version must add a migration test instead of relying on destructive fallback.

PDF extraction is split between Android-independent JVM contract/line-splitting tests and plain `AndroidJUnitRunner` integration tests for the platform adapter. JVM coverage checks geometry/model invariants, CR/LF source offsets, bounded line splitting and explicit truncation. Instrumented tests cover committed text/link/image-only/encrypted PDFs, malformed input, page and line caps, cancellation, timing/PSS logging and an API-35 selection-bounds probe; they compile with `:app:assembleDebugAndroidTest`. The P2.1 instrumented suite was not run in this environment because `adb devices -l` reported no connected device, so its on-device metrics and API-35 geometry probe remain unverified. API 30-34 `PdfRendererPreV` is compile-verified only.

DOCX extraction has JVM tests for the committed basic and mixed-script corpus, IR validation/round-trip, paragraph/run/table source mappings, byte-identical unknown-part preservation, source immutability, typed unsupported/failure results, malformed XML/XXE, ZIP and text limits, actual decompression caps, preservation-path collisions, progress and cancellation. The plain `AndroidJUnitRunner` production probe covers corpus extraction and synthetic large/repeated imports with timing/PSS reporting; it compiles in `:app:assembleDebugAndroidTest` but requires a device, so no P2.2 on-device performance result is claimed unless explicitly run.

PPTX extraction has JVM tests for the committed slide corpus, IR validation/round-trip, slide order/size/metadata, title/body runs and bullets, preset-shape fill/stroke, connector and group coordinate transforms, element/paragraph/run source mappings, byte-identical unknown-part preservation, source immutability, typed unsupported codes for pictures/charts/tables/notes/layouts/themes/media/motion, missing/malformed/oversized packages, XXE, actual decompression caps, slide-count and text caps, progress and cancellation. The plain `AndroidJUnitRunner` `PptxImportProbeTest` covers corpus extraction, a generated 300-slide deck and repeated imports with timing/PSS reporting; it compiles in `:app:assembleDebugAndroidTest` but requires a device, so no P2.3 on-device performance result is claimed unless explicitly run.

## Golden corpus
Maintain representative PDF/DOCX/PPTX/images including Myanmar Unicode, mixed script, tables, charts, equations, grouped shapes, headers/footers, multiple columns and malformed files. Store expected structural summaries and visual snapshots; do not commit private user documents.

## Performance
Measure parse time, peak memory, page render time, cache behavior, cancellation latency, large-image handling and export time on representative low/mid-range Android devices.
