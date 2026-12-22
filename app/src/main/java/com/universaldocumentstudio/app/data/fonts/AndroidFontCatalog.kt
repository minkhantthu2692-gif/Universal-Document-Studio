package com.universaldocumentstudio.app.data.fonts

import android.content.ContentResolver
import android.content.Context
import android.graphics.fonts.Font
import android.graphics.fonts.FontStyle
import android.graphics.fonts.SystemFonts
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.fonts.FontCatalog
import com.universaldocumentstudio.app.domain.fonts.FontCatalogFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontCatalogResult
import com.universaldocumentstudio.app.domain.fonts.FontCatalogSnapshot
import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontImportFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontImportResult
import com.universaldocumentstudio.app.domain.fonts.FontRemoveResult
import com.universaldocumentstudio.app.domain.fonts.FontSource
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SystemFontSnapshot(
    val fonts: List<FontDescriptor>,
    val available: Boolean,
)

fun interface SystemFontSource {
    fun load(): SystemFontSnapshot
}

class AndroidSystemFontSource : SystemFontSource {
    override fun load(): SystemFontSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return SystemFontSnapshot(emptyList(), available = false)
        }
        return try {
            loadOnQ()
        } catch (_: RuntimeException) {
            SystemFontSnapshot(emptyList(), available = false)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun loadOnQ(): SystemFontSnapshot {
        val seen = mutableSetOf<String>()
        val fonts = SystemFonts.getAvailableFonts().mapNotNull { font ->
            val descriptor = font.toDescriptor()
            if (descriptor == null || !seen.add(descriptor.id)) return@mapNotNull null
            descriptor
        }.sortedWith(
            compareBy<FontDescriptor> { it.familyName.orEmpty().lowercase() }
                .thenBy { it.weight ?: 0 }
                .thenBy { it.italic == true }
                .thenBy { it.id },
        )
        return SystemFontSnapshot(fonts, available = true)
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun Font.toDescriptor(): FontDescriptor? {
    val file = try {
        this.file
    } catch (_: RuntimeException) {
        null
    } ?: return null
    val stem = file.nameWithoutExtension.trim()
    if (stem.isEmpty()) return null
    val label = stem.substringBeforeLast('-').takeIf { it.isNotBlank() } ?: stem
    val style = this.style
    val weight = style.weight
    val italic = style.slant == FontStyle.FONT_SLANT_ITALIC
    val styleLabel = when {
        italic && weight >= 700 -> "Bold Italic"
        italic -> "Italic"
        weight >= 700 -> "Bold"
        else -> "Regular"
    }
    return FontDescriptor(
        id = systemFontId(this),
        displayName = "$label $styleLabel".take(FontDescriptor.MAX_DISPLAY_NAME_LENGTH),
        familyName = label.take(FontDescriptor.MAX_FIELD_LENGTH),
        styleName = styleLabel,
        source = FontSource.SYSTEM,
        format = FontFormat.UNKNOWN,
        weight = weight.takeIf {
            it in FontDescriptor.MIN_FONT_WEIGHT..FontDescriptor.MAX_FONT_WEIGHT
        },
        italic = italic,
        embeddingPermission = FontEmbeddingPermission.RESTRICTED,
        canRemove = false,
    )
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun systemFontId(font: Font): String {
    val style = font.style
    val fileKey = font.file?.name ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        "source:${font.sourceIdentifier}"
    } else {
        "style:${style.weight}|${style.slant}"
    }
    val key = "$fileKey|${font.ttcIndex}|${style.weight}|" +
        "${style.slant == FontStyle.FONT_SLANT_ITALIC}"
    return "system:${ImportedFontLibrary.sha256(key.toByteArray(Charsets.UTF_8))}"
}

object AndroidSystemFontFiles {
    fun resolve(fontId: String): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (!fontId.startsWith("system:")) return null
        return try {
            resolveOnQ(fontId)
        } catch (_: RuntimeException) {
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun resolveOnQ(fontId: String): File? =
        SystemFonts.getAvailableFonts()
            .firstOrNull { systemFontId(it) == fontId }
            ?.file
            ?.takeIf { it.isFile }
}

object ImportedFontFiles {
    const val DIRECTORY_PATH = "fonts/imported"
    const val ID_PREFIX = ImportedFontLibrary.IMPORTED_ID_PREFIX
    private val FILENAME = Regex("^[0-9a-f]{64}\\.(ttf|otf)$")

    fun directory(filesRoot: File): File = File(filesRoot, DIRECTORY_PATH)

    fun resolve(filesRoot: File, fontId: String): File? {
        if (!fontId.startsWith(ID_PREFIX)) return null
        val filename = fontId.removePrefix(ID_PREFIX)
        if (!FILENAME.matches(filename)) return null
        val directory = directory(filesRoot)
        val file = File(directory, filename)
        return file.takeIf { it.isFile }
    }
}

class AndroidFontCatalog(
    context: Context,
    private val importedLibrary: ImportedFontLibrary = ImportedFontLibrary(
        ImportedFontFiles.directory(context.applicationContext.filesDir),
    ),
    private val systemFontSource: SystemFontSource = AndroidSystemFontSource(),
    private val contentResolver: ContentResolver = context.applicationContext.contentResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FontCatalog {
    override suspend fun list(): FontCatalogResult = withContext(ioDispatcher) {
        val librarySnapshot = try {
            importedLibrary.list()
        } catch (_: IOException) {
            return@withContext FontCatalogResult.Failure(FontCatalogFailureReason.UNAVAILABLE)
        } catch (_: SecurityException) {
            return@withContext FontCatalogResult.Failure(FontCatalogFailureReason.UNAVAILABLE)
        }
        val systemSnapshot = try {
            systemFontSource.load()
        } catch (_: RuntimeException) {
            SystemFontSnapshot(emptyList(), available = false)
        }
        FontCatalogResult.Success(
            FontCatalogSnapshot(
                fonts = BuiltInPlatformFonts.all + librarySnapshot.fonts + systemSnapshot.fonts,
                systemFontsAvailable = systemSnapshot.available,
                skippedImportedFiles = librarySnapshot.skippedFiles,
            ),
        )
    }

    override suspend fun importFont(uri: String): FontImportResult {
        if (uri.isBlank()) {
            return FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }
        val parsed = try {
            uri.toUri()
        } catch (_: RuntimeException) {
            return FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }
        if (!"content".equals(parsed.scheme, ignoreCase = true)) {
            return FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }
        return try {
            importedLibrary.importStream { contentResolver.openInputStream(parsed) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: RuntimeException) {
            FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }
    }

    override suspend fun removeFont(fontId: String): FontRemoveResult =
        importedLibrary.remove(fontId)
}
