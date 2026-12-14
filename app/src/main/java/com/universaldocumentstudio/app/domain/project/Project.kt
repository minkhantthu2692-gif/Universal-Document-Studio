package com.universaldocumentstudio.app.domain.project

/**
 * A local editing project.
 *
 * [id] is an opaque, stable identifier (a UUID string in the local implementation). Projects exist
 * independently of any source file or document IR so the storage backing can change later without
 * changing this model.
 */
data class Project(
    val id: String,
    val name: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
) {
    init {
        require(id.isNotBlank()) { "Project id must not be blank" }
        require(name.isNotBlank()) { "Project name must not be blank" }
        require(createdAtEpochMillis >= 0L) { "createdAtEpochMillis must not be negative" }
        require(updatedAtEpochMillis >= 0L) { "updatedAtEpochMillis must not be negative" }
    }
}

enum class ProjectNameRejection {
    BLANK,
    TOO_LONG,
}

class InvalidProjectNameException(
    val reason: ProjectNameRejection,
) : IllegalArgumentException(
    when (reason) {
        ProjectNameRejection.BLANK -> "Project name must not be blank"
        ProjectNameRejection.TOO_LONG -> "Project name must be at most ${ProjectNames.MAX_LENGTH} characters"
    },
)

/**
 * Validation shared by every project repository implementation.
 *
 * Names are trimmed but otherwise preserved, including internal spacing and Myanmar text. Invalid
 * names are rejected before any persistence happens.
 */
object ProjectNames {
    const val MAX_LENGTH: Int = 120

    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw InvalidProjectNameException(ProjectNameRejection.BLANK)
        if (trimmed.length > MAX_LENGTH) {
            throw InvalidProjectNameException(ProjectNameRejection.TOO_LONG)
        }
        return trimmed
    }
}
