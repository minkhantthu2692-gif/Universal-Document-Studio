# Dependency Evaluation Register

Do not treat this as a pre-approved fixed version list. Verify current stable releases, Android compatibility, license, maintenance, minSdk, transitive dependency conflicts and binary size before adding.

| Area | Candidate | Notes |
|---|---|---|
| UI | Jetpack Compose + Material 3 | Primary native UI |
| DI | Hilt | Verify current Android Gradle compatibility |
| DB | Room | Local metadata and structured records |
| Settings | DataStore | Preferences |
| Jobs | WorkManager | Persistent deferrable work |
| Images | Coil / Android ImageDecoder | Preview and image loading |
| PDF preview | Android PdfRenderer | Rendering, not full extraction |
| PDF parsing | PDFBox Android port / alternatives | Compatibility spike required |
| DOCX/PPTX | Kotlin OOXML parser; Apache POI evaluation | Android compatibility and memory spike |
| OCR | ML Kit | Supported scripts only |
| OCR alternative | Tesseract / compatible LSTM models | Myanmar model evaluation and license review |
| OCR alternative | PaddleOCR / ONNX Runtime Mobile / TFLite engines | Evaluate offline models, license, size and Android support |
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
