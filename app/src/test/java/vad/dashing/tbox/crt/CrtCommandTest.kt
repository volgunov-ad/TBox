package vad.dashing.tbox.crt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrtCommandTest {

    @Test
    fun presets_parseToKnownFrames() {
        val byId = CRT_COMMAND_PRESETS.associate { it.id to parseCrtCommand(it.hex).getOrThrow() }
        assertEquals(CrtCommand(0x01, byteArrayOf(0x00, 0x00)), byId.getValue("version"))
        assertEquals(CrtCommand(0x12, byteArrayOf(0x00, 0x00, 0x01, 0x0F)), byId.getValue("did_vin"))
        assertEquals(CrtCommand(0x10, byteArrayOf(0x01, 0x01)), byId.getValue("pow"))
        assertEquals(CrtCommand(0x15, byteArrayOf(0x01, 0x02)), byId.getValue("can"))
        assertEquals(CrtCommand(0x16, byteArrayOf(0x01, 0x01)), byId.getValue("cycle"))
        assertEquals(CrtCommand(0x14, byteArrayOf(0x03, 0x00)), byId.getValue("hdm"))
        assertEquals(CrtCommand(0x2A, byteArrayOf(0x05)), byId.getValue("ble"))
        assertEquals(CrtCommand(0x2B, byteArrayOf(0x02)), byId.getValue("reboot"))
        assertEquals("12 00 00 01 0F", formatCrtCommand(byId.getValue("did_vin")))
    }

    @Test
    fun acceptsPrefixCommasAndSingleDigit() {
        val parsed = parseCrtCommand("0x12, 0, 00, 0x1, F").getOrThrow()
        assertEquals(0x12, parsed.cmd)
        assertEquals(listOf(0, 0, 1, 0x0F), parsed.payload.map { it.toInt() and 0xFF })
    }

    @Test
    fun commandByteAloneIsEmptyPayload() {
        val parsed = parseCrtCommand("2b").getOrThrow()
        assertEquals(0x2B, parsed.cmd)
        assertEquals(0, parsed.payload.size)
        assertEquals("2B", formatCrtCommand(parsed))
    }

    @Test
    fun rejectsEmptyNonHexAndOverlongToken() {
        assertTrue(parseCrtCommand("").isFailure)
        assertTrue(parseCrtCommand("  , ").isFailure)
        assertTrue(parseCrtCommand("GG").isFailure)
        assertTrue(parseCrtCommand("123").isFailure)
        assertTrue(parseCrtCommand("0x").isFailure)
    }

    @Test
    fun rejectsMoreThanMaxBytes() {
        val raw = (1..CRT_COMMAND_MAX_BYTES + 1).joinToString(" ") { "00" }
        val error = parseCrtCommand(raw).exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(
            "expected at most $CRT_COMMAND_MAX_BYTES bytes, got ${CRT_COMMAND_MAX_BYTES + 1}",
            error?.message,
        )
    }

    @Test
    fun replyText_versionAndDid() {
        val version = byteArrayOf(0, 0, 0, 0) + "CRT 3.3.9".encodeToByteArray()
        assertEquals("CRT 3.3.9", crtReplyText(0x81, version))
        val did = byteArrayOf(0, 0, 0, 0, 1, 0x0F) + "LVVTESTVIN0000001".encodeToByteArray()
        assertEquals("LVVTESTVIN0000001", crtReplyText(0x92, did))
        assertNull(crtReplyText(0x90, version))
        assertNull(crtReplyText(0x92, byteArrayOf(0, 0, 0, 0, 0, 1, 0x41)))
    }

    @Test
    fun trace_matchesResponseOrPlus80_andIgnoresLateOrOther() {
        CrtCommandTrace.resetForTest()
        CrtCommandTrace.arm(0x12, nowMs = 1_000)
        CrtCommandTrace.onResponse(0x95, byteArrayOf(1), nowMs = 1_100)
        assertNull(CrtCommandTrace.reply.value)
        val body = byteArrayOf(0, 0, 0, 0, 1, 0x04) + "SW".encodeToByteArray()
        CrtCommandTrace.onResponse(0x92, body, nowMs = 1_200)
        val reply = CrtCommandTrace.reply.value
        assertEquals(0x12, reply?.requestCmd)
        assertEquals(0x92, reply?.responseCmd)
        assertEquals("SW", reply?.text)
        CrtCommandTrace.onResponse(0x92, body, nowMs = 1_300)
        assertEquals(1_200L, CrtCommandTrace.reply.value?.atMs)

        CrtCommandTrace.arm(0x01, nowMs = 2_000)
        assertNull(CrtCommandTrace.reply.value)
        CrtCommandTrace.onResponse(0x81, byteArrayOf(0, 0, 0, 0, 'A'.code.toByte()), nowMs = 2_000 + CrtCommandTrace.WAIT_MS + 1)
        assertNull(CrtCommandTrace.reply.value)
        CrtCommandTrace.arm(0x10, nowMs = 3_000)
        CrtCommandTrace.onResponse(0x10, byteArrayOf(9), nowMs = 3_010)
        assertEquals(0x10, CrtCommandTrace.reply.value?.responseCmd)
    }
}
