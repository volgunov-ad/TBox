package vad.dashing.tbox

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun customScreenSettings() = ScreenSettings(
    liveEditEnabled = false,
    frameEditEnabled = false,
    openOnStart = false,
    openOnStartDelaySeconds = 17,
    pageCount = 3,
    wallpaperLightFolderUri = "file:///walls/light",
    wallpaperDarkFolderUri = "file:///walls/dark",
    wallpaperCrop = true,
    canvasBackgroundLight = 0xFF112233.toInt(),
    canvasBackgroundDark = 0xFF223344.toInt(),
    layoutSnapDp = 20,
    layoutSnapEnabled = true,
    showLayoutGrid = true,
    cornerButtonSizeDp = 64,
    cornerButtonBackgroundLight = 0xFF334455.toInt(),
    cornerButtonBackgroundDark = 0xFF445566.toInt(),
    cornerButtonIconLight = 0xFF556677.toInt(),
    cornerButtonIconDark = 0xFF667788.toInt(),
    addButton = MainScreenAddButtonPosition(0.25f, 0.5f),
    prevButton = MainScreenPagePrevButtonPosition(0.5f, 0.25f),
    nextButton = MainScreenPageNextButtonPosition(0.75f, 0.5f),
    closeButton = MainScreenWindowModeExitButtonPosition(0.5f, 0.75f),
)

internal fun customFloatingScreen(number: Int = 2) = FloatingScreenConfig(
    id = FloatingScreens.idOf(number),
    name = "Climate",
    enabled = true,
    fullscreen = false,
    x = 100,
    y = 50,
    width = 800,
    height = 600,
    backgroundMode = ScreenBackgroundMode.TRANSPARENT,
    showClose = false,
    settings = customScreenSettings(),
    panels = listOf(
        FloatingScreens.newPanel("p$number", "Panel", 2).copy(
            widgetsConfig = listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = FLOATING_SCREEN_WIDGET_DATA_KEY,
                    floatingScreenId = FloatingScreens.idOf(1),
                    floatingScreenOp = FloatingScreenOp.HIDE,
                ),
            ),
        ),
    ),
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FloatingScreenConfigTest {
    private val codec = ThemeLayoutExport.floatingScreenPanelCodec(forceUseMbCan = false)

    @Test
    fun parse_legacyLayout_appendsFloatingScreensSettingsEnabled() {
        val old = LeftMenuLayout(
            LeftMenuLayout.default().rows.filter { it.field != LeftMenuTabField.FLOATING_SCREENS_SETTINGS },
        )
        val parsed = LeftMenuLayout.parse(LeftMenuLayout.serialize(old))

        assertEquals(old.rows, parsed.rows.dropLast(1))
        assertEquals(LeftMenuLayout.Row(LeftMenuTabField.FLOATING_SCREENS_SETTINGS, true), parsed.rows.last())
    }

    @Test
    fun defaults_fiveEmptyDisabledFullscreenScreens() {
        val screens = FloatingScreenCodec.decode(null, codec)
        assertEquals((1..5).map { "floating-screen-$it" }, screens.map { it.id })
        screens.forEach {
            assertFalse(it.enabled)
            assertTrue(it.fullscreen)
            assertTrue(it.showClose)
            assertTrue(it.panels.isEmpty())
            assertTrue(it.settings.liveEditEnabled)
            assertTrue(it.settings.frameEditEnabled)
            assertTrue(it.settings.openOnStart)
            assertEquals(2, it.settings.openOnStartDelaySeconds)
        }
    }

    @Test
    fun codec_roundTripsEveryField() {
        val screens = FloatingScreens.normalize(listOf(customFloatingScreen()))
        val decoded = FloatingScreenCodec.decode(FloatingScreenCodec.encode(screens, codec), codec)
        assertEquals(screens, decoded)
    }

    @Test
    fun runtime_roundTrips() {
        val runtime = mapOf(
            FloatingScreens.idOf(3) to FloatingScreenRuntime(
                2,
                MainScreenWallpaperSelectionsByPage.empty().withFileName(2, true, "a.jpg"),
            ),
        )
        assertEquals(runtime, FloatingScreenCodec.decodeRuntime(FloatingScreenCodec.encodeRuntime(runtime).toString()))
        assertTrue(FloatingScreenCodec.decodeRuntime("{broken").isEmpty())
    }

    @Test
    fun corruptRecord_readsAsDefaultsAndSparesOthers() {
        assertEquals(FloatingScreens.defaults(), FloatingScreenCodec.decode("{broken", codec))
        val failing = object : FloatingScreenPanelCodec by codec {
            override fun decode(array: JSONArray, pageCount: Int): List<MainScreenPanelConfig> {
                check(pageCount != 4) { "corrupt" }
                return codec.decode(array, pageCount)
            }
        }
        val broken = customFloatingScreen(1).copy(settings = ScreenSettings(pageCount = 4))
        val good = customFloatingScreen(2)
        val array = FloatingScreenCodec.encodeArray(listOf(broken, good), codec, forTheme = false)
        array.put("garbage")
        array.put(JSONObject().put("id", "floating-screen-9").put("enabled", true))
        val decoded = FloatingScreenCodec.decode(JSONObject().put("screens", array).toString(), failing)
        assertEquals(FloatingScreenConfig(FloatingScreens.idOf(1)), decoded[0])
        assertEquals(good, decoded[1])
        assertEquals(5, decoded.size)
    }

    @Test
    fun geometry_clampsToDisplayAndMinimum() {
        val screen = customFloatingScreen()
        assertEquals(PanelPxBounds(0, 0, 1920, 1080), FloatingScreenGeometry.resolve(screen.copy(fullscreen = true), 1920, 1080))
        assertEquals(PanelPxBounds(100, 50, 800, 600), FloatingScreenGeometry.resolve(screen, 1920, 1080))
        assertEquals(
            PanelPxBounds(1120, 480, 800, 600),
            FloatingScreenGeometry.resolve(screen.copy(x = 5000, y = 5000), 1920, 1080),
        )
        assertEquals(
            PanelPxBounds(0, 0, 1280, 720),
            FloatingScreenGeometry.resolve(screen.copy(width = 4000, height = 4000), 1280, 720),
        )
        assertEquals(
            PanelPxBounds(100, 50, 320, 240),
            FloatingScreenGeometry.resolve(screen.copy(width = 10, height = 10), 1920, 1080),
        )
        assertEquals(
            PanelPxBounds(0, 0, 200, 100),
            FloatingScreenGeometry.resolve(screen, 200, 100),
        )
    }

    @Test
    fun duplicatePanelIds_areReplaced() {
        val a = customFloatingScreen(1)
        val b = customFloatingScreen(2).copy(panels = a.panels)
        val renamed = mutableListOf<String>()
        val out = FloatingScreens.normalize(listOf(a, b)) { old, panel -> renamed += old; panel }
        assertEquals(listOf("p1"), renamed)
        assertEquals("p1", out[0].panels.single().id)
        assertNotEquals("p1", out[1].panels.single().id)
        assertEquals(out, FloatingScreens.normalize(listOf(a, b)))

        val reserved = FloatingScreens.normalize(listOf(a), reservedPanelIds = setOf("p1"))
        assertNotEquals("p1", reserved[0].panels.single().id)
        assertNotEquals(FloatingScreens.newPanelId(a.id), FloatingScreens.newPanelId(a.id))
    }

    @Test
    fun fewerPages_adjustPanelsLikeMainScreen() {
        val screen = customFloatingScreen()
        val next = screen.withPageCount(1)
        assertEquals(1, next.settings.pageCount)
        assertEquals(PagingStateNormalizer.adjustPanelsForPageCountChange(screen.panels, 3, 1), next.panels)
    }

    @Test
    fun tile_roundTripsTargetAndOperation() {
        val tile = customFloatingScreen().panels.single().widgetsConfig
        assertEquals(tile, parseWidgetConfigsFromString(serializeWidgetConfigs(tile)))
        val unknown = parseWidgetConfigsFromString(
            """[{"dataKey":"$FLOATING_SCREEN_WIDGET_DATA_KEY","floatingScreenId":"x","floatingScreenOp":"y"}]""",
        ).single()
        assertEquals("", unknown.floatingScreenId)
        assertEquals(FloatingScreenOp.TOGGLE, unknown.floatingScreenOp)
    }
}
