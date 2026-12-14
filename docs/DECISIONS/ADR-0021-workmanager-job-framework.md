# ADR-0021: WorkManager-backed background job framework (P1.4)

- Status: Accepted
- Date: 2026-12-14

## Context

P1.1–P1.3 delivered the navigation shell, intake and project management, but every operation still
runs only while a screen is alive. Phase 2 parsing and OCR need deferrable work that continues when
the user leaves the screen, survives process death and reports progress and typed failure reasons.
`AGENTS.md` already selects WorkManager for deferrable/persistent jobs and forbids parsing, OCR,
image processing, AI calls and export on the main thread.

The task prompt for P1.4 is deliberately narrow: a WorkManager-based job contract, typed job states,
observable progress that survives process death, tests and documentation. It explicitly excludes
parsing engines, OCR, AI, editor and export UI, and this task adds no screen, ViewModel or string
resource because nothing user-visible consumes jobs yet.

## Decision

1. **The job contract lives in `domain.job` and has no Android, WorkManager or database types.**
   `JobId` is an opaque string wrapper; `JobSpec` carries a handler `type`, a small string `input`
   map, a bounded `maxAttempts` and a per-attempt `timeoutMillis`. `JobState` is a sealed hierarchy
   (`Queued`, `Running(progress)`, `Succeeded`, `Failed(reason, message)`, `Cancelled`);
   `JobProgress` is a bounded fraction plus optional stage key and message; `JobFailureReason` is a
   sealed vocabulary with stable wire codes. `JobRepository` exposes `enqueue`, `observe`, `cancel`
   and `observeAll`, all over coroutines/Flow.
2. **`observe` returns `Flow<JobState?>` rather than a non-null state.** WorkManager has no record
   for an id that was never enqueued or whose finished record was pruned, and inventing a state for
   that case would misreport a real job failure. Null therefore means “no persisted record”, which
   the interface documents explicitly. This is the only intentional refinement of the draft P1.4
   acceptance list, which sketched a non-null return.
3. **Adopt WorkManager 2.12.0 (Apache-2.0) as the production scheduler.** It is the platform
   scheduler, persists requests, progress and output in its own database, and therefore satisfies
   “survives process death” without adding a second job table to Room. `work-runtime` and
   `work-runtime-ktx` are direct runtime dependencies; `work-testing` is instrumented-test-only.
   Versions are pinned in `gradle/libs.versions.toml`; no dynamic versions.
4. **Each job is one tagged `OneTimeWorkRequest` and WorkManager is the source of truth.** The
   request carries the job id and spec in its input `Data`, a per-job tag and a shared base tag.
   `WorkManagerJobRepository` observes via `getWorkInfosByTagFlow`, enqueues and cancels on an
   injectable IO dispatcher, and maps WorkManager state through a pure `JobStateMapper`. No job
   rows are duplicated in Room, so there is no second state machine to reconcile.
5. **`JobWorker` owns scheduling concerns, not document work.** It decodes and re-validates input,
   resolves a handler from `JobHandlers`, runs it under `withTimeout`, forwards progress through
   `setProgress` (so progress is persisted by WorkManager), and maps the result. A retryable result
   calls `Result.retry()` only while `runAttemptCount + 1 < maxAttempts`; otherwise it fails with
   `RETRY_EXHAUSTED`. Unexpected exceptions fail with `UNKNOWN` and log only the job type and
   exception class, never input, messages, document text or credentials. WorkManager's backoff is
   fixed at its ten-second minimum with exponential growth; the attempt count is the bound.
6. **Handlers are registered in a process-wide thread-safe registry.** WorkManager's default
   `WorkerFactory` instantiates `JobWorker` reflectively, so a constructor-injected registry is not
   available yet. `JobHandlers.register`/`unregister`/`clear` exist for the owning module and tests.
   No production handler is registered in P1.4, so an enqueued job fails explicitly with
   `NO_HANDLER` instead of pretending to process a document. This registry is the one deliberate
   piece of global mutable state and should move behind dependency injection when the application
   graph exists.
7. **Job input is identifiers and settings only.** `JobSpec` rejects blank types, more than ten
   attempts, timeouts outside 1 s–9 min and input beyond 32 entries/3,000 characters. The 9-minute
   ceiling stays inside WorkManager's own ten-minute execution window so a timeout is reported as
   `TIMEOUT` rather than an opaque cancellation. Handlers must read document bytes from local
   storage, never embed content in job input.
8. **No UI, strings, parsing or AI in this task.** Failure and progress text will be localized when
   the first job surface exists; adding unreferenced strings now would only create unused-resource
   lint debt. Cancellation is cooperative and requires handlers to use cancellable APIs.

## Consequences

- Phase 2 engines can add a handler and enqueue work without knowing WorkManager; UI can observe the
  same job id later and render progress after process death.
- WorkManager's retention policy applies: a finished job eventually disappears, and `observe` then
  emits null. History that must outlive WorkManager needs an explicit app-owned record in a later
  task, not a WorkManager workaround.
- The app now depends on WorkManager's startup initializer and its Room/SQLite, lifecycle and
  concurrent-futures transitives. Measured effect: +7 runtime modules and +247,801 B release APK.
- Retry sleeps at least ten seconds, so the framework is unsuitable for latency-sensitive work;
  interactive work stays in coroutines.
- The registry is process-wide and mutable; a handler registered by mistake stays until unregistered
  or the process ends. Tests must clear it.
- No constraints, network policy, expedited work, periodic work, unique-work deduplication, worker
  factory injection or app-owned job history were added. They are separate decisions.
- Cancellation, retry timing, WorkManager persistence and the instrumented suite are compile-verified
  only until a device or emulator runs them.

## Verification

- `:app:testDebugUnitTest` passed: 227 tests, 0 failures, 0 errors across 29 suites (206 baseline +
  21 new: 6 `JobStateMapperTest`, 5 `JobProgressMapperTest`, 2 `JobFailureReasonMapperTest`, 8
  `WorkRequestValidationTest`).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with all 18 existing previews unchanged; no
  visual code changed.
- `:app:assembleDebugAndroidTest` passed, so the instrumented `WorkManagerJobRepositoryTest`
  (success, missing handler, permanent failure, exhausted retry budget) compiles. It was **not
  executed**: no emulator is available and the Redmi Note 13 5G blocks the Compose test host. The new
  test is a plain `AndroidJUnitRunner` test, but no device was attached in this session, so real
  WorkManager scheduling, retry backoff, progress persistence across process death and cancellation
  remain unverified at runtime.
- `:app:assembleDebug`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports 0 errors and
  the 8 pre-existing warnings, with no new warning from this change.
- Release APK 10,225,459 B (9.75 MiB), +247,801 B vs the 9,977,658 B P1.3 baseline.
  `releaseRuntimeClasspath` resolves 126 modules (+7): `work-runtime`, `work-runtime-ktx`,
  `concurrent-futures-ktx` 1.1.0, `lifecycle-livedata` 2.11.1, `lifecycle-livedata-core-ktx` 2.11.1,
  `lifecycle-service` 2.11.1 and `tracing-ktx` 1.2.0. The merged release manifest includes
  `androidx.startup.InitializationProvider`, which initializes WorkManager in production.
- WorkManager 2.12.0 artifacts and license were verified from Google Maven POM metadata; the version
  was not taken from memory.
