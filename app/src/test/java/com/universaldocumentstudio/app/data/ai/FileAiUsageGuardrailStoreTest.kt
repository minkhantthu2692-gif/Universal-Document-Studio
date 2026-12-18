package com.universaldocumentstudio.app.data.ai

import com.universaldocumentstudio.app.domain.ai.AiUsageGuardrailSettings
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

class FileAiUsageGuardrailStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `missing file reads defaults and settings persist across store instances`() = runTest {
        val root = temporaryFolder.newFolder("guardrails")
        val store = FileAiUsageGuardrailStore(root, Dispatchers.IO)
        val settings = AiUsageGuardrailSettings(
            maxOutputTokens = 4_096,
            sessionRequestBudget = 5,
            dailyRequestBudget = 20,
        )

        assertEquals(AiUsageGuardrailSettings(), store.read())
        assertTrue(store.write(settings))

        assertEquals(settings, store.read())
        assertEquals(
            settings,
            FileAiUsageGuardrailStore(root, Dispatchers.IO).read(),
        )
        val guardrailFile = File(root, FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME)
        assertTrue(guardrailFile.isFile)
        assertEquals(listOf(FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME), root.list()!!.toList())
        val raw = guardrailFile.readText().lowercase()
        assertTrue(raw.contains("maxoutputtokens"))
        assertFalse(raw.contains("secret"))
        assertFalse(raw.contains("apikey"))
        assertFalse(raw.contains("document"))
        assertFalse(raw.contains("prompt"))
    }

    @Test
    fun `writing replaces stored settings and reset persists defaults`() = runTest {
        val root = temporaryFolder.newFolder("guardrails")
        val store = FileAiUsageGuardrailStore(root, Dispatchers.IO)
        val first = AiUsageGuardrailSettings(maxOutputTokens = 4_096)
        val second = AiUsageGuardrailSettings(
            maxOutputTokens = 1_024,
            sessionRequestBudget = 2,
            dailyRequestBudget = 3,
        )

        assertTrue(store.write(first))
        assertTrue(store.write(second))
        assertEquals(second, store.read())

        assertTrue(store.write(AiUsageGuardrailSettings()))
        assertEquals(AiUsageGuardrailSettings(), store.read())
        assertEquals(listOf(FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME), root.list()!!.toList())
    }

    @Test
    fun `corrupt unsupported or oversized files read as null and can be replaced by a write`() = runTest {
        val root = temporaryFolder.newFolder("guardrails")
        val store = FileAiUsageGuardrailStore(root, Dispatchers.IO)
        val guardrailFile = File(root, FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME)
        assertTrue(store.write(AiUsageGuardrailSettings(maxOutputTokens = 4_096)))

        guardrailFile.writeText("{broken")
        assertNull(store.read())

        guardrailFile.writeText(
            """{"version":99,"maxOutputTokens":2048,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
        )
        assertNull(store.read())

        guardrailFile.writeText(
            """{"version":1,"maxOutputTokens":0,"sessionRequestBudget":null,"dailyRequestBudget":null}""",
        )
        assertNull(store.read())

        guardrailFile.writeBytes(
            ByteArray((AiUsageGuardrailCodec.MAX_FILE_BYTES + 1L).toInt()) { 'a'.code.toByte() },
        )
        assertNull(store.read())

        val replacement = AiUsageGuardrailSettings(
            maxOutputTokens = 8_192,
            dailyRequestBudget = 4,
        )
        assertTrue(store.write(replacement))
        assertEquals(replacement, store.read())
        assertEquals(listOf(FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME), root.list()!!.toList())
    }

    @Test
    fun `atomic write failure preserves the previous stored settings`() = runTest {
        val root = temporaryFolder.newFolder("guardrails")
        val store = FileAiUsageGuardrailStore(root, Dispatchers.IO)
        val original = AiUsageGuardrailSettings(
            maxOutputTokens = 2_048,
            sessionRequestBudget = 4,
        )
        assertTrue(store.write(original))
        val guardrailFile = File(root, FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME)
        val rawBefore = guardrailFile.readText()

        val blockingTempPath = File(
            root,
            ".${FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME}.tmp",
        )
        assertTrue(blockingTempPath.mkdirs())

        val replacement = AiUsageGuardrailSettings(maxOutputTokens = 8_192)
        assertFalse(store.write(replacement))
        assertEquals(original, store.read())
        assertEquals(rawBefore, guardrailFile.readText())
        assertEquals(listOf(FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME), root.list()!!.toList())
    }

    @Test
    fun `unwritable root returns false without modifying state`() = runTest {
        val rootFile = temporaryFolder.newFile("guardrails-root")
        val store = FileAiUsageGuardrailStore(rootFile, Dispatchers.IO)
        val settings = AiUsageGuardrailSettings(maxOutputTokens = 4_096)

        assertFalse(store.write(settings))
        assertEquals(AiUsageGuardrailSettings(), store.read())
        assertTrue(rootFile.isFile)

        val root = temporaryFolder.newFolder("guardrails")
        val existing = FileAiUsageGuardrailStore(root, Dispatchers.IO)
        assertTrue(existing.write(settings))
        val guardrailFile = File(root, FileAiUsageGuardrailStore.GUARDRAILS_FILE_NAME)
        root.deleteRecursively()
        guardrailFile.parentFile!!.mkdirs()
        guardrailFile.mkdirs()
        assertNull(existing.read())
        assertFalse(existing.write(settings))
        assertTrue(guardrailFile.isDirectory)
    }
}
