# Universal Document IR — v2 (Approved)

Status: v1 approved in P0.3 and v2 approved in P2.14. Implemented in `com.universaldocumentstudio.app.domain.ir`; the DOCX and PPTX producers map into it and round-trip through the JSON codec. `DocumentIrMigrations.v1ToV2` upgrades existing v1 JSON. Rich text editing state stays outside the IR (ADR-0011). P3.3-P3.9 add production in-memory editor mappings for text, table, image/figure, equation, shape/connector/group and chart payloads (`DocumentIrTextEditor`, `DocumentIrTableEditor`, `DocumentIrImageEditor`, `DocumentIrEquationEditor`, `DocumentIrShapeEditor`, `DocumentIrChartEditor`), plus shared command history/typing coalescing and a versioned draft autosave repository/session (draft envelope version 1 embeds this IR v2 JSON, schema unchanged). Document loading and wiring autosave/persistence into screens remain pending; the P3.6-P3.8 routes are unwired, the editor screens stay in-memory samples, and no UI claims saved IR state yet.

The IR is the canonical, format-independent document model. It must not depend on Compose, Android
UI or a concrete PDF/DOCX/PPTX parser. Original bytes stay outside the IR and are referenced by
storage key.

## Wire format
- JSON, encoded with Kotlinx Serialization (`DocumentIrJson`).
- `schemaVersion` is required and currently `2`.
- Encoder settings: defaults included, nulls omitted, unknown keys ignored on decode.
- Newer `schemaVersion` values are rejected; older ones must pass through a registered
  `SchemaMigration` or decoding fails with a typed error.
- Unknown source data that the schema does not model is preserved in `extensions`
  (`Map<String, JsonElement>`) instead of being discarded.

## Required top-level fields
- `schemaVersion`
- `documentId`
- `title`
- `sourceInfo`
- `documentSettings`
- `sections[]` — reflowable content groups
- `pages[]` — fixed-layout pages with explicit size
- `assets[]` — references to external asset bytes and derived variants
- `uncertaintyRegions[]` — optional low-confidence/uncertain regions for review
- `metadata`
- `revisionInfo`

A document may use sections, pages or both (hybrid layout).

## Element common fields
Every `DocumentElement` carries:
- `id`
- `type`
- `parentId`
- `order`
- `layoutMode`: `flow` / `fixed`
- `bounds` (optional; original units retained)
- `style` (style reference plus inline style and unknown style extensions)
- `sourceMapping` (source kind, page index, bounds, package part, extraction method, raw text)
- `confidence` (optional; explicit `Unknown` or scale-tagged `Reported`)
- `provenance`: `UNKNOWN` / `DETECTED` / `RECOGNIZED` / `RECONSTRUCTED` / `INFERRED` / `UNCERTAIN` / `MISSING` / `USER_CORRECTED` / `USER_AUTHORED`
- `engine` (optional engine/model/pack/preprocessing/extraction provenance)
- `fieldConfidences[]` (optional per-field evidence with a critical flag)
- `editability`: `native` / `reconstructed` / `preserved` / `raster_fallback`
- `extensions` (unknown format data)

Element payloads are typed and optional. A validator checks that `type` and payload agree.

## Element types and components
Element types (`ElementType`):
- text: `paragraph`, `heading`, `list`
- structure: `header`, `footer`, `footnote`
- visual: `image`, `figure`, `shape`, `connector`, `group`
- data: `table`, `chart`
- math: `equation`
- annotation: `comment`, `highlight`, `note`
- `unknown` for preserved placeholders

Components embedded in a parent rather than listed as top-level elements:
- `TextRun`, `Hyperlink`, `ListInfo`, `ListItem`
- `TableRow`, `TableCell`, `ChartSeries`
- `AssetProvenance`

Sections and pages are top-level containers. Their `elements` lists hold the element types above.

## Confidence and uncertainty
- `Confidence.Unknown` is explicit absence of a score; it is never `0.0` and means "not reported",
  not "unlikely".
- `Confidence.Reported(value, scale, source)` records `PROBABILITY_0_1`, `PERCENT_0_100` or
  `LOGIT_UNBOUNDED` and validates finite/range constraints. Logits have no probability normalization
  and are not silently compared with probabilities.
- `ProvenanceState` distinguishes directly detected, OCR-recognized, layout-reconstructed, inferred,
  uncertain, missing and user-authored/corrected content.
- `EngineProvenance` records engine, model, pack version, preprocessing variant and extraction method.
- `ConfidenceAggregator` is conservative: critical fields first, worst comparable value, unknown or
  non-comparable evidence propagates `Unknown` and flags review; the mean is informational only.
  `ConfidencePolicy.lowConfidenceThreshold` (default `0.60`) is an uncalibrated product policy.
- `UncertaintyRegion` links id, provenance, confidence, optional source mapping, optional element id
  and a note. A region is review evidence, not a claim that content is incorrect (ADR-0036).

## Assets
- `DocumentAsset.storageRef` points to bytes in app-private storage; asset bytes and base64 are never
  inlined in the IR.
- `derivedFromAssetId` and `provenance` record preprocessing/derivation without overwriting sources.
- `sha256` supports integrity checks; originals, previews and OCR model files use distinct `kind`s.

## Preservation rules
- Preserve unknown OOXML parts and relationships where feasible.
- Keep original source coordinates and units.
- Do not discard unrecognized style properties.
- Store source page, bounds, package part, extraction method, provenance and confidence where
  available; use explicit `Unknown` rather than inventing a score.
- Keep raw OCR text alongside normalized text.
- Keep original asset bytes separately from previews/derived assets.
- Never invent missing text, table values, equations or visual details.

## Normalization and source mapping (P3.1)
`domain.normalize` converts extraction models into validated IR v2 and normalizes existing IR without a schema change:

- `IrNormalizer` stable-sorts sections and elements by existing `order` then source order, assigns contiguous zero-based orders and copies content, IDs, payloads, bounds, mappings, confidence, provenance, extensions and revisions unchanged. Invalid structure or duplicate page indices fail closed with validator issues.
- `PdfTextNormalizer` maps PDF runs to fixed-layout paragraphs with raw text, point bounds when reported, page part and hidden platform method evidence. Omitted pages and truncated pages produce diagnostics and are never invented as empty pages.
- `PrintedOcrNormalizer` maps a printed OCR page to a pixel-sized image page with recognized blocks (or one page paragraph), original confidence scale or explicit unknown, raw/normalized text, word blocks/confidence, engine, pack and preprocessing provenance retained. Words and page mean confidence remain retained metadata where no separate IR element exists.
- `LayoutNormalizer` maps layout regions to text-free reconstructed `UNKNOWN` placeholders with pixel bounds, hierarchy, region role, reading order, line geometry, diagnostics and unsupported features; it never invents text or payloads.
- Success returns the validated document plus a `NormalizationReport` with mapped/unmapped element IDs, counts of missing bounds/known confidence, deterministic order adjustments, typed diagnostics and a `SourceMappingIndex` queryable by owner, page, extraction method, source kind and package part. Diagnostics carry no document text.

## Versioning and migration policy
1. Increment `IR_SCHEMA_VERSION` for any change an existing decoder cannot read safely.
2. Add one `SchemaMigration` per version step; migrations run on the raw `JsonObject` before typed
   decoding and must advance `toVersion > fromVersion`.
3. Reject documents newer than the supported version instead of truncating them.
4. Fail loudly when a required migration is missing.
5. Add round-trip and migration tests for every schema change; regenerate golden fixtures if any.
6. v1→v2 is registered by default: a valid legacy `0.0..1.0` score becomes
   `Reported(..., PROBABILITY_0_1, source)`; missing/string/non-finite/out-of-range scores become
   `Unknown`; absent confidence stays absent; nothing is clamped or fabricated.

## Validation
`DocumentIrValidator` reports structural problems: duplicate section/page/element/asset/field IDs,
unknown parent/asset/element references, payload/type mismatches, confidence values that violate
their scale, `MISSING` content that carries text, negative bounds/region bounds, non-positive page
sizes and duplicate uncertainty-region IDs. It does not judge visual, semantic or calibration
fidelity.
