package com.universaldocumentstudio.app.bench

import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.data.layout.AndroidBitmapLayoutImageDecoder
import com.universaldocumentstudio.app.data.layout.ProjectionLayoutAnalysisEngine
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisOutcome
import com.universaldocumentstudio.app.domain.layout.LayoutAnalysisRequest
import com.universaldocumentstudio.app.domain.layout.LocalLayoutAnalyzer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in, plain `AndroidJUnitRunner` device probe for the P2.16 extraction benchmark.
 *
 * It reads a runner request produced by `python tools/bench/bench.py device --emit-request`,
 * resolves each sample's repository-relative `file` under `-e benchCorpusRoot <dir>`, runs the
 * production layout analyzer twice per sample (cold + warm), and writes a schema-v1 result JSON
 * to `-e benchResponse <path>`. Without those arguments the test is skipped.
 *
 * It never invents regions: non-layout samples and failed analyses produce typed failures. The
 * source files are only read. It is not a Compose test, so the MIUI Compose-host limitation does
 * not block it. It compiles in `:app:assembleDebugAndroidTest`; P2.16 did not run it because no
 * device or emulator was attached, so no Android latency or memory number is claimed.
 */
@RunWith(AndroidJUnit4::class)
class BenchmarkDeviceProbeTest {
    @Test
    fun emitsSchemaV1ResultsForRequestedSamples() {
        val arguments = InstrumentationRegistry.getArguments()
        val requestPath = arguments.getString("benchRequest")
        val responsePath = arguments.getString("benchResponse")
        assumeTrue(
            "Pass -e benchRequest <json> and -e benchResponse <path> to run the device probe",
            !requestPath.isNullOrBlank() && !responsePath.isNullOrBlank(),
        )
        val corpusRoot = File(arguments.getString("benchCorpusRoot") ?: "/sdcard/Download/uds-bench")
        val request = JSONObject(File(requestPath!!).readText(Charsets.UTF_8))
        val configId = request.getString("configId")
        val samples = request.getJSONArray("samples")
        val results = JSONArray()
        val analyzer = LocalLayoutAnalyzer(
            ProjectionLayoutAnalysisEngine(AndroidBitmapLayoutImageDecoder()),
            ioDispatcher = Dispatchers.IO,
        )

        for (index in 0 until samples.length()) {
            val sample = samples.getJSONObject(index)
            val sampleId = sample.getString("id")
            val track = sample.getString("track")
            val result = JSONObject()
            result.put("sampleId", sampleId)
            result.put("configId", configId)
            result.put("text", JSONObject.NULL)
            result.put("table", JSONObject.NULL)
            result.put("math", JSONObject.NULL)
            result.put("confidence", JSONObject.NULL)
            result.put("elements", JSONObject.NULL)

            if (track != "layout") {
                result.put("regions", JSONObject.NULL)
                result.put("timing", JSONObject.NULL)
                result.put(
                    "failures",
                    JSONArray().put(
                        JSONObject()
                            .put("code", "UNSUPPORTED_BY_DEVICE_PROBE")
                            .put("message", "Device layout probe only supports the layout track."),
                    ),
                )
                results.put(result)
                continue
            }

            val file = File(corpusRoot, sample.getString("file"))
            if (!file.isFile) {
                result.put("regions", JSONObject.NULL)
                result.put("timing", JSONObject.NULL)
                result.put(
                    "failures",
                    JSONArray().put(
                        JSONObject()
                            .put("code", "IMAGE_MISSING")
                            .put("message", "Sample file not found under benchCorpusRoot."),
                    ),
                )
                results.put(result)
                continue
            }

            val firstStart = System.nanoTime()
            val first = runBounded(analyzer, file)
            val coldMs = (System.nanoTime() - firstStart) / 1_000_000.0
            val warmStart = System.nanoTime()
            val second = runBounded(analyzer, file)
            val warmMs = (System.nanoTime() - warmStart) / 1_000_000.0
            val memoryInfo = Debug.MemoryInfo()
            Debug.getMemoryInfo(memoryInfo)

            when (first) {
                is LayoutAnalysisOutcome.Success -> {
                    val regions = JSONArray()
                    for (region in first.page.regions) {
                        val bounds = region.bounds
                        regions.put(
                            JSONObject()
                                .put("id", region.id)
                                .put(
                                    "box",
                                    JSONArray()
                                        .put(bounds.left)
                                        .put(bounds.top)
                                        .put(bounds.width)
                                        .put(bounds.height),
                                )
                                .put("readingIndex", region.readingOrder)
                                .put("class", region.kind.name),
                        )
                    }
                    result.put("regions", regions)
                    result.put("timing", timing(coldMs, warmMs, memoryInfo.totalPss))
                    result.put("failures", if (second is LayoutAnalysisOutcome.Success) JSONObject.NULL else JSONArray().put(failure(second)))
                }
                is LayoutAnalysisOutcome.Failure -> {
                    result.put("regions", JSONObject.NULL)
                    result.put("timing", timing(coldMs, warmMs, memoryInfo.totalPss))
                    result.put("failures", JSONArray().put(failure(first)))
                }
                is LayoutAnalysisOutcome.Unsupported -> {
                    result.put("regions", JSONObject.NULL)
                    result.put("timing", timing(coldMs, warmMs, memoryInfo.totalPss))
                    result.put(
                        "failures",
                        JSONArray().put(
                            JSONObject()
                                .put("code", first.reason.name)
                                .put("message", first.detail ?: "Unsupported layout analysis."),
                        ),
                    )
                }
            }
            results.put(result)
        }

        val payload = JSONObject()
            .put("schemaVersion", 1)
            .put("configId", configId)
            .put("results", results)
        val responseFile = File(responsePath!!)
        responseFile.parentFile?.mkdirs()
        responseFile.writeText(payload.toString(2) + "\n", Charsets.UTF_8)
        assertTrue("device probe response must be written", responseFile.isFile && responseFile.length() > 0)
    }

    private fun runBounded(
        analyzer: LocalLayoutAnalyzer,
        file: File,
    ): LayoutAnalysisOutcome = runBlocking { analyzer.analyze(LayoutAnalysisRequest(file)) }

    private fun failure(outcome: LayoutAnalysisOutcome): JSONObject = when (outcome) {
        is LayoutAnalysisOutcome.Failure -> JSONObject()
            .put("code", outcome.reason.name)
            .put("message", outcome.detail ?: "Layout analysis failed.")
        is LayoutAnalysisOutcome.Unsupported -> JSONObject()
            .put("code", outcome.reason.name)
            .put("message", outcome.detail ?: "Layout analysis unsupported.")
        is LayoutAnalysisOutcome.Success -> JSONObject().put("code", "UNKNOWN")
    }

    private fun timing(coldMs: Double, warmMs: Double, peakPssKb: Int): JSONObject = JSONObject()
        .put("coldMs", round(coldMs))
        .put("warmMs", JSONArray().put(round(warmMs)))
        .put("peakPssKb", peakPssKb)

    private fun round(value: Double): Double = Math.round(value * 100.0) / 100.0
}
