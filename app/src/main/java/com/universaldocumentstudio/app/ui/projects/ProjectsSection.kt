package com.universaldocumentstudio.app.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.project.Project
import com.universaldocumentstudio.app.domain.project.ProjectNames
import com.universaldocumentstudio.app.domain.project.ProjectNameRejection
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.text.DateFormat
import java.util.Date

object ProjectsTestTags {
    const val SECTION = "projects-section"
    const val CREATE = "projects-create"
    const val LIST = "projects-list"
    const val EMPTY = "projects-empty"
    const val LOAD_ERROR = "projects-load-error"
    const val RETRY = "projects-retry"
    const val DIALOG = "projects-dialog"
    const val NAME_FIELD = "projects-name-field"
    const val CONFIRM = "projects-confirm"

    fun project(id: String): String = "projects-project-$id"

    fun rename(id: String): String = "projects-rename-$id"

    fun delete(id: String): String = "projects-delete-$id"
}

/**
 * Project management section for the Home destination.
 *
 * Lists local projects from the repository and hosts the create, rename and delete dialogs. It
 * never shows counts, documents or actions that the app cannot honour yet.
 */
@Composable
fun ProjectsSection(
    state: ProjectsUiState,
    actions: ProjectsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ProjectsTestTags.SECTION),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.projects_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            TextButton(
                onClick = actions.onCreate,
                enabled = !state.isSaving,
                modifier = Modifier.testTag(ProjectsTestTags.CREATE),
            ) {
                Text(stringResource(R.string.projects_create))
            }
        }
        Text(
            text = stringResource(R.string.projects_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            state.isLoading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            state.loadFailed -> LoadError(actions)

            state.projects.isEmpty() -> EmptyState()

            else -> ProjectList(
                projects = state.projects,
                actions = actions,
                enabled = !state.isSaving,
            )
        }
        ProjectDialogs(state = state, actions = actions)
    }
}

@Composable
private fun LoadError(actions: ProjectsActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ProjectsTestTags.LOAD_ERROR),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        Text(
            text = stringResource(R.string.projects_load_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = actions.onRetry,
            modifier = Modifier.testTag(ProjectsTestTags.RETRY),
        ) {
            Text(stringResource(R.string.projects_retry))
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ProjectsTestTags.EMPTY),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
    ) {
        Text(
            text = stringResource(R.string.projects_empty),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.projects_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProjectList(
    projects: List<Project>,
    actions: ProjectsActions,
    enabled: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ProjectsTestTags.LIST),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
    ) {
        projects.forEach { project ->
            ProjectRow(project = project, actions = actions, enabled = enabled)
        }
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    actions: ProjectsActions,
    enabled: Boolean,
) {
    val updatedAt = remember(project.updatedAtEpochMillis) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(project.updatedAtEpochMillis))
    }
    val renameLabel = stringResource(R.string.projects_rename_description, project.name)
    val deleteLabel = stringResource(R.string.projects_delete_description, project.name)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ProjectsTestTags.project(project.id)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(
                start = StudioSpacing.large,
                top = StudioSpacing.medium,
                end = StudioSpacing.small,
                bottom = StudioSpacing.small,
            ),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.projects_updated, updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { actions.onRename(project) },
                    enabled = enabled,
                    modifier = Modifier
                        .semantics { contentDescription = renameLabel }
                        .testTag(ProjectsTestTags.rename(project.id)),
                ) {
                    Text(stringResource(R.string.projects_rename))
                }
                TextButton(
                    onClick = { actions.onDelete(project) },
                    enabled = enabled,
                    modifier = Modifier
                        .semantics { contentDescription = deleteLabel }
                        .testTag(ProjectsTestTags.delete(project.id)),
                ) {
                    Text(stringResource(R.string.projects_delete))
                }
            }
        }
    }
}

@Composable
private fun ProjectDialogs(
    state: ProjectsUiState,
    actions: ProjectsActions,
) {
    when (val dialog = state.dialog) {
        ProjectDialog.None -> Unit

        ProjectDialog.Create -> NameDialog(
            state = state,
            title = stringResource(R.string.projects_dialog_create_title),
            confirmLabel = stringResource(R.string.projects_action_create),
            actions = actions,
        )

        is ProjectDialog.Rename -> NameDialog(
            state = state,
            title = stringResource(R.string.projects_dialog_rename_title),
            confirmLabel = stringResource(R.string.projects_action_save),
            actions = actions,
        )

        is ProjectDialog.Delete -> AlertDialog(
            onDismissRequest = actions.onDismissDialog,
            modifier = Modifier.testTag(ProjectsTestTags.DIALOG),
            title = { Text(stringResource(R.string.projects_dialog_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                    Text(
                        stringResource(
                            R.string.projects_dialog_delete_body,
                            dialog.project.name,
                        ),
                    )
                    if (state.actionFailed) {
                        Text(
                            text = stringResource(R.string.projects_action_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = actions.onConfirmDelete,
                    enabled = !state.isSaving,
                    modifier = Modifier.testTag(ProjectsTestTags.CONFIRM),
                ) {
                    Text(
                        text = stringResource(R.string.projects_action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = actions.onDismissDialog,
                    enabled = !state.isSaving,
                ) {
                    Text(stringResource(R.string.projects_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun NameDialog(
    state: ProjectsUiState,
    title: String,
    confirmLabel: String,
    actions: ProjectsActions,
) {
    val errorMessage = state.nameError?.let { reason ->
        stringResource(
            when (reason) {
                ProjectNameRejection.BLANK -> R.string.projects_name_blank
                ProjectNameRejection.TOO_LONG -> R.string.projects_name_too_long
            },
            ProjectNames.MAX_LENGTH,
        )
    }
    AlertDialog(
        onDismissRequest = actions.onDismissDialog,
        modifier = Modifier.testTag(ProjectsTestTags.DIALOG),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
                OutlinedTextField(
                    value = state.nameInput,
                    onValueChange = actions.onNameChange,
                    label = { Text(stringResource(R.string.projects_name_label)) },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { message -> { Text(message) } },
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ProjectsTestTags.NAME_FIELD),
                )
                if (state.actionFailed) {
                    Text(
                        text = stringResource(R.string.projects_action_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = actions.onConfirmName,
                enabled = !state.isSaving,
                modifier = Modifier.testTag(ProjectsTestTags.CONFIRM),
            ) {
                if (state.isSaving) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(StudioSpacing.large),
                            strokeWidth = 2.dp,
                        )
                        Text(stringResource(R.string.projects_saving))
                    }
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onDismissDialog,
                enabled = !state.isSaving,
            ) {
                Text(stringResource(R.string.projects_action_cancel))
            }
        },
    )
}
