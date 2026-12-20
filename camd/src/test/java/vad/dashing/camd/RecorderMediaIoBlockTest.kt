package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderMediaIoBlockTest {

    @Test
    fun staysBlockedWhileWritableBeforeRetryDeadline() {
        val parkedAt = 1_000L
        var state = RecorderMediaIoBlock.engage(parkedAt)
        assertTrue(state.blocked)
        assertEquals(parkedAt + RecorderMediaIoBlock.FIRST_RETRY_MS, state.nextRetryAtMs)

        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = parkedAt + 1_000L)
        assertTrue(state.blocked)
        assertFalse(state.probing)
        assertFalse(state.seenUnwritable)
        assertFalse(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))
    }

    @Test
    fun probesWhenWritableAfterRetryEvenIfNeverUnwritable() {
        val parkedAt = 1_000L
        var state = RecorderMediaIoBlock.engage(parkedAt)
        val retryAt = state.nextRetryAtMs
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = retryAt)
        assertFalse(state.blocked)
        assertTrue(state.probing)
        assertFalse(state.seenUnwritable)
        assertTrue(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))

        state = RecorderMediaIoBlock.assignProbe(state, inputId = 9, nowMs = retryAt)
        assertEquals(9, state.probeInputId)
        assertTrue(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))
        assertFalse(RecorderMediaIoBlock.allowsSegment(state, inputId = 8))
    }

    @Test
    fun remountClearsRetryWait() {
        val parkedAt = 1_000L
        var state = RecorderMediaIoBlock.engage(parkedAt)
        state = RecorderMediaIoBlock.afterProbe(state, writable = false, nowMs = parkedAt + 500L)
        assertTrue(state.blocked)
        assertTrue(state.seenUnwritable)
        // Folder writes again before the backoff deadline — remount, probe immediately.
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = parkedAt + 600L)
        assertFalse(state.blocked)
        assertTrue(state.probing)
    }

    @Test
    fun probeHoldLetsOtherCamerasResume() {
        val parkedAt = 0L
        var state = RecorderMediaIoBlock.engage(parkedAt)
        val retryAt = state.nextRetryAtMs
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = retryAt)
        state = RecorderMediaIoBlock.assignProbe(state, inputId = 9, nowMs = retryAt)

        val tooSoon = retryAt + RecorderMediaIoBlock.PROBE_HOLD_MS - 1
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = tooSoon)
        assertTrue(state.probing)
        assertFalse(RecorderMediaIoBlock.allowsSegment(state, inputId = 8))

        val held = retryAt + RecorderMediaIoBlock.PROBE_HOLD_MS
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = held)
        assertEquals(RecorderMediaIoBlock.clear(), state)
        assertTrue(RecorderMediaIoBlock.allowsSegment(state, inputId = 8))
        assertTrue(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))
    }

    @Test
    fun failedProbeReParksWithLongerBackoff() {
        val parkedAt = 0L
        var state = RecorderMediaIoBlock.engage(parkedAt)
        assertEquals(1, state.consecutiveParks)
        assertEquals(RecorderMediaIoBlock.FIRST_RETRY_MS, RecorderMediaIoBlock.retryDelayMs(1))

        val retryAt = state.nextRetryAtMs
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = retryAt)
        state = RecorderMediaIoBlock.assignProbe(state, inputId = 9, nowMs = retryAt)

        val failedAt = retryAt + 200L
        state = RecorderMediaIoBlock.engage(failedAt, previous = state)
        assertTrue(state.blocked)
        assertFalse(state.probing)
        assertEquals(2, state.consecutiveParks)
        assertEquals(failedAt + RecorderMediaIoBlock.retryDelayMs(2), state.nextRetryAtMs)
        assertTrue(state.nextRetryAtMs - failedAt > RecorderMediaIoBlock.FIRST_RETRY_MS)

        // Still writable, but the new deadline has not passed — do not open another stub.
        state = RecorderMediaIoBlock.afterProbe(
            state,
            writable = true,
            nowMs = failedAt + RecorderMediaIoBlock.FIRST_RETRY_MS,
        )
        assertTrue(state.blocked)
        assertFalse(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))
    }

    @Test
    fun siblingFaultWhileParkedKeepsSchedule() {
        val parkedAt = 5_000L
        val first = RecorderMediaIoBlock.engage(parkedAt)
        val second = RecorderMediaIoBlock.engage(parkedAt + 100L, previous = first)
        assertEquals(first, second)
    }

    @Test
    fun unwritableKeepsBlockedAndDoesNotProbe() {
        var state = RecorderMediaIoBlock.engage(0L)
        state = RecorderMediaIoBlock.afterProbe(state, writable = false, nowMs = 60_000L)
        assertTrue(state.blocked)
        assertTrue(state.seenUnwritable)
        assertFalse(state.probing)
        assertFalse(RecorderMediaIoBlock.allowsSegment(state, inputId = 9))
    }

    @Test
    fun volumeLossDuringProbeParksUntilWritable() {
        var state = RecorderMediaIoBlock.engage(0L)
        val retryAt = state.nextRetryAtMs
        state = RecorderMediaIoBlock.afterProbe(state, writable = true, nowMs = retryAt)
        state = RecorderMediaIoBlock.assignProbe(state, inputId = 9, nowMs = retryAt)
        state = RecorderMediaIoBlock.afterProbe(state, writable = false, nowMs = retryAt + 100L)
        assertTrue(state.blocked)
        assertTrue(state.seenUnwritable)
        assertFalse(state.probing)
        assertNull(state.probeInputId)
    }

    @Test
    fun clearResetsLatch() {
        assertEquals(
            RecorderMediaIoBlock.clear(),
            RecorderMediaIoBlock.afterProbe(RecorderMediaIoBlock.clear(), writable = false, nowMs = 1L),
        )
        assertTrue(RecorderMediaIoBlock.allowsSegment(RecorderMediaIoBlock.clear(), inputId = 9))
    }

    @Test
    fun retryDelayCapsAtMax() {
        assertEquals(RecorderMediaIoBlock.FIRST_RETRY_MS, RecorderMediaIoBlock.retryDelayMs(1))
        assertEquals(RecorderMediaIoBlock.MAX_RETRY_MS, RecorderMediaIoBlock.retryDelayMs(8))
        assertTrue(RecorderMediaIoBlock.retryDelayMs(3) > RecorderMediaIoBlock.retryDelayMs(2))
    }
}
