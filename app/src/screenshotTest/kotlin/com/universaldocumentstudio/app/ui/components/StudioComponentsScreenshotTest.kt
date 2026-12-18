package com.universaldocumentstudio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "components light", showBackground = true, widthDp = 412, heightDp = 900)
@Composable
fun StudioComponentsLightPreview() {
    StudioComponentsFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.BALANCED,
    )
}

@PreviewTest
@Preview(name = "components dark", showBackground = true, widthDp = 412, heightDp = 900)
@Composable
fun StudioComponentsDarkPreview() {
    StudioComponentsFrame(
        themeMode = ThemeMode.DARK,
        shapeProfile = ShapeProfile.BALANCED,
    )
}

@PreviewTest
@Preview(name = "components expressive", showBackground = true, widthDp = 412, heightDp = 900)
@Composable
fun StudioComponentsExpressivePreview() {
    StudioComponentsFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.EXPRESSIVE,
    )
}

@PreviewTest
@Preview(
    name = "components large text",
    showBackground = true,
    widthDp = 412,
    heightDp = 1000,
    fontScale = 1.3f,
)
@Composable
fun StudioComponentsLargeTextPreview() {
    StudioComponentsFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.BALANCED,
    )
}

@Composable
private fun StudioComponentsFrame(
    themeMode: ThemeMode,
    shapeProfile: ShapeProfile,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = shapeProfile,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = StudioSpacing.content,
                        vertical = StudioSpacing.large,
                    ),
                verticalArrangement = Arrangement.spacedBy(StudioSpacing.large),
            ) {
                StudioSectionHeader(
                    title = stringResource(R.string.projects_title),
                    action = {
                        TextButton(onClick = {}) {
                            Text(stringResource(R.string.projects_create))
                        }
                    },
                )
                StudioLoadingState(
                    label = stringResource(R.string.projects_loading),
                    modifier = Modifier.fillMaxWidth(),
                )
                StudioErrorState(
                    message = stringResource(R.string.projects_load_error),
                    retryLabel = stringResource(R.string.projects_retry),
                    onRetry = {},
                )
                StudioEmptyState(
                    message = stringResource(R.string.projects_empty),
                    supportingText = stringResource(R.string.projects_empty_body),
                    modifier = Modifier.fillMaxWidth(),
                )
                StudioListCard(
                    title = "Quarterly report",
                    supportingText = stringResource(R.string.projects_updated, "18 Dec 2026"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = {}) {
                            Text(stringResource(R.string.projects_rename))
                        }
                        TextButton(onClick = {}) {
                            Text(stringResource(R.string.projects_delete))
                        }
                    }
                }
            }
        }
    }
}
