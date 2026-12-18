# ADR-0053: Global AI defaults and task overrides

## Status
Completed (2026-12-18). Implemented and committed as part of P5.5.

## Context
P5.4 introduced multiple API keys per provider with `selectedAsDefault` metadata and `selectDefault`/`clearDefault`/`rename` operations. P5.5 extends the routing configuration to support:
- A **global default** AI selection (provider + model + credential) that applies to all task kinds without an explicit override.
- **Per-task overrides** where one task kind can select a different provider/model/credential, taking precedence over the global default.
- A resolver where the task override wins, then the global default, otherwise "not configured" — never silently falling back to a different provider or model.

## Decision Drivers
- The vault (P5.4) stores credential metadata but has no task-aware routing or default-promotion logic.
- The model catalog (P5.3) supports dynamic discovery and favorites but has no routing or global/default semantics.
- The app needs a composable-free domain contract and an app-private file store for user preferences that survive restarts.
- No UI wiring, network client, provider adapter, or concrete AI tooling exists yet; the routing layer is purely data-configuration.

## Considered Options
1. **No global default, only per-task overrides**: Simpler but forces the user to configure every task kind, which is friction-heavy.
2. **Global default only, no task overrides**: Too restrictive; a user may want different models for different tasks (e.g., vision vs. text rewrite).
3. **Global default + per-task overrides with fallback to global**: Provides the best tradeoff: fast path for the common case, explicit override when needed, and a typed "not configured" state that prevents silent mis-routing.

## Decision
Implement global AI defaults plus per-task overrides with the following contract:

### Domain models (`AiRoutingModels.kt`)
- `AiTaskKind` — enumeration of supported task categories (REWRITE, GRAMMAR, TRANSLATION, DOCUMENT_QA, VISION, FIGURE_ASSISTANCE, TABLE_ASSISTANCE, CHART_ASSISTANCE), each declaring its required capabilities.
- `AiModelSelection` — a concrete provider id, model id and credential id triple; all three required.
- `AiSelectionSource` — `GLOBAL_DEFAULT` or `TASK_OVERRIDE`, tracking which level supplied the active selection.
- `AiRoutingConfiguration` — holds an optional global default and a map of task-override selections.
- `AiRouteSelection` — couples an `AiModelSelection` with its source level.
- `AiRoutingStateResult` — `Loaded(configuration)` or `Failed(reason, message)`.
- `AiRoutingUpdateResult` — `Updated(configuration)` or `Failed(reason, message)`.
- `AiRoutingResolution` — `Resolved(taskKind, selection, source, credentialLabel)`, `NotConfigured(taskKind)`, or `Failed(taskKind, source, reason, message)`.

### Service (`AiRoutingService.kt`)
- Reads/writes through `AiRoutingStore` (file-backed, atomic, fail-closed).
- `setGlobalDefault(selection)` — validates provider is registered and credential exists for that provider; a no-op if the current global default is the same selection.
- `clearGlobalDefault()` — removes the global default; a no-op if already absent.
- `setTaskOverride(taskKind, selection)` — validates provider, credential and the task kind's required capabilities; a no-op if the current override for that task kind is the same selection.
- `clearTaskOverride(taskKind)` — removes one task override; a no-op if absent.
- `resolve(taskKind)` — precedence: task override first, then global default, otherwise `NotConfigured`. Any validation failure returns `Failed` with the source level; no other level is tried.

### Persistence (`FileAiRoutingStore.kt` + `AiRoutingCodec.kt`)
- Versioned JSON `routing.json` under app-private `files/ai-routing/`.
- Encoding sorts task overrides by enum order for deterministic files.
- Decoding returns `null` for blank, malformed, unsupported version, unknown or duplicate task kinds, invalid provider/model/credential ids — so callers fail closed instead of returning partial or invented configuration.
- Unknown JSON fields are tolerated for forward compatibility.
- Writes go through a synced temporary file and atomic move; a crash or I/O failure cannot leave a half-written file.
- Write failures return `false` without modifying the stored file.

### Resolution precedence (no silent fallbacks)
1. Task override for the kind → `Resolved` with `TASK_OVERRIDE` source and the credential's user label.
2. Global default → `Resolved` with `GLOBAL_DEFAULT` source and the credential's user label.
3. Neither exists → `NotConfigured` for that task kind.

### Key invariants
- A task override never silently promotes when the global default changes; the override stays in effect.
- A global default is never silently promoted when a task override is cleared; the task kind falls to `NotConfigured` unless another override exists.
- Corrupt, unsupported, oversized or invalid stored data yields `null` from `read()` so callers fail closed.
- The store never reads or reveals secrets; it only stores provider ids, credential ids and model ids.
- Repeating a current value or clearing an absent value is a successful no-op without writes.

### Test coverage
- 22 focused host-JVM tests covering: task kind enumeration, configuration construction, override precedence, global default resolution, clearing, validation rejection, unregistered provider, credential not found, provider mismatch, capability unsupported, repeat/no-op without writes, unreadable configuration, write failure keeps previous state, and codec round-trip/fail-closed/unknown-field tolerance.

### Dependencies
- No new runtime dependency. Uses only `kotlinx.serialization` (already a project dependency) and Android `Context.filesDir` (framework).
- No Room, no IR schema change, no concrete provider adapter, no network client.

### Recorded as
- `docs/DECISIONS/ADR-0053-multiple-keys-per-provider.md`.

## Consequences
- Users can set one global default and override per task kind; the app will not guess or silently switch.
- When neither a global default nor a task override exists, AI features that require a selection must show a "not configured" state rather than picking an arbitrary provider/model/credential.
- The routing layer is entirely Compose-free and domain-only; no UI, no network, no provider adapter, no vault secret access, no IR or Room change.
- Corrupt or unsaved configuration falls back to an empty (not-configured) state, which is visible to callers through `AiRoutingStateResult.Failed` or `AiRoutingResolution.NotConfigured`.
