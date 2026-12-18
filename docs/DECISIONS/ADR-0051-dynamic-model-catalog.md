# ADR-0051: Dynamic model catalog discovery and cache (P5.3)

- Status: Accepted
- Date: 2026-12-18
- Related: ADR-0001, ADR-0049, ADR-0050, `docs/specs/AI_BYOK.md`, `docs/SECURITY_PRIVACY.md`, `docs/ARCHITECTURE.md`

## Context

Phase 5 is optional BYOK AI, and AI setup must never be required for import,
extraction, editing or export. P5.1 supplies the encrypted credential store and
P5.2 defines the provider-neutral generation adapter contract with a
`supportsModelDiscovery` descriptor flag. `docs/specs/AI_BYOK.md` requires
dynamic model discovery where a provider supports it, a labelled user-entered
model ID fallback where it does not, a cache carrying fetched time, provider,
API version and expiry, search, capability filters, recently used models,
favorites and refresh, with no hard-coded model lists. No network client,
concrete provider adapter, provider-specific JSON parsing, health diagnostics
(P5.6), selection/defaults (P5.4/P5.5), usage guardrails (P5.7) or AI UI
(UI.10) belongs in P5.3.

## Decision

1. **Discovery source boundary separate from generation.** `domain.ai` adds
   `AiModelDiscoverySource` with `suspend fun discoverModels(auth)` returning
   `AiModelDiscoveryResult`: `Success(models, apiVersion?)`, `Unsupported` or
   `Failure(AiProviderError)`. An `AiProviderAdapter` implements it only when
   its descriptor sets `supportsModelDiscovery = true`. The discovery source
   must return only provider-reported models, use `Unsupported` when no model
   listing exists, report typed errors, propagate `CancellationException`,
   never retry silently and never log credential material. No provider endpoint,
   JSON shape, concrete adapter or model ID is built in.

2. **Exact-provider refresh service.** `AiModelCatalogService` takes an
   `AiProviderRegistry`, an `AiModelCatalogStore`, an injectable clock and a
   cache TTL (default 24 hours, allowed 1 ms to 30 days). `refresh` requires
   the credential's provider to match the requested provider, resolves only the
   exact registered adapter, and returns `Unsupported` when the descriptor flag
   is false or the adapter does not implement `AiModelDiscoverySource`. Provider
   failures pass through unchanged. A failed, unsupported or cancelled refresh
   never changes the stored catalog. A successful snapshot uses the service
   clock and TTL and replaces only the cached snapshot, preserving favorites,
   recently used models and user-entered model IDs. If the store write fails,
   the fresh snapshot is returned with `cached = false` and the previous stored
   state remains on disk.

3. **Snapshot cache metadata and bounds.** `AiModelCatalogSnapshot` stores
   `providerId`, an optional provider-reported `apiVersion` (1-80 non-blank
   control-free characters), 0-2,000 unique discovered models, non-negative
   `fetchedAtEpochMillis` and a strictly later `expiresAtEpochMillis`. Expiry is
   informational: nothing refreshes silently, and stale snapshots are not
   presented as fresh. `isExpiredAt(now)` is inclusive at the expiry instant.

4. **Honest model metadata and user-entered fallback.** `AiCatalogModel` has a
   model ID, optional display name (1-80 non-blank control-free characters),
   optional declared capabilities and an `origin` of `DISCOVERED` or
   `USER_ENTERED`. `capabilities = null` means the provider did not declare
   capabilities and is never treated as support; an empty set means capabilities
   were declared and none were reported. `AiCatalogModel.userEntered(modelId)`
   creates a labelled manual entry with unknown capabilities, and the model
   rejects declared capabilities on user-entered entries. Snapshots and
   discovery success payloads contain only discovered entries.

5. **Per-provider catalog state and bounded user metadata.**
   `AiModelCatalogState` combines the cached snapshot with:
   - `userEnteredModels` (at most 100 unique IDs),
   - `favorites` (at most 500 IDs),
   - `recentlyUsed` (at most 50 unique IDs, most recent first).
   User metadata may mention IDs absent from the current snapshot and is kept
   when discovery fails or is unsupported. `query(AiModelCatalogQuery)` merges
   discovered and user-entered entries (a discovered entry wins when the same
   ID exists in both), searches model ID and display name with trimmed
   case-insensitive substring matching, and filters by required capabilities.
   Entries with unknown declared capabilities, including all user-entered
   entries, never match a non-empty capability filter. Results sort favorites
   first, then recently used models by recency, then model ID.

6. **Atomic app-private catalog cache.** `AiModelCatalogStore` is the
   persistence boundary: `read(providerId)` returns empty state for absent or
   unreadable records, and `write(state)` returns `false` on storage failure.
   `data.ai.FileAiModelCatalogStore` stores all provider states in a versioned
   `catalog.json` under app-private `files/ai-model-catalog`, using a synced
   temporary file and atomic move, with a 2 MiB file bound and mutex-serialized
   IO. The file contains no credentials, secrets or document content. A corrupt,
   oversized, unsupported-version or structurally invalid file fails closed to
   empty state; the next successful write replaces it. Existing backup rules
   exclude the whole app-private root, so the cache is not backed up.

7. **Typed update outcomes and tests.** `AiModelCatalogUpdateResult` reports
   `Updated(state)` or `Failed(STORAGE_FAILURE | LIMIT_REACHED, message)`.
   Mutations serialize read-modify-write, skip writes for no-op changes and
   enforce the state limits. Host-JVM tests (`AiModelCatalogModelsTest` 5,
   `AiModelCatalogServiceTest` 7, `AiModelCatalogCodecTest` 4,
   `FileAiModelCatalogStoreTest` 4) cover validation, query ordering and
   capability honesty, refresh/cache preservation, unsupported and failure
   outcomes, credential mismatch/unregistered provider, uncached success,
   invalid clock, limits, storage failure, cancellation propagation, codec
   determinism/fail-closed decoding, persistence across instances, provider
   isolation, corrupt/oversized files and write failure. No network or device
   test is needed because no transport or UI exists.

8. **Out of scope.** No HTTP client, concrete provider adapter, provider base
   URL or endpoint parsing, network security configuration, health/status
   checks, multiple-key selection/defaults, global defaults or task overrides,
   usage guardrails, request preview, retry policy, UI, dependency, Room schema
   or Document IR schema change. Nothing calls the catalog service yet, so AI
   remains absent from the working app.

## Consequences

- Later Phase 5 tasks and UI.10 can present a provider's discovered models,
  search/filter them, keep favorites and recent selections, and fall back to an
  explicitly labelled user-entered model ID without coupling UI to a provider
  SDK.
- Real discovery behavior, provider-reported capability metadata, API version
  semantics, latency, error mapping and model-list churn remain unverified
  until concrete adapters exist.
- The cache is rebuildable: corruption returns empty state instead of failing
  closed with an error, so user-entered model IDs, favorites and recent entries
  stored in the same file can be lost on corruption and must be re-entered.
  Durable user preferences will be revisited with global defaults/overrides
  (P5.5) and AI settings UI (UI.10).
