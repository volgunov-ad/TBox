package vad.dashing.tbox.automation

import kotlin.math.min

/**
 * Wait until [isReady] is true or [waitMillis] elapses.
 * Does not abort early when [isReady] is false mid-window; keeps polling until timeout.
 * [waitMillis] `<= 0` means a single check (current skip-if-false behavior).
 *
 * [onSample] is invoked on each readiness check (including the initial one) so callers can
 * record intermediate condition values during a wait window without changing timing.
 */
internal suspend fun awaitAutomationConditionWindow(
    waitMillis: Long,
    isReady: () -> Boolean,
    nowElapsedMillis: () -> Long,
    delayFor: suspend (Long) -> Unit,
    pollMillis: Long = 250L,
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
        val remaining = deadline - nowElapsedMillis()
        if (remaining <= 0L) return check()
        delayFor(min(pollMillis, remaining))
        if (check()) return true
    }
}
