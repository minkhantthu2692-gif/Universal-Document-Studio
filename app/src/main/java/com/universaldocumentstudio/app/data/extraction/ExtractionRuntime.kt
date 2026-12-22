package com.universaldocumentstudio.app.data.extraction

import android.app.Application
import android.content.Context
import android.os.Build
import com.universaldocumentstudio.app.data.cache.FileCacheManager
import com.universaldocumentstudio.app.data.docx.NativeDocxImportEngine
import com.universaldocumentstudio.app.data.intake.LocalSourceStore
import com.universaldocumentstudio.app.data.job.JobHandlers
import com.universaldocumentstudio.app.data.job.WorkManagerJobRepository
import com.universaldocumentstudio.app.data.ocr.LocalOcrLanguagePackRepository
import com.universaldocumentstudio.app.data.ocr.tesseract.TesseractPrintedOcrEngine
import com.universaldocumentstudio.app.data.pdf.PlatformPdfTextExtractor
import com.universaldocumentstudio.app.data.pptx.NativePptxImportEngine
import com.universaldocumentstudio.app.data.review.ExtractionReviewSessionSource
import com.universaldocumentstudio.app.domain.extraction.DocumentExtractionPipeline
import com.universaldocumentstudio.app.domain.extraction.ExtractionJobType
import com.universaldocumentstudio.app.domain.extraction.ExtractionResultStore
import com.universaldocumentstudio.app.domain.intake.SourceStore
import com.universaldocumentstudio.app.domain.job.JobRepository
import com.universaldocumentstudio.app.domain.ocr.LocalPrintedOcrRecognizer
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackRepository
import com.universaldocumentstudio.app.domain.review.ReviewSessionSource
import java.io.File

/**
 * Process-wide wiring for document extraction.
 *
 * Dependencies are created once from the application context so the intake UI, the extraction UI
 * and the WorkManager job handler operate on the same app-private storage and repositories.
 */
class ExtractionRuntime private constructor(
    val sourceStore: SourceStore,
    val ocrPackRepository: OcrLanguagePackRepository,
    val resultStore: ExtractionResultStore,
    val pipeline: DocumentExtractionPipeline,
    val jobRepository: JobRepository,
    val reviewSessionSource: ReviewSessionSource,
    val clock: () -> Long,
) {
    companion object {
        @Volatile
        private var instance: ExtractionRuntime? = null

        fun get(context: Context): ExtractionRuntime {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: create(context.applicationContext as Application).also { instance = it }
            }
        }

        fun initialize(application: Application) {
            val runtime = get(application)
            JobHandlers.register(
                ExtractionJobType.DOCUMENT,
                ExtractionJobHandler(runtime.pipeline),
            )
        }

        private fun create(application: Application): ExtractionRuntime {
            val clock: () -> Long = { System.currentTimeMillis() }
            val sourcesRoot = File(application.filesDir, SOURCES_DIR)
            val extractedRoot = File(application.filesDir, EXTRACTED_DIR)
            val sourceStore = LocalSourceStore(sourcesRoot)
            val ocrPackRepository = LocalOcrLanguagePackRepository(
                rootDirectory = File(application.filesDir, OCR_PACKS_DIR),
                currentAppVersionCode = appVersionCode(application),
            )
            val resultStore = LocalExtractionResultStore(extractedRoot)
            val ocrRecognizer = LocalPrintedOcrRecognizer(
                engine = TesseractPrintedOcrEngine(
                    tessdataRootDirectory = File(
                        application.cacheDir,
                        FileCacheManager.OCR_WORKING_DIRECTORY,
                    ),
                ),
                packs = ocrPackRepository,
            )
            val pipeline = LocalDocumentExtractionPipeline(
                sourcesRoot = sourcesRoot,
                extractedRoot = extractedRoot,
                sourceStore = sourceStore,
                resultStore = resultStore,
                pdfExtractor = PlatformPdfTextExtractor(),
                docxEngine = NativeDocxImportEngine(),
                pptxEngine = NativePptxImportEngine(),
                ocrRecognizer = ocrRecognizer,
                clock = clock,
            )
            return ExtractionRuntime(
                sourceStore = sourceStore,
                ocrPackRepository = ocrPackRepository,
                resultStore = resultStore,
                pipeline = pipeline,
                jobRepository = WorkManagerJobRepository.create(application),
                reviewSessionSource = ExtractionReviewSessionSource(
                    extractedRoot = extractedRoot,
                    sourcesRoot = sourcesRoot,
                    sourceStore = sourceStore,
                    clock = clock,
                ),
                clock = clock,
            )
        }

        private fun appVersionCode(application: Application): Long {
            val info = application.packageManager.getPackageInfo(application.packageName, 0)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }

        private const val SOURCES_DIR = "sources"
        private const val EXTRACTED_DIR = "extracted"
        private const val OCR_PACKS_DIR = "ocr-packs"
    }
}
