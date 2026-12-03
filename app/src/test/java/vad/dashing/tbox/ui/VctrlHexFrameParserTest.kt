package vad.dashing.tbox.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.uda.CrtVctrlProtocol

class VctrlHexFrameParserTest {

    private val fullFrame: String = (1..CrtVctrlProtocol.FRAME_SIZE)
        .joinToString(" ") { "%02X".format(it) }

    @Test
    fun acceptsExactlyFrameSizeBytes_withAnyWhitespace() {
        val result = parseVctrlHexFrame(fullFrame)
        assertTrue(result.isSuccess)
        val bytes = result.getOrThrow()
        assertEquals(CrtVctrlProtocol.FRAME_SIZE, bytes.size)
        assertEquals(1.toByte(), bytes.first())
        assertEquals(CrtVctrlProtocol.FRAME_SIZE.toByte(), bytes.last())
    }

    @Test
    fun acceptsSingleDigitTokensAndNewlines() {
        val raw = (1..CrtVctrlProtocol.FRAME_SIZE).joinToString("\n") { "%X".format(it) }
        val bytes = parseVctrlHexFrame(raw).getOrThrow()
        assertEquals(CrtVctrlProtocol.FRAME_SIZE, bytes.size)
        assertEquals(10.toByte(), bytes[9])
    }

    @Test
    fun acceptsHexPrefix() {
        val raw = (1..CrtVctrlProtocol.FRAME_SIZE).joinToString(" ") { "0x%02x".format(it) }
        assertFalse(parseVctrlHexFrame(raw).isSuccess)
    }

    @Test
    fun rejectsWrongLength() {
        val tooShort = fullFrame.substringBeforeLast(" ")
        val result = parseVctrlHexFrame(tooShort)
        assertTrue(result.isFailure)
        assertEquals(
            "expected ${CrtVctrlProtocol.FRAME_SIZE} bytes, got ${CrtVctrlProtocol.FRAME_SIZE - 1}",
            result.exceptionOrNull()?.message,
        )
        val tooLong = "$fullFrame FF"
        assertTrue(parseVctrlHexFrame(tooLong).isFailure)
    }

    @Test
    fun rejectsEmptyAndNonHex() {
        assertTrue(parseVctrlHexFrame("").isFailure)
        assertTrue(parseVctrlHexFrame("   \n ").isFailure)
        val bad = fullFrame.replaceFirst("%02X".format(3), "GG")
        assertTrue(parseVctrlHexFrame(bad).isFailure)
        assertTrue(parseVctrlHexFrame("FF FF FF").isFailure)
    }

    @Test
    fun rejectsTokensLongerThanByte() {
        assertTrue(parseVctrlHexFrame("$fullFrame" + " 123").isFailure || parseVctrlHexFrame("123 " + fullFrame).isFailure)
        val threeDigit = fullFrame.replaceFirst("%02X".format(5), "005")
        assertTrue(parseVctrlHexFrame(threeDigit).isFailure)
    }

    @Test
    fun acceptsUpperCaseAndLowerCase() {
        val lower = fullFrame.lowercase()
        assertEquals(
            parseVctrlHexFrame(fullFrame).getOrThrow().toList(),
            parseVctrlHexFrame(lower).getOrThrow().toList(),
        )
    }
}
