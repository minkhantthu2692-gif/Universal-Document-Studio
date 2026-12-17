package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EquationPayload

/** Typed outcomes of mapping a Document IR equation element into the editable model. */
enum class EquationMappingFailure {
    UNSUPPORTED_ELEMENT_TYPE,
    MISSING_EQUATION_PAYLOAD,
}

sealed interface EquationMappingOutcome {
    data class Success(val equation: EditableEquation) : EquationMappingOutcome

    data class Failure(val reason: EquationMappingFailure) : EquationMappingOutcome
}

sealed interface EquationElementOutcome {
    data class Success(val element: DocumentElement) : EquationElementOutcome

    data class Failure(val reason: EquationMappingFailure) : EquationElementOutcome
}

/**
 * Maps Document IR equation elements to the editable model and back without mutating the source.
 *
 * Mapping never invents LaTeX, MathML or plain text. The source payload is retained so unedited
 * fields round-trip exactly, including source crop references, confidence, extensions, source
 * mappings and element metadata. Only the representation fields the user actually changed are
 * rewritten when the element is produced again.
 */
object DocumentIrEquationEditor {
    fun fromElement(element: DocumentElement): EquationMappingOutcome {
        if (element.type != ElementType.EQUATION) {
            return EquationMappingOutcome.Failure(EquationMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
        val payload = element.equation
            ?: return EquationMappingOutcome.Failure(EquationMappingFailure.MISSING_EQUATION_PAYLOAD)
        return EquationMappingOutcome.Success(
            EditableEquation(
                latex = payload.latex.orEmpty(),
                mathMl = payload.mathMl.orEmpty(),
                plainText = payload.plainText.orEmpty(),
                sourceEquation = payload,
            ),
        )
    }

    fun toElement(
        element: DocumentElement,
        equation: EditableEquation,
    ): EquationElementOutcome {
        if (element.type != ElementType.EQUATION) {
            return EquationElementOutcome.Failure(EquationMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
        if (element.equation == null) {
            return EquationElementOutcome.Failure(EquationMappingFailure.MISSING_EQUATION_PAYLOAD)
        }
        val source = equation.sourceEquation
        val payload = source.copy(
            latex = rewrite(equation.latex, source.latex),
            mathMl = rewrite(equation.mathMl, source.mathMl),
            plainText = rewrite(equation.plainText, source.plainText),
        )
        return EquationElementOutcome.Success(element.copy(equation = payload))
    }

    /** Convenience mapping used by callers that already hold a payload rather than an element. */
    fun fromEquationPayload(payload: EquationPayload): EquationMappingOutcome =
        fromElement(
            DocumentElement(
                id = "equation",
                type = ElementType.EQUATION,
                equation = payload,
            ),
        )

    private fun rewrite(edited: String, source: String?): String? = when {
        edited == source.orEmpty() -> source
        edited.isEmpty() -> null
        else -> edited
    }
}
