# ADR-0033: Inferred table-cell spans and covered grid slots

## Status
Accepted — 2026-12-15 (P2.11).

## Context
P2.8 introduced production, Compose-free table-structure contracts and a whitespace-projection engine. It deliberately kept every grid slot at `TableCellSpan.Unknown`: the P0.12 merged-cell sample produced a 3x4 grid with 12 slots, two slots without ink, and **0/2 ground-truth spans** recovered. P2.10 added a layout-level `TABLE` region prior but explicitly left merged spans to P2.11.

P2.11 must improve borderless table structure without inventing cells, spans or confidence. The committed P0.12 corpus has a borderless 4x5 table and a 3x4 table with a two-column header span and a two-row cell span. There is no ruled, nested or real-world table corpus, and cell text/OCR remains out of scope.

## Decision
- Extend the table contract with explicit inferred spans and covered slots:
  - `TableCellSpan.Inferred(rowSpan, columnSpan)` records a geometry-derived span; it is not a verified or calibrated structure.
  - `TableCellSlot.coveredBy: TableCellPosition?` points a covered grid slot at its anchor.
  - Anchor slots keep an explicit `Inferred` span and report the merged rectangle; covered slots keep `TableCellSpan.Unknown`, retain their grid-slot rectangle and are never treated as independent cells.
  - `TableStructure` validation requires every slot to be covered exactly once, every covered slot to point at a valid anchor, every span to stay inside the grid and every slot inside an anchor rectangle to point at that anchor. Unknown spans remain valid as unresolved 1x1 slots for older/fake engines.
- `ProjectionTableStructureEngine` v2 infers spans conservatively from empty slots only:
  - A single empty slot is associated with exactly one adjacent inked anchor (left or above). If both candidates exist and differ, or the expansion would cover ink, another anchor or an out-of-grid slot, no span is claimed and `MERGED_OR_SPLIT_CELL_SPANS` remains in the warnings.
  - An anchor may grow one rectangle at a time through empty, uncovered slots. Every inked anchor is emitted with `Inferred(1,1)` when no merge is inferred; an unresolved empty slot keeps `TableCellSpan.Unknown`, so a 1x1 cell is not fabricated from ambiguity.
  - All output confidence remains `LayoutConfidence.Unknown`. Ruled/bordered tables still return typed `RULED_OR_BORDERED_TABLE_UNSUPPORTED`; cell text, header semantics, nested tables and complex/irregular spans remain unsupported.
- Keep the engine replaceable and dependency-free. No OCR, layout-model, ONNX/TFLite, image-processing library, Room schema or UI change is introduced.

## Alternatives rejected
- Treat every empty slot as merged with a neighbour: this would invent spans and silently hide real empty cells.
- Emit a default `Reported(1,1)` for every slot: this would present an unverified span as reported structure.
- Add ruled-line or model-based table recognition without a committed corpus: it would create unmeasured behavior and dependency/scope creep.
- Guess ambiguous interior empty slots: the engine leaves them unresolved and lists the unsupported capability instead.

## Consequences
- The committed merged sample now yields 10 logical anchors and 2 explicitly covered slots, recovering the two-column header span and the two-row cell span while preserving the 12-slot grid.
- Empty cells and merged spans are inherently ambiguous from ink geometry alone. An empty slot with one adjacent inked neighbour can be misclassified as a merge; the `Inferred` type, `coveredBy` links, `Unknown` confidence and documentation make that uncertainty explicit.
- Only simple axis-aligned rectangular spans are inferred. Ruled/bordered tables, nested tables, split-cell semantics, header designation, cell text, real-world degraded/mixed-script tables and calibrated confidence remain unsupported or unmeasured.
- Host-JVM corpus tests and synthetic ambiguity tests cover the new path. No device/emulator was attached, so Android timing, memory and decoder behavior remain unmeasured.

## Verification
- `:app:testDebugUnitTest` passed: **450 tests, 0 failures, 0 errors, 0 skipped across 56 suites** (448 baseline + 2 new: inferred coverage validation and ambiguous-empty-slot behavior).
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the **18 existing previews unchanged**.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and `:app:lintDebug` passed; lint reports **0 errors and the same 8 existing warnings**.
- Release APK **40,084,517 B (38.23 MiB)**, +16,384 B from P2.10; no dependency, version, Room schema or native-library change (24 `.so` files remain).
- Documentation: this ADR, `docs/specs/TABLE_FIGURE_EXTRACTION.md`, layout/confidence specs, STATUS, CHANGELOG, ROADMAP, task prompts, architecture, test strategy, dependency register and README.
