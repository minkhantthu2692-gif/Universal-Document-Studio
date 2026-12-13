# Dependency Evaluation Register

Do not treat this as a pre-approved fixed version list. Verify current stable releases, Android compatibility, license, maintenance, minSdk, transitive dependency conflicts and binary size before adding.

**Adopted as of P0.9:** only Jetpack Compose + Material 3, AndroidX core/lifecycle/activity, Kotlinx Serialization/Coroutines and the test libraries below. Every other row is an evaluated candidate or a recorded rejection and is not in the build; `gradle/libs.versions.toml` is the source of truth.

| Area | Candidate | Notes |
|---|---|---|
| UI | Jetpack Compose + Material 3 | Primary native UI |
| Rich text editing | Compose text APIs with an app-owned span/cluster model | Approved for P0.9: no editor dependency. The value-based text field is required for visible spans; cluster segmentation is app-owned because host `BreakIterator` split Myanmar clusters. P3.3 must validate IME, caret and TalkBack on device. |
| DI | Hilt | Verify current Android Gradle compatibility |
| DB | Room | Local metadata and structured records |
| Settings | DataStore | Preferences |
| Jobs | WorkManager | Persistent deferrable work |
| Images | Coil / Android ImageDecoder | Preview and image loading |
| PDF preview | Android `PdfRenderer` / `PdfRendererPreV` | API 26+ rendering; API 35+ full text/search/selection/links; API 30-34 `PdfRendererPreV` requires S extension >= 13; probe feature-flagged text. Approved for P0.5. |
| PDF text/geometry | Platform `PdfRenderer` text/search/selection | `getTextContents()` bounds were empty on the tested device; use `searchText()`/`selectContent()` for line/word bounds. No app dependency. |
| PDF embedded assets/fonts | Platform image alt text only; maintained PDFium wrapper / PDFBox evaluation | Platform exposes alt text only, not image bytes or font files. `com.tom-roush:pdfbox-android:2.0.27.0` desk-rejected (last release Jan 2023, 3.1 MB AAR, vulnerable BouncyCastle). Evaluate a maintained PDFium wrapper in P2.4 only if original assets/fonts are required. |
| PDF parsing | PDFBox Android port / alternatives | No third-party parser adopted in P0.5; platform APIs cover the supported tiers. |
| DOCX parsing | Native `java.util.zip` + SAX (JDK/Android platform) | Approved for P0.6: no dependency, streaming, direct source mapping and byte-for-byte unknown-part preservation. Spike parser lives under `spike.docx`; P2.2 hardens it (cancellation, numbering, merges, notes) before production use. |
| DOCX library | Apache POI / `poi-on-android` | `poi-ooxml` needs StAX/`java.awt`; the maintained shaded port (base 5.2.5) needs startup `System.setProperty` overrides and adds XMLBeans, Commons Compress/IO and a large method count. Rejected in P0.6. |
| DOCX library | docx4j | JAXB-heavy; public Android sample pins 3.3.4 (2017, API 23/26). Rejected in P0.6. |
| DOCX library | `org.zwobble.mammoth:mammoth` 1.13.0 (BSD-2-Clause) | Clean DOCX-to-HTML converter, but discards unknown parts and source mappings; had a traversal CVE fixed in 1.11.0. Rejected as the import engine; optional preview adapter only. |
| PPTX parsing | Native `java.util.zip` + SAX (JDK/Android platform) | Approved for P0.7: no dependency, streaming, direct source mapping and byte-for-byte unknown-part preservation. Spike parser lives under `spike.pptx`; P2.3 hardens it (shared OOXML package layer, layout/theme resolution, notes, hyperlinks, merges, cancellation) before production use. |
| PPTX library | Apache POI `XSLF` / docx4j / commercial SDK | Same Android StAX/`java.awt`/XMLBeans/JAXB limitations recorded for DOCX, plus large method counts or licensing cost. Rejected in P0.7. |
| OCR | Tesseract 5 via Tesseract4Android 4.9.0 | Apache-2.0 wrapper (Tesseract 5.5.1), custom `tessdata`; `tessdata_fast/mya` 4.64 MB. The only ready-made offline Myanmar candidate; P0.8 measured 30.8% mean CER on a synthetic corpus, so P2.7 must benchmark real data and keep output reviewable. No dependency added yet. |
| OCR Myanmar model | `tessdata_fast/mya` / `tessdata_best/mya` | `tessdata_fast` 4.64 MB (measured) and `tessdata_best` 14.97 MB (WASM initialization failed; unmeasured). Apache-2.0. Version, checksum and license must be pinned in the P2.5 model-pack manager. |
| OCR | Google ML Kit Text Recognition v2 | Proprietary on-device SDK; supports Latin, Chinese, Devanagari, Japanese and Korean scripts only. No Myanmar recognition (its language identification lists Burmese, which is unrelated). Rejected for P0.8/P2.7. |
| OCR | PaddleOCR PP-OCRv5/v6 | Apache-2.0 with Android ONNX demo, but its language/model routing has no Burmese model. Rejected for Myanmar. |
| OCR | EasyOCR | Apache-2.0, PyTorch-oriented; its model groups do not include Burmese and it is not Android-first. Rejected for Myanmar. |
| OCR alternative | Custom-trained recognizer / ONNX Runtime Mobile / TFLite engines | Fallback if Tesseract fails the real-world P2.7 gate; needs a licensed training corpus and a separate model benchmark. |
| Handwriting | Dedicated on-device handwriting model | Benchmark-gated; do not assume English/Myanmar parity |
| Layout/table/math | Replaceable analysis engines; evaluate candidates | No single-library commitment; measure accuracy and memory |
| Image processing | OpenCV / Android graphics / ONNX preprocessing | Add only if required; preserve originals and variants |
| Quality assessment | Custom metrics or evaluated engine | Must run offline and explain degradation reasons |
| Network | OkHttp / Retrofit or Ktor | Select one coherent stack |
| Serialization | Kotlinx Serialization | Versioned IR and source-index JSON; JSON 1.9.0 approved for P0.3 |
| Async | Kotlinx Coroutines 1.9.0 | Domain/data/UI concurrency and `kotlinx-coroutines-test`; approved for P0.4 |
| Lifecycle | AndroidX Lifecycle 2.11.1 | `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` and `viewmodel-ktx` for intake state; approved for P0.4 |
| Charts | Custom renderer / evaluated chart library | Editable chart data model remains app-owned |
| Math | Android-compatible MathML/LaTeX renderer | License and offline support review |
| Unit tests | JUnit 4.13.2 | JVM token, contrast and behavior tests |
| UI tests | AndroidX Test Ext JUnit 1.3.0, Test Runner 1.7.0, Compose UI Test (BOM) | Instrumented; requires emulator/device |
| Screenshot tests | Compose Preview Screenshot Testing 0.0.1-alpha16 via AGP test suites | Experimental; host-side, no emulator; regenerate/review references after visual changes |

Record approved versions and rationale in `gradle/libs.versions.toml` and an ADR.
