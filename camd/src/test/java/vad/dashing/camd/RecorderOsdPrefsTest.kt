package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderOsdPrefsTest {

    @Test
    fun clampPollSec_keepsValidAndFallsBack() {
        assertEquals(1, RecorderOsdPrefs.clampPollSec(1, 2))
        assertEquals(30, RecorderOsdPrefs.clampPollSec(30, 2))
        assertEquals(2, RecorderOsdPrefs.clampPollSec(0, 2))
        assertEquals(5, RecorderOsdPrefs.clampPollSec(99, 5))
    }

    @Test
    fun clampScale_bounds() {
        assertEquals(0.5f, RecorderOsdPrefs.clampScale(0.1f), 1e-6f)
        assertEquals(2.0f, RecorderOsdPrefs.clampScale(9f), 1e-6f)
        assertEquals(1.25f, RecorderOsdPrefs.clampScale(1.25f), 1e-6f)
    }

    @Test
    fun cornerFromStored() {
        assertEquals(RecorderOsdCorner.SE, RecorderOsdCorner.fromStored("SE"))
        assertEquals(RecorderOsdCorner.NW, RecorderOsdCorner.fromStored("nope"))
        assertEquals(RecorderOsdCorner.SW, RecorderOsdCorner.fromStored(null, RecorderOsdCorner.SW))
    }

    @Test
    fun colorIndex_wrapsToWhite() {
        assertEquals(0, RecorderOsdColors.normalizeIndex(-1))
        assertEquals(0, RecorderOsdColors.normalizeIndex(99))
        assertEquals(3, RecorderOsdColors.normalizeIndex(3))
        assertEquals(10, RecorderOsdColors.PRESETS.size)
    }

    @Test
    fun needsMonitor_onlySpeedOrCoords() {
        assertFalse(RecorderOsdSettings().needsMonitor)
        assertFalse(RecorderOsdSettings(dateEnabled = true).needsMonitor)
        assertTrue(RecorderOsdSettings(speedEnabled = true).needsMonitor)
        assertTrue(RecorderOsdSettings(coordsEnabled = true).needsMonitor)
    }
}
