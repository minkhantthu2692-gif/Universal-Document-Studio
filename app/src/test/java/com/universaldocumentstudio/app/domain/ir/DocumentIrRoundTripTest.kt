package com.universaldocumentstudio.app.domain.ir

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentIrRoundTripTest {
    private val fixture = DocumentIrTestFixtures.sampleDocument()

    @Test
    fun `sample document survives encode and decode`() {
        val encoded = DocumentIrCodec.encode(fixture)

        val decoded = DocumentIrCodec.decode(encoded)

        assertEquals(fixture, decoded)
    }

    @Test
    fun `wire format carries schema version and element discriminators`() {
        val encoded = DocumentIrCodec.encode(fixture)

        val root = Json.parseToJsonElement(encoded).jsonObject
        val schemaVersion = root["schemaVersion"]!!.jsonPrimitive.int
        val firstElement = root["sections"]!!
            .jsonArray[0]
            .jsonObject["elements"]!!
            .jsonArray[0]
            .jsonObject

        assertEquals(IR_SCHEMA_VERSION, schemaVersion)
        assertEquals("paragraph", firstElement["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `unknown fields are ignored during decode`() {
        val root = Json.parseToJsonElement(DocumentIrCodec.encode(fixture)).jsonObject
        val extended = buildJsonObject {
            root.forEach { (key, value) -> put(key, value) }
            put("futureTopLevelField", "ignored")
        }

        val decoded = DocumentIrCodec.decode(extended)

        assertEquals(fixture, decoded)
    }

    @Test
    fun `large document round trips without loss`() {
        val dense = fixture.copy(
            pages = listOf(
                Page(
                    id = "page-dense",
                    index = 0,
                    size = PageSize(595.0, 842.0),
                    elements = (0 until 2_000).map { index ->
                        DocumentElement(
                            id = "dense-$index",
                            type = ElementType.PARAGRAPH,
                            order = index,
                            text = TextPayload(plainText = "Line $index"),
                        )
                    },
                ),
            ),
        )

        val decoded = DocumentIrCodec.decode(DocumentIrCodec.encode(dense))

        assertEquals(2_000, decoded.pages.single().elements.size)
        assertEquals(dense, decoded)
    }

    @Test
    fun `null defaults are omitted from the wire format`() {
        val encoded = DocumentIrCodec.encode(fixture)

        val root = Json.parseToJsonElement(encoded).jsonObject
        val firstElement = root["sections"]!!
            .jsonArray[0]
            .jsonObject["elements"]!!
            .jsonArray[0]
            .jsonObject

        assertTrue(!firstElement.containsKey("parentId"))
    }
}
