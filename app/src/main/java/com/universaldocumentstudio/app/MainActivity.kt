package com.universaldocumentstudio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.universaldocumentstudio.app.ui.StudioApp
import com.universaldocumentstudio.app.ui.theme.UniversalDocumentStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UniversalDocumentStudioTheme {
                StudioApp()
            }
        }
    }
}
