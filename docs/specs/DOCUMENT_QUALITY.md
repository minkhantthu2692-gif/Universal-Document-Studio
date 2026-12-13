# Document Quality Assessment Specification

## Purpose
Measure the input before choosing preprocessing, recognition engines and review priority. Quality assessment must expose uncertainty rather than silently guessing.

## Quality signals
- Pixel dimensions, aspect ratio and effective text height.
- Sharpness/blur and motion-blur indicators.
- Noise and compression-artifact estimates.
- Exposure, contrast, dynamic range, shadows and glare/reflection regions.
- Skew angle, perspective distortion and page curvature estimate.
- Document boundary confidence, clipping and partial-capture indicators.
- Text density, script/language mix, handwriting likelihood and layout complexity.
- Table/equation/figure presence and likely structural complexity.

## Quality result
A quality result is not a single opaque score. It contains:
- `overallGrade`: good / usable / degraded / poor / unreadable (with defined thresholds).
- Individual signal values and units.
- Detected degradation reasons.
- Recommended preprocessing strategy.
- Recommended recognition capabilities and confidence limits.
- Regions that are likely unreadable or clipped.
- Assessor engine ID, version and timestamp.

## Thresholds and configuration
- Thresholds are configurable by app version and benchmark evidence.
- Do not present a precise quality percentage as objective truth; present a grade and reasons.
- If quality is insufficient, tell the user what is wrong and offer rescan/re-capture or manual correction.
- Never reject a file solely because quality is low if the user wants to inspect or correct it manually.

## UI behavior
- Show quality summary in import/review flows when relevant.
- Highlight likely problematic regions.
- Distinguish "low confidence" from "not detected" and "missing".
- Keep diagnostics free of private document text.

## Testing
- Unit-test grade boundaries and degradation classification with synthetic and sampled inputs.
- Benchmark on low/mid-range devices for runtime and memory.
- Validate that quality assessment does not depend on network or AI.

## Implementation status (P0.11)
P0.11 implements a pure-Kotlin quality assessor under `com.universaldocumentstudio.app.spike.image` that computes contrast, relative sharpness, background-region noise, illumination spread and uniformity, ink coverage, skew and a coarse grade with named reasons. Thresholds are provisional and calibrated only on the synthetic corpus; glare and perspective are explicitly not detected. Acceptance criteria for P2.9 remain: real-data calibration, on-device runtime and memory, and production UI.
