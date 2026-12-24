package vad.dashing.tbox.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import vad.dashing.tbox.CustomIconImport

internal enum class CustomIconPickerAction {
    OpenDocument,
    GetContent,
}

internal fun customIconOpenDocumentIntent(
    mimeTypes: Array<String> = CustomIconImport.PICKER_MIME_TYPES,
): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "*/*"
    putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
}

internal fun customIconGetContentIntent(
    mimeTypes: Array<String> = CustomIconImport.PICKER_MIME_TYPES,
): Intent = Intent(Intent.ACTION_GET_CONTENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = if (mimeTypes.size == 1) mimeTypes[0] else "*/*"
    putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
}

internal fun resolveCustomIconPickerAction(
    packageManager: PackageManager,
    mimeTypes: Array<String> = CustomIconImport.PICKER_MIME_TYPES,
): CustomIconPickerAction? {
    if (customIconOpenDocumentIntent(mimeTypes).resolveActivity(packageManager) != null) {
        return CustomIconPickerAction.OpenDocument
    }
    if (customIconGetContentIntent(mimeTypes).resolveActivity(packageManager) != null) {
        return CustomIconPickerAction.GetContent
    }
    return null
}

internal fun canOpenCustomIconPicker(context: Context): Boolean =
    resolveCustomIconPickerAction(context.packageManager) != null

internal fun launchCustomIconPicker(
    context: Context,
    launcher: ActivityResultLauncher<Array<String>>,
    mimeTypes: Array<String> = CustomIconImport.PICKER_MIME_TYPES,
): Boolean {
    if (!canOpenCustomIconPicker(context)) return false
    return try {
        launcher.launch(mimeTypes)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * Opens the system file picker the head unit can actually handle:
 * [Intent.ACTION_OPEN_DOCUMENT] when a handler exists, otherwise
 * [Intent.ACTION_GET_CONTENT].
 */
internal class CustomIconPickerContract : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return when (resolveCustomIconPickerAction(context.packageManager, input)) {
            CustomIconPickerAction.GetContent -> customIconGetContentIntent(input)
            CustomIconPickerAction.OpenDocument,
            null,
            -> customIconOpenDocumentIntent(input)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == Activity.RESULT_OK) intent?.data else null
    }
}
