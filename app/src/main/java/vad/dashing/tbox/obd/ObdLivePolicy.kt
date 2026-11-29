package vad.dashing.tbox.obd

/** When a stored OBD sample is still young enough to show as live. */
object ObdValueStaleness {
    const val STALE_AFTER_MS = 5_000L

    /** True while [atMs] is at most [staleAfterMs] before [nowMs]. A missing stamp is stale. */
    fun isFresh(atMs: Long?, nowMs: Long, staleAfterMs: Long = STALE_AFTER_MS): Boolean {
        if (atMs == null) return false
        return nowMs - atMs <= staleAfterMs
    }
}

/**
 * After [NO_DATA_STREAK_LIMIT] consecutive `NO DATA` / `UNABLE TO CONNECT` replies,
 * polling waits [BACKOFF_MS] before the next round. A decoded sample clears the streak.
 */
object ObdPollBackoff {
    const val NO_DATA_STREAK_LIMIT = 5
    const val BACKOFF_MS = 5_000L

    /** Pause at the end of every manager loop turn, including while backing off. */
    const val LOOP_IDLE_MS = 250L

    fun isNoDataOrUnable(raw: String): Boolean {
        val upper = Elm327Protocol.normalizeResponse(raw).uppercase()
        return upper.contains("NO DATA") || upper.contains("UNABLE TO CONNECT")
    }

    fun nextStreak(streak: Int, noDataOrUnable: Boolean, goodData: Boolean): Int = when {
        goodData -> 0
        noDataOrUnable -> streak + 1
        else -> streak
    }

    fun roundDelayMs(streak: Int): Long =
        if (streak >= NO_DATA_STREAK_LIMIT) BACKOFF_MS else 0L

    /**
     * Never 0. [streak] does not shorten this pause: the 5 s backoff is a separate
     * sliced wait, and an empty interest set must not spin the loop.
     */
    fun loopIdleDelayMs(streak: Int): Long = when (roundDelayMs(streak)) {
        else -> LOOP_IDLE_MS
    }

    /**
     * Stop a sliced backoff wait so a DTC, VIN, or terminal command is not held
     * for the whole [BACKOFF_MS]. [interestUnchanged] is false when the polled set changed.
     */
    fun shouldAbortBackoffWait(
        running: Boolean,
        highPriority: Boolean,
        rawQueueNonEmpty: Boolean,
        interestUnchanged: Boolean,
    ): Boolean = !running || highPriority || rawQueueNonEmpty || !interestUnchanged
}
