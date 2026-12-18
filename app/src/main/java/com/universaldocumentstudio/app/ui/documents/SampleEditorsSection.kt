package com.universaldocumentstudio.app.ui.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.navigation.SampleEditorKind
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object SampleEditorsTestTags {
    const val SECTION = "documents-samples"

    fun entry(kind: SampleEditorKind): String =
        "documents-sample-${kind.name.lowercase()}"
}

/**
 * Explicitly labelled entries for the existing in-memory sample editors.
 *
 * These editors were top-level destinations before UI.2. They stay reachable under Documents
 * until the unified document workspace (UI.5) hosts them, and they are labelled honestly as
 * in-memory samples that are not saved.
 */
@Composable
fun SampleEditorsSection(
    onOpenSampleEditor: (SampleEditorKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SampleEditorsTestTags.SECTION),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        StudioSectionHeader(
            title = stringResource(R.string.documents_samples_title),
            titleStyle = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.documents_samples_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SampleEditorKind.entries.forEach { kind ->
            StudioListCard(
                title = stringResource(kind.titleRes),
                supportingText = stringResource(R.string.documents_samples_note),
                onClick = { onOpenSampleEditor(kind) },
                modifier = Modifier.testTag(SampleEditorsTestTags.entry(kind)),
            )
        }
    }
}
