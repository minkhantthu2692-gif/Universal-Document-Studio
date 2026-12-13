# P0.13 handwriting benchmark harness

This directory holds the reproducible handwriting corpora fetchers, the Tesseract/TrOCR runners and
the scored summaries used by `docs/spikes/HANDWRITING_RECOGNITION_FEASIBILITY.md` and ADR-0014.

Nothing here is production code or wired into the Android app. `node_modules/`, `.local/` (downloaded
images, transcriptions, models, raw engine text) and `__pycache__/` are git-ignored. The committed
`results/` files contain scores only, never sentence images or transcriptions.

## Committed contents

| Path | Purpose |
|---|---|
| `fetch_iam_lines.js` | Downloads 20 fixed `Teklia/IAM-line` test rows into `.local/iam/`; writes `corpus/provenance.json` (no text) |
| `fetch_bhsd_lines.js` | Downloads the same Burmese sentence (`NAT_01`) from BHSD `Writer01`..`Writer20` into `.local/bhsd/`; writes `corpus/provenance_bhsd.json` (no text) |
| `benchmark_tesseract.js` | Printed-English control (`eng`, psm 7/13) on IAM lines → `.local/raw_tesseract.json` |
| `benchmark_burmese.js` | Printed-Myanmar control (`mya`, psm 7/13) on BHSD sentences → `.local/raw_burmese.json` |
| `benchmark_trocr.mjs` | TrOCR small handwritten (ONNX q8, Transformers.js, CPU) on IAM lines → `.local/raw_trocr.json` |
| `score_results.py` | CER/WER/latency scorer → `results/summary_iam.json`, `results/summary_bhsd.json`, `results/summary.md` |
| `corpus/provenance*.json` | Pinned dataset revision, split, sample IDs, dimensions and SHA-256 (no text) |
| `results/` | Per-sample error rates, latency and aggregate scores (no text) |

## Datasets

| Dataset | Revision | Split / sample | License note |
|---|---|---|---|
| `Teklia/IAM-line` | `fbdad97500ce54635c0d1ba306bf535cb40656cf` | `test`, 20 rows, offset 0 | HF card declares MIT; the underlying IAM database has research-use terms, so images/transcriptions stay local and are not redistributed |
| `DatarrX/Burmese-Handwritten-Sentence-Dataset` | `7e5b96a1743446e0639c92fdc391ae532964c5ae` | `train`, sentence `NAT_01`, `Writer01`..`Writer20` | CC BY 4.0; images/transcriptions stay local and are not redistributed |

Holding one Burmese sentence constant across 20 writers isolates handwriting-style variation. The
20 IAM rows are a general line sample. Neither set is a substitute for the full BHSD test split or for
real scans; both are small feasibility samples.

## Engines and configurations

| Run id | Engine | Model | Configuration | Evidence |
|---|---|---|---|---|
| `eng_fast_psm7` | Tesseract 5 LSTM (tesseract.js WASM) | `tessdata_fast/eng` | psm 7 | measured |
| `eng_fast_psm13` | Tesseract 5 LSTM | `tessdata_fast/eng` | psm 13 | measured |
| `mya_fast_psm7` | Tesseract 5 LSTM | `tessdata_fast/mya` | psm 7 | measured |
| `mya_fast_psm13` | Tesseract 5 LSTM | `tessdata_fast/mya` | psm 13 | measured |
| `trocr_small_handwritten_q8` | TrOCR small handwritten (ONNX Runtime CPU via Transformers.js) | `Xenova/trocr-small-handwritten` @ `02bea33c`, q8 | greedy decode, CPU | measured |

Tesseract is a printed-text engine and is included as a **control**, not as a handwriting candidate.

### Measured model files

| File | Bytes | SHA-256 |
|---|---:|---|
| `encoder_model_quantized.onnx` | 23,082,942 | `2f29edbd925f8a49c9c7d1349895f960cf09d2efdc76fe23f957048d476e0d03` |
| `decoder_model_merged_quantized.onnx` | 40,527,613 | `51076aa396ab5939c4668db9de901ad51765094b4c05c4c8c1f8ae2012ba1e08` |
| `tokenizer.json` | 4,494,727 | `68bcb5468c854362a615f3d2ff6a5e4091a85f4c8198993ed9a30afe0b143737` |
| `tessdata_fast/mya.traineddata` | 4,640,561 | `02aa6c25cfe9e583fa7b5d4131eac948f962308983f0f397df077dea58212b03` |

TrOCR totals ~60.7 MB of ONNX weights plus 4.3 MB tokenizer; the `mya` model is 4.64 MB.

## Reproduce

Prerequisites: Node 24 + npm, Python 3.12, network access for the one-time dataset/model download.

```powershell
cd tools/handwriting_spike
npm install --no-audit --no-fund

# English lines + controls
node fetch_iam_lines.js
node benchmark_tesseract.js
node benchmark_trocr.mjs

# Burmese handwriting control
New-Item -ItemType Directory -Force .local\tessdata\fast | Out-Null
# mya.traineddata from tesseract-ocr/tessdata_fast (see the P0.8 harness for the download URL)
node fetch_bhsd_lines.js
node benchmark_burmese.js

python score_results.py
```

Measured tool versions: Node v24.21.0, npm 12.2.0, Python 3.12.10, `@huggingface/transformers`
4.3.2, `onnxruntime-node` 1.30.0, `tesseract.js` 7.0.0, `sharp` 0.35.6.

## Scored results

See `results/summary.md`. All numbers are desktop measurements (Windows host, Node 24); none is an
Android latency, memory or size claim.

## Caveats

- TrOCR was trained on IAM; the `test` split is held out but in-domain, so 24.9% CER is not a
  cross-dataset generalisation estimate.
- BHSD is real handwriting, but the scored slice is one sentence from 20 writers; 70.9% CER is a
  feasibility signal, not a universal Myanmar handwriting accuracy.
- Tesseract WASM timings include image decoding and are not comparable to native Android Tesseract.
- CER normalizes NFC and removes whitespace; WER uses whitespace tokens, which under-counts Burmese
  because Myanmar text rarely uses spaces.
- No preprocessing, layout routing or confidence calibration is applied.
