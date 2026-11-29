package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdValueStalenessTest {
    @Test
    fun freshAtAndInsideFiveSeconds() {
        assertTrue(ObdValueStaleness.isFresh(atMs = 1_000L, nowMs = 1_000L))
        assertTrue(ObdValueStaleness.isFresh(atMs = 1_000L, nowMs = 6_000L))
    }

    @Test
    fun staleWhenOlderThanFiveSecondsOrMissing() {
        assertTrue(!ObdValueStaleness.isFresh(atMs = 1_000L, nowMs = 6_001L))
        assertTrue(!ObdValueStaleness.isFresh(atMs = null, nowMs = 6_000L))
    }
}

class ObdPollBackoffTest {
    @Test
    fun backoffStartsAfterFiveNoDataReplies() {
        var streak = 0
        repeat(4) {
            streak = ObdPollBackoff.nextStreak(streak, noDataOrUnable = true, goodData = false)
            assertEquals(0L, ObdPollBackoff.roundDelayMs(streak))
        }
        streak = ObdPollBackoff.nextStreak(streak, noDataOrUnable = true, goodData = false)
        assertEquals(5, streak)
        assertEquals(ObdPollBackoff.BACKOFF_MS, ObdPollBackoff.roundDelayMs(streak))
    }

    @Test
    fun goodDataClearsTheStreak() {
        val streak = ObdPollBackoff.nextStreak(streak = 5, noDataOrUnable = true, goodData = true)
        assertEquals(0, streak)
        assertEquals(0L, ObdPollBackoff.roundDelayMs(streak))
    }

    @Test
    fun otherRepliesLeaveTheStreak() {
        assertEquals(2, ObdPollBackoff.nextStreak(2, noDataOrUnable = false, goodData = false))
    }

    @Test
    fun detectsNoDataAndUnableToConnect() {
        assertTrue(ObdPollBackoff.isNoDataOrUnable("NO DATA"))
        assertTrue(ObdPollBackoff.isNoDataOrUnable("SEARCHING...\rUNABLE TO CONNECT\r>"))
        assertTrue(!ObdPollBackoff.isNoDataOrUnable("41 0C 1A F8"))
    }

    @Test
    fun loopIdleDelayIsNeverZero() {
        for (streak in listOf(0, 1, 4, 5, 100, -1)) {
            assertTrue(ObdPollBackoff.loopIdleDelayMs(streak) > 0L)
        }
        assertEquals(ObdPollBackoff.LOOP_IDLE_MS, ObdPollBackoff.loopIdleDelayMs(5))
    }

    @Test
    fun backoffWaitAbortsForStopPriorityRawOrInterestChange() {
        assertTrue(
            ObdPollBackoff.shouldAbortBackoffWait(
                running = false,
                highPriority = false,
                rawQueueNonEmpty = false,
                interestUnchanged = true,
            ),
        )
        assertTrue(
            ObdPollBackoff.shouldAbortBackoffWait(
                running = true,
                highPriority = true,
                rawQueueNonEmpty = false,
                interestUnchanged = true,
            ),
        )
        assertTrue(
            ObdPollBackoff.shouldAbortBackoffWait(
                running = true,
                highPriority = false,
                rawQueueNonEmpty = true,
                interestUnchanged = true,
            ),
        )
        assertTrue(
            ObdPollBackoff.shouldAbortBackoffWait(
                running = true,
                highPriority = false,
                rawQueueNonEmpty = false,
                interestUnchanged = false,
            ),
        )
        assertTrue(
            !ObdPollBackoff.shouldAbortBackoffWait(
                running = true,
                highPriority = false,
                rawQueueNonEmpty = false,
                interestUnchanged = true,
            ),
        )
    }
}
