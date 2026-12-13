# OCR and Handwriting Recognition Specification

## Principle
Recognition is modular and capability-based. Do not couple the product to one OCR library or one AI model.

## Engine contracts
- `PrintedOcrEngine`: printed text, bounding boxes, script/language, confidence.
- `HandwritingRecognitionEngine`: handwriting regions, alternatives, confidence.
- `LayoutAnalyzer`: supplies regions and reading order to recognition.
- `TableRecognitionEngine`: table cells and structure.
- `MathRecognitionEngine`: expressions and symbols.
- Engines declare supported scripts, languages, input formats, offline capability, license, model size and device requirements.

## Recognition output
For each recognized element retain:
- raw engine output
- normalized text
- bounding box(es) in original and processed coordinates
- source page and region ID
- script/language hypothesis
- confidence and alternatives where supported
- engine ID, version, model/pack version and preprocessing variant used
- extraction method: native text, printed OCR, handwriting OCR, reconstructed, inferred, manual

## Mixed content
- Burmese and English may appear in the same line, table cell or region.
- Support script/language detection; never transliterate or "correct" content silently.
- Preserve combining marks, stacked characters, ZWSP and other Unicode controls required by Myanmar text.
- Do not split or concatenate translated sentence fragments in UI or output.

## Language packs and models
- Model packs are local, versioned, checksummed and license-reviewed.
- Unsupported languages show a download flow; do not pretend they work by default.
- Pack metadata includes language/script, engine compatibility, size, checksum, source, license and minimum app version.
- OCR must not upload document images without explicit user action.

## Myanmar and handwriting
- Burmese printed OCR and handwriting require dedicated feasibility testing and benchmarking.
- Do not assume accuracy parity with printed English OCR.
- Benchmark stacked characters, combining marks, mixed script, low resolution, rotation, tables and columns.
- Handwriting support is benchmark-gated; low-confidence output must be reviewed.

## Failure handling
- Preserve unreadable/uncertain regions as flagged content, not invented words.
- Expose partial results and cancellation.
- Avoid automatically retrying uncertain paid AI requests; local engine retries must be bounded.
- Report engine unavailability separately from authentication, quota and network errors.

## Implementation status (P0.13)
No OCR or handwriting engine is integrated as of P0.13. P0.8 completed the printed-OCR benchmark: Tesseract 5 via Tesseract4Android 4.9.0 with `tessdata_fast/mya` (4.64 MB) is the only ready-made offline Myanmar candidate, and its desktop-WASM mean CER of 30.8% on a synthetic printed corpus is far from a shippable threshold. P0.13 measured handwriting on the desktop: TrOCR small handwritten reached 24.9% mean CER on 20 in-domain IAM English lines (only marginally better than a printed Tesseract control at 26.3%, winning 12/20 lines), and the printed `mya` model reached only 70.9% CER (psm 7) on one real Burmese sentence written by 20 BHSD writers. No Android-ready, permissively licensed Myanmar handwriting model was found; the strongest open candidate is PyTorch/CC BY-NC-SA with an author-reported 21.75% BHSD CER. Mixed print/handwriting remains unmeasured. No engine was adopted. Handwriting stays benchmark- and human-review-gated; integration is P2.13 and confidence calibration is P0.14 (see ADR-0010 and ADR-0014).
