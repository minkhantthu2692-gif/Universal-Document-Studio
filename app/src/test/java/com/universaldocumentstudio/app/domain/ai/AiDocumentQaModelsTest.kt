package com.universaldocumentstudio.app.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiDocumentQaModelsTest {

    @Test
    fun `excerpt ids and excerpts validate bounds and keep text verbatim`() {
        assertEquals("e1", AiDocumentExcerptId("e1").value)
        assertEquals("sec_2.a-b", AiDocumentExcerptId("sec_2.a-b").value)
        assertEquals(
            "a".repeat(AiDocumentExcerptId.MAX_LENGTH),
            AiDocumentExcerptId("a".repeat(AiDocumentExcerptId.MAX_LENGTH)).value,
        )
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId("") }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId(" e1") }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId(".e1") }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId("e 1") }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId("e1\n") }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentExcerptId("မြန်မာ") }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentExcerptId("a".repeat(AiDocumentExcerptId.MAX_LENGTH + 1))
        }

        val text = "  Line one\nLine two  "
        val excerpt = AiDocumentExcerpt(
            excerptId = AiDocumentExcerptId("e1"),
            text = text,
            pageNumber = 2,
        )
        assertEquals(text, excerpt.text)
        assertEquals(2, excerpt.pageNumber)
        val maxText = "a".repeat(AiDocumentExcerpt.MAX_EXCERPT_TEXT_CHARS)
        assertEquals(
            maxText.length,
            AiDocumentExcerpt(AiDocumentExcerptId("e2"), maxText).text.length,
        )
        assertEquals(
            AiDocumentExcerpt.MAX_PAGE_NUMBER,
            AiDocumentExcerpt(AiDocumentExcerptId("e3"), "x", AiDocumentExcerpt.MAX_PAGE_NUMBER)
                .pageNumber,
        )
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentExcerpt(AiDocumentExcerptId("e1"), " \n\t")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentExcerpt(AiDocumentExcerptId("e1"), maxText + "a")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentExcerpt(AiDocumentExcerptId("e1"), "x", pageNumber = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentExcerpt(
                AiDocumentExcerptId("e1"),
                "x",
                pageNumber = AiDocumentExcerpt.MAX_PAGE_NUMBER + 1,
            )
        }
    }

    @Test
    fun `request validates question excerpts uniqueness total size and page numbers`() {
        val question = "  What is the total?\n"
        val excerpts = listOf(
            AiDocumentExcerpt(AiDocumentExcerptId("e1"), "Total: 42", pageNumber = 2),
            AiDocumentExcerpt(AiDocumentExcerptId("e2"), "No page"),
            AiDocumentExcerpt(AiDocumentExcerptId("e3"), "Cover", pageNumber = 0),
            AiDocumentExcerpt(AiDocumentExcerptId("e4"), "Again page 2", pageNumber = 2),
        )
        val request = AiDocumentQaRequest(question, excerpts)
        assertEquals(question, request.question)
        assertEquals(excerpts, request.excerpts)
        assertEquals(listOf(0, 2), request.pageNumbers)
        assertEquals(excerpts.sumOf { it.text.length }, request.totalExcerptCharacters)

        val maxQuestion = "q".repeat(AiDocumentQaRequest.MAX_QUESTION_CHARS)
        assertEquals(
            maxQuestion.length,
            AiDocumentQaRequest(maxQuestion, listOf(excerpts.first())).question.length,
        )
        val fiftyExcerpts = (0 until AiDocumentQaRequest.MAX_EXCERPTS).map {
            AiDocumentExcerpt(AiDocumentExcerptId("e$it"), "x")
        }
        assertEquals(50, AiDocumentQaRequest("Q", fiftyExcerpts).excerpts.size)
        val maxTotal = (0 until 4).map {
            AiDocumentExcerpt(
                AiDocumentExcerptId("m$it"),
                "a".repeat(AiDocumentExcerpt.MAX_EXCERPT_TEXT_CHARS),
            )
        }
        assertEquals(
            AiDocumentQaRequest.MAX_TOTAL_EXCERPT_CHARS,
            AiDocumentQaRequest("Q", maxTotal).totalExcerptCharacters,
        )

        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaRequest(" \n", listOf(excerpts.first()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaRequest(maxQuestion + "q", listOf(excerpts.first()))
        }
        assertThrows(IllegalArgumentException::class.java) { AiDocumentQaRequest("Q", emptyList()) }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaRequest(
                "Q",
                (0..AiDocumentQaRequest.MAX_EXCERPTS).map {
                    AiDocumentExcerpt(AiDocumentExcerptId("e$it"), "x")
                },
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaRequest("Q", listOf(excerpts.first(), excerpts.first()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaRequest(
                "Q",
                (0 until 5).map {
                    AiDocumentExcerpt(
                        AiDocumentExcerptId("m$it"),
                        "a".repeat(AiDocumentExcerpt.MAX_EXCERPT_TEXT_CHARS),
                    )
                },
            )
        }
    }

    @Test
    fun `request excerpt and citation toString never expose document content`() {
        val sensitive = "CONFIDENTIAL-QA-QUESTION-42"
        val excerptText = "CONFIDENTIAL-EXCERPT-TEXT-99"
        val excerpt = AiDocumentExcerpt(
            AiDocumentExcerptId("e1"),
            excerptText,
            pageNumber = 3,
        )
        val request = AiDocumentQaRequest("$sensitive?", listOf(excerpt))
        val requestRendered = request.toString()
        assertFalse(requestRendered.contains(sensitive))
        assertFalse(requestRendered.contains(excerptText))
        assertTrue(requestRendered.contains("questionCharacters="))
        assertTrue(requestRendered.contains("pageNumbers=[3]"))

        val excerptRendered = excerpt.toString()
        assertFalse(excerptRendered.contains(excerptText))
        assertTrue(excerptRendered.contains("textCharacters="))

        val citation = AiDocumentQaCitation(AiDocumentExcerptId("e1"), pageNumber = 3)
        assertEquals("e1", citation.excerptId.value)
        assertEquals(3, citation.pageNumber)
        assertFalse(citation.toString().contains(excerptText))
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaCitation(AiDocumentExcerptId("e1"), pageNumber = -1)
        }
    }

    @Test
    fun `completed result hides answer and rejects empty or oversized answers`() {
        val answer = "CONFIDENTIAL-QA-ANSWER-12345"
        val completed = AiDocumentQaResult.Completed(
            preview = dummyPreview(),
            answer = answer,
            citations = listOf(AiDocumentQaCitation(AiDocumentExcerptId("e1"), pageNumber = 0)),
            respondedProviderId = AiProviderId("openai"),
            respondedModelId = AiModelId("gpt-4o"),
            finishReason = AiFinishReason.STOP,
            usage = AiTokenUsage.Unknown,
            updatedCounters = AiRequestUsageCounters(),
        )
        assertTrue(completed.routeMatched)
        assertFalse(completed.toString().contains(answer))
        assertTrue(completed.toString().contains("answerCharacters=${answer.length}"))
        assertFalse(completed.toString().contains("e1"))

        assertThrows(IllegalArgumentException::class.java) {
            completed.copy(answer = " \n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            completed.copy(answer = "a".repeat(AiDocumentQaResult.MAX_ANSWER_CHARS + 1))
        }
        assertEquals(
            AiDocumentQaResult.MAX_ANSWER_CHARS,
            completed.copy(answer = "a".repeat(AiDocumentQaResult.MAX_ANSWER_CHARS)).answer.length,
        )
    }

    @Test
    fun `result invariants reject invalid failure payloads`() {
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaResult.Failed(AiDocumentQaFailureReason.PREVIEW_FAILURE, " ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaPreviewResult.Failed(AiDocumentQaFailureReason.ROUTING_FAILURE, "bad\nmessage")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaResult.InvalidResponse(
                preview = dummyPreview(),
                reason = AiDocumentQaResponseFailureReason.MALFORMED_JSON,
                message = "",
                updatedCounters = AiRequestUsageCounters(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiDocumentQaResult.Unsupported(
                preview = dummyPreview(),
                missingCapabilities = emptySet(),
                updatedCounters = AiRequestUsageCounters(),
            )
        }
    }

    private fun dummyPreview(): AiRequestPreview {
        val preview = AiRequestPreviewBuilder.build(
            AiRequestPreviewRequest(
                taskKind = AiTaskKind.DOCUMENT_QA,
                providerId = AiProviderId("openai"),
                modelId = AiModelId("gpt-4o"),
                credentialId = ApiKeyCredentialId("cred-1"),
                credentialLabel = "Work",
                scopes = listOf(
                    AiContentScope(
                        kind = AiContentScopeKind.EXCERPTS,
                        itemCount = 1,
                        textCharacters = 10,
                    ),
                ),
            ),
            AiUsageGuardrailSettings(),
        )
        return (preview as AiRequestPreviewResult.Built).preview
    }
}
