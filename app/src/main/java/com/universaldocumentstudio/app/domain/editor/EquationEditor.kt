package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.EquationPayload

/**
 * Compose-free editable equation model mapped from Document IR.
 *
 * The model is in-memory only. It carries the original [sourceEquation] so unedited values,
 * source crop references, confidence, extensions and source mappings survive a round trip
 * unchanged. The three editable representations are stored as normalized text: an empty field
 * means no representation. The model never parses, validates or renders LaTeX or MathML, and it
 * never invents a missing representation.
 */
data class EditableEquation(
    val latex: String = "",
    val mathMl: String = "",
    val plainText: String = "",
    val sourceEquation: EquationPayload,
) {
    val isEdited: Boolean
        get() = latex != sourceEquation.latex.orEmpty() ||
            mathMl != sourceEquation.mathMl.orEmpty() ||
            plainText != sourceEquation.plainText.orEmpty()

    val isEmpty: Boolean
        get() = latex.isEmpty() && mathMl.isEmpty() && plainText.isEmpty()

    fun withLatex(value: String): EditableEquation =
        if (value == latex) this else copy(latex = value)

    fun withMathMl(value: String): EditableEquation =
        if (value == mathMl) this else copy(mathMl = value)

    fun withPlainText(value: String): EditableEquation =
        if (value == plainText) this else copy(plainText = value)
}

/** Bounded in-memory command history for this editor. P3.9 shared engine; autosave is separate. */
class EquationEditorHistory(
    initial: EditableEquation,
    limit: Int = 100,
) {
    private val history = CommandHistory(initial, limit = limit)

    val current: EditableEquation get() = history.current
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo
    val undoDepth: Int get() = history.undoDepth
    val redoDepth: Int get() = history.redoDepth

    fun record(
        next: EditableEquation,
        coalesceKey: String? = null,
        timestampMillis: Long = 0L,
    ): EditableEquation = history.record(next, coalesceKey, timestampMillis)

    fun undo(): EditableEquation? = history.undo()

    fun redo(): EditableEquation? = history.redo()

    fun reset(state: EditableEquation): EditableEquation = history.reset(state)
}
