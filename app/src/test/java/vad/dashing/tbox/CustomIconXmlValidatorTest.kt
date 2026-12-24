package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIconXmlValidatorTest {

    @Test
    fun acceptsVectorWithPathGroupAndClip() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp"
                android:height="24dp"
                android:viewportWidth="24"
                android:viewportHeight="24">
                <group android:translateX="1" android:translateY="1">
                    <clip-path android:pathData="M0,0h22v22h-22z"/>
                    <path
                        android:fillColor="#FFFFFFFF"
                        android:pathData="M2,2h20v20h-20z"/>
                </group>
            </vector>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
        val drawable = (result as CustomIconXml.Result.Ok).drawable
        assertTrue(drawable is CustomIconXml.Drawable.Vector)
    }

    @Test
    fun acceptsShapeWithFillStrokeAndCorners() {
        val xml = """
            <shape xmlns:android="http://schemas.android.com/apk/res/android"
                android:shape="rectangle">
                <solid android:color="#112233"/>
                <stroke android:width="2dp" android:color="#AABBCCDD"/>
                <corners android:radius="4dp"/>
                <size android:width="48dp" android:height="48dp"/>
            </shape>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
        val shape = (result as CustomIconXml.Result.Ok).drawable as CustomIconXml.Drawable.Shape
        assertEquals(CustomIconXml.ShapeKind.Rectangle, shape.kind)
        assertEquals(0xFF112233.toInt(), shape.fillColor)
        assertEquals(0xAABBCCDD.toInt(), shape.strokeColor)
    }

    @Test
    fun acceptsLayerListOfShapeAndVector() {
        val xml = """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item>
                    <shape android:shape="oval">
                        <solid android:color="#FF0000"/>
                    </shape>
                </item>
                <item android:left="4dp" android:top="4dp">
                    <vector
                        android:width="24dp"
                        android:height="24dp"
                        android:viewportWidth="24"
                        android:viewportHeight="24">
                        <path android:fillColor="#00FF00" android:pathData="M0,0h24v24h-24z"/>
                    </vector>
                </item>
            </layer-list>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
        val layers = (result as CustomIconXml.Result.Ok).drawable as CustomIconXml.Drawable.LayerList
        assertEquals(2, layers.items.size)
    }

    @Test
    fun rejectsResourceAndThemeReferences() {
        assertRejected(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="@android:color/white" android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
        assertRejected(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="?attr/colorPrimary" android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsDoctype() {
        assertRejected(
            """
            <!DOCTYPE vector [
              <!ENTITY xxe SYSTEM "file:///etc/passwd">
            ]>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFF" android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsAnimatedVectorAnimationListNinePatchAndSelector() {
        assertRejected("""<animated-vector/>""")
        assertRejected("""<animation-list/>""")
        assertRejected("""<nine-patch/>""")
        assertRejected(
            """
            <selector xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:drawable="@drawable/foo"/>
            </selector>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsNamedAndShortColors() {
        assertRejected(
            """
            <shape>
                <solid android:color="#FFF"/>
            </shape>
            """.trimIndent(),
        )
        assertRejected(
            """
            <shape>
                <solid android:color="red"/>
            </shape>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsLayerListDrawableReference() {
        assertRejected(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:drawable="@drawable/foo"/>
            </layer-list>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsGradientAndUnknownRoot() {
        assertRejected(
            """
            <shape>
                <gradient android:startColor="#FFFFFF" android:endColor="#000000"/>
            </shape>
            """.trimIndent(),
        )
        assertRejected("""<bitmap/>""")
    }

    @Test
    fun looksLikeXmlDetectsDeclarationAndBom() {
        assertTrue(CustomIconXml.looksLikeXml("<vector/>".toByteArray()))
        assertTrue(CustomIconXml.looksLikeXml("  \n<?xml version=\"1.0\"?><shape/>".toByteArray()))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<shape/>".toByteArray()
        assertTrue(CustomIconXml.looksLikeXml(bom))
        assertTrue(!CustomIconXml.looksLikeXml(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
    }

    @Test
    fun normalizeThemeIconAssetName_stripsXmlAndPng() {
        assertEquals("com.example.app", CustomIconImport.normalizeThemeIconAssetName("com.example.app.xml"))
        assertEquals("menu.tab.modem", CustomIconImport.normalizeThemeIconAssetName("menu.tab.modem.png"))
        assertEquals("menu.tab.modem.dark", CustomIconImport.normalizeThemeIconAssetName("menu.tab.modem.dark.xml"))
        assertEquals(
            "com.example.app",
            LauncherAppIconPaths.liveFileNameFromThemeAsset("com.example.app.xml"),
        )
    }

    private fun assertRejected(xml: String) {
        val result = CustomIconXml.validate(xml)
        assertTrue("expected rejection for:\n$xml\nbut was $result", result is CustomIconXml.Result.Rejected)
    }
}
