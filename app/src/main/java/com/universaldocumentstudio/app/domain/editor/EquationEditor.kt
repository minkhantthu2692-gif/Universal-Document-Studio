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

/** Bounded in-memory snapshot history for equation edits. P3.9 replaces this with commands. */
class EquationEditorHistory(initial: EditableEquation, limit: Int = 100) {
    init { require(limit > 0) { "history limit must be positive" } }
    private val limit = limit
    private val undoStack = ArrayDeque<EditableEquation>()
    private val redoStack = ArrayDeque<EditableEquation>()

    var current: EditableEquation = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(next: EditableEquation): EditableEquation {
        if (next == current) return current
        undoStack.addLast(current)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return current
    }

    fun undo(): EditableEquation? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return current
    }

    fun redo(): EditableEquation? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return current
    }

    fun reset(equation: EditableEquation): EditableEquation {
        undoStack.clear()
        redoStack.clear()
        current = equation
        return current
    }
}
