package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.externalapi.ExternalApiCatalogWrite
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.mbcan.AmbientLightDomain
import vad.dashing.tbox.mbcan.MbCanOemVehiclePropertyId
import vad.dashing.tbox.ruEn

/** Ambient-light can_command catalog ids, portable brightness keys, and CFG 26 mode mapping. */
class AmbientLightAutomationActionsTest {
    @Test
    fun catalogVersion_is19() {
        assertEquals(19, ExternalApiConstants.CATALOG_VERSION)
    }

    @Test
    fun modeBrightnessColor_arePublishedWithLabelsAndGroup() {
        val mode = entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT)
        val brightness = entry(MbCanOemVehiclePropertyId.BRIGHTNESS)
        val color = entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR)
        assertEquals(ruEn("Атмоподсветка: режим", "Ambient light: mode"), mode.label)
        assertEquals(ruEn("Атмоподсветка: яркость", "Ambient light: brightness"), brightness.label)
        assertEquals(ruEn("Атмоподсветка: цвет", "Ambient light: colour"), color.label)
        assertEquals(AutomationActionGroup.CAN_LIGHTS_LOCKS, mode.group)
        assertEquals(AutomationActionGroup.CAN_LIGHTS_LOCKS, brightness.group)
        assertEquals(AutomationActionGroup.CAN_LIGHTS_LOCKS, color.group)
        assertTrue(mode.supports(HeadUnitCanMode.Android9MbCan))
        assertTrue(mode.supports(HeadUnitCanMode.Android10Vhal))
        assertTrue(brightness.supports(HeadUnitCanMode.Android10Vhal))
        assertTrue(color.supports(HeadUnitCanMode.Android10Vhal))
    }

    @Test
    fun modeMapping_matchesHuCfg26() {
        val mode = entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT)
        assertEquals(
            setOf(
                AmbientLightDomain.MODE_ON,
                AmbientLightDomain.MODE_OFF,
                AmbientLightDomain.MODE_FORCE,
            ),
            mode.allowedValues.toSet(),
        )
        assertEquals("on", AutomationSignalStateEncoding.atmoLightModeFromHuRaw(0))
        assertEquals("off", AutomationSignalStateEncoding.atmoLightModeFromHuRaw(1))
        assertEquals("forced", AutomationSignalStateEncoding.atmoLightModeFromHuRaw(2))
        assertEquals(ruEn("Подсветка", "Backlight"), mode.valueLabel(AmbientLightDomain.MODE_ON))
        assertEquals(ruEn("Выкл", "Off"), mode.valueLabel(AmbientLightDomain.MODE_OFF))
        assertEquals(ruEn("Принудительный", "Forced"), mode.valueLabel(AmbientLightDomain.MODE_FORCE))
    }

    @Test
    fun brightness_screenLevels1to8_differByHeadUnitRaw() {
        val brightness = entry(MbCanOemVehiclePropertyId.BRIGHTNESS)
        assertEquals(
            (1..8).toList(),
            brightness.allowedValuesFor(HeadUnitCanMode.Android9MbCan),
        )
        assertEquals(
            (0..7).toList(),
            brightness.allowedValuesFor(HeadUnitCanMode.Android10Vhal),
        )
        val portable = AutomationCanValueCodec.canonicalize(
            AutomationAction.CanCommand(
                bus = AutomationCanBus.VEHICLE,
                propertyId = MbCanOemVehiclePropertyId.BRIGHTNESS,
                operation = AutomationCanOperation.SET,
                valueKey = "8",
            ),
        )
        assertEquals("8", portable.valueKey)
        assertEquals(8, portable.value)
        assertEquals(
            8,
            AutomationCanValueCodec.resolveWriteValue(portable, HeadUnitCanMode.Android9MbCan),
        )
        assertEquals(
            7,
            AutomationCanValueCodec.resolveWriteValue(portable, HeadUnitCanMode.Android10Vhal),
        )
        assertTrue(AutomationCanCatalog.isAllowed(portable))
    }

    @Test
    fun color_allowlistIsCfg28_1to8() {
        val color = entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR)
        assertEquals((1..8).toList(), color.allowedValues)
        assertEquals(ruEn("Зелёный", "Green"), color.valueLabel(3))
        assertEquals(ruEn("Красный", "Red"), color.valueLabel(6))
    }

    @Test
    fun externalApiWrite_linksSignalsAndPortableBrightness() {
        val modeSchema = ExternalApiCatalogWrite.forEntry(entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT))
        assertEquals("atmo_light_mode", modeSchema.signalId)
        assertEquals(ExternalApiCatalogWrite.KIND_OPTIONS, modeSchema.write!!.kind)
        val modeByState = modeSchema.write!!.options.associate { it.state to it.value }
        assertEquals(AmbientLightDomain.MODE_ON, modeByState["on"])
        assertEquals(AmbientLightDomain.MODE_OFF, modeByState["off"])
        assertEquals(AmbientLightDomain.MODE_FORCE, modeByState["forced"])

        val brightnessSchema =
            ExternalApiCatalogWrite.forEntry(entry(MbCanOemVehiclePropertyId.BRIGHTNESS))
        assertEquals("atmo_light_brightness", brightnessSchema.signalId)
        assertEquals(ExternalApiCatalogWrite.KIND_NUMBER, brightnessSchema.write!!.kind)
        assertEquals(1.0, brightnessSchema.write!!.min)
        assertEquals(8.0, brightnessSchema.write!!.max)
        assertEquals(
            (1..8).map(Int::toString),
            brightnessSchema.write!!.options.map { it.state },
        )
        assertTrue(brightnessSchema.write!!.options.all { it.value is String })

        val colorSchema = ExternalApiCatalogWrite.forEntry(entry(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR))
        assertEquals("atmo_light_color", colorSchema.signalId)
        assertEquals(ExternalApiCatalogWrite.KIND_NUMBER, colorSchema.write!!.kind)
        assertEquals(1.0, colorSchema.write!!.min)
        assertEquals(8.0, colorSchema.write!!.max)
    }

    @Test
    fun signalCatalog_documentsHuScreenScales() {
        val brightness = AutomationSignalCatalog.get(AutomationSignalId.ATMO_LIGHT_BRIGHTNESS)
        assertTrue(brightness.typicalRange.contains("1…8") || brightness.typicalRange.contains("1...8"))
        val color = AutomationSignalCatalog.get(AutomationSignalId.ATMO_LIGHT_COLOR)
        assertTrue(color.typicalRange.contains("1…8") || color.typicalRange.contains("1...8"))
        assertEquals(
            listOf("off", "on", "forced"),
            AutomationSignalCatalog.get(AutomationSignalId.ATMO_LIGHT_MODE).stateOptions,
        )
    }

    @Test
    fun withPortableKey_infersBrightnessLevelFromCurrentMode() {
        val a9 = AutomationCanValueCodec.withPortableKey(
            AutomationAction.CanCommand(
                bus = AutomationCanBus.VEHICLE,
                propertyId = MbCanOemVehiclePropertyId.BRIGHTNESS,
                operation = AutomationCanOperation.SET,
                value = 8,
            ),
            HeadUnitCanMode.Android9MbCan,
        )
        assertEquals("8", a9.valueKey)
        val a10 = AutomationCanValueCodec.withPortableKey(
            AutomationAction.CanCommand(
                bus = AutomationCanBus.VEHICLE,
                propertyId = MbCanOemVehiclePropertyId.BRIGHTNESS,
                operation = AutomationCanOperation.SET,
                value = 7,
            ),
            HeadUnitCanMode.Android10Vhal,
        )
        assertEquals("8", a10.valueKey)
        assertNotNull(a10.valueKey)
    }

    private fun entry(propertyId: Int): AutomationCanCatalogEntry =
        AutomationCanCatalog.get(AutomationCanBus.VEHICLE, propertyId)
            ?: error("missing ambient can_command $propertyId")
}
