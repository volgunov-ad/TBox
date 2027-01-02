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
                    ambientEffectSpeed = 70,
                    ambientEffectSize = 130,
                ),
            ),
        )
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(AmbientEffectKind.FIREFLIES, parsed.ambientEffectKind)
        assertEquals(0.4f, parsed.ambientEffectOpacity, 0.001f)
        assertEquals(110, parsed.ambientEffectDensity)
        assertEquals(20, parsed.ambientEffectFps)
        assertEquals(70, parsed.ambientEffectSpeed)
        assertEquals(130, parsed.ambientEffectSize)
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
        assertFalse(serialized.contains("ambientEffectSpeed"))
        assertFalse(serialized.contains("ambientEffectSize"))
        val parsed = parseWidgetConfigsFromString(serialized).single()
        assertEquals(AmbientEffectKind.DEFAULT, parsed.ambientEffectKind)
        assertEquals(AMBIENT_EFFECT_OPACITY_DEFAULT, parsed.ambientEffectOpacity, 0.001f)
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, parsed.ambientEffectDensity)
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, parsed.ambientEffectFps)
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, parsed.ambientEffectSpeed)
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, parsed.ambientEffectSize)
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
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, parsed.ambientEffectSpeed)
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, parsed.ambientEffectSize)
    }

    @Test
    fun parseClampsSpeedAndSize() {
        val raw = """
            [{"dataKey":"ambientEffectWidget","ambientEffectSpeed":200,"ambientEffectSize":10}]
        """.trimIndent()
        val parsed = parseWidgetConfigsFromString(raw).single()
        assertEquals(AMBIENT_EFFECT_SPEED_MAX, parsed.ambientEffectSpeed)
        assertEquals(AMBIENT_EFFECT_SIZE_MIN, parsed.ambientEffectSize)
    }
}
