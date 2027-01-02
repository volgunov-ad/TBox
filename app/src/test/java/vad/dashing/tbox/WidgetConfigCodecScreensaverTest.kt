package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetConfigCodecScreensaverTest {

    @Test
    fun serializeAndParseKeepsScreensaverFields() {
        val serialized = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = SCREENSAVER_WIDGET_DATA_KEY,
                    screensaverBgColor = 0xFF112233.toInt(),
                    screensaverBgImageRelPath = "screensaver_backgrounds/panel-0",
                    screensaverClockMode = ScreensaverClockMode.ANALOG,
                    screensaverClockColor = 0xFFABCDEF.toInt(),
                    screensaverClockSizeScale = 1.5f,
                    screensaverDismissMode = ScreensaverDismissMode.DOUBLE,
                ),
            ),
        )
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(0xFF112233.toInt(), parsed.screensaverBgColor)
        assertEquals("screensaver_backgrounds/panel-0", parsed.screensaverBgImageRelPath)
        assertEquals(ScreensaverClockMode.ANALOG, parsed.screensaverClockMode)
        assertEquals(0xFFABCDEF.toInt(), parsed.screensaverClockColor)
        assertEquals(1.5f, parsed.screensaverClockSizeScale, 0.001f)
        assertEquals(ScreensaverDismissMode.DOUBLE, parsed.screensaverDismissMode)
    }

    @Test
    fun serializeOmitsDefaults() {
        val serialized = serializeWidgetConfigs(
            listOf(FloatingDashboardWidgetConfig(dataKey = SCREENSAVER_WIDGET_DATA_KEY)),
        )
        assertFalse(serialized.contains("screensaverBgColor"))
        assertFalse(serialized.contains("screensaverBgImageRelPath"))
        assertFalse(serialized.contains("screensaverClockMode"))
        assertFalse(serialized.contains("screensaverClockColor"))
        assertFalse(serialized.contains("screensaverClockSizeScale"))
        assertFalse(serialized.contains("screensaverDismissMode"))
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(SCREENSAVER_BG_COLOR_DEFAULT, parsed.screensaverBgColor)
        assertNull(parsed.screensaverBgImageRelPath)
        assertEquals(ScreensaverClockMode.DEFAULT, parsed.screensaverClockMode)
        assertEquals(SCREENSAVER_CLOCK_COLOR_DEFAULT, parsed.screensaverClockColor)
        assertEquals(SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT, parsed.screensaverClockSizeScale, 0.001f)
        assertEquals(ScreensaverDismissMode.DEFAULT, parsed.screensaverDismissMode)
    }

    @Test
    fun parseMigratesLegacyLongPressDismissToSingle() {
        val raw = """
            [{"dataKey":"screensaverWidget","screensaverDismissMode":"long_press"}]
        """.trimIndent()
        val parsed = parseWidgetConfigsFromString(raw).single()
        assertEquals(ScreensaverDismissMode.SINGLE, parsed.screensaverDismissMode)
        val rewritten = serializeWidgetConfigs(listOf(parsed))
        assertFalse(rewritten.contains("screensaverDismissMode"))
        assertFalse(rewritten.contains("long_press"))
    }

    @Test
    fun automationSnapshotMigratesLegacyLongPressDismissToSingle() {
        val raw = """
            [{"dataKey":"screensaverWidget","screensaverDismissMode":"long_press","screensaverClockMode":"analog"}]
        """.trimIndent()
        val tile = parseWidgetConfigsFromString(raw).single()
        val snap = resolveScreensaverDisplaySnapshot(
            dashboardWidgets = listOf(tile),
            floatingPanels = emptyList(),
            mainScreenPanels = emptyList(),
        )
        assertEquals(ScreensaverClockMode.ANALOG, snap.clockMode)
        assertEquals(ScreensaverDismissMode.SINGLE, snap.dismissMode)
    }

    @Test
    fun parseRejectsTraversalImagePathAndClampsScale() {
        val raw = """
            [{"dataKey":"screensaverWidget","screensaverBgImageRelPath":"screensaver_backgrounds/../evil","screensaverClockSizeScale":9.0}]
        """.trimIndent()
        val parsed = parseWidgetConfigsFromString(raw).single()
        assertNull(parsed.screensaverBgImageRelPath)
        assertEquals(2.0f, parsed.screensaverClockSizeScale, 0.001f)
    }

    @Test
    fun nonScreensaverWidgetsKeepScreensaverDefaults() {
        val parsed = parseWidgetConfigsFromString(
            serializeWidgetConfigs(
                listOf(FloatingDashboardWidgetConfig(dataKey = ANDROID_NAV_HOME_WIDGET_DATA_KEY)),
            ),
        ).single()
        assertEquals(SCREENSAVER_BG_COLOR_DEFAULT, parsed.screensaverBgColor)
        assertNull(parsed.screensaverBgImageRelPath)
        assertTrue(parsed.screensaverClockMode == ScreensaverClockMode.DEFAULT)
    }
}
