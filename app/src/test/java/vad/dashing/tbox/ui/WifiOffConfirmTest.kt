package vad.dashing.tbox.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiOffConfirmTest {
    @Test
    fun turningOnDoesNotNeedConfirm() {
        assertTrue(WifiOffConfirm.shouldTurnOff(radioEnabled = false, armedAtMs = 0L, nowMs = 10L))
    }

    @Test
    fun turningOffNeedsASecondTapInsideTheWindow() {
        assertFalse(WifiOffConfirm.shouldTurnOff(radioEnabled = true, armedAtMs = 0L, nowMs = 1_000L))
        assertTrue(WifiOffConfirm.shouldTurnOff(radioEnabled = true, armedAtMs = 1_000L, nowMs = 2_000L))
        assertFalse(
            WifiOffConfirm.shouldTurnOff(
                radioEnabled = true,
                armedAtMs = 1_000L,
                nowMs = 1_000L + WifiOffConfirm.WINDOW_MS + 1,
            ),
        )
    }
}
