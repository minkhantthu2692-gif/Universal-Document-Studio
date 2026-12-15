package com.universaldocumentstudio.app.data.ocr.tesseract

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import java.io.File

/**
 * Maps a pack language to a Tesseract traineddata code.
 *
 * English (`en`/`eng`) and Myanmar (`my`/`mya`) are wired; other tags return `null` so the adapter
 * reports an explicit unsupported outcome instead of guessing.
 */
internal object TesseractLanguage {
    fun toTessdataCode(language: OcrLanguage): String? =
        when (language.languageTag.trim().lowercase()) {
            "en", "eng" -> "eng"
            "my", "mya" -> "mya"
            else -> null
        }

    /**
     * Builds a Tesseract language specification such as `mya` or `mya+eng`.
     *
     * The order is preserved so the first language can act as the primary model; repeated codes are
     * collapsed. Returns `null` when any language has no mapping, so a mixed request is never
     * silently reduced to the languages Tesseract happens to know.
     */
    fun toTessdataSpec(languages: List<OcrLanguage>): String? {
        if (languages.isEmpty()) return null
        val codes = languages.map { toTessdataCode(it) ?: return null }
        return codes.distinct().joinToString("+")
    }
}

/**
 * Deterministic app-private layout for staged Tesseract language files.
 *
 * Tesseract requires `<dataPath>/tessdata/<code>.traineddata`, so verified pack payloads are copied
 * into a directory keyed by the pack ids and checksum prefixes they came from. This cache is
 * disposable; the pack repository remains the source of truth.
 */
internal object TesseractPackLayout {
    const val TESSDATA_DIRECTORY: String = "tessdata"

    fun dataRoot(rootDirectory: File, pack: InstalledOcrLanguagePack): File =
        dataRoot(rootDirectory, listOf(pack))

    /**
     * Keys the cache by every involved pack so a primary-only run and a mixed run with the same
     * primary never reuse each other's staged models.
     */
    fun dataRoot(rootDirectory: File, packs: List<InstalledOcrLanguagePack>): File {
        val key = packs.distinctBy { it.manifest.packId.value }
            .joinToString("-") {
                "${it.manifest.packId.value}-${it.manifest.checksum.sha256.take(16)}"
            }
        return File(rootDirectory, key)
    }

    fun traineddataFile(
        rootDirectory: File,
        pack: InstalledOcrLanguagePack,
        code: String,
    ): File = File(File(dataRoot(rootDirectory, pack), TESSDATA_DIRECTORY), "$code.traineddata")
}
