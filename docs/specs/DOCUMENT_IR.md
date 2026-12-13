# Universal Document IR — v1 (Approved)

Status: approved in P0.3. Implemented in `com.universaldocumentstudio.app.domain.ir`; the DOCX and PPTX spikes map into it and round-trip through the JSON codec. Rich text editing state stays outside the IR (ADR-0011), and no production parser or editor maps to it yet.

The IR is the canonical, format-independent document model. It must not depend on Compose, Android
UI or a concrete PDF/DOCX/PPTX parser. Original bytes stay outside the IR and are referenced by
storage key.

## Wire format
- JSON, encoded with Kotlinx Serialization (`DocumentIrJson`).
- `schemaVersion` is required and currently `1`.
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
- `confidence` (score 0..1 plus source)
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

## Assets
- `DocumentAsset.storageRef` points to bytes in app-private storage; asset bytes and base64 are never
  inlined in the IR.
- `derivedFromAssetId` and `provenance` record preprocessing/derivation without overwriting sources.
- `sha256` supports integrity checks; originals, previews and OCR model files use distinct `kind`s.

## Preservation rules
- Preserve unknown OOXML parts and relationships where feasible.
- Keep original source coordinates and units.
- Do not discard unrecognized style properties.
- Store source page, bounds, package part, extraction method and confidence where available.
- Keep raw OCR text alongside normalized text.
- Keep original asset bytes separately from previews/derived assets.
- Never invent missing text, table values, equations or visual details.

## Versioning and migration policy
1. Increment `IR_SCHEMA_VERSION` for any change an existing decoder cannot read safely.
2. Add one `SchemaMigration` per version step; migrations run on the raw `JsonObject` before typed
   decoding and must advance `toVersion > fromVersion`.
3. Reject documents newer than the supported version instead of truncating them.
4. Fail loudly when a required migration is missing.
5. Add round-trip and migration tests for every schema change; regenerate golden fixtures if any.

## Validation
`DocumentIrValidator` reports structural problems: duplicate section/page/element/asset IDs, unknown
parent or asset references, payload/type mismatches, out-of-range confidence, negative bounds and
non-positive page sizes. It does not judge visual or semantic fidelity.
