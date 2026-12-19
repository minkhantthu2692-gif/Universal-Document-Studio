package com.universaldocumentstudio.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.EditorHistory
import com.universaldocumentstudio.app.domain.editor.MyanmarText
import com.universaldocumentstudio.app.domain.editor.RichTextDocument
import com.universaldocumentstudio.app.domain.editor.StyleProperty
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object RichTextEditorTestTags {
    const val EDITOR = "production-rich-text-editor"
    const val BOLD = "production-rich-text-bold"
    const val ITALIC = "production-rich-text-italic"
    const val UNDO = "production-rich-text-undo"
    const val REDO = "production-rich-text-redo"
    const val LOAD_SAMPLE = "production-rich-text-load-sample"
    const val CLEAR = "production-rich-text-clear"
}

const val MYANMAR_EDITOR_SAMPLE =
    "သီဟိုဠ်မှ ဉာဏ်ကြီးရှင်သည် အာယုဝဍ္ဎနဆေးညွှန်းစာကို ဇလွန်ဟောင်တွင် ဖတ်သည်။\n" +
        "Universal Document Studio — မြန်မာစာ နှင့် English ရောနှောရိုက်နှိပ်နိုင်သည်။"

private const val TYPING_COALESCE_KEY = "rich-text:typing"

internal class RichTextEditorState(initialText: String) {
    var value by mutableStateOf(TextFieldValue(AnnotatedString(initialText), TextRange(initialText.length)))
        private set
    var document by mutableStateOf(RichTextDocument.of(initialText))
        private set
    private val history = EditorHistory(document)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo
    val snappedSelection get() =
        MyanmarText.snapSelection(value.text, value.selection.start, value.selection.end)

    fun onValueChange(next: TextFieldValue) {
        val nextDocument = document.replaceText(next.text)
        if (next.composition == null && nextDocument != history.current) {
            history.record(
                nextDocument,
                coalesceKey = TYPING_COALESCE_KEY,
                timestampMillis = System.currentTimeMillis(),
            )
        }
        document = nextDocument
        value = TextFieldValue(AnnotatedString(next.text), next.selection, next.composition)
    }

    fun toggle(property: StyleProperty) {
        val selection = snappedSelection ?: return
        val nextDocument = document.toggle(selection, property)
        if (nextDocument == document) return
        history.record(nextDocument)
        document = nextDocument
    }

    fun undo() {
        history.undo()?.let { apply(it) }
    }

    fun redo() {
        history.redo()?.let { apply(it) }
    }

    fun loadSample() = replaceAll(MYANMAR_EDITOR_SAMPLE)

    fun clear() = replaceAll("")

    private fun replaceAll(text: String) {
        val nextDocument = RichTextDocument.of(text)
        history.reset(nextDocument)
        document = nextDocument
        value = TextFieldValue(AnnotatedString(text), TextRange(text.length))
    }

    private fun apply(next: RichTextDocument) {
        document = next
        value = TextFieldValue(AnnotatedString(next.text), TextRange(next.text.length))
    }
}

@Composable
internal fun RichTextEditorRoute(
    modifier: Modifier = Modifier,
    state: RichTextEditorState = remember { RichTextEditorState(MYANMAR_EDITOR_SAMPLE) },
) {
    RichTextEditorScreen(
        value = state.value,
        document = state.document,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        onValueChange = state::onValueChange,
        onToggle = state::toggle,
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        onClear = state::clear,
        modifier = modifier,
    )
}

@Composable
fun RichTextEditorScreen(
    value: TextFieldValue,
    document: RichTextDocument,
    canUndo: Boolean,
    canRedo: Boolean,
    onValueChange: (TextFieldValue) -> Unit,
    onToggle: (StyleProperty) -> Unit,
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
        RichTextEditorContent(
            value = value,
            document = document,
            canUndo = canUndo,
            canRedo = canRedo,
            onValueChange = onValueChange,
            onToggle = onToggle,
            onUndo = onUndo,
            onRedo = onRedo,
            onLoadSample = onLoadSample,
            onClear = onClear,
        )
    }
}

@Composable
internal fun RichTextEditorContent(
    value: TextFieldValue,
    document: RichTextDocument,
    canUndo: Boolean,
    canRedo: Boolean,
    onValueChange: (TextFieldValue) -> Unit,
    onToggle: (StyleProperty) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    showInlineActions: Boolean = true,
) {
    val display = remember(document) { document.toAnnotatedString() }
    val styleAtCaret = document.styleAt(value.selection.start)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = TextFieldValue(display, value.selection, value.composition),
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RichTextEditorTestTags.EDITOR),
            label = { Text(stringResource(R.string.editor_label)) },
            textStyle = MaterialTheme.typography.bodyLarge,
            minLines = 8,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = true,
                keyboardType = KeyboardType.Text,
            ),
        )
        if (showInlineActions) {
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                FilterChip(
                    selected = styleAtCaret.bold,
                    onClick = { onToggle(StyleProperty.BOLD) },
                    label = { Text(stringResource(R.string.editor_bold), fontWeight = FontWeight.Bold) },
                    modifier = Modifier.testTag(RichTextEditorTestTags.BOLD),
                )
                FilterChip(
                    selected = styleAtCaret.italic,
                    onClick = { onToggle(StyleProperty.ITALIC) },
                    label = { Text(stringResource(R.string.editor_italic), fontStyle = FontStyle.Italic) },
                    modifier = Modifier.testTag(RichTextEditorTestTags.ITALIC),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag(RichTextEditorTestTags.UNDO)) {
                    Text(stringResource(R.string.editor_undo))
                }
                TextButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag(RichTextEditorTestTags.REDO)) {
                    Text(stringResource(R.string.editor_redo))
                }
                TextButton(onClick = onLoadSample, modifier = Modifier.testTag(RichTextEditorTestTags.LOAD_SAMPLE)) {
                    Text(stringResource(R.string.editor_load_sample))
                }
                TextButton(onClick = onClear, modifier = Modifier.testTag(RichTextEditorTestTags.CLEAR)) {
                    Text(stringResource(R.string.editor_clear))
                }
            }
        }
    }
}

private fun RichTextDocument.toAnnotatedString(): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        addStyle(
            SpanStyle(
                fontWeight = if (span.style.bold) FontWeight.Bold else null,
                fontStyle = if (span.style.italic) FontStyle.Italic else null,
            ),
            span.start,
            span.end,
        )
    }
}
