package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderOsdPollTest {

    @Test
    fun due_firstAndInterval() {
        assertTrue(RecorderOsdPoll.due(1_000L, 0L, 2))
        assertFalse(RecorderOsdPoll.due(2_500L, 1_000L, 2))
        assertTrue(RecorderOsdPoll.due(3_000L, 1_000L, 2))
    }

    @Test
    fun sleepMs_usesSoonestEnabledChannel() {
        val settings = RecorderOsdSettings(
            speedEnabled = true,
            speedPollSec = 2,
            coordsEnabled = true,
            coordsPollSec = 5,
        )
        // Speed due in 1500 ms (2 s interval), coords in 4500 ms → 1500.
        assertEquals(
            1_500L,
            RecorderOsdPoll.sleepMs(settings, nowMs = 1_500L, lastSpeedPollMs = 1_000L, lastCoordsPollMs = 1_000L),
        )
        // Nothing enabled → idle pause.
        assertEquals(5_000L, RecorderOsdPoll.sleepMs(RecorderOsdSettings(), 0L, 0L, 0L))
        // First poll immediately.
        assertEquals(
            0L,
            RecorderOsdPoll.sleepMs(
                RecorderOsdSettings(speedEnabled = true, speedPollSec = 2),
                nowMs = 10L,
                lastSpeedPollMs = 0L,
                lastCoordsPollMs = 0L,
            ),
        )
    }
}
