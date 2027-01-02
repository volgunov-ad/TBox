package vad.dashing.tbox

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FloatingScreenStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = SettingsManager(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = FloatingScreensStore(manager, scope)
    private val first = store.source(FloatingScreens.idOf(1))
    private val second = store.source(FloatingScreens.idOf(2))

    @Before
    fun clear() = runBlocking {
        context.settingsDataStore.edit { it.clear() }
        Unit
    }

    @After
    fun tearDown() {
        runBlocking { FloatingScreenWrites.awaitIdle() }
        scope.cancel()
        clear()
    }

    private suspend fun stored(index: Int) = manager.floatingScreensFlow.first()[index]

    private suspend fun mainSettings() = ScreenSettings(
        liveEditEnabled = manager.mainScreenPanelsLiveEditEnabledFlow.first(),
        openOnStart = manager.mainScreenOpenOnBootFlow.first(),
        openOnStartDelaySeconds = manager.mainScreenOpenOnBootDelaySecondsFlow.first(),
        pageCount = manager.mainScreenPageCountFlow.first(),
        wallpaperLightFolderUri = manager.mainScreenWallpaperLightFolderUriFlow.first(),
        wallpaperDarkFolderUri = manager.mainScreenWallpaperDarkFolderUriFlow.first(),
        wallpaperCrop = manager.mainScreenWallpaperCropFlow.first(),
        canvasBackgroundLight = manager.mainScreenCanvasBackgroundLightFlow.first(),
        canvasBackgroundDark = manager.mainScreenCanvasBackgroundDarkFlow.first(),
        layoutSnapDp = manager.mainScreenPanelsLayoutSnapDpFlow.first(),
        layoutSnapEnabled = manager.mainScreenPanelsLayoutSnapEnabledFlow.first(),
        showLayoutGrid = manager.mainScreenShowLayoutGridFlow.first(),
        cornerButtonSizeDp = manager.mainScreenCornerButtonSizeDpFlow.first(),
        cornerButtonBackgroundLight = manager.mainScreenCornerButtonBackgroundLightFlow.first(),
        cornerButtonBackgroundDark = manager.mainScreenCornerButtonBackgroundDarkFlow.first(),
        cornerButtonIconLight = manager.mainScreenCornerButtonIconLightFlow.first(),
        cornerButtonIconDark = manager.mainScreenCornerButtonIconDarkFlow.first(),
        addButton = manager.mainScreenAddButtonFlow.first(),
        prevButton = manager.mainScreenPagePrevButtonFlow.first(),
        nextButton = manager.mainScreenPageNextButtonFlow.first(),
        closeButton = manager.mainScreenWindowModeExitButtonFlow.first(),
    )

    private fun write(source: ScreenSource, s: ScreenSettings) = with(source) {
        saveMainScreenPanelsLiveEditEnabled(s.liveEditEnabled)
        saveMainScreenOpenOnBoot(s.openOnStart)
        saveMainScreenOpenOnBootDelaySeconds(s.openOnStartDelaySeconds)
        saveMainScreenPageCount(s.pageCount)
        saveMainScreenWallpaperLightFolderUri(s.wallpaperLightFolderUri)
        saveMainScreenWallpaperDarkFolderUri(s.wallpaperDarkFolderUri)
        saveMainScreenWallpaperCrop(s.wallpaperCrop)
        saveMainScreenCanvasBackgroundLight(s.canvasBackgroundLight)
        saveMainScreenCanvasBackgroundDark(s.canvasBackgroundDark)
        saveMainScreenPanelsLayoutSnapDp(s.layoutSnapDp)
        saveMainScreenPanelsLayoutSnapEnabled(s.layoutSnapEnabled)
        saveMainScreenShowLayoutGrid(s.showLayoutGrid)
        saveMainScreenCornerButtonSizeDp(s.cornerButtonSizeDp)
        saveMainScreenCornerButtonBackgroundLight(s.cornerButtonBackgroundLight)
        saveMainScreenCornerButtonBackgroundDark(s.cornerButtonBackgroundDark)
        saveMainScreenCornerButtonIconLight(s.cornerButtonIconLight)
        saveMainScreenCornerButtonIconDark(s.cornerButtonIconDark)
        saveMainScreenAddButton(s.addButton)
        saveMainScreenPagePrevButton(s.prevButton)
        saveMainScreenPageNextButton(s.nextButton)
        saveMainScreenWindowModeExitButton(s.closeButton)
    }

    private fun read(source: ScreenSource) = with(source) {
        ScreenSettings(
            mainScreenPanelsLiveEditEnabled.value,
            (source as FloatingScreenSource).config.value.settings.frameEditEnabled,
            isMainScreenOpenOnBootEnabled.value,
            mainScreenOpenOnBootDelaySeconds.value,
            mainScreenPageCount.value,
            mainScreenWallpaperLightFolderUri.value,
            mainScreenWallpaperDarkFolderUri.value,
            isMainScreenWallpaperCrop.value,
            mainScreenCanvasBackgroundLight.value,
            mainScreenCanvasBackgroundDark.value,
            mainScreenPanelsLayoutSnapDp.value,
            mainScreenPanelsLayoutSnapEnabled.value,
            mainScreenShowLayoutGrid.value,
            mainScreenCornerButtonSizeDp.value,
            mainScreenCornerButtonBackgroundLight.value,
            mainScreenCornerButtonBackgroundDark.value,
            mainScreenCornerButtonIconLight.value,
            mainScreenCornerButtonIconDark.value,
            mainScreenAddButtonPosition.value,
            mainScreenPagePrevButtonPosition.value,
            mainScreenPageNextButtonPosition.value,
            mainScreenWindowModeExitButtonPosition.value,
        )
    }

    @Test
    fun defaults_matchMainScreenExceptOpenOnStart() = runBlocking {
        assertEquals(mainSettings().copy(openOnStart = true), ScreenSettings())
    }

    @Test
    fun floatingChanges_leaveOtherScreensAlone() = runBlocking {
        val mainBefore = mainSettings()
        val custom = customScreenSettings()
        write(first, custom)
        first.saveFrameEditEnabled(custom.frameEditEnabled)
        first.addMainScreenDashboard("New", 2)
        FloatingScreenWrites.awaitIdle()

        assertEquals(custom, stored(0).settings)
        withTimeout(5000) { first.config.first { it.panels.isNotEmpty() } }
        assertEquals(custom, read(first).copy(frameEditEnabled = custom.frameEditEnabled))
        assertEquals(FloatingScreens.defaults().drop(1), manager.floatingScreensFlow.first().drop(1))
        assertEquals(mainBefore, mainSettings())
        assertTrue(manager.mainScreenDashboardsFlow.first().isEmpty())
        assertEquals(1, manager.allScreenPanelsFlow.first().size)
    }

    @Test
    fun mainChanges_leaveFloatingScreensAlone() = runBlocking {
        val s = customScreenSettings().copy(openOnStart = true)
        with(manager) {
            saveMainScreenPanelsLiveEditEnabled(s.liveEditEnabled)
            saveMainScreenOpenOnBoot(s.openOnStart)
            saveMainScreenOpenOnBootDelaySeconds(s.openOnStartDelaySeconds)
            saveMainScreenPageCount(s.pageCount)
            saveMainScreenWallpaperLightFolderUri(s.wallpaperLightFolderUri)
            saveMainScreenWallpaperDarkFolderUri(s.wallpaperDarkFolderUri)
            saveMainScreenWallpaperCrop(s.wallpaperCrop)
            saveMainScreenCanvasBackgroundLight(s.canvasBackgroundLight)
            saveMainScreenCanvasBackgroundDark(s.canvasBackgroundDark)
            saveMainScreenPanelsLayoutSnapDp(s.layoutSnapDp)
            saveMainScreenPanelsLayoutSnapEnabled(s.layoutSnapEnabled)
            saveMainScreenShowLayoutGrid(s.showLayoutGrid)
            saveMainScreenCornerButtonSizeDp(s.cornerButtonSizeDp)
            saveMainScreenCornerButtonBackgroundLight(s.cornerButtonBackgroundLight)
            saveMainScreenCornerButtonBackgroundDark(s.cornerButtonBackgroundDark)
            saveMainScreenCornerButtonIconLight(s.cornerButtonIconLight)
            saveMainScreenCornerButtonIconDark(s.cornerButtonIconDark)
            saveMainScreenAddButton(s.addButton)
            saveMainScreenPagePrevButton(s.prevButton)
            saveMainScreenPageNextButton(s.nextButton)
            saveMainScreenWindowModeExitButton(s.closeButton)
            saveMainScreenDashboards(listOf(FloatingScreens.newPanel("main", "Main", 1)))
        }
        // The main screen has no frame edit switch; it reads as the default.
        assertEquals(s.copy(frameEditEnabled = true), mainSettings())
        assertEquals(FloatingScreens.defaults(), manager.floatingScreensFlow.first())
        assertEquals(ScreenSettings(), read(first))
    }

    @Test
    fun pageSelector_changesOnlyItsOwnScreen() = runBlocking {
        manager.saveMainScreenPageCount(3)
        first.saveMainScreenPageCount(3)
        second.saveMainScreenPageCount(3)
        withTimeout(5000) { second.mainScreenPageCount.first { it == 3 } }

        val windowMode = MainScreenPageSelectorLogic.followsWindowMode(true, first.floatingScreenId)
        assertFalse(windowMode)
        val plan = MainScreenPageSelectorLogic.planSelect(3, windowMode, 2, null, first.mainScreenCurrentPage.value, 3)
        first.scheduleSaveMainScreenCurrentPage(plan.page, plan.windowMode)
        assertEquals(3, first.mainScreenCurrentPage.value)
        FloatingScreenWrites.awaitIdle()

        assertEquals(3, first.mainScreenCurrentPage.value)
        assertEquals(1, second.mainScreenCurrentPage.value)
        assertEquals(1, manager.mainScreenCurrentPageFlow.first())
        assertEquals(setOf(first.id), manager.floatingScreensRuntimeFlow.first().keys)
    }

    @Test
    fun reset_touchesOnlyOneScreen() = runBlocking {
        val a = customFloatingScreen(1)
        val b = customFloatingScreen(2)
        manager.updateFloatingScreens { listOf(a, b) }
        manager.updateFloatingScreenRuntime(a.id) { it.copy(currentPage = 2) }
        manager.updateFloatingScreenRuntime(b.id) { it.copy(currentPage = 3) }
        val keptB = stored(1)

        assertEquals("p1", manager.resetFloatingScreen(a.id)?.panels?.single()?.id)
        assertEquals(FloatingScreenConfig(a.id), stored(0))
        assertEquals(keptB, stored(1))
        val runtime = manager.floatingScreensRuntimeFlow.first()
        assertNull(runtime[a.id])
        assertEquals(3, runtime[b.id]?.currentPage)
    }

    @Test
    fun buttons_haveNoSettingsGear() {
        assertEquals(
            setOf(ScreenButton.ADD, ScreenButton.WALLPAPER_ARROWS, ScreenButton.CLOSE),
            ScreenButtons.of(first, windowMode = false),
        )
    }

    @Test
    fun backup_includesFloatingScreens() = runBlocking {
        manager.updateFloatingScreen(first.id) { it.copy(name = "Saved") }
        val exported = PreferenceStoreBackup.exportEntries(context.settingsDataStore)
        manager.resetFloatingScreen(first.id)
        PreferenceStoreBackup.importEntries(context.settingsDataStore, exported).getOrThrow()
        assertEquals("Saved", stored(0).name)
    }

    @Test
    fun frameEditSwitch_isOwnAndSeparateFromPanels() = runBlocking {
        assertTrue(stored(0).settings.frameEditEnabled)
        first.saveFrameEditEnabled(false)
        FloatingScreenWrites.awaitIdle()
        assertFalse(stored(0).settings.frameEditEnabled)
        assertTrue(stored(0).settings.liveEditEnabled)
        assertTrue(stored(1).settings.frameEditEnabled)
        first.saveMainScreenPanelsLiveEditEnabled(false)
        FloatingScreenWrites.awaitIdle()
        assertFalse(stored(0).settings.frameEditEnabled)
        assertTrue(stored(1).settings.liveEditEnabled)
        assertTrue(mainSettings().liveEditEnabled)
    }
}
