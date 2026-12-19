package com.universaldocumentstudio.app.ui.render

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.universaldocumentstudio.app.domain.ir.PageSize
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.ui.theme.ThemeMode
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

@PreviewTest
@Preview(name = "page viewer no source", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PageViewerNoSourcePreview() {
    PageViewerPreview(
        sourceFile = null,
        pageSizes = listOf(PageSize(width = 612.0, height = 792.0)),
    )
}

@PreviewTest
@Preview(name = "page viewer empty", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PageViewerEmptyPreview() {
    PageViewerPreview(
        sourceFile = null,
        pageSizes = emptyList(),
    )
}

@Composable
private fun PageViewerPreview(
    sourceFile: java.io.File?,
    pageSizes: List<PageSize>,
) {
    UniversalDocumentStudioTheme(
        themeMode = ThemeMode.LIGHT,
        dynamicColor = false,
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            VirtualizedPageViewer(
                sourceFile = sourceFile,
                sourceType = SourceType.PDF,
                pageSizes = pageSizes,
            )
        }
    }
}
