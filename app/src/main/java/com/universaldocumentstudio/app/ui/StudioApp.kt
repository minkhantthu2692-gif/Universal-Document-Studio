package com.universaldocumentstudio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.universaldocumentstudio.app.ui.dashboard.DashboardRoute
import com.universaldocumentstudio.app.ui.editor.ImageEditorRoute
import com.universaldocumentstudio.app.ui.editor.RichTextEditorRoute
import com.universaldocumentstudio.app.ui.editor.TableEditorRoute
import com.universaldocumentstudio.app.ui.intake.FileIntakeRoute
import com.universaldocumentstudio.app.ui.navigation.StudioDestination
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationShell
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationState
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationStateSaver
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@Composable
fun StudioApp(modifier: Modifier = Modifier) {
    UniversalDocumentStudioTheme {
        var navigation by rememberSaveable(stateSaver = StudioNavigationStateSaver) {
            mutableStateOf(StudioNavigationState())
        }
        BackHandler(enabled = navigation.canNavigateBack) {
            navigation = navigation.navigateBack()
        }
        StudioNavigationShell(
            state = navigation,
            onSelectDestination = { navigation = navigation.select(it) },
            modifier = modifier,
        ) { destination ->
            when (destination) {
                StudioDestination.HOME -> DashboardRoute(
                    onImportDocument = {
                        navigation = navigation.select(StudioDestination.DOCUMENTS)
                    },
                )

                StudioDestination.DOCUMENTS -> FileIntakeRoute()
                StudioDestination.EDITOR -> RichTextEditorRoute()
                StudioDestination.TABLE -> TableEditorRoute()
                StudioDestination.IMAGE -> ImageEditorRoute()
            }
        }
    }
}
