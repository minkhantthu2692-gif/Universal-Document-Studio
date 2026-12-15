package com.universaldocumentstudio.app.domain.preprocess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PreprocessModelsTest {
    private val plannerId = ImageProcessingEngineId("test-planner")
    private val processorId = ImageProcessingEngineId("test-processor")
    private val checksum = "a".repeat(64)
    private val sourceChecksum = "b".repeat(64)

    private fun image(value: Int = 10, width: Int = 2, height: Int = 2): GrayscaleImage =
        GrayscaleImage.ofLuma(width, height, IntArray(width * height) { value })

    private fun plan(
        operations: List<PlannedOperation> = emptyList(),
        skipped: List<SkippedOperation> = emptyList(),
        binarization: BinarizationParameters? = null,
    ): PreprocessingPlan = PreprocessingPlan(
        operations = operations,
        skipped = skipped,
        recognitionBinarization = binarization,
        notes = emptyList(),
        sourceGrade = QualityGrade.GOOD,
        sourceReasons = emptyList(),
        plannerId = plannerId,
        plannerVersion = "1",
    )

    private fun op(
        operation: PreprocessingOperation,
        parameters: PreprocessingParameters,
        reason: String = "measured reason",
    ): PlannedOperation = PlannedOperation(operation, reason, parameters)

    private fun variant(
        role: VariantRole = VariantRole.GREY,
        colorSpace: VariantColorSpace = VariantColorSpace.LUMA_8,
        binarization: BinarizationParameters? = null,
        image: GrayscaleImage = image(),
        operations: List<PlannedOperation> = emptyList(),
        variantId: String = "grey-test",
        variantChecksum: String = checksum,
    ): ProcessedImageVariant = ProcessedImageVariant(
        variantId = variantId,
        role = role,
        colorSpace = colorSpace,
        image = image,
        checksumSha256 = variantChecksum,
        sourceChecksumSha256 = sourceChecksum,
        operations = operations,
        binarization = binarization,
        plannerId = plannerId,
        plannerVersion = "1",
        processorId = processorId,
        processorVersion = "1",
        createdAtEpochMillis = 1234L,
    )

    @Test
    fun thresholdsValidateOrderingAndRanges() {
        val defaults = DocumentQualityThresholds()
        assertTrue(defaults.goodContrast > defaults.usableContrast)
        assertThrows(IllegalArgumentException::class.java) {
            DocumentQualityThresholds(goodContrast = 20.0, usableContrast = 30.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DocumentQualityThresholds(poorContrast = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DocumentQualityThresholds(noiseSigma = -1.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DocumentQualityThresholds(minimumShortSidePx = -1)
        }
    }

    @Test
    fun qualitySignalsAndReportValidateBoundsAndReasons() {
        val signals = validSignals()
        val report = DocumentQualityReport(
            signals = signals,
            assessor = ImageProcessingEngineId("test-quality"),
            assessorVersion = "1",
            assessedAtEpochMillis = 10L,
            unsupportedSignals = setOf(QualityUnsupportedSignal.GLARE_OR_REFLECTION_DETECTION),
        )
        assertEquals(QualityGrade.GOOD, report.signals.grade)
        assertThrows(IllegalArgumentException::class.java) {
            signals.copy(illuminationUniformity = 1.5)
        }
        assertThrows(IllegalArgumentException::class.java) {
            signals.copy(reasons = listOf(QualityReason.BLUR, QualityReason.BLUR))
        }
        assertThrows(IllegalArgumentException::class.java) {
            signals.copy(contrast = Double.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            report.copy(assessorVersion = " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            report.copy(assessedAtEpochMillis = -1L)
        }
    }

    @Test
    fun preprocessingPlanValidatesOperationsParametersOrderAndSkipped() {
        val deskew = op(
            PreprocessingOperation.DESKEW,
            PreprocessingParameters.Deskew(-2.0),
        )
        val stretch = op(
            PreprocessingOperation.CONTRAST_STRETCH,
            PreprocessingParameters.ContrastStretch(2.0, 98.0),
        )
        val valid = plan(
            operations = listOf(deskew, stretch),
            skipped = listOf(SkippedOperation(PreprocessingOperation.UNSHARP_MASK, "sharp")),
        )
        assertEquals(2, valid.operations.size)

        assertThrows(IllegalArgumentException::class.java) {
            plan(operations = listOf(deskew, deskew))
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(operations = listOf(stretch, deskew))
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(
                    op(PreprocessingOperation.DESKEW, PreprocessingParameters.MedianDenoise),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(deskew),
                skipped = listOf(SkippedOperation(PreprocessingOperation.DESKEW, "both")),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                skipped = listOf(
                    SkippedOperation(PreprocessingOperation.DESKEW, "a"),
                    SkippedOperation(PreprocessingOperation.DESKEW, "b"),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(
                    op(
                        PreprocessingOperation.DESKEW,
                        PreprocessingParameters.Deskew(9.0),
                    ),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(
                    op(
                        PreprocessingOperation.CONTRAST_STRETCH,
                        PreprocessingParameters.ContrastStretch(98.0, 2.0),
                    ),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(
                    op(
                        PreprocessingOperation.UNSHARP_MASK,
                        PreprocessingParameters.UnsharpMask(2.5),
                    ),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BinarizationParameters(window = 24)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BinarizationParameters(k = 1.5)
        }
        assertThrows(IllegalArgumentException::class.java) {
            plan(
                operations = listOf(
                    PlannedOperation(
                        PreprocessingOperation.MEDIAN_DENOISE,
                        " ",
                        PreprocessingParameters.MedianDenoise,
                    ),
                ),
            )
        }
    }

    @Test
    fun grayscaleImageIsImmutableAndValidated() {
        val backing = byteArrayOf(1, 2, 3, 4)
        val image = GrayscaleImage.ofBytes(2, 2, backing)
        backing[0] = 99
        assertEquals(1, image.pixelAt(0, 0))
        val copy = image.copyPixels()
        copy[1] = 88
        assertEquals(2, image.pixelAt(1, 0))
        assertTrue(image.contentEquals(GrayscaleImage.ofLuma(2, 2, intArrayOf(1, 2, 3, 4))))
        assertFalse(image.contentEquals(GrayscaleImage.ofLuma(2, 2, intArrayOf(1, 2, 3, 5))))
        assertThrows(IllegalArgumentException::class.java) { image.pixelAt(2, 0) }
        assertThrows(IllegalArgumentException::class.java) { GrayscaleImage.ofBytes(2, 2, ByteArray(3)) }
        assertEquals(255, GrayscaleImage.ofLuma(1, 1, intArrayOf(999)).pixelAt(0, 0))
    }

    @Test
    fun variantsValidateProvenanceChecksumsAndRoleConsistency() {
        val grey = variant()
        assertEquals(VariantRole.GREY, grey.role)
        val binaryParams = BinarizationParameters()
        val binary = variant(
            role = VariantRole.RECOGNITION_BINARY,
            colorSpace = VariantColorSpace.BINARY_8,
            binarization = binaryParams,
            variantId = "binary-test",
        )
        val variants = PreprocessedVariants(
            plan = plan(binarization = binaryParams),
            greyVariant = grey,
            recognitionBinaryVariant = binary,
            unsupportedFeatures = setOf(PreprocessingUnsupportedFeature.UPSCALING_OR_SUPER_RESOLUTION),
        )
        assertEquals(VariantRole.RECOGNITION_BINARY, variants.recognitionBinaryVariant?.role)

        assertThrows(IllegalArgumentException::class.java) {
            variant(variantChecksum = "not-a-checksum")
        }
        assertThrows(IllegalArgumentException::class.java) {
            variant(role = VariantRole.GREY, colorSpace = VariantColorSpace.BINARY_8)
        }
        assertThrows(IllegalArgumentException::class.java) {
            variant(role = VariantRole.GREY, binarization = binaryParams)
        }
        assertThrows(IllegalArgumentException::class.java) {
            variant(
                role = VariantRole.RECOGNITION_BINARY,
                colorSpace = VariantColorSpace.LUMA_8,
                binarization = binaryParams,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            variant(
                role = VariantRole.RECOGNITION_BINARY,
                colorSpace = VariantColorSpace.BINARY_8,
                binarization = null,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessedVariants(
                plan = plan(binarization = binaryParams),
                greyVariant = grey,
                recognitionBinaryVariant = null,
                unsupportedFeatures = emptySet(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessedVariants(
                plan = plan(binarization = null),
                greyVariant = grey,
                recognitionBinaryVariant = binary,
                unsupportedFeatures = emptySet(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            variants.copy(greyVariant = variant(operations = listOf(
                op(PreprocessingOperation.MEDIAN_DENOISE, PreprocessingParameters.MedianDenoise),
            )))
        }
    }

    @Test
    fun outcomesBoundDetailsAndLimitsValidate() {
        assertEquals(
            QualityAssessmentOutcome.MAX_DETAIL_LENGTH,
            PreprocessingOutcome.MAX_DETAIL_LENGTH,
        )
        assertThrows(IllegalArgumentException::class.java) {
            QualityAssessmentOutcome.Failure(QualityFailureReason.UNKNOWN, "x".repeat(201))
        }
        assertThrows(IllegalArgumentException::class.java) {
            QualityAssessmentOutcome.Unsupported(QualityUnsupportedReason.ENGINE_UNAVAILABLE, "x".repeat(201))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessingOutcome.Failure(PreprocessingFailureReason.UNKNOWN, "x".repeat(201))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessingOutcome.Unsupported(
                PreprocessingUnsupportedReason.ENGINE_UNAVAILABLE,
                "x".repeat(201),
            )
        }
        assertThrows(IllegalArgumentException::class.java) { PreprocessLimits(maxImageBytes = 0) }
        assertThrows(IllegalArgumentException::class.java) { PreprocessLimits(maxDimensionPx = 0) }
        assertThrows(IllegalArgumentException::class.java) { PreprocessLimits(maxPixelCount = 0) }
        assertThrows(IllegalArgumentException::class.java) { ImageProcessingEngineId(" ") }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessingPlannerThresholds(maximumRotationDeskewDegrees = 12.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreprocessingPlannerThresholds(contrastLowPercentile = 99.0, contrastHighPercentile = 2.0)
        }
    }

    private fun validSignals(): DocumentQualitySignals = DocumentQualitySignals(
        width = 100,
        height = 100,
        meanLuma = 200.0,
        contrast = 60.0,
        laplacianVariance = 100.0,
        relativeSharpness = 0.5,
        noiseSigma = 0.0,
        illuminationSpread = 0.0,
        illuminationUniformity = 1.0,
        inkCoverage = 0.1,
        skewDegrees = 0.0,
        grade = QualityGrade.GOOD,
        reasons = emptyList(),
    )
}
