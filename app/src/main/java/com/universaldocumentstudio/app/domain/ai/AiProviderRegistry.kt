package com.universaldocumentstudio.app.domain.ai

/**
 * Immutable lookup of registered [AiProviderAdapter]s by provider id.
 *
 * The registry resolves only the exact provider id a caller asks for. It never falls back to or
 * silently switches to another provider or model, and it contains no built-in provider or model
 * catalog. Adapters are supplied by later tasks; an empty registry is valid and keeps AI absent
 * from the working app.
 */
class AiProviderRegistry(adapters: Iterable<AiProviderAdapter>) {
    private val adaptersById: Map<AiProviderId, AiProviderAdapter>

    init {
        val byId = LinkedHashMap<AiProviderId, AiProviderAdapter>()
        for (adapter in adapters) {
            val providerId = adapter.descriptor.providerId
            require(byId.put(providerId, adapter) == null) {
                "duplicate adapter for provider ${providerId.value}"
            }
        }
        adaptersById = byId.toMap()
    }

    /** Returns the adapter registered for exactly [providerId], or `null` when none is registered. */
    fun adapterFor(providerId: AiProviderId): AiProviderAdapter? = adaptersById[providerId]

    /** Descriptors of all registered adapters, sorted by provider id for deterministic display. */
    fun descriptors(): List<AiProviderDescriptor> =
        adaptersById.values.map { it.descriptor }.sortedBy { it.providerId.value }

    /**
     * True when [providerId] has an adapter and its descriptor advertises every capability in
     * [capabilities]. An unknown provider returns `false`; no other provider is considered.
     */
    fun supports(providerId: AiProviderId, capabilities: Set<AiCapability>): Boolean {
        val adapter = adaptersById[providerId] ?: return false
        return adapter.descriptor.capabilities.containsAll(capabilities)
    }
}
