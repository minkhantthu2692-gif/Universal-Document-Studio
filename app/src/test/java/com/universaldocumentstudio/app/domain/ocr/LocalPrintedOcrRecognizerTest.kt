package com.universaldocumentstudio.app.domain.ocr

import com.universaldocumentstudio.app.data.ocr.LocalOcrLanguagePackRepository
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalPrintedOcrRecognizerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun fixture(): Fixture {
        val root = temporaryFolder.newFolder("ocr-packs")
        val repository = LocalOcrLanguagePackRepository(
            rootDirectory = root,
            currentAppVersionCode = 10,
            clock = { 1_000L },
            ioDispatcher = Dispatchers.Unconfined,
        )
        return Fixture(root, repository)
    }

    private suspend fun install(
        fixture: Fixture,
        bytes: ByteArray = "traineddata-bytes".toByteArray(),
        versionCode: Long = 1,
        packId: String = "tesseract-eng",
        languageTag: String = "en",
        script: String = "Latn",
    ): InstalledOcrLanguagePack {
        val source = temporaryFolder.newFile("source-${UUID.randomUUID()}.traineddata")
            .apply { writeBytes(bytes) }
        val manifest = OcrLanguagePackManifest(
            packId = OcrPackId(packId),
            language = OcrLanguage(languageTag, script),
            engine = OcrEngineId("tesseract"),
            versionCode = versionCode,
            versionLabel = "v$versionCode",
            byteSize = bytes.size.toLong(),
            checksum = OcrPackChecksum.of(bytes.sha256()),
            source = OcrPackSource("https://example.invalid/eng.traineddata", "Apache-2.0"),
            minAppVersionCode = 0,
        )
        val result = fixture.repository.install(OcrPackInstallRequest(manifest, source))
        return (result as OcrPackInstallResult.Installed).pack
    }

    private fun image(fixture: Fixture, bytes: ByteArray = byteArrayOf(1, 2, 3)): File =
        temporaryFolder.newFile("image-${UUID.randomUUID()}.png").apply { writeBytes(bytes) }

    private fun page(pack: InstalledOcrLanguagePack, rawText: String = "Hello") = PrintedOcrPage(
        rawText = rawText,
        normalizedText = normalizeOcrText(rawText),
        words = listOf(OcrWord("Hello", OcrPixelRect(0, 0, 10, 10))),
        blocks = emptyList(),
        meanConfidence = OcrConfidence.percentOrUnknown(90f),
        engine = OcrEngineId("fake"),
        engineVersion = "test",
        packId = pack.manifest.packId,
        packVersionCode = pack.manifest.versionCode,
        packVersionLabel = pack.manifest.versionLabel,
        preprocessing = OcrPreprocessingVariant.NONE,
        imageWidthPx = 100,
        imageHeightPx = 50,
    )

    private fun recognizer(
        engine: PrintedOcrEngine,
        fixture: Fixture,
        limits: OcrRecognitionLimits = OcrRecognitionLimits(),
    ) = LocalPrintedOcrRecognizer(
        engine = engine,
        packs = fixture.repository,
        limits = limits,
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun `successful recognition returns the engine page and the verified payload`() = runTest {
        val fixture = fixture()
        val installed = install(fixture)
        val expected = page(installed)
        var seenPayload: File? = null
        val engine = FakeEngine(PrintedOcrResult.Success(expected)) { seenPayload = it.payloadFile }

        val result = recognizer(engine, fixture)
            .recognize(PrintedOcrRequest(image(fixture), installed.manifest.packId))

        assertEquals(PrintedOcrResult.Success(expected), result)
        assertEquals(1, engine.invocations)
        assertNotNull(seenPayload)
        assertEquals(fixture.repository.payloadFile(installed.manifest.packId), seenPayload)
    }

    @Test
    fun `companion pack is verified and passed to the engine`() = runTest {
        val fixture = fixture()
        val myanmar = install(
            fixture,
            bytes = "mya-bytes".toByteArray(),
            packId = "tesseract-mya",
            languageTag = "my",
            script = "Mymr",
        )
        val english = install(
            fixture,
            bytes = "eng-bytes".toByteArray(),
            packId = "tesseract-eng",
            languageTag = "en",
            script = "Latn",
        )
        var seenCompanions: List<OcrEngineLanguageInput> = emptyList()
        val engine = FakeEngine(PrintedOcrResult.Success(page(myanmar))) {
            seenCompanions = it.companions
        }

        val result = recognizer(engine, fixture).recognize(
            PrintedOcrRequest(
                imageFile = image(fixture),
                packId = myanmar.manifest.packId,
                companionPackIds = listOf(english.manifest.packId),
            ),
        )

        assertEquals(1, engine.invocations)
        assertTrue(result is PrintedOcrResult.Success)
        assertEquals(1, seenCompanions.size)
        assertEquals(english.manifest.packId, seenCompanions.single().pack.manifest.packId)
        assertEquals(
            fixture.repository.payloadFile(english.manifest.packId),
            seenCompanions.single().payloadFile,
        )
    }

    @Test
    fun `missing companion pack is reported without invoking the engine`() = runTest {
        val fixture = fixture()
        val myanmar = install(
            fixture,
            bytes = "mya-bytes".toByteArray(),
            packId = "tesseract-mya",
            languageTag = "my",
            script = "Mymr",
        )
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture).recognize(
            PrintedOcrRequest(
                imageFile = image(fixture),
                packId = myanmar.manifest.packId,
                companionPackIds = listOf(OcrPackId("tesseract-eng")),
            ),
        )

        assertEquals(PrintedOcrResult.PackNotInstalled(OcrPackId("tesseract-eng")), result)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `corrupted companion pack is rejected before the engine runs`() = runTest {
        val fixture = fixture()
        val myanmar = install(
            fixture,
            bytes = "mya-bytes".toByteArray(),
            packId = "tesseract-mya",
            languageTag = "my",
            script = "Mymr",
        )
        val english = install(
            fixture,
            bytes = "eng-bytes".toByteArray(),
            packId = "tesseract-eng",
            languageTag = "en",
            script = "Latn",
        )
        val payload = fixture.repository.payloadFile(english.manifest.packId)!!
        val tampered = payload.readBytes()
        tampered[0] = (tampered[0] + 1).toByte()
        payload.writeBytes(tampered)
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture).recognize(
            PrintedOcrRequest(
                imageFile = image(fixture),
                packId = myanmar.manifest.packId,
                companionPackIds = listOf(english.manifest.packId),
            ),
        )

        assertTrue(result is PrintedOcrResult.PackCorrupted)
        assertEquals(english.manifest.packId, (result as PrintedOcrResult.PackCorrupted).packId)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `primary repeated as a companion is ignored`() = runTest {
        val fixture = fixture()
        val myanmar = install(
            fixture,
            bytes = "mya-bytes".toByteArray(),
            packId = "tesseract-mya",
            languageTag = "my",
            script = "Mymr",
        )
        var seenCompanions: List<OcrEngineLanguageInput> = emptyList()
        val engine = FakeEngine(PrintedOcrResult.Success(page(myanmar))) {
            seenCompanions = it.companions
        }

        recognizer(engine, fixture).recognize(
            PrintedOcrRequest(
                imageFile = image(fixture),
                packId = myanmar.manifest.packId,
                companionPackIds = listOf(myanmar.manifest.packId, myanmar.manifest.packId),
            ),
        )

        assertEquals(1, engine.invocations)
        assertTrue(seenCompanions.isEmpty())
    }

    @Test
    fun `missing pack returns not installed without invoking the engine`() = runTest {
        val fixture = fixture()
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture)
            .recognize(PrintedOcrRequest(image(fixture), OcrPackId("missing-pack")))

        assertEquals(PrintedOcrResult.PackNotInstalled(OcrPackId("missing-pack")), result)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `corrupted pack is rejected before the engine runs`() = runTest {
        val fixture = fixture()
        val installed = install(fixture)
        val payload = fixture.repository.payloadFile(installed.manifest.packId)!!
        val tampered = payload.readBytes()
        tampered[0] = (tampered[0] + 1).toByte()
        payload.writeBytes(tampered)
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture)
            .recognize(PrintedOcrRequest(image(fixture), installed.manifest.packId))

        assertTrue(result is PrintedOcrResult.PackCorrupted)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `missing image returns a typed failure`() = runTest {
        val fixture = fixture()
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture).recognize(
            PrintedOcrRequest(File(fixture.root, "absent.png"), OcrPackId("tesseract-eng")),
        )

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_MISSING), result)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `empty image returns a typed failure`() = runTest {
        val fixture = fixture()
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture)
            .recognize(PrintedOcrRequest(image(fixture, ByteArray(0)), OcrPackId("tesseract-eng")))

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_EMPTY), result)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `oversized image is rejected by the image byte cap`() = runTest {
        val fixture = fixture()
        val engine = FakeEngine(PrintedOcrResult.Failure(PrintedOcrFailureReason.UNKNOWN))

        val result = recognizer(engine, fixture, OcrRecognitionLimits(maxImageBytes = 8))
            .recognize(PrintedOcrRequest(image(fixture, ByteArray(9)), OcrPackId("tesseract-eng")))

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.IMAGE_TOO_LARGE), result)
        assertEquals(0, engine.invocations)
    }

    @Test
    fun `engine failure is passed through unchanged`() = runTest {
        val fixture = fixture()
        val installed = install(fixture)
        val engine = FakeEngine(
            PrintedOcrResult.Failure(PrintedOcrFailureReason.ENGINE_INIT_FAILED, "no model"),
        )

        val result = recognizer(engine, fixture)
            .recognize(PrintedOcrRequest(image(fixture), installed.manifest.packId))

        assertEquals(
            PrintedOcrResult.Failure(PrintedOcrFailureReason.ENGINE_INIT_FAILED, "no model"),
            result,
        )
    }

    @Test
    fun `engine output above the character cap is rejected`() = runTest {
        val fixture = fixture()
        val installed = install(fixture)
        val engine = FakeEngine(PrintedOcrResult.Success(page(installed, rawText = "hello")))

        val result = recognizer(engine, fixture, OcrRecognitionLimits(maxOutputChars = 4))
            .recognize(PrintedOcrRequest(image(fixture), installed.manifest.packId))

        assertEquals(PrintedOcrResult.Failure(PrintedOcrFailureReason.OUTPUT_TOO_LARGE), result)
    }

    @Test
    fun `payload file is exposed only while installed`() = runTest {
        val fixture = fixture()
        val installed = install(fixture)

        assertNotNull(fixture.repository.payloadFile(installed.manifest.packId))
        assertEquals(null, fixture.repository.payloadFile(OcrPackId("absent-pack")))

        fixture.repository.remove(OcrPackRemoveRequest(installed.manifest.packId))
        assertEquals(null, fixture.repository.payloadFile(installed.manifest.packId))
    }

    @Test
    fun `cancellation propagates to the blocking engine`() = runBlocking {
        val fixture = fixture()
        val installed = install(fixture)
        val expected = page(installed)
        val started = CountDownLatch(1)
        val engine = object : PrintedOcrEngine {
            override val engineId = OcrEngineId("fake")

            override fun recognize(
                request: PrintedOcrEngineRequest,
                checkCancellation: () -> Unit,
            ): PrintedOcrResult {
                started.countDown()
                repeat(20_000) {
                    Thread.sleep(1)
                    checkCancellation()
                }
                return PrintedOcrResult.Success(expected)
            }
        }
        val subject = LocalPrintedOcrRecognizer(
            engine = engine,
            packs = fixture.repository,
            ioDispatcher = Dispatchers.Default,
        )

        val job = launch(Dispatchers.Default) {
            subject.recognize(PrintedOcrRequest(image(fixture), installed.manifest.packId))
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertFalse(job.isActive)
    }

    private class FakeEngine(
        private val result: PrintedOcrResult,
        private val onRecognize: (PrintedOcrEngineRequest) -> Unit = {},
    ) : PrintedOcrEngine {
        override val engineId = OcrEngineId("fake")

        var invocations = 0
            private set

        override fun recognize(
            request: PrintedOcrEngineRequest,
            checkCancellation: () -> Unit,
        ): PrintedOcrResult {
            invocations++
            onRecognize(request)
            return result
        }
    }

    private data class Fixture(
        val root: File,
        val repository: LocalOcrLanguagePackRepository,
    )
}

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this)
        .joinToString(separator = "") { "%02x".format(it) }
