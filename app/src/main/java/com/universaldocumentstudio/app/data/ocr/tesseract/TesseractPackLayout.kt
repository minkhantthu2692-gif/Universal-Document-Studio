package com.universaldocumentstudio.app.data.ocr.tesseract

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import java.io.File

/**
 * Maps a pack language to a Tesseract traineddata code.
 *
 * Only English is wired for P2.6; P2.7 adds Myanmar. Unknown tags return `null` so the adapter
 * reports an explicit unsupported outcome instead of guessing.
 */
internal object TesseractLanguage {
    fun toTessdataCode(language: OcrLanguage): String? =
        when (language.languageTag.trim().lowercase()) {
            "en", "eng" -> "eng"
            else -> null
        }
}

/**
 * Deterministic app-private layout for a staged Tesseract language file.
 *
 * Tesseract requires `<dataPath>/tessdata/<code>.traineddata`, so the verified pack payload is
 * copied once into a directory keyed by pack id and checksum prefix. This cache is disposable; the
 * pack repository remains the source of truth.
 */
internal object TesseractPackLayout {
    const val TESSDATA_DIRECTORY: String = "tessdata"

    fun dataRoot(rootDirectory: File, pack: InstalledOcrLanguagePack): File =
        File(rootDirectory, "${pack.manifest.packId.value}-${pack.manifest.checksum.sha256.take(16)}")

    fun traineddataFile(
        rootDirectory: File,
        pack: InstalledOcrLanguagePack,
        code: String,
    ): File = File(File(dataRoot(rootDirectory, pack), TESSDATA_DIRECTORY), "$code.traineddata")
}
