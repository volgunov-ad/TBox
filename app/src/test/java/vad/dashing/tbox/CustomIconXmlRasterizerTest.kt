package vad.dashing.tbox

import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CustomIconXmlRasterizerTest {

    @Test
    fun rasterizesValidatedVectorToPngWithinLimits() {
        val xml = """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp"
                android:height="24dp"
                android:viewportWidth="24"
                android:viewportHeight="24">
                <path android:fillColor="#FFFF0000" android:pathData="M0,0h24v24h-24z"/>
            </vector>
        """.trimIndent()
        val validated = CustomIconXml.validate(xml) as CustomIconXml.Result.Ok
        val bitmap = CustomIconXmlRasterizer.rasterize(validated.drawable, 512)
        assertNotNull(bitmap)
        assertEquals(512, bitmap!!.width)
        assertEquals(512, bitmap.height)
        bitmap.recycle()
    }

    @Test
    fun importBytesWritesPngReadableByBitmapFactory() {
        val xml = """
            <shape xmlns:android="http://schemas.android.com/apk/res/android"
                android:shape="oval">
                <solid android:color="#FF00FF00"/>
                <size android:width="64dp" android:height="64dp"/>
            </shape>
        """.trimIndent().toByteArray()
        val dest = File.createTempFile("icon", ".png")
        try {
            val result = CustomIconImport.importBytes(xml, dest, 512, UiIconPaths.MAX_BYTES)
            assertEquals(SetLauncherAppCustomIconResult.Success, result)
            val decoded = BitmapFactory.decodeFile(dest.absolutePath)
            assertNotNull(decoded)
            assertTrue(decoded!!.width in 1..512)
            assertTrue(decoded.height in 1..512)
            decoded.recycle()
        } finally {
            dest.delete()
        }
    }

    @Test
    fun importBytesRejectsSelectorXml() {
        val xml = """
            <selector xmlns:android="http://schemas.android.com/apk/res/android">
                <item>
                    <shape><solid android:color="#FFFFFF"/></shape>
                </item>
            </selector>
        """.trimIndent().toByteArray()
        val dest = File.createTempFile("icon", ".png")
        try {
            val result = CustomIconImport.importBytes(xml, dest, 512, UiIconPaths.MAX_BYTES)
            assertEquals(SetLauncherAppCustomIconResult.NotImageOrUnreadable, result)
        } finally {
            dest.delete()
        }
    }
}
