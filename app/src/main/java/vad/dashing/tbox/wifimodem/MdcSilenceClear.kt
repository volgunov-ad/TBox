package vad.dashing.tbox.wifimodem

/**
 * Policy for TBox MDC soft-miss silence clear of shared net/APN sinks.
 *
 * Clear is allowed only after at least one successful answer in the current
 * updater run ([armed]), and only once consecutive unanswered polls exceed
 * [missThresholdExclusive] (same `> 2` gate as [vad.dashing.tbox.BackgroundService]).
 */
object MdcSilenceClear {
    const val DEFAULT_MISS_THRESHOLD_EXCLUSIVE: Int = 2

    fun shouldClear(
        missCount: Int,
        armed: Boolean,
        missThresholdExclusive: Int = DEFAULT_MISS_THRESHOLD_EXCLUSIVE,
    ): Boolean = armed && missCount > missThresholdExclusive
}
