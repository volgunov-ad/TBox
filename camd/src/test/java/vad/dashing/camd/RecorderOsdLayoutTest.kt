package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderOsdLayoutTest {

    @Test
    fun sameCorner_stacksDateSpeedCoords() {
        val settings = RecorderOsdSettings(
            dateEnabled = true,
            dateCorner = RecorderOsdCorner.NW,
            speedEnabled = true,
            speedCorner = RecorderOsdCorner.NW,
            coordsEnabled = true,
            coordsCorner = RecorderOsdCorner.NW,
        )
        val stacked = RecorderOsdLayout.stack(
            settings,
            dateText = "date",
            speedText = "72 км/ч",
            coordsText = "1.000000, 2.000000",
        )
        assertEquals(
            listOf("date", "72 км/ч", "1.000000, 2.000000"),
            stacked[RecorderOsdCorner.NW],
        )
        assertEquals(1, stacked.size)
    }

    @Test
    fun differentCorners_split() {
        val settings = RecorderOsdSettings(
            dateEnabled = true,
            dateCorner = RecorderOsdCorner.NW,
            speedEnabled = true,
            speedCorner = RecorderOsdCorner.NE,
            coordsEnabled = true,
            coordsCorner = RecorderOsdCorner.SW,
        )
        val stacked = RecorderOsdLayout.stack(settings, "d", "s", "c")
        assertEquals(listOf("d"), stacked[RecorderOsdCorner.NW])
        assertEquals(listOf("s"), stacked[RecorderOsdCorner.NE])
        assertEquals(listOf("c"), stacked[RecorderOsdCorner.SW])
        assertTrue(stacked[RecorderOsdCorner.SE].isNullOrEmpty())
    }

    @Test
    fun disabledOrBlank_skipped() {
        val settings = RecorderOsdSettings(
            dateEnabled = true,
            speedEnabled = true,
            speedCorner = RecorderOsdCorner.SE,
            coordsEnabled = false,
        )
        val stacked = RecorderOsdLayout.stack(settings, dateText = "d", speedText = null, coordsText = "c")
        assertEquals(listOf("d"), stacked[RecorderOsdCorner.NW])
        assertTrue(stacked[RecorderOsdCorner.SE].isNullOrEmpty())
    }
}
