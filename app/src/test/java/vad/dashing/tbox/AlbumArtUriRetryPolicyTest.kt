package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumArtUriRetryPolicyTest {

    @Test
    fun shouldRetryWithinCycle_allowsConfiguredRetriesOnly() {
        assertTrue(AlbumArtUriRetryPolicy.shouldRetryWithinCycle(0))
        assertTrue(AlbumArtUriRetryPolicy.shouldRetryWithinCycle(1))
        assertTrue(AlbumArtUriRetryPolicy.shouldRetryWithinCycle(2))
        // Cycle exhausted: the failure goes into cooldown, not an endless tight loop.
        assertFalse(AlbumArtUriRetryPolicy.shouldRetryWithinCycle(3))
        assertFalse(AlbumArtUriRetryPolicy.shouldRetryWithinCycle(99))
    }

    @Test
    fun retryDelayMs_growsThenClampsToLastSlot() {
        assertEquals(1_000L, AlbumArtUriRetryPolicy.retryDelayMs(0))
        assertEquals(3_000L, AlbumArtUriRetryPolicy.retryDelayMs(1))
        assertEquals(7_000L, AlbumArtUriRetryPolicy.retryDelayMs(2))
        assertEquals(7_000L, AlbumArtUriRetryPolicy.retryDelayMs(3))
        // Out-of-range attempts clamp instead of throwing.
        assertEquals(1_000L, AlbumArtUriRetryPolicy.retryDelayMs(-1))
    }

    @Test
    fun retrySlotCount_coversEveryRetryInACycle() {
        // One backoff slot must exist for each retry after the first attempt.
        assertEquals(
            AlbumArtUriRetryPolicy.TOTAL_ATTEMPTS_PER_CYCLE - 1,
            AlbumArtUriRetryPolicy.retrySlotCount,
        )
    }

    @Test
    fun cooldownExpired_waitsFullCooldownThenAllowsRetry() {
        val failedAt = 1_000_000L
        val cooldown = AlbumArtUriRetryPolicy.COOLDOWN_AFTER_CYCLE_MS
        assertFalse(AlbumArtUriRetryPolicy.cooldownExpired(failedAt, failedAt + cooldown - 1))
        assertTrue(AlbumArtUriRetryPolicy.cooldownExpired(failedAt, failedAt + cooldown))
        assertTrue(AlbumArtUriRetryPolicy.cooldownExpired(failedAt, failedAt + cooldown + 60_000))
    }

    @Test
    fun cooldownExpired_neverFailedEntry_isAlreadyExpired() {
        // failedAt = 0 means "no failure recorded" (or cooldown reset by connectivity):
        // any device up longer than the cooldown retries on the next publish.
        val cooldown = AlbumArtUriRetryPolicy.COOLDOWN_AFTER_CYCLE_MS
        assertTrue(AlbumArtUriRetryPolicy.cooldownExpired(0L, cooldown))
        assertTrue(AlbumArtUriRetryPolicy.cooldownExpired(0L, cooldown * 100))
        // …but not before the device has been up for the cooldown itself.
        assertFalse(AlbumArtUriRetryPolicy.cooldownExpired(0L, cooldown - 1))
    }

    @Test
    fun timeoutsAndRedirects_areGenerousForSlowCarInternet() {
        assertTrue(AlbumArtUriRetryPolicy.CONNECT_TIMEOUT_MS >= 8_000)
        assertTrue(AlbumArtUriRetryPolicy.READ_TIMEOUT_MS >= 8_000)
        assertTrue(AlbumArtUriRetryPolicy.MAX_REDIRECTS >= 3)
    }
}
