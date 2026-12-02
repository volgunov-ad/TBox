package vad.dashing.tbox.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import vad.dashing.tbox.CanDataRepository
import kotlin.math.abs

/**
 * High-confidence TBox CAN decode additions from journal 2026-12-01 coverage analysis:
 * `0x52F` b6 right setpoint/sync, `0x313`/`0x316` ESP wheel speeds, `0x394` steer echo,
 * `0x391` door open, `0x4F0` EPB actuator process.
 */
class CanFramesProcessHighConfidenceDecodeTest {

    @Before
    fun reset() {
        CanDataRepository.resetHighConfidenceDecodeStateForTest()
    }

    @Test
    fun climateRightZone_b6DividedBy8() {
        feedClimate(b5 = 0x58, b6 = 0xB0) // left 22.0 via /4; right 22.0 via /8
        assertFloat(22.0f, CanDataRepository.climateSetTemperature1.value)
        assertFloat(22.0f, CanDataRepository.climateSetTemperature2.value)
        assertNull(status().hvacSyncOn)

        feedClimate(b5 = 0x00, b6 = 0xB4) // left ignored (0); right 22.5
        assertFloat(22.0f, CanDataRepository.climateSetTemperature1.value)
        assertFloat(22.5f, CanDataRepository.climateSetTemperature2.value)

        feedClimate(b5 = 0x00, b6 = 0xB8) // right 23.0
        assertFloat(23.0f, CanDataRepository.climateSetTemperature2.value)
    }

    @Test
    fun climateSyncEcho_b6_1And2_doesNotOverwriteRightSetpoint() {
        feedClimate(b5 = 0x58, b6 = 0xB0)
        assertFloat(22.0f, CanDataRepository.climateSetTemperature2.value)

        feedClimate(b5 = 0x58, b6 = 0x02)
        assertEquals(true, status().hvacSyncOn)
        assertFloat(22.0f, CanDataRepository.climateSetTemperature2.value)

        feedClimate(b5 = 0x58, b6 = 0x01)
        assertEquals(false, status().hvacSyncOn)
        assertFloat(22.0f, CanDataRepository.climateSetTemperature2.value)

        feedClimate(b5 = 0x58, b6 = 0xB8)
        assertEquals(false, status().hvacSyncOn) // held across temperature frames
        assertFloat(23.0f, CanDataRepository.climateSetTemperature2.value)
    }

    @Test
    fun espWheelSpeeds_scale117_9_andBrakeBits() {
        // 1179 raw / 117.9 ≈ 10.0 km/h
        feed(0x313, u16Be(1179) + u16Be(2358) + byteArrayOf(0x01, 0x00, 0x00, 0x00))
        var esp = CanDataRepository.espWheelsSpeed.value
        assertNear(10.0f, esp.wheel1)
        assertNear(20.0f, esp.wheel2)
        assertNull(esp.wheel3)
        assertEquals(true, status().brakePedalPressed)

        feed(0x316, u16Be(3537) + u16Be(4716) + byteArrayOf(0x00, 0x00, 0x00, 0x00))
        esp = CanDataRepository.espWheelsSpeed.value
        assertNear(10.0f, esp.wheel1)
        assertNear(20.0f, esp.wheel2)
        assertNear(30.0f, esp.wheel3)
        assertNear(40.0f, esp.wheel4)
        assertEquals(false, status().brakePedalPressed)
    }

    @Test
    fun steerEcho_0x394_sameFormulaAsPrimary_doesNotOverwrite() {
        feed(0x0C4, u16Be(32767 + 160) + byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertFloat(10.0f, CanDataRepository.steerAngle.value)
        assertNull(CanDataRepository.steerAngleEcho.value)

        feed(0x394, byteArrayOf(0x00, 0x00) + u16Be(32767 + 164) + byteArrayOf(0x00, 0x00, 0x00, 0x00))
        assertFloat(10.0f, CanDataRepository.steerAngle.value)
        assertFloat(10.25f, CanDataRepository.steerAngleEcho.value)
    }

    @Test
    fun doorOpen_0x391_b2_C8() {
        feed(0x391, byteArrayOf(0x48, 0x00, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(false, status().doorOpen)

        feed(0x391, byteArrayOf(0x48, 0x00, 0xC8.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(true, status().doorOpen)

        feed(0x391, byteArrayOf(0x48, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(false, status().doorOpen)
    }

    @Test
    fun epbActuatorProcess_0x4F0_doesNotTouchAppliedLevel() {
        // Applied level comes from 0x393; process from 0x4F0 must not rewrite it.
        feed(0x393, byteArrayOf(0x11, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(true, status().epbApplied)
        assertNull(status().epbActuatorProcess)

        feed(0x4F0, byteArrayOf(0x28, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(0x28, status().epbActuatorProcess)
        assertEquals(true, status().epbApplied)

        feed(0x4F0, byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(0, status().epbActuatorProcess)
        assertEquals(true, status().epbApplied)

        feed(0x4F0, byteArrayOf(0x27, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(0x27, status().epbActuatorProcess)

        feed(0x4F0, byteArrayOf(0x20, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        assertEquals(0, status().epbActuatorProcess)
    }

    private fun status() = CanDataRepository.tboxBodyStatus.value

    private fun feedClimate(b5: Int, b6: Int) {
        val payload = ByteArray(8)
        payload[5] = b5.toByte()
        payload[6] = b6.toByte()
        CanFramesProcess.process(crtCanPacket(0x52F, payload), maxFrames = 1)
    }

    private fun feed(canId: Int, payload: ByteArray) {
        CanFramesProcess.process(crtCanPacket(canId, payload), maxFrames = 1)
    }

    private fun u16Be(value: Int): ByteArray {
        return byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
    }

    private fun assertFloat(expected: Float, actual: Float?, epsilon: Float = 0.001f) {
        requireNotNull(actual) { "expected $expected, was null" }
        assertEquals(expected, actual, epsilon)
    }

    private fun assertNear(expected: Float, actual: Float?, epsilon: Float = 0.02f) {
        assertFloat(expected, actual, epsilon)
        requireNotNull(actual)
        assert(abs(expected - actual) <= epsilon)
    }

    private fun crtCanPacket(canId: Int, payload: ByteArray): ByteArray {
        require(payload.size == 8)
        val frame = ByteArray(17)
        frame[4] = ((canId ushr 24) and 0xFF).toByte()
        frame[5] = ((canId ushr 16) and 0xFF).toByte()
        frame[6] = ((canId ushr 8) and 0xFF).toByte()
        frame[7] = (canId and 0xFF).toByte()
        payload.copyInto(frame, destinationOffset = 9)
        return ByteArray(4) + frame
    }
}
