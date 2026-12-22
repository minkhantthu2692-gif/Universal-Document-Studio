package com.universaldocumentstudio.app.data.backup

import com.universaldocumentstudio.app.domain.backup.BackupFailureReason
import com.universaldocumentstudio.app.domain.backup.ProjectBackupRecord
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.domain.settings.AppSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class SettingsBackupPayload(
    val version: Int = BackupPayloadCodec.CURRENT_VERSION,
    val settings: AppSettings? = null,
)

@Serializable
internal data class ProjectsBackupPayload(
    val version: Int = BackupPayloadCodec.CURRENT_VERSION,
    val projects: List<ProjectBackupRecord> = emptyList(),
)

/** Versioned JSON codecs for archive payloads. Unknown fields are ignored; invalid data is rejected. */
internal object BackupPayloadCodec {
    const val CURRENT_VERSION: Int = 1
    private const val MAX_PROJECT_ID_LENGTH = 200

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun encodeSettings(settings: AppSettings): ByteArray =
        json.encodeToString(
            SettingsBackupPayload.serializer(),
            SettingsBackupPayload(settings = settings),
        ).toByteArray(Charsets.UTF_8)

    fun decodeSettings(bytes: ByteArray): AppSettings {
        val payload = try {
            json.decodeFromString(
                SettingsBackupPayload.serializer(),
                bytes.toString(Charsets.UTF_8),
            )
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Settings payload is not valid JSON",
                error,
            )
        }
        if (payload.version != CURRENT_VERSION) {
            throw BackupArchiveException(
                BackupFailureReason.UNSUPPORTED_VERSION,
                "Unsupported settings payload version",
            )
        }
        return payload.settings ?: throw BackupArchiveException(
            BackupFailureReason.MALFORMED_PAYLOAD,
            "Settings payload is missing its settings",
        )
    }

    fun encodeProjects(projects: List<ProjectBackupRecord>): ByteArray =
        json.encodeToString(
            ProjectsBackupPayload.serializer(),
            ProjectsBackupPayload(projects = projects),
        ).toByteArray(Charsets.UTF_8)

    fun decodeProjects(bytes: ByteArray): List<ProjectBackupRecord> {
        val payload = try {
            json.decodeFromString(
                ProjectsBackupPayload.serializer(),
                bytes.toString(Charsets.UTF_8),
            )
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Projects payload is not valid JSON",
                error,
            )
        }
        if (payload.version != CURRENT_VERSION) {
            throw BackupArchiveException(
                BackupFailureReason.UNSUPPORTED_VERSION,
                "Unsupported projects payload version",
            )
        }
        val seenIds = HashSet<String>()
        for (project in payload.projects) {
            validateProject(project, seenIds)
        }
        return payload.projects
    }

    private fun validateProject(project: ProjectBackupRecord, seenIds: MutableSet<String>) {
        if (project.id.isBlank() ||
            project.id.length > MAX_PROJECT_ID_LENGTH ||
            project.id.any { it.isISOControl() }
        ) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Project id is invalid",
            )
        }
        if (!seenIds.add(project.id)) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Projects payload contains duplicate ids",
            )
        }
        val normalizedName = try {
            ProjectNames.normalize(project.name)
        } catch (error: Exception) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Project name is invalid",
                error,
            )
        }
        if (normalizedName != project.name) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Project name is not normalized",
            )
        }
        if (project.createdAtEpochMillis < 0L || project.updatedAtEpochMillis < 0L) {
            throw BackupArchiveException(
                BackupFailureReason.MALFORMED_PAYLOAD,
                "Project timestamps are invalid",
            )
        }
    }
}
