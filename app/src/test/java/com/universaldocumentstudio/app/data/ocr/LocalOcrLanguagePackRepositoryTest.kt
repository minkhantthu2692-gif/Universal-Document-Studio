package com.universaldocumentstudio.app.data.ocr

import com.universaldocumentstudio.app.domain.ocr.InstalledOcrLanguagePack
import com.universaldocumentstudio.app.domain.ocr.OcrEngineId
import com.universaldocumentstudio.app.domain.ocr.OcrLanguage
import com.universaldocumentstudio.app.domain.ocr.OcrLanguagePackManifest
import com.universaldocumentstudio.app.domain.ocr.OcrPackChecksum
import com.universaldocumentstudio.app.domain.ocr.OcrPackDependency
import com.universaldocumentstudio.app.domain.ocr.OcrPackDependencyChecker
import com.universaldocumentstudio.app.domain.ocr.OcrPackId
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackInstallResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackRejectionReason
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveRequest
import com.universaldocumentstudio.app.domain.ocr.OcrPackRemoveResult
import com.universaldocumentstudio.app.domain.ocr.OcrPackSource
import com.universaldocumentstudio.app.domain.ocr.OcrPackUpdateStatus
import com.universaldocumentstudio.app.domain.ocr.OcrPackVerification
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalOcrLanguagePackRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun fixture(
        appVersionCode: Long = 10,
        checker: OcrPackDependencyChecker = OcrPackDependencyChecker.None,
    ): Fixture {
        val root = temporaryFolder.newFolder("ocr-packs")
        val repository = LocalOcrLanguagePackRepository(
            rootDirectory = root,
            currentAppVersionCode = appVersionCode,
            dependencyChecker = checker,
            clock = { 1_000L },
            ioDispatcher = Dispatchers.Unconfined,
        )
        return Fixture(root, repository)
    }

    private fun sourceFile(bytes: ByteArray): File =
        temporaryFolder.newFile("pack-${UUID.randomUUID()}.bin")
            .apply { writeBytes(bytes) }

    private fun manifest(
        bytes: ByteArray,
        packId: String = "tesseract-mya",
        versionCode: Long = 1,
        byteSize: Long = bytes.size.toLong(),
        checksum: String = bytes.sha256(),
        minAppVersionCode: Long = 0,
    ): OcrLanguagePackManifest = OcrLanguagePackManifest(
        packId = OcrPackId(packId),
        language = OcrLanguage("my", "Mymr"),
        engine = OcrEngineId("tesseract"),
        versionCode = versionCode,
        versionLabel = "v$versionCode",
        byteSize = byteSize,
        checksum = OcrPackChecksum(checksum),
        source = OcrPackSource("https://example.invalid/mya.traineddata", "Apache-2.0"),
        minAppVersionCode = minAppVersionCode,
    )

    @Test
    fun `install verifies a compatible pack and reports it as offline available`() = runTest {
        val fixture = fixture()
        val bytes = payload(4_096)
        val manifest = manifest(bytes)

        val result = install(fixture.repository, manifest, bytes)

        assertEquals(manifest, result.manifest)
        assertEquals(listOf(result), fixture.repository.installedPacks.first())
        assertTrue(fixture.repository.isOfflineAvailable(manifest.packId))
        assertEquals(
            result,
            (fixture.repository.verify(manifest.packId) as OcrPackVerification.Verified).pack,
        )
        val stored = File(fixture.filesDir, result.fileName)
        assertTrue(stored.isFile)
        assertTrue(bytes.contentEquals(stored.readBytes()))
    }

    @Test
    fun `a checksum mismatch is rejected and leaves no pack`() = runTest {
        val fixture = fixture()
        val bytes = payload(2_048)
        val manifest = manifest(bytes, checksum = "b".repeat(64))

        val result = fixture.repository.install(OcrPackInstallRequest(manifest, sourceFile(bytes)))

        assertEquals(OcrPackRejectionReason.CHECKSUM_MISMATCH, result.rejectionReason())
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
        assertEquals(emptyList<String>(), fixture.filesDir.listNames())
        assertEquals(emptyList<String>(), fixture.stagingDir.listNames())
    }

    @Test
    fun `a size mismatch is rejected before the payload is committed`() = runTest {
        val fixture = fixture()
        val bytes = payload(2_048)
        val manifest = manifest(bytes, byteSize = bytes.size - 1L)

        val result = fixture.repository.install(OcrPackInstallRequest(manifest, sourceFile(bytes)))

        assertEquals(OcrPackRejectionReason.SIZE_MISMATCH, result.rejectionReason())
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
        assertEquals(emptyList<String>(), fixture.filesDir.listNames())
    }

    @Test
    fun `an incompatible minimum app version is rejected`() = runTest {
        val fixture = fixture(appVersionCode = 10)
        val bytes = payload(512)
        val manifest = manifest(bytes, minAppVersionCode = 11)

        val result = fixture.repository.install(OcrPackInstallRequest(manifest, sourceFile(bytes)))

        assertEquals(OcrPackRejectionReason.INCOMPATIBLE_APP_VERSION, result.rejectionReason())
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
    }

    @Test
    fun `a missing source file is rejected`() = runTest {
        val fixture = fixture()
        val bytes = payload(512)
        val manifest = manifest(bytes)
        val missing = File(temporaryFolder.root, "does-not-exist.bin")

        val result = fixture.repository.install(OcrPackInstallRequest(manifest, missing))

        assertEquals(OcrPackRejectionReason.SOURCE_MISSING, result.rejectionReason())
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
    }

    @Test
    fun `replacing a pack is atomic and removes the previous payload`() = runTest {
        val fixture = fixture()
        val firstBytes = payload(1_024, seed = 1)
        val secondBytes = payload(2_048, seed = 2)

        val first = install(fixture.repository, manifest(firstBytes, versionCode = 1), firstBytes)
        val second = install(fixture.repository, manifest(secondBytes, versionCode = 2), secondBytes)

        val installed = fixture.repository.installedPacks.first()
        assertEquals(1, installed.size)
        assertEquals(2L, installed.single().manifest.versionCode)
        assertEquals(second, installed.single())
        assertEquals(listOf(second.fileName), fixture.filesDir.listNames())
        assertFalse(File(fixture.filesDir, first.fileName).exists())
    }

    @Test
    fun `reinstalling identical bytes keeps a single payload`() = runTest {
        val fixture = fixture()
        val bytes = payload(1_024)
        val manifest = manifest(bytes)

        install(fixture.repository, manifest, bytes)
        val again = install(fixture.repository, manifest, bytes)

        assertEquals(1, fixture.repository.installedPacks.first().size)
        assertEquals(listOf(again.fileName), fixture.filesDir.listNames())
    }

    @Test
    fun `remove deletes the pack payload and persists the index`() = runTest {
        val fixture = fixture()
        val bytes = payload(1_024)
        val manifest = manifest(bytes)
        val installed = install(fixture.repository, manifest, bytes)

        val result = fixture.repository.remove(OcrPackRemoveRequest(manifest.packId))

        assertEquals(OcrPackRemoveResult.Removed(installed), result)
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
        assertEquals(emptyList<String>(), fixture.filesDir.listNames())
        assertFalse(fixture.repository.isOfflineAvailable(manifest.packId))

        val reloaded = LocalOcrLanguagePackRepository(
            rootDirectory = fixture.root,
            currentAppVersionCode = 10,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertTrue(reloaded.installedPacks.first().isEmpty())
    }

    @Test
    fun `remove is blocked by project dependencies until confirmed`() = runTest {
        val dependency = OcrPackDependency(projectId = "project-1", projectName = "Draft")
        val checker = OcrPackDependencyChecker { listOf(dependency) }
        val fixture = fixture(checker = checker)
        val bytes = payload(1_024)
        val manifest = manifest(bytes)
        val installed = install(fixture.repository, manifest, bytes)

        val blocked = fixture.repository.remove(OcrPackRemoveRequest(manifest.packId))

        assertEquals(OcrPackRemoveResult.BlockedByDependents(installed, listOf(dependency)), blocked)
        assertEquals(listOf(installed), fixture.repository.installedPacks.first())

        val confirmed = fixture.repository.remove(
            OcrPackRemoveRequest(manifest.packId, allowDependents = true),
        )

        assertEquals(OcrPackRemoveResult.Removed(installed), confirmed)
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
    }

    @Test
    fun `removing an unknown pack reports not found`() = runTest {
        val fixture = fixture()

        val result = fixture.repository.remove(OcrPackRemoveRequest(OcrPackId("missing")))

        assertEquals(OcrPackRemoveResult.NotFound(OcrPackId("missing")), result)
    }

    @Test
    fun `cancellation leaves no partial install`() = runTest {
        val fixture = fixture()
        val bytes = payload(64 * 1_024)
        val manifest = manifest(bytes)
        val jobs = mutableListOf<kotlinx.coroutines.Job>()
        jobs += launch(Dispatchers.Default) {
            fixture.repository.install(OcrPackInstallRequest(manifest, sourceFile(bytes))) {
                if (it.bytesProcessed > 0L) throw CancellationException("cancel")
            }
        }
        jobs.joinAll()

        assertTrue(jobs.single().isCancelled)
        assertTrue(fixture.repository.installedPacks.first().isEmpty())
        assertEquals(emptyList<String>(), fixture.stagingDir.listNames())
        assertEquals(emptyList<String>(), fixture.filesDir.listNames())
    }

    @Test
    fun `verify reports a tampered payload as corrupted`() = runTest {
        val fixture = fixture()
        val bytes = payload(1_024)
        val manifest = manifest(bytes)
        val installed = install(fixture.repository, manifest, bytes)

        File(fixture.filesDir, installed.fileName).writeBytes(payload(1_024, seed = 9))

        val verification = fixture.repository.verify(manifest.packId)

        assertTrue(verification is OcrPackVerification.Corrupted)
    }

    @Test
    fun `update status reflects installed versions`() = runTest {
        val fixture = fixture()
        val bytes = payload(1_024)
        val v1 = manifest(bytes, versionCode = 1)
        val v2 = manifest(bytes, versionCode = 2)

        assertEquals(OcrPackUpdateStatus.NotInstalled, fixture.repository.updateStatus(v1))
        install(fixture.repository, v1, bytes)

        assertTrue(fixture.repository.updateStatus(v1) is OcrPackUpdateStatus.UpToDate)
        assertTrue(
            fixture.repository.updateStatus(v2) is OcrPackUpdateStatus.UpdateAvailable,
        )

        install(fixture.repository, v2, bytes)

        assertTrue(
            fixture.repository.updateStatus(v1) is OcrPackUpdateStatus.InstalledNewer,
        )
    }

    @Test
    fun `a corrupt index loads as empty without deleting payloads`() = runTest {
        val fixture = fixture()
        fixture.root.mkdirs()
        File(fixture.root, "pack-index.json").writeText("{broken")

        assertTrue(fixture.repository.installedPacks.first().isEmpty())
    }

    @Test
    fun `an oversized index loads as empty`() = runTest {
        val fixture = fixture()
        fixture.root.mkdirs()
        File(fixture.root, "pack-index.json").writeBytes(
            ByteArray((LocalOcrLanguagePackRepository.MAX_INDEX_BYTES + 1L).toInt()),
        )

        assertTrue(fixture.repository.installedPacks.first().isEmpty())
    }

    private suspend fun install(
        repository: LocalOcrLanguagePackRepository,
        manifest: OcrLanguagePackManifest,
        bytes: ByteArray,
    ): InstalledOcrLanguagePack {
        val result = repository.install(
            OcrPackInstallRequest(manifest, sourceFile(bytes)),
        )
        assertTrue("Expected Installed but was $result", result is OcrPackInstallResult.Installed)
        return (result as OcrPackInstallResult.Installed).pack
    }

    private fun OcrPackInstallResult.rejectionReason(): OcrPackRejectionReason {
        assertTrue("Expected Rejected but was $this", this is OcrPackInstallResult.Rejected)
        return (this as OcrPackInstallResult.Rejected).rejection.reason
    }

    private data class Fixture(
        val root: File,
        val repository: LocalOcrLanguagePackRepository,
    ) {
        val filesDir: File get() = File(root, "files")
        val stagingDir: File get() = File(root, "staging")
    }

    private fun File.listNames(): List<String> = list()?.sorted() ?: emptyList()

    private fun payload(size: Int, seed: Int = 1): ByteArray =
        ByteArray(size) { index -> ((index * 31 + seed) and 0xFF).toByte() }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { "%02x".format(it) }
}
