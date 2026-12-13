package com.universaldocumentstudio.app.spike.layout

import com.universaldocumentstudio.app.spike.image.LumaImage
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Host-only bridge between the committed P0.12 corpus and the Kotlin baseline. It measures
 * region detection, column reading order, borderless/merged table structure and equation-region
 * classification, and writes `metrics.csv` to `app/build/layout-spike/`.
 *
 * This is not an Android measurement. It is skipped when `tools/` is absent (module-only checkout).
 */
class LayoutCorpusBenchmarkTest {
    @Test
    fun runCorpus() {
        val root = projectRoot()
        val corpus = File(root, "tools/layout_spike/corpus")
        assumeTrue("P0.12 corpus not found at $corpus", File(corpus, "metadata.json").isFile)

        val metadata = Json.parseToJsonElement(File(corpus, "metadata.json").readText()).jsonObject
        val output = File(root, "app/build/layout-spike").apply { mkdirs() }
        val rows = ArrayList<Row>()

        for (sample in metadata.getValue("samples").jsonArray) {
            val sampleObject = sample.jsonObject
            val id = sampleObject.str("id")
            val image = readLuma(File(corpus, sampleObject.str("image")))
            val binary = Binarizer.binarize(image)
            when (sampleObject.str("evaluation")) {
                "reading_order" -> evaluateReadingOrder(id, binary, sampleObject, rows)
                "table" -> evaluateTable(id, binary, sampleObject, rows)
                "equation" -> evaluateEquation(id, binary, sampleObject, rows)
            }
        }

        val csv = buildString {
            appendLine("sample,task,metric,value,detail")
            for (row in rows) {
                appendLine("${row.sample},${row.task},${row.metric},${row.value},${row.detail}")
            }
        }
        val metricsFile = File(output, "metrics.csv")
        metricsFile.writeText(csv)
        rows.forEach { row ->
            println("METRIC ${row.sample} ${row.task} ${row.metric}=${row.value} ${row.detail}")
        }
        assertTrue("metrics.csv should be written", metricsFile.length() > 0)

        // Guard the two clean synthetic reading-order cases so a regression is visible.
        assertEquals(1.0, metricValue(rows, "two_column", "region_f1"), 1e-9)
        assertEquals(1.0, metricValue(rows, "three_column", "region_f1"), 1e-9)
    }

    private fun evaluateReadingOrder(id: String, binary: BinaryPage, sample: JsonObject, rows: MutableList<Row>) {
        val startNanos = System.nanoTime()
        val analysis = LayoutAnalyzer.analyze(binary)
        val analyzeMs = (System.nanoTime() - startNanos) / 1_000_000.0
        val groundTruth = sample.getValue("regions").jsonArray
            .map { it.jsonObject }
            .filter { it.str("kind") == "COLUMN" }
            .sortedBy { it.int("reading_order") }

        val used = BooleanArray(analysis.regions.size)
        val matched = ArrayList<Pair<Int, Int>>()
        var iouSum = 0.0
        for (gtIndex in groundTruth.indices) {
            val gtBox = box(groundTruth[gtIndex].getValue("bbox"))
            var best = -1
            var bestIou = 0.5
            for (detectedIndex in analysis.regions.indices) {
                if (used[detectedIndex]) continue
                val iou = gtBox.iou(analysis.regions[detectedIndex].bounds)
                if (iou >= bestIou) {
                    bestIou = iou
                    best = detectedIndex
                }
            }
            if (best >= 0) {
                used[best] = true
                matched += gtIndex to best
                iouSum += bestIou
            }
        }

        val precision = if (analysis.regions.isEmpty()) 0.0 else matched.size.toDouble() / analysis.regions.size
        val recall = if (groundTruth.isEmpty()) 0.0 else matched.size.toDouble() / groundTruth.size
        val f1 = if (precision + recall == 0.0) 0.0 else 2 * precision * recall / (precision + recall)
        val meanIou = if (matched.isEmpty()) 0.0 else iouSum / matched.size

        var pairTotal = 0
        var pairCorrect = 0
        for (a in matched.indices) {
            for (b in a + 1 until matched.size) {
                pairTotal++
                val gtOrderA = matched[a].first
                val gtOrderB = matched[b].first
                val detOrderA = analysis.regions[matched[a].second].readingOrder
                val detOrderB = analysis.regions[matched[b].second].readingOrder
                if ((gtOrderA < gtOrderB) == (detOrderA < detOrderB)) pairCorrect++
            }
        }
        val orderAccuracy = if (pairTotal == 0) 1.0 else pairCorrect.toDouble() / pairTotal

        rows += Row(id, "reading_order", "detected_columns", analysis.regions.size.toDouble(), "lines=${analysis.lines.size}")
        rows += Row(id, "reading_order", "ground_truth_columns", groundTruth.size.toDouble(), "")
        rows += Row(id, "reading_order", "region_precision", round(precision), "")
        rows += Row(id, "reading_order", "region_recall", round(recall), "")
        rows += Row(id, "reading_order", "region_f1", round(f1), "")
        rows += Row(id, "reading_order", "mean_iou", round(meanIou), "")
        rows += Row(id, "reading_order", "reading_order_accuracy", round(orderAccuracy), "pairs=$pairTotal")
        rows += Row(id, "reading_order", "analyze_ms", round(analyzeMs), "host_jvm")
    }

    private fun evaluateTable(id: String, binary: BinaryPage, sample: JsonObject, rows: MutableList<Row>) {
        val table = sample.getValue("tables").jsonArray.first().jsonObject
        val region = box(table.getValue("bbox"))
        val startNanos = System.nanoTime()
        val detected = TableStructureDetector.detect(binary, region)
        val detectMs = (System.nanoTime() - startNanos) / 1_000_000.0

        val gtRows = table.int("rows")
        val gtColumns = table.int("columns")
        val gtColumnSeparators = table.getValue("column_separators").jsonArray.map { it.jsonPrimitive.double }
        val gtRowSeparators = table.getValue("row_separators").jsonArray.map { it.jsonPrimitive.double }
        val mergedCells = table.getValue("cells").jsonArray.count {
            val cell = it.jsonObject
            cell.int("row_span") > 1 || cell.int("col_span") > 1
        }

        val columnSeparatorRecall = separatorRecall(gtColumnSeparators, detected.columnSeparators)
        val rowSeparatorRecall = separatorRecall(gtRowSeparators, detected.rowSeparators)
        val mergedRecall = if (mergedCells == 0) 1.0 else 0.0

        rows += Row(id, "table", "detected_columns", detected.columns.toDouble(), "gt=$gtColumns")
        rows += Row(id, "table", "detected_rows", detected.rows.toDouble(), "gt=$gtRows")
        rows += Row(id, "table", "column_count_correct", bool(detected.columns == gtColumns), "")
        rows += Row(id, "table", "row_count_correct", bool(detected.rows == gtRows), "")
        rows += Row(id, "table", "column_separator_recall", round(columnSeparatorRecall), "gt=${gtColumnSeparators.size}")
        rows += Row(id, "table", "row_separator_recall", round(rowSeparatorRecall), "gt=${gtRowSeparators.size}")
        rows += Row(id, "table", "merged_cell_recall", round(mergedRecall), "gt_merged=$mergedCells")
        rows += Row(id, "table", "detect_ms", round(detectMs), "host_jvm")
    }

    private fun evaluateEquation(id: String, binary: BinaryPage, sample: JsonObject, rows: MutableList<Row>) {
        // Score the real equation crops, not the enclosing EQUATION region, so a union crop is not
        // double-counted as an extra sample.
        val positives = ArrayList<PixelBox>()
        for (equation in sample.getValue("equations").jsonArray) {
            positives += box(equation.jsonObject.getValue("bbox"))
        }
        val negatives = sample.getValue("regions").jsonArray
            .map { it.jsonObject }
            .filter { it.str("kind") == "COLUMN" }
            .map { box(it.getValue("bbox")) }

        var truePositive = 0
        var falseNegative = 0
        var falsePositive = 0
        var trueNegative = 0
        val startNanos = System.nanoTime()
        positives.forEachIndexed { index, crop ->
            val verdict = EquationRegionDetector.detect(binary, crop)
            println("EQ $id positive[$index] $crop -> ${verdict.isEquation} ${verdict.reasons}")
            if (verdict.isEquation) truePositive++ else falseNegative++
        }
        negatives.forEachIndexed { index, crop ->
            val verdict = EquationRegionDetector.detect(binary, crop)
            println("EQ $id negative[$index] $crop -> ${verdict.isEquation} ${verdict.reasons}")
            if (verdict.isEquation) falsePositive++ else trueNegative++
        }
        val detectMs = (System.nanoTime() - startNanos) / 1_000_000.0
        val precision = if (truePositive + falsePositive == 0) 0.0
        else truePositive.toDouble() / (truePositive + falsePositive)
        val recall = if (truePositive + falseNegative == 0) 0.0
        else truePositive.toDouble() / (truePositive + falseNegative)
        val accuracy = if (truePositive + falsePositive + trueNegative + falseNegative == 0) 0.0
        else (truePositive + trueNegative).toDouble() /
            (truePositive + falsePositive + trueNegative + falseNegative)

        rows += Row(id, "equation", "positive_crops", positives.size.toDouble(), "")
        rows += Row(id, "equation", "negative_crops", negatives.size.toDouble(), "")
        rows += Row(id, "equation", "true_positive", truePositive.toDouble(), "")
        rows += Row(id, "equation", "false_negative", falseNegative.toDouble(), "")
        rows += Row(id, "equation", "false_positive", falsePositive.toDouble(), "")
        rows += Row(id, "equation", "precision", round(precision), "")
        rows += Row(id, "equation", "recall", round(recall), "")
        rows += Row(id, "equation", "accuracy", round(accuracy), "")
        rows += Row(id, "equation", "detect_ms", round(detectMs), "host_jvm")
    }

    private fun separatorRecall(groundTruth: List<Double>, detected: List<Double>, tolerance: Double = 25.0): Double {
        if (groundTruth.isEmpty()) return 1.0
        var matched = 0
        for (gt in groundTruth) {
            if (detected.any { kotlin.math.abs(it - gt) <= tolerance }) matched++
        }
        return matched.toDouble() / groundTruth.size
    }

    private fun readLuma(file: File): LumaImage {
        val buffered: BufferedImage = ImageIO.read(file)
        val rgb = buffered.getRGB(0, 0, buffered.width, buffered.height, null, 0, buffered.width)
        return LumaImage.fromArgb(buffered.width, buffered.height, rgb)
    }

    private fun box(element: JsonElement): PixelBox {
        val values = element.jsonArray.map { it.jsonPrimitive.int }
        return PixelBox.of(values[0], values[1], values[2], values[3])
    }

    private fun metricValue(rows: List<Row>, sample: String, metric: String): Double =
        rows.last { it.sample == sample && it.metric == metric }.value

    private fun round(value: Double): Double = String.format(Locale.ROOT, "%.4f", value).toDouble()

    private fun bool(value: Boolean): Double = if (value) 1.0 else 0.0

    private fun projectRoot(): File {
        val start = System.getProperty("user.dir") ?: "."
        var current: File? = File(start).absoluteFile
        while (current != null) {
            if (File(current, "tools/layout_spike/corpus").isDirectory) return current
            current = current.parentFile
        }
        return File(start)
    }

    private fun JsonObject.str(key: String): String = getValue(key).jsonPrimitive.content
    private fun JsonObject.int(key: String): Int = getValue(key).jsonPrimitive.int

    private data class Row(
        val sample: String,
        val task: String,
        val metric: String,
        val value: Double,
        val detail: String,
    )
}
