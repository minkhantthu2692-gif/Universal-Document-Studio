package com.universaldocumentstudio.app.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.ui.theme.ShapeProfile
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(
    name = "light",
    showBackground = true,
    widthDp = 412,
    heightDp = 2000,
)
@Composable
fun LightPreview() {
    DesignSystemPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.BALANCED,
        dynamicColor = true,
    )
}

@PreviewTest
@Preview(
    name = "dark",
    showBackground = true,
    widthDp = 412,
    heightDp = 2000,
)
@Composable
fun DarkPreview() {
    DesignSystemPreviewFrame(
        themeMode = ThemeMode.DARK,
        shapeProfile = ShapeProfile.BALANCED,
        dynamicColor = true,
    )
}

@PreviewTest
@Preview(
    name = "expressive",
    showBackground = true,
    widthDp = 412,
    heightDp = 2000,
)
@Composable
fun ExpressivePreview() {
    DesignSystemPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.EXPRESSIVE,
        dynamicColor = false,
    )
}

@PreviewTest
@Preview(
    name = "large text",
    showBackground = true,
    widthDp = 412,
    heightDp = 2200,
    fontScale = 1.3f,
)
@Composable
fun LargeTextPreview() {
    DesignSystemPreviewFrame(
        themeMode = ThemeMode.LIGHT,
        shapeProfile = ShapeProfile.BALANCED,
        dynamicColor = false,
    )
}

@Composable
private fun DesignSystemPreviewFrame(
    themeMode: ThemeMode,
    shapeProfile: ShapeProfile,
    dynamicColor: Boolean,
) {
    UniversalDocumentStudioTheme(
        themeMode = themeMode,
        dynamicColor = false,
        shapeProfile = shapeProfile,
    ) {
        DesignSystemPreviewScreen(
            themeMode = themeMode,
            shapeProfile = shapeProfile,
            dynamicColor = dynamicColor,
            dynamicColorAvailable = true,
            onThemeModeChange = {},
            onShapeProfileChange = {},
            onDynamicColorChange = {},
            onReset = {},
        )
    }
}
