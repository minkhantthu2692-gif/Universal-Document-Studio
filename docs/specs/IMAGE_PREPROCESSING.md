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

## Implementation status (P0.9)
No preprocessing implementation exists as of P0.9. The P0.8 OCR corpus applies fixed degradations to measure recognition sensitivity; it is not an adaptive pipeline, and no source image is modified. This specification defines the contract and acceptance criteria for P0.11 and P2.9.
