# Product Brief

## Product vision
A native Android studio that extracts structured content from PDF, DOCX, PPTX and image documents, reconstructs it into editable document projects, supports hybrid flow/page editing, and exports to common formats. AI is an optional BYOK enhancement, never a requirement for core functionality.

**Implementation status (2026-12-21):** Phases 0-5 are complete (P3.1-P3.9 foundation including renderer/virtualization, editor primitives and draft autosave infrastructure; P4.1-P4.5 export engines; P5.1-P5.10 optional-AI contracts/services). P6.1 app icon/shape preferences and P6.2 motion preferences are complete, with persisted theme mode, dynamic color, shape and motion applied at the app root. The UI/UX redesign (ADR-0044) has completed UI.1 shared `ui.components`, UI.2 four-destination navigation (Home, Documents, Projects, Settings) with per-destination state and Settings appearance content, UI.3 real-data Home, UI.4 real-data Documents library with search/sort/format filters, UI.5 nested sample document workspace under Documents hosting the in-memory rich-text, table, image and equation editors with explicit selection and honest `Unsaved sample` state plus a reusable virtualized page-viewer Compose seam, and UI.6 selection-driven contextual toolbar (compact primary row, overflow menu and expandable properties panel) for those four sample contexts, and UI.7 production sheet/dialog cleanup (live project validation/progress/failure retention, bounded image asset picker sheet, intake details source binding and honest copy), UI.8 Import and extraction UI (nested extraction route, separate source/configuration/status steps, local PDF/DOCX/PPTX/OCR pipeline with persisted WorkManager job and atomic result store) and UI.9 Extraction review UI wiring (nested review route from extraction results, review-session bootstrap from stored Document IR, P3.2 source preview for PDF originals, processed-variant honesty note and existing atomic autosave) and UI.10 AI and provider settings UI (minimal Settings overview with Appearance and AI & Providers, encrypted multi-key management, dynamic model discovery with labelled manual fallback, global defaults/task overrides, persisted request limits and honest no-provider state because no provider adapter is registered) and UI.11 Settings reorganization (categorized `Personalization`/`Optional AI` overview listing only backed sections, plus Appearance theme/dynamic color/icon/shape/motion with isolated live preview and Apply/Cancel/Reset). Not yet built: document loading/persistence into the editor, P3.9 autosave hosting in the workspace, project-document linking, applied review-to-IR or export flow, shape/chart/page toolbar contexts, planned formatting/table/crop controls, remaining settings categories (Language, Editor, Storage, OCR, Backup, Cache, Privacy, About), AI provider adapters/network clients and live health/usage history, backup and launcher/device runtime verification; shape/chart editor screens remain unwired and AI task entry points remain absent from documents. UI.12 remains planned. See `docs/specs/UI_REDESIGN_PLAN.md`, `docs/STATUS.md` and `docs/ROADMAP.md`.

## UI/UX direction (partially implemented through UI.6; later routes pending)
- Primary destinations are limited to Home, Documents, Projects and Settings; document extraction, review, editing and export live in a nested workspace under Documents.
- The editor is one unified portrait workspace where text, tables, images/figures, equations, shapes, charts and page layout coexist with a single selection-aware contextual toolbar and expandable properties.
- Bottom sheets are for short contextual choices, dialogs for short confirmations/single-value prompts, and dedicated screens or panels for complex workflows.
- Existing Material 3/Material 3 Expressive color, typography, shape and dynamic-color behavior is preserved. The redesign improves information architecture, hierarchy, interaction consistency and component reuse rather than changing the visual identity.
- Future features have documented navigation/interaction placements but screens are built only when their underlying capability exists. See `docs/specs/MOBILE_NAVIGATION.md`, `DOCUMENT_EDITOR_UX.md`, `CONTEXTUAL_TOOLBARS.md`, `SHEET_DIALOG_USAGE.md` and `UI_COMPONENT_GUIDELINES.md`.

## Product decisions
| Area | Decision |
|---|---|
| Reconstruction | Balanced fidelity: preserve source and structure; editable where feasible |
| Editor | Hybrid block/flow editor plus fixed-page/object canvas |
| AI | Optional BYOK multi-provider |
| Storage | Local-first now; cloud-ready interfaces later |
| Language | English and Myanmar UI; Unicode-first editing |
| OCR | Built-in/default supported packs plus downloadable language packs |
| Presentation | Advanced PPTX import/reconstruction/export |
| Visualizations | Editable charts and diagrams |
| Privacy | Explicit user control over files and AI data transfer |
| Design | Material 3 Expressive throughout |

## Primary user journeys
1. Import file → inspect detected format → choose extraction options → process → review detected elements → reconstruct → edit → export.
2. Open existing project → edit text/table/figure/equation/shape/chart → autosave → recover after process death.
3. Configure AI provider/key optionally → fetch model catalog → select global defaults → override provider/model for a task → preview request scope → execute → review/accept/reject.
4. Configure theme, palette, shape, motion, language, fonts, storage paths, cache and backup/restore.
5. Download an OCR language pack → verify → install → use offline → update/remove pack.

## Supported input targets
PDF, DOCX, PPTX, PNG, JPG/JPEG, WEBP, TIFF, TXT, RTF, HTML, Markdown. XLSX/ODT/ODP/EPUB are future candidates, not initial commitments.

## Real-world document conditions
The app must handle imperfect real-world inputs, not only clean digital files:
- low-resolution, blurry, motion-blurred, noisy, compressed, low-light or overexposed images
- uneven lighting, shadows, reflections, faded or low-contrast text
- tilted, rotated, perspective-distorted, curved or book-bound camera captures
- background objects, partial pages and irregular frames
- misaligned layouts, broken borders, overlapping content, irregular columns and spacing
- borderless tables, merged/split cells, incomplete diagrams and mixed layouts
- handwritten notes, numbers, symbols and mathematical expressions mixed with print
- Burmese/English mixed content, other supported scripts, equations, charts and annotations

## Extraction and correction
- Use adaptive, non-destructive preprocessing selected from measured quality; preserve originals and record provenance.
- Use replaceable, capability-based engines for quality assessment, preprocessing, layout, printed OCR, handwriting, tables, math and figures.
- Keep raw and normalized text, source mapping, extraction method and confidence.
- Distinguish detected, recognized, reconstructed, inferred, uncertain and missing content; never silently invent content.
- Provide human-in-the-loop review and correction before final reconstruction, with low-confidence highlighting and original/processed comparison.
- Burmese and handwriting support requires dedicated benchmarking; do not claim parity with printed English OCR.

## Output targets
PDF, DOCX, PPTX, HTML, Markdown, SVG for supported vector objects, CSV/XLSX for table/chart data, and PNG for selected visual assets.

## Product quality goals
- Core import/edit/export workflows work without network or AI setup.
- Preserve original file and unsupported parts wherever feasible.
- Make extraction uncertainty visible.
- Avoid main-thread work and unbounded memory usage.
- Consistent Material 3 Expressive interaction and visual language.
- No silent AI upload or provider switching.
- English and Myanmar UI, with Unicode-safe text editing.
