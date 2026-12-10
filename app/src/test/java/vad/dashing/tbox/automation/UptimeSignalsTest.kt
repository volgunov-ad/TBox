package vad.dashing.tbox.automation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.ruEn

class UptimeSignalsTest {

    @Before
    fun reset() {
        AutomationUiSnapshot.resetForTests()
    }

    @Test
    fun catalog_exposesUptimeSecondsInAppGroup() {
        val ids = listOf(
            AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S to "background_service_uptime_s",
            AutomationSignalId.ANDROID_UPTIME_S to "android_uptime_s",
        )
        ids.forEach { (id, storageKey) ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertEquals(storageKey, id.storageKey)
            assertEquals(AutomationSignalValueType.NUMBER, id.valueType)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.APP, descriptor.group)
            assertEquals(ruEn("с", "s"), descriptor.unit)
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(id, AutomationSignalSource.APP),
                ),
            )
        }
        assertEquals(22, ExternalApiConstants.CATALOG_VERSION)
        assertEquals(1_000L, UptimeSignals.SAMPLE_PERIOD_MS)
        assertEquals(
            ruEn("Время работы фоновой службы", "Background service uptime"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S),
        )
        assertEquals(
            ruEn("Время работы Android", "Android uptime"),
            AutomationParameterLabels.signalLabel(AutomationSignalId.ANDROID_UPTIME_S),
        )
        assertTrue(
            AutomationSignalCatalog.signalKeywords(AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S)
                .contains("uptime"),
        )
        assertTrue(
            AutomationSignalCatalog.signalKeywords(AutomationSignalId.ANDROID_UPTIME_S)
                .contains("android"),
        )
    }

    @Test
    fun serviceUptime_unavailableUntilReady() {
        assertEquals(null, AutomationUiSnapshot.serviceUptimeSeconds(5_000L))
        AutomationUiSnapshot.setServiceReady(1_000L)
        assertEquals(4.0, AutomationUiSnapshot.serviceUptimeSeconds(5_000L)!!, 0.0)
        AutomationUiSnapshot.setServiceRunning(false)
        assertEquals(null, AutomationUiSnapshot.serviceUptimeSeconds(9_000L))
    }

    @Test
    fun serviceUptimeFlow_emitsSecondsWhenReady() = runBlocking {
        AutomationUiSnapshot.setServiceReady(1_000L)
        val value = uptimeSignalFlow(
            AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S,
            nowElapsedMs = { 3_500L },
            periodMs = 60_000L,
        ).first()
        assertEquals(2.0, (value as AutomationSignalValue.Number).value, 0.0)
    }

    @Test
    fun serviceUptimeFlow_unavailableWhenStopped() = runBlocking {
        val value = uptimeSignalFlow(
            AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S,
            nowElapsedMs = { 10_000L },
            periodMs = 60_000L,
        ).first()
        assertEquals(AutomationSignalValue.Unavailable, value)
    }

    @Test
    fun androidUptimeFlow_emitsWholeSeconds() = runBlocking {
        val value = uptimeSignalFlow(
            AutomationSignalId.ANDROID_UPTIME_S,
            nowElapsedMs = { 12_345L },
            periodMs = 60_000L,
        ).first()
        assertEquals(12.0, (value as AutomationSignalValue.Number).value, 0.0)
    }

    @Test
    fun voiceAliases_includeSpokenUptime() {
        val service = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S,
            "Время работы фоновой службы",
        )
        assertTrue(service.contains("время работы службы"))
        val android = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.ANDROID_UPTIME_S,
            "Время работы Android",
        )
        assertTrue(android.contains("время работы android"))
    }
}
