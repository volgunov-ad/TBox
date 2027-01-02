package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.policy.FrameworkWatchState
import vad.dashing.rootsvc.policy.ProcIdentity

class FrameworkWatchStateTest {
    @Test
    fun firstAppearanceDoesNotRestart() {
        val state = FrameworkWatchState(10_000L)
        assertEquals(FrameworkWatchState.Decision.NONE, state.onSample(null, 0L))
        assertEquals(
            FrameworkWatchState.Decision.NONE,
            state.onSample(ProcIdentity(10, 1L), 1_000L),
        )
    }

    @Test
    fun missingThenNewPidRestartsOnce() {
        val state = FrameworkWatchState(10_000L)
        state.onSample(ProcIdentity(10, 1L), 0L)
        assertEquals(FrameworkWatchState.Decision.NONE, state.onSample(null, 1_000L))
        assertEquals(
            FrameworkWatchState.Decision.RESTART,
            state.onSample(ProcIdentity(20, 2L), 2_000L),
        )
        assertEquals(
            FrameworkWatchState.Decision.NONE,
            state.onSample(ProcIdentity(20, 2L), 3_000L),
        )
    }

    @Test
    fun directPidChangeRestarts() {
        val state = FrameworkWatchState(10_000L)
        state.onSample(ProcIdentity(10, 1L), 0L)
        assertEquals(
            FrameworkWatchState.Decision.RESTART,
            state.onSample(ProcIdentity(11, 5L), 1_000L),
        )
    }

    @Test
    fun restartIntervalIsTenSeconds() {
        val state = FrameworkWatchState(10_000L)
        state.onSample(ProcIdentity(10, 1L), 0L)
        assertEquals(
            FrameworkWatchState.Decision.RESTART,
            state.onSample(ProcIdentity(11, 2L), 1_000L),
        )
        assertEquals(
            FrameworkWatchState.Decision.NONE,
            state.onSample(ProcIdentity(12, 3L), 5_000L),
        )
        assertEquals(
            FrameworkWatchState.Decision.RESTART,
            state.onSample(ProcIdentity(12, 3L), 12_000L),
        )
    }

    @Test
    fun foreignBootIdIsNotWanted() {
        assertTrue(FrameworkWatchState.wantedForBoot("boot-a\n", "boot-a"))
        assertFalse(FrameworkWatchState.wantedForBoot("boot-a", "boot-b"))
        assertFalse(FrameworkWatchState.wantedForBoot("", "boot-a"))
    }
}
