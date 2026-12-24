package vad.dashing.tbox.ui

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vad.dashing.tbox.CustomIconImport

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CustomIconPickerTest {

    private val mimeTypes = CustomIconImport.PICKER_MIME_TYPES

    @Test
    fun prefersOpenDocumentWhenHandlerExists() {
        val context = RuntimeEnvironment.getApplication()
        val pm = shadowOf(context.packageManager)
        pm.addResolveInfoForIntent(customIconOpenDocumentIntent(mimeTypes), resolveInfo("docs"))
        pm.addResolveInfoForIntent(customIconGetContentIntent(mimeTypes), resolveInfo("files"))
        assertEquals(
            CustomIconPickerAction.OpenDocument,
            resolveCustomIconPickerAction(context.packageManager, mimeTypes),
        )
        val intent = CustomIconPickerContract().createIntent(context, mimeTypes)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
    }

    @Test
    fun fallsBackToGetContentWhenOpenDocumentHasNoHandler() {
        val context = RuntimeEnvironment.getApplication()
        val pm = shadowOf(context.packageManager)
        pm.addResolveInfoForIntent(customIconGetContentIntent(mimeTypes), resolveInfo("files"))
        assertEquals(
            CustomIconPickerAction.GetContent,
            resolveCustomIconPickerAction(context.packageManager, mimeTypes),
        )
        val intent = CustomIconPickerContract().createIntent(context, mimeTypes)
        assertEquals(Intent.ACTION_GET_CONTENT, intent.action)
    }

    @Test
    fun reportsNoPickerWhenNeitherIntentResolves() {
        val context = RuntimeEnvironment.getApplication()
        assertNull(resolveCustomIconPickerAction(context.packageManager))
    }

    private fun resolveInfo(name: String): ResolveInfo = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply {
            packageName = "test.$name"
            this.name = name
            exported = true
        }
    }
}
