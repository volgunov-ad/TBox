package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemeBundleParseTest {

    @Test
    fun normalizeZipEntryPath_stripsLeadingNoise() {
        assertEquals("theme.json", ThemeBundleExport.normalizeZipEntryPath("./theme.json"))
        assertEquals("theme.json", ThemeBundleExport.normalizeZipEntryPath("/theme.json"))
        assertEquals(
            "my_theme/theme.json",
            ThemeBundleExport.normalizeZipEntryPath(".\\my_theme\\theme.json"),
        )
    }

    @Test
    fun parseBundleBytes_findsThemeJsonAtArchiveRoot() {
        val bytes = zipOf("theme.json" to MINIMAL_THEME_JSON.toByteArray())
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(MINIMAL_THEME_JSON, parsed.themeJson)
    }

    @Test
    fun parseBundleBytes_findsThemeJsonWithLeadingDotSlash() {
        val bytes = zipOf("./theme.json" to MINIMAL_THEME_JSON.toByteArray())
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(MINIMAL_THEME_JSON, parsed.themeJson)
    }

    @Test
    fun parseBundleBytes_findsThemeJsonInsideWrapperFolder() {
        val bytes = zipOf("exported/my_theme.tboxtheme/theme.json" to MINIMAL_THEME_JSON.toByteArray())
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(MINIMAL_THEME_JSON, parsed.themeJson)
    }

    @Test
    fun parseBundleBytes_findsAssetsInsideWrapperFolder() {
        val iconBytes = byteArrayOf(1, 2, 3)
        val bytes = zipOf(
            "bundle/theme.json" to MINIMAL_THEME_JSON.toByteArray(),
            "bundle/assets/icons/com.example.app.png" to iconBytes,
        )
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(iconBytes.toList(), parsed.icons["com.example.app"]?.toList())
    }

    @Test
    fun parseBundleBytes_stripsXmlSuffixFromIconAssets() {
        val iconBytes = "<vector/>".toByteArray()
        val bytes = zipOf(
            "theme.json" to MINIMAL_THEME_JSON.toByteArray(),
            "assets/icons/com.example.app.xml" to iconBytes,
            "assets/http_request_icons/dashboard-0.xml" to iconBytes,
            "assets/ui_icons/menu.tab.modem.xml" to iconBytes,
            "assets/ui_icons/menu.tab.modem.dark.xml" to iconBytes,
        )
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(iconBytes.toList(), parsed.icons["com.example.app"]?.toList())
        assertEquals(iconBytes.toList(), parsed.httpRequestIcons["dashboard-0"]?.toList())
        assertEquals(iconBytes.toList(), parsed.uiIcons["menu.tab.modem"]?.toList())
        assertEquals(iconBytes.toList(), parsed.uiIcons["menu.tab.modem.dark"]?.toList())
    }

    @Test
    fun parseBundleBytes_readsOnlySafeUiIconKeys() {
        val iconBytes = byteArrayOf(4, 5, 6)
        val bytes = zipOf(
            "theme.json" to MINIMAL_THEME_JSON.toByteArray(),
            "assets/ui_icons/dashboard.vehicle.trunk" to iconBytes,
            "assets/ui_icons/../unsafe" to byteArrayOf(9),
        )

        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()

        assertEquals(iconBytes.toList(), parsed.uiIcons["dashboard.vehicle.trunk"]?.toList())
        assertEquals(setOf("dashboard.vehicle.trunk"), parsed.uiIcons.keys)
    }

    @Test
    fun parseBundleBytes_readsUiIconDarkVariant() {
        val day = byteArrayOf(1, 2)
        val night = byteArrayOf(3, 4)
        val bytes = zipOf(
            "theme.json" to MINIMAL_THEME_JSON.toByteArray(),
            "assets/ui_icons/menu.tab.modem" to day,
            "assets/ui_icons/menu.tab.modem.dark" to night,
        )
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        assertEquals(day.toList(), parsed.uiIcons["menu.tab.modem"]?.toList())
        assertEquals(night.toList(), parsed.uiIcons["menu.tab.modem.dark"]?.toList())
    }

    @Test
    fun parseBundleBytes_rejectsNonZip() {
        val result = ThemeBundleExport.parseBundleBytes("not a zip".toByteArray())
        assertTrue(result.isFailure)
        assertEquals("not_a_zip_archive", result.exceptionOrNull()?.message)
    }

    @Test
    fun parseBundleBytes_rejectsZipWithoutThemeJson() {
        val bytes = zipOf("readme.txt" to "hello".toByteArray())
        val result = ThemeBundleExport.parseBundleBytes(bytes)
        assertTrue(result.isFailure)
        assertEquals("theme.json not found", result.exceptionOrNull()?.message)
    }

    @Test
    fun looksLikeZipArchive_detectsPkHeader() {
        assertTrue(ThemeBundleExport.looksLikeZipArchive(zipOf("theme.json" to MINIMAL_THEME_JSON.toByteArray())))
        assertFalse(ThemeBundleExport.looksLikeZipArchive(byteArrayOf(0, 1, 2)))
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    companion object {
        private const val MINIMAL_THEME_JSON = """{"sections":["main_screen"]}"""
    }
}
