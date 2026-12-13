package com.universaldocumentstudio.app.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.universaldocumentstudio.app.ui.design.DesignSystemPreviewScreen
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@Composable
fun StudioApp(modifier: Modifier = Modifier) {
    var themeMode by rememberSaveable { mutableStateOf(ThemeMode.SYSTEM) }
    var shapeProfile by rememberSaveable { mutableStateOf(ShapeProfile.BALANCED) }
    var dynamicColor by rememberSaveable { mutableStateOf(true) }
    val dynamicColorAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        shapeProfile = shapeProfile,
    ) {
        DesignSystemPreviewScreen(
            themeMode = themeMode,
            shapeProfile = shapeProfile,
            dynamicColor = dynamicColor,
            dynamicColorAvailable = dynamicColorAvailable,
            onThemeModeChange = { themeMode = it },
            onShapeProfileChange = { shapeProfile = it },
            onDynamicColorChange = { dynamicColor = it },
            onReset = {
                themeMode = ThemeMode.SYSTEM
                shapeProfile = ShapeProfile.BALANCED
                dynamicColor = true
            },
            modifier = modifier,
        )
    }
}
