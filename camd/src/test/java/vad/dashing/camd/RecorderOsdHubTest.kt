package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderOsdHubTest {

    @Test
    fun stackedLines_usesLiveTelemetry() {
        val hub = RecorderOsdHub()
        hub.publishSettings(
            RecorderOsdSettings(
                dateEnabled = false,
                speedEnabled = true,
                speedCorner = RecorderOsdCorner.NE,
                coordsEnabled = true,
                coordsCorner = RecorderOsdCorner.NE,
            ),
        )
        hub.publishLive(RecorderOsdLive(speedKmh = 40.9, latitude = 1.5, longitude = 2.5))
        val lines = hub.stackedLines(0L)[RecorderOsdCorner.NE].orEmpty()
        assertEquals(listOf("40 км/ч", "1.500000, 2.500000"), lines)
    }

    @Test
    fun stackedLines_emptyWhenDisabled() {
        val hub = RecorderOsdHub()
        hub.publishLive(RecorderOsdLive(speedKmh = 10.0))
        assertTrue(hub.stackedLines().isEmpty())
    }
}
