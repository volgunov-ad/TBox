package vad.dashing.tbox

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ScreensaverBackgroundImageStorageTest {

    @Test
    fun relativePathFor_usesSanitizedPanelAndSlot() {
        assertEquals(
            "screensaver_backgrounds/panel_a-0",
            ScreensaverBackgroundImageStorage.relativePathFor("panel_a", 0),
        )
        assertEquals(
            "screensaver_backgrounds/main_tab_dashboard-2",
            ScreensaverBackgroundImageStorage.relativePathFor("  ", 2),
        )
        assertEquals(
            "screensaver_backgrounds/panel_x-0",
            ScreensaverBackgroundImageStorage.relativePathFor("panel x", -3),
        )
    }

    @Test
    fun isAllowedStoredRelPath_whitelist() {
        assertTrue(
            ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(
                "screensaver_backgrounds/panel-0",
            ),
        )
        assertFalse(
            ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(
                "screensaver_backgrounds/../evil",
            ),
        )
        assertFalse(
            ScreensaverBackgroundImageStorage.isAllowedStoredRelPath("panel_backgrounds/ok"),
        )
        assertFalse(ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(null))
        assertFalse(ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(""))
    }

    @Test
    fun resolveFile_prefersThemeCacheOverSharedOverride() {
        val root = createTempDir()
        val rel = ScreensaverBackgroundImageStorage.relativePathFor("panel_a", 0)
        val sharedFile = File(root, rel.replace('/', File.separatorChar))
        sharedFile.parentFile?.mkdirs()
        sharedFile.writeBytes(byteArrayOf(1))
        val themeDir = ScreensaverBackgroundImageStorage.themeCacheDir(root, "my_theme")
        File(themeDir, "panel_a-0").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(2))
        }
        val lookup = LauncherAppIconPaths.Lookup(
            activeThemeCacheKey = "my_theme",
            activeThemeApplyTargets = setOf(ThemeApplyTarget.MAIN_SCREEN_PANELS),
        )
        val resolved = ScreensaverBackgroundImageStorage.resolveFile(root, rel, lookup)
        assertNotNull(resolved)
        assertArrayEquals(byteArrayOf(2), resolved!!.readBytes())
        root.deleteRecursively()
    }

    @Test
    fun resolveFile_skipsThemeCacheWhenPanelsTargetsMissing() {
        val root = createTempDir()
        val rel = ScreensaverBackgroundImageStorage.relativePathFor("panel_c", 1)
        val themeDir = ScreensaverBackgroundImageStorage.themeCacheDir(root, "theme_c")
        File(themeDir, "panel_c-1").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(3))
        }
        val sharedFile = File(root, rel.replace('/', File.separatorChar))
        sharedFile.parentFile?.mkdirs()
        sharedFile.writeBytes(byteArrayOf(5))
        val lookup = LauncherAppIconPaths.Lookup(
            activeThemeCacheKey = "theme_c",
            activeThemeApplyTargets = setOf(ThemeApplyTarget.APP_ICONS),
        )
        val resolved = ScreensaverBackgroundImageStorage.resolveFile(root, rel, lookup)
        assertNotNull(resolved)
        assertArrayEquals(byteArrayOf(5), resolved!!.readBytes())
        root.deleteRecursively()
    }

    @Test
    fun destinationFile_writesIntoThemeCacheWhenPanelsActive() {
        val root = createTempDir()
        val rel = ScreensaverBackgroundImageStorage.relativePathFor("panel_w", 3)
        val lookup = LauncherAppIconPaths.Lookup(
            activeThemeCacheKey = "theme_panel_w",
            activeThemeApplyTargets = setOf(ThemeApplyTarget.FLOATING_PANELS),
        )
        val dest = ScreensaverBackgroundImageStorage.destinationFile(root, rel, lookup)
        assertNotNull(dest)
        assertTrue(
            dest!!.absolutePath.contains(
                "themes${File.separator}theme_panel_w${File.separator}screensaver_backgrounds",
            ),
        )
        root.deleteRecursively()
    }

    @Test
    fun resolveFile_rejectsTraversalRelPath() {
        val root = createTempDir()
        val lookup = LauncherAppIconPaths.Lookup(
            activeThemeCacheKey = "theme_x",
            activeThemeApplyTargets = setOf(ThemeApplyTarget.MAIN_SCREEN_PANELS),
        )
        assertNull(
            ScreensaverBackgroundImageStorage.resolveFile(
                root,
                "screensaver_backgrounds/../evil",
                lookup,
            ),
        )
        root.deleteRecursively()
    }
}
