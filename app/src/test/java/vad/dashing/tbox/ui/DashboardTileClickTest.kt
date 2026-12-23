package vad.dashing.tbox.ui

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.FloatingDashboardWidgetConfig
import vad.dashing.tbox.HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.REAR_FOG_WIDGET_DATA_KEY
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.SettingsViewModel

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DashboardTileClickTest {

    private val context: Application = RuntimeEnvironment.getApplication()

    private fun click(config: FloatingDashboardWidgetConfig): Boolean =
        performDashboardTileClick(context, config, "test", SettingsViewModel(SettingsManager(context)))

    @Test
    fun toggleTiles_areHandled() {
        listOf(
            REAR_FOG_WIDGET_DATA_KEY,
            "steeringWheelHeatWidget",
            "hvacAcWidget",
            "rearWindowMirrorsDefrostWidget",
        ).forEach { key ->
            assertTrue(key, click(FloatingDashboardWidgetConfig(dataKey = key)))
        }
    }

    @Test
    fun headlightTile_sendsCanCommand() {
        assertTrue(click(FloatingDashboardWidgetConfig(dataKey = HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY)))
        assertEquals(
            BackgroundServiceContract.ACTION_MBCAN_COMMAND,
            shadowOf(context).nextStartedService?.action,
        )
    }

    @Test
    fun tilesWithoutAction_areLeftToThePanelDefault() {
        assertFalse(click(FloatingDashboardWidgetConfig(dataKey = "")))
        assertFalse(click(FloatingDashboardWidgetConfig(dataKey = "voltage")))
        assertFalse(click(FloatingDashboardWidgetConfig(dataKey = "appLauncherWidget")))
    }
}
