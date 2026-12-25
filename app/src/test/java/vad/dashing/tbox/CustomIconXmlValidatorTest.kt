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
    fun acceptsLeadingDotNumbersAndHexTint() {
        val xml = """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="24dp"
                android:height="24dp"
                android:viewportWidth="24"
                android:viewportHeight="24"
                android:tint="#FF000000"
                android:autoMirrored="true">
                <path
                    android:fillColor="#FFFF0000"
                    android:fillAlpha=".3"
                    android:strokeColor="#FF000000"
                    android:strokeWidth=".9"
                    android:pathData="M0,0h24v24h-24z"/>
            </vector>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
        val vector = (result as CustomIconXml.Result.Ok).drawable as CustomIconXml.Drawable.Vector
        val path = vector.children.single() as CustomIconXml.VectorNode.Path
        assertEquals(0.3f, path.fillAlpha)
        assertEquals(0.9f, path.strokeWidth)
    }

    @Test
    fun rejectsInvalidNumbersInsteadOfDefaults() {
        assertRejected(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFFFF" android:fillAlpha="nope"
                    android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
        assertRejected(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:left="wide">
                    <shape><solid android:color="#FFFFFF"/></shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertRejected(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <group android:rotation="bad">
                    <path android:fillColor="#FFFFFFFF" android:pathData="M0,0h24v24h-24z"/>
                </group>
            </vector>
            """.trimIndent(),
        )
    }

    @Test
    fun rejectsTruncatedPathData() {
        assertRejected(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFFFF" android:pathData="M0,0 L5"/>
            </vector>
            """.trimIndent(),
        )
        assertTrue(CustomIconXml.isCompletePathData("M0,0h24v24h-24z"))
        assertTrue(!CustomIconXml.isCompletePathData("M0,0 L5"))
        assertTrue(CustomIconXml.isCompletePathData("M1e1,1.5e-1 L2E+1,3e0"))
        assertTrue(!CustomIconXml.isCompletePathData("M1e,2 L3,4"))
        assertTrue(!CustomIconXml.isCompletePathData("M1e1,2 L3"))
    }

    @Test
    fun acceptsExponentPathNumbersInVector() {
        val xml = """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24">
                <path android:fillColor="#FFFFFFFF" android:pathData="M1e1,1.5e-1h4v4h-4z"/>
            </vector>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
    }

    @Test
    fun parsesLayerItemWidthAndRejectsInvalidSize() {
        val ok = CustomIconXml.validate(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:width="6dp" android:height="6dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FFFFFF"/>
                    </shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertTrue(ok is CustomIconXml.Result.Ok)
        val item = ((ok as CustomIconXml.Result.Ok).drawable as CustomIconXml.Drawable.LayerList).items.single()
        assertEquals(6f, item.widthPx)
        assertEquals(6f, item.heightPx)
        assertRejected(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:width="6xx">
                    <shape android:shape="rectangle"><solid android:color="#FFFFFF"/></shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
        assertRejected(
            """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:width="-3dp">
                    <shape android:shape="rectangle"><solid android:color="#FFFFFF"/></shape>
                </item>
            </layer-list>
            """.trimIndent(),
        )
    }

    @Test
    fun acceptsNegativeLayerInset() {
        val xml = """
            <layer-list xmlns:android="http://schemas.android.com/apk/res/android">
                <item android:left="-4dp">
                    <shape android:shape="rectangle">
                        <solid android:color="#FFFFFF"/>
                        <size android:width="24dp" android:height="24dp"/>
                    </shape>
                </item>
            </layer-list>
        """.trimIndent()
        val result = CustomIconXml.validate(xml)
        assertTrue(result is CustomIconXml.Result.Ok)
        val layers = (result as CustomIconXml.Result.Ok).drawable as CustomIconXml.Drawable.LayerList
        assertEquals(-4f, layers.items.single().leftPx)
    }

    @Test
    fun rejectsResourceTintWithReason() {
        val result = CustomIconXml.validate(
            """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:viewportWidth="24" android:viewportHeight="24"
                android:tint="@android:color/white">
                <path android:fillColor="#FFFFFFFF" android:pathData="M0,0h24v24h-24z"/>
            </vector>
            """.trimIndent(),
        )
        assertTrue(result is CustomIconXml.Result.Rejected)
        assertEquals("reference", (result as CustomIconXml.Result.Rejected).reason)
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
