package vad.dashing.tbox.wifimodem

/**
 * Policy for TBox MDC soft-miss silence clear of shared net/APN sinks.
 *
 * Clear is allowed only after at least one successful answer in the current
 * updater run ([armed]), only while the MDC path is available ([mdcAvailable]),
 * and only once consecutive unanswered polls exceed [missThresholdExclusive]
 * (same `> 2` gate as [vad.dashing.tbox.BackgroundService]).
 *
 * When MDC is intentionally STOP/SUSPEND (see [MdcModemPath]), [mdcAvailable]
 * must be false so «Модем → Данные» is not wiped while answers cannot arrive.
 */
object MdcSilenceClear {
    const val DEFAULT_MISS_THRESHOLD_EXCLUSIVE: Int = 2

    fun shouldClear(
        missCount: Int,
        armed: Boolean,
        mdcAvailable: Boolean = true,
        missThresholdExclusive: Int = DEFAULT_MISS_THRESHOLD_EXCLUSIVE,
    ): Boolean = mdcAvailable && armed && missCount > missThresholdExclusive
}
