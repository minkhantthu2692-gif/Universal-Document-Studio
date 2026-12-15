package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import com.universaldocumentstudio.app.domain.preprocess.ImagePreprocessingEngine
import com.universaldocumentstudio.app.domain.preprocess.ImageProcessingEngineId
import com.universaldocumentstudio.app.domain.preprocess.PreprocessedVariants
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingEngineRequest
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingFailureReason
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOperation
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingOutcome
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingParameters
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingPlan
import com.universaldocumentstudio.app.domain.preprocess.PreprocessingUnsupportedFeature
import com.universaldocumentstudio.app.domain.preprocess.ProcessedImageVariant
import com.universaldocumentstudio.app.domain.preprocess.VariantColorSpace
import com.universaldocumentstudio.app.domain.preprocess.VariantRole
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Production pure-Kotlin preprocessing engine.
 *
 * The source image is only read. Every plan operation returns a new immutable image (the source
 * instance is never mutated), the grey variant is always produced, and a recognition-only binary
 * variant is produced only when the plan requests it. Variants carry source/output SHA-256,
 * dimensions, color space, typed operations/parameters, engine provenance and a timestamp.
 */
class LumaPreprocessingEngine(
    private val decoder: PreprocessImageDecoder,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ImagePreprocessingEngine {
    override val processorId: ImageProcessingEngineId =
        ImageProcessingEngineId("luma-preprocessing-pipeline")

    override val processorVersion: String = ENGINE_VERSION

    override fun generate(
        request: PreprocessingEngineRequest,
        checkCancellation: () -> Unit,
    ): PreprocessingOutcome {
        checkCancellation()
        val dimensions = decoder.probeDimensions(request.imageFile)
            ?: return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_DECODE_FAILED)
        val limits = request.limits
        if (dimensions.width > limits.maxDimensionPx ||
            dimensions.height > limits.maxDimensionPx ||
            dimensions.width.toLong() * dimensions.height > limits.maxPixelCount
        ) {
            return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_TOO_LARGE)
        }
        checkCancellation()
        val source = decoder.decodeLuma(request.imageFile, checkCancellation)
            ?: return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_DECODE_FAILED)
        if (source.width != dimensions.width || source.height != dimensions.height) {
            return PreprocessingOutcome.Failure(PreprocessingFailureReason.IMAGE_DECODE_FAILED)
        }
        checkCancellation()

        val sourceChecksum = try {
            sha256File(request.imageFile, checkCancellation)
        } catch (_: IOException) {
            return PreprocessingOutcome.Failure(PreprocessingFailureReason.IO_ERROR)
        }
        checkCancellation()

        var current = source
        for (planned in request.plan.operations) {
            checkCancellation()
            current = when (val parameters = planned.parameters) {
                is PreprocessingParameters.Deskew ->
                    PreprocessOps.rotateClockwise(current, parameters.degrees, checkCancellation)
                is PreprocessingParameters.IlluminationNormalization ->
                    PreprocessOps.normalizeIllumination(
                        current,
                        parameters.blockSize,
                        parameters.targetBackground,
                        checkCancellation,
                    )
                PreprocessingParameters.MedianDenoise ->
                    PreprocessOps.medianDenoise(current, checkCancellation)
                is PreprocessingParameters.ContrastStretch ->
                    PreprocessOps.percentileStretch(
                        current,
                        parameters.lowPercentile,
                        parameters.highPercentile,
                        checkCancellation,
                    )
                is PreprocessingParameters.UnsharpMask ->
                    PreprocessOps.unsharpMask(current, parameters.amount, checkCancellation)
            }
            if (current.width > limits.maxDimensionPx ||
                current.height > limits.maxDimensionPx ||
                current.width.toLong() * current.height > limits.maxPixelCount
            ) {
                return PreprocessingOutcome.Failure(PreprocessingFailureReason.OUTPUT_TOO_LARGE)
            }
        }
        checkCancellation()

        val timestamp = clock().coerceAtLeast(0L)
        val greyChecksum = sha256Bytes(current.copyPixels())
        val greyVariant = buildVariant(
            role = VariantRole.GREY,
            colorSpace = VariantColorSpace.LUMA_8,
            image = current,
            checksum = greyChecksum,
            sourceChecksum = sourceChecksum,
            plan = request.plan,
            binarization = null,
            timestamp = timestamp,
        )

        var binaryVariant: ProcessedImageVariant? = null
        val binarization = request.plan.recognitionBinarization
        if (binarization != null) {
            checkCancellation()
            val binary = PreprocessOps.sauvolaBinarize(current, binarization, checkCancellation)
            val binaryChecksum = sha256Bytes(binary.copyPixels())
            binaryVariant = buildVariant(
                role = VariantRole.RECOGNITION_BINARY,
                colorSpace = VariantColorSpace.BINARY_8,
                image = binary,
                checksum = binaryChecksum,
                sourceChecksum = sourceChecksum,
                plan = request.plan,
                binarization = binarization,
                timestamp = timestamp,
            )
        }

        return PreprocessingOutcome.Success(
            PreprocessedVariants(
                plan = request.plan,
                greyVariant = greyVariant,
                recognitionBinaryVariant = binaryVariant,
                unsupportedFeatures = UNSUPPORTED_FEATURES,
            ),
        )
    }

    private fun buildVariant(
        role: VariantRole,
        colorSpace: VariantColorSpace,
        image: GrayscaleImage,
        checksum: String,
        sourceChecksum: String,
        plan: PreprocessingPlan,
        binarization: com.universaldocumentstudio.app.domain.preprocess.BinarizationParameters?,
        timestamp: Long,
    ): ProcessedImageVariant {
        val slug = if (role == VariantRole.GREY) "grey" else "binary"
        val variantId = "$slug-${sourceChecksum.take(12)}-${checksum.take(16)}"
        return ProcessedImageVariant(
            variantId = variantId,
            role = role,
            colorSpace = colorSpace,
            image = image,
            checksumSha256 = checksum,
            sourceChecksumSha256 = sourceChecksum,
            operations = plan.operations,
            binarization = binarization,
            plannerId = plan.plannerId,
            plannerVersion = plan.plannerVersion,
            processorId = processorId,
            processorVersion = processorVersion,
            createdAtEpochMillis = timestamp,
        )
    }

    private fun sha256File(file: File, checkCancellation: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8 * 1024)
            while (true) {
                checkCancellation()
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    private fun sha256Bytes(bytes: ByteArray): String =
        hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(bytes: ByteArray): String {
        val builder = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            builder.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return builder.toString()
    }

    companion object {
        const val ENGINE_VERSION: String = "1"

        private const val HEX = "0123456789abcdef"

        val UNSUPPORTED_FEATURES: Set<PreprocessingUnsupportedFeature> = setOf(
            PreprocessingUnsupportedFeature.ORIENTATION_OR_BOUNDARY_DETECTION,
            PreprocessingUnsupportedFeature.PERSPECTIVE_OR_DEWARP,
            PreprocessingUnsupportedFeature.UPSCALING_OR_SUPER_RESOLUTION,
            PreprocessingUnsupportedFeature.REGION_SPECIFIC_VARIANTS,
            PreprocessingUnsupportedFeature.CALIBRATED_BENEFIT_PREDICTION,
        )

        /** Exposed for tests and callers that need to map operation names deterministically. */
        internal fun operationName(operation: PreprocessingOperation): String = operation.name
    }
}
