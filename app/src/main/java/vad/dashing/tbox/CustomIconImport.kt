package vad.dashing.tbox

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import vad.dashing.tbox.utils.SizeLimitExceededException
import vad.dashing.tbox.utils.readBytesAtMost
import java.io.File

/**
 * Reads a user-picked icon (raster or restricted XML) and writes a bitmap file
 * that the existing [BitmapFactory] display path can load.
 */
internal object CustomIconImport {

    val PICKER_MIME_TYPES: Array<String> = arrayOf(
        "image/*",
        "text/xml",
        "application/xml",
    )

    fun importFromUri(
        context: Context,
        sourceUri: Uri,
        dest: File,
        maxEdgePx: Int,
        maxBytes: Long,
    ): SetLauncherAppCustomIconResult {
        val bytes = try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                input.readBytesAtMost(maxBytes)
            }
        } catch (_: SizeLimitExceededException) {
            return SetLauncherAppCustomIconResult.CopyFailed
        } catch (_: Exception) {
            return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        } ?: return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        if (bytes.isEmpty()) return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        return importBytes(bytes, dest, maxEdgePx, maxBytes)
    }

    fun importBytes(
        bytes: ByteArray,
        dest: File,
        maxEdgePx: Int,
        maxBytes: Long,
    ): SetLauncherAppCustomIconResult {
        if (bytes.size.toLong() > maxBytes) return SetLauncherAppCustomIconResult.CopyFailed
        dest.parentFile?.mkdirs()
        return if (CustomIconXml.looksLikeXml(bytes)) {
            importXml(bytes, dest, maxEdgePx, maxBytes)
        } else {
            importRaster(bytes, dest, maxEdgePx, maxBytes)
        }
    }

    /**
     * If [file] holds restricted icon XML, replace it with a PNG raster.
     * Invalid XML is deleted so the built-in / system icon remains.
     */
    fun rasterizeStoredXmlIfNeeded(
        file: File,
        maxEdgePx: Int,
        maxBytes: Long = UiIconPaths.MAX_BYTES,
    ): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        if (!CustomIconXml.looksLikeXml(bytes)) return false
        val tmp = File(file.parentFile, "${file.name}.xmlpng.tmp")
        val result = importXml(bytes, tmp, maxEdgePx, maxBytes)
        if (result != SetLauncherAppCustomIconResult.Success) {
            tmp.delete()
            file.delete()
            return false
        }
        if (!tmp.renameTo(file)) {
            tmp.inputStream().use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            tmp.delete()
        }
        return true
    }

    fun normalizeThemeIconAssetName(fileName: String): String {
        val trimmed = fileName.trim()
        val lower = trimmed.lowercase()
        val suffixes = listOf(".png", ".webp", ".jpg", ".jpeg", ".xml")
        for (suffix in suffixes) {
            if (lower.endsWith(suffix)) {
                return trimmed.dropLast(suffix.length)
            }
        }
        return trimmed
    }

    private fun importXml(
        bytes: ByteArray,
        dest: File,
        maxEdgePx: Int,
        maxBytes: Long,
    ): SetLauncherAppCustomIconResult {
        val validated = CustomIconXml.validate(bytes)
        val drawable = (validated as? CustomIconXml.Result.Ok)?.drawable
            ?: return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        val bitmap = CustomIconXmlRasterizer.rasterize(drawable, maxEdgePx)
            ?: return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        return try {
            if (bitmap.width > maxEdgePx || bitmap.height > maxEdgePx) {
                SetLauncherAppCustomIconResult.DimensionsTooLarge
            } else if (!CustomIconPngWriter.write(bitmap, dest, maxBytes)) {
                dest.delete()
                SetLauncherAppCustomIconResult.CopyFailed
            } else {
                SetLauncherAppCustomIconResult.Success
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun importRaster(
        bytes: ByteArray,
        dest: File,
        maxEdgePx: Int,
        maxBytes: Long,
    ): SetLauncherAppCustomIconResult {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        }
        if (bounds.outWidth > maxEdgePx || bounds.outHeight > maxEdgePx) {
            return SetLauncherAppCustomIconResult.DimensionsTooLarge
        }
        val written = runCatching {
            dest.writeBytes(bytes)
            dest.exists() && dest.length() > 0L && dest.length() <= maxBytes
        }.getOrElse {
            dest.delete()
            false
        }
        if (!written) {
            dest.delete()
            return SetLauncherAppCustomIconResult.CopyFailed
        }
        val decoded = BitmapFactory.decodeFile(dest.absolutePath)
        if (decoded == null) {
            dest.delete()
            return SetLauncherAppCustomIconResult.NotImageOrUnreadable
        }
        decoded.recycle()
        return SetLauncherAppCustomIconResult.Success
    }
}
