package vad.dashing.tbox.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import vad.dashing.tbox.CanDataRepository

/**
 * Journal 2026-12-01: manual fan steps are the high nibble of `0x52F` b0
 * (`47/57/67/77/17` → 4/5/6/7/1). `0xF` is auto and clears the previous level.
 * `0x53A` b1 is the inside air-quality low byte and is not stored as fan speed.
 */
class CanFramesProcessFanSpeedTest {

    @Before
    fun reset() {
        CanDataRepository.resetTboxBodyStatusForTest()
    }

    @Test
    fun manualSteps_matchHighNibble_directionIsLowNibble() {
        assertFan(0x47, speed = 4, auto = false, direction = 7)
        assertFan(0x57, speed = 5, auto = false, direction = 7)
        assertFan(0x67, speed = 6, auto = false, direction = 7)
        assertFan(0x77, speed = 7, auto = false, direction = 7)
        assertFan(0x17, speed = 1, auto = false, direction = 7)
        assertFan(0x07, speed = 0, auto = false, direction = 7)
        assertFan(0x45, speed = 4, auto = false, direction = 5)
    }

    @Test
    fun autoNibble_clearsPreviousManualLevel() {
        feedClimate(0x17)
        assertEquals(1, status().hvacFanSpeed)

        feedClimate(0xF7)
        var body = status()
        assertNull(body.hvacFanSpeed)
        assertEquals(true, body.hvacFanAuto)
        assertEquals(7, body.hvacBlowDirection)

        feedClimate(0x57)
        body = status()
        assertEquals(5, body.hvacFanSpeed)
        assertEquals(false, body.hvacFanAuto)
        assertEquals(7, body.hvacBlowDirection)
    }

    @Test
    fun unknownHighNibble_clearsSpeedAndAuto() {
        feedClimate(0x47)
        feedClimate(0x87)
        val body = status()
        assertNull(body.hvacFanSpeed)
        assertEquals(false, body.hvacFanAuto)
        assertEquals(7, body.hvacBlowDirection)
    }

    @Test
    fun airQualityByte_doesNotWriteFan() {
        feedClimate(0x17)
        feedAir(byteArrayOf(0x00, 0x03, 0x00, 0x05, 0x40, 0x00, 0x00, 0x00))
        var body = status()
        assertEquals(1, body.hvacFanSpeed)
        assertEquals(false, body.hvacFanAuto)
        assertEquals(3u, CanDataRepository.insideAirQuality.value)
        assertEquals(5u, CanDataRepository.outsideAirQuality.value)

        feedAir(byteArrayOf(0x00, 0x2F, 0x00, 0x08, 0x40, 0x00, 0x00, 0x00))
        body = status()
        assertEquals(1, body.hvacFanSpeed)
        assertEquals(false, body.hvacFanAuto)
        assertEquals(0x2Fu, CanDataRepository.insideAirQuality.value)
    }

    @Test
    fun airQualityAlone_leavesFanUnset() {
        feedAir(byteArrayOf(0x00, 0x04, 0x00, 0x07, 0x40, 0x00, 0x00, 0x00))
        assertNull(status().hvacFanSpeed)
        assertNull(status().hvacFanAuto)
        assertNull(status().hvacBlowDirection)
        assertEquals(4u, CanDataRepository.insideAirQuality.value)
    }

    @Test
    fun hvacFlags_stillDecodeOnSameFrame() {
        val payload = ByteArray(8)
        payload[0] = 0x47
        payload[1] = 0xA1.toByte()
        CanFramesProcess.process(crtCanPacket(0x52F, payload), maxFrames = 1)
        val body = status()
        assertEquals(4, body.hvacFanSpeed)
        assertEquals(false, body.hvacFanAuto)
        assertEquals(7, body.hvacBlowDirection)
        assertEquals(true, body.hvacRecircOn)
        assertEquals(true, body.hvacAcOn)
        assertEquals(true, body.hvacRearHeatOn)
    }

    private fun assertFan(b0: Int, speed: Int?, auto: Boolean, direction: Int) {
        feedClimate(b0)
        val body = status()
        assertEquals(speed, body.hvacFanSpeed)
        assertEquals(auto, body.hvacFanAuto)
        assertEquals(direction, body.hvacBlowDirection)
    }

    private fun feedClimate(b0: Int) {
        val payload = ByteArray(8)
        payload[0] = b0.toByte()
        CanFramesProcess.process(crtCanPacket(0x52F, payload), maxFrames = 1)
    }

    private fun feedAir(payload: ByteArray) {
        CanFramesProcess.process(crtCanPacket(0x53A, payload), maxFrames = 1)
    }

    private fun status() = CanDataRepository.tboxBodyStatus.value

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
