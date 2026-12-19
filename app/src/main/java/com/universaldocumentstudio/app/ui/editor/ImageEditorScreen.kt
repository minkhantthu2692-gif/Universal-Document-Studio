package com.universaldocumentstudio.app.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.universaldocumentstudio.app.R
import com.universaldocumentstudio.app.domain.editor.DocumentIrImageEditor
import com.universaldocumentstudio.app.domain.editor.EditableImage
import com.universaldocumentstudio.app.domain.editor.EditableImageKind
import com.universaldocumentstudio.app.domain.editor.ImageEditFailure
import com.universaldocumentstudio.app.domain.editor.ImageEditResult
import com.universaldocumentstudio.app.domain.editor.ImageEditorHistory
import com.universaldocumentstudio.app.domain.editor.ImageMappingOutcome
import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.ui.theme.StudioSpacing
import kotlin.math.roundToInt

object ImageEditorTestTags {
    const val SURFACE = "production-image-editor"
    const val PREVIEW = "production-image-preview"
    const val ALT_TEXT = "production-image-alt-text"
    const val TITLE = "production-image-title"
    const val CAPTION = "production-image-caption"
    const val ROTATION = "production-image-rotation"
    const val ROTATE_LEFT = "production-image-rotate-left"
    const val ROTATE_RIGHT = "production-image-rotate-right"
    const val RESET_ROTATION = "production-image-reset-rotation"
    const val CHOOSE_ASSET = "production-image-choose-asset"
    const val ASSET_PICKER = "production-image-asset-picker"
    const val UNDO = "production-image-undo"
    const val REDO = "production-image-redo"
    const val LOAD_IMAGE_SAMPLE = "production-image-load-image-sample"
    const val LOAD_FIGURE_SAMPLE = "production-image-load-figure-sample"
    const val ERROR = "production-image-error"

    fun fit(fit: ImageFit): String = "production-image-fit-${fit.name.lowercase()}"

    fun asset(assetId: String): String = "production-image-asset-$assetId"
}

/** Asset metadata shown by the editor without loading or decoding the bytes. */
data class ImageAssetOption(
    val id: String,
    val mediaType: String,
    val widthPx: Int,
    val heightPx: Int,
)

/** Synthetic asset inventory for the in-memory editor sample. */
val SAMPLE_IMAGE_ASSETS: List<ImageAssetOption> = listOf(
    ImageAssetOption(id = "sample-chart", mediaType = "image/png", widthPx = 1280, heightPx = 720),
    ImageAssetOption(id = "sample-photo", mediaType = "image/jpeg", widthPx = 1600, heightPx = 1200),
    ImageAssetOption(id = "sample-diagram", mediaType = "image/png", widthPx = 1024, heightPx = 768),
)

private fun mapSample(
    payload: ImagePayload? = null,
    figure: FigurePayload? = null,
): EditableImage {
    val outcome = when {
        payload != null -> DocumentIrImageEditor.fromImagePayload(payload)
        figure != null -> DocumentIrImageEditor.fromFigurePayload(figure)
        else -> error("A sample payload is required")
    }
    return when (outcome) {
        is ImageMappingOutcome.Success -> outcome.image
        is ImageMappingOutcome.Failure -> error("Sample image must map: ${outcome.reason}")
    }
}

/** Synthetic image sample with alt text, title, fit and source bounds. */
fun sampleEditableImage(): EditableImage = mapSample(
    payload = ImagePayload(
        assetId = "sample-chart",
        altText = "Bar chart of monthly sales",
        title = "Monthly sales",
        fit = ImageFit.CONTAIN,
        rotationDegrees = 0.0,
        sourceBounds = Bounds(x = 0.0, y = 0.0, width = 480.0, height = 320.0, unit = LengthUnit.POINT),
    ),
)

/** Synthetic figure sample with a caption and no fit mode. */
fun sampleEditableFigure(): EditableImage = mapSample(
    figure = FigurePayload(
        assetId = "sample-photo",
        caption = "Figure 1. Rice harvest",
        altText = "Rice field at sunrise",
        rotationDegrees = 0.0,
    ),
)

internal class ImageEditorState(initial: EditableImage) {
    var image by mutableStateOf(initial)
        private set
    var error by mutableStateOf<ImageEditFailure?>(null)
        private set
    private val history = ImageEditorHistory(initial)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun edit(block: EditableImage.() -> ImageEditResult) = applyResult(block(image))

    fun selectAsset(assetId: String) {
        edit { withAsset(assetId, SAMPLE_IMAGE_ASSETS.map { it.id }.toSet()) }
    }

    fun undo() {
        history.undo()?.let {
            error = null
            image = it
        }
    }

    fun redo() {
        history.redo()?.let {
            error = null
            image = it
        }
    }

    fun loadImageSample() = reset(sampleEditableImage())

    fun loadFigureSample() = reset(sampleEditableFigure())

    private fun reset(next: EditableImage) {
        error = null
        history.reset(next)
        image = next
    }

    private fun applyResult(result: ImageEditResult) {
        when (result) {
            is ImageEditResult.Success -> {
                error = null
                image = history.record(result.image)
            }

            is ImageEditResult.Failure -> error = result.reason
        }
    }
}

@Composable
internal fun ImageEditorRoute(
    modifier: Modifier = Modifier,
    state: ImageEditorState = remember { ImageEditorState(sampleEditableImage()) },
) {
    ImageEditorScreen(
        image = state.image,
        assets = SAMPLE_IMAGE_ASSETS,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        error = state.error,
        onAltTextChange = { state.edit { withAltText(it) } },
        onTitleChange = { state.edit { withTitle(it.ifEmpty { null }) } },
        onCaptionChange = { state.edit { withCaption(it.ifEmpty { null }) } },
        onFitChange = { state.edit { withFit(it) } },
        onRotationChange = { state.edit { withRotation(it) } },
        onRotateLeft = { state.edit { withRotation(rotationDegrees - 90.0) } },
        onRotateRight = { state.edit { withRotation(rotationDegrees + 90.0) } },
        onResetRotation = { state.edit { withRotation(sourceRotationDegrees) } },
        onSelectAsset = state::selectAsset,
        onUndo = state::undo,
        onRedo = state::redo,
        onLoadImageSample = state::loadImageSample,
        onLoadFigureSample = state::loadFigureSample,
        modifier = modifier,
    )
}

@Composable
fun ImageEditorScreen(
    image: EditableImage,
    assets: List<ImageAssetOption>,
    canUndo: Boolean,
    canRedo: Boolean,
    error: ImageEditFailure?,
    onAltTextChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onCaptionChange: (String) -> Unit,
    onFitChange: (ImageFit) -> Unit,
    onRotationChange: (Double) -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onResetRotation: () -> Unit,
    onSelectAsset: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadImageSample: () -> Unit,
    onLoadFigureSample: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = StudioSpacing.content, vertical = StudioSpacing.large),
    ) {
        ImageEditorContent(
            image = image,
            assets = assets,
            canUndo = canUndo,
            canRedo = canRedo,
            error = error,
            onAltTextChange = onAltTextChange,
            onTitleChange = onTitleChange,
            onCaptionChange = onCaptionChange,
            onFitChange = onFitChange,
            onRotationChange = onRotationChange,
            onRotateLeft = onRotateLeft,
            onRotateRight = onRotateRight,
            onResetRotation = onResetRotation,
            onSelectAsset = onSelectAsset,
            onUndo = onUndo,
            onRedo = onRedo,
            onLoadImageSample = onLoadImageSample,
            onLoadFigureSample = onLoadFigureSample,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImageEditorContent(
    image: EditableImage,
    assets: List<ImageAssetOption>,
    canUndo: Boolean,
    canRedo: Boolean,
    error: ImageEditFailure?,
    onAltTextChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onCaptionChange: (String) -> Unit,
    onFitChange: (ImageFit) -> Unit,
    onRotationChange: (Double) -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onResetRotation: () -> Unit,
    onSelectAsset: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLoadImageSample: () -> Unit,
    onLoadFigureSample: () -> Unit,
    modifier: Modifier = Modifier,
    showInlineActions: Boolean = true,
) {
    val isImage = image.kind == EditableImageKind.IMAGE
    val currentAsset = assets.firstOrNull { it.id == image.assetId }
    var showAssetPicker by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ImageEditorTestTags.SURFACE),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.image_editor_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .testTag(ImageEditorTestTags.PREVIEW),
        ) {
            Box(
                modifier = Modifier.padding(StudioSpacing.large),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_image),
                        contentDescription = stringResource(R.string.image_editor_preview_description),
                        modifier = Modifier
                            .size(72.dp)
                            .rotate(image.rotationDegrees.toFloat()),
                    )
                    Text(
                        text = image.altText.ifBlank {
                            stringResource(R.string.image_editor_no_alt_text)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            text = stringResource(
                if (isImage) R.string.image_editor_kind_image else R.string.image_editor_kind_figure,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.image_editor_preview_placeholder),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
            Text(
                text = stringResource(R.string.image_editor_asset_id, image.assetId),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (currentAsset != null) {
                Text(
                    text = currentAsset.mediaType,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.image_editor_asset_dimensions,
                        currentAsset.widthPx,
                        currentAsset.heightPx,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(R.string.image_editor_asset_unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showInlineActions) {
            OutlinedButton(
                onClick = { showAssetPicker = true },
                modifier = Modifier.testTag(ImageEditorTestTags.CHOOSE_ASSET),
            ) {
                Text(stringResource(R.string.image_editor_choose_asset))
            }
        }
        OutlinedTextField(
            value = image.altText,
            onValueChange = onAltTextChange,
            label = { Text(stringResource(R.string.image_editor_alt_text)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ImageEditorTestTags.ALT_TEXT),
        )
        if (isImage) {
            OutlinedTextField(
                value = image.title.orEmpty(),
                onValueChange = onTitleChange,
                label = { Text(stringResource(R.string.image_editor_title_field)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ImageEditorTestTags.TITLE),
            )
        } else {
            OutlinedTextField(
                value = image.caption.orEmpty(),
                onValueChange = onCaptionChange,
                label = { Text(stringResource(R.string.image_editor_caption)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ImageEditorTestTags.CAPTION),
            )
        }
        if (isImage && showInlineActions) {
            Text(
                text = stringResource(R.string.image_editor_fit),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                ImageFit.entries
                    .filter { it != ImageFit.UNKNOWN }
                    .forEach { fit ->
                        FilterChip(
                            selected = image.fit == fit,
                            onClick = { onFitChange(fit) },
                            label = { Text(stringResource(fit.labelRes())) },
                            modifier = Modifier.testTag(ImageEditorTestTags.fit(fit)),
                        )
                    }
            }
            if (image.fit == ImageFit.UNKNOWN) {
                Text(
                    text = stringResource(R.string.image_editor_unknown_fit_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showInlineActions) {
            Text(
                text = stringResource(
                    R.string.image_editor_rotation_value,
                    image.rotationDegrees.roundToInt(),
                ),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = image.rotationDegrees.toFloat(),
                onValueChange = { onRotationChange(it.roundToInt().toDouble()) },
                valueRange = 0f..359f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ImageEditorTestTags.ROTATION),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onRotateLeft,
                    modifier = Modifier.testTag(ImageEditorTestTags.ROTATE_LEFT),
                ) {
                    Text(stringResource(R.string.image_editor_rotate_left))
                }
                TextButton(
                    onClick = onRotateRight,
                    modifier = Modifier.testTag(ImageEditorTestTags.ROTATE_RIGHT),
                ) {
                    Text(stringResource(R.string.image_editor_rotate_right))
                }
                TextButton(
                    onClick = onResetRotation,
                    modifier = Modifier.testTag(ImageEditorTestTags.RESET_ROTATION),
                ) {
                    Text(stringResource(R.string.image_editor_reset_rotation))
                }
            }
        }
        error?.let { failure ->
            Text(
                text = stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(ImageEditorTestTags.ERROR),
            )
        }
        if (showInlineActions) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(StudioSpacing.small)) {
                TextButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.testTag(ImageEditorTestTags.UNDO),
                ) {
                    Text(stringResource(R.string.editor_undo))
                }
                TextButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag(ImageEditorTestTags.REDO),
                ) {
                    Text(stringResource(R.string.editor_redo))
                }
                TextButton(
                    onClick = onLoadImageSample,
                    modifier = Modifier.testTag(ImageEditorTestTags.LOAD_IMAGE_SAMPLE),
                ) {
                    Text(stringResource(R.string.image_editor_load_image_sample))
                }
                TextButton(
                    onClick = onLoadFigureSample,
                    modifier = Modifier.testTag(ImageEditorTestTags.LOAD_FIGURE_SAMPLE),
                ) {
                    Text(stringResource(R.string.image_editor_load_figure_sample))
                }
            }
        }
    }

    if (showAssetPicker) {
        ImageAssetPickerSheet(
            assets = assets,
            selectedAssetId = image.assetId,
            onDismiss = { showAssetPicker = false },
            onSelect = { assetId ->
                showAssetPicker = false
                onSelectAsset(assetId)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageAssetPickerSheet(
    assets: List<ImageAssetOption>,
    selectedAssetId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        modifier = Modifier.testTag(ImageEditorTestTags.ASSET_PICKER),
    ) {
        ImageAssetPickerContent(
            assets = assets,
            selectedAssetId = selectedAssetId,
            onSelect = onSelect,
        )
    }
}

@Composable
internal fun ImageAssetPickerContent(
    assets: List<ImageAssetOption>,
    selectedAssetId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = StudioSpacing.content,
                end = StudioSpacing.content,
                bottom = StudioSpacing.extraLarge,
            ),
        verticalArrangement = Arrangement.spacedBy(StudioSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.image_editor_asset_picker_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Column(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(StudioSpacing.small),
        ) {
            assets.forEach { asset ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = asset.id == selectedAssetId,
                            role = Role.RadioButton,
                            onClick = { onSelect(asset.id) },
                        )
                        .padding(vertical = StudioSpacing.small)
                        .testTag(ImageEditorTestTags.asset(asset.id)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = asset.id == selectedAssetId,
                        onClick = null,
                    )
                    Column(modifier = Modifier.padding(start = StudioSpacing.small)) {
                        Text(
                            text = asset.id,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = asset.mediaType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                R.string.image_editor_asset_dimensions,
                                asset.widthPx,
                                asset.heightPx,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@StringRes
private fun ImageFit.labelRes(): Int = when (this) {
    ImageFit.CONTAIN -> R.string.image_editor_fit_contain
    ImageFit.COVER -> R.string.image_editor_fit_cover
    ImageFit.FILL -> R.string.image_editor_fit_fill
    ImageFit.NONE -> R.string.image_editor_fit_none
    ImageFit.UNKNOWN -> R.string.image_editor_fit_unknown
}

@StringRes
private fun ImageEditFailure.messageRes(): Int = when (this) {
    ImageEditFailure.BLANK_ASSET_ID -> R.string.image_error_blank_asset_id
    ImageEditFailure.UNKNOWN_ASSET -> R.string.image_error_unknown_asset
    ImageEditFailure.WRONG_KIND -> R.string.image_error_wrong_kind
    ImageEditFailure.INVALID_ROTATION -> R.string.image_error_invalid_rotation
}
