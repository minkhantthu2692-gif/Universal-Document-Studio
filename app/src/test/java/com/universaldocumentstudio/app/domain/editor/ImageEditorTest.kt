package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.Bounds
import com.universaldocumentstudio.app.domain.ir.Confidence
import com.universaldocumentstudio.app.domain.ir.ConfidenceField
import com.universaldocumentstudio.app.domain.ir.ConfidenceScale
import com.universaldocumentstudio.app.domain.ir.ConfidenceSource
import com.universaldocumentstudio.app.domain.ir.DocumentElement
import com.universaldocumentstudio.app.domain.ir.Editability
import com.universaldocumentstudio.app.domain.ir.ElementStyle
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.ir.EngineProvenance
import com.universaldocumentstudio.app.domain.ir.FigurePayload
import com.universaldocumentstudio.app.domain.ir.ImageFit
import com.universaldocumentstudio.app.domain.ir.ImagePayload
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import com.universaldocumentstudio.app.domain.ir.LengthUnit
import com.universaldocumentstudio.app.domain.ir.ProvenanceState
import com.universaldocumentstudio.app.domain.ir.SourceKind
import com.universaldocumentstudio.app.domain.ir.SourceMapping
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageEditorTest {
    private fun imageElement(
        image: ImagePayload? = defaultImagePayload(),
    ) = DocumentElement(
        id = "image-1",
        type = ElementType.IMAGE,
        parentId = "section-1",
        order = 2,
        layoutMode = LayoutMode.FIXED,
        bounds = Bounds(10.0, 20.0, 300.0, 200.0, LengthUnit.POINT),
        style = ElementStyle(reference = "Caption"),
        sourceMapping = SourceMapping(
            sourceKind = SourceKind.PDF,
            pageIndex = 3,
            packagePart = "page/3",
        ),
        confidence = Confidence.Reported(
            value = 0.82,
            scale = ConfidenceScale.PROBABILITY_0_1,
            source = ConfidenceSource.NATIVE,
        ),
        provenance = ProvenanceState.DETECTED,
        engine = EngineProvenance(engineId = "test-engine"),
        fieldConfidences = listOf(
            ConfidenceField("alt", Confidence.Unknown, isCritical = true),
        ),
        editability = Editability.PRESERVED,
        extensions = mapOf("keepElement" to JsonPrimitive("yes")),
        image = image,
    )

    private fun figureElement(
        figure: FigurePayload? = defaultFigurePayload(),
    ) = DocumentElement(
        id = "figure-1",
        type = ElementType.FIGURE,
        parentId = "section-1",
        order = 4,
        layoutMode = LayoutMode.FIXED,
        bounds = Bounds(0.0, 0.0, 400.0, 300.0, LengthUnit.POINT),
        sourceMapping = SourceMapping(sourceKind = SourceKind.DOCX, packagePart = "word/document.xml"),
        confidence = Confidence.Unknown,
        provenance = ProvenanceState.DETECTED,
        editability = Editability.NATIVE,
        extensions = mapOf("keepFigureElement" to JsonPrimitive("yes")),
        figure = figure,
    )

    private fun defaultImagePayload() = ImagePayload(
        assetId = "asset-1",
        altText = "Old alt",
        title = "Old title",
        fit = ImageFit.CONTAIN,
        rotationDegrees = 0.0,
        sourceBounds = Bounds(1.0, 2.0, 30.0, 40.0, LengthUnit.POINT),
        extensions = mapOf("keepImage" to JsonPrimitive("yes")),
    )

    private fun defaultFigurePayload() = FigurePayload(
        assetId = "asset-figure",
        caption = "Old caption",
        altText = "Old figure alt",
        rotationDegrees = 0.0,
        extensions = mapOf("keepFigure" to JsonPrimitive("yes")),
    )

    private fun mapped(element: DocumentElement): EditableImage =
        when (val outcome = DocumentIrImageEditor.fromElement(element)) {
            is ImageMappingOutcome.Success -> outcome.image
            is ImageMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun mappedImage(payload: ImagePayload): EditableImage =
        when (val outcome = DocumentIrImageEditor.fromImagePayload(payload)) {
            is ImageMappingOutcome.Success -> outcome.image
            is ImageMappingOutcome.Failure -> error("Expected success but got ${outcome.reason}")
        }

    private fun successImage(result: ImageEditResult): EditableImage =
        when (result) {
            is ImageEditResult.Success -> result.image
            is ImageEditResult.Failure -> error("Expected success but got ${result.reason}")
        }

    private fun successElement(result: ImageElementOutcome): DocumentElement =
        when (result) {
            is ImageElementOutcome.Success -> result.element
            is ImageElementOutcome.Failure -> error("Expected success but got ${result.reason}")
        }

    @Test
    fun `image payload maps to editable model and round trips unchanged`() {
        val payload = defaultImagePayload().copy(rotationDegrees = 450.0)
        val element = imageElement(payload)
        val image = mapped(element)

        assertEquals(EditableImageKind.IMAGE, image.kind)
        assertEquals("asset-1", image.assetId)
        assertEquals("Old alt", image.altText)
        assertEquals("Old title", image.title)
        assertEquals(ImageFit.CONTAIN, image.fit)
        assertEquals(90.0, image.rotationDegrees, 0.0)
        assertEquals(90.0, image.sourceRotationDegrees, 0.0)
        assertFalse(image.isEdited)

        val roundTripped = successElement(DocumentIrImageEditor.toElement(element, image))
        assertEquals(element, roundTripped)
    }

    @Test
    fun `figure payload maps and round trips unchanged`() {
        val payload = defaultFigurePayload().copy(rotationDegrees = -90.0)
        val element = figureElement(payload)
        val image = mapped(element)

        assertEquals(EditableImageKind.FIGURE, image.kind)
        assertEquals("asset-figure", image.assetId)
        assertEquals("Old figure alt", image.altText)
        assertEquals("Old caption", image.caption)
        assertEquals(270.0, image.rotationDegrees, 0.0)
        assertNull(image.title)
        assertFalse(image.isEdited)

        val roundTripped = successElement(DocumentIrImageEditor.toElement(element, image))
        assertEquals(element, roundTripped)
    }

    @Test
    fun `mapping returns typed failures for unsupported missing or invalid input`() {
        val paragraph = DocumentElement(
            id = "p",
            type = ElementType.PARAGRAPH,
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrImageEditor.fromElement(paragraph),
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.MISSING_IMAGE_PAYLOAD),
            DocumentIrImageEditor.fromElement(imageElement(image = null)),
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.MISSING_FIGURE_PAYLOAD),
            DocumentIrImageEditor.fromElement(figureElement(figure = null)),
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.BLANK_ASSET_ID),
            DocumentIrImageEditor.fromImagePayload(defaultImagePayload().copy(assetId = " ")),
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.INVALID_ROTATION),
            DocumentIrImageEditor.fromImagePayload(defaultImagePayload().copy(rotationDegrees = Double.NaN)),
        )
        assertEquals(
            ImageMappingOutcome.Failure(ImageMappingFailure.INVALID_ROTATION),
            DocumentIrImageEditor.fromElement(
                figureElement(defaultFigurePayload().copy(rotationDegrees = Double.POSITIVE_INFINITY)),
            ),
        )
    }

    @Test
    fun `toElement refuses kind mismatches unsupported types and invalid source rotation`() {
        val imageModel = mapped(imageElement())
        val figureModel = mapped(figureElement())

        assertEquals(
            ImageElementOutcome.Failure(ImageMappingFailure.ELEMENT_KIND_MISMATCH),
            DocumentIrImageEditor.toElement(figureElement(), imageModel),
        )
        assertEquals(
            ImageElementOutcome.Failure(ImageMappingFailure.ELEMENT_KIND_MISMATCH),
            DocumentIrImageEditor.toElement(imageElement(), figureModel),
        )
        assertEquals(
            ImageElementOutcome.Failure(ImageMappingFailure.UNSUPPORTED_ELEMENT_TYPE),
            DocumentIrImageEditor.toElement(
                DocumentElement(id = "p", type = ElementType.PARAGRAPH),
                imageModel,
            ),
        )
        val invalidSource = EditableImage(
            kind = EditableImageKind.IMAGE,
            assetId = "asset-1",
            rotationDegrees = 0.0,
            sourceImage = defaultImagePayload().copy(rotationDegrees = Double.NaN),
        )
        assertEquals(
            ImageElementOutcome.Failure(ImageMappingFailure.INVALID_ROTATION),
            DocumentIrImageEditor.toElement(imageElement(), invalidSource),
        )
    }

    @Test
    fun `alt text edit preserves element and payload metadata and clears to null`() {
        val element = imageElement()
        val image = mapped(element)
        val edited = successImage(image.withAltText("New alt"))
        assertTrue(edited.isEdited)

        val result = successElement(DocumentIrImageEditor.toElement(element, edited))
        assertEquals("New alt", result.image?.altText)
        assertEquals(element.id, result.id)
        assertEquals(element.type, result.type)
        assertEquals(element.parentId, result.parentId)
        assertEquals(element.order, result.order)
        assertEquals(element.layoutMode, result.layoutMode)
        assertEquals(element.bounds, result.bounds)
        assertEquals(element.style, result.style)
        assertEquals(element.sourceMapping, result.sourceMapping)
        assertEquals(element.confidence, result.confidence)
        assertEquals(element.provenance, result.provenance)
        assertEquals(element.engine, result.engine)
        assertEquals(element.fieldConfidences, result.fieldConfidences)
        assertEquals(element.editability, result.editability)
        assertEquals(element.extensions, result.extensions)
        assertEquals(element.image?.sourceBounds, result.image?.sourceBounds)
        assertEquals(element.image?.extensions, result.image?.extensions)
        assertEquals("Old alt", element.image?.altText)

        val cleared = successElement(
            DocumentIrImageEditor.toElement(element, successImage(edited.withAltText(""))),
        )
        assertNull(cleared.image?.altText)
    }

    @Test
    fun `title and fit belong to images while caption belongs to figures`() {
        val imageSourceElement = imageElement()
        val image = mapped(imageSourceElement)
        val figureSourceElement = figureElement()
        val figure = mapped(figureSourceElement)

        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.WRONG_KIND),
            figure.withTitle("Title"),
        )
        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.WRONG_KIND),
            figure.withFit(ImageFit.COVER),
        )
        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.WRONG_KIND),
            image.withCaption("Caption"),
        )

        val retitled = successImage(image.withTitle("New title"))
        assertEquals(
            "New title",
            successElement(DocumentIrImageEditor.toElement(imageSourceElement, retitled)).image?.title,
        )
        val clearedTitle = successImage(retitled.withTitle(""))
        assertNull(clearedTitle.title)
        assertNull(
            successElement(DocumentIrImageEditor.toElement(imageSourceElement, clearedTitle)).image?.title,
        )

        val fitted = successImage(image.withFit(ImageFit.COVER))
        assertEquals(
            ImageFit.COVER,
            successElement(DocumentIrImageEditor.toElement(imageSourceElement, fitted)).image?.fit,
        )

        val captioned = successImage(figure.withCaption("New caption"))
        assertEquals(
            "New caption",
            successElement(DocumentIrImageEditor.toElement(figureSourceElement, captioned)).figure?.caption,
        )
        val clearedCaption = successImage(captioned.withCaption(""))
        assertNull(clearedCaption.caption)

        assertSame(image, successImage(image.withTitle("Old title")))
        assertSame(image, successImage(image.withFit(ImageFit.CONTAIN)))
        assertSame(figure, successImage(figure.withCaption("Old caption")))
    }

    @Test
    fun `rotation edit normalizes angles and rejects non-finite values`() {
        val image = mapped(imageElement())
        val left = successImage(image.withRotation(-90.0))
        assertEquals(270.0, left.rotationDegrees, 0.0)
        assertEquals(0.0, left.sourceRotationDegrees, 0.0)

        val fullTurn = successImage(image.withRotation(360.0))
        assertEquals(0.0, fullTurn.rotationDegrees, 0.0)
        assertSame(image, fullTurn)

        val fractional = successImage(image.withRotation(725.5))
        assertEquals(5.5, fractional.rotationDegrees, 0.0)

        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.INVALID_ROTATION),
            image.withRotation(Double.NaN),
        )
        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.INVALID_ROTATION),
            image.withRotation(Double.NEGATIVE_INFINITY),
        )

        val element = imageElement()
        val rotated = successElement(DocumentIrImageEditor.toElement(element, left))
        assertEquals(270.0, rotated.image?.rotationDegrees ?: error("Missing image"), 0.0)

        val reset = successImage(left.withRotation(left.sourceRotationDegrees))
        assertEquals(0.0, reset.rotationDegrees, 0.0)
        assertSame(left, successImage(left.withRotation(270.0)))
    }

    @Test
    fun `asset selection validates against the known inventory`() {
        val image = mapped(imageElement())
        val known = setOf("asset-1", "asset-2")

        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.BLANK_ASSET_ID),
            image.withAsset(" ", known),
        )
        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.BLANK_ASSET_ID),
            image.withAsset("", emptySet()),
        )
        assertEquals(
            ImageEditResult.Failure(ImageEditFailure.UNKNOWN_ASSET),
            image.withAsset("missing", known),
        )
        assertSame(image, successImage(image.withAsset("asset-1", known)))

        val changed = successImage(image.withAsset("asset-2", known))
        assertEquals("asset-2", changed.assetId)
        val result = successElement(DocumentIrImageEditor.toElement(imageElement(), changed))
        assertEquals("asset-2", result.image?.assetId)
        assertEquals("Old alt", result.image?.altText)
        assertEquals("Old title", result.image?.title)
        assertEquals(ImageFit.CONTAIN, result.image?.fit)
        assertEquals("asset-1", image.assetId)
    }

    @Test
    fun `nullable metadata round trips exactly without inventing values`() {
        val imagePayload = defaultImagePayload().copy(
            altText = null,
            title = null,
            fit = ImageFit.UNKNOWN,
            rotationDegrees = -90.0,
        )
        val imageModel = mappedImage(imagePayload)
        assertEquals("", imageModel.altText)
        assertNull(imageModel.title)
        assertEquals(ImageFit.UNKNOWN, imageModel.fit)
        assertEquals(270.0, imageModel.rotationDegrees, 0.0)
        assertFalse(imageModel.isEdited)
        assertEquals(
            imageElement(imagePayload),
            successElement(DocumentIrImageEditor.toElement(imageElement(imagePayload), imageModel)),
        )

        val figurePayload = defaultFigurePayload().copy(
            caption = null,
            altText = null,
            rotationDegrees = 720.0,
        )
        val figureElement = figureElement(figurePayload)
        val figureModel = mapped(figureElement)
        assertNull(figureModel.caption)
        assertEquals("", figureModel.altText)
        assertEquals(0.0, figureModel.rotationDegrees, 0.0)
        assertEquals(
            figureElement,
            successElement(DocumentIrImageEditor.toElement(figureElement, figureModel)),
        )
    }

    @Test
    fun `empty source alt text is preserved when unchanged`() {
        val payload = defaultImagePayload().copy(altText = "")
        val element = imageElement(payload)
        val image = mapped(element)
        assertEquals("", image.altText)
        assertEquals(
            element,
            successElement(DocumentIrImageEditor.toElement(element, image)),
        )
    }

    @Test
    fun `history supports bounded undo redo and reset`() {
        val image = mapped(imageElement())
        val history = ImageEditorHistory(image, limit = 2)
        val first = successImage(image.withAltText("First"))
        val second = successImage(first.withRotation(90.0))

        assertEquals(image, history.current)
        history.record(first)
        history.record(second)
        assertTrue(history.canUndo)
        assertEquals(first, history.undo())
        assertEquals(image, history.undo())
        assertNull(history.undo())
        assertEquals(first, history.redo())
        assertEquals(second, history.redo())
        assertNull(history.redo())
        history.reset(image)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertEquals(image, history.current)
    }
}
