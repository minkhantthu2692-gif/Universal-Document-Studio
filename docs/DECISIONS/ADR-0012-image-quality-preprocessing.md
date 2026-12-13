# ADR-0012: Adaptive preprocessing and quality assessment (P0.11)

- Status: Accepted
- Date: 2026-12-13

## Context

P0.11 had to determine whether document quality can be measured before recognition, whether
adaptive preprocessing can be selected from those measurements, and which operations help or hurt.
The work is recorded in `docs/spikes/IMAGE_PREPROCESSING_FEASIBILITY.md`. The product constraints
that govern it are `docs/specs/IMAGE_PREPROCESSING.md` and `docs/specs/DOCUMENT_QUALITY.md`:
original sources are immutable, preprocessing is selected from measured quality, no blanket filter
chain, no information is fabricated, and OpenCV or another library is not adopted without license
and size review.

## Decision

1. **Quality is measured before recognition.** The spike computes contrast, relative sharpness,
   background-region noise, illumination spread and uniformity, ink coverage, skew and a coarse
   grade (`GOOD`/`USABLE`/`DEGRADED`/`POOR`/`UNREADABLE`) plus named reasons. It deliberately
   does not score glare or perspective: a specular highlight and plain white paper share the same
   luma histogram, and perspective is not separable from skew by a projection profile.
2. **Preprocessing is signal-gated, not a fixed recipe.** A planner selects the smallest set of
   operations whose preconditions the signals satisfy, records a reason and parameters for every
   selected and skipped step, and refuses combinations without evidence (unsharp when noisy,
   stretch on already-high contrast, rotation beyond 8 degrees). Operations run in the order
   deskew, illumination normalisation, denoise, contrast stretch, unsharp.
3. **Operations are non-destructive and explicit.** Each operation returns a new image; the source
   is never overwritten. A Sauvola variant is produced only for recognition input, never for
   preview or export, because it destroys anti-aliasing and grey marks.
4. **No upscaling and no perspective claim.** The spike found no evidence that interpolation
   restores text height; perspective is not corrected, only mean skew is.
5. **No image-processing library is adopted.** OpenCV Android (4.x, Apache-2.0, roughly 20 MB
   per ABI) and the alternatives (boofcv, renderscript) were desk-reviewed and deferred: the
   operations above are simple enough to own for now, and the corpus is too small to justify a
   native dependency and its ABI packaging. Revisit if P2.9 needs dewarping, super-resolution or
   page-boundary detection beyond what pure Kotlin can do.
6. **Thresholds are provisional.** They are calibrated on the 10-sample synthetic corpus only;
   P2.9 must re-calibrate against real captures before shipping, and must not present a precise
   quality percentage as objective truth.
7. **The engine stays replaceable.** The assessor and planner are behind the contracts in
   `docs/specs/DOCUMENT_QUALITY.md` and `IMAGE_PREPROCESSING.md`; they are not coupled to
   Tesseract or any recognizer.

## Consequences

- The app gains a measurable, explainable quality/preprocessing layer with no new dependency and
  no APK size change.
- The synthetic-corpus OCR result is mixed: mean CER moves from 20.2% to 19.7%. Denoise helps
  JPEG noise (-7.2 pp) and downscaling helps low resolution (-6.7 pp); illumination normalisation
  helps shadows (-3.4 pp) but costs processing time (1.9 s). Contrast stretching on already-good
  text and rotation correction do not help Tesseract and can hurt (clean +4.3 pp, low contrast
  +4.3 pp, perspective +3.4 pp, blur +1.0 pp).
- The planner must therefore stay conservative: do nothing on `GOOD` input, and thresholds must be
  validated on real captures before P2.9 enables automatic application.
- Thresholds, glare detection, perspective correction and on-device runtime remain open.

## Verification

- 19 JVM unit tests in `PreprocessingSpikeTest` pass (signals, operations, planner, pipeline).
- Host corpus benchmark: 10 images, signals CSV, grey and binary variants, per-image timing CSV.
- Desktop OCR: Tesseract.js `mya+eng`, `psm 6`, `tessdata_fast`, 20 recognitions; results in
  `tools/preprocess_spike/results/`.
- No app code, dependency, manifest or UI changed beyond the spike package; `:app:testDebugUnitTest`
  passes (142 tests, 0 failures). No Android device measurement was made.
- No private documents or keys were used or committed.
