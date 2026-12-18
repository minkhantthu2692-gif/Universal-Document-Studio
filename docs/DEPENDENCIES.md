# Dependency Evaluation Register

Do not treat this as a pre-approved fixed version list. Verify current stable releases, Android compatibility, license, maintenance, minSdk, transitive dependency conflicts and binary size before adding.

**Audited at P0.10 (2026-12-13).** The audit measured the resolved build, not the intent of the catalog: `releaseRuntimeClasspath` (106 modules), `debugUnitTestRuntimeClasspath` (115) and `debugAndroidTestRuntimeClasspath` (103) were resolved through Gradle, release and debug APKs were built and measured, and POM/Gradle-module metadata and artifact license files in the Gradle cache were inspected. `gradle/libs.versions.toml` remains the source of truth. **No version was changed and no dependency was added in P0.10**; this task only recorded the findings.

**Adopted as of P0.10:** only Jetpack Compose + Material 3, AndroidX core/lifecycle/activity, Kotlinx Serialization/Coroutines and the test libraries below. No third-party runtime library beyond AndroidX and JetBrains artifacts is in the release APK. Every other row is an evaluated candidate or a recorded rejection and is not in the build. **P0.11, P0.12, P0.13 and P2.13 added no dependency**; P0.12's layout/table/math candidates and P0.13's handwriting candidates were desk-reviewed or measured in `tools/` only (see §7). **The post-P0.13 startup/intake fix added one runtime dependency, `androidx.core:core-splashscreen` 1.2.0**, plus three transitive AndroidX modules; the measured release APK was then 9,591,330 B (9.1 MiB) and `releaseRuntimeClasspath` resolved 110 modules (+4).

**P1.2 added the first persistence stack: Room 2.8.5 (runtime, ktx, compiler) with KSP 2.3.15**, plus `room-testing` as an instrumented-test-only artifact. Room resolves as a KMP artifact set (`room-common-jvm`, `room-runtime-android`) with `androidx.sqlite:sqlite` 2.6.2. Measured after P1.2: release APK **9,932,210 B (9.47 MiB)** and `releaseRuntimeClasspath` **119 modules (+9)**. No OCR, PDF, network or image-processing library was added.

**P1.5 added the settings stack: Preferences DataStore 1.3.0** (Apache-2.0, verified from the Google Maven POM) for the versioned settings envelope. It resolves `datastore`, `datastore-core`, `datastore-core-okio`, `datastore-preferences-core`, the preferences protobuf artifacts, `okio`/`okio-jvm` 3.17.0, `atomicfu`/`atomicfu-jvm` 0.28.0 and upgrades `tracing`/`tracing-ktx` to 2.0.1. Measured after P1.5: release APK **10,904,137 B (10.40 MiB)** and `releaseRuntimeClasspath` **143 modules (+17)**. No OCR, PDF, network or image-processing library was added, and no new native library shipped.

**P2.1 implemented PDF text/line-geometry extraction with Android platform APIs only** behind `domain.pdf.PdfTextExtractor`; no dependency, version, runtime module or native library was added. The release APK measured **10,920,521 B (10.41 MiB)**, +16,384 B from P1.5; `releaseRuntimeClasspath` remains at 143 modules.

**P2.2 implemented DOCX paragraph/style/table extraction with platform `java.util.zip` and SAX APIs** behind `domain.docx.DocxImportEngine`. No library, version, runtime module or native library was added. The release APK measured **10,920,521 B (10.41 MiB)** and `releaseRuntimeClasspath` remains at **143 modules**.

**P2.3 implemented PPTX slide/text/basic-shape extraction with the same platform `java.util.zip` and SAX APIs** behind `domain.pptx.PptxImportEngine`, using a PPTX-specific hardened package layer. No library, version, runtime module or native library was added. The release APK measured **10,953,289 B (10.45 MiB)**, +32,768 B from P2.2; `releaseRuntimeClasspath` remains at **143 modules**.

**P2.4 implemented embedded-image extraction with platform `java.io`/`java.security` APIs only** behind `domain.image.EmbeddedImageExtractor`; `data.image.NativeEmbeddedImageExtractor` streams bytes, hashes with `MessageDigest`, and probes image headers without loading an image library or decoding a full raster. No library, version, runtime module or native library was added. The release APK measured **10,986,057 B (10.48 MiB)**, +32,768 B from P2.3; `releaseRuntimeClasspath` remains at **143 modules**.

**P2.5 implemented the local OCR language-pack manager with platform `java.io`/`java.nio.file`/`java.security` APIs and the existing kotlinx.serialization/coroutines stacks** behind `domain.ocr.OcrLanguagePackRepository`; `data.ocr.LocalOcrLanguagePackRepository` streams and hashes to a staging file, atomically moves a verified payload, and rewrites a versioned JSON index. No OCR engine, download source, library, version, runtime module or native library was added. The release APK measured **11,018,825 B (10.51 MiB)**, +32,768 B from P2.4; `releaseRuntimeClasspath` remains at **143 modules**.

**P2.6 added the first native OCR engine: Tesseract4Android 4.9.0** (`cz.adaptech.tesseract4android:tesseract4android`, Apache-2.0, wrapping Tesseract 5.5.1) from JitPack, scoped by a `content { includeGroup(...) }` repository filter. The AAR is 12,848,454 B and ships `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64` `.so` files for Tesseract, Leptonica, JPEG and PNG; minSdk 21. It resolves one new runtime module and reuses the existing `androidx.annotation` 1.10.0. Measured after P2.6: release APK **39,986,213 B (38.13 MiB)**, +28,967,388 B (about 28.9 MB of native code); `releaseRuntimeClasspath` **144 modules (+1)**. The 4.11 MB `tessdata_fast/eng` payload is not shipped or committed; Myanmar is wired in P2.7 (ADR-0028).

**P2.7 added Myanmar printed OCR and mixed-script companions with no dependency change.** It adds only Kotlin (`my`/`mya`→`mya`, `mya+eng` specs, companion packs, `OcrTextQuality`) and reuses the P2.6 engine, so no library, version or native artifact changed. Measured after P2.7: release APK remains **39,986,213 B (38.13 MiB)** and `releaseRuntimeClasspath` remains **144 modules**. The 4.64 MB `tessdata_fast/mya` payload is still not shipped or committed (ADR-0029).

**P2.8 added production layout/table contracts and projection engines with no dependency change.** It uses only platform `android.graphics.BitmapFactory` plus Kotlin standard library/coroutines; no image-processing, layout-model or ONNX/TFLite runtime was added. Measured after P2.8: release APK **40,018,981 B (38.16 MiB)**, +32,768 B from P2.7; `releaseRuntimeClasspath` remains **144 modules**; `merged_native_libs/release` remains **24 `.so` files** across 4 ABIs (`androidx.graphics.path`, `datastore_shared_counter`, `jpeg`, `leptonica`, `pngx`, `tesseract`). No Room schema change (ADR-0030).

**P2.9 added production quality/preprocessing contracts, signal assessor/planner and luma/binary variant pipeline with no dependency change.** It uses platform `android.graphics.BitmapFactory` and Kotlin standard library/coroutines only; no OpenCV, image-filtering or ML runtime was adopted. Measured after P2.9: release APK **40,068,133 B (38.21 MiB)**, +49,152 B from P2.8; `releaseRuntimeClasspath` remains **144 modules**; `merged_native_libs/release` remains **24 `.so` files**. No Room schema change (ADR-0031).

**P2.10 added layout region classification and reading-order contracts/engines with no dependency change.** It uses Kotlin standard library/coroutines and existing layout projection code only; no layout model, ONNX/TFLite runtime or image-processing library was adopted. Measured after P2.10: release APK **40,068,133 B (38.21 MiB)**, unchanged from P2.9; `releaseRuntimeClasspath` remains **144 modules**; `merged_native_libs/release` remains **24 `.so` files**. No Room schema change (ADR-0032).

**P2.11 added conservative table-span inference and covered-slot contracts with no dependency change.** It uses Kotlin standard library/coroutines and the existing projection code only; no table-model, ONNX/TFLite runtime or image-processing library was adopted. Measured after P2.11: release APK **40,084,517 B (38.23 MiB)**, +16,384 B from P2.10; `releaseRuntimeClasspath` remains **144 modules**; `merged_native_libs/release` remains **24 `.so` files**. No Room schema change (ADR-0033).

**P2.12 added the production maths recognition boundary with no dependency change.** `domain.math`, `LocalMathRecognizer`, `UnsupportedMathRecognitionEngine` and the bounds-only Android decoder use the Kotlin standard library/coroutines and platform `BitmapFactory` APIs only. No maths model, ONNX/TFLite runtime, cloud API, OCR change or new native library was adopted. Measured after P2.12: release APK **40,100,901 B (38.24 MiB)**, +16,384 B from P2.11; `releaseRuntimeClasspath` remains **144 modules** and `merged_native_libs/release` remains **24 `.so` files**. No Room schema or dependency/version change (ADR-0034).

**P2.15 added the human-in-the-loop review/correction session, file-backed autosave and Compose review surface with no dependency change.** `domain.review`, `data.review` and `ui.review` use Kotlin standard library/coroutines, Kotlinx Serialization, existing Compose/Material 3 and Java file APIs only; no new library, Room schema change or native code was added. Measured after P2.15: release APK **40,222,717 B (38.36 MiB)**, +89,048 B from P2.14; re-checked `merged_native_libs/release` remains **24 `.so` files** and the release dependency set has no additions or version changes (ADR-0037).

**P2.14 added the versioned confidence/uncertainty model to Document IR without a dependency change.** `domain.ir` now stores explicit unknown or scale-tagged reported confidence, provenance, per-field evidence and uncertainty regions, with a v1→v2 JSON migration and a pure-Kotlin conservative aggregator. It uses only Kotlinx Serialization and Kotlin standard-library APIs already present. Measured after P2.14: release APK **40,133,669 B (38.27 MiB)**, +16,384 B from P2.13; `releaseRuntimeClasspath` remains **144 modules** and `merged_native_libs/release` remains **24 `.so` files**. No Room schema or dependency/version change (ADR-0036).

**P2.13 added the benchmark-gated handwriting boundary without adopting a recognizer or dependency.** The domain contracts/coordinator use existing Kotlin/coroutines APIs; the bounds-only decoder uses platform `BitmapFactory`. Measured after P2.13: release APK **40,117,285 B (38.26 MiB)**, +16,384 B from P2.12; `releaseRuntimeClasspath` remains **144 modules** and `merged_native_libs/release` remains **24 `.so` files**. No Room schema or dependency/version change (ADR-0035).

**P1.4 added the scheduling stack: WorkManager 2.12.0** (`work-runtime`, `work-runtime-ktx`) with `work-testing` as an instrumented-test-only artifact. WorkManager is Apache-2.0 (verified from the Google Maven POM) and pulls `concurrent-futures-ktx`, `lifecycle-livedata`, `lifecycle-livedata-core-ktx`, `lifecycle-service` and `tracing-ktx`; its Room/SQLite, startup and coroutines needs were already resolved by P1.2. Measured after P1.4: release APK **10,225,459 B (9.75 MiB)** and `releaseRuntimeClasspath` **126 modules (+7)**. The merged release manifest contains `androidx.startup.InitializationProvider`, so WorkManager initializes in production. No OCR, PDF, network or image-processing library was added.

**UI.0 added no dependency.** The 2026-12-17 UI/UX redesign audit/specification (ADR-0044) changed documentation only. The runtime baseline remains **144 modules** and **24 `.so` files** as last measured; no navigation, image-loading, chart, AI or UI library was added. **Navigation Compose is an evaluated candidate, not adopted:** ADR-0018 defers it until nested routes/arguments/back stacks are actually implemented (UI.2/UI.5). Before adopting any navigation library, verify its current stable version, license, minSdk, transitive dependency/size impact and record an ADR; do not add it speculatively. UI.1's shared `ui.components` layer uses only existing Compose/Material 3 and platform APIs; no dependency was added and Navigation Compose remains unadopted.

**P5.1 added the encrypted API key vault with no dependency change.** `domain.ai` and `data.ai` use platform `android.security.keystore`/`javax.crypto` AES-256-GCM APIs, `java.io`/`java.nio.file`, and the existing kotlinx.serialization/coroutines stacks only. No crypto library, network client, Room schema, Document IR schema or version change was added; release size and module counts were not re-measured in this task (ADR-0049).

**P5.2 added the provider adapter contract with no dependency change.** `domain.ai` uses the Kotlin standard library, existing kotlinx.coroutines flows, existing kotlinx.serialization JSON validation for schema objects and the existing `ApiKeySecret` type only. No HTTP/network client, JSON-schema library, concrete provider SDK, Room schema or IR schema/version change was added; release size and module counts were not re-measured in this task (ADR-0050).

**P5.3 added dynamic model catalog discovery and cache with no dependency change.** `domain.ai` and `data.ai` use the Kotlin standard library, existing kotlinx.coroutines mutex/IO, existing kotlinx.serialization JSON and `java.io`/`java.nio.file` only. No HTTP/network client, JSON-schema library, concrete provider SDK, new serialization format, Room schema or IR schema/version change was added; release size and module counts were not re-measured in this task (ADR-0051).

**P5.4 added multiple-key selection and rename with no dependency change.** `domain.ai` and `data.ai` use the Kotlin standard library, existing kotlinx.serialization JSON, `java.io`/`java.nio.file` and the existing vault/cipher stacks only. No crypto, network, provider SDK, new serialization format, Room schema or IR schema/version change was added; release size and module counts were not re-measured in this task (ADR-0052).

## 1. Adopted runtime dependencies (shipped)

All rows resolve into the release APK. Licenses for AndroidX/Compose are Apache-2.0 and were confirmed from POM metadata or the `META-INF/.../LICENSE.txt` entries packaged in the APK.

| Area | Coordinate | Version | License | Notes |
|---|---|---|---|---|
| Compose BOM | `androidx.compose:compose-bom` | 2026.12.00 | Apache-2.0 | Platform/BOM only; no code. Selects Compose `1.13.1` and Material 3 `1.5.0`. No newer BOM was reported by lint. |
| Compose UI | `androidx.compose.ui:ui`, `ui-graphics`, `ui-tooling-preview` | 1.13.1 | Apache-2.0 | Foundation of the UI layer; stable channel. |
| Compose foundation/animation/runtime | `androidx.compose.foundation:foundation`, `animation`, `runtime` | 1.13.1 | Apache-2.0 | Transitive through Material 3; no direct pin needed. |
| Material 3 | `androidx.compose.material3:material3` | 1.5.0 | Apache-2.0 | Sole design system per `AGENTS.md`. |
| Activity | `androidx.activity:activity-compose` | 1.13.0 | Apache-2.0 | `ComponentActivity`/`setContent`; no newer version reported. |
| Core | `androidx.core:core-ktx` | 1.19.1 | Apache-2.0 | Latest in the 1.19 line; no newer version reported. |
| Splash screen | `androidx.core:core-splashscreen` | 1.2.0 | Apache-2.0 | Backports the Android 12 splash contract to API 26+; AAR 42,293 B, license confirmed in the POM. Pulls `androidx.appcompat:appcompat-resources` 1.7.0, `androidx.vectordrawable:vectordrawable` 1.1.0 and `vectordrawable-animated` 1.1.0 transitively (all Apache-2.0). Measured release effect: 9,482,192 B to 9,591,330 B (+109,138 B); runtime modules 106 to 110. |
| Lifecycle | `androidx.lifecycle:lifecycle-runtime-ktx`, `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`, `lifecycle-viewmodel-ktx` | 2.11.1 | Apache-2.0 | ViewModel and `collectAsStateWithLifecycle` for the intake screen; latest line. |
| Serialization | `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.9.0 | Apache-2.0 | Document IR JSON; updatable to 1.13.0 (see §6). |
| Coroutines | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 | Apache-2.0 | Async intake work; updatable to 1.11.0 (see §6). |
| Room | `androidx.room:room-runtime`, `room-ktx` | 2.8.5 | Apache-2.0 | Local SQLite layer adopted in P1.2 (ADR-0019). Resolves `room-runtime-android`, `room-common`, `room-common-jvm` and `androidx.sqlite:sqlite`/`sqlite-android`/`sqlite-framework`/`sqlite-framework-android` 2.6.2; 9 modules total. Schema export, no destructive fallback. |
| Settings | `androidx.datastore:datastore-preferences` | 1.3.0 | Apache-2.0 | Persisted settings foundation adopted in P1.5 (ADR-0022). One named `settings` store, atomic edits, corruption replacement and cold Flow; stores a versioned JSON envelope under one key. Pulls Okio 3.17.0, atomicfu 0.28.0 and tracing 2.0.1. No settings screen consumes it yet. |
| Jobs | `androidx.work:work-runtime`, `work-runtime-ktx` | 2.12.0 | Apache-2.0 | Deferrable-job scheduler adopted in P1.4 (ADR-0021). One-time tagged requests, persisted progress/output, 10-second exponential backoff and cancellation. Pulls `concurrent-futures-ktx` 1.1.0, `lifecycle-livedata`/`lifecycle-livedata-core-ktx`/`lifecycle-service` 2.11.1 and `tracing-ktx` 1.2.0; reuses the existing Room/SQLite stack. No production handler is registered yet. |
| Kotlin stdlib | `org.jetbrains.kotlin:kotlin-stdlib` | 2.2.20 (resolved) | Apache-2.0 | Not pinned directly: Compose 1.13.1 selects 2.2.20 while the Kotlin plugin is 2.2.10. No conflict was reported, but align both on the next Kotlin upgrade. |
| Profile installer | `androidx.profileinstaller:profileinstaller` | 1.4.0 | Apache-2.0 | Transitive from Compose; installs the 11.3 KB baseline profile. |
| Graphics path | `androidx.graphics:graphics-path` | 1.1.0 | Apache-2.0 | Previously the only native code; `libandroidx.graphics.path.so`, 4 ABIs, 34.8 KB compressed total. |
| OCR engine | `cz.adaptech.tesseract4android:tesseract4android` | 4.9.0 | Apache-2.0 | English/Myanmar printed OCR adopted in P2.6 and extended in P2.7 (ADR-0010, ADR-0028, ADR-0029), resolved from JitPack with a group-scoped repository filter. Wraps Tesseract 5.5.1 and ships Tesseract/Leptonica/JPEG/PNG `.so` for `arm64-v8a`, `armeabi-v7a`, `x86` and `x86_64`; AAR 12,848,454 B, minSdk 21, adds one runtime module. The language model is a separate verified P2.5 payload, not part of the AAR. |
| Supporting AndroidX | `collection` 1.6.0, `savedstate` 1.5.0, `emoji2` 1.7.0, `window` 1.5.0, `navigationevent` 1.1.0, `tracing` 1.2.0, `startup-runtime` 1.1.1, `annotation` 1.10.0 | resolved | Apache-2.0 | Pulled transitively; versions converge without conflicts. |

## 2. Build and toolchain (not shipped)

| Item | Pinned | Notes |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | No newer AGP reported by lint. |
| Gradle wrapper | 9.6.0 | Lint reports 9.9.4 available; deferred until AGP compatibility is checked. |
| Kotlin (Compose/serialization plugins) | 2.2.10 | Lint reports 2.5.0 available; deferred (see §6). |
| JVM target | 17 | With JDK 25 runtime for the build (ADR-0002). |
| compileSdk / targetSdk / minSdk | 37.1 / 37 / 26 | All resolved modules link at this configuration; lint reported no `NewApi` violations, so no dependency raises the minSdk floor. |
| KSP | 2.3.15 (`com.google.devtools.ksp`) | Room annotation processing. Compile-only: no KSP artifact is packaged in the APK. Applied in `app` and declared `apply false` at the root. |
| Room compiler | `androidx.room:room-compiler` 2.8.5 | KSP processor; not packaged. Emits the committed `app/schemas/…StudioDatabase/1.json`. |
| Repository policy | `google()` + `mavenCentral()`, `FAIL_ON_PROJECT_REPOS` | Centralized in `settings.gradle.kts`; no dynamic versions. |

## 3. Test-only dependencies (not in the release APK)

| Area | Coordinate | Version | License | Notes |
|---|---|---|---|---|
| Unit tests | `junit:junit` | 4.13.2 | EPL-1.0 (declared) | JUnit 4 is feature-frozen; acceptable for JVM tests, revisit only if the project adopts JUnit 5. |
| Coroutine tests | `kotlinx-coroutines-test` | 1.9.0 | Apache-2.0 | Matches the runtime coroutines version. |
| Compose UI tests | `androidx.compose.ui:ui-test-junit4`, `ui-test-manifest` | 1.13.1 (BOM) | Apache-2.0 | Instrumented; requires a device/emulator. |
| AndroidX Test | `androidx.test.ext:junit` 1.3.0, `androidx.test:runner` 1.7.0 | pinned | Apache-2.0 | `AndroidJUnitRunner` baseline. |
| Room tests | `androidx.room:room-testing` | 2.8.5 | Apache-2.0 | `MigrationTestHelper` and schema loading for instrumented schema/migration tests. Not packaged in the release APK. |
| WorkManager tests | `androidx.work:work-testing` | 2.12.0 | Apache-2.0 | `WorkManagerTestInitHelper` and `SynchronousExecutor` for the instrumented job repository test. Not packaged in the release APK. |
| Espresso | `androidx.test.espresso:espresso-core` | 3.7.0 (transitive) | Apache-2.0 | Pulled by Compose UI test; not used directly. |
| Screenshot tests | `com.android.tools.screenshot:screenshot-validation-api` | 0.0.1-alpha16 | Apache-2.0 (declared) | Alpha engine; alpha17 available. Host-side only. |
| Transitive test helpers | `hamcrest-core`/`hamcrest-library` 1.3, `javax.inject` 1, `jsr305` 3.0.2, `error_prone_annotations` 2.30.0 | resolved | Not declared in cached metadata | Test-only and never packaged; confirm licenses before any non-test use. |

## 4. Resolved transitive surface

- 144 modules on `releaseRuntimeClasspath` after P2.6 and still 144 after P2.7 through P2.14 (143 after P1.5; 126 after P1.4; 119 after P1.2/P1.3; 110 after the post-P0.13 fix; 106 at the P0.10 audit). The P2.6 delta is `cz.adaptech.tesseract4android:tesseract4android` 4.9.0; it reuses `androidx.annotation` 1.10.0. P2.7–P2.11 added no module. The P1.5 delta is the DataStore stack: 12 DataStore artifacts, `okio`/`okio-jvm` 3.17.0, `atomicfu`/`atomicfu-jvm` 0.28.0, and tracing 2.0.1 (`tracing`, `tracing-android`, `tracing-ktx`; net +1 because 1.2.0's `tracing`/`tracing-ktx` were replaced). The P1.2 delta was entirely Room/SQLite: `room-runtime`, `room-runtime-android`, `room-common`, `room-common-jvm`, `room-ktx`, `sqlite`, `sqlite-android`, `sqlite-framework`, `sqlite-framework-android`. The P1.4 delta is the WorkManager stack: `work-runtime`, `work-runtime-ktx`, `concurrent-futures-ktx` 1.1.0, `lifecycle-livedata` 2.11.1, `lifecycle-livedata-core-ktx` 2.11.1, `lifecycle-service` 2.11.1 and `tracing-ktx` 1.2.0. The graph contains no version conflicts that Gradle had to fail on, and no dependency substitution or forced version is in use.
- License coverage measured from local artifacts: 86 runtime modules declare Apache-2.0 in POM/Gradle-module metadata, 5 more ship an Apache-2.0 `LICENSE.txt` inside the artifact, and 15 publish neither (mostly small AndroidX POMs without a `<licenses>` block, `kotlinx-coroutines`, `org.jetbrains:annotations`, `jspecify` and the Guava stub below). All are Google/JetBrains/Kotlin projects documented as Apache-2.0; none is GPL/AGPL, proprietary or commercially restricted.
- `com.google.guava:listenablefuture:1.0` is an intentionally empty stub jar (0 classes) used by `androidx.concurrent`; it contributes no code to the APK.
- Native code ships in two artifacts: `androidx.graphics.path` (`libandroidx.graphics.path.so`, 34.8 KB compressed) and Tesseract4Android (`libtesseract`, `libleptonica`, `libjpeg`, `libpngx` per ABI, about 28.9 MB compressed across four ABIs). No PDF, network or image-decoding native code is present.
- `androidx.test` and JUnit artifacts appear only in test configurations; the shipped APK contains 63 `META-INF` license files and no test classes.

## 5. APK size baseline

Measured from the artifacts this build produced (single universal APK, release **unminified and unshrunk** — `isMinifyEnabled = false`, no resource shrinking):

| Artifact | Total | Composition |
|---|---|---|
| `app-release-unsigned.apk` (P0.10) | 9,482,192 B (9.0 MiB) | DEX 8,592.3 KB compressed (2 dex, 24.4 MiB uncompressed), `resources.arsc` 530.6 KB, native 34.8 KB, `META-INF` 18.2 KB, other 14.2 KB, `res` 14.0 KB, assets 11.8 KB |
| `app-release-unsigned.apk` (P1.2) | 9,932,210 B (9.47 MiB) | +233,912 B vs the P1.1 9,698,298 B measurement; growth is Room + SQLite code and metadata. Room shipped no native library, so `androidx.graphics.path` is still the only native code. |
| `app-release-unsigned.apk` (P1.3) | 9,977,658 B (9.51 MiB) | +45,448 B vs P1.2, entirely app UI code and localized strings; no new dependency or module (119 unchanged). |
| `app-release-unsigned.apk` (P1.4) | 10,225,459 B (9.75 MiB) | +247,801 B vs P1.3; WorkManager, lifecycle-livedata/service, concurrent-futures-ktx, tracing-ktx and the job framework code. Still no new native library (`androidx.graphics.path` remains the only one). |
| `app-release-unsigned.apk` (P1.5) | 10,904,137 B (10.40 MiB) | +678,678 B vs P1.4; DataStore 1.3.0, Okio, atomicfu, tracing 2.0.1 and the settings codec/repository. The largest single dependency step so far; re-measure with R8/shrinking enabled before a release-size claim. `androidx.graphics.path` is still the only native library. |
| `app-release-unsigned.apk` (P2.6) | 39,986,213 B (38.13 MiB) | +28,967,388 B vs P2.5 (11,018,825 B); Tesseract4Android 4.9.0 native Tesseract/Leptonica/JPEG/PNG `.so` across `arm64-v8a` (7.53 MB), `armeabi-v7a` (5.53 MB), `x86` (7.83 MB) and `x86_64` (7.97 MB) uncompressed entries, about 28.9 MB compressed total, plus the Java binding classes. No ABI splits or R8 are enabled yet, so per-device download size is overestimated. |
| `app-release-unsigned.apk` (P2.7) | 39,986,213 B (38.13 MiB) | Unchanged from P2.6: P2.7 added only Kotlin (Myanmar mapping, companion packs, text-quality classifier), no dependency or native artifact. |
| `app-release-unsigned.apk` (P2.8) | 40,018,981 B (38.16 MiB) | +32,768 B vs P2.7: Kotlin layout/table contracts, projection engines and Android bitmap decoder only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.9) | 40,068,133 B (38.21 MiB) | +49,152 B vs P2.8: Kotlin quality/preprocessing contracts, signal engines, planner, pure operations and Android bitmap decoder only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.10) | 40,068,133 B (38.21 MiB) | Unchanged vs P2.9: Kotlin layout composition contracts, projection region classifier/reading-order resolver and engine extension only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.11) | 40,084,517 B (38.23 MiB) | +16,384 B vs P2.10: Kotlin table span/covered-slot contracts and conservative projection-engine inference only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.12) | 40,100,901 B (38.24 MiB) | +16,384 B vs P2.11: Kotlin maths contract/coordinator and unsupported-only engine plus bounds decoder only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.14) | 40,133,669 B (38.27 MiB) | +16,384 B vs P2.13: Kotlin IR confidence/provenance/uncertainty model, v1→v2 migration, aggregator and validator changes only; no dependency, module or native artifact change (144 modules, 24 `.so` files). |
| `app-release-unsigned.apk` (P2.15) | 40,222,717 B (38.36 MiB) | +89,048 B vs P2.14: Kotlin review session/IR mapping, atomic file repository, Compose review UI and localized strings only; no dependency or native artifact change (24 `.so` files re-checked). |
| `app-debug.apk` (P1.2) | 14,120,430 B (13.47 MiB) | DEX including test/tooling; rest similar to release |

DEX attribution from `apkanalyzer dex packages` (defined class bytes, 11.35 MB total): `androidx` 9.32 MB — Compose 7.65 MB (Material 3 2.63, foundation 2.07, UI 1.86, runtime 0.72, animation 0.35), core 0.60, collection 0.37, window 0.18, lifecycle 0.11 — `kotlin` 0.93 MB, `kotlinx` 0.67 MB, app code 0.37 MB.

Interpretation: Compose + Material 3 are about 67% of DEX bytes, which is expected for a Compose-only app. The 9.0 MiB figure is an **upper bound**: R8, resource shrinking and per-ABI splits are not enabled yet, and they should be measured before any size claim is made for a release. No dependency was removed on size grounds.

## 6. Available updates at audit time

Lint's version checks against the configured repositories on 2026-12-13:

| Item | Pinned | Available | Decision |
|---|---|---|---|
| Gradle wrapper | 9.6.0 | 9.9.4 | Defer; verify AGP 9.5.3 compatibility before bumping. |
| Kotlin Compose/serialization plugins | 2.2.10 | 2.5.0 | Defer; Kotlin upgrades need stdlib alignment and a Compose compiler compatibility check. |
| `kotlinx-serialization-json` | 1.9.0 | 1.13.0 | Defer to a dedicated upgrade with IR round-trip tests. |
| `kotlinx-coroutines` | 1.9.0 | 1.11.0 | Defer to the same upgrade. |
| Screenshot validation API | 0.0.1-alpha16 | 0.0.1-alpha17 | Take with the next screenshot-reference change; the engine is still alpha. |
| Compose BOM, Material 3, Activity, Core, Lifecycle, AndroidX Test | as pinned | none reported | Current. |

P0.10 deliberately changed no version: an audit that silently upgrades cannot distinguish a regression from a measurement.

## 7. Evaluated candidates and rejections (not in the build)

| Area | Candidate | Status and reason |
|---|---|---|
| DI | Hilt | Candidate for Phase 1. Verify current AGP/KSP compatibility before adoption; do not add during Phase 0. |
| DB | Room | **Adopted in P1.2** (2.8.5 + KSP 2.3.15, Apache-2.0), with committed schema export, `MigrationTestHelper` and no destructive fallback (ADR-0019). |
| Settings | DataStore | **Adopted in P1.5** (Preferences DataStore 1.3.0, Apache-2.0) behind `domain.settings.SettingsRepository`; see §1 and ADR-0022. |
| Jobs | WorkManager | **Adopted in P1.4** (2.12.0, Apache-2.0) behind `domain.job.JobRepository`; see §1 and ADR-0021. |
| Images | Coil / Android `ImageDecoder` | Not adopted. P2.4 reads only bounded byte headers for metadata and does not decode rasters; prefer platform decoding only when a real rendering/caching need appears. |
| PDF preview | Android `PdfRenderer` / `PdfRendererPreV` | API 26+ rendering; API 35+ text/selection APIs; API 30-34 uses `PdfRendererPreV` only with S extension >= 13 (P2.1 compile-verified, not device-tested); API 26-29 render-only. |
| PDF text/geometry | Platform `getTextContents()` / `selectContent()` via P2.1 `PlatformPdfTextExtractor` | Compose-free, typed platform adapter. `getTextContents()` bounds were empty in P0.5; selection supplies line bounds where available. Line/page caps flag partial success. No app dependency. |
| PDF export | Native PDF 1.4 writer | Implemented in P4.1 with platform Kotlin/Java APIs. PDF text, pagination, PNG/JPEG-compatible caller-supplied rasters, structural validation and typed loss reports; no PDF library dependency added. |
| PDF embedded assets/fonts | Platform alt text only; maintained PDFium wrapper / PDFBox | Platform exposes alt text only. `com.tom-roush:pdfbox-android:2.0.27.0` desk-rejected (last release Jan 2023, 3.1 MB AAR, vulnerable BouncyCastle). Evaluate PDFium in P2.4 only if original assets/fonts are required. |
| PDF parsing | PDFBox Android port / alternatives | No third-party parser adopted; P2.1 uses platform APIs for supported tiers and reports text unavailable on render-only tiers. |
| DOCX parsing | Native `java.util.zip` + SAX | Implemented in P2.2 behind `domain.docx.DocxImportEngine`; streaming paragraph/run/style/table mapping, actual decompression/XML limits, cancellation and byte-for-byte unknown-part preservation. P2.4 adds inline embedded-image extraction through `data.image.NativeEmbeddedImageExtractor`. No dependency added (ADR-0024, ADR-0026). |
| DOCX export | Native OOXML package writer | Implemented in P4.2 with `java.util.zip`, platform XML APIs and bounded in-process PNG encoding. Writes paragraphs, styles, hyperlinks, tables and embedded rasters; no DOCX library dependency added. |
| PPTX export | Native PresentationML package writer | Implemented in P4.3 with `java.util.zip`, platform XML APIs and the shared bounded in-process PNG encoder (`ExportPngEncoder`). Writes presentation/slides/masters/layouts/theme/charts/media plus structural package validation; output is verified by `PptxOutputValidator`. No PPTX library dependency added. |
| HTML export | Native HTML5 string writer | Implemented in P4.4 with escaped UTF-8 semantic markup, safe hyperlink filtering, PNG data URIs and `HtmlOutputValidator`; no HTML library dependency added. |
| Markdown export | Native Markdown writer | Implemented in P4.4 with escaped semantic Markdown, pipe tables, fenced code, safe hyperlinks, PNG data URIs and `MarkdownOutputValidator`; no Markdown library dependency added. |
| Fidelity report | Native domain model/reporter/formatter | Implemented in P4.5 over `DocumentIr` + `ExportReport`; classifies converted/approximated/preserved-only/lost elements, summarizes document-level notices, counts and output verification; no dependency added. |
| DOCX library | Apache POI / `poi-on-android` | `poi-ooxml` needs StAX/`java.awt`; the shaded port needs startup property overrides and adds XMLBeans, Commons Compress/IO and a large method count. Rejected in P0.6. |
| DOCX library | docx4j | JAXB-heavy; the public Android sample pins 3.3.4 (2017, API 23/26). Rejected in P0.6. |
| DOCX library | `org.zwobble.mammoth:mammoth` 1.13.0 (BSD-2-Clause) | Discards unknown parts and source mappings; traversal CVE fixed in 1.11.0. Rejected as import engine; optional preview adapter only. |
| PPTX parsing | Native `java.util.zip` + SAX | Implemented in P2.3 behind `domain.pptx.PptxImportEngine` with a PPTX-specific hardened package layer: slide order/size, text, shapes, connectors, groups, typed unsupported reporting and byte-for-byte unknown-part preservation. P2.4 adds non-media picture extraction through the shared image writer. No dependency added (ADR-0025, ADR-0026). |
| Embedded images | Native `java.io` + `MessageDigest` header probe | Implemented in P2.4 behind `domain.image.EmbeddedImageExtractor`: bounded streaming, SHA-256, PNG/JPEG/GIF/BMP/WebP dimensions and declared-type fallback, no full-raster decode, no-overwrite storage. No image library or native code added (ADR-0026). |
| PPTX library | Apache POI `XSLF` / docx4j / commercial SDK | Same Android StAX/`java.awt`/XMLBeans/JAXB limits recorded for DOCX, plus licensing cost. Rejected in P0.7. |
| OCR | Tesseract 5 via Tesseract4Android 4.9.0 | Apache-2.0 wrapper (Tesseract 5.5.1), custom `tessdata`; `tessdata_fast/mya` 4.64 MB. Only ready-made offline Myanmar candidate; P0.8 measured 30.8% mean CER on a synthetic corpus, so P2.7 must benchmark real data. No dependency added yet. |
| OCR Myanmar model | `tessdata_fast/mya` / `tessdata_best/mya` | 4.64 MB (measured) vs 14.97 MB (unmeasured; WASM init failed). Apache-2.0; pin version/checksum/license in the P2.5 model-pack manager. |
| OCR | Google ML Kit Text Recognition v2 | Proprietary on-device SDK; no Myanmar script model. Rejected. |
| OCR | PaddleOCR PP-OCRv5/v6 | Apache-2.0 with Android ONNX demo, but no Burmese model. Rejected. |
| OCR | EasyOCR | Apache-2.0, PyTorch-oriented, no Burmese model, not Android-first. Rejected. |
| OCR alternative | Custom-trained recognizer / ONNX Runtime Mobile / TFLite | Fallback if Tesseract fails the P2.7 gate; needs a licensed corpus and a separate benchmark. |
| Handwriting | TrOCR small handwritten (`Xenova/trocr-small-handwritten`, MIT, revision `02bea33c`) | **Measured in `tools/handwriting_spike/` only**, not a dependency. ONNX q8 encoder+decoder 60.66 MB + 4.29 MB tokenizer; 24.9% mean CER on 20 in-domain IAM English lines, ~2.1 s/line on desktop CPU. English-only; no Android run; not adopted. |
| Handwriting | `ethanhan12/burmese_line_level_ocr` (CRNN+CTC, PyTorch) | Desk-researched only. **CC BY-NC-SA 4.0 (non-commercial)**; author-reported 21.75% CER on BHSD validation (in-domain) and 19.4% on real receipts. Not Android-ready and unusable commercially without a license change; excluded from the product. |
| Handwriting | ML Kit Digital Ink Recognition | Proprietary on-device SDK. Supports Burmese `my` and English but consumes stroke paths (`Ink`), not document images; ML Kit Text Recognition still excludes Myanmar. Optional draw-on-screen note capture only; not adopted. |
| Handwriting | MyScript SDK | Commercial/proprietary; cost, binary size and Myanmar coverage unverified. Not adopted. |
| Handwriting | Kraken / PaddleOCR / EasyOCR | No ready Myanmar handwriting model; PyTorch-heavy with no verified Android path. Training experiments only. |
| Handwriting | Cloud handwriting OCR (e.g. Google Cloud Vision) | Network-based; sends document content off-device. Rejected for the initial release; optional future AI task only with explicit scope consent. |
| Handwriting data | `DatarrX/Burmese-Handwritten-Sentence-Dataset` (BHSD) | CC BY 4.0; 2,850 sentence images/54 writers with writer-disjoint splits. Plausible training corpus for a future in-house model with attribution and legal review; not a runtime dependency. |
| Handwriting | Dedicated on-device handwriting model | Not adopted. Any future engine must define script-specific acceptance thresholds and measure on-device before adoption; do not assume English/Myanmar parity. |
| Handwriting integration | Compose-free contract/coordinator and unsupported-only engine | Implemented in P2.13 using platform APIs/Kotlin/coroutines only. P0.13 did not qualify an Android-ready, appropriately licensed recognizer; no model, downloader, runtime dependency, native library or license adoption was made (ADR-0035). |
| Layout/table/math | Pure-Kotlin projection baseline (P0.12, promoted in P2.8, extended in P2.10/P2.11) | **Measured host-JVM baseline**, not a dependency. P2.8 wraps the projection approach in production `domain.layout`/`data.layout` engines (ADR-0030) with bounded decoding, typed unsupported outcomes and explicit `Unknown` confidence/spans; P2.10 adds replaceable region-classifier/reading-order contracts and margin/body/table/equation region priors (ADR-0032); P2.11 adds conservative inferred axis-aligned spans and covered grid slots (ADR-0033). Column reading order F1 1.0 on clean synthetic pages; 4x5 borderless table exact; 2/2 simple merged spans recovered with 10 anchors/2 covered slots; equation region prior 4/5 with 0 false positives on text. No APK-size or native-code change. Remains the interim detector shape for P2.12. |
| Layout | Tesseract 5 via Tesseract4Android 4.9.0 | Apache-2.0, desk-reviewed only. Reuses the P0.8 runtime; AAR size and Android memory/latency unmeasured. P0.8 measured 30.8% mean Myanmar CER. Viable as a line/word-box source after P2.7, not a layout authority. |
| Layout/table | PaddleOCR PP-StructureV3 / PP-DocLayout (Apache-2.0); DocLayout-YOLO (license to verify); Table Transformer (MIT) | Desk-reviewed only; no model size, Android memory, latency, conversion cost or real-data accuracy measured. ONNX Runtime Mobile or TFLite plus conversion required. P2.10/P2.11 stayed on the pure-Kotlin projection priors; benchmark before any later adoption. |
| Layout/table/math | Replaceable analysis engines | No single-library commitment; measure accuracy, memory and on-device size before adopting anything. |
| Math | pix2tex / LaTeX-OCR (MIT, verify weight terms) | Desk-reviewed only; PyTorch-first, needs ONNX/TFLite conversion; model size, Android memory, latency and formula accuracy unmeasured. P2.12 adds a replaceable unsupported-only contract/coordinator and does not adopt the model (ADR-0034). |
| Math | Cloud maths OCR (e.g. Mathpix-class API) | Proprietary and network-based; sends document content off-device without a scope preview, against the local-first default. Rejected for the initial release. |
| Math | Android-compatible MathML/LaTeX renderer | Display only, not recognition. P3.6 desk review found no verified compatible, offline, appropriately licensed renderer to adopt; no dependency was added and P3.6 offers only a text-only preview. Re-evaluate in a dedicated ADR with compatibility/license/APK/on-device evidence (ADR-0045). |
| Image processing | OpenCV / Android graphics / ONNX preprocessing | Add only if required; preserve originals and variants. |
| Quality assessment | Custom metrics or evaluated engine | Must run offline and explain degradation reasons. |
| Network | OkHttp / Retrofit or Ktor | Select one coherent stack when AI/BYOK starts (P4.x); none in the build. |
| Charts | Custom renderer / evaluated chart library | Editable chart data model stays app-owned. |

## 8. Maintenance, compatibility and risk assessment

- Every shipped artifact is a stable-channel release from Google or JetBrains. None is deprecated, abandoned or a snapshot; the only alpha is the host-side screenshot engine, which never reaches the APK.
- Android compatibility is evidenced by the build itself: `assembleDebug`, `assembleRelease` and `lintDebug` pass at compileSdk 37.1/minSdk 26, and lint reports no `NewApi` or dependency-resolution errors. This does not prove runtime behaviour; device verification is tracked per feature.
- Known risks: (1) Kotlin plugin 2.2.10 vs stdlib 2.2.20 drift; (2) Gradle 9.6.0 behind 9.9.4; (3) alpha screenshot engine; (4) unminified release build; (5) no automated CVE/advisory scan or Gradle dependency verification (checksums/signatures).
- `com.android.tools.screenshot` and all test libraries are excluded from release packaging; the release APK was inspected to confirm no test classes are present.

## 9. Follow-ups before the first release

1. Add Gradle dependency verification and a CVE/advisory scan in CI (P1.x), then re-run this audit.
2. Generate a `NOTICES`/third-party license file from the measured license data; resolve the 15 modules without local license metadata at that point.
3. Measure R8 + resource shrinking + per-ABI splits and replace the unminified 9.0 MiB baseline with an optimized figure.
4. Revisit the deferred updates in §6 as one deliberate upgrade task with the full test suite, not incidentally during a feature.
5. Re-audit at every new runtime dependency (Room, Hilt, OCR, network, PDFium), since today's uniformly Apache-2.0 surface will change.

## 10. Benchmark tooling (P2.16)

P2.16 adds no app dependency, Gradle module or version change. The extraction benchmark harness
(`tools/bench/`) uses only the Python 3.12 standard library for scoring, manifest validation and
reporting; Pillow is used only by the existing synthetic fixture generators, Node and
`tesseract.js` are needed only by the optional host Tesseract.js adapter that reuses the existing
git-ignored `tools/ocr_bench` install, and local `tessdata_fast` model files remain uncommitted.
No scoring library was adopted, so no new license review is required. The Android device probe
uses existing androidTest JUnit dependencies only.
