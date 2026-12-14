package com.universaldocumentstudio.app.data.project

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.universaldocumentstudio.app.domain.project.Project

@Entity(
    tableName = "projects",
    indices = [Index(value = ["updatedAtEpochMillis"])],
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

internal fun ProjectEntity.toDomain(): Project = Project(
    id = id,
    name = name,
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis,
)

internal fun Project.toEntity(): ProjectEntity = ProjectEntity(
    id = id,
    name = name,
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis,
)
