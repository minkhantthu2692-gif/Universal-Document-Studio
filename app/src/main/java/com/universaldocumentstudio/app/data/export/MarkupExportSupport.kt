package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.HyperlinkKind
import com.universaldocumentstudio.app.domain.ir.InlineStyle
import com.universaldocumentstudio.app.domain.ir.ListItem
import com.universaldocumentstudio.app.domain.ir.TextAlignment
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRole
import com.universaldocumentstudio.app.domain.ir.TextRun
import kotlinx.serialization.json.JsonPrimitive

internal fun markupElements(document: DocumentIr): List<DocumentElement> {
    val seen = mutableSetOf<String>()
    val result = mutableListOf<DocumentElement>()
    document.pages.forEach { page ->
        page.elements.forEach { element ->
            if (seen.add(element.id)) result.add(element)
        }
    }
    document.sections.forEach { section ->
        section.elements.forEach { element ->
            if (seen.add(element.id)) result.add(element)
        }
    }
    return result
}

internal fun markupHeadingLevel(element: DocumentElement): Int? {
    val extensionLevel = (element.extensions["headingLevel"] as? JsonPrimitive)?.content?.toIntOrNull()
    if (extensionLevel != null) return extensionLevel.coerceIn(1, 6)
    if (element.type == ElementType.HEADING) return 1
    return when (element.text?.role) {
        TextRole.TITLE, TextRole.HEADING -> 1
        else -> null
    }
}

internal fun markupRuns(payload: TextPayload): List<TextRun> = when {
    payload.runs.isNotEmpty() -> payload.runs
    payload.plainText.isNotEmpty() -> listOf(TextRun(text = payload.plainText))
    else -> emptyList()
}

internal fun markupAllListRuns(items: List<ListItem>): List<TextRun> = buildList {
    items.forEach { item ->
        addAll(item.runs)
        if (item.children.isNotEmpty()) addAll(markupAllListRuns(item.children))
    }
}

internal fun markupSafeHref(kind: HyperlinkKind, target: String): String? {
    val trimmed = target.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.any { it == '\r' || it == '\n' || it.code < 0x20 }) return null
    val lower = trimmed.lowercase()
    return when (kind) {
        HyperlinkKind.URL -> if (
            lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("mailto:")
        ) {
            trimmed
        } else {
            null
        }

        HyperlinkKind.EMAIL -> when {
            lower.startsWith("mailto:") -> trimmed
            lower.contains("://") || trimmed.startsWith("#") || trimmed.startsWith("//") -> null
            else -> "mailto:$trimmed"
        }

        HyperlinkKind.INTERNAL -> {
            val fragment = trimmed.removePrefix("#")
            if (fragment.isEmpty() || fragment.any { it == '#' || it.isWhitespace() }) {
                null
            } else {
                "#$fragment"
            }
        }

        HyperlinkKind.FILE, HyperlinkKind.UNKNOWN -> null
    }
}

internal fun markupHasDroppedStyle(
    styleReference: String?,
    inherited: InlineStyle?,
    runs: List<TextRun>,
    supportsUnderline: Boolean,
): Boolean {
    if (!styleReference.isNullOrBlank()) return true
    fun dropped(style: InlineStyle?): Boolean {
        if (style == null) return false
        if (!style.fontFamily.isNullOrBlank()) return true
        if (style.fontSizePt != null) return true
        if (style.colorArgb != null) return true
        if (style.alignment != null && style.alignment != TextAlignment.UNKNOWN) return true
        if (!supportsUnderline && style.underline == true) return true
        return false
    }
    return dropped(inherited) || runs.any { dropped(it.style) }
}

internal fun markupEscapeHtml(value: String, attribute: Boolean = false): String = buildString(value.length + 16) {
    var index = 0
    while (index < value.length) {
        val char = value[index]
        when {
            char == '&' -> append("&amp;")
            char == '<' -> append("&lt;")
            char == '>' -> append("&gt;")
            char == '"' -> append("&quot;")
            char == '\'' -> append("&#39;")
            char == '\n' && attribute -> append("&#10;")
            char == '\r' && attribute -> append("&#13;")
            char == '\t' || char == '\n' || char == '\r' -> append(char)
            char.code < 0x20 -> append('\uFFFD')
            Character.isHighSurrogate(char) &&
                index + 1 < value.length &&
                Character.isLowSurrogate(value[index + 1]) -> {
                append(char)
                append(value[index + 1])
                index++
            }
            Character.isSurrogate(char) -> append('\uFFFD')
            else -> append(char)
        }
        index++
    }
}

internal fun markupHtmlLineBreaks(escaped: String): String =
    escaped.replace("\r\n", "<br>").replace("\r", "<br>").replace("\n", "<br>")

internal fun markupEscapeMarkdown(value: String): String = buildString(value.length + 8) {
    var lineStart = true
    for (char in value) {
        when {
            char == '\u0000' -> append('\uFFFD')
            lineStart && (char == '-' || char == '+' || char == '=') -> {
                append('\\')
                append(char)
            }
            char == '\\' || char == '`' || char == '*' || char == '_' ||
                char == '[' || char == ']' || char == '<' || char == '>' ||
                char == '#' || char == '|' || char == '~' -> {
                append('\\')
                append(char)
            }
            else -> append(char)
        }
        lineStart = char == '\n' || char == '\r'
    }
}

internal fun markupMarkdownLineBreaks(escaped: String): String =
    escaped.replace("\r\n", "<br>").replace("\r", "<br>").replace("\n", "<br>")

internal fun markupMarkdownLinkDestination(href: String): String =
    href.replace("<", "%3C").replace(">", "%3E").replace(" ", "%20")
