package com.universaldocumentstudio.app.domain.layout

/** Page zone a projection candidate was found in. Zones do not overlap on a page. */
enum class LayoutRegionZone {
    TOP_MARGIN,
    BODY,
    BOTTOM_MARGIN,
}

/**
 * A proposed region before classification. It carries only geometry already observed on the
 * page: tight bounds, recovered line boxes, page zone and the body column/flow group it came
 * from. No text, confidence or inferred role is attached.
 */
data class LayoutRegionCandidate(
    val bounds: LayoutRect,
    val lines: List<LayoutRect>,
    val zone: LayoutRegionZone,
    val columnIndex: Int = 0,
) {
    init {
        require(lines.isNotEmpty()) { "a region candidate must contain at least one line" }
        require(columnIndex >= 0) { "columnIndex must not be negative" }
    }
}

/** A candidate paired with its structural role. */
data class LayoutRegionClassification(
    val candidate: LayoutRegionCandidate,
    val kind: LayoutRegionKind,
)

/**
 * Replaceable, Compose-free region-role classifier.
 *
 * Implementations must only return roles justified by the supplied geometry; they must not
 * invent text, confidence or region types.
 */
interface LayoutRegionClassifier {
    val classifierId: LayoutEngineId

    val classifierVersion: String?

    fun classify(
        candidate: LayoutRegionCandidate,
        pageWidthPx: Int,
        pageHeightPx: Int,
    ): LayoutRegionKind
}

/**
 * Replaceable, Compose-free reading-order resolver.
 *
 * [resolve] returns a permutation of the input indices in explicit reading order. It must not
 * drop, duplicate or invent candidates.
 */
interface LayoutReadingOrderResolver {
    val resolverId: LayoutEngineId

    val resolverVersion: String?

    fun resolve(classifications: List<LayoutRegionClassification>): List<Int>
}
