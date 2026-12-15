# Adaptive Image Preprocessing Specification

## Purpose
Improve recognition input quality without destroying source information. Preprocessing is selected from measured document quality, not applied as a fixed filter chain.

## Supported real-world conditions
- Low/high resolution, blur, motion blur, noise, compression artifacts.
- Low light, overexposure, uneven illumination, shadows, reflections.
- Faded or low-contrast text.
- Tilt, rotation, perspective distortion, curved or book-bound pages.
- Background objects, non-document regions, partial capture and irregular frames.
- Mixed printed/handwritten content, mixed Burmese/English and other scripts.

## Pipeline stages
Each stage is a replaceable component with explicit inputs, outputs, parameters and cancellation support:
1. Orientation detection and rotation normalization.
2. Document boundary detection and background/subject separation.
3. Crop with safe margin; retain the uncropped source.
4. Deskew and perspective correction.
5. Page dewarping where feasible; mark residual curvature.
6. Illumination and shadow normalization.
7. Contrast/brightness adjustment within safe limits.
8. Noise reduction and compression-artifact reduction.
9. Adaptive thresholding/binarization for recognition variants only.
10. Resolution enhancement only when supported by evidence.
11. Region-specific preprocessing for text, handwriting, tables, figures and math.

## Strategy selection
- A preprocessing planner reads quality signals and content analysis first.
- Each operation has a precondition, expected benefit, risk and cost.
- The planner selects the smallest set of operations likely to help; avoid destructive combinations.
- Region-specific variants may differ from the page-level variant.
- Record why each operation was chosen, its parameters and the engine version.

## Non-destructive asset model
- The original source is immutable and never overwritten.
- Store each processed variant separately with a stable variant ID.
- Variants carry: source asset ID, operations, parameters, engine/version, timestamp, dimensions, color space and checksum.
- Derived previews and recognition inputs are cacheable/regenerable; source files are not.

## Output and IR integration
- Preserve mapping from processed coordinates back to the original source.
- Store the original source page, bounding boxes and the variant used for each extraction.
- Do not replace raw recognition output with a processed-only result.

## Performance and safety
- Run off the main thread with cooperative cancellation.
- Bound bitmap memory; downsample for screen preview only.
- Never claim that preprocessing restores information that was not captured.
- Report unrecoverable blur/clipping/low resolution rather than fabricating detail.

## Testing and benchmarking
- Test synthetic degradations: blur, noise, rotation, perspective, shadows, low contrast, compression.
- Measure recognition improvement, runtime, peak memory and failure cases per device class.
- Keep a documented benchmark corpus; do not commit private documents.
- Evaluate licenses and Android support before adopting OpenCV or another processing library.

## Implementation status (P0.11)
P0.11 adds a pure-Kotlin, host-JVM quality assessor and signal-gated preprocessing planner under `com.universaldocumentstudio.app.spike.image`, plus a reproducible degraded-image corpus and a desktop OCR before/after comparison. Implementation status for production is P2.9 below; thresholds remain provisional and calibrated only on the synthetic corpus.

## Implementation status (P2.9)
P2.9 adds the production, Compose-free contracts in `domain.preprocess` and concrete adapters in `data.preprocess`. `DocumentQualityAssessor`/`LocalDocumentQualityAssessor` and `ImagePreprocessor`/`LocalImagePreprocessor` validate local files, run off the main thread with cooperative cancellation that reads the coroutine job state, enforce image/output caps and never modify the source. `SignalPreprocessingPlanner` selects at most one instance of the canonical operations `DESKEW` (bounded to +/-8 degrees; larger skew is skipped), `ILLUMINATION_NORMALIZATION`, `MEDIAN_DENOISE`, `CONTRAST_STRETCH` and `UNSHARP_MASK`, records a reason for every planned and skipped operation, and recommends Sauvola binarization only for low-contrast input. `LumaPreprocessingEngine` applies pure immutable operations (bilinear rotation, block illumination normalization, 3x3 median denoise, percentile stretch, box unsharp mask and rolling-window Sauvola), always produces a grey `LUMA_8` variant with deterministic ID, source/output SHA-256, parameters and provenance, and produces a recognition-only `BINARY_8` variant exactly when the plan requests one. `AndroidBitmapPreprocessImageDecoder` probes dimensions before allocation, extracts Rec. 601 luma and recycles bitmaps. Orientation/boundary detection, perspective/dewarp, upscaling, region-specific variants and calibrated benefit prediction are explicit unsupported features. There is still no production preprocessing UI, persistence/queueing, OCR pipeline wiring or OCR-benefit measurement, and the thresholds/rules are validated only against the synthetic P0.11 corpus. See ADR-0031 for decisions and limits.
