package com.universaldocumentstudio.app.domain.normalize

import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal object NormalizationTestSupport {
    fun identity(sourceType: SourceType = SourceType.UNKNOWN) = DocumentIdentity(
        documentId = "doc-1",
        title = "Test document",
        sourceInfo = SourceInfo(sourceType = sourceType, displayName = "sample"),
        revisionInfo = RevisionInfo(
            revisionId = "rev-1",
            createdAtEpochMillis = 1_700_000_000_000L,
        ),
    )

    fun success(outcome: NormalizationOutcome): NormalizationOutcome.Success {
        assertTrue(
            "Expected success but was $outcome",
            outcome is NormalizationOutcome.Success,
        )
        val success = outcome as NormalizationOutcome.Success
        assertEquals(emptyList<Any>(), DocumentIrValidator.validate(success.document))
        return success
    }
}
