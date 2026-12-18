# Product Brief

## Product vision
A native Android studio that extracts structured content from PDF, DOCX, PPTX and image documents, reconstructs it into editable document projects, supports hybrid flow/page editing, and exports to common formats. AI is an optional BYOK enhancement, never a requirement for core functionality.

**Implementation status (2026-12-19):** Phase 0-3 are complete (P3.1-P3.9 complete, Phase 4 next). Real foundations exist for Material 3 tokens, Document IR v2, SAF intake and local projects, native extraction/OCR/layout/preprocess contracts and engines, normalization, a page-render/virtualization layer (no Compose viewer yet), a host-tested review/correction surface (not yet wired to navigation), persisted settings (not yet applied to the theme), in-memory rich-text/table/image editor screens plus unwired in-memory equation (text-only preview), shape/diagram (model-drawn preview) and chart (model-drawn preview) editor screens, and a shared command history with typing coalescing plus a file-backed draft autosave/recovery session (tested, not yet wired to the sample screens). Export, AI, settings UI, backup, document loading, autosave UI wiring and the target UI architecture are not built. A UI/UX audit and redesign specification (ADR-0044) defines the four-destination navigation, nested document workspace, unified editor, contextual toolbars and prioritized UI.1-UI.12 implementation plan; UI.1 introduced the shared `ui.components` screen/state/list-card foundation, UI.2 implemented the four-destination shell (Home, Documents, Projects, Settings) with nested sample editors under Documents and per-destination state preservation, and UI.3 cleaned up Home to real-data quick import, recent documents and recent projects with honest states. UI.4-UI.12 remain planned. See `docs/specs/UI_REDESIGN_PLAN.md`, `docs/STATUS.md` and `docs/ROADMAP.md`.

## UI/UX direction (target, not yet implemented)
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
