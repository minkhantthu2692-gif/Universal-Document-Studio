package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.ImagePayload

/** Typed outcomes of mapping a Document IR image/figure element into the editable model. */
enum class ImageMappingFailure {
    UNSUPPORTED_ELEMENT_TYPE,
    MISSING_IMAGE_PAYLOAD,
    MISSING_FIGURE_PAYLOAD,
    ELEMENT_KIND_MISMATCH,
    BLANK_ASSET_ID,
    INVALID_ROTATION,
}

sealed interface ImageMappingOutcome {
    data class Success(val image: EditableImage) : ImageMappingOutcome

    data class Failure(val reason: ImageMappingFailure) : ImageMappingOutcome
}

sealed interface ImageElementOutcome {
    data class Success(val element: DocumentElement) : ImageElementOutcome

    data class Failure(val reason: ImageMappingFailure) : ImageElementOutcome
}

/**
 * Maps Document IR image and figure elements to the editable model and back without mutating the
 * source element.
 *
 * Mapping never invents alt text, titles, captions, fit modes, rotations or asset references. The
 * source payload is retained so unedited values round-trip exactly, including source bounds,
 * extensions, source mappings and confidence. Only the fields the user actually changed are
 * rewritten when the element is produced again.
 */
object DocumentIrImageEditor {
    fun fromElement(element: DocumentElement): ImageMappingOutcome {
        return when (element.type) {
        ElementType.IMAGE -> {
            val payload = element.image
                ?: return ImageMappingOutcome.Failure(ImageMappingFailure.MISSING_IMAGE_PAYLOAD)
            if (payload.assetId.isBlank()) {
                return ImageMappingOutcome.Failure(ImageMappingFailure.BLANK_ASSET_ID)
            }
            if (!payload.rotationDegrees.isFinite()) {
                return ImageMappingOutcome.Failure(ImageMappingFailure.INVALID_ROTATION)
            }
            ImageMappingOutcome.Success(
                EditableImage(
                    kind = EditableImageKind.IMAGE,
                    assetId = payload.assetId,
                    altText = payload.altText.orEmpty(),
                    title = payload.title,
                    fit = payload.fit,
                    rotationDegrees = EditableImage.normalizeRotationDegrees(payload.rotationDegrees),
                    sourceImage = payload,
                ),
            )
        }

        ElementType.FIGURE -> {
            val payload = element.figure
                ?: return ImageMappingOutcome.Failure(ImageMappingFailure.MISSING_FIGURE_PAYLOAD)
            if (payload.assetId.isBlank()) {
                return ImageMappingOutcome.Failure(ImageMappingFailure.BLANK_ASSET_ID)
            }
            if (!payload.rotationDegrees.isFinite()) {
                return ImageMappingOutcome.Failure(ImageMappingFailure.INVALID_ROTATION)
            }
            ImageMappingOutcome.Success(
                EditableImage(
                    kind = EditableImageKind.FIGURE,
                    assetId = payload.assetId,
                    altText = payload.altText.orEmpty(),
                    caption = payload.caption,
                    rotationDegrees = EditableImage.normalizeRotationDegrees(payload.rotationDegrees),
                    sourceFigure = payload,
                ),
            )
        }

        else -> ImageMappingOutcome.Failure(ImageMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
    }

    fun toElement(element: DocumentElement, image: EditableImage): ImageElementOutcome {
        return when (element.type) {
            ElementType.IMAGE -> {
                if (image.kind != EditableImageKind.IMAGE) {
                    return ImageElementOutcome.Failure(ImageMappingFailure.ELEMENT_KIND_MISMATCH)
                }
                val source = image.sourceImage
                    ?: return ImageElementOutcome.Failure(ImageMappingFailure.MISSING_IMAGE_PAYLOAD)
                if (!source.rotationDegrees.isFinite()) {
                    return ImageElementOutcome.Failure(ImageMappingFailure.INVALID_ROTATION)
                }
                val sourceRotation = EditableImage.normalizeRotationDegrees(source.rotationDegrees)
                val rotation = if (image.rotationDegrees == sourceRotation) {
                    source.rotationDegrees
                } else {
                    image.rotationDegrees
                }
                val altText = when {
                    image.altText == source.altText.orEmpty() -> source.altText
                    image.altText.isEmpty() -> null
                    else -> image.altText
                }
                val title = when {
                    image.title == source.title -> source.title
                    else -> image.title?.takeIf { it.isNotEmpty() }
                }
                val payload = source.copy(
                    assetId = image.assetId,
                    altText = altText,
                    title = title,
                    fit = image.fit,
                    rotationDegrees = rotation,
                )
                ImageElementOutcome.Success(element.copy(image = payload))
            }

            ElementType.FIGURE -> {
                if (image.kind != EditableImageKind.FIGURE) {
                    return ImageElementOutcome.Failure(ImageMappingFailure.ELEMENT_KIND_MISMATCH)
                }
                val source = image.sourceFigure
                    ?: return ImageElementOutcome.Failure(ImageMappingFailure.MISSING_FIGURE_PAYLOAD)
                if (!source.rotationDegrees.isFinite()) {
                    return ImageElementOutcome.Failure(ImageMappingFailure.INVALID_ROTATION)
                }
                val sourceRotation = EditableImage.normalizeRotationDegrees(source.rotationDegrees)
                val rotation = if (image.rotationDegrees == sourceRotation) {
                    source.rotationDegrees
                } else {
                    image.rotationDegrees
                }
                val altText = when {
                    image.altText == source.altText.orEmpty() -> source.altText
                    image.altText.isEmpty() -> null
                    else -> image.altText
                }
                val caption = when {
                    image.caption == source.caption -> source.caption
                    else -> image.caption?.takeIf { it.isNotEmpty() }
                }
                val payload = source.copy(
                    assetId = image.assetId,
                    caption = caption,
                    altText = altText,
                    rotationDegrees = rotation,
                )
                ImageElementOutcome.Success(element.copy(figure = payload))
            }

            else -> ImageElementOutcome.Failure(ImageMappingFailure.UNSUPPORTED_ELEMENT_TYPE)
        }
    }

    /** Convenience mapping used by callers that already hold a payload rather than an element. */
    fun fromImagePayload(payload: ImagePayload): ImageMappingOutcome =
        fromElement(
            DocumentElement(
                id = "image",
                type = ElementType.IMAGE,
                image = payload,
            ),
        )

    fun fromFigurePayload(payload: FigurePayload): ImageMappingOutcome =
        fromElement(
            DocumentElement(
                id = "figure",
                type = ElementType.FIGURE,
                figure = payload,
            ),
        )
}
