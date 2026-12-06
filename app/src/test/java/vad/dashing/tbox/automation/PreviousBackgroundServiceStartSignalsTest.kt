package vad.dashing.tbox.automation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(20, ExternalApiConstants.CATALOG_VERSION)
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
        val minutesHint = AutomationSignalCatalog.get(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
        ).typicalRange
        assertTrue(minutesHint.contains("elapsedRealtime"))
        assertTrue(minutesHint.contains("boot_id"))
        assertFalse(minutesHint.contains("Сдвиг системных часов влияет на возраст"))
    }

    @Test
    fun readKernelBootUuid_readsTrimmedFileOrEmpty() {
        val file = java.io.File.createTempFile("tbox-boot-id-", ".txt")
        try {
            file.writeText("  abcd-ef01-2345  \n")
            assertEquals(
                "abcd-ef01-2345",
                BackgroundServiceStartHistory.readKernelBootUuid(file.absolutePath),
            )
            assertEquals(
                "",
                BackgroundServiceStartHistory.readKernelBootUuid("/no/such/boot_id"),
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun pureAge_minutesAndEpoch() {
        assertNull(
            BackgroundServiceStartHistory.minutesSince(
                previous = null,
                nowEpochMs = 1_000L,
            ),
        )
        assertNull(
            BackgroundServiceStartHistory.minutesSince(
                previous = BackgroundServiceStartHistory.StartMark(epochMs = -1L),
                nowEpochMs = 1_000L,
            ),
        )
        assertEquals(
            20.0,
            BackgroundServiceStartHistory.minutesSince(
                previous = BackgroundServiceStartHistory.StartMark(epochMs = 1_000_000L),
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
    fun sameBoot_usesElapsedEvenWhenWallClockJumps() {
        val previous = BackgroundServiceStartHistory.StartMark(
            epochMs = 1_700_000_000_000L,
            elapsedMs = 10L * 60_000L,
            bootId = 42L,
        )
        // Wall clock jumped +2h; elapsed advanced only 15 minutes.
        assertEquals(
            15.0,
            BackgroundServiceStartHistory.minutesSince(
                previous = previous,
                nowEpochMs = previous.epochMs + 2L * 60L * 60_000L + 15L * 60_000L,
                nowElapsedMs = previous.elapsedMs + 15L * 60_000L,
                nowBootId = 42L,
            )!!,
            0.0,
        )
    }

    @Test
    fun crossBoot_fallsBackToWallClock() {
        val previous = BackgroundServiceStartHistory.StartMark(
            epochMs = 1_700_000_000_000L,
            elapsedMs = 10L * 60_000L,
            bootId = 42L,
        )
        assertEquals(
            90.0,
            BackgroundServiceStartHistory.minutesSince(
                previous = previous,
                nowEpochMs = previous.epochMs + 90L * 60_000L,
                nowElapsedMs = 5L * 60_000L,
                nowBootId = 43L,
            )!!,
            0.0,
        )
    }

    @Test
    fun legacyEpochOnly_fallsBackToWallClock() {
        val previous = BackgroundServiceStartHistory.StartMark(
            epochMs = 1_700_000_000_000L,
        )
        assertEquals(
            20.0,
            BackgroundServiceStartHistory.minutesSince(
                previous = previous,
                nowEpochMs = previous.epochMs + 20L * 60_000L,
                nowElapsedMs = 999L * 60_000L,
                nowBootId = 7L,
            )!!,
            0.0,
        )
    }

    @Test
    fun sameBoot_helperMatchesBootCountAndWallMarkSlop() {
        assertTrue(BackgroundServiceStartHistory.sameBoot(7L, 7L))
        assertFalse(BackgroundServiceStartHistory.sameBoot(7L, 8L))
        assertFalse(BackgroundServiceStartHistory.sameBoot(0L, 7L))
        val mark = BackgroundServiceStartHistory.bootMark(2_000_000_000L, 60_000L)
        assertTrue(BackgroundServiceStartHistory.sameBoot(mark, mark + 5_000L))
        assertFalse(BackgroundServiceStartHistory.sameBoot(mark, mark + 20_000L))
    }

    @Test
    fun sameBoot_kernelUuidWinsOverNtpShiftedWallMark() {
        val uuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val mark = BackgroundServiceStartHistory.bootMark(2_000_000_000L, 60_000L)
        // A9-scale SNTP jump (~+4911 s) moves wall-minus-elapsed far past ±15 s slop.
        val afterNtp = mark + 4_911_000L
        assertFalse(BackgroundServiceStartHistory.sameBoot(mark, afterNtp))
        assertTrue(
            BackgroundServiceStartHistory.sameBoot(
                savedBootId = mark,
                nowBootId = afterNtp,
                savedBootUuid = uuid,
                nowBootUuid = uuid,
            ),
        )
        assertFalse(
            BackgroundServiceStartHistory.sameBoot(
                savedBootId = mark,
                nowBootId = afterNtp,
                savedBootUuid = uuid,
                nowBootUuid = "ffffffff-0000-1111-2222-333333333333",
            ),
        )
    }

    @Test
    fun sameBoot_withoutBootCount_uuidKeepsElapsedAfterNtpJump() {
        val uuid = "11111111-2222-3333-4444-555555555555"
        val previous = BackgroundServiceStartHistory.StartMark(
            epochMs = 1_700_000_000_000L,
            elapsedMs = 10L * 60_000L,
            bootId = BackgroundServiceStartHistory.bootMark(1_700_000_000_000L, 10L * 60_000L),
            bootUuid = uuid,
        )
        val elapsedAgeMs = 15L * 60_000L
        val ntpJumpMs = 4_911_000L
        val nowElapsed = previous.elapsedMs + elapsedAgeMs
        val nowEpoch = previous.epochMs + elapsedAgeMs + ntpJumpMs
        val nowBootId = BackgroundServiceStartHistory.bootMark(nowEpoch, nowElapsed)
        // Wall-mark alone would disagree; uuid keeps same-boot → elapsed minutes.
        assertFalse(BackgroundServiceStartHistory.sameBoot(previous.bootId, nowBootId))
        assertEquals(
            15.0,
            BackgroundServiceStartHistory.minutesSince(
                previous = previous,
                nowEpochMs = nowEpoch,
                nowElapsedMs = nowElapsed,
                nowBootId = nowBootId,
                nowBootUuid = uuid,
            )!!,
            0.0,
        )
        // Reboot: new uuid → wall-clock age (includes the NTP-shaped wall gap).
        assertEquals(
            ((elapsedAgeMs + ntpJumpMs) / 60_000L).toDouble(),
            BackgroundServiceStartHistory.minutesSince(
                previous = previous,
                nowEpochMs = nowEpoch,
                nowElapsedMs = nowElapsed,
                nowBootId = nowBootId,
                nowBootUuid = "99999999-8888-7777-6666-555555555555",
            )!!,
            0.0,
        )
    }

    @Test
    fun recordSuccessfulStart_keepsPreviousAnchoredAcrossReady() {
        val t0 = 1_700_000_000_000L
        val e0 = 5L * 60_000L
        BackgroundServiceStartHistory.useInMemoryStoreForTests(bootId = 3L)
        assertNull(BackgroundServiceStartHistory.previousStartEpochMs())

        BackgroundServiceStartHistory.recordSuccessfulStart(
            context = null,
            nowEpochMs = t0,
            nowElapsedMs = e0,
            bootId = 3L,
        )
        // First-ever Ready: no previous session yet.
        assertNull(BackgroundServiceStartHistory.previousStartEpochMs())

        BackgroundServiceStartHistory.resetForTests()
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = t0,
            storedElapsedMs = e0,
            storedBootId = 3L,
            bootId = 3L,
        )
        // New process: peek shows last start as previous before Ready.
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())
        assertEquals(
            15.0,
            BackgroundServiceStartHistory.minutesSincePreviousStart(
                nowEpochMs = t0 + 15L * 60_000L,
                nowElapsedMs = e0 + 15L * 60_000L,
                bootId = 3L,
            )!!,
            0.0,
        )

        val t1 = t0 + 30L * 60_000L
        val e1 = e0 + 30L * 60_000L
        BackgroundServiceStartHistory.recordSuccessfulStart(
            context = null,
            nowEpochMs = t1,
            nowElapsedMs = e1,
            bootId = 3L,
        )
        // After Ready, previous stays t0 (not t1).
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())
        assertEquals(
            30.0,
            BackgroundServiceStartHistory.minutesSincePreviousStart(
                nowEpochMs = t1 + 2L * 60L * 60_000L, // wall jump must not matter
                nowElapsedMs = e1,
                bootId = 3L,
            )!!,
            0.0,
        )
        assertEquals(
            (t0 / 1000L).toDouble(),
            BackgroundServiceStartHistory.previousStartEpochSeconds()!!,
            0.0,
        )
    }

    @Test
    fun recordSuccessfulStart_secondReadySameProcessKeepsPrevious() {
        val t0 = 1_700_000_000_000L
        val e0 = 10L * 60_000L
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = t0,
            storedElapsedMs = e0,
            storedBootId = 5L,
            bootId = 5L,
        )
        val t1 = t0 + 40L * 60_000L
        val e1 = e0 + 40L * 60_000L
        BackgroundServiceStartHistory.recordSuccessfulStart(
            context = null,
            nowEpochMs = t1,
            nowElapsedMs = e1,
            bootId = 5L,
        )
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())

        // Second Ready soon after (stuck relaunch / new engine): must not rotate to t1.
        val t2 = t1 + 5_000L
        val e2 = e1 + 5_000L
        BackgroundServiceStartHistory.recordSuccessfulStart(
            context = null,
            nowEpochMs = t2,
            nowElapsedMs = e2,
            bootId = 5L,
        )
        assertEquals(t0, BackgroundServiceStartHistory.previousStartEpochMs())
        assertEquals(
            40.0,
            BackgroundServiceStartHistory.minutesSincePreviousStart(
                nowEpochMs = t2,
                nowElapsedMs = e2,
                bootId = 5L,
            )!!,
            0.0,
        )
        // Prefs still refresh to the latest Ready for the next process.
        BackgroundServiceStartHistory.forgetSessionForTests()
        assertEquals(t2, BackgroundServiceStartHistory.previousStartEpochMs())
    }

    @Test
    fun minutesFlow_emitsAgeWhenPreviousKnown() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = 1_000_000L,
            storedElapsedMs = 1_000L,
            storedBootId = 9L,
            bootId = 9L,
        )
        val value = previousBackgroundServiceStartFlow(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            nowEpochMs = { 1_000_000L + 45L * 60_000L },
            nowElapsedMs = { 1_000L + 45L * 60_000L },
            periodMs = 60_000L,
        ).first()
        assertEquals(45.0, (value as AutomationSignalValue.Number).value, 0.0)
    }

    @Test
    fun minutesFlow_unavailableWithoutPrevious() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests(bootId = 1L)
        val value = previousBackgroundServiceStartFlow(
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
            nowEpochMs = { 9_000_000L },
            nowElapsedMs = { 9_000L },
            periodMs = 60_000L,
        ).first()
        assertEquals(AutomationSignalValue.Unavailable, value)
    }

    @Test
    fun epochFlow_emitsWholeSeconds() = runBlocking {
        BackgroundServiceStartHistory.useInMemoryStoreForTests(
            storedEpochMs = 1_700_000_123_456L,
            storedElapsedMs = 12_000L,
            storedBootId = 2L,
            bootId = 2L,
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
