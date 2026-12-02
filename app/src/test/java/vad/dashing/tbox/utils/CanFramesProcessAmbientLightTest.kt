package vad.dashing.tbox.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import vad.dashing.tbox.CanDataRepository

/**
 * Journal 2026-12-01: `0x490` b2 high nibble is colour (CFG 28 − 1), low nibble is brightness
 * (CFG 27 − 1). `0x21` green, `0x51` red, `0x41` orange — red and orange must stay distinct,
 * and `0x51` must keep brightness 1 (`& 0x1F` used to drop it).
 */
class CanFramesProcessAmbientLightTest {

    @Test
    fun journalBytes_decodeColourAndBrightnessNibbles() {
        feed(mode = 0x00, packed = 0x21)
        assertAmbient(mode = 0, brightness = 1, color = 2)

        feed(mode = 0x00, packed = 0x51)
        assertAmbient(mode = 0, brightness = 1, color = 5)

        feed(mode = 0x00, packed = 0x41)
        assertAmbient(mode = 0, brightness = 1, color = 4)

        feed(mode = 0x00, packed = 0x03)
        assertAmbient(mode = 0, brightness = 3, color = 0)

        feed(mode = 0x01, packed = 0x01)
        assertAmbient(mode = 1, brightness = 1, color = 0)

        feed(mode = 0x02, packed = 0x01)
        assertAmbient(mode = 2, brightness = 1, color = 0)
    }

    @Test
    fun outOfRangeNibble_clearsThatFieldOnly() {
        feed(mode = 0x00, packed = 0x05)
        assertAmbient(mode = 0, brightness = null, color = 0)

        feed(mode = 0x00, packed = 0x81)
        assertAmbient(mode = 0, brightness = 1, color = null)

        feed(mode = 0x03, packed = 0x01)
        assertAmbient(mode = null, brightness = 1, color = 0)
    }

    private fun feed(mode: Int, packed: Int) {
        val payload = byteArrayOf(
            0x00,
            mode.toByte(),
            packed.toByte(),
            0x00,
            0x40,
            0x00,
            0x02,
            0xF5.toByte(),
        )
        CanFramesProcess.process(crtCanPacket(0x490, payload), maxFrames = 1)
    }

    private fun assertAmbient(mode: Int?, brightness: Int?, color: Int?) {
        val status = CanDataRepository.tboxBodyStatus.value
        assertEquals(mode, status.atmoLightMode)
        assertEquals(brightness, status.atmoLightBrightness)
        assertEquals(color, status.atmoLightColor)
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
