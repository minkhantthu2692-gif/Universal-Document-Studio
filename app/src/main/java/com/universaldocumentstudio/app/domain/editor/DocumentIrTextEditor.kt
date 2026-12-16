package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.InlineStyle as IrInlineStyle
import com.universaldocumentstudio.app.domain.ir.TextPayload
import com.universaldocumentstudio.app.domain.ir.TextRun

object DocumentIrTextEditor {
    fun fromTextPayload(payload: TextPayload): RichTextDocument {
        val text = payload.plainText.ifEmpty { payload.runs.joinToString("") { it.text } }
        val spans = ArrayList<StyleSpan>()
        var offset = 0
        payload.runs.forEach { run ->
            val end = (offset + run.text.length).coerceAtMost(text.length)
            val style = fromIrStyle(run.style)
            if (offset < end && style != InlineStyle.NONE) {
                spans += StyleSpan(offset, end, style)
            }
            offset = end
        }
        return RichTextDocument.of(text, spans)
    }

    fun toTextPayload(document: RichTextDocument, original: TextPayload): TextPayload {
        val boundaries = buildList {
            add(0)
            add(document.text.length)
            document.spans.forEach { span ->
                add(span.start)
                add(span.end)
            }
        }.distinct().filter { it in 0..document.text.length }.sorted()
        val runs = boundaries.zipWithNext().filter { (from, to) -> from < to }.map { (from, to) ->
            val style = document.styleAt(from)
            val text = document.text.substring(from, to)
            TextRun(
                text = text,
                style = if (style == InlineStyle.NONE) null else toIrStyle(style),
            )
        }
        return original.copy(
            plainText = document.text,
            runs = runs,
        )
    }

    private fun fromIrStyle(style: IrInlineStyle?): InlineStyle =
        InlineStyle(
            bold = style?.bold == true,
            italic = style?.italic == true,
        )

    private fun toIrStyle(style: InlineStyle): IrInlineStyle =
        IrInlineStyle(
            bold = style.bold,
            italic = style.italic,
        )
}
