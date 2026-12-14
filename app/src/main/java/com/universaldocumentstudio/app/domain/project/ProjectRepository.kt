package com.universaldocumentstudio.app.domain.project

import kotlinx.coroutines.flow.Flow

/**
 * Persistence boundary for local projects.
 *
 * The contract intentionally has no Android, Room or file-system types so a future local, export or
 * cloud implementation can replace the Room-backed one without touching domain or UI code.
 */
interface ProjectRepository {
    /** Projects ordered by most recently updated first, then by id for a stable tie-break. */
    fun observeProjects(): Flow<List<Project>>

    /** Emits the project or null; a missing project is not an error. */
    fun observeProject(id: String): Flow<Project?>

    suspend fun getProject(id: String): Project?

    /**
     * Creates a project with a generated id and the current time.
     *
     * @throws InvalidProjectNameException when [name] is blank or longer than [ProjectNames.MAX_LENGTH].
     */
    suspend fun createProject(name: String): Project

    /**
     * Renames an existing project and advances [Project.updatedAtEpochMillis].
     *
     * @return the updated project, or null when [id] does not exist.
     * @throws InvalidProjectNameException when [name] is blank or longer than [ProjectNames.MAX_LENGTH].
     */
    suspend fun renameProject(id: String, name: String): Project?

    /** @return true when a project was deleted, false when [id] did not exist. */
    suspend fun deleteProject(id: String): Boolean
}
