package com.universaldocumentstudio.app.ui.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.editor.EditableImage
import com.universaldocumentstudio.app.domain.editor.ImageEditFailure
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "image editor compact", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ImageEditorCompactPreview() {
    Frame(image = sampleEditableImage(), error = null, canUndo = false)
}

@PreviewTest
@Preview(name = "figure editor error", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun FigureEditorErrorPreview() {
    Frame(
        image = sampleEditableFigure(),
        error = ImageEditFailure.WRONG_KIND,
        canUndo = true,
    )
}

@Composable
private fun Frame(
    image: EditableImage,
    error: ImageEditFailure?,
    canUndo: Boolean,
) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        ImageEditorScreen(
            image = image,
            assets = SAMPLE_IMAGE_ASSETS,
            canUndo = canUndo,
            canRedo = false,
            error = error,
            onAltTextChange = {},
            onTitleChange = {},
            onCaptionChange = {},
            onFitChange = {},
            onRotationChange = {},
            onRotateLeft = {},
            onRotateRight = {},
            onResetRotation = {},
            onSelectAsset = {},
            onUndo = {},
            onRedo = {},
            onLoadImageSample = {},
            onLoadFigureSample = {},
        )
    }
}
