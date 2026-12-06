package vad.dashing.tbox

/**
 * How a late [BackgroundService.ACTION_START] should recover when companion
 * [BackgroundService.isRunning] is already true (kickoff was skipped).
 *
 * Healthy mid-start / mid-stop must not be cancelled. Idle-after-failure needs the full
 * startup pipeline; Running without an engine only needs engine + ServiceReady (no trip /
 * TBox / overlay mid-session reset).
 */
enum class StuckStartupRelaunchMode {
    /** Do not relaunch (Starting / Stopping / healthy Running with engine). */
    None,

    /** Full [BackgroundService] startup pipeline (Idle after failure / cancel). */
    FullPipeline,

    /** Create [vad.dashing.tbox.automation.AutomationEngine] and emit ServiceReady only. */
    EnsureEngineOnly,
}

/**
 * Decides whether / how a late [BackgroundService.ACTION_START] should recover a stuck
 * startup when companion [BackgroundService.isRunning] is already true.
 */
object BackgroundServiceStartupGate {
    fun resolveStuckStartupRelaunch(
        phase: ServiceLifecyclePhase,
        hasAutomationEngine: Boolean,
    ): StuckStartupRelaunchMode {
        if (
            phase == ServiceLifecyclePhase.Starting ||
            phase == ServiceLifecyclePhase.Stopping
        ) {
            return StuckStartupRelaunchMode.None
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
    ): Boolean =
        resolveStuckStartupRelaunch(phase, hasAutomationEngine) != StuckStartupRelaunchMode.None
}
