package com.universaldocumentstudio.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.DocumentIrEquationEditor
import com.universaldocumentstudio.app.domain.editor.EditableEquation
import com.universaldocumentstudio.app.domain.editor.EquationEditorHistory
import com.universaldocumentstudio.app.domain.editor.EquationMappingOutcome
import com.universaldocumentstudio.app.domain.ir.EquationPayload
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object EquationEditorTestTags {
    const val SURFACE = "production-equation-editor"
    const val PREVIEW = "production-equation-preview"
    const val LATEX = "production-equation-latex"
    const val MATHML = "production-equation-mathml"
    const val PLAIN_TEXT = "production-equation-plain-text"
    const val UNDO = "production-equation-undo"
    const val REDO = "production-equation-redo"
    const val LOAD_SAMPLE = "production-equation-load-sample"
    const val CLEAR = "production-equation-clear"
}

/** Synthetic equation sample with source representations authored for the in-memory editor. */
fun sampleEditableEquation(): EditableEquation = when (
    val outcome = DocumentIrEquationEditor.fromEquationPayload(
        EquationPayload(
            latex = "a^2 + b^2 = c^2",
            mathMl = "<math><msup><mi>a</mi><mn>2</mn></msup><mo>+</mo>" +
                "<msup><mi>b</mi><mn>2</mn></msup><mo>=</mo>" +
                "<msup><mi>c</mi><mn>2</mn></msup></math>",
            plainText = "a squared plus b squared equals c squared",
            sourceAssetId = "sample-equation-crop",
        ),
    )
) {
    is EquationMappingOutcome.Success -> outcome.equation
    is EquationMappingOutcome.Failure -> error("Sample equation must map: ${outcome.reason}")
}

internal class EquationEditorState(initial: EditableEquation) {
    var equation by mutableStateOf(initial)
        private set
    private val history = EquationEditorHistory(initial)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun setLatex(value: String) = edit(equation.withLatex(value))

    fun setMathMl(value: String) = edit(equation.withMathMl(value))

    fun setPlainText(value: String) = edit(equation.withPlainText(value))

    fun clear() = edit(
        equation
            .withLatex("")
            .withMathMl("")
            .withPlainText(""),
    )

    fun undo() {
        history.undo()?.let { equation = it }
    }

    fun redo() {
        history.redo()?.let { equation = it }
    }

    fun loadSample() {
        equation = history.reset(sampleEditableEquation())
    }

    private fun edit(next: EditableEquation) {
        equation = history.record(next)
    }
}

@Composable
internal fun EquationEditorRoute(
    modifier: Modifier = Modifier,
    state: EquationEditorState = remember { EquationEditorState(sampleEditableEquation()) },
) {
    EquationEditorScreen(
        equation = state.equation,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        onLatexChange = state::setLatex,
        onMathMlChange = state::setMathMl,
        onPlainTextChange = state::setPlainText,
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        onClear = state::clear,
        modifier = modifier,
    )
}

@Composable
fun EquationEditorScreen(
    equation: EditableEquation,
    canUndo: Boolean,
    canRedo: Boolean,
    onLatexChange: (String) -> Unit,
    onMathMlChange: (String) -> Unit,
    onPlainTextChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
    ) {
        EquationEditorContent(
            equation = equation,
            canUndo = canUndo,
            canRedo = canRedo,
            onLatexChange = onLatexChange,
            onMathMlChange = onMathMlChange,
            onPlainTextChange = onPlainTextChange,
            onUndo = onUndo,
            onRedo = onRedo,
            onLoadSample = onLoadSample,
            onClear = onClear,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EquationEditorContent(
    equation: EditableEquation,
    canUndo: Boolean,
    canRedo: Boolean,
    onLatexChange: (String) -> Unit,
    onMathMlChange: (String) -> Unit,
    onPlainTextChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    showInlineActions: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(EquationEditorTestTags.SURFACE),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.equation_editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp)
                .testTag(EquationEditorTestTags.PREVIEW),
        ) {
            Box(
                modifier = Modifier.padding(StudioSpacing.large),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                ) {
                    Text(
                        text = stringResource(R.string.equation_editor_preview_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    when {
                        equation.plainText.isNotEmpty() -> {
                            Text(
                                text = stringResource(R.string.equation_editor_preview_plain_text),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = equation.plainText,
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                        }

                        equation.latex.isNotEmpty() -> {
                            Text(
                                text = stringResource(R.string.equation_editor_preview_latex),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = equation.latex,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                textAlign = TextAlign.Center,
                            )
                        }

                        equation.mathMl.isNotEmpty() -> {
                            Text(
                                text = stringResource(R.string.equation_editor_preview_mathml_present),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        else -> Text(
                            text = stringResource(R.string.equation_editor_preview_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = stringResource(R.string.equation_editor_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val sourceAssetId = equation.sourceEquation.sourceAssetId
        Text(
            text = if (sourceAssetId.isNullOrBlank()) {
                stringResource(R.string.equation_editor_no_source_asset)
            } else {
                stringResource(R.string.equation_editor_source_asset, sourceAssetId)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = equation.latex,
            onValueChange = onLatexChange,
            label = { Text(stringResource(R.string.equation_editor_latex)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(EquationEditorTestTags.LATEX),
            minLines = 1,
            maxLines = 4,
        )
        OutlinedTextField(
            value = equation.mathMl,
            onValueChange = onMathMlChange,
            label = { Text(stringResource(R.string.equation_editor_mathml)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(EquationEditorTestTags.MATHML),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            minLines = 2,
            maxLines = 5,
        )
        OutlinedTextField(
            value = equation.plainText,
            onValueChange = onPlainTextChange,
            label = { Text(stringResource(R.string.equation_editor_plain_text)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(EquationEditorTestTags.PLAIN_TEXT),
            minLines = 1,
            maxLines = 4,
        )
        Text(
            text = stringResource(R.string.equation_editor_syntax_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showInlineActions) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag(EquationEditorTestTags.UNDO),
                ) {
                    Text(stringResource(R.string.editor_undo))
                }
                TextButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag(EquationEditorTestTags.REDO),
                ) {
                    Text(stringResource(R.string.editor_redo))
                }
                TextButton(
                    onClick = onLoadSample,
                    modifier = Modifier.testTag(EquationEditorTestTags.LOAD_SAMPLE),
                ) {
                    Text(stringResource(R.string.equation_editor_load_sample))
                }
                TextButton(
                    onClick = onClear,
                    enabled = !equation.isEmpty,
                    modifier = Modifier.testTag(EquationEditorTestTags.CLEAR),
                ) {
                    Text(stringResource(R.string.editor_clear))
                }
            }
        }
    }
}
