package com.universaldocumentstudio.app.domain.ai

/**
 * Pure validation rules shared by the vault contract and implementations.
 *
 * Labels are trimmed and bounded to a short printable string. Secrets must be printable ASCII
 * without spaces or control characters because they are sent in HTTP authorization headers; this
 * rejects newlines, tabs and accidental surrounding whitespace instead of silently changing the key.
 */
internal object ApiKeyValidation {
    const val MAX_SECRET_BYTES: Int = 4_096
    const val MAX_LABEL_LENGTH: Int = 80

    /** Returns the trimmed label, or `null` when it is blank, oversized or contains control characters. */
    fun normalizeLabel(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_LABEL_LENGTH) return null
        if (trimmed.any { it.isISOControl() }) return null
        return trimmed
    }

    /** Returns the rejection reason for [secret], or `null` when it is acceptable. */
    fun secretProblem(secret: ApiKeySecret): ApiKeySaveRejectionReason? {
        val chars = secret.copyChars()
        try {
            if (chars.isEmpty()) return ApiKeySaveRejectionReason.EMPTY_SECRET
            if (chars.size > MAX_SECRET_BYTES) return ApiKeySaveRejectionReason.SECRET_TOO_LONG
            for (char in chars) {
                if (char.code !in MIN_SECRET_CHAR..MAX_SECRET_CHAR) {
                    return ApiKeySaveRejectionReason.INVALID_SECRET
                }
            }
            return null
        } finally {
            chars.fill('\u0000')
        }
    }

    private const val MIN_SECRET_CHAR = 0x21
    private const val MAX_SECRET_CHAR = 0x7E
}
