package com.universaldocumentstudio.app.spike.text

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.universaldocumentstudio.app.ui.spike.richtext.RichTextSpikeRoute
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

/**
 * Debug-only host for the P0.9 rich text spike. It is not reachable from the release app and adds no
 * production editor entry point.
 */
class RichTextSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UniversalDocumentStudioTheme {
                RichTextSpikeRoute()
            }
        }
    }
}
