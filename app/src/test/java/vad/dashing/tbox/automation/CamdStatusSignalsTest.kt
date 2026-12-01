package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.CAMD_WINDOW_CAMERA_IDS
import vad.dashing.tbox.CamdServiceStatus
import vad.dashing.tbox.CamdStatusRepository
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.parseCamdStatusReply
import vad.dashing.tbox.ruEn

class CamdStatusSignalsTest {

    @Test
    fun catalog_exposesStatusSignalsAndKeepsSlowPoll() {
        val ids = listOf(
            AutomationSignalId.CAMD_SERVICE_LISTENING to "camd_service_listening",
            AutomationSignalId.CAMD_KEEP_AVM_ENABLED to "camd_keep_avm_enabled",
            AutomationSignalId.CAMD_AVM_STATE to "camd_avm_state",
            AutomationSignalId.CAMD_OPEN_WINDOWS to "camd_open_windows",
        )
        ids.forEach { (id, storageKey) ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertEquals(storageKey, id.storageKey)
            assertEquals(AutomationSignalValueType.STATE, id.valueType)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.CAMERAS, descriptor.group)
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(id, AutomationSignalSource.APP),
                ),
            )
        }
        assertEquals(
            listOf("off", "on"),
            AutomationSignalCatalog.get(AutomationSignalId.CAMD_SERVICE_LISTENING).stateOptions,
        )
        assertEquals(
            listOf("off", "on"),
            AutomationSignalCatalog.get(AutomationSignalId.CAMD_KEEP_AVM_ENABLED).stateOptions,
        )
        assertEquals(
            listOf("running", "stopped"),
            AutomationSignalCatalog.get(AutomationSignalId.CAMD_AVM_STATE).stateOptions,
        )
        assertTrue(
            AutomationSignalCatalog.get(AutomationSignalId.CAMD_OPEN_WINDOWS).stateOptions.isEmpty(),
        )
        assertEquals(5_000L, CamdStatusRepository.POLL_INTERVAL_MS)
        assertEquals(
            ruEn("Камеры ГУ: служба слушает", "HU Cameras: service listening"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.CAMD_SERVICE_LISTENING),
        )
        assertEquals(
            ruEn("Камеры ГУ: открытые окна", "HU Cameras: open windows"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.CAMD_OPEN_WINDOWS),
        )
    }

    @Test
    fun statusReply_mapsListeningKeepAvmStateAndWindows() {
        val parsed = parseCamdStatusReply(
            "OK windows=4,8 avm=stopped keep_avm=1 rec_enabled=0 rec_active=0",
        )
        assertEquals(AutomationSignalValue.State("on"), camdServiceListeningValue(parsed))
        assertEquals(AutomationSignalValue.State("on"), camdKeepAvmEnabledValue(parsed))
        assertEquals(AutomationSignalValue.State("stopped"), camdAvmStateValue(parsed))
        assertEquals(AutomationSignalValue.State("4,8"), camdOpenWindowsValue(parsed))

        val idle = parseCamdStatusReply("OK windows=none avm=running keep_avm=0")
        assertEquals(AutomationSignalValue.State("off"), camdKeepAvmEnabledValue(idle))
        assertEquals(AutomationSignalValue.State("running"), camdAvmStateValue(idle))
        assertEquals(AutomationSignalValue.State("none"), camdOpenWindowsValue(idle))
    }

    @Test
    fun missingStatus_listeningOff_othersUnavailable() {
        assertEquals(AutomationSignalValue.State("off"), camdServiceListeningValue(null))
        assertEquals(AutomationSignalValue.Unavailable, camdKeepAvmEnabledValue(null))
        assertEquals(AutomationSignalValue.Unavailable, camdAvmStateValue(null))
        assertEquals(AutomationSignalValue.Unavailable, camdOpenWindowsValue(null))
        val blankAvm = CamdServiceStatus(windows = emptyList(), avm = "  ", keepAvm = false)
        assertEquals(AutomationSignalValue.Unavailable, camdAvmStateValue(blankAvm))
        assertEquals(AutomationSignalValue.State("none"), camdOpenWindowsValue(blankAvm))
    }

    @Test
    fun perWindowSignals_matchActionCameraIds() {
        assertEquals(
            CAMD_WINDOW_CAMERA_IDS,
            CAMD_WINDOW_OPEN_SPECS.map { it.cameraId },
        )
        CAMD_WINDOW_OPEN_SPECS.forEach { spec ->
            val descriptor = AutomationSignalCatalog.get(spec.signal)
            assertEquals("camd_window_${spec.cameraId}", spec.signal.storageKey)
            assertEquals(AutomationSignalValueType.STATE, spec.signal.valueType)
            assertEquals(listOf("off", "on"), descriptor.stateOptions)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.CAMERAS, descriptor.group)
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(spec.signal, AutomationSignalSource.APP),
                ),
            )
            assertEquals(
                camdWindowOpenLabel(spec),
                AutomationParameterLabels.signalLabel(spec.signal),
            )
        }
        assertEquals(15, ExternalApiConstants.CATALOG_VERSION)
    }

    @Test
    fun perWindow_multiOpenSetsEachIdIndependently() {
        val both = parseCamdStatusReply(
            "OK windows=4,8 avm=stopped keep_avm=0",
        )
        assertEquals(AutomationSignalValue.State("on"), camdWindowOpenValue(4, both))
        assertEquals(AutomationSignalValue.State("on"), camdWindowOpenValue(8, both))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(5, both))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(9, both))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(0, both))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(1, both))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(3, both))

        val reversed = parseCamdStatusReply("OK windows=8,4 avm=stopped keep_avm=0")
        assertEquals(AutomationSignalValue.State("on"), camdWindowOpenValue(4, reversed))
        assertEquals(AutomationSignalValue.State("on"), camdWindowOpenValue(8, reversed))
        assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(5, reversed))

        val none = parseCamdStatusReply("OK windows=none avm=running keep_avm=0")
        CAMD_WINDOW_CAMERA_IDS.forEach { id ->
            assertEquals(AutomationSignalValue.State("off"), camdWindowOpenValue(id, none))
        }
        assertEquals(AutomationSignalValue.Unavailable, camdWindowOpenValue(4, null))
    }

    @Test
    fun openWindows_conditionMatchesMembershipNotWholeString() {
        val signal = AutomationSignalId.CAMD_OPEN_WINDOWS
        assertTrue(AutomationSignalStateEncoding.stateMatches(signal, "4,8", "4"))
        assertTrue(AutomationSignalStateEncoding.stateMatches(signal, "8,4", "4"))
        assertTrue(AutomationSignalStateEncoding.stateMatches(signal, "8,4", "4,8"))
        assertTrue(AutomationSignalStateEncoding.stateMatches(signal, "4", "4"))
        assertFalse(AutomationSignalStateEncoding.stateMatches(signal, "8", "4"))
        assertFalse(AutomationSignalStateEncoding.stateMatches(signal, "4", "4,8"))
        assertTrue(AutomationSignalStateEncoding.stateMatches(signal, "none", "none"))
        assertFalse(AutomationSignalStateEncoding.stateMatches(signal, "4,8", "none"))
        assertFalse(AutomationSignalStateEncoding.stateMatches(signal, "none", "4"))
    }

    @Test
    fun voiceAliases_includeSpokenCamdStatus() {
        val listening = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CAMD_SERVICE_LISTENING,
            "Камеры ГУ: служба слушает",
        )
        assertTrue(listening.contains("служба камер"))
        val windows = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CAMD_OPEN_WINDOWS,
            "Камеры ГУ: открытые окна",
        )
        assertTrue(windows.contains("открытые окна камер"))
        val front = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CAMD_WINDOW_8,
            "Камеры ГУ: передняя (8)",
        )
        assertTrue(front.contains("передняя камера"))
        val cabin = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.CAMD_WINDOW_0,
            "Камеры ГУ: салон (0)",
        )
        assertTrue(cabin.contains("камера салона"))
    }
}
