package com.universaldocumentstudio.app.domain.editor

enum class StyleProperty { BOLD, ITALIC }

data class InlineStyle(val bold: Boolean = false, val italic: Boolean = false) {
    companion object { val NONE = InlineStyle() }

    fun has(property: StyleProperty): Boolean = when (property) {
        StyleProperty.BOLD -> bold
        StyleProperty.ITALIC -> italic
    }

    fun with(property: StyleProperty, enabled: Boolean): InlineStyle = when (property) {
        StyleProperty.BOLD -> copy(bold = enabled)
        StyleProperty.ITALIC -> copy(italic = enabled)
    }
}

data class StyleSpan(val start: Int, val end: Int, val style: InlineStyle) {
    init {
        require(start >= 0) { "start must be non-negative" }
        require(end > start) { "style span must contain at least one code unit" }
    }
}

data class RichTextDocument(
    val text: String,
    val spans: List<StyleSpan>,
) {
    init {
        spans.forEach { require(it.end <= text.length) { "style span exceeds text length" } }
        spans.zipWithNext().forEach { (previous, next) ->
            require(previous.end <= next.start) { "style spans must be sorted and non-overlapping" }
        }
    }

    val isEmpty: Boolean get() = text.isEmpty()

    fun styleAt(offset: Int): InlineStyle {
        if (offset < 0 || offset >= text.length) return InlineStyle.NONE
        return spans.firstOrNull { it.start <= offset && offset < it.end }?.style ?: InlineStyle.NONE
    }

    fun toggle(selection: TextCluster, property: StyleProperty): RichTextDocument {
        val start = selection.start.coerceIn(0, text.length)
        val end = selection.end.coerceIn(0, text.length)
        if (start >= end) return this
        val boundaries = buildList {
            add(start)
            add(end)
            spans.forEach { span ->
                if (span.start in (start + 1)..<end) add(span.start)
                if (span.end in (start + 1)..<end) add(span.end)
            }
        }.distinct().sorted()
        val segments = boundaries.zipWithNext().filter { (from, to) -> from < to }
        val targetEnabled = !segments.all { (from, _) -> styleAt(from).has(property) }
        val result = ArrayList<StyleSpan>()
        spans.forEach { span ->
            if (span.start < start) {
                result += StyleSpan(span.start, minOf(span.end, start), span.style)
            }
            val insideStart = maxOf(span.start, start)
            val insideEnd = minOf(span.end, end)
            if (insideStart < insideEnd) {
                result += StyleSpan(insideStart, insideEnd, span.style.with(property, targetEnabled))
            }
            if (span.end > end) {
                result += StyleSpan(maxOf(span.start, end), span.end, span.style)
            }
        }
        if (targetEnabled) {
            segments
                .filter { (from, _) -> spans.none { it.start <= from && from < it.end } }
                .forEach { (from, to) ->
                    result += StyleSpan(from, to, InlineStyle.NONE.with(property, true))
                }
        }
        return of(text, result)
    }

    fun replaceText(newText: String): RichTextDocument {
        if (newText == text) return this
        val prefixLimit = minOf(text.length, newText.length)
        var prefix = 0
        while (prefix < prefixLimit && text[prefix] == newText[prefix]) prefix++
        val suffixLimit = minOf(text.length - prefix, newText.length - prefix)
        var suffix = 0
        while (
            suffix < suffixLimit &&
            text[text.length - 1 - suffix] == newText[newText.length - 1 - suffix]
        ) suffix++
        val oldEnd = text.length - suffix
        val delta = newText.length - text.length
        val remapped = spans.mapNotNull { span ->
            when {
                span.end <= prefix -> span
                span.start >= oldEnd -> StyleSpan(
                    span.start + delta,
                    span.end + delta,
                    span.style,
                )
                else -> null
            }
        }
        return of(newText, remapped)
    }

    companion object {
        val EMPTY = RichTextDocument("", emptyList())

        fun of(text: String, spans: List<StyleSpan> = emptyList()): RichTextDocument {
            val clipped = spans
                .map { span ->
                    StyleSpan(
                        span.start.coerceIn(0, text.length),
                        span.end.coerceIn(0, text.length),
                        span.style,
                    )
                }
                .filter { it.start < it.end && it.style != InlineStyle.NONE }
                .sortedBy { it.start }
            val merged = ArrayList<StyleSpan>(clipped.size)
            clipped.forEach { span ->
                val previous = merged.lastOrNull()
                if (previous != null && previous.end == span.start && previous.style == span.style) {
                    merged[merged.lastIndex] = previous.copy(end = span.end)
                } else {
                    merged += span
                }
            }
            return RichTextDocument(text, merged)
        }
    }
}

class EditorHistory(initial: RichTextDocument = RichTextDocument.EMPTY, limit: Int = 100) {
    init { require(limit > 0) { "history limit must be positive" } }
    private val limit = limit

    private val undoStack = ArrayDeque<RichTextDocument>()
    private val redoStack = ArrayDeque<RichTextDocument>()
    var current: RichTextDocument = initial
        private set
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(next: RichTextDocument): RichTextDocument {
        if (next == current) return current
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return current
    }

    fun undo(): RichTextDocument? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return current
    }

    fun redo(): RichTextDocument? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return current
    }

    fun reset(document: RichTextDocument): RichTextDocument {
        undoStack.clear()
        redoStack.clear()
        current = document
        return current
    }
}
