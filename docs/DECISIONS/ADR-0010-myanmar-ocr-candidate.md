# ADR-0010: Myanmar OCR engine candidate for P2.7 (P0.8)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.8 must determine whether printed Myanmar OCR is feasible offline and which engine/model P2.7
should prototype. The app is local-first, minSdk 26, and must keep recognition engines replaceable
behind capability contracts. Myanmar is a low-resource script with stacked consonants, medials and
combining marks; accuracy parity with English must not be assumed. The benchmark is recorded in
`docs/spikes/MYANMAR_OCR_FEASIBILITY.md`.

## Decision
1. **Use Tesseract 5 LSTM as the P2.7 on-device candidate**, via Apache-2.0 Tesseract4Android 4.9.0
   (Tesseract 5.5.1) with `tessdata_fast/mya` (4.64 MB) and `eng` (4.11 MB) for mixed text. This is
   the only maintained, ready-made offline Myanmar recognizer found.
2. **Do not add Tesseract4Android or any OCR dependency in P0.8.** No UI, model-pack manager,
   caching, cancellation or app wiring is added. P2.7 owns the dependency, ABI packaging, model
   download/verification and WorkManager integration.
3. **Do not claim Myanmar OCR support from this benchmark.** The measured synthetic-corpus mean was
   30.8% CER (printed Myanmar, fast model, desktop WASM), with spurious mark lines and
   uncalibrated confidence. A provisional P2.7 gate is median CER <= 10% on usable real-world
   printed samples plus mandatory review of low-confidence output; handwriting remains a separate
   benchmark-gated task (P0.13/P2.13).
4. **Reject ML Kit Text Recognition v2, PaddleOCR/PP-OCR and EasyOCR for Myanmar.** ML Kit's
   recognition scripts exclude Myanmar; PaddleOCR's language/model routing and EasyOCR's model
   groups do not include Burmese. ML Kit language identification listing `my` does not imply text
   recognition.
5. **Treat preprocessing as an open variable, not a fixed recipe.** P0.11/P2.9 must compare
   deskew, mark-preserving denoise, upscale and contrast variants on real data. The synthetic blur
   result is not sufficient evidence to blur real documents.
6. **Preserve reviewability.** P2.7 must retain raw engine text, bounding boxes, confidence and
   alternatives, and must never auto-commit uncertain OCR output. Cloud OCR stays opt-in and
   outside the initial local-first release; a custom-trained recognizer is the fallback if
   Tesseract fails the real-world gate.

## Consequences
- The app gains a viable offline path without a licensing or network dependency, at the cost of
  bundling native libraries and a 4.64 MB (plus optional 4.11 MB) model pack.
- Myanmar support remains explicitly provisional until a real-world corpus meets the P2.7 gate;
  product messaging must not imply Myanmar parity with English.
- The benchmark harness and corpus remain in `tools/ocr_bench/` for repeatability and future engine
  comparisons. They are not shipped in the APK.
- `tessdata_best` was not scored because the WASM build could not initialize it; native Tesseract on
  Android must be measured before choosing between fast and best packs.

## Verification
- 10 synthetic samples and 20 Tesseract.js recognitions across four configurations; results under
  `tools/ocr_bench/results/`.
- English control 0.0% CER; Myanmar fast model 30.8% mean CER over nine samples; `mya+eng` 14.0% CER
  on the single mixed sample.
- No production code or dependency changed; no private documents or keys used.
