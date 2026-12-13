package com.universaldocumentstudio.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universaldocumentstudio.app.ui.intake.FileIntakeRoute
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@Composable
fun StudioApp(modifier: Modifier = Modifier) {
    UniversalDocumentStudioTheme {
        FileIntakeRoute(modifier = modifier)
    }
}
