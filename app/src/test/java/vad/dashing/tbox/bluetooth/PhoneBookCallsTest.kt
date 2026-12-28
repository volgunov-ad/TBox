package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class PhoneBookCallsTest {
    @Test
    fun typeCodes_matchStockDialer() {
        assertEquals("incoming", PhoneBookCalls.typeName(1))
        assertEquals("outgoing", PhoneBookCalls.typeName(2))
        assertEquals("missed", PhoneBookCalls.typeName(3))
        assertEquals("unknown", PhoneBookCalls.typeName(9))
    }

    @Test
    fun formatTime_usesUnixMsWithoutZoneSuffix() {
        val zone = TimeZone.getTimeZone("UTC")
        assertEquals("2026-12-28T21:43:00", PhoneBookCalls.formatTime(1_798_494_180_000L, zone))
        assertNull(PhoneBookCalls.formatTime(0L, zone))
        assertEquals("1798494180000", PhoneBookCalls.timeRaw(1_798_494_180_000L))
    }

    @Test
    fun sortedNewestFirst_keepsServiceOrderWhenTimeMissing() {
        val missing = listOf(
            PhoneCallLogEntry("A", "1", 1, 0L),
            PhoneCallLogEntry("B", "2", 2, 5L),
        )
        assertEquals(missing, PhoneBookCalls.sortedNewestFirst(missing))
        val timed = listOf(
            PhoneCallLogEntry("A", "1", 1, 10L),
            PhoneCallLogEntry("B", "2", 2, 30L),
        )
        assertEquals(30L, PhoneBookCalls.sortedNewestFirst(timed).first().timeMs)
    }
}
