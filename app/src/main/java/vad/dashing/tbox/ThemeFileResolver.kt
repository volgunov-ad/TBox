package vad.dashing.tbox

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import vad.dashing.tbox.utils.readBytesAtMost
import java.io.File

object ThemeFileResolver {

    fun isAccessible(context: Context, uriString: String): Boolean {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            when (val uri = trimmed.toUri()) {
                is Uri -> when (uri.scheme) {
                    "file" -> {
                        val path = uri.path ?: return@runCatching false
                        val file = File(path)
                        file.exists() && file.isFile
                    }
                    "content" -> {
                        context.contentResolver.openInputStream(uri)?.use { true } ?: false
                    }
                    else -> false
                }
            }
        }.getOrDefault(false)
    }

    fun displayName(uriString: String): String {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = trimmed.toUri()
            uri.lastPathSegment ?: trimmed
        }.getOrDefault(trimmed)
    }

    fun openBytes(context: Context, uriString: String): ByteArray? {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val uri = trimmed.toUri()
            when (uri.scheme) {
                "file" -> File(uri.path ?: return@runCatching null).takeIf { it.isFile }
                    ?.readBytesAtMost(ThemeBundleExport.MAX_BUNDLE_FILE_BYTES)
                "content" -> context.contentResolver.openInputStream(uri)?.use {
                    it.readBytesAtMost(ThemeBundleExport.MAX_BUNDLE_FILE_BYTES)
                }
                else -> null
            }
        }.getOrNull()
    }
}
