# ADR-0019: Local project repository and Room schema (P1.2)

- Status: Accepted
- Date: 2026-12-14

## Context

P1.1 left the app with a navigation shell and an intake screen but no persistence beyond the
intake registry JSON file (`filesDir/sources/index.json`). P1.2 is the first roadmap task that
requires structured, queryable local state: a project record that later phases can attach parsed
documents, IR revisions and editor state to.

`AGENTS.md` requires repository interfaces so local persistence can be replaced or supplemented
later, immutable UI state, coroutines/Flow for asynchronous work, typed errors, no main-thread
database access and versioned schema decisions recorded in an ADR. `docs/DEPENDENCIES.md` recorded
Room as a P1.2 candidate that "requires KSP and a schema/export policy at adoption". The task prompt
scopes P1.2 to the projects table only, with schema/migration tests, and explicitly excludes
document parsing, editor UI, export, AI and settings UI.

## Decision

1. **Adopt Room 2.8.5 with KSP 2.3.15.** Room is the platform-recommended SQLite layer, is
   Apache-2.0, and gives compile-time query verification plus exported schemas and
   `MigrationTestHelper`. KSP is required for Room's annotation processor and is the sanctioned
   replacement for kapt. Both are pinned in `gradle/libs.versions.toml`; no dynamic versions.
   Room 2.8.5 resolves as the KMP artifact set (`room-common-jvm`, `room-runtime-android`) plus
   `androidx.sqlite:sqlite` 2.6.2; its `room-testing` artifact is `androidTestImplementation` only.
2. **Keep the domain contract free of Android and Room types.** `domain.project.ProjectRepository`
   exposes `observeProjects`, `observeProject`, `getProject`, `createProject`, `renameProject` and
   `deleteProject` over `Project` and `Flow`. `Project` is an immutable data class with a stable
   opaque `id` (a UUID string locally), never a source-file path or IR reference, so a future
   export/cloud implementation can satisfy the same interface.
3. **Centralize name validation in the domain.** `ProjectNames.normalize` trims, rejects blank and
   rejects more than 120 characters by throwing the typed
   `InvalidProjectNameException(ProjectNameRejection)`. It is enforced by the repository before any
   write, so every implementation shares the rule and invalid input never reaches SQLite. Names
   keep internal spacing and Myanmar text unchanged.
4. **Room entities stay internal to `data.project`.** `ProjectEntity` mirrors the domain fields with
   `toDomain`/`toEntity` mappers. Ordering is expressed in SQL
   (`ORDER BY updatedAtEpochMillis DESC, id ASC`) so the tie-break is stable and the DAO stays a
   thin, testable contract. An index on `updatedAtEpochMillis` backs the default ordering.
5. **Schema is exported and committed; destructive fallback is deliberately absent.**
   `StudioDatabase` is version 1 with `exportSchema = true` and
   `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`; the generated
   `app/schemas/com.universaldocumentstudio.app.data.project.StudioDatabase/1.json` is committed.
   `Room.databaseBuilder` is configured without `fallbackToDestructiveMigration()`, so a missing
   migration fails loudly instead of deleting user projects. The schema directory is added to the
   `androidTest` assets so `MigrationTestHelper` can open version 1 on device; it is not packaged in
   the release APK.
6. **Writes are off-main-thread and injectable.** `RoomProjectRepository` takes an `ioDispatcher`
   (default `Dispatchers.IO`), a clock and an id generator, so production writes never touch the
   main thread and tests are deterministic without a device.
7. **No UI wiring in P1.2.** Nothing observes the repository yet; the shell, dashboard and intake
   screen are unchanged. Project creation and listing UI belongs to P1.3.

## Consequences

- The app gains its first Room database (`studio.db`) and a stable project id that later phases can
  foreign-key against, without leaking Android types into the domain.
- Any future schema change must add an explicit `Migration`, bump the version, commit the new
  exported schema and extend `ProjectSchemaTest`; the build cannot silently fall back.
- The release APK grows by the Room/SQLite runtime (measured below) and `releaseRuntimeClasspath`
  resolves 9 additional modules.
- `Project` has no file, IR or settings fields yet. Adding them is a later, separately migrated
  change; this ADR deliberately keeps the first schema minimal.
- Flow queries are ordered by SQL, so a caller needing a different order must filter/sort in the
  repository layer rather than adding a second query in a ViewModel.

## Verification

- `:app:testDebugUnitTest` passed: 196 tests, 0 failures, 0 errors across 24 suites (183 baseline +
  13 new: 4 `ProjectNamesTest`, 8 `RoomProjectRepositoryTest` with a fake DAO, 1
  `ProjectSchemaExportTest`).
- `:app:assembleDebugAndroidTest` passed and the instrumented Room tests compile; the test APK
  contains `assets/com.universaldocumentstudio.app.data.project.StudioDatabase/1.json`. The
  instrumented `ProjectDatabaseTest` and `ProjectSchemaTest` were **not executed**: no emulator is
  available and the Redmi Note 13 5G blocks the Compose test host (the Room tests themselves are
  plain `AndroidJUnitRunner` tests, but no device was attached in this session).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the existing 16 previews unchanged.
- `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and
  8 pre-existing warnings. Release APK 9,932,210 B (9.47 MiB), +233,912 B vs the 9,698,298 B P1.1
  baseline; `releaseRuntimeClasspath` resolves 119 modules (+9).
- The `assets.directories += ...` source-set form replaced the deprecated
  `srcDir(...)` call; no deprecation warning is emitted and schema packaging is unchanged.
