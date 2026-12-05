package vad.dashing.tbox

/**
 * Decides whether a late [BackgroundService.ACTION_START] should relaunch the startup pipeline
 * when companion [BackgroundService.isRunning] is already true (kickoff was skipped).
 *
 * Healthy mid-start / mid-stop must not be cancelled. Idle-after-failure or Running without an
 * engine means the service-ready automation edge was never delivered and needs a retry.
 */
object BackgroundServiceStartupGate {
    fun shouldRelaunchStuckStartup(
        phase: ServiceLifecyclePhase,
        hasAutomationEngine: Boolean,
    ): Boolean {
        if (
            phase == ServiceLifecyclePhase.Starting ||
            phase == ServiceLifecyclePhase.Stopping
        ) {
            return false
        }
        return phase != ServiceLifecyclePhase.Running || !hasAutomationEngine
    }
}
