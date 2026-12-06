package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorSignalsClientTest {

    @Test
    fun parseSignals_numberAndPosition() {
        val samples = MonitorSignalsClient.parseSignals(
            """
            {
              "signals": [
                {"id":"car_speed","available":true,"value":54.2,"source":"head_unit"},
                {"id":"geo_position","available":true,"value":{"latitude":55.1,"longitude":37.2},"source":"app"},
                {"id":"geo_position","available":false,"value":null,"source":"app"}
              ]
            }
            """.trimIndent(),
        )
        assertEquals(3, samples.size)
        assertEquals(54.2, samples[0].number!!, 1e-9)
        assertTrue(samples[1].available)
        assertEquals(55.1, samples[1].latitude!!, 1e-9)
        assertEquals(37.2, samples[1].longitude!!, 1e-9)
        assertFalse(samples[2].available)
        assertNull(samples[2].latitude)
    }

    @Test
    fun parseSignals_emptyOrMissing() {
        assertTrue(MonitorSignalsClient.parseSignals("""{"signals":[]}""").isEmpty())
        assertTrue(MonitorSignalsClient.parseSignals("""{}""").isEmpty())
    }
}
