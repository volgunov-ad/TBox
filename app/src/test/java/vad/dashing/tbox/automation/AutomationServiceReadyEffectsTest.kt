package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.BackgroundServiceStartupGate
import vad.dashing.tbox.ServiceLifecyclePhase
import vad.dashing.tbox.StuckStartupRelaunchMode

class AutomationServiceReadyEffectsTest {
    @Test
    fun fullReadyEmitsEdgeAndSideEffects() {
        val plan = AutomationServiceReadyEffects.plan(
            kind = AutomationServiceReadyKind.Full,
            uiAlreadyReady = false,
        )
        assertTrue(plan.emitBackgroundServiceStartedEdge)
        assertTrue(plan.recordStartHistory)
        assertTrue(plan.markAdbBootReady)
        assertTrue(plan.overwriteUiReadyAnchor)
        assertFalse(plan.skipIntervalElapsedBoundaries)
    }

    @Test
    fun fullReadyStillOverwritesUiEvenIfAlreadyReady() {
        val plan = AutomationServiceReadyEffects.plan(
            kind = AutomationServiceReadyKind.Full,
            uiAlreadyReady = true,
        )
        assertTrue(plan.emitBackgroundServiceStartedEdge)
        assertTrue(plan.overwriteUiReadyAnchor)
    }

    @Test
    fun stickyRestoreSkipsEdgeHistoryAndAdbWhenUiAlreadyReady() {
        val plan = AutomationServiceReadyEffects.plan(
            kind = AutomationServiceReadyKind.StickyRestore,
            uiAlreadyReady = true,
        )
        assertFalse(plan.emitBackgroundServiceStartedEdge)
        assertFalse(plan.recordStartHistory)
        assertFalse(plan.markAdbBootReady)
        assertFalse(plan.overwriteUiReadyAnchor)
        assertTrue(plan.skipIntervalElapsedBoundaries)
    }

    @Test
    fun stickyRestoreFillsMissingUiAnchorWithoutEdge() {
        val plan = AutomationServiceReadyEffects.plan(
            kind = AutomationServiceReadyKind.StickyRestore,
            uiAlreadyReady = false,
        )
        assertFalse(plan.emitBackgroundServiceStartedEdge)
        assertFalse(plan.recordStartHistory)
        assertFalse(plan.markAdbBootReady)
        assertTrue(plan.overwriteUiReadyAnchor)
        assertTrue(plan.skipIntervalElapsedBoundaries)
    }

    @Test
    fun ensureGateStillSelectsEnsureEngineOnly() {
        // Gate mode is unchanged; effects decide no live ServiceReady edge on that path.
        assertEquals(
            StuckStartupRelaunchMode.EnsureEngineOnly,
            BackgroundServiceStartupGate.resolveStuckStartupRelaunch(
                phase = ServiceLifecyclePhase.Running,
                hasAutomationEngine = false,
            ),
        )
    }

    @Test
    fun uiSnapshotReadyElapsedSurvivesForStickyRestoreAnchor() {
        AutomationUiSnapshot.resetForTests()
        try {
            assertNull(AutomationUiSnapshot.serviceReadyElapsedMsOrNull())
            AutomationUiSnapshot.setServiceReady(12_345L)
            assertEquals(12_345L, AutomationUiSnapshot.serviceReadyElapsedMsOrNull())
            assertTrue(AutomationUiSnapshot.isServiceRunning())
            // Ensure-path must keep this anchor when plan.overwriteUiReadyAnchor is false.
            val plan = AutomationServiceReadyEffects.plan(
                kind = AutomationServiceReadyKind.StickyRestore,
                uiAlreadyReady = AutomationUiSnapshot.serviceReadyElapsedMsOrNull() != null,
            )
            assertFalse(plan.overwriteUiReadyAnchor)
            assertEquals(12_345L, AutomationUiSnapshot.serviceReadyElapsedMsOrNull())
        } finally {
            AutomationUiSnapshot.resetForTests()
        }
    }
}
