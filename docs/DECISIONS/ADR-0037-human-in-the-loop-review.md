# ADR-0037: Human-in-the-loop review and correction session (P2.15)

- Status: Accepted
- Date: 2026-12-16

## Context

P2.14 added the production confidence, provenance and uncertainty model to Document IR v2, and the
validator now rejects `MISSING` content that carries text. The model is only evidence: it cannot
record that a human accepted, corrected, reclassified, reordered, excluded or intentionally marked
content as missing, and it cannot survive a process restart. The P0.14 spike proved the review flow
over synthetic data, but it had no IR mapping, no table-cell or reading-order corrections, no
undo/redo, no persistence and no recovery.

Review must preserve the engine's original values and source mappings, never manufacture content for
missing or excluded items, and remain usable without any AI provider or document rendering. Document
content may be low quality, mixed-script, handwritten or incomplete, so every decision must be
explicit, auditable and reversible.

## Decision

1. Add a Compose-free `domain.review` model:
   - `ReviewStatus`: `UNREVIEWED`, `CONFIRMED`, `CORRECTED`, `INTENTIONALLY_MISSING`.
   - `ReviewField`: stable `fieldId`, immutable `originalValue`, `currentValue`, provenance,
     confidence, critical flag and source mapping. A field with `ProvenanceState.MISSING` must keep
     an empty current value.
   - `ReviewItem`: element identity, container, page, type, label, provenance, element confidence,
     engine, fields, status, bounds, source mapping, critical flag, note, reading order, exclusion
     flag and linked uncertainty-region ids.
   - `ReviewSummary` (total, needs review, verified, missing, uncertain, inferred, low confidence,
     unreported confidence, unresolved critical, excluded) and `ReviewFilter`
     (`ALL`, `NEEDS_REVIEW`, `MISSING`, `UNCERTAIN`, `INFERRED`, `LOW_CONFIDENCE`, `EXCLUDED`).
   - `needsAttention` treats `MISSING`, `UNCERTAIN`, `INFERRED`, `RECONSTRUCTED` and `UNKNOWN`
     provenance as requiring review; `RECOGNIZED` uses the conservative confidence aggregate;
     `DETECTED` needs no review. Verified items and excluded items no longer block export
     readiness, because exclusion is itself an explicit decision.
   - `isSafeToExportAsReviewed` requires `needsReview == 0 && criticalUnresolved == 0`; it is not a
     statement of calibrated correctness.

2. Make review state a pure, serializable value:
   - `ReviewSession` holds items, append-only `CorrectionEvent` history (`sequence`, timestamp,
     item, optional field, type, before/after provenance and values), and bounded `undoStack` /
     `redoStack` of `ReviewCommand` snapshots (only affected items, not the whole document).
   - Corrections: `confirm`, `correctText`, `markIntentionallyMissing`, `reclassify`, `move`,
     `setExcludedFromExport`, `undo`, `redo`. No-ops return the same instance.
   - `move` swaps reading order only with an adjacent sibling in the same container. `reclassify`
     is limited to payload-compatible text roles (`PARAGRAPH`, `HEADING`, `HEADER`, `FOOTER`,
     `FOOTNOTE`); turning a table or equation into text would require inventing a payload.
   - `markIntentionallyMissing` clears every field's current value, sets `MISSING` provenance and
     `INTENTIONALLY_MISSING` status. `confirm` and new `redo` paths keep their invariants.
   - Timestamps are supplied by the caller so tests stay deterministic; production passes the wall
     clock through the state holder.

3. Add `DocumentIrReviewer` in `domain.review`:
   - `createSession(document, timestamp, sessionId)` maps section and page elements into items with
     stable container/order, one field per text payload, table cell (`cell-<row>-<col>`), equation
     LaTeX/plain text, image/figure alt text, chart title and annotation text. Missing values are
     never invented. Linked uncertainty regions are attached by id; standalone regions become
     content-free pseudo-items under `review:regions` with id `@region/<regionId>` so they can be
     acknowledged without changing the document.
   - `apply(session, document)` returns a copy with reviewed type, reading order, corrected field
     values, cleared payloads for intentionally missing content, and `USER_CORRECTED`/`MISSING`
     provenance. It also reports `excludedElementIds`, `unresolvedItemIds` and the summary. The
     source `DocumentIr` is never mutated.

4. Persist review sessions with `FileReviewSessionRepository`:
   - App-private JSON under `filesDir/review_sessions/<sessionId>.json` using a versioned codec.
   - Session ids are restricted to `[A-Za-z0-9._-]{1,100}`, excluding `.` and `..`; a stored
     session's id must match its storage key.
   - Saves are bounded to 8 MiB, written to a sibling temporary file, synced, then atomically
     replaced. A failed write leaves the previous session intact.
   - Missing sessions load as `null`; oversized, corrupt, mismatched or IO failures raise a typed
     `ReviewPersistenceException` with `INVALID_SESSION_ID`, `TOO_LARGE`, `CORRUPT` or `IO`.
     Corrupt review state is never silently discarded.

5. Add `ReviewViewModel` and immutable `ReviewUiState`:
   - Loading exposes `isLoading`, `loadFailed`, empty state and retry.
   - Every accepted correction updates immutable state and starts an atomic autosave. A newer save
     cancels and supersedes an older one. A failed save keeps the in-memory correction, reports
     `ReviewSaveStatus.FAILED` and offers retry. Stale save completions cannot overwrite a newer
     status.
   - The factory defaults to the app-private review directory.

6. Add a Material 3 Expressive `ReviewScreen` surface:
   - Header with document title/id, uncalibrated-evidence notice and autosave status.
   - Summary card, undo/redo, filter chips, item cards with field editors, confidence in plain
     language with an explicit uncalibrated label, confirm, mark missing, exclude, reclassify,
     up/down reading-order controls, source/region links and correction history.
   - All interactive controls have labels, touch targets and test tags; English and Myanmar strings
     are resource-backed. Confidence is never presented as calibrated accuracy. The screen is not
     wired into the navigation shell yet (P3.1) and does not render source pages or export.

7. No Room schema change and no new dependency. Review persistence is file-backed for now behind the
   `ReviewSessionRepository` interface so a later database implementation can replace it.

## Alternatives rejected

- **Store review decisions directly in Document IR.** Mutating the IR in place would overwrite
  engine output, lose original values and source evidence, and make undo audit unreliable.
- **Room schema change in P2.15.** A new table/migration would add migration risk and dependency on
  the project database before document-project linking exists; the repository interface keeps that
  path open.
- **Full-document snapshots per answer.** Unbounded memory and file growth; storing only affected
  items in commands is sufficient for exact undo/redo.
- **Free-form reclassification.** Changing a table or equation into another kind without a matching
  payload would either lose data or fabricate structure; text roles are safely interchangeable.
- **Silent autosave with direct `File.writeText`.** A crash mid-write could corrupt the only copy;
  temp-sync-replace plus typed errors preserves the last completed session and reports failure.
- **Confidence shown as accuracy percentage.** The 0.60 threshold and engine scores are evidence, not
  calibration; UI labels them uncalibrated.

## Consequences

- Review decisions are auditable, reversible, serializable and independent from the original
  document.
- Persisted sessions can be recovered after process death; a corrupt or oversized file fails visibly
  instead of resetting the user's work.
- Only text-role reclassification is supported. Standalone uncertainty regions can only be
  acknowledged, corrected as missing/excluded or inspected via their metadata; no content can be
  authored for them yet.
- No navigation entry point, source-page rendering, export consumption of `ReviewResult`, project
  linking or on-device verification exists yet. The review screen is host-JVM and screenshot
  verified only.
- Confidence remains uncalibrated; the summary flags evidence, not correctness.
