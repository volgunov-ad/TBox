package vad.dashing.tbox.ui

import vad.dashing.tbox.LeftMenuTabField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.R
import vad.dashing.tbox.SupportedMediaPlayer
import vad.dashing.tbox.UiIconPaths

class UiIconCatalogTest {

    @Test
    fun keysAreUniqueAndSafeForSidecarFileNames() {
        val keys = UiIconCatalog.entries.map { it.key }

        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.all(UiIconPaths::isValidKey))
    }

    @Test
    fun everyLeftMenuEntryHasCatalogMetadata() {
        LeftMenuTabField.entries.forEach { field ->
            val entry = UiIconCatalog.entry(field.iconKey)
            assertNotNull(field.id, entry)
            assertEquals(UiIconCategory.NAVIGATION, entry?.category)
        }
    }

    @Test
    fun mainScreenCornerButtonsAreInCatalog() {
        val expected = listOf(
            UiIconCatalog.MAIN_SCREEN_SETTINGS to R.drawable.ic_main_open_console,
            UiIconCatalog.MAIN_SCREEN_ADD to R.drawable.ic_main_screen_add,
            UiIconCatalog.MAIN_SCREEN_WALLPAPER_PREV to R.drawable.ic_main_screen_arrow_left,
            UiIconCatalog.MAIN_SCREEN_WALLPAPER_NEXT to R.drawable.ic_main_screen_arrow_right,
            UiIconCatalog.MAIN_SCREEN_WINDOW_EXIT to R.drawable.ic_main_screen_close,
            UiIconCatalog.MAIN_SCREEN_WINDOW_RESTORE to R.drawable.ic_main_screen_window_restore,
        )
        expected.forEach { (key, drawable) ->
            val entry = UiIconCatalog.entry(key)
            assertNotNull(key, entry)
            assertEquals(UiIconCategory.MAIN_SCREEN, entry?.category)
            assertEquals(drawable, entry?.drawableRes)
            assertEquals(key, UiIconCatalog.keyForDrawable(drawable))
        }
    }

    @Test
    fun everySupportedMediaPlayerIconIsInCatalog() {
        SupportedMediaPlayer.entries.forEach { player ->
            val key = UiIconCatalog.keyForDrawable(player.iconRes)
            assertNotNull(player.name, key)
            assertEquals(UiIconCategory.MEDIA, UiIconCatalog.entry(key!!)?.category)
        }
    }

    @Test
    fun drawableMappingsAreUnique() {
        val drawableEntries = UiIconCatalog.entries.filter { it.drawableRes != null }
        val grouped = drawableEntries.groupBy { it.drawableRes }

        assertTrue(grouped.filterValues { it.size > 1 }.isEmpty())
    }

    @Test
    fun wifiAndBluetoothWidgetIconsAreInCatalog() {
        val expected = listOf(
            "dashboard.wifi.off" to R.drawable.ic_widget_wifi_off,
            "dashboard.wifi.on" to R.drawable.ic_widget_wifi_on,
            "dashboard.wifi.level_0" to R.drawable.ic_widget_wifi_level_0,
            "dashboard.wifi.level_1" to R.drawable.ic_widget_wifi_level_1,
            "dashboard.wifi.level_2" to R.drawable.ic_widget_wifi_level_2,
            "dashboard.wifi.level_3" to R.drawable.ic_widget_wifi_level_3,
            "dashboard.wifi.level_4" to R.drawable.ic_widget_wifi_level_4,
            "dashboard.bluetooth.off" to R.drawable.ic_widget_bluetooth_off,
            "dashboard.bluetooth.on" to R.drawable.ic_widget_bluetooth_on,
            "dashboard.bluetooth.connected" to R.drawable.ic_widget_bluetooth_connected,
        )
        expected.forEach { (key, drawable) ->
            val entry = UiIconCatalog.entry(key)
            assertNotNull(key, entry)
            assertEquals(UiIconCategory.CONNECTIVITY, entry?.category)
            assertEquals(drawable, entry?.drawableRes)
        }
    }

    @Test
    fun wifiDrawable_picksShapeByState() {
        assertEquals(R.drawable.ic_widget_wifi_off, wifiDrawable(vad.dashing.tbox.bluetooth.WifiTileVisual.OFF, 3))
        assertEquals(R.drawable.ic_widget_wifi_on, wifiDrawable(vad.dashing.tbox.bluetooth.WifiTileVisual.ON, 3))
        assertEquals(R.drawable.ic_widget_wifi_level_0, wifiDrawable(vad.dashing.tbox.bluetooth.WifiTileVisual.CONNECTED, 0))
        assertEquals(R.drawable.ic_widget_wifi_level_4, wifiDrawable(vad.dashing.tbox.bluetooth.WifiTileVisual.CONNECTED, 4))
    }
}
