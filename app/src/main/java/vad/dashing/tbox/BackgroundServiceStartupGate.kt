package vad.dashing.tbox

/**
 * How a late [BackgroundService.ACTION_START] should recover when companion
 * [BackgroundService.isRunning] is already true (kickoff was skipped).
 *
 * Healthy mid-start / mid-stop must not be cancelled. Idle-after-failure needs the full
 * startup pipeline; Running without an engine only needs engine restore with sticky Ready
 * (no live ServiceReady edge, no trip / TBox / overlay mid-session reset).
 * Starting that exceeds [STUCK_STARTING_TIMEOUT_MS] is treated as stuck and gets
 * [FullPipeline] (generation bump + cancelAndJoin of the hung job).
 */
enum class StuckStartupRelaunchMode {
    /** Do not relaunch (fresh Starting / Stopping / healthy Running with engine). */
    None,

    /** Full [BackgroundService] startup pipeline (Idle after failure / cancel / stuck Starting). */
    FullPipeline,

    /**
     * Create [vad.dashing.tbox.automation.AutomationEngine] and sticky-restore Ready
     * without a BACKGROUND_SERVICE_STARTED system-event edge.
     */
    EnsureEngineOnly,
}

/**
 * Decides whether / how a late [BackgroundService.ACTION_START] (or the Starting watchdog)
 * should recover a stuck startup when companion [BackgroundService.isRunning] is already true.
 */
object BackgroundServiceStartupGate {
    /**
     * How long [ServiceLifecyclePhase.Starting] may run before a late kickoff / watchdog
     * forces [StuckStartupRelaunchMode.FullPipeline]. Generous vs normal TBox connect and
     * listener spin-up; floating first-show delay is not on the critical path.
     */
    const val STUCK_STARTING_TIMEOUT_MS: Long = 90_000L

    fun resolveStuckStartupRelaunch(
        phase: ServiceLifecyclePhase,
        hasAutomationEngine: Boolean,
        startingElapsedMs: Long = 0L,
        stuckStartingTimeoutMs: Long = STUCK_STARTING_TIMEOUT_MS,
    ): StuckStartupRelaunchMode {
        if (phase == ServiceLifecyclePhase.Stopping) {
            return StuckStartupRelaunchMode.None
        }
        if (phase == ServiceLifecyclePhase.Starting) {
            val timeout = stuckStartingTimeoutMs.coerceAtLeast(0L)
            return if (startingElapsedMs >= timeout) {
                StuckStartupRelaunchMode.FullPipeline
            } else {
                StuckStartupRelaunchMode.None
            }
        }
        if (phase == ServiceLifecyclePhase.Running) {
            return if (hasAutomationEngine) {
                StuckStartupRelaunchMode.None
            } else {
                StuckStartupRelaunchMode.EnsureEngineOnly
            }
        }
        // Idle (and any future non-Running/non-transient phase): full pipeline.
        return StuckStartupRelaunchMode.FullPipeline
    }

    fun shouldRelaunchStuckStartup(
        phase: ServiceLifecyclePhase,
        hasAutomationEngine: Boolean,
        startingElapsedMs: Long = 0L,
        stuckStartingTimeoutMs: Long = STUCK_STARTING_TIMEOUT_MS,
    ): Boolean =
        resolveStuckStartupRelaunch(
            phase = phase,
            hasAutomationEngine = hasAutomationEngine,
            startingElapsedMs = startingElapsedMs,
            stuckStartingTimeoutMs = stuckStartingTimeoutMs,
        ) != StuckStartupRelaunchMode.None
}
