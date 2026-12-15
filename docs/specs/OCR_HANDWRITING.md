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
No OCR or handwriting engine is integrated as of P0.13. P0.8 completed the printed-OCR benchmark: Tesseract 5 via Tesseract4Android 4.9.0 with `tessdata_fast/mya` (4.64 MB) is the only ready-made offline Myanmar candidate, and its desktop-WASM mean CER of 30.8% on a synthetic printed corpus is far from a shippable threshold. P0.13 measured handwriting on the desktop: TrOCR small handwritten reached 24.9% mean CER on 20 in-domain IAM English lines (only marginally better than a printed Tesseract control at 26.3%, winning 12/20 lines), and the printed `mya` model reached only 70.9% CER (psm 7) on one real Burmese sentence written by 20 BHSD writers. No Android-ready, permissively licensed Myanmar handwriting model was found; the strongest open candidate is PyTorch/CC BY-NC-SA with an author-reported 21.75% BHSD CER. Mixed print/handwriting remains unmeasured. No engine was adopted. Handwriting stays benchmark- and human-review-gated; P2.13 adds only a production contract and typed unsupported engine. Confidence calibration is P2.14 (see ADR-0010, ADR-0014 and ADR-0035).

## Implementation status (P2.6–P2.7)
P2.6 integrated the first native printed-OCR path: `data.ocr.tesseract.TesseractPrintedOcrEngine` (Tesseract4Android 4.9.0 / Tesseract 5.5.1, Apache-2.0) behind the Compose-free `domain.ocr` contract and `LocalPrintedOcrRecognizer`. It consumes only a verified payload from the P2.5 pack repository, maps `en`/`eng` to `eng`, enforces image, pixel, region and output caps, returns UTF-8 text with word/block boxes and percent confidence, and produces typed unsupported, pack-missing/corrupted and failure outcomes; it does not invent text or infer missing regions. Recognition runs off the main thread with cooperative cancellation and no network, cloud, downloader or AI call.

P2.7 extended the same path to Burmese: `my`/`mya` maps to Tesseract `mya`, and optional companion packs produce a combined specification such as `mya+eng` for mixed lines. Every companion is verified through the pack repository and a missing or tampered companion is reported, never silently dropped. New `OcrTextQuality`/`OcrTextDisposition` distinguishes `RECOGNIZED`, `LOW_CONFIDENCE`, `UNREADABLE` (blank) and `UNKNOWN_CONFIDENCE` with an explicitly uncalibrated review threshold, so unreadable or uncertain output is never treated as confident text. The page records companion pack provenance and preserves raw, normalized, boxed and confidence-bearing output.

Real handwriting recognition, layout/table/math recognition, preprocessing variants, human correction and a confidence review UI remain future work (P2.14/P2.15 and later tasks). No Android device was available, so on-device Burmese accuracy, speed, memory and confidence calibration are unmeasured; the committed printed-OCR corpus instrumented tests are written to skip without supplied `traineddata` and were not executed. The only Burmese printed-text quality evidence is the P0.8 desktop-WASM benchmark, which is not an Android claim.

## Implementation status (P2.13)
P2.13 adds a Compose-free handwriting contract and local coordinator, but no production script or
style is supported. `UnsupportedHandwritingRecognitionEngine` reports
`Unsupported(RECOGNIZER_NOT_IMPLEMENTED)` for all handwriting; it never emits text, alternatives
or confidence. Replaceable engines declare script/style capabilities. Text-bearing result states
distinguish `RECOGNIZED`/`LOW_CONFIDENCE` only when the engine reports a real score and
`UNKNOWN_CONFIDENCE` when it does not; `UNREADABLE` and `UNSUPPORTED` carry no text. Engine output
is bounded and carries the coordinator's source crop/page/region mapping and source-image SHA-256.
The source file remains caller-owned and is read-only by engine contract.

P0.13 remains the only handwriting evidence: 20 in-domain English IAM lines (TrOCR q8 mean CER
24.9%, beating the printed Tesseract control on 12/20) and one Burmese BHSD sentence across 20
writers (printed `mya` control mean CER 70.9%). The IAM images/transcriptions are not redistributed;
the BHSD images/transcriptions remain local under CC BY 4.0, with only provenance and scores
committed. Neither result qualifies a production engine. Mixed print/handwriting, handwriting-model
Myanmar recognition, calibration and Android/device accuracy, latency and memory are unmeasured.
P0.13 fixture ground truth is test metadata only and is never recognition output. No UI, printed-OCR
consumer, model/download flow, engine dependency or network path was added (ADR-0035).
