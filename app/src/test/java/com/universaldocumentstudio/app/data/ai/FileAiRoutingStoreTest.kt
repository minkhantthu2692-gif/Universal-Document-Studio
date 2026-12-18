package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiModelId
import com.universaldocumentstudio.app.domain.ai.AiModelSelection
import com.universaldocumentstudio.app.domain.ai.AiProviderId
import com.universaldocumentstudio.app.domain.ai.AiRoutingConfiguration
import com.universaldocumentstudio.app.domain.ai.AiTaskKind
import com.universaldocumentstudio.app.domain.ai.ApiKeyCredentialId
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileAiRoutingStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `missing file reads as empty and configuration persists across store instances`() = runTest {
        val root = temporaryFolder.newFolder("routing")
        val store = FileAiRoutingStore(root, Dispatchers.IO)
        val configuration = AiRoutingConfiguration(
            globalDefault = selection("openai", "gpt-4o", "cred-1"),
            taskOverrides = mapOf(
                AiTaskKind.TRANSLATION to selection("anthropic", "claude-model", "cred-2"),
            ),
        )

        assertEquals(AiRoutingConfiguration(), store.read())
        assertTrue(store.write(configuration))

        assertEquals(configuration, store.read())
        assertEquals(
            configuration,
            FileAiRoutingStore(root, Dispatchers.IO).read(),
        )
        val routingFile = File(root, FileAiRoutingStore.ROUTING_FILE_NAME)
        assertTrue(routingFile.isFile)
        assertEquals(listOf(FileAiRoutingStore.ROUTING_FILE_NAME), root.list()!!.toList())
        val raw = routingFile.readText()
        assertFalse(raw.contains("secret", ignoreCase = true))
    }

    @Test
    fun `writing replaces the stored configuration`() = runTest {
        val root = temporaryFolder.newFolder("routing")
        val store = FileAiRoutingStore(root, Dispatchers.IO)
        val first = AiRoutingConfiguration(globalDefault = selection("openai", "gpt-4o", "cred-1"))
        val second = AiRoutingConfiguration(
            taskOverrides = mapOf(AiTaskKind.REWRITE to selection("openai", "gpt-4o", "cred-1")),
        )

        assertTrue(store.write(first))
        assertTrue(store.write(second))

        assertEquals(second, store.read())
        assertTrue(store.write(AiRoutingConfiguration()))
        assertEquals(AiRoutingConfiguration(), store.read())
    }

    @Test
    fun `corrupt unsupported or oversized files read as null and can be replaced by a write`() = runTest {
        val root = temporaryFolder.newFolder("routing")
        val store = FileAiRoutingStore(root, Dispatchers.IO)
        val routingFile = File(root, FileAiRoutingStore.ROUTING_FILE_NAME)
        assertTrue(store.write(AiRoutingConfiguration(globalDefault = selection("openai", "gpt-4o", "cred-1"))))

        routingFile.writeText("{broken")
        assertNull(store.read())

        routingFile.writeText("""{"version":99,"globalDefault":null,"taskOverrides":[]}""")
        assertNull(store.read())

        routingFile.writeText(
            """{"version":1,"globalDefault":{"providerId":"OpenAI","credentialId":"cred-1","modelId":"gpt-4o"},"taskOverrides":[]}""",
        )
        assertNull(store.read())

        routingFile.writeBytes(ByteArray((AiRoutingCodec.MAX_FILE_BYTES + 1L).toInt()) { 'a'.code.toByte() })
        assertNull(store.read())

        val replacement = AiRoutingConfiguration(globalDefault = selection("anthropic", "claude-model", "cred-2"))
        assertTrue(store.write(replacement))
        assertEquals(replacement, store.read())
    }

    @Test
    fun `write failure returns false without crashing or modifying the file`() = runTest {
        val rootFile = temporaryFolder.newFile("routing-root")
        val store = FileAiRoutingStore(rootFile, Dispatchers.IO)
        val configuration = AiRoutingConfiguration(globalDefault = selection("openai", "gpt-4o", "cred-1"))

        assertFalse(store.write(configuration))
        assertEquals(AiRoutingConfiguration(), store.read())
        assertTrue(rootFile.isFile)

        val root = temporaryFolder.newFolder("routing")
        val existing = FileAiRoutingStore(root, Dispatchers.IO)
        val original = AiRoutingConfiguration(globalDefault = selection("openai", "gpt-4o", "cred-1"))
        assertTrue(existing.write(original))
        val routingFile = File(root, FileAiRoutingStore.ROUTING_FILE_NAME)
        root.deleteRecursively()
        routingFile.parentFile!!.mkdirs()
        routingFile.mkdirs()
        assertNull(existing.read())
        assertFalse(existing.write(original))
        assertTrue(routingFile.isDirectory)
    }

    private fun selection(provider: String, model: String, credential: String) = AiModelSelection(
        providerId = AiProviderId(provider),
        modelId = AiModelId(model),
        credentialId = ApiKeyCredentialId(credential),
    )
}
