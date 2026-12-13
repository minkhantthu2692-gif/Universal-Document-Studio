package com.universaldocumentstudio.app.spike.image

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Host-only bridge between the committed P0.11 corpus and the Kotlin spike. It measures quality
 * signals, builds a plan per image, writes the grey and recognition-only variants for the desktop
 * OCR comparison, and records host-JVM timings.
 *
 * This is not an Android measurement and is not production code. It is skipped when the corpus is
 * absent (for example in a module-only checkout without `tools/`).
 */
class PreprocessingCorpusBenchmarkTest {
    @Test
    fun buildVariantsAndMetrics() {
        val root = projectRoot()
        val corpus = File(root, "tools/preprocess_spike/corpus")
        assumeTrue("P0.11 corpus not found at $corpus", corpus.isDirectory)

        val output = File(root, "app/build/preprocess-spike")
        val plannedDir = File(output, "planned").apply { mkdirs() }
        val binaryDir = File(output, "binarized").apply { mkdirs() }
        val timing = ArrayList<String>()
        timing += "image,width,height,assess_ms,plan_ms,apply_ms,binarize_ms,ops"

        val signalLines = ArrayList<String>()
        signalLines += "image,width,height,mean_luma,contrast,laplacian_variance," +
            "relative_sharpness,noise_sigma,illumination_spread,illumination_uniformity," +
            "ink_coverage,skew_degrees,grade,reasons,operations,binarization"

        corpus.listFiles { file -> file.extension.lowercase() == "png" }!!
            .sortedBy { it.name }
            .forEach { file ->
                val id = file.nameWithoutExtension
                val image = readLuma(file)
                val assessStart = System.nanoTime()
                val signals = QualityAssessor.assess(image)
                val assessMs = elapsedMs(assessStart)
                val planStart = System.nanoTime()
                val plan = PreprocessingPlanner.plan(signals)
                val planMs = elapsedMs(planStart)
                val applyStart = System.nanoTime()
                val variant = PreprocessingPipeline.apply(image, plan)
                val applyMs = elapsedMs(applyStart)
                val binarizeStart = System.nanoTime()
                variant.binarizedForRecognition?.let { write(it, File(binaryDir, "$id.png")) }
                val binarizeMs = elapsedMs(binarizeStart)

                write(variant.image, File(plannedDir, "$id.png"))
                signalLines += listOf(
                    id,
                    signals.width,
                    signals.height,
                    number(signals.meanLuma),
                    number(signals.contrast),
                    number(signals.laplacianVariance),
                    number(signals.relativeSharpness, 5),
                    number(signals.noiseSigma),
                    number(signals.illuminationSpread),
                    number(signals.illuminationUniformity, 3),
                    number(signals.inkCoverage, 3),
                    number(signals.skewDegrees, 2),
                    signals.grade.name,
                    signals.reasons.joinToString("|").ifEmpty { "none" },
                    variant.applied.joinToString("|").ifEmpty { "none" },
                    if (variant.binarizedForRecognition == null) "no" else "yes",
                ).joinToString(",")
                timing += listOf(
                    id,
                    image.width,
                    image.height,
                    assessMs,
                    planMs,
                    applyMs,
                    binarizeMs,
                    variant.applied.joinToString("|").ifEmpty { "none" },
                ).joinToString(",")

                println(
                    "CORPUS " + id + " grade=" + signals.grade +
                        " contrast=" + number(signals.contrast) +
                        " relSharp=" + number(signals.relativeSharpness, 5) +
                        " noise=" + number(signals.noiseSigma) +
                        " spread=" + number(signals.illuminationSpread) +
                        " ink=" + number(signals.inkCoverage, 3) +
                        " skew=" + number(signals.skewDegrees, 2) +
                        " ops=" + variant.applied.joinToString("|").ifEmpty { "none" } +
                        " reasons=" + signals.reasons.joinToString("|").ifEmpty { "none" },
                )
            }

        File(output, "signals.csv").writeText(signalLines.joinToString("\n") + "\n")
        File(output, "timing.csv").writeText(timing.joinToString("\n") + "\n")
        assertTrue(File(output, "signals.csv").length() > 0)
    }

    private fun readLuma(file: File): LumaImage {
        val buffered = ImageIO.read(file)
        val rgb = buffered.getRGB(0, 0, buffered.width, buffered.height, null, 0, buffered.width)
        return LumaImage.fromArgb(buffered.width, buffered.height, rgb)
    }

    private fun write(image: LumaImage, file: File) {
        val buffered = BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_GRAY)
        buffered.raster.setSamples(0, 0, image.width, image.height, 0, image.copyPixels())
        ImageIO.write(buffered, "png", file)
    }

    private fun elapsedMs(startNanos: Long): String =
        number((System.nanoTime() - startNanos) / 1_000_000.0, 3)

    private fun number(value: Double, decimals: Int = 2): String =
        String.format(java.util.Locale.ROOT, "%.${decimals}f", value)

    private fun projectRoot(): File {
        var current: File? = File(System.getProperty("user.dir")).absoluteFile
        while (current != null) {
            if (File(current, "tools/preprocess_spike/corpus").isDirectory) return current
            current = current.parentFile
        }
        return File(System.getProperty("user.dir"))
    }
}
