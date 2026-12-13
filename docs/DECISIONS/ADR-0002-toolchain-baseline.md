# ADR-0002: Android Toolchain and Module Baseline (P0.1)

- Status: Accepted
- Date: 2026-12-13

## Context
The workspace is greenfield. The available build environment provides Android SDK platforms 34-37 and build-tools 36.0.0, and only Android Studio's bundled JDK 25. Gradle 8.x cannot run on JDK 25, so the build must use Gradle 9.1 or newer.

## Decisions
1. Android Gradle Plugin 9.5.3 (current stable at the time of implementation) with Gradle 9.6.0, the AGP 9.5 minimum/default.
2. Use AGP built-in Kotlin. Do not apply `org.jetbrains.kotlin.android`; declare only `org.jetbrains.kotlin.plugin.compose` (2.2.10), which aligns KGP with AGP 9.5's default.
3. Compose BOM 2026.12.00, Activity Compose 1.13.0, Core KTX 1.19.1, Lifecycle 2.11.1 (stable versions).
4. `compileSdk` = API 37.1 (AGP minor-level block), `targetSdk` = 37, `minSdk` = 26. The stable Compose BOM 2026.12.00 requires compiling against API 37.1, so Android SDK Platform 37.1 must be installed.
5. Compile Java/Kotlin to JVM 17 while running Gradle on the available JDK 25 (supported by Gradle 9.1+ and AGP 9.5).
6. P0.1 uses one `:app` Gradle module plus a version catalog. Build-logic convention plugins are deferred until a second module exists, to keep the skeleton small and reduce build-tool risk. This intentionally narrows the wording of the earlier STATUS note that mentioned convention plugins in the same task.
7. Use XML resource themes only as the platform launch theme; all app UI uses Compose Material 3.

## Consequences
- The build environment must support Gradle 9.6.0 and JDK 17+. Builds need network access to fetch AGP, Kotlin, Compose and AndroidX artifacts.
- AGP built-in Kotlin means `kapt` is not available; future annotation processors must use KSP.
- Convention plugins and multi-module extraction structure will be introduced when the first library module is added, not in P0.1.
- Dependency versions are pinned in `gradle/libs.versions.toml`; upgrades require verification and an ADR update when significant.

## Verification sources
- AGP 9.5 compatibility: Gradle 9.6.0 minimum/default, build-tools 36.0.0, max API 37, JDK 17 minimum.
- Gradle 9.3.1+ compatibility matrix: Java 25 supported for running Gradle from 9.1.0.
- Google Maven metadata for AGP, Compose BOM and AndroidX versions.
