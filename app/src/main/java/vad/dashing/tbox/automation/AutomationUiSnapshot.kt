package vad.dashing.tbox.automation

/**
 * Live UI and service state for [AutomationCondition.UiState] evaluation.
 */
object AutomationUiSnapshot {
    @Volatile
    private var serviceRunning: Boolean = false

    /** [android.os.SystemClock.elapsedRealtime] when the service became Running; −1 if not ready. */
    @Volatile
    private var serviceReadyElapsedMs: Long = -1L

    fun setServiceRunning(running: Boolean) {
        serviceRunning = running
        if (!running) {
            serviceReadyElapsedMs = -1L
        }
    }

    /**
     * Marks the background service as Running after the startup pipeline succeeds.
     * [readyElapsedMs] is [android.os.SystemClock.elapsedRealtime] at that moment.
     */
    fun setServiceReady(readyElapsedMs: Long) {
        serviceRunning = true
        serviceReadyElapsedMs = readyElapsedMs
    }

    fun isServiceRunning(): Boolean = serviceRunning

    /**
     * [android.os.SystemClock.elapsedRealtime] when [setServiceReady] last ran, or null when
     * the service is not marked ready. Used by ensure-engine restore to keep the uptime anchor.
     */
    fun serviceReadyElapsedMsOrNull(): Long? {
        if (!serviceRunning) return null
        val ready = serviceReadyElapsedMs
        return ready.takeIf { it >= 0L }
    }

    /**
     * Whole seconds since [setServiceReady], or null when the service is not running / not ready.
     */
    fun serviceUptimeSeconds(nowElapsedMs: Long): Double? {
        val ready = serviceReadyElapsedMsOrNull() ?: return null
        return ((nowElapsedMs - ready).coerceAtLeast(0L) / 1000L).toDouble()
    }

    fun isMainScreenOpen(): Boolean =
        AutomationUiEventReporter.isForeground() &&
            AutomationUiEventReporter.currentScreen() == AutomationVisibleScreen.MAIN

    fun isMenuOpen(): Boolean =
        AutomationUiEventReporter.isForeground() &&
            AutomationUiEventReporter.currentScreen() == AutomationVisibleScreen.MENU

    fun matches(state: AutomationUiState): Boolean = when (state) {
        AutomationUiState.SERVICE_RUNNING -> isServiceRunning()
        AutomationUiState.MAIN_SCREEN_OPEN -> isMainScreenOpen()
        AutomationUiState.MENU_OPEN -> isMenuOpen()
    }

    internal fun resetForTests() {
        serviceRunning = false
        serviceReadyElapsedMs = -1L
    }
}
