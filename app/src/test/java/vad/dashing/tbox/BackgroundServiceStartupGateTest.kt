package vad.dashing.tbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundServiceStartupGateTest {
    @Test
    fun doesNotRelaunchWhileStartingOrStopping() {
        assertFalse(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
            ),
        )
        assertFalse(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Stopping,
                hasAutomationEngine = true,
            ),
        )
    }

    @Test
    fun relaunchesIdleWithoutEngine() {
        assertTrue(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Idle,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun relaunchesRunningWithoutEngine() {
        assertTrue(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun skipsHealthyRunningWithEngine() {
        assertFalse(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = true,
            ),
        )
    }
}
