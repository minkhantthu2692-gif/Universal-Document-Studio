package com.universaldocumentstudio.app.data.layout

import com.universaldocumentstudio.app.domain.layout.LayoutEngineId
import com.universaldocumentstudio.app.domain.layout.LayoutReadingOrderResolver
import com.universaldocumentstudio.app.domain.layout.LayoutRegionClassification
import com.universaldocumentstudio.app.domain.layout.LayoutRegionZone

/**
 * Projection reading order: top-margin regions first, then body regions column-by-column and
 * top-to-bottom within each column (or top-to-bottom in a single-flow column), then
 * bottom-margin regions. Ties fall back to bounds and input index so the order is deterministic.
 */
class ProjectionReadingOrderResolver : LayoutReadingOrderResolver {
    override val resolverId: LayoutEngineId = LayoutEngineId("projection-reading-order")

    override val resolverVersion: String = ENGINE_VERSION

    override fun resolve(classifications: List<LayoutRegionClassification>): List<Int> =
        classifications.indices.sortedWith(
            compareBy<Int>(
                { zoneRank(classifications[it].candidate.zone) },
                { bodyColumnRank(classifications[it]) },
                { classifications[it].candidate.bounds.top },
                { classifications[it].candidate.bounds.left },
                { it },
            ),
        )

    private fun zoneRank(zone: LayoutRegionZone): Int = when (zone) {
        LayoutRegionZone.TOP_MARGIN -> 0
        LayoutRegionZone.BODY -> 1
        LayoutRegionZone.BOTTOM_MARGIN -> 2
    }

    private fun bodyColumnRank(classification: LayoutRegionClassification): Int =
        if (classification.candidate.zone == LayoutRegionZone.BODY) {
            classification.candidate.columnIndex
        } else {
            0
        }

    companion object {
        const val ENGINE_VERSION: String = "1"
    }
}
