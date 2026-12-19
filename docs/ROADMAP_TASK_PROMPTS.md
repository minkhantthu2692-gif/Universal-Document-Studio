# Roadmap Task Prompts

Use one prompt per session. Never chain all tasks in one instruction.

**Status (2026-12-18):** P0.1-P0.15, P1.1-P1.5, P2.1-P2.16, P3.1-P3.9, P4.1-P4.5, P5.1-P5.10, P6.1, P6.2, UI.0 (UI/UX audit and redesign documentation) and UI.1 (theme and shared component foundation) are complete. Phases 0-5 are complete; next roadmap task in the original sequence is P6.3 (backup and restore); next UI redesign implementation task is UI.2 (main navigation redesign). Completed prompts stay below for reference; do not rerun them.

## P6.2 - Animation and transition preferences (complete)
Honor the existing persisted motion preference without changing settings schema or dependencies: map system/reduced/expressive to Material 3 motion schemes, define a snap-only reduced scheme, resolve effective motion from system animator scale and force reduced when it is zero or invalid, observe system animator-scale changes, and apply the active scheme at the theme root and navigation content transitions. Extend the existing unwired appearance state holder/screen with motion draft selection, isolated draft-effective motion preview with Play/Reset states, Apply persisting icon/shape/motion while preserving unrelated settings, Cancel/Reset including motion, and icon-only launcher refresh; add English/Myanmar strings. Keep state changes understandable without motion and the screen unwired from primary navigation. Add pure resolver/scheme and mapping tests, ViewModel and compiled Compose screen tests, regenerated appearance screenshot references, and docs. No palette UI, new navigation destination, dependency, Room/IR schema, sound/haptic/notification behavior or editor change. ADR-0060 records the decision.

## P6.1 - App icon and shape preferences (complete)
Implement only persisted app icon and shape preferences over the existing settings foundation and theme tokens: additive `AppIconVariant` (`STUDIO`, `MIDNIGHT`, `PAPER`) with schema-1 compatibility and unknown-value fallback; adaptive/monochrome icon resources and manifest launcher aliases with a Compose/Android-free `AppIconSwitcher` boundary and safe enable-target-first/rollback implementation that reports denied/failed/rollback failures and explains launcher caching honestly; an isolated draft/committed appearance state holder and content-only screen with icon/shape previews, Apply persisting only icon and shape, Cancel, Reset, typed save/load states and retryable launcher refresh; app-root theme/dynamic-color/shape application from persisted settings; English/Myanmar strings; focused host-JVM tests, compiled Compose instrumented screen tests and host screenshots. Keep the screen unwired from primary navigation until UI.2/UI.11 and do not add a sixth destination. No motion/palette/localization UI, dependency, Room/IR schema, launcher replacement promise or unrelated editor change. ADR-0059 records the decision.

## P5.10 - Figure/table/chart AI assistance (complete)
Implement only a Compose-free `domain.ai` figure/table/chart AI assistance layer over the existing routing, vault, request preview, usage guardrail and provider-adapter contracts: `FIGURE`/`TABLE`/`CHART` tool mapping to the matching task kinds; selected-element requests with an optional bounded inline image and/or verbatim bounded context text, figure requests requiring an image, at least one input required for every tool, and redacted `toString`; metadata-only preview using `SELECTED_ELEMENT` and/or `IMAGE` scopes with prompt/formatting accounting and `TEXT` plus `STRUCTURED_OUTPUT` (and `VISION` for images) capability precheck without credential reveal, budget consumption or provider call; approval-gated exact-route single adapter `generate` call with confirmation for image content, no retry/fallback/silent switching, consumed-attempt counter handling for provider failure/unsupported/invalid response; strict structured JSON `{summary, suggestions}` responses with non-blank bounded summary, 0..5 unique non-blank bounded suggestions and rejection without surfacing content; per-tool deterministic instructions, suggestions for human review only and never applied automatically; focused host-JVM tests. No document-IR/editor integration, extraction or image processing, network client, concrete provider, UI, persistence, Room/IR schema, dependency, cost calculation or document mutation. ADR-0058 records the decision.

## P5.9 - Document Q&A (complete)
Implement only a Compose-free `domain.ai` document Q&A layer over the existing routing, vault, request preview, usage guardrail and provider-adapter contracts: bounded question and explicit excerpts with stable IDs, optional 0-based pages, verbatim text and redacted `toString`; strict structured JSON answer/citation responses parsed without leniency, with nonblank/oversized-answer rejection and citation count/uniqueness/membership validation mapped back to supplied pages, returning `InvalidResponse` without the rejected answer; metadata-only `EXCERPTS` preview with prompt/formatting accounting and `TEXT` plus `STRUCTURED_OUTPUT` capability precheck without credential reveal, budget consumption or provider call; approval-gated exact-route single adapter `generate` call with confirmation for large context (128,000 characters), no retry/fallback/silent switching, consumed-attempt counter handling for provider failure/unsupported/invalid response; answers for human review only, never applied; focused host-JVM tests. No retrieval/chunking/index, document-IR integration, network client, concrete provider, UI, persistence, Room/IR schema, dependency, cost calculation or document mutation. ADR-0057 records the decision.

## P5.8 - Writing and translation tools (complete)
Implement only a Compose-free `domain.ai` writing/translation layer over the existing routing, vault, request preview, usage guardrail and provider-adapter contracts: rewrite (with tone), grammar and translation (bounded target/source language labels) requests over selected text only with verbatim bounded source text and redacted `toString`; metadata-only preview API returning provider/model/credential/scope/output limit without credential reveal, budget consumption or provider call; approval-gated execution that returns typed confirmation/rejection/not-configured/failure outcomes before I/O, reveals the exact credential only after approval, consumes one request per approved attempt and makes one adapter `generate` call with no retry, fallback, streaming or silent provider/model substitution; suggestion returned verbatim for review and never applied automatically, with actual provider/model/finish/usage exposed and updated counters returned for attempted calls; cancellation propagated; focused host-JVM tests. No network client, concrete provider, UI, persistence, Room/IR schema, dependency, cost calculation or document mutation. ADR-0056 records the decision.

## P5.7 - Usage guardrails and request preview (complete)
Implement only the Compose-free `domain.ai` request preview and usage guardrail foundation plus app-private `data.ai` settings persistence: metadata-only content scopes (selected text, selected element, current page, excerpts, full document, image/vision) with privacy-safe summaries and no document text/secrets; generic non-provider context estimation with explicit unknown estimate/limit states; bounded maximum output tokens and optional session/daily budgets with validation, depletion and day rollover; deterministic typed approval/confirmation/rejection decisions with confirmation required for full-document, image/vision, large-context and large-output requests; provider-reported-only usage reporting that never estimates; versioned bounded fail-closed JSON codec and atomic temp-file store preserving prior state on write failure; focused host-JVM tests. No network client, concrete provider/endpoint parsing, health probe, AI UI, Compose UI, Room/IR schema, cloud dependency, plaintext secrets, full-document auto-send, silent provider/model switching, retry policy or cost calculation. ADR-0055 records the decision.

## P5.4 - Multiple keys per provider (complete)
Implement only per-provider multiple-key management in the existing Compose-free `domain.ai` vault contract and `data.ai` file vault/codec: `selectedAsDefault` credential metadata with at most one default per provider, atomic typed `selectDefault`/`clearDefault` operations, `rename` without touching the secret, no silent promotion on delete or provider change, version 2 index with version 1 read compatibility and fail-closed duplicate-default rejection. Add focused host-JVM tests; no health status/last-tested time (P5.6), global defaults/task overrides (P5.5), network, usage guardrail, UI, dependency, Room or IR change. ADR-0052 records the decision.

## P5.3 - Dynamic model catalog discovery (complete)
Implement only the Compose-free `domain.ai` dynamic model catalog contract and app-private catalog cache under `data.ai`: catalog model/snapshot/state/query models with provider, optional API version, fetched/expiry timestamps, discovered vs labelled user-entered origin and optional declared capabilities; discovery source interface and typed results; exact-provider service refresh with unsupported/failure cache preservation, bounded favorites/recently-used/user-entered metadata and search/capability-filtered ordering; versioned atomic fail-closed file store with no hard-coded model list. Add focused host-JVM tests; no network client, concrete provider, health/status, key selection/default, usage guardrail, UI, dependency, Room or IR change. ADR-0051 records the decision.

## P5.2 - Provider adapter contract (complete)
Implement only the Compose-free `domain.ai` provider adapter contract: capability enum, model id, provider descriptor, bounded message/image parts, redacted auth reference, generation request/parameters/response, explicit token usage, typed provider errors/results and stream events, the replaceable `AiProviderAdapter` interface with missing-capability helpers and an immutable exact-lookup `AiProviderRegistry`. Add host-JVM tests with fake adapters; no network client, concrete provider, hard-coded model catalog, discovery, health, usage guardrail, key selection/default, UI, dependency, Room or IR change. ADR-0050 records the decision.

## P5.1 - Secure API key vault (complete)
Implement only the Compose-free `domain.ai` vault contract/models and Android Keystore-backed encrypted storage in `data.ai`: redacted secret wrapper, printable-ASCII secret/label validation, typed save/reveal/delete outcomes, AES-256-GCM randomized-IV sealing, atomic app-private metadata index plus encrypted blobs, fail-closed corrupt/unsupported index, focused host-JVM tests and a compiled-but-unexecuted instrumented Keystore test. No UI, provider adapter, model catalog, health status, default selection, network code, credential export/backup, dependency or schema change. ADR-0049 records the decision.

## UI.0 - UI/UX audit and redesign specification (complete, documentation only)
Audit the actual implementation against docs, define the target mobile navigation (Home, Documents, Projects, Settings with nested document workspace), unified editor workspace, contextual toolbar, sheet/dialog usage, shared component guidelines and future feature integration map, update project Markdown docs and ADR-0044, and split implementation into UI.1-UI.12. Do not change application code, dependencies, tests or resources. Record current/partial/planned honestly and preserve existing functionality and design tokens. See `docs/specs/UI_REDESIGN_PLAN.md`.

## UI.1 - Theme and shared component foundation (complete)
Implement only the theme/shared-component foundation audit from ADR-0044 and `UI_COMPONENT_GUIDELINES.md`: consolidate repeated screen/state patterns (empty/loading/error/section headers/list rows as justified) into shared composables using existing `MaterialTheme` color/typography/shape and `StudioSpacing` tokens, keeping the current palette and dynamic-color behavior unchanged. Do not change primary destinations, editor behavior, persistence or add dependencies/fake controls; add/update JVM and screenshot preview tests for light/dark/expressive-shape/large-text and stop.

## UI.2 - Main navigation redesign (complete)
Reduce primary destinations to Home, Documents, Projects and Settings with compact `NavigationBar` and >=600 dp `NavigationRail`; move existing project management to Projects and keep existing sample editors reachable through explicitly labelled sample entries under Documents. Add Settings only when at least one real category/section is implemented (UI.11 may supply the first; never ship a dead placeholder tab). Preserve per-destination state and predictable Back behaviour; do not remove existing functionality, add fake screens/tools or adopt a navigation dependency without verification and an ADR. Update intentional navigation tests/screenshots/strings and docs; stop.

## UI.3 - Home screen cleanup (complete)
Redesign Home as a concise mobile overview containing only real data-backed content (recent documents, continue editing, quick import, recent projects, processing status) with clear empty/loading/error states. Remove stale/promotional copy and excessive cards; do not fabricate recents, counts or save state. Depends on UI.2 and real document data for each item shown; add tests/previews and stop.

## UI.4 - Documents screen redesign (complete)
Redesigned the Documents library with real imported-source search (display name), sort (newest/name/size), format filter chips, result counts, file-type badges, mobile list density, SAF import entry, preserved details sheet/sample editors and honest loading/empty/filtered-empty/error states. Selection mode and per-document delete/rename/open actions were deferred until the repository exposes those operations; tests/previews/docs updated and stop.

## UI.5 - Unified document editor workspace shell (pending)
Build the nested document workspace route under Documents with one workspace top bar, portrait canvas host, explicit selection model and honest sample mode, and host existing P3.3-P3.6 editors as content types instead of top-level tabs (including the P3.6 equation text-only screen). Wire the P3.2 virtualized page viewer seam where supported; keep real save state honest and do not claim persistence before the P3.9 autosave session is actually hosted. Preserve existing editor functionality/tests; add selection/state tests, previews and docs; stop.

## UI.6 - Contextual editing toolbar (pending)
Implement one selection-driven contextual toolbar per editor workspace: compact primary action row, overflow and expandable secondary panel, covering existing text/table/image/equation capabilities only. Do not render unimplemented formatting/editing controls or formula/symbol controls before a parser/renderer exists; put pure selection-to-toolbar derivation in JVM-testable code and integrate with P3.3-P3.6 model commands. Add accessibility/localization and tests/previews; stop.

## UI.7 - BottomSheet and dialog cleanup (pending)
Audit every production sheet/dialog against `SHEET_DIALOG_USAGE.md`: keep short confirmations in `AlertDialog`, short choices in `ModalBottomSheet`/`DropdownMenu`, move complex workflows to dedicated screens/panels, remove stale/unnecessary copy, fix validation/failure retention and duplicate actions. Preserve behavior, add/update tests and screenshots, update docs; stop.

## UI.8 - Import and extraction UI (pending)
Separate source selection from extraction configuration in the document workspace, show extraction progress/status/errors and support OCR language/quality/preprocessing options only for implemented capabilities. Requires document pipeline/job handlers; never fake recognition, downloads or completion. Add tests, localization and docs; report device limitations; stop.

## UI.9 - Extraction review UI wiring (pending)
Wire the P2.15 `ReviewRoute` into the document workspace as a nested route with source/processed preview via the P3.2 viewer, low-confidence-first ordering, field/reading-order corrections and existing atomic autosave. Keep confidence uncalibrated and labelled; preserve host tests and add integration/navigation tests, strings and docs; stop.

## UI.10 - AI and provider settings UI (pending)
Build optional AI/provider configuration under Settings once Phase 5 key vault/provider/catalog contracts exist: multiple keys per provider, dynamic model discovery with fallback for providers without discovery, global defaults vs task overrides, explicit scope preview and honest health/usage states. Never block core features on AI, log secrets or fabricate status; add tests/docs; stop.

## UI.11 - Settings reorganization (pending)
Organize Settings into dedicated category screens and implement increments only for backed settings: start with Appearance (theme/shape/motion/dynamic color) using persisted settings, isolated live preview and Apply/Cancel/Reset, then add sections as features exist. No placeholder categories or single long form; verify state/repository behavior, previews and docs; stop.

## UI.12 - Localization and accessibility review (pending)
Audit all production UI copy and controls for English/Myanmar resource completeness, concise wording, TalkBack semantics/focus order, 48 dp targets, large text, contrast, reduced motion and IME/inset behavior. Fix only real gaps and verify on a device/emulator where possible; report unverified device checks honestly. Update screenshot references and docs only for intentional changes; stop.

## P3.6 - Equation editor (complete)
Promote the Document IR equation payload into Compose-free production editor primitives: immutable LaTeX, MathML and plain-text state with retained source payload, exact unedited round trips, typed mapping failures, guarded edits and bounded undo/redo. Add a reusable Material 3 route/screen with an explicit in-memory sample, honest text-only preview, field editing, undo/redo, load sample/clear, English/Myanmar resources and focused JVM/screenshot coverage. Keep LaTeX and MathML as entered without parsing, validation or invented content; do not add a top-level destination before ADR-0044 UI.5, adopt an unverified formula renderer, or add persistence/P3.9 command/autosave infrastructure. ADR-0045 records the decision.

## P3.5 - Figure/image editor (complete)
Promote the figure/image payload into Compose-free production editor primitives and a top-level Material 3 editor surface. Own editable alt text, image title/fit, figure caption, rotation, validated asset reassignment, bounded undo/redo and Document IR image/figure-payload mapping without fabricating metadata or mutating original assets. Add English/Myanmar resources, navigation and focused JVM/screenshot coverage. Do not add persistence, image decoding/cropping or P3.9 command/autosave infrastructure. ADR-0043 records the decision.

## P3.3 - Rich text editor (complete)
Promote the P0.9 rich-text prototype into Compose-free production editor primitives and a top-level Material 3 editor surface. Own UTF-16/cluster editing, snap programmatic selections to Myanmar clusters, preserve TextFieldValue selection/composition, remap outside spans on text replacement, support bold/italic, bounded undo/redo and Document IR text-payload mapping. Add English/Myanmar resources, navigation and focused JVM/screenshot coverage. Do not add persistence or P3.9 command/autosave infrastructure. ADR-0041 records the decision.

## P3.4 - Table editor (complete)
Promote the table-structure prototype into Compose-free production editor primitives and a top-level Material 3 editor surface. Own editable table structure and table-cell text, cluster-aware span remapping, header toggling, safe row/column insert/remove, bounded undo/redo and Document IR table-payload mapping. Add English/Myanmar resources, navigation and focused JVM/screenshot coverage. Do not add persistence or P3.9 command/autosave infrastructure. ADR-0042 records the decision.

## P3.2 - Page renderer and virtualization (complete)
Implement only the Compose-free renderer and virtualization layer for source pages: replaceable page-renderer/raster contracts with typed unsupported/failure outcomes and pixel limits, IR page-size to pixel conversion, visible-plus-bounded-prefetch virtualization, a memory- and entry-bounded LRU raster cache that releases evicted images, and an IO-dispatched coordinator that serves cache hits without caching failures or swallowing cancellation. Add a platform PDF source renderer and a typed unsupported renderer for non-PDF formats. Add focused host-JVM tests and a device-gated instrumented test, ADR-0040 and docs. Do not add a Compose viewer, navigation wiring, thumbnails/disk cache, export, editing, dependencies, Room or IR schema changes. ADR-0040 records the decision.

## P3.1 — IR normalization and source mapping (complete)
Implement only the Compose-free normalization layer that converts PDF text, printed OCR and layout extraction results into validated fixed-layout Document IR v2, plus safe order canonicalization for existing IR. Preserve raw and normalized text, source coordinates/units, extraction method, engine/pack/preprocessing provenance, confidence scales or explicit unknown, extensions and source mappings; never invent missing pages, geometry, text or confidence. Fail closed on structurally invalid input, report unmapped content and ordering/diagnostic evidence, and build a source-mapping index. Add focused JVM tests, ADR-0039 and docs. Do not add stitching/merging, rendering, editing, export, UI, dependencies, Room or schema changes. ADR-0039 records the decision.

## P2.16 — Extraction benchmarking harness and golden corpus (complete)
Implement the P0.15 unified extraction benchmark under `tools/bench/` without inventing accuracy values or ratifying thresholds: manifest-driven committed smoke golden corpus importing existing spike corpora plus small deterministic fixtures, metadata-only external manifest, JSON schemas, proposed-only thresholds, host runner contract and adapters, smoke/full/device/verify/record modes with per-track/per-slice reporting, critical slices shown even when unmeasured, complete configuration capture, honest recorded baseline, Python/Kotlin tests and docs. Keep production app code, dependencies, Room and UI unchanged; do not claim real-world accuracy or Android measurements. ADR-0038 records the decision.

## P2.1 — PDF text and geometry extraction (complete)
Introduce only the production PDF extraction contract and its platform implementation behind a replaceable engine interface: page count/size, text runs with source geometry and mappings, typed unsupported or unavailable cases (for example API 26-29 text extraction), cancellation and bounded memory, and tests against the existing committed corpus plus a synthetic probe. Reuse the P0.5 findings where they apply. Do not add OCR, layout reconstruction, editing, export or AI in this task.

## P2.2 — DOCX paragraphs, styles and tables (complete)
Implement only production DOCX paragraph, run/style and table extraction behind a replaceable, Compose-free domain contract, reusing the P0.6 native OOXML findings where applicable. Preserve source-part mappings and unknown package parts; enforce archive/XML safety limits, bounded memory and cancellation; return typed success, unsupported and failure outcomes without inventing content. Add focused tests against committed corpus and malformed/oversized packages. Do not add editing, export, OCR, AI, UI or unrelated dependencies/schema changes.

## P2.3 — PPTX slides, text and basic shapes (complete)
Implement only production PPTX slide text, order, basic shape geometry and source mappings behind a replaceable, Compose-free domain contract, reusing P0.7 OOXML findings where applicable. Preserve unknown package parts; enforce archive/XML safety limits, bounded memory and cancellation; return typed success, unsupported and failure outcomes without inventing content. Add focused tests against the committed corpus and malformed/oversized packages. Do not add editing, export, OCR, AI, UI or unrelated dependencies/schema changes.

## P2.4 - Embedded image extraction (complete)
Implement only production embedded-image extraction behind a replaceable, Compose-free contract: decode image metadata and bounded bytes from DOCX/PPTX media parts into external Document IR assets with MIME type, pixel dimensions, SHA-256, size and source mappings, including placement bounds where the format provides them. Reuse existing package-safety limits, reject oversized or malformed images without inventing content, and keep unknown parts and the source package immutable. Add focused tests for committed and malformed images. Do not add OCR, editing, export, AI or UI in this task.

## P2.5 - OCR language pack manager (complete)
Implement only the local OCR language-pack contract and manager: language/script, engine and minimum-app compatibility, version, size, SHA-256 checksum, source/license metadata, verified atomic install, installed/update/remove state with project-dependency warnings, offline availability, cancellation and integrity failure handling. Add focused tests for checksum failure, incompatible packs, atomic replacement, cancellation and removal. Use English/Myanmar resources only if a real surface is built. Do not add OCR engine integration, document parsing, cloud/AI, editing or export, and do not download from an unreviewed source.

## P2.6 - English OCR integration (complete)
Implement only a replaceable, Compose-free printed-OCR contract and a local English recognition path that consumes an installed language pack from the P2.5 repository. Preserve raw and normalized text, word/text boxes and confidence only where the engine exposes them; bound input dimensions and output text, run off the main thread, propagate cancellation and return typed unsupported or failure outcomes without inventing content. Add focused tests against the committed corpus and malformed inputs. Do not add Myanmar, layout/table/math recognition, handwriting, editing, export, AI, cloud, downloads from an unreviewed source, UI or unrelated dependencies/schema changes.

## P2.7 - Myanmar OCR integration (complete)
Extend only the existing printed-OCR path to Myanmar (`mya`) by wiring the reviewed language pack through the same repository and recognizer contract. Benchmark printed Burmese on the committed corpus before making quality claims, distinguish low-confidence or unreadable output from recognized text, and keep the source image immutable. Add focused tests for pack selection, mixed Burmese/English input and malformed or unsupported cases. Do not add handwriting recognition, layout/table/math reconstruction, editing, export, AI, cloud, downloads from an unreviewed source, UI or unrelated dependencies/schema changes.

## P2.8 - Table/layout detection and review (complete)
Introduce only production layout/table contracts and their engines behind replaceable, Compose-free interfaces, with reading-order and region-classification groundwork, reusing the committed P0.12 corpus. Report typed unsupported/failed outcomes instead of inferring unverified structure; never invent spans, cells, rows, reading order or confidence. Keep the source image immutable, run analysis off the main thread with cooperative cancellation and bounded memory, and add focused host-JVM tests plus an opt-in device-gated test that skips safely. Do not add handwriting, OCR changes beyond reuse, editing, export, AI/cloud, downloads from unreviewed sources, UI, unrelated dependencies or Room schema changes.

## P2.9 - Document quality assessment and adaptive preprocessing pipeline (complete)
Introduce only production quality/preprocessing contracts and bounded non-destructive variant generation behind replaceable, Compose-free interfaces, reusing the committed P0.11 corpus and typed outcomes. Report explicit unsupported signals/features instead of inventing quality, confidence or content; keep the source image immutable, run off the main thread with cooperative cancellation and bounded memory, and add focused host-JVM tests plus an opt-in device-gated test that skips safely. Do not add layout/table/math/handwriting recognition, OCR wiring changes, editing, export, AI/cloud, downloads from unreviewed sources, UI, unrelated dependencies or Room schema changes.

## P2.10 - Layout analysis, reading order and region classification (complete)
Extend only production layout contracts and the projection engine behind replaceable, Compose-free region-classifier and reading-order interfaces, reusing the committed P0.12 corpus and typed outcomes. Classify only geometry-justified regions (margin headings/footers, body columns/blocks, whitespace-grid tables, centred equation priors), keep confidence explicit `Unknown`, list unsupported capabilities, keep sources immutable, run off the main thread with cooperative cancellation and bounded output, and add focused host-JVM corpus tests plus an opt-in device-gated test that skips safely. Do not add OCR wiring changes, span-aware table recognition, maths recognition, editing, export, AI/cloud, downloads, UI or unrelated dependencies/Room schema changes.

## P2.11 - Table structure and borderless/merged-cell recognition (complete)
Extend only the production table-structure contract and projection engine behind replaceable, Compose-free interfaces, reusing the committed P0.12 borderless and merged-cell corpus and typed outcomes. Recover simple axis-aligned merged spans only when geometry makes an adjacent inked anchor the sole candidate; distinguish inferred spans from verified structure, preserve explicit unknown/covered slots, keep confidence explicit `Unknown`, list unsupported capabilities, keep sources immutable, run off the main thread with cooperative cancellation and bounded output, and add focused host-JVM corpus/ambiguity tests plus an opt-in device-gated test that skips safely. Do not add OCR wiring changes, cell text recognition, ruled/nested/model-based table recognition, maths recognition, editing, export, AI/cloud, downloads, UI or unrelated dependencies/Room schema changes.

## P2.12 - Mathematical expression recognition (complete)
Implement only the production maths contract/engine behind replaceable, Compose-free interfaces, reusing the committed P0.12 equation crops and LaTeX ground truth, preserving source crops and source mappings, and reporting typed unsupported outcomes without inventing symbols or recognized maths. P0.12 evidence did not support a real recognizer without an unapproved dependency, so P2.12 ships a bounded unsupported-only engine rather than a fake recognizer. Keep OCR/layout/table changes beyond necessary integration, editing, export, AI/cloud, downloads, UI and unrelated dependencies/Room schema changes out of scope. ADR-0034 records the decision.

## P2.13 - Handwriting recognition integration (complete)
Implement only the production Compose-free handwriting contract, replaceable engine boundary and bounded local coordinator, using P0.13 evidence. No Android-compatible, appropriately licensed engine met the evidence gate, so ship typed unsupported behavior rather than reusing printed OCR, heuristics or fixture ground truth. Preserve source checksum/mapping, expose only real engine confidence/alternatives (otherwise `Unknown`), validate/cap image and output, run off-main with cooperative cancellation, and test the P0.13 metadata/corpus behavior. No UI, OCR consumer, real engine/model, downloads, dependencies, Room schema or unrelated extraction changes; see ADR-0035.

## P2.14 - Versioned confidence, uncertainty and low-confidence regions (complete)
Merge the P0.14 confidence/provenance model into the production Document IR as a versioned schema change: explicit unknown versus scale-tagged reported confidence, per-element and per-field evidence, engine/model/pack/preprocessing provenance, uncertainty regions and a conservative aggregator. Add a default migration for existing v1 documents that preserves valid scores and maps invalid/missing values to explicit `Unknown` without fabricating or clamping; validate field/region references and never claim calibration. Keep engine behavior, editing, export, AI/cloud, UI, dependencies and Room schema out of scope. ADR-0036 records the decision.

## P2.15 - Human-in-the-loop text, region, table and reading-order correction (complete)
Build the production review/correction workflow on Document IR v2 without mutating the source: Compose-free review models and immutable session with confirm, field correction (including table cells), mark missing, payload-compatible text-role reclassification, reading-order moves, export exclusion, audit history and undo/redo; IR-to-session mapping and apply-to-copy with unresolved/excluded reporting; atomic file-backed autosave with typed corrupt/oversize failures and recovery; an immutable UI state holder and Material 3 review screen with English/Myanmar strings. Keep confidence uncalibrated and clearly labelled, never fabricate missing content, do not wire navigation, render source pages, add export/AI/cloud, change Room or add dependencies. ADR-0037 records the decision.

## P1.5 — App settings foundation
Introduce only the local settings foundation: a versioned settings contract and DataStore-backed persistence for theme mode (system/light/dark), dynamic color, palette, shape and motion preferences, plus sound/haptic and notification preferences with typed defaults. Record defaults without changing the active theme until the user applies them, add English/Myanmar strings only for surfaces you actually build, and use tests for serialization, defaults and invalid persisted values. Do not add cloud, AI, backup/restore, account or inactive placeholder screens in this task.

## P1.4 — Background job framework and progress state
Introduce only the deferrable-job foundation: a WorkManager-based job contract, typed job states and observable progress that survive process death, with tests and documentation. Do not add parsing engines, OCR, AI, editor or export UI in this task.

## P1.3 — Project/file management
Build only the project management surface on top of the P1.2 repository: a project list in the existing Home or Documents destination, create/rename/delete flows with Material 3 Expressive dialogs and immutable UI state, empty/loading/error states, English/Myanmar strings and accessibility labels. Keep ViewModels free of Room types and do not add document parsing, viewing/editing, export, AI or settings UI in this task.

## P1.1 — Navigation shell and dashboard
Introduce only the production navigation shell and dashboard: a Material 3 Expressive shell for the existing Home and Documents destinations, responsive bottom navigation or rail, saveable selection, Back behaviour, and a local-first dashboard that reuses the existing intake screen. Do not add document viewing/editing, parsing, export, AI, settings, Room, or placeholder screens for later phases. Verify build, tests, screenshots and lint, and document device limitations.

## P1.2 — Local project repository and Room schema
Introduce only the local project repository contract and Room persistence for projects, with schema/migration tests and a repository-interface boundary that can later be backed by another implementation. Do not add document parsing, editor UI, export, AI or settings UI in this task.

## P0.1 — Android project skeleton
Create only a compiling native Android Gradle project with Kotlin, Compose, version catalog, package namespace, one app module, baseline Material 3 Expressive theme and basic test setup. No document features, no settings screens, no AI. Verify build and document toolchain versions.

## P0.2 — Design system foundation
Implement only design tokens, Material 3 Expressive theme setup, system/light/dark modes, color role mapping, typography, shape tokens and a small preview screen. Do not build all app screens or custom palette editor yet. Add screenshot/UI tests.

## P0.3 — Document IR v1
Define serializable, versioned IR data types for document/page/section/text/table/image/figure/equation/shape/chart/source mapping. Add serialization, schema migration strategy and round-trip tests. No parser or editor UI.

## P0.4 — File intake
Implement SAF-based file selection, MIME/signature validation, metadata extraction and immutable original-file registration. No parsing, OCR or editor.

## P0.5 — PDF feasibility spike
Evaluate PdfRenderer for preview and candidate parser for text/geometry/assets. Use test corpus, report Android compatibility, memory, limitations and license. Do not build production PDF feature UI.

## P0.6 — DOCX feasibility spike
Evaluate OOXML package parsing and candidate library compatibility. Extract a small sample of paragraphs, styles, tables and media into a temporary IR. Preserve unknown parts. Report limitations.

## P0.7 — PPTX feasibility spike
Evaluate slide/package parsing, relationships, text, basic shapes, images and chart parts. Report unsupported features and memory behavior. No full slide editor.

## P0.8 — Myanmar OCR feasibility
Benchmark candidate offline OCR models on a documented test set: Unicode Myanmar, mixed English, stacked characters, low-resolution and tables. Report model license, size, speed and accuracy. Do not claim support until tests pass.

## P0.9 — Rich text feasibility
Prototype Compose text editing with Myanmar Unicode IME, selection, cursor, text runs, undo/redo and accessibility. Compare native interop only if needed. No full document editor.

## P0.10 — Dependency audit
Audit all selected libraries for current stable versions, Android compatibility, licenses, maintenance, transitive dependencies and APK size. Update dependency register only.

## P0.11 — Image quality and adaptive preprocessing feasibility spike
Build a small measurable corpus of degraded document images, evaluate quality signals and candidate adaptive preprocessing steps on measurable accuracy and performance, and record what should not be applied. Do not add production preprocessing UI or a library before that measurement.

## P0.12 — Layout analysis, table and math engine feasibility spike
Build a small corpus with multi-column text, borderless tables, merged cells and equations, evaluate at least two Android-compatible candidate approaches per area plus an optional on-device option, and record accuracy, unsupported structures and memory behavior. Do not add production layout UI or adopt a library/model before that measurement.

## P0.13 — Handwriting recognition feasibility spike (Myanmar and mixed script)
Build a small handwriting and mixed print/handwriting corpus, benchmark candidate Android-compatible recognition approaches, and record accuracy, script coverage, license and device cost. Do not assume printed-OCR parity and do not add production handwriting UI.

## P0.14 — Confidence/uncertainty and human-correction UX prototype
Prototype how low-confidence, unreadable or uncertain extracted content is surfaced, reviewed and corrected, grounded in the measured limits of engine confidence. Define the confidence/uncertainty model and a human-in-the-loop correction flow; do not fabricate confidence scores, do not add production editing UI, and do not assume any engine's confidence is calibrated.

## Settings tasks (later phase)
Implement one settings section at a time, following docs/specs/SETTINGS.md. Do not create a monolithic settings screen.
