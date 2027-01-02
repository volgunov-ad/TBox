package vad.dashing.tbox

import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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

    @Test
    fun scalesShapeCornersStrokeAndLayerInsetsToBitmap() {
        val circle = rasterize(
            """
            <shape xmlns:android="http://schemas.android.com/apk/res/android"
                android:shape="rectangle">
                <solid android:color="#FFFF0000"/>
                <corners android:radius="12dp"/>
                <size android:width="24dp" android:height="24dp"/>
            </shape>
            """.trimIndent(),
        )
        assertEquals(512, circle.width)
        assertEquals(0, Color.alpha(circle.getPixel(2, 2)))
        assertEquals(255, Color.alpha(circle.getPixel(256, 256)))
        circle.recycle()

        val stroked = rasterize(
            """
            <shape xmlns:android="http://schemas.android.com/apk/res/android"
                android:shape="rectangle">
                <stroke android:width="4dp" android:color="#FF0000FF"/>
                <size android:width="24dp" android:height="24dp"/>
            </shape>
            """.trimIndent(),
        )
        assertTrue(Color.alpha(stroked.getPixel(40, 256)) > 0)
        assertEquals(0, Color.alpha(stroked.getPixel(256, 256)))
        stroked.recycle()

        val layered = rasterize(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:left="6dp" android:top="6dp" android:right="6dp" android:bottom="6dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FF00FF00"/>
                        <size android:width="24dp" android:height="24dp"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertEquals(0, Color.alpha(layered.getPixel(10, 10)))
        assertEquals(255, Color.alpha(layered.getPixel(256, 256)))
        layered.recycle()

        val unsized = rasterize(
            """
            <shape xmlns:android="http://schemas.android.com/apk/res/android"
                android:shape="rectangle">
                <solid android:color="#FFFF0000"/>
                <corners android:radius="12dp"/>
            </shape>
            """.trimIndent(),
        )
        assertEquals(512, unsized.width)
        assertEquals(0, Color.alpha(unsized.getPixel(2, 2)))
        assertEquals(255, Color.alpha(unsized.getPixel(256, 256)))
        unsized.recycle()
    }

    @Test
    fun unsizedLayerListUsesLargestLayerAndInsets() {
        val sizedLayer = rasterize(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:width="48dp" android:height="48dp">
                    <shape android:shape="oval">
                        <solid android:color="#FFFF0000"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertEquals(512, sizedLayer.width)
        assertEquals(255, Color.alpha(sizedLayer.getPixel(256, 256)))
        assertEquals(255, Color.alpha(sizedLayer.getPixel(256, 40)))
        assertEquals(255, Color.alpha(sizedLayer.getPixel(40, 256)))
        assertEquals(0, Color.alpha(sizedLayer.getPixel(8, 8)))
        sizedLayer.recycle()

        val insetLayer = rasterize(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:left="12dp" android:top="12dp" android:right="12dp" android:bottom="12dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FF00FF00"/>
                        <size android:width="24dp" android:height="24dp"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertEquals(512, insetLayer.width)
        assertEquals(0, Color.alpha(insetLayer.getPixel(20, 20)))
        assertEquals(255, Color.alpha(insetLayer.getPixel(256, 256)))
        insetLayer.recycle()

        val unsizedInset = rasterize(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:left="12dp" android:top="12dp" android:right="12dp" android:bottom="12dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FF00FF00"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        var opaque = 0
        for (y in 0 until unsizedInset.height step 16) {
            for (x in 0 until unsizedInset.width step 16) {
                if (Color.alpha(unsizedInset.getPixel(x, y)) > 0) opaque++
            }
        }
        assertTrue("unsized inset layer was empty", opaque > 0)
        unsizedInset.recycle()
    }

    @Test
    fun layerItemWidthDoesNotStretchToFullIcon() {
        val bitmap = rasterize(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item>
                    <shape android:shape="rectangle">
                        <solid android:color="#00000000"/>
                        <size android:width="24dp" android:height="24dp"/>
                    </shape>
                </item>
                <item android:width="6dp" android:height="6dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FF00FF00"/>
                        <size android:width="24dp" android:height="24dp"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertEquals(255, Color.alpha(bitmap.getPixel(10, 10)))
        assertEquals(0, Color.alpha(bitmap.getPixel(256, 256)))
        bitmap.recycle()
    }

    @Test
    fun fillAlphaDotThreeIsNotOpaque() {
        val bitmap = rasterize(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp"
                android:height="24dp"
                android:viewportWidth="24"
                android:viewportHeight="24">
                <path android:fillColor="#FFFF0000" android:fillAlpha=".3"
                    android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
        val alpha = Color.alpha(bitmap.getPixel(256, 256))
        assertTrue("alpha=$alpha", alpha in 60..90)
        bitmap.recycle()
    }

    @Test
    fun siblingClipPathsIntersect() {
        val bitmap = rasterize(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp"
                android:height="24dp"
                android:viewportWidth="24"
                android:viewportHeight="24">
                <clip-path android:pathData="M0,0h16v24h-16z"/>
                <clip-path android:pathData="M8,0h16v24h-16z"/>
                <path android:fillColor="#FFFF0000" android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
        assertEquals(0, Color.alpha(bitmap.getPixel(40, 256)))
        assertEquals(255, Color.alpha(bitmap.getPixel(256, 256)))
        assertEquals(0, Color.alpha(bitmap.getPixel(470, 256)))
        bitmap.recycle()
    }

    @Test
    fun importBytesRejectsTruncatedPath() {
        val xml = """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFFFF" android:pathData="M0,0 L5"/>
            </vector>
        """.trimIndent().toByteArray()
        val dest = File.createTempFile("icon", ".png")
        try {
            val result = CustomIconImport.importBytes(xml, dest, 512, UiIconPaths.MAX_BYTES)
            assertEquals(SetLauncherAppCustomIconResult.NotImageOrUnreadable, result)
        } finally {
            dest.delete()
        }
    }

    private fun rasterize(xml: String): android.graphics.Bitmap {
        val validated = CustomIconXml.validate(xml) as CustomIconXml.Result.Ok
        val bitmap = CustomIconXmlRasterizer.rasterize(validated.drawable, 512)
        assertNotNull(bitmap)
        return bitmap!!
    }
}
