# P0.11 OCR before/after comparison

- Engine: Tesseract.js WASM, `mya+eng`, `psm 6`, `tessdata_fast`.
- Host: Windows desktop, Node v24.21.0
- Variants: grey preprocessing plan from the Kotlin spike; no binary variant passed to Tesseract.
- CER is NFC-normalized and whitespace-free.

| Sample | Degradation | Before CER | After CER | Delta | Ops |
|---|---|---:|---:|---:|---|
| `clean` | clean | 13.0% | 17.3% | +4.3 pp | none |
| `shadow` | illumination | 63.0% | 59.6% | -3.4 pp | ILLUMINATION_NORMALIZATION|CONTRAST_STRETCH |
| `glare` | glare | 17.3% | 16.3% | -1.0 pp | CONTRAST_STRETCH |
| `low_contrast` | low_contrast | 13.9% | 18.3% | +4.3 pp | CONTRAST_STRETCH |
| `noise_jpeg` | compression_noise | 25.5% | 18.3% | -7.2 pp | MEDIAN_DENOISE |
| `blur_gauss` | blur | 9.6% | 10.6% | +1.0 pp | CONTRAST_STRETCH|UNSHARP_MASK |
| `blur_motion` | motion_blur | 13.5% | 13.5% | +0.0 pp | CONTRAST_STRETCH |
| `rotated_4deg` | rotation | 16.3% | 16.3% | +0.0 pp | DESKEW|CONTRAST_STRETCH |
| `lowres` | low_resolution | 13.0% | 6.2% | -6.7 pp | none |
| `perspective` | perspective | 16.8% | 20.2% | +3.4 pp | DESKEW |

**Mean CER:** 20.2% before -> 19.7% after (-0.5 pp).
**Samples:** 4 improved, 4 worsened, 2 unchanged.

| Sample | Before conf | After conf | Before ms | After ms |
|---|---:|---:|---:|---:|
| `clean` | 80.0% | 77.0% | 1292 | 1098 |
| `shadow` | 81.0% | 58.0% | 269 | 1881 |
| `glare` | 80.0% | 81.0% | 1290 | 1270 |
| `low_contrast` | 78.0% | 79.0% | 1184 | 1284 |
| `noise_jpeg` | 61.0% | 76.0% | 1797 | 1453 |
| `blur_gauss` | 84.0% | 79.0% | 3579 | 858 |
| `blur_motion` | 82.0% | 81.0% | 1303 | 985 |
| `rotated_4deg` | 77.0% | 80.0% | 994 | 1326 |
| `lowres` | 75.0% | 83.0% | 756 | 883 |
| `perspective` | 70.0% | 77.0% | 1366 | 1221 |

Timings are desktop WASM wall times including decoding; not Android measurements.
