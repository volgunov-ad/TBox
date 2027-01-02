package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.esp.ESP_BLE_RELAY_LEGACY_WIDGET_DATA_KEYS
import vad.dashing.tbox.esp.ESP_BLE_RELAY_WIDGET_DATA_KEY

class WidgetTypeSectionsTest {
    @Test
    fun everyAvailableWidgetDataKeyHasSection() {
        val available = WidgetsRepository.getAvailableDataKeysWidgets(noTboxConnect = false)
            .filter { it.isNotEmpty() }
            .toSet()
        val mapped = WidgetTypeSections.mappedDataKeys()
        val hiddenButMapped = buildSet {
            if (SPEED_LIMITER_UI_HIDDEN) add(SPEED_LIMITER_WIDGET_DATA_KEY)
            addAll(ESP_BLE_RELAY_LEGACY_WIDGET_DATA_KEYS)
        }
        val missing = available - mapped
        val extra = mapped - available - hiddenButMapped
        assertTrue(
            "Unmapped widget dataKeys (add to WidgetTypeSections): $missing",
            missing.isEmpty(),
        )
        assertTrue(
            "Stale WidgetTypeSections keys not in catalog: $extra",
            extra.isEmpty(),
        )
        assertEquals(available.size + hiddenButMapped.size, mapped.size)
        assertEquals(WidgetTypeSectionId.Esp32, WidgetTypeSections.sectionFor(ESP_BLE_RELAY_WIDGET_DATA_KEY))
        ESP_BLE_RELAY_LEGACY_WIDGET_DATA_KEYS.forEach { key ->
            assertEquals(WidgetTypeSectionId.Esp32, WidgetTypeSections.sectionFor(key))
        }
    }

    @Test
    fun sectionsAreStableForKnownKeys() {
        assertEquals(WidgetTypeSectionId.Chassis, WidgetTypeSections.sectionFor(AVH_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.Climate, WidgetTypeSections.sectionFor(HVAC_AC_MAX_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.Audio, WidgetTypeSections.sectionFor(MUSIC_COVER_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.Esp32, WidgetTypeSections.sectionFor("espRelay0"))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(DAY_NIGHT_THEME_WIDGET_DATA_KEY))
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(HU_SCREEN_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(ICM_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(HUD_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY),
        )
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(APP_LIST_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(ANDROID_NAV_BACK_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(ANDROID_NAV_HOME_WIDGET_DATA_KEY))
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(HU_SOC_TEMPERATURE_WIDGET_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(HU_CPU_TEMPERATURE_WIDGET_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(HU_GPU_TEMPERATURE_WIDGET_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(MAIN_SCREEN_PAGE_SELECTOR_WIDGET_HORIZONTAL_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.System,
            WidgetTypeSections.sectionFor(MAIN_SCREEN_PAGE_SELECTOR_WIDGET_VERTICAL_DATA_KEY),
        )
        assertEquals(WidgetTypeSectionId.System, WidgetTypeSections.sectionFor(FLOATING_SCREEN_WIDGET_DATA_KEY))
        assertEquals(WidgetTypeSectionId.Trips, WidgetTypeSections.sectionFor("activeTripWidget"))
        assertEquals(WidgetTypeSectionId.Trips, WidgetTypeSections.sectionFor("motorHours"))
        assertEquals(
            WidgetTypeSectionId.GeopositionNetwork,
            WidgetTypeSections.sectionFor(ROAD_MATCH_MAP_WIDGET_DATA_KEY),
        )
        assertEquals(WidgetTypeSectionId.GeopositionNetwork, WidgetTypeSections.sectionFor("netWidget"))
        assertEquals(WidgetTypeSectionId.Telemetry, WidgetTypeSections.sectionFor("voltage"))
        assertEquals(
            WidgetTypeSectionId.Telemetry,
            WidgetTypeSections.sectionFor(GAS_BRAKE_WIDGET_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.Telemetry,
            WidgetTypeSections.sectionFor(AVERAGE_FUEL_CONSUMPTION_WIDGET_DATA_KEY),
        )
        assertEquals(
            WidgetTypeSectionId.Telemetry,
            WidgetTypeSections.sectionFor(OBD_METRIC_WIDGET_DATA_KEY),
        )
    }
}
