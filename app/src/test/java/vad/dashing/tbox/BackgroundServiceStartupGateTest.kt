package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundServiceStartupGateTest {
    @Test
    fun doesNotRelaunchWhileStartingOrStopping() {
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Stopping,
                hasAutomationEngine = true,
            ),
        )
        assertFalse(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun idleUsesFullPipeline() {
        assertEquals(
            StuckStartupRelaunchMode.FullPipeline,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Idle,
                hasAutomationEngine = false,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.FullPipeline,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Idle,
                hasAutomationEngine = true,
            ),
        )
        assertTrue(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Idle,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun runningWithoutEngineUsesEnsureEngineOnly() {
        // Ensure-engine restores sticky Ready without a live ServiceReady system-event edge
        // (see AutomationServiceReadyEffects / notifyEngineRestoredAfterEnsure).
        assertEquals(
            StuckStartupRelaunchMode.EnsureEngineOnly,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = false,
            ),
        )
        assertTrue(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun skipsHealthyRunningWithEngine() {
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = true,
            ),
        )
        assertFalse(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = true,
            ),
        )
    }
}
