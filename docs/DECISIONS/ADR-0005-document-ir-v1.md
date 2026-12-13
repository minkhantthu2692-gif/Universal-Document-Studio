# ADR-0005: Universal Document IR v1 (P0.3)

- Status: Accepted
- Date: 2026-12-13

## Context
P0.3 requires a versioned Universal Document IR with serializable types, a migration strategy and
round-trip tests. It must stay independent of Compose and of PDF/DOCX/PPTX parsing, preserve source
and unknown data, and support both reflowable and fixed-layout documents. No parser or editor UI is
in scope.

## Decisions
1. Use a flat node model: `DocumentElement` holds the common fields plus optional, typed payloads
   (`text`, `list`, `image`, `figure`, `shape`, `connector`, `group`, `table`, `chart`, `equation`,
   `annotation`) selected by `ElementType`. This keeps the wire schema additive and forward-tolerant;
   `DocumentIrValidator` enforces that type and payload agree.
2. Serialize with Kotlinx Serialization JSON version 1.9.0 (`org.jetbrains.kotlinx`), which matches
   the Kotlin 2.2.x toolchain. Enable defaults, omit nulls and ignore unknown keys.
3. Keep the IR in the `app` module under `com.universaldocumentstudio.app.domain.ir` with no Compose
   imports. A dedicated Gradle module is deferred until more domain code exists; moving the package
   later is mechanical.
4. Store original and derived asset bytes outside the IR. `DocumentAsset.storageRef` is a key into
   app-private storage, with `derivedFromAssetId`, `provenance` and `sha256` for traceability.
5. Carry provenance on elements: `SourceMapping` (source kind, page, bounds, package part,
   extraction method, raw text), `Confidence`, `Editability` and `extensions`.
6. Gate decoding on `schemaVersion`. Reject newer versions; run registered `SchemaMigration`s on the
   raw `JsonObject` for older versions; throw typed errors for missing versions or migrations.
7. Add `DocumentIrValidator` for structural issues that typed decoding cannot catch in a flat model
   (duplicate IDs, dangling parent/asset references, payload/type mismatches, invalid ranges).
8. Test with JVM round-trip, unknown-field, large-document, version and migration cases.

## Consequences
- The flat payload model trades compile-time exhaustiveness for an evolvable schema. Producers must
  set the matching payload, and the validator is the guardrail in tests and at ingest boundaries.
- Adding a new element family or optional field is backward compatible within the same schema
  version; removing or changing semantics requires a version bump and migration.
- Asset bytes are not self-contained in an IR export. Any future single-file export must bundle
  assets explicitly and record their hashes.
- The IR is JSON today; the codec boundary keeps a future binary format possible.
- Module extraction, Room persistence and repository interfaces remain future tasks.

## Verification sources
- Kotlinx Serialization releases and setup: `https://github.com/Kotlin/kotlinx.serialization`
- Kotlinx Serialization 1.9.0 targets Kotlin 2.2 (matches the project toolchain).
- Test commands: `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`.
