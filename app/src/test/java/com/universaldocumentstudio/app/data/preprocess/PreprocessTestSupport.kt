package com.universaldocumentstudio.app.data.preprocess

import com.universaldocumentstudio.app.domain.preprocess.GrayscaleImage
import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Host-JVM decoder used only by tests so production engines run on the committed corpus. */
internal class JvmPreprocessImageDecoder : PreprocessImageDecoder {
    override fun probeDimensions(file: File): PreprocessImageDimensions? {
        return try {
            val image: BufferedImage = ImageIO.read(file) ?: return null
            if (image.width <= 0 || image.height <= 0) return null
            PreprocessImageDimensions(image.width, image.height)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): GrayscaleImage? {
        return try {
            checkCancellation()
            val image: BufferedImage = ImageIO.read(file) ?: return null
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return null
            val luma = ByteArray(width * height)
            val row = IntArray(width)
            for (y in 0 until height) {
                if (y and 63 == 0) checkCancellation()
                image.getRGB(0, y, width, 1, row, 0, width)
                val base = y * width
                for (x in 0 until width) {
                    val color = row[x]
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    luma[base + x] = ((red * 299 + green * 587 + blue * 114) / 1000).toByte()
                }
            }
            GrayscaleImage.ofBytes(width, height, luma)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }
}

/** Test decoder returning a programmed raster regardless of file bytes. */
internal class InMemoryPreprocessImageDecoder(
    private val image: GrayscaleImage,
) : PreprocessImageDecoder {
    override fun probeDimensions(file: File): PreprocessImageDimensions =
        PreprocessImageDimensions(image.width, image.height)

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): GrayscaleImage {
        checkCancellation()
        return image
    }
}

internal data class PreprocessCorpusSample(
    val id: String,
    val imageFile: File,
    val degradation: String,
    val width: Int,
    val height: Int,
)

internal fun preprocessCorpusDirectory(): File? {
    var current: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
    while (current != null) {
        val candidate = File(current, "tools/preprocess_spike/corpus")
        if (File(candidate, "metadata.json").isFile) return candidate
        current = current.parentFile
    }
    return null
}

internal fun loadPreprocessCorpus(): List<PreprocessCorpusSample>? {
    val directory = preprocessCorpusDirectory() ?: return null
    val metadata: JsonObject =
        Json.parseToJsonElement(File(directory, "metadata.json").readText()).jsonObject
    return metadata.getValue("samples").jsonArray.map { element ->
        val sample = element.jsonObject
        PreprocessCorpusSample(
            id = sample.getValue("id").jsonPrimitive.content,
            imageFile = File(directory, sample.getValue("image").jsonPrimitive.content),
            degradation = sample.getValue("degradation").jsonPrimitive.content,
            width = sample.getValue("width").jsonPrimitive.int,
            height = sample.getValue("height").jsonPrimitive.int,
        )
    }
}

internal fun preprocessSha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().toHex()
}

internal fun sha256HexBytes(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

private fun ByteArray.toHex(): String {
    val builder = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xFF
        builder.append("0123456789abcdef"[value ushr 4])
        builder.append("0123456789abcdef"[value and 0x0F])
    }
    return builder.toString()
}
