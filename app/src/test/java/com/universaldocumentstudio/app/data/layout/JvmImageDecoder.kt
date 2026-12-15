package com.universaldocumentstudio.app.data.layout

import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException

/** Host-JVM decoder used only by tests so the production engine runs on the committed corpus. */
internal class JvmImageDecoder : LayoutImageDecoder {
    override fun probeDimensions(file: File): LayoutImageDimensions? {
        return try {
            val image: BufferedImage = ImageIO.read(file) ?: return null
            if (image.width <= 0 || image.height <= 0) return null
            LayoutImageDimensions(image.width, image.height)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): LayoutRaster? {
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
                    val value = (77 * red + 150 * green + 29 * blue) shr 8
                    luma[base + x] = value.toByte()
                }
            }
            LayoutRaster(width, height, luma)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

/** Test decoder returning a programmed raster regardless of file bytes. */
internal class InMemoryLayoutImageDecoder(
    private val raster: LayoutRaster,
) : LayoutImageDecoder {
    override fun probeDimensions(file: File): LayoutImageDimensions =
        LayoutImageDimensions(raster.width, raster.height)

    override fun decodeLuma(file: File, checkCancellation: () -> Unit): LayoutRaster {
        checkCancellation()
        return raster
    }
}

internal fun layoutCorpusDirectory(): File? {
    var current: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
    while (current != null) {
        val candidate = File(current, "tools/layout_spike/corpus")
        if (File(candidate, "metadata.json").isFile) return candidate
        current = current.parentFile
    }
    return null
}

internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
