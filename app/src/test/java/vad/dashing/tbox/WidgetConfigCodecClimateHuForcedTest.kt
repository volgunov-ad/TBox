package vad.dashing.tbox

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetConfigCodecClimateHuForcedTest {
    @Test
    fun climateKeys_forceHuEvenWhenSavedFalse() {
        HU_FORCED_CLIMATE_WIDGET_DATA_KEYS.forEach { key ->
            assertTrue(key, WidgetsRepository.forcesHuCanSource(key))
            assertFalse(key, WidgetsRepository.supportsUseMbCanVhal(key))
            assertTrue(key, WidgetsRepository.resolveUseMbCanVhal(key, storedOrUi = false))
            assertTrue(key, WidgetsRepository.defaultsUseMbCanVhalWhenKeyAbsent(key))
        }
    }

    @Test
    fun decode_migratesClimateUseMbCanVhalFalseToTrue() {
        val raw = JSONArray().put(
            JSONObject()
                .put("dataKey", "hvacFanWidgetHorizontal")
                .put("useMbCanVhal", false),
        ).toString()
        val decoded = parseWidgetConfigsFromString(raw)
        assertEquals(1, decoded.size)
        assertEquals("hvacFanWidgetHorizontal", decoded[0].dataKey)
        assertTrue(decoded[0].useMbCanVhal)
    }

    @Test
    fun decode_absentClimateKey_defaultsHu() {
        val raw = JSONArray().put(
            JSONObject().put("dataKey", "hvacAcWidget"),
        ).toString()
        val decoded = parseWidgetConfigsFromString(raw)
        assertTrue(decoded.single().useMbCanVhal)
    }

    @Test
    fun encode_rewritesClimateFalseAsTrue() {
        val config = FloatingDashboardWidgetConfig(
            dataKey = HVAC_SYNC_WIDGET_DATA_KEY,
            useMbCanVhal = false,
        )
        val encoded = serializeWidgetConfigs(listOf(config))
        val obj = JSONArray(encoded).getJSONObject(0)
        assertTrue(obj.getBoolean("useMbCanVhal"))
    }

    @Test
    fun epb_stillSupportsDualSource() {
        assertTrue(WidgetsRepository.supportsUseMbCanVhal(EPB_PARK_LAMP_WIDGET_DATA_KEY))
        assertFalse(WidgetsRepository.forcesHuCanSource(EPB_PARK_LAMP_WIDGET_DATA_KEY))
        assertFalse(
            WidgetsRepository.resolveUseMbCanVhal(EPB_PARK_LAMP_WIDGET_DATA_KEY, storedOrUi = false),
        )
    }
}
