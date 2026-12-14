# ADR-0022: Persisted settings foundation with DataStore (P1.5)

- Status: Accepted
- Date: 2026-12-14

## Context

The theme, shape and motion tokens from P0.2 are preview-only: `UniversalDocumentStudioTheme` is
instantiated with hard-coded defaults, and no user preference is persisted. `docs/specs/SETTINGS.md`
lists appearance, language, editor, AI, storage, OCR, fonts, backup, cache, privacy and about
sections, but Phase 1 only needs the storage and typed model for personal preferences so later work
can read and write them without inventing a schema ad hoc.

`AGENTS.md` requires theme preview to stay isolated from committed settings until the user applies
it, local-first storage, no main-thread persistence, and one bounded task per commit. The P1.5 prompt
limits this task to the settings foundation: a versioned contract with typed defaults, persisted via
DataStore, with tests for defaults, serialization and invalid stored values. It does not ask for a
settings screen.

## Decision

1. **Add `domain.settings.AppSettings`, an immutable serializable model with typed enums.** It holds
   `themeMode` (`SYSTEM`/`LIGHT`/`DARK`), `dynamicColorEnabled`, `shapeProfile`
   (`BALANCED`/`ROUNDED`/`EXPRESSIVE`), `motionProfile` (`SYSTEM`/`REDUCED`/`EXPRESSIVE`),
   `soundEffectsEnabled`, `hapticsEnabled` and `notificationsEnabled`. Defaults match the current
   app: system theme, dynamic color on, balanced shapes, system motion, no sound effects, standard
   haptics and notifications off until the user opts in.
2. **Add `domain.settings.SettingsRepository`** with `settings: Flow<AppSettings>`, an atomic
   `update(transform)` and `reset()`. The contract has no DataStore, Android or JSON types. The
   transform runs inside the storage transaction, so a throwing transform leaves the previous
   settings intact; callers must keep it quick and pure.
3. **Adopt Preferences DataStore 1.3.0 (Apache-2.0).** It is the platform-recommended replacement for
   `SharedPreferences`, provides atomic updates, a cold Flow and corruption replacement. The version
   and license were verified from Google Maven POM metadata. The app uses one named store
   (`settings`) and a process-wide Android extension delegate, so only one DataStore instance exists
   per process.
4. **Store settings as one versioned JSON envelope under a single key.** The schema is small and still
   evolving; a single atomic value keeps the whole set consistent and is simpler to migrate than
   eight independent keys. `SettingsEnvelope` carries `version` (currently 1) and the settings.
   `SettingsCodec` ignores unknown JSON fields for forward compatibility, and falls back to
   `AppSettings.Default` for blank, malformed, unknown-enum or unsupported-version data rather than
   crashing. The ADR records that a future change must add an explicit version branch, not edit
   version 1 in place.
5. **Corruption is replaced, not fatal.** `preferencesDataStore` uses
   `ReplaceFileCorruptionHandler { emptyPreferences() }`, and the repository also maps
   `IOException` reads to empty preferences. A corrupt settings file therefore yields defaults instead
   of blocking app start; settings are not sensitive enough to justify encryption or a blocking
   recovery flow.
6. **No settings screen, theme wiring or strings in this task.** Nothing consumes the repository yet,
   so the active theme stays on its current hard-coded defaults and no preference is silently applied.
   The theme preview/apply flow, localization, custom palettes and the remaining settings sections are
   later, separately scoped work. This also avoids unreferenced string resources and placeholder UI.
7. **Sound, haptics and notification preferences are persisted ahead of their features.** They are
   inert today because no settings surface exposes them; the model and defaults exist so notifications
   and feedback features do not require a schema migration for basic toggles. Custom and pure-color
   palettes are deliberately omitted until a palette engine exists.
8. **Settings are stored unencrypted in app-private storage.** They contain no document content,
   credentials, file paths or personal data. DataStore is not backed up by the app (`allowBackup`
   remains false), so backup/restore of settings stays future work with the rest of the backup design.

## Consequences

- Later work can depend on `SettingsRepository` and add a settings screen or theme wiring without
  changing persistence or the schema envelope.
- DataStore is a comparatively expensive dependency for a small settings payload: measured +17 runtime
  modules (including Okio, atomicfu, tracing 2.0.1 and the preferences protobuf artifacts) and
  +678,678 B release APK. This is accepted for atomicity, Flow observation and corruption handling;
  R8/resource shrinking is still disabled, so the shipped cost should be re-measured when shrinking
  is enabled. A hand-written JSON file would avoid the dependency but would own atomic rename,
  invalidation and corruption semantics.
- Only one DataStore instance per file is allowed. `DataStoreSettingsRepository.create(context)` uses
  the application context delegate; tests create independent stores with temporary files.
- Version 1 is the only schema. Any field addition must be backward-compatible (defaults in the data
  class) or bump the version and add a migration; a newer-version record read by an older build falls
  back to defaults until the version matches.
- Because no UI applies these settings, persisting them has no visible effect yet. The app must not
  claim otherwise.
- Settings are local-only; backup/restore and cross-device sync remain unimplemented.

## Verification

- `:app:testDebugUnitTest` passed: 241 tests, 0 failures, 0 errors across 32 suites (227 baseline +
  14 new: 2 `AppSettingsTest`, 6 `SettingsCodecTest`, 6 `DataStoreSettingsRepositoryTest` against an
  in-memory `DataStore<Preferences>`).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with all 18 previews unchanged; no UI changed.
- `:app:assembleDebugAndroidTest` passed, so the instrumented `DataStoreSettingsPersistenceTest`
  (defaults, real file persistence, reset) compiles against a temporary preferences file. It was
  **not executed**: no emulator is available and the Redmi Note 13 5G blocks the Compose test host,
  though this test is a plain `AndroidJUnitRunner` test; no device was attached in this session.
- `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and
  the 8 pre-existing warnings, with no new warning.
- Release APK 10,904,137 B (10.40 MiB), +678,678 B vs the 10,225,459 B P1.4 baseline.
  `releaseRuntimeClasspath` resolves 143 modules (+17): DataStore 1.3.0 (`datastore`,
  `datastore-android`, `datastore-core`, `datastore-core-android`, `datastore-core-okio`,
  `datastore-core-okio-jvm`, `datastore-preferences`, `datastore-preferences-android`,
  `datastore-preferences-core`, `datastore-preferences-core-android`,
  `datastore-preferences-external-protobuf`, `datastore-preferences-proto`), `okio`/`okio-jvm`
  3.17.0, `atomicfu`/`atomicfu-jvm` 0.28.0, and `tracing`/`tracing-android`/`tracing-ktx` upgraded
  from 1.2.0 to 2.0.1 (net +1 module). No new native library.
