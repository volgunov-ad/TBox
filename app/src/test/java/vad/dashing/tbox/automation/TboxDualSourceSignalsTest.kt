package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.EPB_PARK_LAMP_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_FAN_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HVAC_SYNC_WIDGET_DATA_KEY
import vad.dashing.tbox.WidgetsRepository
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.mbcan.MbCanSignal
import vad.dashing.tbox.ruEn

class TboxDualSourceSignalsTest {
    @Test
    fun catalogVersion_is22() {
        assertEquals(22, ExternalApiConstants.CATALOG_VERSION)
    }

    @Test
    fun climateAndEpbSignals_offerBothSources() {
        listOf(
            AutomationSignalId.EPB_PARK_LAMP,
            AutomationSignalId.HVAC_POWER,
            AutomationSignalId.HVAC_RECIRCULATION,
            AutomationSignalId.HVAC_SYNC,
            AutomationSignalId.HVAC_REAR_DEFROSTER,
            AutomationSignalId.HVAC_FAN_DIRECTION,
            AutomationSignalId.HVAC_TEMPERATURE_LEFT,
            AutomationSignalId.HVAC_TEMPERATURE_RIGHT,
            AutomationSignalId.HVAC_FAN_SPEED,
            AutomationSignalId.DOOR_OPEN,
            AutomationSignalId.ATMO_LIGHT_MODE,
            AutomationSignalId.ATMO_LIGHT_BRIGHTNESS,
            AutomationSignalId.ATMO_LIGHT_COLOR,
        ).forEach { id ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertTrue(id.name, AutomationSignalSource.HEAD_UNIT in descriptor.sources)
            assertTrue(id.name, AutomationSignalSource.TBOX in descriptor.sources)
            assertTrue(id.name, descriptor.valueHint().isNotBlank())
        }
    }

    @Test
    fun doorOpenAndAtmo_haveLabelsAndHuInterest() {
        assertEquals(
            ruEn("Дверь открыта (любая)", "Door open (any)"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.DOOR_OPEN),
        )
        assertEquals(
            ruEn("Атмоподсветка: режим", "Ambient light: mode"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.ATMO_LIGHT_MODE),
        )
        assertEquals(MbCanSignal.TrunkDoor, huInterestForSignal(AutomationSignalId.DOOR_OPEN))
        assertEquals(MbCanSignal.AmbientLight, huInterestForSignal(AutomationSignalId.ATMO_LIGHT_MODE))
        assertEquals(
            listOf("off", "on", "forced"),
            AutomationSignalCatalog.get(AutomationSignalId.ATMO_LIGHT_MODE).stateOptions,
        )
        assertEquals(
            ruEn("Принудительный", "Forced"),
            AutomationSignalStateEncoding.stateOptionLabel("forced"),
        )
        val brightnessHint = AutomationSignalCatalog.get(AutomationSignalId.ATMO_LIGHT_BRIGHTNESS).typicalRange
        assertTrue(brightnessHint.contains("1…8") || brightnessHint.contains("1...8"))
    }

    @Test
    fun hvacAuto_staysHeadUnitOnly() {
        val descriptor = AutomationSignalCatalog.get(AutomationSignalId.HVAC_AUTO)
        assertTrue(AutomationSignalSource.HEAD_UNIT in descriptor.sources)
        assertFalse(AutomationSignalSource.TBOX in descriptor.sources)
    }

    @Test
    fun epb_stillSupportsUseMbCanVhalAndDefaultsHuWhenKeyAbsent() {
        assertTrue(WidgetsRepository.supportsUseMbCanVhal(EPB_PARK_LAMP_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.defaultsUseMbCanVhalWhenKeyAbsent(EPB_PARK_LAMP_WIDGET_DATA_KEY))
        assertTrue(WidgetsRepository.preferHuSourceByDefault(EPB_PARK_LAMP_WIDGET_DATA_KEY))
        assertFalse(WidgetsRepository.defaultsUseMbCanVhalWhenKeyAbsent("engineRPM"))
        assertTrue(WidgetsRepository.supportsUseMbCanVhal("engineRPM"))
    }

    @Test
    fun climateWidgets_forceHuAndHideUseMbCanVhalToggle() {
        listOf(
            "hvacAcWidget",
            "hvacAirRecirculationWidget",
            "rearWindowMirrorsDefrostWidget",
            HVAC_SYNC_WIDGET_DATA_KEY,
            HVAC_FAN_WIDGET_HORIZONTAL_DATA_KEY,
        ).forEach { key ->
            assertTrue(key, WidgetsRepository.forcesHuCanSource(key))
            assertFalse(key, WidgetsRepository.supportsUseMbCanVhal(key))
            assertTrue(key, WidgetsRepository.resolveUseMbCanVhal(key, storedOrUi = false))
            assertTrue(key, WidgetsRepository.defaultsUseMbCanVhalWhenKeyAbsent(key))
        }
    }
}
