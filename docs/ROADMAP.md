# Incremental Roadmap

Each task is a separate coding-agent session. Do not combine adjacent tasks.

## Phase 0 — Feasibility and foundation
- [x] P0.1 Android Gradle skeleton and compiling app
- [x] P0.2 Material 3 Expressive design tokens and theme preview shell
- [x] P0.3 Document IR v1 schema and serialization tests
- [x] P0.4 File intake via Storage Access Framework
- [x] P0.5 PDF parser/rendering compatibility spike
- [x] P0.6 DOCX OOXML parsing compatibility spike
- [x] P0.7 PPTX OOXML parsing compatibility spike
- [x] P0.8 Myanmar OCR model feasibility benchmark
- [x] P0.9 Rich text editing and Unicode/IME spike
- [x] P0.10 Dependency/license/size audit
- [x] P0.11 Image quality and adaptive preprocessing feasibility spike
- [x] P0.12 Layout analysis, table and math engine feasibility spike
- [x] P0.13 Handwriting recognition feasibility spike (Myanmar and mixed script)
- [x] P0.14 Confidence/uncertainty and human-correction UX prototype
- [x] P0.15 Extraction benchmark corpus and harness design

Phase 0, Phase 1, Phase 2, Phase 3, Phase 4, Phase 5 and the UI/UX redesign workstream through UI.12 are complete (P4.1-P4.5, P5.1-P5.10, UI.0-UI.12). Phase 6 is complete (P6.1-P6.8, ADR-0059 through ADR-0066). The UI/UX redesign workstream is defined below and may be scheduled alongside or between Phase 6 tasks; prompts are added per task.

## Phase 1 — App foundation
- [x] P1.1 Navigation shell and dashboard
- [x] P1.2 Local project repository and Room schema
- [x] P1.3 Project/file management
- [x] P1.4 Background job framework and progress state
- [x] P1.5 App settings foundation

## Phase 2 — Extraction
- [x] P2.1 PDF text and geometry extraction
- [x] P2.2 DOCX paragraphs, styles and tables
- [x] P2.3 PPTX slides, text and basic shapes
- [x] P2.4 Embedded image extraction
- [x] P2.5 OCR language pack manager
- [x] P2.6 English OCR integration
- [x] P2.7 Myanmar OCR integration
- [x] P2.8 Table/layout detection and review
- [x] P2.9 Document quality assessment and adaptive preprocessing pipeline
- [x] P2.10 Layout analysis, reading order and region classification
- [x] P2.11 Table structure and borderless/merged-cell recognition
- [x] P2.12 Mathematical expression recognition
- [x] P2.13 Handwriting recognition integration (benchmark-gated)
- [x] P2.14 Confidence, uncertainty and low-confidence region model
- [x] P2.15 Human-in-the-loop text, region, table and reading-order correction
- [x] P2.16 Extraction benchmarking harness and golden corpus

Phase 2 is complete (P2.1-P2.16). Phase 3 is also complete (P3.1-P3.9).

## Phase 3 — Reconstruction and editor
- [x] P3.1 IR normalization and source mapping
- [x] P3.2 Page renderer and virtualization
- [x] P3.3 Rich text editor
- [x] P3.4 Table editor
- [x] P3.5 Figure/image editor
- [x] P3.6 Equation editor
- [x] P3.7 Vector shapes and diagrams
- [x] P3.8 Data-driven chart editor
- [x] P3.9 Command-based undo/redo and autosave

## Phase 4 — Export
- [x] P4.1 PDF export
- [x] P4.2 DOCX export
- [x] P4.3 PPTX export
- [x] P4.4 HTML/Markdown export
- [x] P4.5 Fidelity and unsupported-element report

## Phase 5 — Optional AI
- [x] P5.1 Secure API key vault
- [x] P5.2 Provider adapter contract
- [x] P5.3 Dynamic model catalog discovery
- [x] P5.4 Multiple keys per provider
- [x] P5.5 Global AI defaults and task overrides
- [x] P5.6 API health/status diagnostics
- [x] P5.7 Usage guardrails and request preview
- [x] P5.8 Writing and translation tools
- [x] P5.9 Document Q&A
- [x] P5.10 Figure/table/chart AI assistance

## Phase 6 — Settings and production
- [x] P6.1 App icon and shape preferences
- [x] P6.2 Animation and transition preferences
- [x] P6.3 Backup and restore
- [x] P6.4 File path management
- [x] P6.5 Cache management
- [x] P6.6 Font manager
- [x] P6.7 English/Myanmar localization
- [x] P6.8 Performance, security and compatibility verification (host audit, main-thread and bounded-read fixes, static config guards; ADR-0066, `docs/TESTING/PRODUCTION_VERIFICATION.md`; device checks unverified)

## UI/UX redesign workstream (ADR-0044)
UI.0 is the documentation-only audit and specification completed on 2026-12-17, and UI.1 completed the shared theme/component foundation on 2026-12-18. UI.2-UI.12 are intentionally small implementation tasks; they do not replace or reorder the remaining Phase 6 tasks unless explicitly scheduled. See `docs/specs/UI_REDESIGN_PLAN.md` for scope, prerequisites and exit criteria. Do not present planned controls or screens as working before their task and domain capability exist.
- [x] UI.0 Complete UI/UX audit and redesign specification (documentation only: mobile navigation, editor UX, contextual toolbars, sheet/dialog rules, component guidelines, integration map, prioritized plan; ADR-0044)
- [x] UI.1 Theme and shared component foundation audit/consolidation (shared `ui.components` state/section/loading/empty/error/list-card primitives; projects/intake/review/appearance adoption; JVM tests and previews)
- [x] UI.2 Main navigation redesign (Home, Documents, Projects, Settings; nested sample editors under Documents)
- [x] UI.3 Home screen cleanup (real-data recent documents/projects, quick import, honest states, Material 3 expressive presentation)
- [x] UI.4 Documents screen redesign (real-data library/search/sort/filter; selection and per-document actions deferred until repository support exists)
- [x] UI.5 Unified document editor workspace shell (nested route, portrait canvas, explicit selection model, P3.3-P3.6 editors hosted in honest sample mode, reusable P3.2 viewer seam)
- [x] UI.6 Contextual editing toolbar (selection-driven primary toolbar, overflow, expandable properties panel; existing text/table/image/equation operations only)
- [x] UI.7 BottomSheet and dialog cleanup across production screens
- [x] UI.8 Import and extraction UI (source selection, configuration, progress/status)
- [x] UI.9 Extraction review UI wiring into the document workspace
- [x] UI.10 AI and provider settings UI (multiple keys, dynamic discovery with manual fallback, defaults/overrides, persisted request limits; honest no-provider state in this build)
- [x] UI.11 Settings reorganization (categorized overview; Appearance theme/dynamic color/icon/shape/motion with isolated live preview and Apply/Cancel/Reset; only backed sections listed)
- [x] UI.12 Localization and accessibility review (EN/My size strings, TalkBack semantics/live regions, 48 dp touch targets, large-text/FlowRow fixes, IME inset consumption, reduced-motion/system-bar checks; no device verification)

Phase 5 is complete through P5.10 (ADR-0049 through ADR-0058), P6.1 app icon and shape preferences, P6.2 animation and transition preferences, P6.3 backup and restore, P6.4 file path management, P6.5 cache management, P6.6 font manager, P6.7 English/Myanmar localization and P6.8 performance, security and compatibility verification are complete (ADR-0059 through ADR-0066) and UI.1 theme/shared component foundation, UI.2 main navigation redesign, UI.3 Home screen cleanup, UI.4 Documents screen redesign, UI.5 unified document editor workspace shell, UI.6 contextual editing toolbar, UI.7 BottomSheet and dialog cleanup, UI.8 Import and extraction UI, UI.9 Extraction review UI wiring, UI.10 AI and provider settings UI, UI.11 Settings reorganization and UI.12 Localization/accessibility review are complete. Phase 6 and the UI redesign workstream are complete; no roadmap task is pending. Remaining follow-up outside the roadmap: device/emulator verification on a device that permits the Compose test host.
