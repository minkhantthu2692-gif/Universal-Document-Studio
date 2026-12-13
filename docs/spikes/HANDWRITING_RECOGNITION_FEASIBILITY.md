# P0.13 — Handwriting Recognition Feasibility (Myanmar and mixed script)

- Date: 2026-12-14
- Device: none — host desktop only; no Android device/emulator attached, so every number here is a
  desktop measurement or a clearly labelled desk-research statement
- Corpora: 20 IAM English handwriting lines (local only) and one Burmese BHSD sentence (`NAT_01`)
  written by 20 writers (local only); only provenance and scores are committed
- Outcome: **no handwriting engine is adoptable now. English TrOCR small reaches 24.9% CER, barely
  better than a printed-OCR control (26.3%); the printed Myanmar `mya` model reads real Burmese
  handwriting at only 70.9% CER. No Android-ready, permissively licensed Myanmar handwriting model
  was found.**

## Scope

This task builds a reproducible handwriting harness, measures English and Burmese handwriting with
executable candidates, surveys the remaining candidates, and records accuracy, script coverage,
license and device cost. It does **not** add production handwriting UI, a recogniser, a model, a
dependency or a training pipeline, and it does not claim printed-OCR parity.

The task prompt asked for a "handwriting and mixed print/handwriting corpus". No public corpus with
aligned mixed print/handwriting line ground truth was identified within this task, so mixed
print/handwriting remains **unmeasured** and is stated as a gap rather than approximated.

## Corpora

| Corpus | Source | Sample | License handling |
|---|---|---|---|
| English handwriting | `Teklia/IAM-line` @ `fbdad97500ce54635c0d1ba306bf535cb40656cf`, `test`, offset 0 | 20 line images + transcriptions | HF card declares MIT; underlying IAM research terms; images/text stay in `.local/`, never committed |
| Burmese handwriting | `DatarrX/Burmese-Handwritten-Sentence-Dataset` @ `7e5b96a1743446e0639c92fdc391ae532964c5ae`, `train` | sentence `NAT_01` from `Writer01`..`Writer20` | CC BY 4.0; images/text stay in `.local/`, never committed |

The Burmese design holds one sentence constant across 20 writers so style variation is not confounded
with text difficulty. The sentence is 82 Myanmar code points after whitespace removal with only 6
whitespace tokens, so WER is a weak secondary signal there; CER is primary.

IAM lines are 128 px high, 524-3500 px wide, clean line crops. BHSD images are 99-467 px high,
716-3336 px wide phone-capture sentence crops.

## Measured results (desktop)

Produced by `tools/handwriting_spike/score_results.py` into `results/summary.md`. Machine: Windows
host, Node v24.21.0, Python 3.12.10. All engines run on the CPU; no GPU, NNAPI or Android runtime is
involved. Read latency as order-of-magnitude only.

### English handwriting (IAM, 20 lines)

| Run | Engine | Mean CER | Median CER | WER | Exact | Mean confidence | Mean latency |
|---|---|---:|---:|---:|---:|---:|---:|
| `eng_fast_psm7` | Tesseract `eng`, psm 7 (control) | 30.3% | 34.3% | 32.2% | 0/20 | 56% | 108 ms |
| `eng_fast_psm13` | Tesseract `eng`, psm 13 (control) | 26.3% | 24.3% | 27.8% | 0/20 | 56% | 103 ms |
| `trocr_small_handwritten_q8` | TrOCR small handwritten, q8 ONNX | **24.9%** | 23.0% | 25.9% | **1/20** | n/a | 2075 ms |

TrOCR beats the better Tesseract control on only **12 of 20 lines** (worse on 8), with a median CER
improvement of 4.2 percentage points. A dedicated handwriting model improves on the printed control
only marginally here, and both remain far from a usable threshold. The 24.9% CER is also in-domain:
TrOCR was trained on IAM, so this is not a cross-dataset generalisation estimate.

### Burmese handwriting (BHSD, one sentence, 20 writers)

| Run | Engine | Mean CER | Median CER | WER | Exact | Mean confidence | Mean latency |
|---|---|---:|---:|---:|---:|---:|---:|
| `mya_fast_psm7` | Tesseract `mya`, psm 7 (control) | **70.9%** | 75.6% | 70.9% | 0/20 | 28% | 155 ms |
| `mya_fast_psm13` | Tesseract `mya`, psm 13 (control) | 80.6% | 92.7% | 79.1% | 0/20 | 31% | 138 ms |

Failure modes on the psm 7 run: 2/20 outputs were empty and 8/20 emitted less than 20% of the
ground-truth length (truncated or partial reads); the best line was 34.2% CER and the worst 100%;
33 emitted characters were ASCII (stray Latin/digits). Mean confidence was 28% and is not calibrated:
some 55%-confidence lines still had 40-90% CER, so confidence cannot stand alone as a review trigger.
P0.8 measured the same `mya` model at 30.8% CER on synthetic **printed** Burmese; the two corpora and
page-segmentation settings differ, but the direction is clear: a printed model does not transfer to
handwriting.

### Timing

| Operation | Observed |
|---|---|
| Tesseract WASM, per line (eng/mya) | 35-324 ms; means 103-155 ms |
| TrOCR q8 CPU, per line | 1.5-2.8 s; mean 2075 ms |
| TrOCR model load | 1.6 s warm to 22.8 s cold/cache-verifying |

No Android CPU, thermal, memory, cold-start or battery number is claimed.

### Model size

| Artifact | Size | License |
|---|---:|---|
| TrOCR small q8 encoder + decoder ONNX | 60.66 MB | MIT (model card), revision `02bea33c` |
| TrOCR tokenizer | 4.29 MB | MIT (model card) |
| Tesseract `tessdata_fast/mya` | 4.64 MB | Apache-2.0 project; traineddata terms per upstream |

TrOCR runtime memory (ONNX Runtime arenas, KV cache, image preprocess buffers) was not measured.
The on-disk weight size alone makes TrOCR a large optional pack relative to the 9.0 MiB base APK.

## Candidate evaluation

**Measured** means this task executed it. **Desk-researched** means it was assessed from upstream
documentation and not run here. No Android memory, latency or size figure is invented.

| Candidate | Evidence | License | Android fit | Strengths | Gaps | Viability |
|---|---|---|---|---|---|---|
| Tesseract 5 (`mya`, `eng`) via Tesseract4Android | **measured** (desktop WASM) | Apache-2.0 wrapper | ready AAR + native libs, offline | small models, existing P0.8/P2.7 path | printed-only; 70.9% CER on Burmese handwriting, 26-30% on English handwriting | printed-OCR control only, not a handwriting engine |
| TrOCR small handwritten (ONNX q8) | **measured** (desktop CPU) | MIT (code/weights per model card) | ONNX Runtime Mobile/TFLite conversion required; no Android run here | real handwriting model, 24.9% CER in-domain | English-only; in-domain IAM; ~2 s/line desktop CPU; 60.7 MB; no Myanmar vocabulary | English research baseline only |
| `ethanhan12/burmese_line_level_ocr` (CRNN+CTC, PyTorch) | desk-researched | **CC BY-NC-SA 4.0** (non-commercial) | PyTorch `.pt`; ONNX export + Android runtime work unverified | author reports **21.75% CER on BHSD validation** and 19.4% on real receipt lines | non-commercial license blocks product use; not Android-ready; BHSD is in its training mix (in-domain); not reproduced here | strongest open Myanmar line model seen, but license and runtime gate it |
| ML Kit Digital Ink Recognition | desk-researched | Google ML Kit terms | Android SDK, offline, on-device | supports Burmese `my` and English; near-real-time ink recognition | consumes **stroke paths (`Ink`)**, not document images; cannot read existing handwriting photos/scans; ML Kit Text Recognition excludes Myanmar (P0.8) | optional write-on-screen note capture only |
| MyScript handwriting SDK | desk-researched | commercial/proprietary | native SDK | mature recognition, possible Myanmar support to verify | commercial agreement, binary size, cost and Myanmar coverage unverified | not adoptable without a commercial decision |
| Kraken / PaddleOCR / EasyOCR | desk-researched | mixed (Kraken/Paddle OCR permissive; EasyOCR Apache-2.0) | PyTorch-heavy; no verified Android path | trainable HTR stacks | Kraken is historical/manuscript-oriented with no known Myanmar pretrained model; PaddleOCR/EasyOCR publish no Burmese model (P0.8) | training experiments only |
| Custom TFLite/ONNX model trained on BHSD | desk-researched | BHSD is **CC BY 4.0**; writer-disjoint splits published | TFLite/ONNX Mobile once trained | BHSD has 2,850 sentence images from 54 writers and a writer-disjoint 1,900/300/500 split | training effort, model size, accuracy, Android latency and memory all unmeasured; needs legal review of derivative data/notices | plausible P2.13 path after a dedicated training and device benchmark |
| Cloud handwriting OCR (e.g. Google Cloud Vision) | desk-researched | cloud terms | network | strong handwriting/document text | sends document content off-device; conflicts with local-first default for core extraction | rejected for the initial release; optional future AI task only with scope consent |

## Script coverage

| Case | Status |
|---|---|
| English printed | measured in P0.8 (Tesseract, high accuracy on clean text) |
| English handwriting | **measured here**: TrOCR 24.9% CER, Tesseract control 26.3% (20 IAM lines) |
| Burmese printed | measured in P0.8: 30.8% CER on a synthetic corpus |
| Burmese handwriting (image) | **measured here**: printed `mya` model 70.9% CER (one sentence, 20 writers) |
| Burmese handwriting (trained model) | not measured; one non-commercial PyTorch model reports 21.75% CER on BHSD validation |
| Mixed Burmese/English handwriting | **unmeasured**; no aligned public corpus found in this task |
| Online ink (stylus/finger) | not measured; ML Kit Digital Ink supports `my`/`en` but only for drawn strokes |

## What must not be claimed

- **No handwriting support.** Neither measured engine is shippable, and no production UI or engine
  was added.
- **No Myanmar handwriting parity.** The only Myanmar number here is a printed model failing on
  handwriting (70.9% CER). It is not an accuracy claim for a handwriting model.
- **No universal accuracy.** The Burmese result is one sentence from 20 writers; the English result
  is 20 IAM lines with an in-domain model.
- **No mixed print/handwriting result.** That corpus was not built or measured.
- **No Android performance or memory claim.** Every latency is desktop CPU/WASM.
- **No calibrated confidence.** Tesseract confidence was uncalibrated on handwriting; TrOCR emits none.
- **No license verdict.** The notes above are review inputs, not legal approval.
- **No model or dependency adoption.** See ADR-0014.

## Recommendations

1. **Keep handwriting out of the initial release.** Preserve handwriting regions as images with a
   flag; do not fabricate text. Handwriting stays a benchmark-gated, human-in-the-loop capability.
2. **Gate P2.13 on a dedicated Myanmar handwriting benchmark** using the full BHSD writer-disjoint
   test split (not one sentence) plus real mixed-script scans, and define acceptance thresholds
   (e.g. CER and exact-match targets per script) before implementation.
3. **Do not extend TrOCR to Myanmar.** It is English-only and in-domain; keep it as an English
   research baseline, not a product candidate.
4. **Treat the CC BY-NC-SA CRNN as research evidence only.** Its author-reported 21.75% CER is the
   best open Myanmar signal seen, but the non-commercial license and PyTorch runtime block adoption.
   A product path needs a permissively licensed or in-house model, plausibly trained on CC BY 4.0
   BHSD with attribution and legal review.
5. **Separate online ink from image handwriting.** ML Kit Digital Ink could support a draw-on-screen
   note feature for `my`/`en`, but it reads strokes, not document images, and is not a solution for
   scanned handwriting.
6. **Benchmark on-device before any adoption.** Measure model size per ABI, cold load, peak PSS,
   per-line latency, cancellation and thermal behavior on target devices; the desktop numbers here
   are not a substitute.
7. **Do not calibrate a user-facing confidence score from engine output yet.** This reinforces
   P0.14: confidence must combine signals and be calibrated on real data.

## Reproduction

```powershell
cd tools/handwriting_spike
npm install --no-audit --no-fund
node fetch_iam_lines.js
node benchmark_tesseract.js
node benchmark_trocr.mjs
node fetch_bhsd_lines.js
node benchmark_burmese.js
python score_results.py
# Results: results/summary.md, results/summary_iam.json, results/summary_bhsd.json
```

The IAM and BHSD fetchers pin dataset revisions; the TrOCR runner pins the model revision. Raw engine
text, images, transcriptions and model files stay under `.local/` and are git-ignored.

## Verification

- Both fetchers completed against pinned dataset revisions and wrote committed provenance files with
  sample IDs, dimensions and SHA-256 but no text.
- 5 measured configurations (2 Tesseract `eng`, 2 Tesseract `mya`, 1 TrOCR) over 20+20 samples;
  TrOCR was re-run after pinning its model revision. Scores are reproducible from the committed
  scripts and pinned revisions/datasets.
- Scored summaries contain no sentence images or transcriptions.
- No Android device/emulator was attached; no on-device runtime, memory or rendering claim is made.
- No app code, manifest, dependency or production UI changed.
- Third-party images and transcriptions are not committed or redistributed; licenses and terms are
  recorded above and in `tools/handwriting_spike/BENCHMARK.md`.
