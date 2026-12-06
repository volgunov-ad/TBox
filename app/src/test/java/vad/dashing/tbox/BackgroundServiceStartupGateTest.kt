package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundServiceStartupGateTest {
    @Test
    fun doesNotRelaunchWhileFreshStartingOrStopping() {
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = 0L,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS - 1L,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Stopping,
                hasAutomationEngine = true,
                startingElapsedMs = BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS * 2L,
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
    fun stuckStartingUsesFullPipeline() {
        assertEquals(
            StuckStartupRelaunchMode.FullPipeline,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.FullPipeline,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = true,
                startingElapsedMs = BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS + 5_000L,
            ),
        )
        assertTrue(
            BackgroundServiceStartupGate.shouldRelaunchStuckStartup(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = BackgroundServiceStartupGate.STUCK_STARTING_TIMEOUT_MS,
            ),
        )
        // Custom timeout for tests / tuning: exactly at boundary forces FullPipeline.
        assertEquals(
            StuckStartupRelaunchMode.FullPipeline,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = 1_000L,
                stuckStartingTimeoutMs = 1_000L,
            ),
        )
        assertEquals(
            StuckStartupRelaunchMode.None,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Starting,
                hasAutomationEngine = false,
                startingElapsedMs = 999L,
                stuckStartingTimeoutMs = 1_000L,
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
