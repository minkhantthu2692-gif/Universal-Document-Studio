package com.universaldocumentstudio.app.ui.spike.richtext

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.universaldocumentstudio.app.spike.text.EditorHistory
import com.universaldocumentstudio.app.spike.text.MyanmarText
import com.universaldocumentstudio.app.spike.text.RichTextDocument
import com.universaldocumentstudio.app.spike.text.StyleProperty
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object RichTextSpikeTestTags {
    const val EDITOR = "rich-text-editor"
    const val BOLD = "rich-text-bold"
    const val ITALIC = "rich-text-italic"
    const val UNDO = "rich-text-undo"
    const val REDO = "rich-text-redo"
    const val LOAD_SAMPLE = "rich-text-load-sample"
    const val CLEAR = "rich-text-clear"
    const val STATS = "rich-text-stats"
}

const val MYANMAR_SAMPLE_TEXT: String =
    "သီဟိုဠ်မှ ဉာဏ်ကြီးရှင်သည် အာယုဝဍ္ဎနဆေးညွှန်းစာကို ဇလွန်ဟောင်တွင် ဖတ်သည်။\n" +
        "Universal Document Studio — မြန်မာစာ နှင့် English ရောနှောရိုက်နှိပ်နိုင်သည်။"

/** Spike-only screen state holder. Not a production editor or command model. */
private class RichTextSpikeState(initialText: String) {
    var value by mutableStateOf(TextFieldValue(AnnotatedString(initialText), TextRange(initialText.length)))
        private set
    var document by mutableStateOf(RichTextDocument.of(initialText))
        private set

    private val history = EditorHistory(document)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    val snappedSelection get() = MyanmarText.snapSelection(value.text, value.selection.start, value.selection.end)

    fun onValueChange(next: TextFieldValue) {
        val nextDocument = document.replaceText(next.text)
        history.record(nextDocument)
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

    fun loadSample() {
        replaceAll(MYANMAR_SAMPLE_TEXT)
    }

    fun clear() {
        replaceAll("")
    }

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
fun RichTextSpikeRoute(modifier: Modifier = Modifier) {
    val state = remember { RichTextSpikeState(MYANMAR_SAMPLE_TEXT) }
    RichTextSpikeScreen(
        value = state.value,
        document = state.document,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        snappedSelectionLabel = state.snappedSelection?.let { "${it.start}–${it.end}" },
        onValueChange = state::onValueChange,
        onToggle = state::toggle,
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadSample = state::loadSample,
        onClear = state::clear,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichTextSpikeScreen(
    value: TextFieldValue,
    document: RichTextDocument,
    canUndo: Boolean,
    canRedo: Boolean,
    snappedSelectionLabel: String?,
    onValueChange: (TextFieldValue) -> Unit,
    onToggle: (StyleProperty) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadSample: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val display = remember(document) { document.toAnnotatedString() }
    val styleAtCaret = document.styleAt(value.selection.start)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.rich_text_spike_title)) }) },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
        ) {
            Text(
                text = stringResource(R.string.rich_text_spike_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = TextFieldValue(display, value.selection, value.composition),
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(RichTextSpikeTestTags.EDITOR),
                label = { Text(stringResource(R.string.rich_text_spike_editor_label)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                minLines = 6,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = true,
                    keyboardType = KeyboardType.Text,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                FilterChip(
                    selected = styleAtCaret.bold,
                    onClick = { onToggle(StyleProperty.BOLD) },
                    label = {
                        Text(
                            text = stringResource(R.string.rich_text_spike_bold),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    modifier = Modifier.testTag(RichTextSpikeTestTags.BOLD),
                )
                FilterChip(
                    selected = styleAtCaret.italic,
                    onClick = { onToggle(StyleProperty.ITALIC) },
                    label = {
                        Text(
                            text = stringResource(R.string.rich_text_spike_italic),
                            fontStyle = FontStyle.Italic,
                        )
                    },
                    modifier = Modifier.testTag(RichTextSpikeTestTags.ITALIC),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag(RichTextSpikeTestTags.UNDO),
                ) {
                    Text(stringResource(R.string.rich_text_spike_undo))
                }
                TextButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag(RichTextSpikeTestTags.REDO),
                ) {
                    Text(stringResource(R.string.rich_text_spike_redo))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onLoadSample,
                    modifier = Modifier.testTag(RichTextSpikeTestTags.LOAD_SAMPLE),
                ) {
                    Text(stringResource(R.string.rich_text_spike_load_sample))
                }
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag(RichTextSpikeTestTags.CLEAR),
                ) {
                    Text(stringResource(R.string.rich_text_spike_clear))
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .padding(StudioSpacing.large)
                        .testTag(RichTextSpikeTestTags.STATS),
                    verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
                ) {
                    Text(
                        text = stringResource(R.string.rich_text_spike_stats_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(
                            R.string.rich_text_spike_stats_units,
                            value.text.length,
                            MyanmarText.codePointCount(value.text),
                            MyanmarText.clusterCount(value.text),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.rich_text_spike_stats_zero_width,
                            MyanmarText.zeroWidthCount(value.text),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.rich_text_spike_stats_selection,
                            value.selection.start,
                            value.selection.end,
                            snappedSelectionLabel ?: stringResource(R.string.rich_text_spike_selection_collapsed),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.rich_text_spike_stats_runs,
                            MyanmarText.scriptRuns(value.text).size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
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
