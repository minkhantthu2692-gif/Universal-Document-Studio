package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredential
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import com.universaldocumentstudio.app.domain.ai.ApiKeyDefaultResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyDeleteResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthStatus
import com.universaldocumentstudio.app.domain.ai.ApiKeyHealthUpdateResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRenameResult
import com.universaldocumentstudio.app.domain.ai.ApiKeyRevealResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRejectionReason
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveRequest
import com.universaldocumentstudio.app.domain.ai.ApiKeySaveResult
import com.universaldocumentstudio.app.domain.ai.ApiKeySecret
import com.universaldocumentstudio.app.domain.ai.ApiKeyVault
import com.universaldocumentstudio.app.domain.ai.ApiKeyVaultFailureReason
import java.io.File
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileApiKeyVaultTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `save stores an encrypted secret and exposes only metadata`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher) { 1_000L }

        val saved = save(vault)

        assertEquals(AiProviderId("openai"), saved.providerId)
        assertEquals("Work key", saved.userLabel)
        assertEquals(1_000L, saved.createdAtEpochMillis)
        assertEquals(1_000L, saved.updatedAtEpochMillis)
        assertEquals(listOf(saved), vault.credentials.first())
        assertEquals(1, cipher.sealCount)
        assertFalse(vault.credentials.first().toString().contains(TEST_KEY))
        assertTrue(root.allFiles().isNotEmpty())
        assertTrue(
            root.allFiles().none { file -> file.readBytes().containsBytes(TEST_KEY.toByteArray()) },
        )
        val secretFile = File(root, "secrets").listFiles()!!.single()
        assertFalse(secretFile.readBytes().contentEquals(TEST_KEY.toByteArray()))
        val index = File(root, "credentials.json").readText()
        assertFalse(index.contains("test-key"))
        assertFalse(index.contains("secret\""))
    }

    @Test
    fun `reveal returns the decrypted secret without leaking it in formatting`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault)

        val result = vault.reveal(saved.credentialId)

        assertTrue(result is ApiKeyRevealResult.Revealed)
        val revealed = result as ApiKeyRevealResult.Revealed
        assertEquals(saved, revealed.credential)
        assertEquals(TEST_KEY, revealed.secret.plainText())
        assertFalse(revealed.toString().contains(TEST_KEY))
    }

    @Test
    fun `saving with an existing id replaces the secret and keeps creation time`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        var now = 1_000L
        val vault = newVault(root, cipher) { now }
        val first = save(vault, secret = TEST_KEY, id = "cred-1")
        val firstSecretFile = File(root, "secrets").listFiles()!!.single()

        now = 2_500L
        val second = save(vault, label = "Updated", secret = ALT_KEY, id = "cred-1")

        assertEquals(first.createdAtEpochMillis, second.createdAtEpochMillis)
        assertEquals(2_500L, second.updatedAtEpochMillis)
        assertEquals("Updated", second.userLabel)
        assertEquals(listOf(second), vault.credentials.first())
        assertEquals(1, File(root, "secrets").listFiles()!!.size)
        assertFalse(firstSecretFile.exists())
        val revealed = vault.reveal(second.credentialId) as ApiKeyRevealResult.Revealed
        assertEquals(ALT_KEY, revealed.secret.plainText())

        now = 2_000L
        val third = save(vault, secret = TEST_KEY, id = "cred-1")
        assertEquals(2_500L, third.updatedAtEpochMillis)
    }

    @Test
    fun `multiple credentials for the same provider are stored independently`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())

        val first = save(vault, label = "Work", secret = TEST_KEY, id = "cred-1")
        val second = save(vault, label = "Personal", secret = ALT_KEY, id = "cred-2")

        assertEquals(listOf(first, second), vault.credentials.first())
        assertEquals(
            TEST_KEY,
            (vault.reveal(first.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText(),
        )
        assertEquals(
            ALT_KEY,
            (vault.reveal(second.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText(),
        )
        assertEquals(2, File(root, "secrets").listFiles()!!.size)
    }

    @Test
    fun `saving without an id assigns a new credential id`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())

        val first = save(vault)
        val second = save(vault)

        assertTrue(first.credentialId.value.isNotBlank())
        assertTrue(first.credentialId != second.credentialId)
        assertEquals(2, vault.credentials.first().size)
    }

    @Test
    fun `unknown credentials report not found`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val unknown = ApiKeyCredentialId("missing")

        assertEquals(ApiKeyRevealResult.NotFound(unknown), vault.reveal(unknown))
        assertEquals(ApiKeyDeleteResult.NotFound(unknown), vault.delete(unknown))
    }

    @Test
    fun `delete removes metadata and secret file and persists across restart`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault)

        val result = vault.delete(saved.credentialId)

        assertEquals(ApiKeyDeleteResult.Deleted(saved), result)
        assertTrue(vault.credentials.first().isEmpty())
        assertEquals(emptyList<String>(), File(root, "secrets").listNamesSorted())
        val reloaded = newVault(root, cipher)
        assertTrue(reloaded.credentials.first().isEmpty())
        assertEquals(ApiKeyRevealResult.NotFound(saved.credentialId), reloaded.reveal(saved.credentialId))
    }

    @Test
    fun `saved credentials survive a new vault instance`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault)

        val reloaded = newVault(root, cipher)

        assertEquals(listOf(saved), reloaded.credentials.first())
        val revealed = reloaded.reveal(saved.credentialId) as ApiKeyRevealResult.Revealed
        assertEquals(TEST_KEY, revealed.secret.plainText())
    }

    @Test
    fun `health updates persist across restart and replace previous status`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault, id = "cred-1")

        val valid = vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.VALID, 2_500L)
        assertEquals(
            ApiKeyHealthUpdateResult.Updated(
                saved.copy(
                    healthStatus = ApiKeyHealthStatus.VALID,
                    lastTestedAtEpochMillis = 2_500L,
                ),
            ),
            valid,
        )
        val limited = vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.RATE_LIMITED, 3_000L)
        assertEquals(ApiKeyHealthStatus.RATE_LIMITED, (limited as ApiKeyHealthUpdateResult.Updated).credential.healthStatus)
        assertEquals(3_000L, (limited as ApiKeyHealthUpdateResult.Updated).credential.lastTestedAtEpochMillis)

        val reloaded = newVault(root, cipher)
        assertEquals(
            saved.copy(
                healthStatus = ApiKeyHealthStatus.RATE_LIMITED,
                lastTestedAtEpochMillis = 3_000L,
            ),
            reloaded.credentials.first().single(),
        )
    }

    @Test
    fun `health unknown clearing and invalid requests do not corrupt state`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault, id = "cred-1")
        vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.INVALID, 2_000L)

        val unknown = vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.UNKNOWN, null)
        assertEquals(ApiKeyHealthStatus.UNKNOWN, (unknown as ApiKeyHealthUpdateResult.Updated).credential.healthStatus)

        val invalidTimestamp = vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.VALID, null)
        assertTrue(invalidTimestamp is ApiKeyHealthUpdateResult.InvalidRequest)
        val invalidUnknown = vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.UNKNOWN, 1_000L)
        assertTrue(invalidUnknown is ApiKeyHealthUpdateResult.InvalidRequest)
        val missing = vault.updateHealth(ApiKeyCredentialId("missing"), ApiKeyHealthStatus.VALID, 1_000L)
        assertTrue(missing is ApiKeyHealthUpdateResult.NotFound)
        assertEquals(ApiKeyHealthStatus.UNKNOWN, vault.credentials.first().single().healthStatus)
        assertNull(vault.credentials.first().single().lastTestedAtEpochMillis)
    }

    @Test
    fun `saving a credential resets stale health and keeps health separate from rename`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault, id = "cred-1")
        vault.updateHealth(saved.credentialId, ApiKeyHealthStatus.VALID, 2_000L)

        val renamed = vault.rename(saved.credentialId, "Primary")
        assertEquals(ApiKeyHealthStatus.VALID, (renamed as ApiKeyRenameResult.Renamed).credential.healthStatus)

        val updated = save(vault, label = "Primary", secret = ALT_KEY, id = "cred-1")
        assertEquals(ApiKeyHealthStatus.UNKNOWN, updated.healthStatus)
        assertNull(updated.lastTestedAtEpochMillis)
        assertEquals(ApiKeyHealthStatus.UNKNOWN, vault.credentials.first().single().healthStatus)
    }

    @Test
    fun `invalid inputs are rejected without writing anything`() = runTest {
        val root = File(temporaryFolder.root, "vault")
        val vault = newVault(root, TestSecretCipher())
        val invalidRequests = listOf(
            Triple("", TEST_KEY, ApiKeySaveRejectionReason.INVALID_LABEL),
            Triple("   ", TEST_KEY, ApiKeySaveRejectionReason.INVALID_LABEL),
            Triple("a".repeat(81), TEST_KEY, ApiKeySaveRejectionReason.INVALID_LABEL),
            Triple("bad\nlabel", TEST_KEY, ApiKeySaveRejectionReason.INVALID_LABEL),
            Triple("Work", "", ApiKeySaveRejectionReason.EMPTY_SECRET),
            Triple("Work", " ", ApiKeySaveRejectionReason.INVALID_SECRET),
            Triple("Work", "test key", ApiKeySaveRejectionReason.INVALID_SECRET),
            Triple("Work", "test-key\n", ApiKeySaveRejectionReason.INVALID_SECRET),
            Triple("Work", "test-key\r\nInjected: yes", ApiKeySaveRejectionReason.INVALID_SECRET),
            Triple("Work", "ключ-0123456789", ApiKeySaveRejectionReason.INVALID_SECRET),
            Triple("Work", "a".repeat(4_097), ApiKeySaveRejectionReason.SECRET_TOO_LONG),
        )

        invalidRequests.forEach { (label, secret, expectedReason) ->
            val result = vault.save(
                ApiKeySaveRequest(AiProviderId("openai"), label, ApiKeySecret.of(secret)),
            )

            assertTrue("Expected rejection for label='$label'", result is ApiKeySaveResult.Rejected)
            assertEquals(
                expectedReason,
                (result as ApiKeySaveResult.Rejected).rejection.reason,
            )
            if (secret.trim().length > 1) assertFalse(result.rejection.message.contains(secret))
        }

        assertTrue(vault.credentials.first().isEmpty())
        assertFalse(root.exists())
    }

    @Test
    fun `cipher failure on save is reported and writes nothing`() = runTest {
        val root = File(temporaryFolder.root, "vault")
        val cipher = TestSecretCipher(failSeal = true)
        val vault = newVault(root, cipher)

        val result = vault.save(
            ApiKeySaveRequest(AiProviderId("openai"), "Work", ApiKeySecret.of(TEST_KEY)),
        )

        assertTrue(result is ApiKeySaveResult.Rejected)
        assertEquals(
            ApiKeySaveRejectionReason.CRYPTO_UNAVAILABLE,
            (result as ApiKeySaveResult.Rejected).rejection.reason,
        )
        assertTrue(vault.credentials.first().isEmpty())
        assertFalse(File(root, "credentials.json").exists())
    }

    @Test
    fun `a tampered secret blob fails closed and leaves metadata intact`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault)
        val secretFile = File(root, "secrets").listFiles()!!.single()
        val bytes = secretFile.readBytes()
        bytes[bytes.lastIndex] = ((bytes.last().toInt() and 0xFF) xor 0x01).toByte()
        secretFile.writeBytes(bytes)

        val result = vault.reveal(saved.credentialId)

        assertTrue(result is ApiKeyRevealResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.CORRUPTED_SECRET, (result as ApiKeyRevealResult.Failed).reason)
        assertEquals(listOf(saved), vault.credentials.first())
    }

    @Test
    fun `a missing secret blob fails closed`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault)
        File(root, "secrets").listFiles()!!.single().delete()

        val result = vault.reveal(saved.credentialId)

        assertTrue(result is ApiKeyRevealResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.CORRUPTED_SECRET, (result as ApiKeyRevealResult.Failed).reason)
    }

    @Test
    fun `an unavailable cipher is reported on reveal`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault)
        cipher.unavailable = true

        val result = vault.reveal(saved.credentialId)

        assertTrue(result is ApiKeyRevealResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.CRYPTO_UNAVAILABLE, (result as ApiKeyRevealResult.Failed).reason)
    }

    @Test
    fun `a corrupt index fails closed without modifying stored files`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault)
        val secretFile = File(root, "secrets").listFiles()!!.single()
        val index = File(root, "credentials.json").apply { writeText("{broken") }
        val reloaded = newVault(root, cipher)

        assertTrue(reloaded.credentials.first().isEmpty())
        val saveResult = reloaded.save(
            ApiKeySaveRequest(AiProviderId("openai"), "Work", ApiKeySecret.of(ALT_KEY)),
        )
        assertTrue(saveResult is ApiKeySaveResult.Rejected)
        assertEquals(
            ApiKeySaveRejectionReason.STORAGE_FAILURE,
            (saveResult as ApiKeySaveResult.Rejected).rejection.reason,
        )
        val revealResult = reloaded.reveal(saved.credentialId)
        assertEquals(
            ApiKeyVaultFailureReason.STORAGE_FAILURE,
            (revealResult as ApiKeyRevealResult.Failed).reason,
        )
        val deleteResult = reloaded.delete(saved.credentialId)
        assertEquals(
            ApiKeyVaultFailureReason.STORAGE_FAILURE,
            (deleteResult as ApiKeyDeleteResult.Failed).reason,
        )

        assertEquals("{broken", index.readText())
        assertTrue(secretFile.isFile)
        assertEquals(listOf(secretFile.name), File(root, "secrets").listNamesSorted())
        assertEquals(listOf("credentials.json", "secrets"), root.listNamesSorted())
    }

    @Test
    fun `an unsupported index version fails closed`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        root.mkdirs()
        val index = File(root, "credentials.json").apply {
            writeText("""{"version":99,"credentials":[]}""")
        }
        val vault = newVault(root, TestSecretCipher())

        assertTrue(vault.credentials.first().isEmpty())
        val result = vault.save(
            ApiKeySaveRequest(AiProviderId("openai"), "Work", ApiKeySecret.of(TEST_KEY)),
        )

        assertTrue(result is ApiKeySaveResult.Rejected)
        assertEquals(
            ApiKeySaveRejectionReason.STORAGE_FAILURE,
            (result as ApiKeySaveResult.Rejected).rejection.reason,
        )
        assertEquals("""{"version":99,"credentials":[]}""", index.readText())
    }

    @Test
    fun `orphaned blobs and temporary files are cleaned on load`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault)
        val secretsDirectory = File(root, "secrets")
        val referenced = secretsDirectory.listFiles()!!.single { it.name.endsWith(".enc") }
        val orphan = File(secretsDirectory, "orphan.enc").apply { writeText("junk") }
        val secretTemp = File(secretsDirectory, ".leftover.enc.tmp").apply { writeText("tmp") }
        val indexTemp = File(root, ".credentials.json.tmp").apply { writeText("tmp") }

        val reloaded = newVault(root, cipher)

        assertEquals(listOf(saved), reloaded.credentials.first())
        assertFalse(orphan.exists())
        assertFalse(secretTemp.exists())
        assertFalse(indexTemp.exists())
        assertTrue(referenced.isFile)
        assertEquals(
            TEST_KEY,
            (reloaded.reveal(saved.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText(),
        )
    }

    @Test
    fun `credential limit blocks new records but still allows updates`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher(), maxCredentials = 1)
        val first = save(vault, id = "cred-1")

        val rejected = vault.save(
            ApiKeySaveRequest(AiProviderId("openai"), "Second", ApiKeySecret.of(ALT_KEY)),
        )

        assertTrue(rejected is ApiKeySaveResult.Rejected)
        assertEquals(
            ApiKeySaveRejectionReason.CREDENTIAL_LIMIT_REACHED,
            (rejected as ApiKeySaveResult.Rejected).rejection.reason,
        )
        assertEquals(listOf(first), vault.credentials.first())

        val updated = save(vault, secret = ALT_KEY, id = "cred-1")
        assertEquals(ALT_KEY, (vault.reveal(updated.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText())
    }

    @Test
    fun `a negative clock is rejected without writing`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher()) { -1L }

        val result = vault.save(
            ApiKeySaveRequest(AiProviderId("openai"), "Work", ApiKeySecret.of(TEST_KEY)),
        )

        assertTrue(result is ApiKeySaveResult.Rejected)
        assertEquals(
            ApiKeySaveRejectionReason.STORAGE_FAILURE,
            (result as ApiKeySaveResult.Rejected).rejection.reason,
        )
    }

    @Test
    fun `selecting a default sets one default per provider and clears the previous one`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val openaiWork = save(vault, label = "Work", secret = TEST_KEY, id = "cred-1")
        val openaiPersonal = save(vault, label = "Personal", secret = ALT_KEY, id = "cred-2")
        val anthropic = save(vault, provider = "anthropic", label = "Claude", secret = TEST_KEY, id = "cred-3")

        val firstSelection = vault.selectDefault(anthropic.credentialId)
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("anthropic"), anthropic.copy(selectedAsDefault = true)),
            firstSelection,
        )
        val secondSelection = vault.selectDefault(openaiWork.credentialId)
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), openaiWork.copy(selectedAsDefault = true)),
            secondSelection,
        )
        val switched = vault.selectDefault(openaiPersonal.credentialId)
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), openaiPersonal.copy(selectedAsDefault = true)),
            switched,
        )

        val credentials = vault.credentials.first()
        assertEquals(
            listOf(
                openaiWork,
                openaiPersonal.copy(selectedAsDefault = true),
                anthropic.copy(selectedAsDefault = true),
            ),
            credentials,
        )
        assertEquals(3, cipher.sealCount)
        assertEquals(3, File(root, "secrets").listFiles()!!.size)
        val reloaded = newVault(root, cipher)
        assertEquals(credentials, reloaded.credentials.first())
        assertEquals(
            ALT_KEY,
            (reloaded.reveal(openaiPersonal.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText(),
        )
    }

    @Test
    fun `selecting the current default or clearing an absent default is a no-op`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val openai = save(vault, id = "cred-1")
        val index = File(root, "credentials.json")

        val selected = vault.selectDefault(openai.credentialId)
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), openai.copy(selectedAsDefault = true)),
            selected,
        )
        val selectedIndex = index.readText()
        assertEquals(selected, vault.selectDefault(openai.credentialId))
        assertEquals(selectedIndex, index.readText())

        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), null),
            vault.clearDefault(AiProviderId("openai")),
        )
        val clearedIndex = index.readText()
        assertFalse(clearedIndex.contains("\"selectedAsDefault\":true"))
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), null),
            vault.clearDefault(AiProviderId("openai")),
        )
        assertEquals(clearedIndex, index.readText())
        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("anthropic"), null),
            vault.clearDefault(AiProviderId("anthropic")),
        )
        assertEquals(clearedIndex, index.readText())
        assertEquals(
            ApiKeyDefaultResult.NotFound(ApiKeyCredentialId("missing")),
            vault.selectDefault(ApiKeyCredentialId("missing")),
        )
        assertEquals(listOf(openai), vault.credentials.first())
    }

    @Test
    fun `clearing a provider default keeps credentials and other providers defaults`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val openai = save(vault, id = "cred-1")
        val anthropic = save(vault, provider = "anthropic", id = "cred-2")
        vault.selectDefault(openai.credentialId)
        vault.selectDefault(anthropic.credentialId)

        val result = vault.clearDefault(AiProviderId("openai"))

        assertEquals(ApiKeyDefaultResult.Updated(AiProviderId("openai"), null), result)
        assertEquals(
            listOf(openai, anthropic.copy(selectedAsDefault = true)),
            vault.credentials.first(),
        )
    }

    @Test
    fun `renaming updates the label and timestamp without touching the secret or default flag`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        var now = 1_000L
        val vault = newVault(root, cipher) { now }
        val saved = save(vault, label = "Work", secret = TEST_KEY, id = "cred-1")
        vault.selectDefault(saved.credentialId)
        val blob = File(root, "secrets").listFiles()!!.single()
        val blobBytes = blob.readBytes()

        now = 2_500L
        val renamed = vault.rename(saved.credentialId, "  Primary  ")
        val expected = saved.copy(
            userLabel = "Primary",
            updatedAtEpochMillis = 2_500L,
            selectedAsDefault = true,
        )
        assertEquals(ApiKeyRenameResult.Renamed(expected), renamed)
        assertEquals(listOf(expected), vault.credentials.first())
        assertEquals(1, cipher.sealCount)
        assertTrue(blob.readBytes().contentEquals(blobBytes))
        assertEquals(
            TEST_KEY,
            (vault.reveal(saved.credentialId) as ApiKeyRevealResult.Revealed).secret.plainText(),
        )

        now = 2_000L
        val backwards = vault.rename(saved.credentialId, "Backup")
        assertEquals(ApiKeyRenameResult.Renamed(expected.copy(userLabel = "Backup")), backwards)
        val noOp = vault.rename(saved.credentialId, " Backup ")
        assertEquals(ApiKeyRenameResult.Renamed(expected.copy(userLabel = "Backup")), noOp)
        assertEquals(
            listOf("Backup"),
            newVault(root, cipher) { now }.credentials.first().map { it.userLabel },
        )
    }

    @Test
    fun `rename rejects invalid labels and reports unknown ids without writing`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val saved = save(vault, id = "cred-1")
        val index = File(root, "credentials.json")
        val originalIndex = index.readText()

        listOf("", "   ", "a".repeat(81), "bad\nlabel").forEach { label ->
            val result = vault.rename(saved.credentialId, label)
            assertTrue("Expected invalid label for '$label'", result is ApiKeyRenameResult.InvalidLabel)
        }
        assertEquals(
            ApiKeyRenameResult.NotFound(ApiKeyCredentialId("missing")),
            vault.rename(ApiKeyCredentialId("missing"), "Other"),
        )
        assertEquals(originalIndex, index.readText())
        assertEquals(listOf(saved), vault.credentials.first())
    }

    @Test
    fun `rename with a negative clock fails without changing the label`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        var now = 1_000L
        val vault = newVault(root, TestSecretCipher()) { now }
        val saved = save(vault, id = "cred-1")

        now = -1L
        val result = vault.rename(saved.credentialId, "Other")

        assertTrue(result is ApiKeyRenameResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.STORAGE_FAILURE, (result as ApiKeyRenameResult.Failed).reason)
        assertEquals(listOf(saved), vault.credentials.first())
    }

    @Test
    fun `updating a credential keeps its default flag only while it stays with the same provider`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val work = save(vault, label = "Work", secret = TEST_KEY, id = "cred-1")
        save(vault, label = "Personal", secret = ALT_KEY, id = "cred-2")
        vault.selectDefault(work.credentialId)

        val updated = save(vault, label = "Updated", secret = ALT_KEY, id = "cred-1")
        assertTrue(updated.selectedAsDefault)
        assertEquals(work.createdAtEpochMillis, updated.createdAtEpochMillis)

        val moved = save(vault, provider = "anthropic", label = "Moved", secret = TEST_KEY, id = "cred-1")
        assertFalse(moved.selectedAsDefault)
        assertEquals(AiProviderId("anthropic"), moved.providerId)
        val fresh = save(vault, provider = "openai", label = "Fresh", secret = TEST_KEY, id = "cred-3")
        assertFalse(fresh.selectedAsDefault)
        assertTrue(vault.credentials.first().none { it.selectedAsDefault })

        vault.selectDefault(fresh.credentialId)
        assertEquals(1, vault.credentials.first().count { it.selectedAsDefault })
    }

    @Test
    fun `deleting the default credential leaves no default and promotes nothing`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val first = save(vault, label = "Work", id = "cred-1")
        val second = save(vault, label = "Personal", id = "cred-2")
        vault.selectDefault(first.credentialId)

        val result = vault.delete(first.credentialId)

        assertEquals(ApiKeyDeleteResult.Deleted(first.copy(selectedAsDefault = true)), result)
        assertEquals(listOf(second), vault.credentials.first())
        assertTrue(vault.credentials.first().none { it.selectedAsDefault })
    }

    @Test
    fun `a corrupt index fails closed for default selection and rename`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)
        val saved = save(vault, id = "cred-1")
        val secretFile = File(root, "secrets").listFiles()!!.single()
        val index = File(root, "credentials.json").apply { writeText("{broken") }
        val reloaded = newVault(root, cipher)

        val select = reloaded.selectDefault(saved.credentialId)
        assertTrue(select is ApiKeyDefaultResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.STORAGE_FAILURE, (select as ApiKeyDefaultResult.Failed).reason)
        val clear = reloaded.clearDefault(AiProviderId("openai"))
        assertTrue(clear is ApiKeyDefaultResult.Failed)
        val rename = reloaded.rename(saved.credentialId, "Other")
        assertTrue(rename is ApiKeyRenameResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.STORAGE_FAILURE, (rename as ApiKeyRenameResult.Failed).reason)

        assertEquals("{broken", index.readText())
        assertTrue(secretFile.isFile)
    }

    @Test
    fun `default selection and rename write failures keep the previous state`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val vault = newVault(root, TestSecretCipher())
        val first = save(vault, label = "Work", id = "cred-1")
        save(vault, label = "Personal", id = "cred-2")
        root.deleteRecursively()
        root.writeText("blocked")
        assertTrue(root.isFile)

        val select = vault.selectDefault(first.credentialId)
        assertTrue(select is ApiKeyDefaultResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.STORAGE_FAILURE, (select as ApiKeyDefaultResult.Failed).reason)
        val rename = vault.rename(first.credentialId, "Other")
        assertTrue(rename is ApiKeyRenameResult.Failed)
        assertEquals(ApiKeyVaultFailureReason.STORAGE_FAILURE, (rename as ApiKeyRenameResult.Failed).reason)

        assertEquals(listOf("Work", "Personal"), vault.credentials.first().map { it.userLabel })
        assertTrue(vault.credentials.first().none { it.selectedAsDefault })
        assertEquals("blocked", root.readText())
    }

    @Test
    fun `a version 1 index loads without defaults and is written as version 2 on the next change`() = runTest {
        val root = temporaryFolder.newFolder("vault")
        val index = File(root, "credentials.json").apply {
            writeText(
                """{"version":1,"credentials":[{"credentialId":"cred-1","providerId":"openai","userLabel":"Work","secretFileName":"550e8400-e29b-41d4-a716-446655440000.enc","createdAtEpochMillis":1000,"updatedAtEpochMillis":1000}]}""",
            )
        }
        val cipher = TestSecretCipher()
        val vault = newVault(root, cipher)

        val loaded = vault.credentials.first().single()
        assertFalse(loaded.selectedAsDefault)

        val selected = vault.selectDefault(loaded.credentialId)

        assertEquals(
            ApiKeyDefaultResult.Updated(AiProviderId("openai"), loaded.copy(selectedAsDefault = true)),
            selected,
        )
        val upgraded = index.readText()
        assertTrue(upgraded.contains("\"version\":${ApiKeyVaultCodec.CURRENT_VERSION}"))
        assertTrue(upgraded.contains("\"selectedAsDefault\":true"))
        assertEquals(
            listOf(loaded.copy(selectedAsDefault = true)),
            newVault(root, cipher).credentials.first(),
        )
    }

    private fun newVault(
        root: File,
        cipher: SecretCipher,
        maxCredentials: Int = FileApiKeyVault.DEFAULT_MAX_CREDENTIALS,
        clock: () -> Long = { 1_000L },
    ): FileApiKeyVault = FileApiKeyVault(
        rootDirectory = root,
        cipher = cipher,
        clock = clock,
        ioDispatcher = Dispatchers.Unconfined,
        maxCredentials = maxCredentials,
    )

    private suspend fun save(
        vault: ApiKeyVault,
        provider: String = "openai",
        label: String = "Work key",
        secret: String = TEST_KEY,
        id: String? = null,
    ): ApiKeyCredential {
        val result = vault.save(
            ApiKeySaveRequest(
                providerId = AiProviderId(provider),
                userLabel = label,
                secret = ApiKeySecret.of(secret),
                credentialId = id?.let { ApiKeyCredentialId(it) },
            ),
        )
        assertTrue("Expected Saved but was $result", result is ApiKeySaveResult.Saved)
        return (result as ApiKeySaveResult.Saved).credential
    }

    private fun ApiKeySecret.plainText(): String {
        val bytes = copyUtf8Bytes()
        return try {
            String(bytes, Charsets.UTF_8)
        } finally {
            bytes.fill(0)
        }
    }

    private fun File.listNamesSorted(): List<String> = list()?.sorted() ?: emptyList()

    private fun File.allFiles(): List<File> = walkTopDown().filter { it.isFile }.toList()

    private fun ByteArray.containsBytes(needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        if (needle.size > size) return false
        for (start in 0..size - needle.size) {
            var matches = true
            for (offset in needle.indices) {
                if (this[start + offset] != needle[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) return true
        }
        return false
    }

    /**
     * Host-JVM AES-GCM cipher with a fixed test-only key. It gives the vault realistic
     * authentication behaviour without Android Keystore; real Keystore behavior is covered by the
     * instrumented test.
     */
    private class TestSecretCipher(
        var unavailable: Boolean = false,
        var failSeal: Boolean = false,
    ) : SecretCipher {
        var sealCount: Int = 0
            private set

        override fun seal(plaintext: ByteArray): ByteArray {
            if (unavailable || failSeal) {
                throw SecretCipherException(SecretCipherFailureReason.UNAVAILABLE, "unavailable")
            }
            sealCount++
            val iv = ByteArray(IV_BYTES).also { RANDOM.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, KEY, GCMParameterSpec(TAG_BITS, iv))
            }
            return iv + cipher.doFinal(plaintext)
        }

        override fun open(sealed: ByteArray): ByteArray {
            if (unavailable) {
                throw SecretCipherException(SecretCipherFailureReason.UNAVAILABLE, "unavailable")
            }
            if (sealed.size < IV_BYTES + MIN_CIPHERTEXT_BYTES) {
                throw SecretCipherException(SecretCipherFailureReason.INVALID_FORMAT, "invalid format")
            }
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        KEY,
                        GCMParameterSpec(TAG_BITS, sealed.copyOfRange(0, IV_BYTES)),
                    )
                }
                cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
            } catch (error: AEADBadTagException) {
                throw SecretCipherException(
                    SecretCipherFailureReason.DECRYPTION_FAILED,
                    "authentication failed",
                    error,
                )
            }
        }

        private companion object {
            private const val IV_BYTES = 12
            private const val TAG_BITS = 128
            private const val MIN_CIPHERTEXT_BYTES = 16
            private val KEY = SecretKeySpec(ByteArray(32) { index -> (index * 7 + 3).toByte() }, "AES")
            private val RANDOM = SecureRandom()
        }
    }

    private companion object {
        private const val TEST_KEY = "test-key-0123456789abcdef"
        private const val ALT_KEY = "alt-key-9876543210fedcba"
    }
}
