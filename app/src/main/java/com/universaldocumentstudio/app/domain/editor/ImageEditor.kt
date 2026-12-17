package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload

/** Which Document IR payload an editable figure/image is backed by. */
enum class EditableImageKind { IMAGE, FIGURE }

/** Typed failures for editable figure/image operations. */
enum class ImageEditFailure {
    BLANK_ASSET_ID,
    UNKNOWN_ASSET,
    WRONG_KIND,
    INVALID_ROTATION,
}

sealed interface ImageEditResult {
    data class Success(val image: EditableImage) : ImageEditResult

    data class Failure(val reason: ImageEditFailure) : ImageEditResult
}

/**
 * Compose-free editable figure/image model mapped from Document IR.
 *
 * The model is in-memory only. It carries the original payload so unedited values, source bounds,
 * extensions, source mappings and confidence survive a round trip unchanged. A figure exposes a
 * caption; an image exposes a title and a fit mode. Rotation is normalized into [0, 360) for
 * editing, while the original rotation value is written back unchanged when the user did not rotate
 * the asset. Nothing is fabricated: a blank asset reference or non-finite rotation is rejected.
 */
data class EditableImage(
    val kind: EditableImageKind,
    val assetId: String,
    val altText: String = "",
    val title: String? = null,
    val caption: String? = null,
    val fit: ImageFit = ImageFit.CONTAIN,
    val rotationDegrees: Double = 0.0,
    val sourceImage: ImagePayload? = null,
    val sourceFigure: FigurePayload? = null,
) {
    init {
        require(assetId.isNotBlank()) { "assetId must not be blank" }
        require(rotationDegrees.isFinite()) { "rotationDegrees must be finite" }
        require(rotationDegrees >= 0.0 && rotationDegrees < 360.0) {
            "rotationDegrees must be normalized into 0.0..<360.0"
        }
        when (kind) {
            EditableImageKind.IMAGE -> require(sourceImage != null && sourceFigure == null) {
                "an image editor value requires an image source payload"
            }

            EditableImageKind.FIGURE -> require(sourceFigure != null && sourceImage == null) {
                "a figure editor value requires a figure source payload"
            }
        }
    }

    /** Rotation as stored in the original payload, normalized for comparison with [rotationDegrees]. */
    val sourceRotationDegrees: Double
        get() = when (kind) {
            EditableImageKind.IMAGE -> normalizeRotationDegrees(sourceImage?.rotationDegrees ?: 0.0)
            EditableImageKind.FIGURE -> normalizeRotationDegrees(sourceFigure?.rotationDegrees ?: 0.0)
        }

    val isEdited: Boolean
        get() = when (kind) {
            EditableImageKind.IMAGE -> {
                val source = sourceImage ?: return false
                assetId != source.assetId ||
                    altText != source.altText.orEmpty() ||
                    title != source.title ||
                    fit != source.fit ||
                    rotationDegrees != sourceRotationDegrees
            }

            EditableImageKind.FIGURE -> {
                val source = sourceFigure ?: return false
                assetId != source.assetId ||
                    altText != source.altText.orEmpty() ||
                    caption != source.caption ||
                    rotationDegrees != sourceRotationDegrees
            }
        }

    fun withAltText(text: String): ImageEditResult {
        if (text == altText) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(altText = text))
    }

    /** Sets or clears the image title. Figures use [withCaption] instead. */
    fun withTitle(title: String?): ImageEditResult {
        if (kind != EditableImageKind.IMAGE) {
            return ImageEditResult.Failure(ImageEditFailure.WRONG_KIND)
        }
        val normalized = title?.takeIf { it.isNotEmpty() }
        if (normalized == this.title) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(title = normalized))
    }

    /** Sets or clears the figure caption. Images use [withTitle] instead. */
    fun withCaption(caption: String?): ImageEditResult {
        if (kind != EditableImageKind.FIGURE) {
            return ImageEditResult.Failure(ImageEditFailure.WRONG_KIND)
        }
        val normalized = caption?.takeIf { it.isNotEmpty() }
        if (normalized == this.caption) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(caption = normalized))
    }

    /** Sets the image fit mode. Figures have no fit mode in Document IR. */
    fun withFit(fit: ImageFit): ImageEditResult {
        if (kind != EditableImageKind.IMAGE) {
            return ImageEditResult.Failure(ImageEditFailure.WRONG_KIND)
        }
        if (fit == this.fit) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(fit = fit))
    }

    /** Rotates the asset, normalizing finite values into [0, 360). */
    fun withRotation(degrees: Double): ImageEditResult {
        if (!degrees.isFinite()) return ImageEditResult.Failure(ImageEditFailure.INVALID_ROTATION)
        val normalized = normalizeRotationDegrees(degrees)
        if (normalized == rotationDegrees) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(rotationDegrees = normalized))
    }

    /**
     * Replaces the referenced asset. [knownAssetIds] is the caller's document asset inventory; an
     * id outside it is refused instead of silently pointing at a missing asset.
     */
    fun withAsset(assetId: String, knownAssetIds: Set<String>): ImageEditResult {
        if (assetId.isBlank()) return ImageEditResult.Failure(ImageEditFailure.BLANK_ASSET_ID)
        if (assetId !in knownAssetIds) return ImageEditResult.Failure(ImageEditFailure.UNKNOWN_ASSET)
        if (assetId == this.assetId) return ImageEditResult.Success(this)
        return ImageEditResult.Success(copy(assetId = assetId))
    }

    companion object {
        fun normalizeRotationDegrees(degrees: Double): Double {
            require(degrees.isFinite()) { "rotationDegrees must be finite" }
            val normalized = ((degrees % 360.0) + 360.0) % 360.0
            return if (normalized == 0.0) 0.0 else normalized
        }
    }
}

/** Bounded in-memory command history for this editor. P3.9 shared engine; autosave is separate. */
class ImageEditorHistory(
    initial: EditableImage,
    limit: Int = 100,
) {
    private val history = CommandHistory(initial, limit = limit)

    val current: EditableImage get() = history.current
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo
    val undoDepth: Int get() = history.undoDepth
    val redoDepth: Int get() = history.redoDepth

    fun record(
        next: EditableImage,
        coalesceKey: String? = null,
        timestampMillis: Long = 0L,
    ): EditableImage = history.record(next, coalesceKey, timestampMillis)

    fun undo(): EditableImage? = history.undo()

    fun redo(): EditableImage? = history.redo()

    fun reset(state: EditableImage): EditableImage = history.reset(state)
}
