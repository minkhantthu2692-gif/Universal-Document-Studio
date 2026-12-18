package com.universaldocumentstudio.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universaldocumentstudio.app.data.settings.DataStoreSettingsRepository
import com.universaldocumentstudio.app.domain.settings.AppSettings
import com.universaldocumentstudio.app.ui.dashboard.DashboardRoute
import com.universaldocumentstudio.app.ui.editor.ImageEditorRoute
import com.universaldocumentstudio.app.ui.editor.ImageEditorState
import com.universaldocumentstudio.app.ui.editor.RichTextEditorRoute
import com.universaldocumentstudio.app.ui.editor.RichTextEditorState
import com.universaldocumentstudio.app.ui.editor.TableEditorRoute
import com.universaldocumentstudio.app.ui.editor.TableEditorState
import com.universaldocumentstudio.app.ui.editor.MYANMAR_EDITOR_SAMPLE
import com.universaldocumentstudio.app.ui.editor.sampleEditableImage
import com.universaldocumentstudio.app.ui.editor.sampleEditableTable
import com.universaldocumentstudio.app.ui.intake.FileIntakeRoute
import com.universaldocumentstudio.app.ui.navigation.DocumentsRoute
import com.universaldocumentstudio.app.ui.navigation.SampleEditorKind
import com.universaldocumentstudio.app.ui.navigation.StudioDestination
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationShell
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationState
import com.universaldocumentstudio.app.ui.navigation.StudioNavigationStateSaver
import com.universaldocumentstudio.app.ui.projects.ProjectsRoute
import com.universaldocumentstudio.app.ui.settings.AppearancePreferencesRoute
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme
import com.universaldocumentstudio.app.ui.theme.toMotionProfile
import com.universaldocumentstudio.app.ui.theme.toShapeProfile
import com.universaldocumentstudio.app.ui.theme.toThemeMode

@Composable
fun StudioApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settingsRepository = remember {
        DataStoreSettingsRepository.create(context.applicationContext)
    }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = AppSettings.Default,
    )

    UniversalDocumentStudioTheme(
        themeMode = settings.themeMode.toThemeMode(),
        dynamicColor = settings.dynamicColorEnabled,
        shapeProfile = settings.shapeProfile.toShapeProfile(),
        motionProfile = settings.motionProfile.toMotionProfile(),
    ) {
        var navigation by rememberSaveable(stateSaver = StudioNavigationStateSaver) {
            mutableStateOf(StudioNavigationState())
        }
        BackHandler(enabled = navigation.canNavigateBack) {
            navigation = navigation.navigateBack()
        }
        // Sample editors stay in memory only. Hoisting their state keeps edits while the user
        // switches destinations; the samples are not saved across process death.
        val richTextState = remember { RichTextEditorState(MYANMAR_EDITOR_SAMPLE) }
        val tableState = remember { TableEditorState(sampleEditableTable()) }
        val imageState = remember { ImageEditorState(sampleEditableImage()) }
        StudioNavigationShell(
            state = navigation,
            onSelectDestination = { navigation = navigation.select(it) },
            modifier = modifier,
        ) { destinationState ->
            when (destinationState.current) {
                StudioDestination.HOME -> DashboardRoute(
                    onImportDocument = {
                        navigation = navigation.select(StudioDestination.DOCUMENTS)
                    },
                    onOpenDocuments = {
                        navigation = navigation.select(StudioDestination.DOCUMENTS)
                    },
                    onOpenProjects = {
                        navigation = navigation.select(StudioDestination.PROJECTS)
                    },
                )

                StudioDestination.DOCUMENTS -> when (val route = destinationState.documentsRoute) {
                    DocumentsRoute.Library -> FileIntakeRoute(
                        onOpenSampleEditor = { kind ->
                            navigation = navigation.openSampleEditor(kind)
                        },
                    )

                    is DocumentsRoute.SampleEditor -> when (route.kind) {
                        SampleEditorKind.TEXT -> RichTextEditorRoute(state = richTextState)
                        SampleEditorKind.TABLE -> TableEditorRoute(state = tableState)
                        SampleEditorKind.IMAGE -> ImageEditorRoute(state = imageState)
                    }
                }

                StudioDestination.PROJECTS -> ProjectsRoute()
                StudioDestination.SETTINGS -> AppearancePreferencesRoute()
            }
        }
    }
}
