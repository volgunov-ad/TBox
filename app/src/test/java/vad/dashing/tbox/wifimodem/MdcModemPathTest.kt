package vad.dashing.tbox.wifimodem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MdcModemPathTest {
    @Test
    fun availableWhenNothingStopped() {
        assertFalse(
            MdcModemPath.isUnavailable(
                mdcStopped = false,
                mdcSuspended = false,
                autoStopMdc = false,
                autoSuspendMdc = false,
            ),
        )
    }

    @Test
    fun unavailableOnConfirmedOrConfiguredStopSuspend() {
        assertTrue(
            MdcModemPath.isUnavailable(
                mdcStopped = true,
                mdcSuspended = false,
                autoStopMdc = false,
                autoSuspendMdc = false,
            ),
        )
        assertTrue(
            MdcModemPath.isUnavailable(
                mdcStopped = false,
                mdcSuspended = true,
                autoStopMdc = false,
                autoSuspendMdc = false,
            ),
        )
        assertTrue(
            MdcModemPath.isUnavailable(
                mdcStopped = false,
                mdcSuspended = false,
                autoStopMdc = true,
                autoSuspendMdc = false,
            ),
        )
        assertTrue(
            MdcModemPath.isUnavailable(
                mdcStopped = false,
                mdcSuspended = false,
                autoStopMdc = false,
                autoSuspendMdc = true,
            ),
        )
    }
}
