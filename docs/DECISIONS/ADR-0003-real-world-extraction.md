# ADR-0003: Real-World Extraction Architecture

- Status: Accepted
- Date: 2026-12-13

## Context
Source documents are frequently imperfect: blurred or low-resolution captures, uneven lighting, perspective distortion, curved pages, irregular and borderless layouts, handwriting, mixed Burmese/English text, equations, charts and partial captures. A single OCR library or AI model cannot cover these conditions reliably, and recognition certainty varies by script and content type.

## Decisions
1. Treat the original source as immutable. Processing produces separate, provenance-tracked variants; no filter chain overwrites the source.
2. Select preprocessing adaptively from measured quality signals rather than applying every filter.
3. Define replaceable, capability-based contracts for quality assessment, preprocessing, layout analysis, printed OCR, handwriting, tables, math and figures.
4. Route recognition per region using quality, script/language, content type, offline availability, licensing, device performance, user choice and benchmark evidence. Do not silently switch engines/providers.
5. Record content provenance (detected, recognized, reconstructed, inferred, uncertain, missing, user-corrected) and confidence. Never invent missing content.
6. Require human-in-the-loop review and correction before final reconstruction; surface low-confidence regions and preserve original/processed comparison.
7. Gate Burmese OCR and handwriting support on documented, reproducible benchmarks. Do not claim parity with printed English.
8. Keep core extraction offline-capable and AI optional.

## Consequences
- More interfaces and provenance data, but replaceable engines and honest uncertainty.
- Some real-world documents will require user correction or remain partially preserved.
- Additional benchmark corpus and device profiling work is required before support claims.
- The extraction engine is not implemented during P0.1; this ADR defines the boundaries for P0.11-P0.15 and P2.9-P2.16.

## References
- `docs/specs/IMAGE_PREPROCESSING.md`
- `docs/specs/DOCUMENT_QUALITY.md`
- `docs/specs/OCR_HANDWRITING.md`
- `docs/specs/LAYOUT_ANALYSIS.md`
- `docs/specs/TABLE_FIGURE_EXTRACTION.md`
- `docs/specs/CONFIDENCE_UNCERTAINTY.md`
- `docs/specs/HUMAN_CORRECTION.md`
- `docs/specs/EXTRACTION_BENCHMARKING.md`
