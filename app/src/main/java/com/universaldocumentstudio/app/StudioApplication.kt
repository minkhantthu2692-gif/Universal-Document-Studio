package com.universaldocumentstudio.app

import android.app.Application
import com.universaldocumentstudio.app.data.extraction.ExtractionRuntime

/** Registers process-wide job handlers before any UI can enqueue work. */
class StudioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ExtractionRuntime.initialize(this)
    }
}
