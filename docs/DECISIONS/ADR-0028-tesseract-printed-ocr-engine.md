# ADR-0028: English printed-OCR engine and recognition boundary (P2.6)

- Status: Accepted
- Date: 2026-12-15

## Context

P2.5 provided a verified, local, offline language-pack repository but no recognition engine.
`AGENTS.md`, `docs/specs/OCR_HANDWRITING.md` and `docs/specs/CONFIDENCE_UNCERTAINTY.md` require a
replaceable printed-OCR engine selected by capability, native parsing/recognition first, bounded
input, source-immutable processing, retained confidence and source mapping, typed unsupported or
failure outcomes, no invented content, no network dependency, cancellation and work off the main
thread. P0.8/ADR-0010 selected Tesseract 5 via Tesseract4Android with `tessdata_fast` for a first
offline candidate, while recording that its Myanmar accuracy is far from shippable.

P2.6 is limited to English printed text: no Myanmar, layout/table/math/handwriting recognition,
downloader, UI, editing, export, cloud or AI. The user explicitly chose to add the real
Tesseract4Android dependency now rather than keep the boundary dependency-free.

## Decisions

1. **Add Tesseract4Android 4.9.0 as the first native OCR engine.** `cz.adaptech.tesseract4android:tesseract4android`
   (Apache-2.0, wrapping Tesseract 5.5.1) is resolved from JitPack with a group-scoped
   `content { includeGroup("cz.adaptech.tesseract4android") }` repository filter, so the JitPack
   repository cannot supply unrelated artifacts. The version is pinned in
   `gradle/libs.versions.toml`. The AAR is 12,848,454 B and ships four ABIs.
2. **Keep the contract Compose-free, Android-free and engine-agnostic.** `domain.ocr` defines
   `PrintedOcrEngine` (blocking `recognize(PrintedOcrEngineRequest, checkCancellation)` plus an
   `engineId`), `PrintedOcrRecognizer` (suspend), `PrintedOcrRequest`, bounded
   `OcrRecognitionLimits`, `OcrPixelRect`, `OcrConfidenceScale`/`OcrConfidence`, `OcrWord`,
   `OcrTextBlock`, `PrintedOcrPage` and typed `PrintedOcrResult`. No Android bitmap, Tesseract type,
   Compose type, file descriptor or native handle crosses the boundary.
3. **Consume the P2.5 pack, never trust storage layout.** `LocalPrintedOcrRecognizer` calls
   `OcrLanguagePackRepository.verify` and then a new `payloadFile(packId)` accessor implemented by
   `LocalOcrLanguagePackRepository`, so the engine receives a verified `File` and the domain never
   learns the internal path scheme. The adapter copies only the verified payload into an
   app-private cache at `<dataRoot>/tessdata/<code>.traineddata` (data root is
   `<packId>-<sha256-16>`), which Tesseract requires. The model itself is not bundled or committed.
4. **Bound input before decoding and reject rather than downscale.** `OcrRecognitionLimits` defaults
   to 64 MiB per image, 12,000 px per side, 16,000,000 pixels and 200,000 output characters. The
   coordinator checks byte size; the adapter reads header dimensions and decoded pixel count,
   validates an optional region, and returns typed `IMAGE_TOO_LARGE`/`INVALID_REGION` instead of
   silently resizing or cropping. Output above the character cap is rejected, not truncated; word
   and block collection is capped at 100,000 elements.
5. **Report explicit confidence and provenance, never guess.** `PrintedOcrPage` keeps raw and
   line-ending-normalized text (CRLF/CR only, to preserve every glyph), optional words/blocks with
   bounded boxes, preprocessing provenance (`NONE` in this task), the pack version code and the
   engine id/version where available. Tesseract confidence is mapped to `OcrConfidence.Reported`
   with scale `PERCENT_0_100`; negative, non-finite or out-of-range values become
   `OcrConfidence.Unknown`. Missing text is never filled in.
6. **Return typed outcomes instead of throwing expected failures.** `Success`, `Unsupported`
   (`ENGINE_UNAVAILABLE`, `LANGUAGE_NOT_SUPPORTED`), `PackNotInstalled`, `PackCorrupted` and
   `Failure` (image missing/not-a-file/empty/too large/decode failed, invalid region, missing/invalid
   payload, init failed, output too large, I/O, unknown) with a bounded detail string. A missing
   native library maps to `ENGINE_UNAVAILABLE` rather than a crash.
7. **Run off the main thread with cooperative cancellation.** `LocalPrintedOcrRecognizer` runs the
   blocking engine on an IO dispatcher, starts a watcher coroutine that flips an `AtomicBoolean` and
   cancels the engine scope, and rethrows `CancellationException`. The engine checks the flag at
   decode boundaries and after recognition; Tesseract itself cannot be interrupted mid-call, so
   cancellation is cooperative between phases.
8. **English only; Myanmar stays gated.** `TesseractLanguage.toTessdataCode` maps `en`/`eng` to
   `eng` and returns `null` otherwise, producing `LANGUAGE_NOT_SUPPORTED`. The reviewed
   `tessdata_fast/mya` candidate remains P2.7 and requires an on-device benchmark before any quality
   claim.
9. **Accept the size cost and defer packaging optimization.** The four ABIs add about 28.9 MB
   compressed (release APK 11,018,825 B to 39,986,213 B). ABI splits/App Bundle packaging, R8 and
   model shipping/pruning are intentionally deferred; this ADR records the real cost rather than
   hiding it behind a smaller debug artifact.

## Consequences

- The domain and coordinator are testable on the host JVM with a fake engine; only the adapter and
  the real corpus test need Android.
- Native code now ships in the APK, so ABI coverage, 16 KB page alignment and store size become
  ongoing concerns; the P2.6 release build completed without an alignment failure on four ABIs.
- The model is still user/installer-supplied and license-reviewed per pack; the adapter will use any
  verified `eng` payload, so pack provenance remains a P2.5/installer responsibility.
- A duplicate traineddata copy is staged per installed pack; old cache directories are not pruned
  yet. Cancellation is cooperative and cannot abort a Tesseract call that is already running.
- Recognition quality, speed, memory and Burmese parity remain unmeasured on a device; the
  device-gated instrumented test is written but was not executed.

## Verification

- `:app:testDebugUnitTest`: 370 tests passed (348 baseline + 22: 9 model/normalization, 10
  recognizer, 3 Tesseract layout). Coverage: normalization, confidence mapping, page invariants,
  limits, success/payload resolution, missing pack, same-length tampered payload, missing/empty/
  oversized images, engine failure passthrough, output-cap rejection, `payloadFile` consistency,
  cancellation and `en`/`eng` mapping plus tessdata paths.
- `:app:testDebugScreenshotTestDefaultTestSuite` passed with the 18 existing previews unchanged.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` and
  `:app:lintDebug` passed; lint reports 0 errors and 8 existing warnings.
- Release APK: 39,986,213 B (38.13 MiB), +28,967,388 B; `releaseRuntimeClasspath` is 144 modules
  (+1). No Room schema change.
- `adb devices -l` reported no device/emulator, so `TesseractPrintedOcrEngineInstrumentedTest`
  compiled but was not executed and no on-device accuracy/timing/memory result is claimed.
