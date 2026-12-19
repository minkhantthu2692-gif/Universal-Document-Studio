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
import com.universaldocumentstudio.app.ui.theme.StudioSpacing

object SampleEditorsTestTags {
    const val SECTION = "documents-samples"
    const val WORKSPACE = "documents-sample-workspace"
}

/**
 * Entry point for the unified in-memory sample document workspace.
 *
 * The workspace hosts text, table, figure/image and equation blocks in one document surface.
 * The entry is labelled honestly as an in-memory sample that is not saved.
 */
@Composable
fun SampleEditorsSection(
    onOpenSampleWorkspace: () -> Unit,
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
        StudioListCard(
            title = stringResource(R.string.documents_sample_workspace_title),
            supportingText = stringResource(R.string.documents_samples_note),
            onClick = onOpenSampleWorkspace,
            modifier = Modifier.testTag(SampleEditorsTestTags.WORKSPACE),
        )
    }
}
