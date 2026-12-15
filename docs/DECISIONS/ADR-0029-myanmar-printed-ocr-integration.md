# ADR-0029: Myanmar printed-OCR integration and mixed-script companions (P2.7)

- Status: Accepted
- Date: 2026-12-15

## Context

P2.6 wired a single English printed-OCR path through the P2.5 pack repository and the
`PrintedOcrEngine`/`PrintedOcrRecognizer` contract. P2.7 must extend that same path to Burmese
(`mya`) without rewriting it, support mixed Burmese/English content, distinguish low-confidence or
unreadable output from recognized text, keep the source image immutable, and make no quality claim
before measuring on the committed corpus. `AGENTS.md`, `docs/specs/OCR_HANDWRITING.md`,
`docs/specs/OCR_LANGUAGE_PACKS.md` and `docs/specs/CONFIDENCE_UNCERTAINTY.md` require replaceable,
capability-based engines, bounded input, retained confidence/provenance, no invented content, no
network and cooperative cancellation. ADR-0010 selected Tesseract 5 with `tessdata_fast/mya` as the
offline candidate and gate; P0.8's desktop-WASM benchmark remains the only Burmese quality evidence.

P2.7 is limited to printed Myanmar despite the roadmap label "Myanmar OCR integration"; handwriting,
layout/table/math reconstruction, editing, export, AI, cloud, a downloader, UI and new
dependencies/schema changes are out of scope.

## Decisions

1. **Reuse the existing engine and add only the Myanmar mapping.** `TesseractLanguage.toTessdataCode`
   now maps `my`/`mya` → `mya` beside the existing `en`/`eng` → `eng`. Unknown tags still return
   `null`, which the adapter reports as `LANGUAGE_NOT_SUPPORTED`; no language is guessed.
2. **Model mixed script with explicit companion packs, not silent fallback.** `PrintedOcrRequest`
   gained `companionPackIds`, `PrintedOcrEngineRequest` gained verified `companions`
   (`OcrEngineLanguageInput` pack + payload) and `PrintedOcrPage` gained `companionPacks`
   (`OcrPackReference`) for provenance. The primary pack stays in the existing fields so English-only
   callers are unchanged. A missing or tampered companion returns `PackNotInstalled`/`PackCorrupted`
   instead of being dropped, because dropping a language changes output behaviour.
3. **Build one ordered, de-duplicated Tesseract specification.** `TesseractLanguage.toTessdataSpec`
   joins mapped codes (for example `mya+eng`), preserves order so the first pack is primary, collapses
   repeats, and returns `null` if any language is unmapped. The engine stages every payload into one
   cache keyed by all pack ids and checksum prefixes; a primary-only key is unchanged, so English and
   mixed runs never reuse each other's staged models. Two packs that map to one code stage the first
   payload only.
4. **Keep verification in the coordinator, staging in the adapter.** `LocalPrintedOcrRecognizer` still
   re-verifies every pack through `OcrLanguagePackRepository.verify`/`payloadFile` and runs the engine
   off the main thread with the existing cooperative cancellation watcher. The adapter copies only
   verified payloads and never touches the source image. No downloader is added, so packs remain
   installer/user-supplied.
5. **Make low confidence, unknown confidence and unreadable output distinct without calibration.**
   New `domain.ocr.OcrTextQuality` and `OcrTextDisposition` classify text as `RECOGNIZED`,
   `LOW_CONFIDENCE`, `UNREADABLE` (blank) or `UNKNOWN_CONFIDENCE` (text but no score). The default 60%
   threshold is documented as a product review policy, not measured accuracy; a probability-scale
   score is converted before comparison and an absent score is never turned into a number.
   `lowConfidenceWords` and `isUnreadable` expose the result for a future review surface.
6. **Do not claim Android Burmese quality.** No device/emulator was attached, so the instrumented
   Myanmar and mixed tests are written to skip without `tessdata`/`tessdataMya`/`tessdataEng`
   arguments and were not executed. The P0.8 desktop-WASM numbers (mean CER 30.8%, `mya+eng` 14.0% on
   the single mixed sample) remain the only quality evidence and are not an Android measurement.
7. **Add no dependency, schema or UI.** Tesseract4Android 4.9.0 already ships; the runtime module
   count and release APK size are unchanged. The committed `*.traineddata` files stay out of the
   repository.

## Consequences

- English recognition is unaffected: the single-pack request, cache key and mapping are unchanged.
- Mixed Burmese/English is opt-in by supplying a companion pack; callers must install both packs and
  accept that recognition gets slower and larger as models are added.
- The page now carries enough provenance to explain a mixed result, but Document IR is still not
  updated and nothing consumes `OcrTextQuality` in the UI yet.
- The adapter still stages a duplicate traineddata copy per cache key and does not prune old cache
  directories; ABI splits/App Bundle packaging and a reviewed download source remain future work.
- Confidence remains uncalibrated and the 60% threshold is a review hint; real Burmese accuracy,
  latency and memory remain measured only on a device that is not currently available.

## Verification

- `:app:testDebugUnitTest`: 388 tests passed across 46 suites (370 baseline + 18: 4
  mapping/combined-spec/layout, 4 companion/unsupported recognizer, 8 text-quality, 2 page
  provenance). Coverage includes `en`/`eng`/`my`/`mya` mapping, unknown-tag rejection, ordered
  `mya+eng` construction, mixed unknown-language rejection, multi-pack cache keys, companion
  verification/passing, missing/corrupted companion outcomes, primary-as-companion de-duplication,
  and the unreadable/low/unknown confidence distinctions.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the 18 existing previews unchanged.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and the 8 existing warning-level notices.
- Release APK: 39,986,213 B (38.13 MiB), unchanged from P2.6; `releaseRuntimeClasspath` remains 144
  modules. No Room schema change.
- `adb devices -l` reported no device/emulator, so the Myanmar/mixed instrumented tests compiled but
  were not executed and no on-device accuracy/timing/memory result is claimed.
