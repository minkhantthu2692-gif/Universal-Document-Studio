# P0.8 Myanmar OCR benchmark harness

This directory holds the reproducible synthetic corpus, the Tesseract feasibility runner and the
raw/summarized results used by `docs/spikes/MYANMAR_OCR_FEASIBILITY.md` and ADR-0010.

Nothing here is production code or wired into the Android app. Models, Node dependencies and the
Chrome/font render cache are git-ignored; the committed corpus is synthetic and contains no private
documents.

## Committed contents

| Path | Purpose |
|---|---|
| `generate_corpus.py` | Renders the corpus with headless Chrome (HarfBuzz shaping) and derives degraded variants with Pillow |
| `corpus/*.png` | 10 synthetic PNG samples |
| `corpus/metadata.json` | Ground truth, script, degradation and dimensions for each sample |
| `benchmark_tesseract.js` | Runs Tesseract LSTM (tesseract.js WASM) configurations and writes raw results |
| `score_results.py` | Computes NFC character error rate (CER) and whitespace WER; writes `results/summary.*` |
| `results/` | Raw engine output, per-sample scores and readable transcripts |

## Corpus

| Sample | Script | Degradation | What it probes |
|---|---|---|---|
| `clean_mm_large` | Myanmar | clean | Large clear print, 48 px |
| `clean_mixed` | Myanmar + English | clean | Mixed script and Myanmar digits |
| `clean_stacked` | Myanmar | clean | Stacked consonants, medials and vowel signs |
| `clean_english_control` | English | clean | Pipeline sanity baseline |
| `small_text` | Myanmar | small text | 22 px render |
| `lowres_150dpi` | Myanmar | low resolution | 50% downscale |
| `blur_motion` | Myanmar | blur | Gaussian blur radius 1.4 |
| `jpeg_noise` | Myanmar | compression/noise | JPEG q32 + 2% impulse noise |
| `rotated_3deg` | Myanmar | rotation | 3° rotation |
| `low_contrast` | Myanmar | low contrast | Text blended toward a grey background |

Ground truth uses spaces between phrases. CER removes whitespace after NFC normalization; WER uses
whitespace tokens. This is intentional because Tesseract inserts word breaks that are not present in
Myanmar text.

## Reproduce

Prerequisites: Python 3.12 with Pillow, Chrome, Node 20+, network access for the one-time model
download. The font is Noto Sans Myanmar (SIL OFL 1.1).

```bash
cd tools/ocr_bench
mkdir -p .local/fonts .local/tessdata/fast
# Noto Sans Myanmar from google/fonts; tessdata_fast from tesseract-ocr
curl -L -o .local/fonts/NotoSansMyanmar.ttf \
  'https://github.com/google/fonts/raw/main/ofl/notosansmyanmar/NotoSansMyanmar%5Bwdth,wght%5D.ttf'
curl -L -o .local/tessdata/fast/mya.traineddata \
  'https://github.com/tesseract-ocr/tessdata_fast/raw/main/mya.traineddata'
curl -L -o .local/tessdata/fast/eng.traineddata \
  'https://github.com/tesseract-ocr/tessdata_fast/raw/main/eng.traineddata'
npm install tesseract.js@7.0.0 --no-audit --no-fund
python generate_corpus.py
node benchmark_tesseract.js
python score_results.py
```

`tessdata_best` mya/eng were also downloaded for evaluation but did not initialize in this
tesseract.js build (`missing function: _ZN9tesseract13DotProductSSEEPKfS1_i`), so only
`tessdata_fast` is scored. Validate `tessdata_best` with native Tesseract on Android before using it.

## Measured model files

| File | Bytes | SHA-256 |
|---|---:|---|
| `tessdata_fast/mya.traineddata` | 4,640,561 | `02aa6c25cfe9e583fa7b5d4131eac948f962308983f0f397df077dea58212b03` |
| `tessdata_fast/eng.traineddata` | 4,113,088 | `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2` |
| `tessdata_best/mya.traineddata` (not scored) | 14,971,060 | — |
| `tessdata_best/eng.traineddata` (not scored) | 15,400,601 | — |

## Caveats

- Desktop Windows/Node WASM run. Latency and memory are **not** Android measurements.
- Synthetic single-font corpus rendered by Chrome; not a substitute for real scans, multiple fonts,
  handwriting, tables or camera captures.
- CER/WER are corpus-scoped, not universal accuracy claims.
- No preprocessing, orientation correction, layout analysis or confidence calibration is applied.
