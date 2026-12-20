package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WidgetConfigCodecAmbientEffectTest {

    @Test
    fun serializeAndParseKeepsAmbientEffectFields() {
        val serialized = serializeWidgetConfigs(
            listOf(
                FloatingDashboardWidgetConfig(
                    dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY,
                    ambientEffectKind = AmbientEffectKind.FIREFLIES,
                    ambientEffectOpacity = 0.4f,
                    ambientEffectDensity = 110,
                    ambientEffectFps = 20,
                ),
            ),
        )
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(AmbientEffectKind.FIREFLIES, parsed.ambientEffectKind)
        assertEquals(0.4f, parsed.ambientEffectOpacity, 0.001f)
        assertEquals(110, parsed.ambientEffectDensity)
        assertEquals(20, parsed.ambientEffectFps)
    }

    @Test
    fun serializeOmitsDefaults() {
        val serialized = serializeWidgetConfigs(
            listOf(FloatingDashboardWidgetConfig(dataKey = AMBIENT_EFFECT_WIDGET_DATA_KEY)),
        )
        assertFalse(serialized.contains("ambientEffectKind"))
        assertFalse(serialized.contains("ambientEffectOpacity"))
        assertFalse(serialized.contains("ambientEffectDensity"))
        assertFalse(serialized.contains("ambientEffectFps"))
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(AmbientEffectKind.DEFAULT, parsed.ambientEffectKind)
        assertEquals(AMBIENT_EFFECT_OPACITY_DEFAULT, parsed.ambientEffectOpacity, 0.001f)
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, parsed.ambientEffectDensity)
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, parsed.ambientEffectFps)
    }

    @Test
    fun parseClampsDensityAndFps() {
        val raw = """
            [{"dataKey":"ambientEffectWidget","ambientEffectDensity":200,"ambientEffectFps":60}]
        """.trimIndent()
        val parsed = parseWidgetConfigsFromString(raw).single()
        assertEquals(AMBIENT_EFFECT_DENSITY_MAX, parsed.ambientEffectDensity)
        assertEquals(30, parsed.ambientEffectFps)
    }

    @Test
    fun parseClampsOpacityAndUnknownKind() {
        val raw = """
            [{"dataKey":"ambientEffectWidget","ambientEffectKind":"nope","ambientEffectOpacity":9.0}]
        """.trimIndent()
        val parsed = parseWidgetConfigsFromString(raw).single()
        assertEquals(AmbientEffectKind.DEFAULT, parsed.ambientEffectKind)
        assertEquals(AMBIENT_EFFECT_OPACITY_MAX, parsed.ambientEffectOpacity, 0.001f)
    }

    @Test
    fun nonAmbientWidgetsKeepAmbientDefaults() {
        val parsed = parseWidgetConfigsFromString(
            serializeWidgetConfigs(
                listOf(FloatingDashboardWidgetConfig(dataKey = ANDROID_NAV_HOME_WIDGET_DATA_KEY)),
            ),
        ).single()
        assertEquals(AmbientEffectKind.DEFAULT, parsed.ambientEffectKind)
        assertEquals(AMBIENT_EFFECT_OPACITY_DEFAULT, parsed.ambientEffectOpacity, 0.001f)
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, parsed.ambientEffectDensity)
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, parsed.ambientEffectFps)
    }
}
