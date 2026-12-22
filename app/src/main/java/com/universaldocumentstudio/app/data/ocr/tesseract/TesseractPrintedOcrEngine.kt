package com.universaldocumentstudio.app.data.ocr.tesseract

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.googlecode.tesseract.android.TessBaseAPI
import com.universaldocumentstudio.app.data.cache.OcrWorkingCacheGate
import com.universaldocumentstudio.app.domain.ocr.OcrConfidence
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrEngineLanguageInput
import com.universaldocumentstudio.app.domain.ocr.OcrPackReference
import com.universaldocumentstudio.app.domain.ocr.OcrPixelRect
import com.universaldocumentstudio.app.domain.ocr.OcrPreprocessingVariant
import com.universaldocumentstudio.app.domain.ocr.OcrTextBlock
import com.universaldocumentstudio.app.domain.ocr.OcrWord
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrEngine
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrEngineRequest
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrFailureReason
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrPage
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrResult
import com.universaldocumentstudio.app.domain.ocr.PrintedOcrUnsupportedReason
import com.universaldocumentstudio.app.domain.ocr.normalizeOcrText
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException

/**
 * Tesseract 5 printed-text engine (Tesseract4Android) that recognizes one local image with the
 * verified payloads of installed language packs.
 *
 * Each pack payload is the raw `<code>.traineddata` bytes. It is copied once into an app-private
 * `tessdata` directory keyed by the pack ids and checksum prefixes, because Tesseract requires the
 * file to be named after the language code. Multiple packs (for example `mya` plus `eng`) are staged
 * together and initialized with a combined specification such as `mya+eng`. This is a disposable
 * cache, not a second source of truth.
 *
 * The class is blocking: callers must invoke it off the main thread. It never downloads, never
 * writes to the source image and never logs recognized text.
 */
class TesseractPrintedOcrEngine(
    private val tessdataRootDirectory: File,
) : PrintedOcrEngine {

    override val engineId: OcrEngineId = OcrEngineId(ENGINE_ID)

    override fun recognize(
        request: PrintedOcrEngineRequest,
        checkCancellation: () -> Unit,
    ): PrintedOcrResult = OcrWorkingCacheGate.withRead {
        recognizeLocked(request, checkCancellation)
    }

    private fun recognizeLocked(
        request: PrintedOcrEngineRequest,
        checkCancellation: () -> Unit,
    ): PrintedOcrResult {
        val inputs = (listOf(OcrEngineLanguageInput(request.pack, request.payloadFile)) + request.companions)
            .distinctBy { it.pack.manifest.packId.value }
        val staged = ArrayList<Pair<OcrEngineLanguageInput, String>>(inputs.size)
        for (input in inputs) {
            val code = TesseractLanguage.toTessdataCode(input.pack.manifest.language)
                ?: return PrintedOcrResult.Unsupported(
                    PrintedOcrUnsupportedReason.LANGUAGE_NOT_SUPPORTED,
                    "No Tesseract traineddata mapping for language tag " +
                        "'${input.pack.manifest.language.languageTag}'",
                )
            staged += input to code
        }
        val languageSpec = staged.map { it.second }.distinct().joinToString("+")
        checkCancellation()

        val (width, height) = readImageSize(request.imageFile)
            ?: return failure(PrintedOcrFailureReason.IMAGE_DECODE_FAILED)
        if (width > request.limits.maxDimensionPx || height > request.limits.maxDimensionPx ||
            width.toLong() * height.toLong() > request.limits.maxPixelCount
        ) {
            return failure(PrintedOcrFailureReason.IMAGE_TOO_LARGE)
        }
        request.region?.let { region ->
            if (region.right > width || region.bottom > height) {
                return failure(PrintedOcrFailureReason.INVALID_REGION)
            }
        }

        val dataRoot = try {
            prepareDataRoot(staged, checkCancellation)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (io: IOException) {
            return failure(PrintedOcrFailureReason.IO_ERROR, "Could not stage the language pack")
        }
        checkCancellation()

        val bitmap = decodeBitmap(request.imageFile)
            ?: return failure(PrintedOcrFailureReason.IMAGE_DECODE_FAILED)

        var api: TessBaseAPI? = null
        try {
            val tess = TessBaseAPI()
            api = tess
            if (!tess.init(dataRoot.absolutePath, languageSpec)) {
                return failure(
                    PrintedOcrFailureReason.ENGINE_INIT_FAILED,
                    "Tesseract could not load the language pack",
                )
            }
            tess.setImage(bitmap)
            request.region?.let {
                tess.setRectangle(it.left, it.top, it.right - it.left, it.bottom - it.top)
            }
            checkCancellation()

            val rawText = tess.getUTF8Text() ?: ""
            checkCancellation()
            if (rawText.length > request.limits.maxOutputChars) {
                return failure(PrintedOcrFailureReason.OUTPUT_TOO_LARGE)
            }

            val words = collectWords(tess, checkCancellation)
            val blocks = collectBlocks(tess, checkCancellation)
            val meanConfidence = OcrConfidence.percentOrUnknown(tess.meanConfidence().toFloat())
            val page = PrintedOcrPage(
                rawText = rawText,
                normalizedText = normalizeOcrText(rawText),
                words = words,
                blocks = blocks,
                meanConfidence = meanConfidence,
                engine = engineId,
                engineVersion = runCatching { tess.getVersion() }.getOrNull(),
                packId = request.pack.manifest.packId,
                packVersionCode = request.pack.manifest.versionCode,
                packVersionLabel = request.pack.manifest.versionLabel,
                preprocessing = OcrPreprocessingVariant.NONE,
                imageWidthPx = width,
                imageHeightPx = height,
                companionPacks = request.companions.map {
                    OcrPackReference(
                        packId = it.pack.manifest.packId,
                        versionCode = it.pack.manifest.versionCode,
                        versionLabel = it.pack.manifest.versionLabel,
                    )
                },
            )
            return PrintedOcrResult.Success(page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unavailable: UnsatisfiedLinkError) {
            return PrintedOcrResult.Unsupported(
                PrintedOcrUnsupportedReason.ENGINE_UNAVAILABLE,
                "Native OCR library is not available on this device",
            )
        } catch (error: Throwable) {
            return failure(PrintedOcrFailureReason.UNKNOWN, error.javaClass.simpleName)
        } finally {
            runCatching { api?.recycle() }
            runCatching { bitmap.recycle() }
        }
    }

    private fun prepareDataRoot(
        staged: List<Pair<OcrEngineLanguageInput, String>>,
        checkCancellation: () -> Unit,
    ): File {
        val dataRoot = TesseractPackLayout.dataRoot(
            tessdataRootDirectory,
            staged.map { it.first.pack },
        )
        val tessdataDirectory = File(dataRoot, TesseractPackLayout.TESSDATA_DIRECTORY)
        if (!tessdataDirectory.isDirectory &&
            !tessdataDirectory.mkdirs() &&
            !tessdataDirectory.isDirectory
        ) {
            throw IOException("Cannot create tessdata directory")
        }
        for ((language, code) in staged.distinctBy { it.second }) {
            val payload = language.payloadFile
            val target = File(tessdataDirectory, "$code.traineddata")
            if (target.isFile && target.length() == payload.length()) {
                continue
            }
            val temporary = File.createTempFile("traineddata-", ".tmp", tessdataDirectory)
            try {
                payload.inputStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            checkCancellation()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                moveIntoPlace(temporary, target)
            } finally {
                if (temporary.exists()) temporary.delete()
            }
        }
        return dataRoot
    }

    private fun collectWords(api: TessBaseAPI, checkCancellation: () -> Unit): List<OcrWord> {
        val iterator = api.getResultIterator() ?: return emptyList()
        val words = ArrayList<OcrWord>()
        try {
            iterator.begin()
            do {
                checkCancellation()
                val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                if (!text.isNullOrEmpty()) {
                    words += OcrWord(
                        text = text,
                        boundingBox = iterator
                            .getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                            .toOcrRect(),
                        confidence = OcrConfidence.percentOrUnknown(
                            iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD),
                        ),
                    )
                    if (words.size >= MAX_STRUCTURED_ELEMENTS) break
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } finally {
            iterator.delete()
        }
        return words
    }

    private fun collectBlocks(api: TessBaseAPI, checkCancellation: () -> Unit): List<OcrTextBlock> {
        val iterator = api.getResultIterator() ?: return emptyList()
        val blocks = ArrayList<OcrTextBlock>()
        try {
            iterator.begin()
            do {
                checkCancellation()
                val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_BLOCK)
                if (!text.isNullOrEmpty()) {
                    blocks += OcrTextBlock(
                        text = text,
                        boundingBox = iterator
                            .getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_BLOCK)
                            .toOcrRect(),
                        confidence = OcrConfidence.percentOrUnknown(
                            iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_BLOCK),
                        ),
                    )
                    if (blocks.size >= MAX_STRUCTURED_ELEMENTS) break
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_BLOCK))
        } finally {
            iterator.delete()
        }
        return blocks
    }

    private fun readImageSize(file: File): Pair<Int, Int>? = try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        val width = options.outWidth
        val height = options.outHeight
        if (width > 0 && height > 0) width to height else null
    } catch (error: Throwable) {
        null
    }

    private fun decodeBitmap(file: File): Bitmap? = try {
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
        )
    } catch (error: Throwable) {
        null
    }

    private fun moveIntoPlace(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (unsupported: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun failure(reason: PrintedOcrFailureReason, detail: String? = null): PrintedOcrResult =
        PrintedOcrResult.Failure(reason, detail)

    private fun IntArray?.toOcrRect(): OcrPixelRect? {
        if (this == null || size < 4) return null
        val left = this[0]
        val top = this[1]
        val right = this[2]
        val bottom = this[3]
        if (left < 0 || top < 0 || right <= left || bottom <= top) return null
        return OcrPixelRect(left, top, right, bottom)
    }

    private companion object {
        const val ENGINE_ID = "tesseract"
        const val MAX_STRUCTURED_ELEMENTS = 100_000
    }
}
