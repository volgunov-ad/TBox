package vad.dashing.tbox.mbcan

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MbCanPushDebugEventTest {
    @After
    fun tearDown() {
        MbCanDiagnostics.setEnabled(false)
    }

    @Test
    fun recordPushDebugEvent_doesNotBuildSampleWhenDiagnosticsOff() {
        MbCanDiagnostics.setEnabled(false)
        var builds = 0

        MbCanRepository.recordPushDebugEventForTest("telemetry/car_speed") {
            builds += 1
            "raw=42"
        }

        assertEquals(0, builds)
    }

    @Test
    fun recordPushDebugEvent_buildsSampleWhenDiagnosticsOn() {
        MbCanDiagnostics.setEnabled(true)
        var builds = 0

        MbCanRepository.recordPushDebugEventForTest("telemetry/car_speed") {
            builds += 1
            "raw=42"
        }

        assertEquals(1, builds)
    }
}
