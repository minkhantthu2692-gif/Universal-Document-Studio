package com.universaldocumentstudio.app.spike.review

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.universaldocumentstudio.app.ui.spike.review.ConfidenceReviewSpikeRoute
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

/**
 * Debug-only host for the P0.14 confidence/human-correction prototype. It is not reachable from the
 * release app and adds no production review, editor or export entry point.
 */
class ConfidenceReviewSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UniversalDocumentStudioTheme {
                ConfidenceReviewSpikeRoute()
            }
        }
    }
}
