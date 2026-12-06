package vad.dashing.camd

/**
 * Pure helpers for the Monitor signal poll schedule used by the recorder OSD.
 * Speed and coordinates are polled only when the matching overlay is enabled;
 * each channel uses its own interval and External API source.
 */
object RecorderOsdPoll {
    const val SIGNAL_SPEED = "car_speed"
    const val SIGNAL_COORDS = "geo_position"
    const val SOURCE_SPEED = "head_unit"
    const val SOURCE_COORDS = "app"

    /** Whether a channel is due for a poll at [nowMs]. */
    fun due(nowMs: Long, lastPollMs: Long, intervalSec: Int): Boolean {
        if (lastPollMs <= 0L) return true
        val intervalMs = RecorderOsdPrefs.clampPollSec(intervalSec, intervalSec).coerceAtLeast(1) * 1000L
        return nowMs - lastPollMs >= intervalMs
    }

    /**
     * Next wake delay while recording with Monitor overlays on.
     * Uses the soonest of the enabled channel intervals.
     */
    fun sleepMs(
        settings: RecorderOsdSettings,
        nowMs: Long,
        lastSpeedPollMs: Long,
        lastCoordsPollMs: Long,
    ): Long {
        if (!settings.needsMonitor) return 5_000L
        var soonest = Long.MAX_VALUE
        if (settings.speedEnabled) {
            val interval = RecorderOsdPrefs.clampPollSec(
                settings.speedPollSec,
                RecorderOsdPrefs.DEFAULT_SPEED_POLL_SEC,
            ) * 1000L
            val next = if (lastSpeedPollMs <= 0L) 0L else (lastSpeedPollMs + interval - nowMs).coerceAtLeast(0L)
            soonest = minOf(soonest, next)
        }
        if (settings.coordsEnabled) {
            val interval = RecorderOsdPrefs.clampPollSec(
                settings.coordsPollSec,
                RecorderOsdPrefs.DEFAULT_COORDS_POLL_SEC,
            ) * 1000L
            val next = if (lastCoordsPollMs <= 0L) 0L else (lastCoordsPollMs + interval - nowMs).coerceAtLeast(0L)
            soonest = minOf(soonest, next)
        }
        return if (soonest == Long.MAX_VALUE) 5_000L else soonest.coerceIn(0L, 30_000L)
    }
}
