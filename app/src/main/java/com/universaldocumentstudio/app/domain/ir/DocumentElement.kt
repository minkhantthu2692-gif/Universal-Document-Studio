package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Content kinds that can appear as children of a section or page.
 *
 * Sections and pages are top-level containers, while text runs, hyperlinks, table cells and chart
 * series are components of their parent element rather than standalone list elements.
 */
@Serializable
enum class ElementType {
    @SerialName("paragraph")
    PARAGRAPH,

    @SerialName("heading")
    HEADING,

    @SerialName("list")
    LIST,

    @SerialName("header")
    HEADER,

    @SerialName("footer")
    FOOTER,

    @SerialName("footnote")
    FOOTNOTE,

    @SerialName("image")
    IMAGE,

    @SerialName("figure")
    FIGURE,

    @SerialName("shape")
    SHAPE,

    @SerialName("connector")
    CONNECTOR,

    @SerialName("group")
    GROUP,

    @SerialName("table")
    TABLE,

    @SerialName("chart")
    CHART,

    @SerialName("equation")
    EQUATION,

    @SerialName("comment")
    COMMENT,

    @SerialName("highlight")
    HIGHLIGHT,

    @SerialName("note")
    NOTE,

    @SerialName("unknown")
    UNKNOWN,
}

/**
 * A single addressable content node.
 *
 * The flat node shape keeps the wire schema forward-compatible: new optional payloads and enum
 * values can be added without changing the surrounding structure. [extensions] preserves format
 * data that the current schema does not model so it can survive a save round-trip.
 */
@Serializable
data class DocumentElement(
    val id: String,
    val type: ElementType,
    val parentId: String? = null,
    val order: Int = 0,
    val layoutMode: LayoutMode = LayoutMode.FLOW,
    val bounds: Bounds? = null,
    val style: ElementStyle? = null,
    val sourceMapping: SourceMapping? = null,
    val confidence: Confidence? = null,
    val provenance: ProvenanceState = ProvenanceState.UNKNOWN,
    val engine: EngineProvenance? = null,
    val fieldConfidences: List<ConfidenceField> = emptyList(),
    val editability: Editability = Editability.NATIVE,
    val extensions: Map<String, JsonElement> = emptyMap(),
    val text: TextPayload? = null,
    val list: ListPayload? = null,
    val image: ImagePayload? = null,
    val figure: FigurePayload? = null,
    val shape: ShapePayload? = null,
    val connector: ConnectorPayload? = null,
    val group: GroupPayload? = null,
    val table: TablePayload? = null,
    val chart: ChartPayload? = null,
    val equation: EquationPayload? = null,
    val annotation: AnnotationPayload? = null,
)

@Serializable
enum class TextRole {
    BODY,
    TITLE,
    SUBTITLE,
    HEADING,
    CAPTION,
    QUOTE,
    CODE,
    OTHER,
}

@Serializable
enum class TextDirection {
    LTR,
    RTL,
    AUTO,
}

@Serializable
enum class HyperlinkKind {
    URL,
    INTERNAL,
    EMAIL,
    FILE,
    UNKNOWN,
}

@Serializable
data class TextPayload(
    val role: TextRole = TextRole.BODY,
    val plainText: String = "",
    val rawText: String? = null,
    val runs: List<TextRun> = emptyList(),
    val languageTag: String? = null,
    val direction: TextDirection = TextDirection.AUTO,
    val listInfo: ListInfo? = null,
)

@Serializable
data class TextRun(
    val text: String,
    val style: InlineStyle? = null,
    val sourceMapping: SourceMapping? = null,
    val confidence: Confidence? = null,
    val hyperlink: Hyperlink? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Hyperlink(
    val target: String,
    val tooltip: String? = null,
    val kind: HyperlinkKind = HyperlinkKind.URL,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class ListInfo(
    val ordered: Boolean = false,
    val level: Int = 0,
    val marker: String? = null,
    val start: Int? = null,
)

@Serializable
data class ListPayload(
    val ordered: Boolean = false,
    val items: List<ListItem> = emptyList(),
)

@Serializable
data class ListItem(
    val id: String,
    val level: Int = 0,
    val runs: List<TextRun> = emptyList(),
    val children: List<ListItem> = emptyList(),
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class ImageFit {
    CONTAIN,
    COVER,
    FILL,
    NONE,
    UNKNOWN,
}

@Serializable
data class ImagePayload(
    val assetId: String,
    val altText: String? = null,
    val title: String? = null,
    val fit: ImageFit = ImageFit.CONTAIN,
    val rotationDegrees: Double = 0.0,
    val sourceBounds: Bounds? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class FigurePayload(
    val assetId: String,
    val caption: String? = null,
    val altText: String? = null,
    val rotationDegrees: Double = 0.0,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class ShapeKind {
    RECTANGLE,
    ELLIPSE,
    LINE,
    PATH,
    TEXT_BOX,
    OTHER,
    UNKNOWN,
}

@Serializable
data class ShapePayload(
    val kind: ShapeKind = ShapeKind.RECTANGLE,
    val pathData: String? = null,
    val fillColorArgb: Long? = null,
    val strokeColorArgb: Long? = null,
    val strokeWidthPt: Double? = null,
    val rotationDegrees: Double = 0.0,
    val zIndex: Int = 0,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class ConnectorKind {
    STRAIGHT,
    ELBOW,
    CURVED,
    UNKNOWN,
}

@Serializable
data class ConnectorPayload(
    val fromElementId: String? = null,
    val toElementId: String? = null,
    val kind: ConnectorKind = ConnectorKind.STRAIGHT,
    val strokeColorArgb: Long? = null,
    val strokeWidthPt: Double? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class GroupPayload(
    val childElementIds: List<String> = emptyList(),
    val expanded: Boolean = true,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class TablePayload(
    val rows: List<TableRow> = emptyList(),
    val columnCount: Int? = null,
    val headerRowCount: Int = 0,
    val borderless: Boolean = false,
    val caption: String? = null,
    val confidence: Confidence? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class TableRow(
    val cells: List<TableCell> = emptyList(),
    val isHeader: Boolean = false,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class TableCell(
    val id: String,
    val rowSpan: Int = 1,
    val columnSpan: Int = 1,
    val text: TextPayload? = null,
    val confidence: Confidence? = null,
    val sourceMapping: SourceMapping? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class ChartKind {
    BAR,
    LINE,
    PIE,
    SCATTER,
    AREA,
    OTHER,
    UNKNOWN,
}

@Serializable
data class ChartPayload(
    val kind: ChartKind = ChartKind.UNKNOWN,
    val title: String? = null,
    val categories: List<String> = emptyList(),
    val series: List<ChartSeries> = emptyList(),
    val confidence: Confidence? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class ChartSeries(
    val name: String,
    val values: List<Double?> = emptyList(),
    val unit: String? = null,
    val sourceAssetId: String? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class EquationPayload(
    val latex: String? = null,
    val mathMl: String? = null,
    val plainText: String? = null,
    val sourceAssetId: String? = null,
    val confidence: Confidence? = null,
    val extensions: Map<String, JsonElement> = emptyMap(),
)

@Serializable
enum class AnnotationKind {
    COMMENT,
    HIGHLIGHT,
    NOTE,
}

@Serializable
data class AnnotationPayload(
    val kind: AnnotationKind = AnnotationKind.NOTE,
    val text: String = "",
    val author: String? = null,
    val targetElementId: String? = null,
    val colorArgb: Long? = null,
    val createdAtEpochMillis: Long? = null,
    val resolved: Boolean = false,
    val extensions: Map<String, JsonElement> = emptyMap(),
)
