# ADR-0014: Handwriting recognition feasibility (P0.13)

- Status: Accepted
- Date: 2026-12-14

## Context

P0.13 had to determine whether any Android-compatible handwriting recogniser can be adopted for
English or Myanmar, and what accuracy, script coverage, license and device cost would be involved.
The measurements and candidate survey are in `docs/spikes/HANDWRITING_RECOGNITION_FEASIBILITY.md`.
The governing constraints are `docs/specs/OCR_HANDWRITING.md` and ADR-0003: never assume printed-OCR
parity, benchmark before claiming support, keep engines replaceable, preserve uncertain content
instead of inventing words, and review low-confidence output with a human.

## Decision

1. **No handwriting engine, model or dependency is adopted in P0.13.** No production handwriting UI,
   worker or model pack is added. Handwriting remains an unimplemented, benchmark-gated capability.
2. **Measured accuracy is recorded honestly.** On 20 IAM lines, TrOCR small q8 scores 24.9% mean CER
   and beats a printed Tesseract control (26.3%) on only 12 of 20 lines. On BHSD, one Burmese sentence
   from 20 writers, the printed `mya` model scores 70.9% CER (psm 7). Neither is shippable.
3. **TrOCR small is an English research baseline, not a Myanmar candidate.** It is MIT-licensed,
   ONNX q8, ~60.7 MB, English-only, trained on IAM, and took ~2 s per line on desktop CPU. It must
   not be described as supporting Myanmar or as a real-world accuracy estimate.
4. **Printed Tesseract is not a handwriting engine.** Tesseract `mya` remains the printed-OCR
   candidate from ADR-0010; the 70.9% handwriting CER confirms it cannot substitute for a Myanmar
   handwriting model, and its confidence (mean 28%) was uncalibrated.
5. **No Android-ready, permissively licensed Myanmar handwriting model was found.** The strongest
   open candidate, `ethanhan12/burmese_line_level_ocr`, is PyTorch and **CC BY-NC-SA 4.0**
   (non-commercial), with an author-reported 21.75% CER on BHSD validation. It is research evidence
   only until licensing and an Android runtime are resolved; it was not reproduced here.
6. **Online ink is a separate capability.** ML Kit Digital Ink supports Burmese `my` and English but
   consumes stroke paths (`Ink`), not document images; ML Kit Text Recognition still excludes
   Myanmar (P0.8). It may inform a future draw-on-screen feature but is not image handwriting OCR.
7. **P2.13 must define acceptance thresholds and benchmark on-device first.** It must use the full
   BHSD writer-disjoint test split plus real mixed-script scans, and measure model size per ABI, cold
   load, peak memory, latency, cancellation and thermal behavior before any adoption. Mixed
   print/handwriting remains unmeasured because no aligned public corpus was found.
8. **Human review is mandatory for any future handwriting output.** Handwriting regions must be
   preserved as source images, flagged when unreadable, and corrected by the user; no word may be
   fabricated. Confidence must be calibrated on real data (P0.14), not taken from engine output.
9. **Data policy.** IAM images and transcriptions are local evaluation only and are not redistributed.
   BHSD is CC BY 4.0, so with attribution it is a plausible training corpus for a future in-house
   model, subject to legal review of derivative-data notices.

## Consequences

- The initial release ships no handwriting recognition; scanned handwriting is preserved as an image
  and marked unsupported rather than silently misread.
- English/Myanmar handwriting remains a post-gate, human-in-the-loop capability owned by P2.13, with
  a measurable acceptance threshold and an on-device benchmark.
- The product has a credible data path (BHSD, CC BY 4.0) if a permissive or in-house model is later
  trained, but no model size or accuracy is promised until measured.
- The non-commercial CRNN is excluded from the commercial product unless its license changes or a
  commercial agreement is made.
- No APK-size or shipped-behavior change results from P0.13.

## Verification

- 20 IAM lines and 20 BHSD `NAT_01` writers fetched from pinned revisions; only provenance and
  scores are committed, never images or transcriptions.
- Measured: TrOCR small q8 24.9% mean CER / 23.0% median / 1 exact on IAM; Tesseract `eng` 26.3%
  (psm 13) and 30.3% (psm 7); Tesseract `mya` 70.9% (psm 7) and 80.6% (psm 13) on BHSD handwriting.
- Desk-researched: ML Kit Digital Ink, MyScript, Kraken/PaddleOCR/EasyOCR, cloud OCR and the
  CC BY-NC-SA Burmese CRNN. No Android memory, latency or model-size claim is made for them.
- No Android device or emulator was attached; no on-device runtime or memory claim is made. No app
  code, manifest, dependency or production UI changed.
