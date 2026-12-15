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
P0.11 implements a pure-Kotlin quality assessor under `com.universaldocumentstudio.app.spike.image` that computes contrast, relative sharpness, background-region noise, illumination spread and uniformity, ink coverage, skew and a coarse grade with named reasons. Thresholds are provisional and calibrated only on the synthetic corpus; glare and perspective are explicitly not detected.

## Implementation status (P2.9)
P2.9 adds the production Compose-free `DocumentQualityEngine`/`DocumentQualityAssessor` boundary in `domain.preprocess` and `SignalDocumentQualityEngine` in `data.preprocess` (`signal-document-quality` v1). The engine measures width/height, mean luma, luma contrast, Laplacian variance, relative sharpness, background-region noise sigma, illumination spread/uniformity, ink coverage and skew, emits a coarse `GOOD`/`USABLE`/`DEGRADED`/`POOR`/`UNREADABLE` grade with named `QualityReason` values, and records engine id/version/timestamp. Thresholds are configurable per request through `DocumentQualityThresholds` but remain provisional defaults ported from P0.11 and calibrated only on the synthetic corpus. `DocumentQualityReport.unsupportedSignals` explicitly lists glare/reflection, perspective/curvature, document boundary, effective text height, script/handwriting, content-type and calibrated-confidence capabilities the engine does not provide; no quality percentage or confidence score is fabricated. The coordinator validates local-file bounds, rejects oversized images before decode, runs off the main thread with cooperative cancellation and returns typed success/unsupported/failure outcomes. All 10 committed P0.11 corpus samples match their expected grades and reasons in host tests; real-data calibration, on-device runtime/memory and production UI remain later work (ADR-0031).
