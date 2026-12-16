# ADR-0039: IR normalization and source mapping (P3.1)

- Status: Accepted
- Date: 2026-12-16
- Related: ADR-0005, ADR-0036, ADR-0037, `docs/specs/DOCUMENT_IR.md`,
  `docs/ARCHITECTURE.md`

## Context

Phase 2 produced separate extraction results: native PDF text and geometry, printed OCR pages,
layout analysis pages and Document IR from DOCX/PPTX importers. Architecture pipeline step 8
requires one versioned IR that preserves raw text, source coordinates, extraction method and
confidence. Before P3.1 there was no production normalization layer that consumed these results as
IR, and no report of unmapped content or missing geometry/confidence.

## Decision

1. **Add a Compose-free `domain.normalize` layer with pure normalizers.** `IrNormalizer` normalizes
   existing Document IR; `PdfTextNormalizer`, `PrintedOcrNormalizer` and `LayoutNormalizer` convert
   their respective extraction models. No Android UI, storage, dependency or Room schema is added.
2. **Normalize only safe ordering metadata on existing IR.** Sections and elements are stable-sorted
   by existing `order` then source order and receive contiguous zero-based orders. Sections, pages,
   elements, payloads, IDs, bounds, source mappings, confidence, provenance, extensions and
   revision metadata are otherwise copied unchanged. Structural input issues and duplicate page
   indices fail closed with validator issues instead of being repaired by guessing.
3. **Adapters map source coordinates and units without conversion.** PDF runs become fixed-layout
   paragraphs with point bounds where the platform exposed them, raw text, page part and the hidden
   platform extraction method in extensions; absent geometry stays null. OCR blocks become
   recognized paragraphs with pixel bounds, raw block text, normalized plain text and mapped
   confidence; page raw/normalized text, word boxes/confidence, mean confidence, engine, packs,
   preprocessing and companion packs are retained in mappings or extensions. Layout regions become
   text-free `UNKNOWN` elements (reconstructed, raster fallback) with pixel bounds, hierarchy,
   region role, reading order, line geometry, diagnostics and unsupported features retained.
4. **Preserve missing or unknown evidence explicitly.** Missing geometry and unknown confidence are
   never synthesized. PDF pages omitted by an extraction cap are not created as empty pages. OCR
   confidence keeps its original scale and `Unknown` stays unknown; layout regions never carry
   invented text or payloads.
5. **Report normalization results and index source mappings.** Every outcome is `Success` with a
   normalized document and `NormalizationReport`, or `Failure` with a typed reason and validation
   issues. The report gives mapped/unmapped element IDs, counts of elements without bounds or known
   confidence, deterministic order adjustments, typed diagnostics (truncated/missing PDF pages,
   source mappings to unknown pages) and a `SourceMappingIndex` for element and uncertainty-region
   mappings by owner, page, method, source kind and package part. Diagnostics carry no document
   text.

## Consequences

- Normalization is deterministic, idempotent for existing IR and preserves unknown extensions; IR
  JSON round-trips without a schema change (v2 remains current).
- Adapter output is validated with `DocumentIrValidator` before success is returned.
- The layer does not stitch separate extraction results into one document, resolve overlaps, merge
  OCR text with layout regions, render pages, edit content or wire review UI. Combined-document
  assembly and source-page rendering remain later tasks.
- No device/emulator, real-world OCR/PDF accuracy or full-suite pass is claimed.
