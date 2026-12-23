package vad.dashing.tbox

/**
 * Retry / backoff policy for album-art URI fetches (music widget cover).
 *
 * A failed fetch must NOT be cached forever: on a flaky connection the cover has to appear
 * once the network recovers. A failed cycle records its end time; the next media publish
 * starts a new cycle after [COOLDOWN_AFTER_CYCLE_MS], and a connectivity callback expires
 * the cooldown immediately when the network comes back.
 */
object AlbumArtUriRetryPolicy {
    /** Total fetch attempts per cycle (first try + in-cycle retries). */
    const val TOTAL_ATTEMPTS_PER_CYCLE = 4

    /** Delay before retry attempt N+1 after attempt N failed; the last value repeats. */
    private val RETRY_DELAYS_MS = longArrayOf(1_000L, 3_000L, 7_000L)

    /** Pause after a fully failed cycle before the same URI is fetched again. */
    const val COOLDOWN_AFTER_CYCLE_MS = 30_000L

    /** Socket timeouts — slow car internet gets more time than the old 4 s. */
    const val CONNECT_TIMEOUT_MS = 8_000
    const val READ_TIMEOUT_MS = 8_000

    /**
     * Max manual redirects. [java.net.HttpURLConnection] does not follow redirects that
     * change the protocol (http→https is common on music CDNs), so they are followed here.
     */
    const val MAX_REDIRECTS = 5

    /** Number of backoff slots; must cover every retry inside one cycle. */
    val retrySlotCount: Int
        get() = RETRY_DELAYS_MS.size

    /** Whether another attempt follows the given (zero-based) failed attempt inside a cycle. */
    fun shouldRetryWithinCycle(failedAttempt: Int): Boolean =
        failedAttempt < TOTAL_ATTEMPTS_PER_CYCLE - 1

    /** Delay before the next attempt after `failedAttempt` failed. */
    fun retryDelayMs(failedAttempt: Int): Long {
        val index = failedAttempt.coerceIn(0, RETRY_DELAYS_MS.lastIndex)
        return RETRY_DELAYS_MS[index]
    }

    /**
     * True when a cycle that failed at [failedAtElapsedRealtimeMs] may start again at
     * [nowElapsedRealtimeMs]. [failedAtElapsedRealtimeMs] = 0 means "no failure recorded"
     * (or connectivity-reset), which is expired for any device up longer than the cooldown.
     */
    fun cooldownExpired(failedAtElapsedRealtimeMs: Long, nowElapsedRealtimeMs: Long): Boolean =
        nowElapsedRealtimeMs - failedAtElapsedRealtimeMs >= COOLDOWN_AFTER_CYCLE_MS
}
