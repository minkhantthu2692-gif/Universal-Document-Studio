# ADR-0048: Command-based undo/redo and transactional autosave (P3.9)

- Status: Accepted
- Date: 2026-12-17
- Related: ADR-0041, ADR-0042, ADR-0043, ADR-0045, ADR-0046, ADR-0047, ADR-0037

## Context

Each Phase 3 editor primitive (rich text, table, image/figure, equation,
shape/diagram, chart) kept its own bounded in-memory undo/redo list. The
Document Editor UX and contextual toolbar specs require command-based
undo/redo, typing coalescing, transactional autosave and process-death
recovery before a document workspace can claim persistence. P3.9 must supply
the shared infrastructure without adding dependencies, changing Document IR or
Room schemas, or claiming save state in the sample screens before document
loading and the unified workspace exist.

## Decision

1. **One shared snapshot command engine.** `domain.editor.CommandHistory<State>`
   stores bounded `EditorCommand<State>` entries with immutable before/after
   snapshots. It ignores duplicate states, clears redo on a new command,
   supports optional `coalesceKey` plus `timestampMillis` merging within an
   inclusive window (default 750 ms), accepts a backwards timestamp as a new
   command, suppresses merging after undo/redo, and exposes `undoDepth` and
   `redoDepth`. All six existing history wrappers (`EditorHistory`,
   `TableEditorHistory`, `ImageEditorHistory`, `EquationEditorHistory`,
   `DiagramEditorHistory`, `ChartEditorHistory`) delegate to it and keep
   their public APIs plus optional coalescing parameters. Snapshots are
   bounded by the existing per-editor limits; no delta command hierarchy is
   introduced.

2. **Typing coalescing is wired only where it is real.** `RichTextEditorScreen`
   records typing edits with the `rich-text:typing` key and the current
   time, so consecutive typing within the window is one undo step and
   undo/redo starts a new merge group. Composition updates still wait for the
   composition to end. Other sample screens and table cells keep single-step
   commands until the unified toolbar/workspace decides richer coalescing.

3. **Draft persistence is a separate domain boundary.** `EditorDraft` holds a
   draft id, increasing revision, saved epoch time, Document IR v2 document
   and draft schema version 1. `EditorDraftRepository` exposes `load`, `save`
   and `delete` with typed `EditorDraftPersistenceReason` failures
   (`INVALID_DRAFT_ID`, `TOO_LARGE`, `CORRUPT`, `UNSUPPORTED_VERSION`, `IO`).
   `data.editor.EditorDraftCodec` wraps the document in a versioned draft
   envelope using the existing `DocumentIrCodec`; a newer draft schema fails
   with `UNSUPPORTED_VERSION` instead of being discarded or overwritten.
   `data.editor.FileEditorDraftRepository` stores app-private JSON files under
   a caller-supplied root (app-private storage in production), validates ids
   to `[A-Za-z0-9._-]{1,100}` excluding `.` and `..`, bounds files to 16 MiB
   by default, writes a unique sibling temp file with fsync and atomic
   replace, cleans up on failure, returns `null` for a missing draft and
   maps malformed, oversized, mismatched-id and I/O problems to typed errors.

4. **Autosave is a reusable, Compose-free session.** `EditorAutosaveSession<State>`
   owns a `CommandHistory`, recovery on creation, a debounced save (default
   500 ms), a mutex-serialized save pipeline, increasing revision numbers and
   real clock timestamps, and an immutable `EditorSessionState<State>` stream
   with loading, typed load failure, save status (`IDLE`, `PENDING`, `SAVING`,
   `SAVED`, `FAILED`), dirty tracking, saved revision/time and undo/redo
   availability. A new edit cancels or supersedes an old debounce; a stale save
   completion cannot mark newer state saved; a failed save keeps the edit and
   supports `retrySave`/`flush`; undoing back to the saved committed state
   clears dirty and cancels a pending save; recovery failure leaves the draft
   intact and supports `retryRecovery`; scope cancellation stops pending work.
   Callers own the `CoroutineScope` and work dispatcher.

5. **No screen wiring yet.** The existing editor screens remain honest
   in-memory samples with no document identity, loading layer or workspace.
   Wiring `EditorAutosaveSession` into Compose state holders, lifecycle flush,
   save status UI, document loading, project linking and draft cleanup belongs
   to UI.5/UI.6 and later loading work. Showing "Saved" in a sample screen
   would fabricate persistence, so P3.9 stops at a tested host-JVM
   infrastructure boundary.

6. **No new dependencies and no schema change.** Drafts embed the existing
   Document IR v2 JSON; no Room table, navigation destination or library is
   added.

## Consequences

- All six editor histories now share one tested coalescing/bounds engine, and
  rich text typing produces one undo step per typing burst.
- Draft autosave, atomic file replace, typed failures and process-death
  recovery are available for the workspace to host, with 35 focused new tests
  including a file-backed simulated process restart.
- Limits and follow-ups: editor screens are not wired to autosave and show no
  real save state; only rich text typing coalesces; other editors keep
  single-step commands; there is no cleanup of drafts for deleted documents,
  no lifecycle flush hook, no document loading/project link and no
  device/emulator verification. Three pre-existing `TableEditorTest` failures
  and the `LocalLayoutAnalyzerTest` stall remain unchanged.
