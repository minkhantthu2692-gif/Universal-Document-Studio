package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.DocumentQualityThresholds
import com.universaldocumentstudio.app.domain.preprocess.LocalDocumentQualityAssessor
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentOutcome
import com.universaldocumentstudio.app.domain.preprocess.QualityAssessmentRequest
import com.universaldocumentstudio.app.domain.preprocess.QualityEngineRequest
import com.universaldocumentstudio.app.domain.preprocess.QualityFailureReason
import com.universaldocumentstudio.app.domain.preprocess.QualityGrade
import com.universaldocumentstudio.app.domain.preprocess.QualityReason
import com.universaldocumentstudio.app.domain.preprocess.PreprocessLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SignalDocumentQualityEngineTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun corpusSignalsMatchP011GradesAndReasons() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val expectedGrades = mapOf(
            "clean" to QualityGrade.GOOD,
            "glare" to QualityGrade.GOOD,
            "blur_motion" to QualityGrade.USABLE,
            "lowres" to QualityGrade.USABLE,
            "perspective" to QualityGrade.USABLE,
            "rotated_4deg" to QualityGrade.USABLE,
            "blur_gauss" to QualityGrade.DEGRADED,
            "low_contrast" to QualityGrade.DEGRADED,
            "noise_jpeg" to QualityGrade.DEGRADED,
            "shadow" to QualityGrade.DEGRADED,
        )
        val expectedReasons = mapOf(
            "clean" to emptySet<QualityReason>(),
            "glare" to emptySet(),
            "blur_motion" to emptySet(),
            "lowres" to setOf(QualityReason.LOW_RESOLUTION),
            "perspective" to setOf(QualityReason.SKEW),
            "rotated_4deg" to setOf(QualityReason.SKEW),
            "blur_gauss" to setOf(QualityReason.BLUR),
            "low_contrast" to setOf(QualityReason.LOW_CONTRAST),
            "noise_jpeg" to setOf(QualityReason.NOISE),
            "shadow" to setOf(QualityReason.UNEVEN_ILLUMINATION),
        )
        val assessor = LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(JvmPreprocessImageDecoder(), clock = { 99L }),
            ioDispatcher = Dispatchers.Unconfined,
        )
        for (sample in samples!!) {
            val before = preprocessSha256Hex(sample.imageFile)
            val outcome = assessor.assess(QualityAssessmentRequest(sample.imageFile))
            assertTrue("expected success for ${sample.id}: $outcome", outcome is QualityAssessmentOutcome.Success)
            val report = (outcome as QualityAssessmentOutcome.Success).report
            val signals = report.signals
            assertEquals(sample.width, signals.width)
            assertEquals(sample.height, signals.height)
            assertEquals("grade for ${sample.id}", expectedGrades.getValue(sample.id), signals.grade)
            assertEquals("reasons for ${sample.id}", expectedReasons.getValue(sample.id), signals.reasons.toSet())
            assertEquals(
                SignalDocumentQualityEngine.UNSUPPORTED_SIGNALS,
                report.unsupportedSignals,
            )
            assertEquals(SignalDocumentQualityEngine.ENGINE_VERSION, report.assessorVersion)
            assertEquals(99L, report.assessedAtEpochMillis)
            assertEquals("source image must stay immutable", before, preprocessSha256Hex(sample.imageFile))
        }
    }

    @Test
    fun thresholdsAreConfigurablePerRequest() = runBlocking {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val clean = samples!!.first { it.id == "clean" }
        val assessor = LocalDocumentQualityAssessor(
            SignalDocumentQualityEngine(JvmPreprocessImageDecoder()),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val strict = assessor.assess(
            QualityAssessmentRequest(
                clean.imageFile,
                DocumentQualityThresholds(minimumShortSidePx = 1_000),
            ),
        )
        val report = (strict as QualityAssessmentOutcome.Success).report
        assertTrue(report.signals.reasons.contains(QualityReason.LOW_RESOLUTION))
        assertTrue(report.signals.grade != QualityGrade.GOOD)
    }

    @Test
    fun engineRejectsLimitsCorruptFilesAndHonorsCancellation() {
        val samples = loadPreprocessCorpus()
        assumeTrue("P0.11 preprocessing corpus not found", samples != null)
        val clean = samples!!.first { it.id == "clean" }.imageFile
        val engine = SignalDocumentQualityEngine(JvmPreprocessImageDecoder(), clock = { 123L })

        val tooLarge = engine.assess(
            QualityEngineRequest(
                clean,
                DocumentQualityThresholds(),
                PreprocessLimits(maxPixelCount = 100),
            ),
        ) { }
        assertEquals(QualityFailureReason.IMAGE_TOO_LARGE, (tooLarge as QualityAssessmentOutcome.Failure).reason)

        val corrupt = temp.newFile("corrupt.png").apply { writeBytes("not an image".toByteArray()) }
        val decodeFailure = engine.assess(
            QualityEngineRequest(corrupt, DocumentQualityThresholds(), PreprocessLimits()),
        ) { }
        assertEquals(
            QualityFailureReason.IMAGE_DECODE_FAILED,
            (decodeFailure as QualityAssessmentOutcome.Failure).reason,
        )

        assertThrows(CancellationException::class.java) {
            engine.assess(
                QualityEngineRequest(clean, DocumentQualityThresholds(), PreprocessLimits()),
            ) { throw CancellationException("test cancel") }
        }
    }
}
