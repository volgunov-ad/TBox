package vad.dashing.tbox.automation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.ruEn

class PreviousBackgroundServiceStartSignalsTest {

    @Before
    fun setUp() {
        BackgroundServiceStartHistory.resetForTests()
    }

    @After
    fun tearDown() {
        BackgroundServiceStartHistory.resetForTests()
    }

    @Test
    fun catalog_exposesPreviousStartSignalsInAppGroup() {
        val ids = listOf(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START to
                "minutes_since_previous_background_service_start",
            AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S to
                "previous_background_service_start_epoch_s",
        )
        ids.forEach { (id, storageKey) ->
            val descriptor = AutomationSignalCatalog.get(id)
            assertEquals(storageKey, id.storageKey)
            assertEquals(AutomationSignalValueType.NUMBER, id.valueType)
            assertEquals(setOf(AutomationSignalSource.APP), descriptor.sources)
            assertEquals(AutomationSignalGroup.APP, descriptor.group)
            assertNotNull(
                AutomationSignalReads.flowFor(
                    AutomationSignalKey(id, AutomationSignalSource.APP),
                ),
            )
        }
        assertEquals(ruEn("мин", "min"), AutomationSignalCatalog.get(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
        ).unit)
        assertEquals(ruEn("с", "s"), AutomationSignalCatalog.get(
            AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S,
        ).unit)
        assertEquals(19, ExternalApiConstants.CATALOG_VERSION)
        assertEquals(5_000L, BackgroundServiceStartHistory.SAMPLE_PERIOD_MS)
        assertEquals(
            ruEn(
                "Минут с предыдущего запуска службы",
                "Minutes since previous service start",
            ),
            AutomationParameterLabels.signalLabel(
                AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            ),
        )
        assertTrue(
            AutomationSignalCatalog.signalKeywords(
                AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            ).contains("предыдущий"),
        )
    }

    @Test
    fun pureAge_minutesAndEpoch() {
        assertNull(BackgroundServiceStartHistory.minutesSince(null, 1_000L))
        assertNull(BackgroundServiceStartHistory.minutesSince(-1L, 1_000L))
        assertEquals(
            20.0,
            BackgroundServiceStartHistory.minutesSince(
                previousEpochMs = 1_000_000L,
                nowEpochMs = 1_000_000L + 20L * 60_000L + 30_000L,
            )!!,
            0.0,
        )
        assertEquals(
            1_700.0,
            BackgroundServiceStartHistory.epochSeconds(1_700_123L)!!,
            0.0,
        )
    }

    @Test
    fun recordSuccessfulStart_keepsPreviousAnchoredAcrossReady() {
        val t0 = 1_700_000_000_000L
        BackgroundServiceStartHistory.useInMemoryStoreForTests()
        assertNull(BackgroundServiceStartHistory.previousStartEpochMs())

        BackgroundServiceStartHistory.recordSuccessfulStart(context = null, nowEpochMs = t0)
        // First-ever Ready: no previous session yet.
        assertNull(BackgroundServiceStartHistory.previousStartEpochMs())

        BackgroundServiceStartHistory.resetForTests()
        BackgroundServiceStartHistory.useInMemoryStoreForTests(storedEpochMs = t0)
        // New process: peek shows last start as previous before Ready.
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())
        assertEquals(
            15.0,
            BackgroundServiceStartHistory.minutesSincePreviousStart(
                nowEpochMs = t0 + 15L * 60_000L,
            )!!,
            0.0,
        )

        val t1 = t0 + 30L * 60_000L
        BackgroundServiceStartHistory.recordSuccessfulStart(context = null, nowEpochMs = t1)
        // After Ready, previous stays t0 (not t1).
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())
        assertEquals(
            30.0,
            BackgroundServiceStartHistory.minutesSincePreviousStart(nowEpochMs = t1)!!,
            0.0,
        )
        assertEquals(
            (t0 / 1000L).toDouble(),
            BackgroundServiceStartHistory.previousStartEpochSeconds()!!,
            0.0,
        )
    }

    @Test
    fun minutesFlow_emitsAgeWhenPreviousKnown() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = 1_000_000L,
        )
        val value = previousBackgroundServiceStartFlow(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            nowEpochMs = { 1_000_000L + 45L * 60_000L },
            periodMs = 60_000L,
        ).first()
        assertEquals(45.0, (value as AutomationSignalValue.Number).value, 0.0)
    }

    @Test
    fun minutesFlow_unavailableWithoutPrevious() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests()
        val value = previousBackgroundServiceStartFlow(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            nowEpochMs = { 9_000_000L },
            periodMs = 60_000L,
        ).first()
        assertEquals(AutomationSignalValue.Unavailable, value)
    }

    @Test
    fun epochFlow_emitsWholeSeconds() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = 1_700_000_123_456L,
        )
        val value = previousBackgroundServiceStartFlow(
            AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S,
            periodMs = 60_000L,
        ).first()
        assertEquals(1_700_000_123.0, (value as AutomationSignalValue.Number).value, 0.0)
    }

    @Test
    fun voiceAliases_includeSpokenPreviousStart() {
        val minutes = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            "Минут с предыдущего запуска службы",
        )
        assertTrue(minutes.contains("минут с предыдущего запуска"))
        val epoch = ExternalApiVoiceAliasesRu.forSignal(
            AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S,
            "Предыдущий запуск службы (epoch, с)",
        )
        assertTrue(epoch.contains("время предыдущего запуска службы"))
    }
}
