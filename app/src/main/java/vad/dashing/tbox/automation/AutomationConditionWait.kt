package vad.dashing.tbox.automation

import kotlin.math.max
import kotlin.math.min

/** Default readiness poll while a short conditionWait is still in the responsive window. */
internal const val AUTOMATION_CONDITION_WAIT_BASE_POLL_MS = 250L

private const val POLL_BACKOFF_AFTER_1_MIN_MS = 60_000L
private const val POLL_BACKOFF_AFTER_5_MIN_MS = 5 * 60_000L
private const val POLL_BACKOFF_AFTER_30_MIN_MS = 30 * 60_000L
private const val POLL_AFTER_1_MIN_MS = 1_000L
private const val POLL_AFTER_5_MIN_MS = 2_000L
private const val POLL_AFTER_30_MIN_MS = 5_000L

/**
 * Poll interval for [awaitAutomationConditionWindow] based on elapsed wait time.
 *
 * Short waits stay at [basePollMillis] (250 ms) for quick admission. After 1 / 5 / 30 minutes
 * the interval steps up to 1 s / 2 s / 5 s so a window up to 24 h does not keep waking every
 * quarter-second. A larger custom [basePollMillis] is never reduced.
 */
internal fun automationConditionWaitPollMillis(
    elapsedFromWaitStartMs: Long,
    basePollMillis: Long = AUTOMATION_CONDITION_WAIT_BASE_POLL_MS,
): Long {
    val elapsed = elapsedFromWaitStartMs.coerceAtLeast(0L)
    val base = basePollMillis.coerceAtLeast(1L)
    val stepped = when {
        elapsed < POLL_BACKOFF_AFTER_1_MIN_MS -> base
        elapsed < POLL_BACKOFF_AFTER_5_MIN_MS -> POLL_AFTER_1_MIN_MS
        elapsed < POLL_BACKOFF_AFTER_30_MIN_MS -> POLL_AFTER_5_MIN_MS
        else -> POLL_AFTER_30_MIN_MS
    }
    return max(base, stepped)
}

/**
 * Wait until [isReady] is true or [waitMillis] elapses.
 * Does not abort early when [isReady] is false mid-window; keeps polling until timeout.
 * [waitMillis] `<= 0` means a single check (current skip-if-false behavior).
 *
 * Polling starts at [pollMillis] and backs off via [automationConditionWaitPollMillis] after
 * long waits so extreme windows (up to 24 h) cost less CPU; readiness samples stay O(1)
 * via the caller's buffer.
 *
 * [onSample] is invoked on each readiness check (including the initial one) so callers can
 * record intermediate condition values during a wait window without changing timing.
 */
internal suspend fun awaitAutomationConditionWindow(
    waitMillis: Long,
    isReady: () -> Boolean,
    nowElapsedMillis: () -> Long,
    delayFor: suspend (Long) -> Unit,
    pollMillis: Long = AUTOMATION_CONDITION_WAIT_BASE_POLL_MS,
    onSample: ((elapsedFromWaitStartMs: Long, ready: Boolean) -> Unit)? = null,
): Boolean {
    val waitStart = nowElapsedMillis()
    fun check(): Boolean {
        val ready = isReady()
        onSample?.invoke((nowElapsedMillis() - waitStart).coerceAtLeast(0L), ready)
        return ready
    }
    if (check()) return true
    if (waitMillis <= 0L) return false
    val deadline = waitStart + waitMillis
    while (true) {
        val now = nowElapsedMillis()
        val remaining = deadline - now
        if (remaining <= 0L) return check()
        val elapsed = (now - waitStart).coerceAtLeast(0L)
        val poll = automationConditionWaitPollMillis(
            elapsedFromWaitStartMs = elapsed,
            basePollMillis = pollMillis,
        )
        delayFor(min(poll, remaining))
        if (check()) return true
    }
}
