package vad.dashing.tbox

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.esp.ESP_BLE_RELAY_WIDGET_DATA_KEY
import vad.dashing.tbox.esp.isEspBleRelayWidgetDataKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetConfigCodecEspRelayModeTest {

    @Test
    fun serializesButtonModeOnlyForRelayTiles() {
        val relay = FloatingDashboardWidgetConfig(
            dataKey = "espRelay0",
            espRelayMode = EspRelayWidgetMode.BUTTON,
        )
        val ble = FloatingDashboardWidgetConfig(
            dataKey = ESP_BLE_RELAY_WIDGET_DATA_KEY,
            espRelayMode = EspRelayWidgetMode.BUTTON,
            espBleRelayId = "aabbccdd",
        )
        val other = FloatingDashboardWidgetConfig(
            dataKey = "espConnected",
            espRelayMode = EspRelayWidgetMode.BUTTON,
        )
        val json = serializeWidgetConfigs(listOf(relay, ble, other))
        assertEquals(true, json.contains("\"espRelayMode\":\"button\""))
        val arr = JSONArray(json)
        assertEquals("button", arr.getJSONObject(0).getString("espRelayMode"))
        assertEquals("button", arr.getJSONObject(1).getString("espRelayMode"))
        assertFalse(arr.getJSONObject(2).has("espRelayMode"))
    }

    @Test
    fun bleRelayCanonicalAndLegacySupportMode() {
        assertTrue(isEspRelayWidgetDataKey(ESP_BLE_RELAY_WIDGET_DATA_KEY))
        assertTrue(isEspRelayWidgetDataKey("espBleRelay0"))
        assertTrue(isEspRelayWidgetDataKey("espBleRelay1"))
        assertTrue(WidgetsRepository.supportsEspRelayMode(ESP_BLE_RELAY_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.supportsEspRelayMode("espBleRelay0"))
        assertTrue(isEspBleRelayWidgetDataKey(ESP_BLE_RELAY_WIDGET_DATA_KEY))
        assertFalse(isEspBleRelayWidgetDataKey("espRelay0"))
    }

    @Test
    fun roundTripsButtonModeAndDefaultsRelay() {
        val original = listOf(
            FloatingDashboardWidgetConfig(
                dataKey = "espRelay1",
                espRelayMode = EspRelayWidgetMode.BUTTON,
            ),
            FloatingDashboardWidgetConfig(dataKey = "espRelay0"),
            FloatingDashboardWidgetConfig(
                dataKey = ESP_BLE_RELAY_WIDGET_DATA_KEY,
                espRelayMode = EspRelayWidgetMode.BUTTON,
                espBleRelayId = "11223344",
                espBleRelayChannel = 2,
            ),
            FloatingDashboardWidgetConfig(
                dataKey = "espBleRelay1",
                espBleRelayId = "55667788",
            ),
        )
        val parsed = parseWidgetConfigsFromString(serializeWidgetConfigs(original))
        assertEquals(EspRelayWidgetMode.BUTTON, parsed[0].espRelayMode)
        assertEquals(EspRelayWidgetMode.RELAY, parsed[1].espRelayMode)
        assertEquals(EspRelayWidgetMode.BUTTON, parsed[2].espRelayMode)
        assertEquals(2, parsed[2].espBleRelayChannel)
        assertEquals(EspRelayWidgetMode.RELAY, parsed[3].espRelayMode)
        assertEquals("55667788", parsed[3].espBleRelayId)
    }

    @Test
    fun roundTripsBleRelayIdAndLeavesOtherTilesBlank() {
        val original = listOf(
            FloatingDashboardWidgetConfig(dataKey = "espBleRelay0", espBleRelayId = "AABBCCDD"),
            FloatingDashboardWidgetConfig(dataKey = "espRelay0", espBleRelayId = "AABBCCDD"),
        )
        val parsed = parseWidgetConfigsFromString(serializeWidgetConfigs(original))
        assertEquals("aabbccdd", parsed[0].espBleRelayId)
        assertEquals("", parsed[1].espBleRelayId)
    }

    @Test
    fun ignoresUnknownModeKey() {
        val raw = """[{"dataKey":"espRelay0","espRelayMode":"nope"}]"""
        val parsed = parseWidgetConfigsFromString(raw)
        assertEquals(EspRelayWidgetMode.DEFAULT, parsed[0].espRelayMode)
    }

    @Test
    fun roundTripsBleRelayBoardAndChannel() {
        val original = listOf(
            FloatingDashboardWidgetConfig(
                dataKey = "espBleRelay0",
                espBleRelayId = "AABBCCDD",
                espBleRelayChannel = 3,
            ),
            FloatingDashboardWidgetConfig(
                dataKey = "espConnected",
                espBleRelayId = "aabbccdd",
                espBleRelayChannel = 3,
            ),
        )
        val json = serializeWidgetConfigs(original)
        val parsed = parseWidgetConfigsFromString(json)
        assertEquals("aabbccdd", parsed[0].espBleRelayId)
        assertEquals(3, parsed[0].espBleRelayChannel)
        assertEquals("", parsed[1].espBleRelayId)
        assertEquals(0, parsed[1].espBleRelayChannel)
        assertFalse(JSONArray(json).getJSONObject(1).has("espBleRelayId"))
        assertFalse(JSONArray(json).getJSONObject(1).has("espBleRelayChannel"))
    }

    @Test
    fun missingOrOutOfRangeBleChannelBecomesZero() {
        val missing = parseWidgetConfigsFromString("""[{"dataKey":"espBleRelay1","espBleRelayId":"11223344"}]""")
        assertEquals("11223344", missing[0].espBleRelayId)
        assertEquals(0, missing[0].espBleRelayChannel)
        val high = parseWidgetConfigsFromString(
            """[{"dataKey":"espBleRelay1","espBleRelayId":"11223344","espBleRelayChannel":99}]""",
        )
        assertEquals(0, high[0].espBleRelayChannel)
        val saved = serializeWidgetConfigs(
            listOf(FloatingDashboardWidgetConfig(dataKey = "espBleRelay0", espBleRelayChannel = 0)),
        )
        assertTrue(saved.contains("\"espBleRelayChannel\":0"))
    }
}
