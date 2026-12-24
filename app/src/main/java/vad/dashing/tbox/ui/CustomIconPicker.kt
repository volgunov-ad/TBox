package vad.dashing.tbox.ui

import android.content.Context
import android.content.Intent
import vad.dashing.tbox.CustomIconImport

internal fun canOpenCustomIconPicker(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, CustomIconImport.PICKER_MIME_TYPES)
    }
    if (intent.resolveActivity(context.packageManager) != null) return true
    val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, CustomIconImport.PICKER_MIME_TYPES)
    }
    return fallback.resolveActivity(context.packageManager) != null
}
