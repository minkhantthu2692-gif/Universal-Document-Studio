package com.universaldocumentstudio.app.ui.settings

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.data.fonts.AndroidSystemFontFiles
import com.universaldocumentstudio.app.data.fonts.ImportedFontFiles
import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.fonts.FontCoverage
import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontSource
import com.universaldocumentstudio.app.ui.components.StudioErrorState
import com.universaldocumentstudio.app.ui.components.StudioListCard
import com.universaldocumentstudio.app.ui.components.StudioLoadingState
import com.universaldocumentstudio.app.ui.components.StudioSectionHeader
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import java.io.File

object FontsTestTags {
    const val SCREEN = "fonts-screen"
    const val LOADING = "fonts-loading"
    const val LOAD_ERROR = "fonts-load-error"
    const val RETRY = "fonts-retry"
    const val IMPORT = "fonts-import"
    const val IMPORTING = "fonts-importing"
    const val REMOVING = "fonts-removing"
    const val IMPORT_LIMIT = "fonts-import-limit"
    const val PREVIEW_PANEL = "fonts-preview-panel"
    const val PREVIEW_ENGLISH = "fonts-preview-english"
    const val PREVIEW_MYANMAR = "fonts-preview-myanmar"
    const val PREVIEW_MISSING_FILE = "fonts-preview-missing-file"
    const val LATIN_COVERAGE = "fonts-latin-coverage"
    const val MYANMAR_COVERAGE = "fonts-myanmar-coverage"
    const val EMBEDDING = "fonts-embedding"
    const val BUILT_IN_SECTION = "fonts-built-in-section"
    const val IMPORTED_SECTION = "fonts-imported-section"
    const val SYSTEM_SECTION = "fonts-system-section"
    const val IMPORTED_EMPTY = "fonts-imported-empty"
    const val SYSTEM_EMPTY = "fonts-system-empty"
    const val SYSTEM_UNAVAILABLE = "fonts-system-unavailable"
    const val SKIPPED_WARNING = "fonts-skipped-warning"
    const val NOTICE = "fonts-notice"
    const val NOTICE_DISMISS = "fonts-notice-dismiss"
    const val MESSAGE = "fonts-message"
    const val MESSAGE_DISMISS = "fonts-message-dismiss"
    const val REMOVE_DIALOG = "fonts-remove-dialog"
    const val CONFIRM_REMOVE = "fonts-confirm-remove"
    const val CANCEL_REMOVE = "fonts-cancel-remove"

    fun font(fontId: String): String = "fonts-entry-$fontId"

    fun remove(fontId: String): String = "fonts-remove-$fontId"
}

data class FontsActions(
    val onRefresh: () -> Unit = {},
    val onSelectFont: (String) -> Unit = {},
    val onImport: () -> Unit = {},
    val onRequestRemove: (String) -> Unit = {},
    val onDismissRemoveConfirmation: () -> Unit = {},
    val onConfirmRemove: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
)

@Composable
fun FontsRoute(
    modifier: Modifier = Modifier,
    viewModel: FontsViewModel = viewModel(
        factory = FontsViewModel.factory(LocalContext.current.applicationContext),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val filesRoot = context.applicationContext.filesDir
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        viewModel.onFontPicked(uri?.toString())
    }
    FontsScreen(
        state = state,
        actions = FontsActions(
            onRefresh = viewModel::refresh,
            onSelectFont = viewModel::selectFont,
            onImport = { picker.launch(FONT_MIME_TYPES) },
            onRequestRemove = viewModel::requestRemove,
            onDismissRemoveConfirmation = viewModel::dismissRemoveConfirmation,
            onConfirmRemove = viewModel::confirmRemove,
            onDismissNotice = viewModel::dismissNotice,
            onDismissMessage = viewModel::dismissMessage,
        ),
        modifier = modifier,
        previewFileResolver = { font ->
            when (font.source) {
                FontSource.IMPORTED -> ImportedFontFiles.resolve(filesRoot, font.id)
                FontSource.SYSTEM -> AndroidSystemFontFiles.resolve(font.id)
                FontSource.BUILT_IN -> null
            }
        },
    )
}

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "application/x-font-ttf",
    "application/x-font-opentype",
    "application/font-sfnt",
    "application/octet-stream",
)

@Composable
fun FontsScreen(
    state: FontsUiState,
    actions: FontsActions,
    modifier: Modifier = Modifier,
    previewFileResolver: (FontDescriptor) -> File? = { null },
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large)
            .testTag(FontsTestTags.SCREEN),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraLarge),
    ) {
        Text(
            text = stringResource(R.string.fonts_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.notice?.let { notice ->
            FontsNoticeCard(
                text = noticeText(notice),
                onDismiss = actions.onDismissNotice,
            )
        }
        state.message?.let { message ->
            FontsMessageCard(
                text = stringResource(message.messageRes()),
                onDismiss = actions.onDismissMessage,
            )
        }
        when {
            state.isLoading -> StudioLoadingState(
                label = stringResource(R.string.fonts_loading),
                modifier = Modifier.testTag(FontsTestTags.LOADING),
            )

            state.loadFailed -> StudioErrorState(
                message = stringResource(R.string.fonts_load_error),
                messageModifier = Modifier.testTag(FontsTestTags.LOAD_ERROR),
                retryLabel = stringResource(R.string.fonts_retry),
                onRetry = actions.onRefresh,
                retryModifier = Modifier.testTag(FontsTestTags.RETRY),
            )

            else -> FontsContent(
                state = state,
                actions = actions,
                previewFileResolver = previewFileResolver,
            )
        }
        StudioListCard(
            title = stringResource(R.string.fonts_safety_title),
            supportingText = stringResource(R.string.fonts_safety_body),
        )
        state.pendingRemoval?.takeIf { !state.isLoading && !state.loadFailed }?.let { font ->
            RemoveFontDialog(
                font = font,
                state = state,
                actions = actions,
            )
        }
    }
}

@Composable
private fun FontsContent(
    state: FontsUiState,
    actions: FontsActions,
    previewFileResolver: (FontDescriptor) -> File?,
) {
    val selected = state.selectedFont
    if (selected != null) {
        val previewFile = remember(selected.id, selected.source, previewFileResolver) {
            if (selected.source == FontSource.BUILT_IN) null else previewFileResolver(selected)
        }
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
            StudioSectionHeader(title = stringResource(R.string.fonts_preview_title))
            FontPreviewCard(
                font = selected,
                previewFile = previewFile,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium)) {
        StudioSectionHeader(title = stringResource(R.string.fonts_import_heading))
        Button(
            onClick = actions.onImport,
            enabled = state.canImport,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(FontsTestTags.IMPORT),
        ) {
            Text(stringResource(R.string.fonts_import_action))
        }
        if (state.isImporting) {
            StudioLoadingState(
                label = stringResource(R.string.fonts_importing),
                modifier = Modifier.testTag(FontsTestTags.IMPORTING),
            )
        }
        if (state.isRemoving) {
            StudioLoadingState(
                label = stringResource(R.string.fonts_removing),
                modifier = Modifier.testTag(FontsTestTags.REMOVING),
            )
        }
        Text(
            text = stringResource(R.string.fonts_import_limits),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.importLimitReached) {
            Text(
                text = stringResource(R.string.fonts_limit_reached),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(FontsTestTags.IMPORT_LIMIT),
            )
        }
    }
    FontGroup(
        title = stringResource(R.string.fonts_section_built_in),
        fonts = state.builtInFonts,
        state = state,
        actions = actions,
        modifier = Modifier.testTag(FontsTestTags.BUILT_IN_SECTION),
    )
    FontGroup(
        title = stringResource(R.string.fonts_section_imported),
        fonts = state.importedFonts,
        state = state,
        actions = actions,
        modifier = Modifier.testTag(FontsTestTags.IMPORTED_SECTION),
        warning = if (state.skippedImportedFiles > 0) {
            {
                FontWarning(
                    text = pluralStringResource(
                        R.plurals.fonts_skipped_warning,
                        state.skippedImportedFiles,
                        state.skippedImportedFiles,
                    ),
                    modifier = Modifier.testTag(FontsTestTags.SKIPPED_WARNING),
                )
            }
        } else {
            null
        },
        emptyText = stringResource(R.string.fonts_imported_empty),
        emptyTag = FontsTestTags.IMPORTED_EMPTY,
    )
    FontGroup(
        title = stringResource(R.string.fonts_section_system),
        fonts = state.systemFonts,
        state = state,
        actions = actions,
        modifier = Modifier.testTag(FontsTestTags.SYSTEM_SECTION),
        warning = if (!state.systemFontsAvailable) {
            {
                FontWarning(
                    text = stringResource(R.string.fonts_system_unavailable),
                    modifier = Modifier.testTag(FontsTestTags.SYSTEM_UNAVAILABLE),
                )
            }
        } else {
            null
        },
        emptyText = if (state.systemFontsAvailable) {
            stringResource(R.string.fonts_system_empty)
        } else {
            null
        },
        emptyTag = FontsTestTags.SYSTEM_EMPTY,
    )
}

@Composable
private fun FontGroup(
    title: String,
    fonts: List<FontDescriptor>,
    state: FontsUiState,
    actions: FontsActions,
    modifier: Modifier = Modifier,
    warning: (@Composable () -> Unit)? = null,
    emptyText: String? = null,
    emptyTag: String? = null,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        StudioSectionHeader(title = title)
        warning?.invoke()
        if (fonts.isEmpty() && emptyText != null) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (emptyTag != null) Modifier.testTag(emptyTag) else Modifier,
            )
        }
        if (fonts.isNotEmpty()) {
            Column {
                fonts.forEachIndexed { index, font ->
                    FontEntryRow(
                        font = font,
                        selected = font.id == state.selectedFont?.id,
                        selectable = state.canSelect,
                        canRemove = state.canRequestRemove,
                        actions = actions,
                    )
                    if (index < fonts.lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun FontEntryRow(
    font: FontDescriptor,
    selected: Boolean,
    selectable: Boolean,
    canRemove: Boolean,
    actions: FontsActions,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(
                value = selected,
                enabled = selectable,
                role = Role.RadioButton,
                onValueChange = { checked ->
                    if (checked) actions.onSelectFont(font.id)
                },
            )
            .testTag(FontsTestTags.font(font.id))
            .padding(vertical = StudioSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = selectable,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.extraSmall),
        ) {
            Text(
                text = font.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = fontEntrySummary(font),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (font.canRemove) {
            TextButton(
                onClick = { actions.onRequestRemove(font.id) },
                enabled = canRemove,
                modifier = Modifier.testTag(FontsTestTags.remove(font.id)),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.fonts_remove_action))
            }
        }
    }
}

@Composable
private fun FontPreviewCard(
    font: FontDescriptor,
    previewFile: File?,
) {
    val family = rememberPreviewFamily(font, previewFile)
    StudioListCard(
        title = font.displayName,
        supportingText = fontEntrySummary(font),
        modifier = Modifier.testTag(FontsTestTags.PREVIEW_PANEL),
    ) {
        Text(
            text = stringResource(R.string.fonts_preview_english_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.fonts_preview_english_sample),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = family),
            modifier = Modifier.testTag(FontsTestTags.PREVIEW_ENGLISH),
        )
        Text(
            text = stringResource(R.string.fonts_preview_myanmar_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.fonts_preview_myanmar_sample),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = family),
            modifier = Modifier.testTag(FontsTestTags.PREVIEW_MYANMAR),
        )
        HorizontalDivider()
        Text(
            text = stringResource(R.string.fonts_detail_source, sourceLabel(font.source)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.fonts_detail_format, formatLabel(font.format)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_style,
                font.styleName ?: stringResource(R.string.fonts_value_not_provided),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_weight,
                font.weight?.toString() ?: stringResource(R.string.fonts_value_unavailable),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_latin_coverage,
                coverageLabel(font.latinCoverage),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(FontsTestTags.LATIN_COVERAGE),
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_myanmar_coverage,
                coverageLabel(font.myanmarCoverage),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(FontsTestTags.MYANMAR_COVERAGE),
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_embedding,
                embeddingLabel(font.embeddingPermission),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(FontsTestTags.EMBEDDING),
        )
        Text(
            text = stringResource(
                R.string.fonts_detail_license,
                font.license?.name ?: stringResource(R.string.fonts_value_not_provided),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        font.license?.url?.takeIf { it.isNotBlank() }?.let { url ->
            Text(
                text = stringResource(R.string.fonts_detail_license_url, url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        font.version?.takeIf { it.isNotBlank() }?.let { version ->
            Text(
                text = stringResource(R.string.fonts_detail_version, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        font.manufacturer?.takeIf { it.isNotBlank() }?.let { manufacturer ->
            Text(
                text = stringResource(R.string.fonts_detail_manufacturer, manufacturer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        font.designer?.takeIf { it.isNotBlank() }?.let { designer ->
            Text(
                text = stringResource(R.string.fonts_detail_designer, designer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val warnings = fontWarnings(
            font = font,
            previewFileMissing = font.source == FontSource.IMPORTED && previewFile == null,
        )
        warnings.forEach { warning ->
            FontWarning(
                text = stringResource(warning),
                modifier = if (warning == R.string.fonts_warning_preview_missing) {
                    Modifier.testTag(FontsTestTags.PREVIEW_MISSING_FILE)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun rememberPreviewFamily(font: FontDescriptor, previewFile: File?): FontFamily =
    remember(font.id, font.source, font.familyName, font.weight, font.italic, previewFile?.absolutePath) {
        when (font.source) {
            FontSource.BUILT_IN -> when (font.familyName) {
                BuiltInPlatformFonts.SERIF_FAMILY -> FontFamily.Serif
                BuiltInPlatformFonts.MONOSPACE_FAMILY -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }

            FontSource.SYSTEM -> {
                val weight = font.weight ?: 400
                if (previewFile != null) {
                    runCatching {
                        FontFamily(
                            Typeface.Builder(previewFile)
                                .setWeight(weight)
                                .setItalic(font.italic == true)
                                .build(),
                        )
                    }.getOrElse {
                        systemPreviewFallback(font, weight)
                    }
                } else {
                    systemPreviewFallback(font, weight)
                }
            }

            FontSource.IMPORTED -> {
                if (previewFile == null) {
                    FontFamily.Default
                } else {
                    runCatching {
                        val weight = FontWeight(
                            (font.weight ?: 400).coerceIn(
                                FontDescriptor.MIN_FONT_WEIGHT,
                                FontDescriptor.MAX_FONT_WEIGHT,
                            ),
                        )
                        val style = if (font.italic == true) FontStyle.Italic else FontStyle.Normal
                        FontFamily(Font(file = previewFile, weight = weight, style = style))
                    }.getOrDefault(FontFamily.Default)
                }
            }
        }
    }

private fun systemPreviewFallback(font: FontDescriptor, weight: Int): FontFamily {
    val familyName = font.familyName ?: return FontFamily.Default
    val typefaceStyle = when {
        font.italic == true && weight >= 700 -> Typeface.BOLD_ITALIC
        font.italic == true -> Typeface.ITALIC
        weight >= 700 -> Typeface.BOLD
        else -> Typeface.NORMAL
    }
    return runCatching {
        FontFamily(Typeface.create(familyName, typefaceStyle))
    }.getOrDefault(FontFamily.Default)
}

private fun fontWarnings(
    font: FontDescriptor,
    previewFileMissing: Boolean,
): List<Int> = buildList {
    when (font.source) {
        FontSource.BUILT_IN -> add(R.string.fonts_warning_built_in_note)
        FontSource.SYSTEM -> add(R.string.fonts_warning_system_note)
        FontSource.IMPORTED -> Unit
    }
    if (previewFileMissing) add(R.string.fonts_warning_preview_missing)
    if (font.latinCoverage == FontCoverage.MISSING) add(R.string.fonts_warning_latin_missing)
    if (font.myanmarCoverage == FontCoverage.MISSING) add(R.string.fonts_warning_myanmar_missing)
    if (font.hasUnknownCoverage) add(R.string.fonts_warning_coverage_unknown)
    when (font.embeddingPermission) {
        FontEmbeddingPermission.PERMITTED -> add(R.string.fonts_warning_embedding_permitted)
        FontEmbeddingPermission.RESTRICTED -> add(R.string.fonts_warning_embedding_restricted)
        FontEmbeddingPermission.UNKNOWN -> add(R.string.fonts_warning_embedding_unknown)
    }
}

@Composable
private fun sourceLabel(source: FontSource): String = when (source) {
    FontSource.BUILT_IN -> stringResource(R.string.fonts_source_built_in)
    FontSource.SYSTEM -> stringResource(R.string.fonts_source_system)
    FontSource.IMPORTED -> stringResource(R.string.fonts_source_imported)
}

@Composable
private fun formatLabel(format: FontFormat): String = when (format) {
    FontFormat.TTF -> stringResource(R.string.fonts_format_ttf)
    FontFormat.OTF -> stringResource(R.string.fonts_format_otf)
    FontFormat.UNKNOWN -> stringResource(R.string.fonts_format_unknown)
}

@Composable
private fun coverageLabel(coverage: FontCoverage): String = when (coverage) {
    FontCoverage.SUPPORTED -> stringResource(R.string.fonts_coverage_supported)
    FontCoverage.MISSING -> stringResource(R.string.fonts_coverage_missing)
    FontCoverage.UNKNOWN -> stringResource(R.string.fonts_coverage_unknown)
}

@Composable
private fun embeddingLabel(permission: FontEmbeddingPermission): String = when (permission) {
    FontEmbeddingPermission.PERMITTED -> stringResource(R.string.fonts_embedding_permitted)
    FontEmbeddingPermission.RESTRICTED -> stringResource(R.string.fonts_embedding_restricted)
    FontEmbeddingPermission.UNKNOWN -> stringResource(R.string.fonts_embedding_unknown)
}

@Composable
private fun fontEntrySummary(font: FontDescriptor): String = when (font.source) {
    FontSource.BUILT_IN -> stringResource(
        R.string.fonts_entry_summary_built_in,
        font.familyName ?: stringResource(R.string.fonts_value_not_provided),
    )

    FontSource.SYSTEM -> stringResource(
        R.string.fonts_entry_summary_system,
        font.familyName ?: stringResource(R.string.fonts_value_not_provided),
    )

    FontSource.IMPORTED -> stringResource(
        R.string.fonts_entry_summary_imported,
        formatLabel(font.format),
    )
}

@Composable
private fun noticeText(notice: FontsNotice): String = when (notice) {
    is FontsNotice.Imported -> stringResource(R.string.fonts_notice_imported, notice.displayName)
    is FontsNotice.AlreadyImported ->
        stringResource(R.string.fonts_notice_already_imported, notice.displayName)
    is FontsNotice.Removed -> stringResource(R.string.fonts_notice_removed, notice.displayName)
}

private fun FontsMessage.messageRes(): Int = when (this) {
    FontsMessage.IMPORT_EMPTY -> R.string.fonts_error_import_empty
    FontsMessage.IMPORT_TOO_LARGE -> R.string.fonts_error_import_too_large
    FontsMessage.IMPORT_UNSUPPORTED_FORMAT -> R.string.fonts_error_import_unsupported
    FontsMessage.IMPORT_INVALID_FONT -> R.string.fonts_error_import_invalid
    FontsMessage.IMPORT_LIMIT -> R.string.fonts_error_import_limit
    FontsMessage.IMPORT_UNREADABLE -> R.string.fonts_error_import_unreadable
    FontsMessage.IMPORT_STORAGE -> R.string.fonts_error_import_storage
    FontsMessage.REMOVE_NOT_REMOVABLE -> R.string.fonts_error_remove_not_removable
    FontsMessage.REMOVE_STORAGE -> R.string.fonts_error_remove_storage
}

@Composable
private fun FontsNoticeCard(
    text: String,
    onDismiss: () -> Unit,
) {
    StatusMessageCard(
        text = text,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        cardTag = FontsTestTags.NOTICE,
        dismissTag = FontsTestTags.NOTICE_DISMISS,
        onDismiss = onDismiss,
    )
}

@Composable
private fun FontsMessageCard(
    text: String,
    onDismiss: () -> Unit,
) {
    StatusMessageCard(
        text = text,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        cardTag = FontsTestTags.MESSAGE,
        dismissTag = FontsTestTags.MESSAGE_DISMISS,
        onDismiss = onDismiss,
    )
}

@Composable
private fun StatusMessageCard(
    text: String,
    containerColor: Color,
    contentColor: Color,
    cardTag: String,
    dismissTag: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTag)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                start = StudioSpacing.large,
                top = StudioSpacing.small,
                bottom = StudioSpacing.small,
                end = StudioSpacing.small,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(dismissTag),
            ) {
                Text(stringResource(R.string.fonts_dismiss))
            }
        }
    }
}

@Composable
private fun FontWarning(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(StudioSpacing.medium),
        )
    }
}

@Composable
private fun RemoveFontDialog(
    font: FontDescriptor,
    state: FontsUiState,
    actions: FontsActions,
) {
    AlertDialog(
        onDismissRequest = actions.onDismissRemoveConfirmation,
        modifier = Modifier.testTag(FontsTestTags.REMOVE_DIALOG),
        title = { Text(stringResource(R.string.fonts_remove_confirm_title)) },
        text = {
            Text(stringResource(R.string.fonts_remove_confirm_body, font.displayName))
        },
        confirmButton = {
            TextButton(
                onClick = actions.onConfirmRemove,
                enabled = state.canDismissRemoval,
                modifier = Modifier.testTag(FontsTestTags.CONFIRM_REMOVE),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.fonts_remove_confirm_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onDismissRemoveConfirmation,
                enabled = state.canDismissRemoval,
                modifier = Modifier.testTag(FontsTestTags.CANCEL_REMOVE),
            ) {
                Text(stringResource(R.string.fonts_cancel_action))
            }
        },
    )
}
