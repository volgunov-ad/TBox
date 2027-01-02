package vad.dashing.tbox

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.robolectric.Shadows.shadowOf
import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FloatingScreenThemeTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = SettingsManager(context)
    private val targets = setOf(ThemeApplyTarget.FLOATING_SCREENS)
    private val id = FloatingScreens.idOf(2)
    private val runtime = FloatingScreenRuntime(2, MainScreenWallpaperSelectionsByPage.empty().withFileName(2, true, "a.jpg"))
    private val oldTheme = """{"formatVersion":1,"type":"tbox_theme","sections":["mainScreen"],"mainScreen":{}}"""

    @Before
    fun clear() = runBlocking {
        ThemeActivationCoordinator.resetMainScreenUiReadyForTests()
        ThemeActivationCoordinator.markMainScreenUiReady()
        context.settingsDataStore.edit { it.clear() }
        Unit
    }

    @After
    fun tearDown() {
        clear()
        ThemeActivationCoordinator.resetMainScreenUiReadyForTests()
    }

    private suspend fun seed(screen: FloatingScreenConfig = customFloatingScreen()): FloatingScreenConfig {
        manager.editFloatingScreens { _, _ -> listOf(screen) to mapOf(screen.id to runtime) }
        return stored()
    }

    private suspend fun stored(index: Int = 1) = manager.floatingScreensFlow.first()[index]

    private suspend fun export() = ThemeLayoutExport.exportJson(context, manager, targets)

    private suspend fun wipe() = manager.editFloatingScreens { _, _ -> FloatingScreens.defaults() to emptyMap() }

    private fun zip(json: String, vararg assets: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            (listOf("theme.json" to json) + assets.map { it to "img" }).forEach { (name, body) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(body.toByteArray())
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** Activation hops to the main looper, which this thread owns. */
    private fun activate(block: suspend () -> Result<*>) {
        val job = CoroutineScope(Dispatchers.IO).async { block() }
        val deadline = System.currentTimeMillis() + 20_000
        while (!job.isCompleted) {
            check(System.currentTimeMillis() < deadline) { "theme activation timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        runBlocking { job.await() }.getOrThrow()
    }

    private fun themed(s: ScreenSettings) =
        s.withThemeIndependentFrom(ScreenSettings()).copy(wallpaperLightFolderUri = "", wallpaperDarkFolderUri = "")

    @Test
    fun roundTrip_restoresScreensAndRuntime() = runBlocking {
        val before = seed()
        val json = export()
        assertEquals(1, JSONObject(json).getInt("formatVersion"))
        wipe()
        ThemeLayoutExport.importJson(context, manager, json, targets).getOrThrow()
        assertEquals(before.copy(settings = themed(before.settings)), stored())
        assertEquals(runtime, manager.floatingScreensRuntimeFlow.first()[id])
    }

    @Test
    fun bundle_carriesWallpapersPerScreen() = runBlocking {
        val dir = File(context.filesDir, "walls").apply { mkdirs() }
        File(dir, "a.jpg").writeBytes(byteArrayOf(1, 2, 3))
        val screen = customFloatingScreen()
        seed(screen.copy(settings = screen.settings.copy(wallpaperLightFolderUri = Uri.fromFile(dir).toString(), wallpaperDarkFolderUri = "")))
        val out = ByteArrayOutputStream()
        ThemeBundleExport.exportBundle(context, manager, targets, out)
        val parsed = ThemeBundleExport.parseBundleBytes(out.toByteArray()).getOrThrow()
        assertEquals(setOf("$id/light/a.jpg"), parsed.floatingScreenWallpapers.keys)
        assertTrue(parsed.lightWallpapers.isEmpty())
        assertTrue(ThemeApplyTarget.FLOATING_SCREENS in ThemeApplyTargetAvailability.detectAvailable(parsed))

        wipe()
        activate { ThemeMaterialization.materializeAndActivateFromCache(context, manager, null, out.toByteArray(), "fs_a", "file:///a", false, targets) }
        assertTrue(stored().settings.wallpaperLightFolderUri.endsWith("floating_screen_wallpaper/$id/light"))
        assertEquals("", stored().settings.wallpaperDarkFolderUri)
    }

    @Test
    fun localSettings_arePreserved() = runBlocking {
        seed()
        val json = export()
        val settings = JSONObject(json).getJSONObject("floatingScreens").getJSONArray("screens").getJSONObject(1).getJSONObject("settings")
        listOf("liveEditEnabled", "openOnStart", "openOnStartDelaySeconds", "layoutSnapDp", "layoutSnapEnabled", "showLayoutGrid", "frameEditEnabled")
            .forEach { assertFalse(it, settings.has(it)) }
        val local = ScreenSettings(liveEditEnabled = false, frameEditEnabled = false, openOnStartDelaySeconds = 9, layoutSnapDp = 7, showLayoutGrid = true)
        manager.editFloatingScreens { _, _ -> FloatingScreens.defaults().map { it.copy(settings = local) } to emptyMap() }
        ThemeLayoutExport.importJson(context, manager, json, targets).getOrThrow()
        assertEquals(themed(customScreenSettings()).withThemeIndependentFrom(local), stored().settings)
        assertEquals(local, stored(0).settings)
    }

    @Test
    fun oldThemeAndUnselectedSection_changeNothing() = runBlocking {
        val before = seed()
        val json = export()
        ThemeLayoutExport.importJson(context, manager, oldTheme).getOrThrow()
        ThemeLayoutExport.importJson(context, manager, oldTheme, targets).getOrThrow()
        val withoutSection = ThemeLayoutExport.exportJson(context, manager, setOf(ThemeApplyTarget.FLOATING_PANELS))
        assertFalse(JSONObject(withoutSection).has("floatingScreens"))
        ThemeLayoutExport.importJson(context, manager, withoutSection).getOrThrow()
        assertEquals(before, stored())

        manager.updateFloatingScreen(id) { it.copy(name = "Changed") }
        ThemeLayoutExport.importJson(context, manager, json, setOf(ThemeApplyTarget.FLOATING_PANELS)).getOrThrow()
        assertEquals("Changed", stored().name)
        assertEquals(runtime, manager.floatingScreensRuntimeFlow.first()[id])
    }

    @Test
    fun unknownSections_areSkipped() = runBlocking {
        val json = """{"formatVersion":1,"type":"tbox_theme","sections":["mainScreen","futureSection"],"mainScreen":{},"futureSection":{}}"""
        assertEquals(setOf(ThemeSection.MAIN_SCREEN), ThemeLayoutExport.importJson(context, manager, json).getOrThrow())
    }

    @Test
    fun partialSection_resetsMissingAndDropsUnknown() = runBlocking {
        manager.updateFloatingScreens { screens -> screens.map { it.copy(enabled = true, name = "Old") } }
        val screens = JSONArray()
            .put(JSONObject().put("id", id).put("name", "Themed"))
            .put(JSONObject().put("id", "../evil").put("name", "Evil"))
        val json = JSONObject()
            .put("formatVersion", 1).put("type", "tbox_theme")
            .put("sections", JSONArray().put("floatingScreens"))
            .put("floatingScreens", JSONObject().put("screens", screens))
            .toString()
        ThemeLayoutExport.importJson(context, manager, json, targets).getOrThrow()
        assertEquals(
            FloatingScreens.normalize(listOf(FloatingScreenConfig(id, name = "Themed"))),
            manager.floatingScreensFlow.first(),
        )
    }

    @Test
    fun wallpaperPaths_acceptOnlyKnownScreens() {
        val root = FloatingScreenTheme.ASSETS_WALLPAPER_DIR
        val parsed = ThemeBundleExport.parseBundleBytes(
            zip(oldTheme, "$root$id/dark/ok.jpg", "${root}other/dark/x.jpg", "$root$id/other/x.jpg", "$root$id/dark/sub/x.jpg"),
        ).getOrThrow()
        assertEquals(setOf("$id/dark/ok.jpg"), parsed.floatingScreenWallpapers.keys)
        assertNull(FloatingScreenTheme.parseWallpaperAssetPath("../dark/x.jpg"))
        assertNull(FloatingScreenTheme.parseWallpaperAssetPath("$id/dark/.."))
    }

    @Test
    fun collidingPanelId_isRenamed() = runBlocking {
        seed()
        val json = export()
        wipe()
        manager.saveMainScreenDashboards(listOf(FloatingScreens.newPanel("p2", "Main", 1)))
        ThemeLayoutExport.importJson(context, manager, json, targets).getOrThrow()
        assertNotEquals("p2", stored().panels.single().id)
        assertEquals("Main", manager.mainScreenDashboardsFlow.first().single().name)
    }

    @Test
    fun switchingBack_restoresScreensAndRuntime() = runBlocking {
        seed()
        val a = zip(export())
        seed(customFloatingScreen().copy(name = "B"))
        val b = zip(export())

        activate { ThemeMaterialization.materializeAndActivateFromCache(context, manager, null, a, "fs_one", "file:///1", false, targets) }
        manager.updateFloatingScreenRuntime(id) { it.copy(currentPage = 3) }
        activate { ThemeMaterialization.materializeAndActivateFromCache(context, manager, null, b, "fs_two", "file:///2", false, targets) }
        assertEquals("B", stored().name)
        assertEquals(2, manager.floatingScreensRuntimeFlow.first()[id]?.currentPage)

        activate { ThemeMaterialization.activateFromCache(context, manager, null, "fs_one") }
        assertEquals("Climate", stored().name)
        assertEquals(runtime.copy(currentPage = 3), manager.floatingScreensRuntimeFlow.first()[id])
    }

    @Test
    fun runtimeState_survivesMainScreenPatch() {
        val dir = File(context.filesDir, "rt").apply { mkdirs() }
        ThemeRuntimeState.patchFloatingScreens(dir, mapOf(id to runtime))
        ThemeRuntimeState.patch(cacheDir = dir, currentPage = 2)
        assertEquals(mapOf(id to runtime), ThemeRuntimeState.read(dir).floatingScreens)
    }
}
