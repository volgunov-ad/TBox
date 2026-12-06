package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RecorderOsdFormatTest {

    @Test
    fun speed_integerKmh() {
        assertEquals("72 км/ч", RecorderOsdFormat.speedKmh(72.8))
        assertEquals("0 км/ч", RecorderOsdFormat.speedKmh(0.0))
        assertNull(RecorderOsdFormat.speedKmh(null))
        assertNull(RecorderOsdFormat.speedKmh(Double.NaN))
    }

    @Test
    fun coords_sixDecimals() {
        assertEquals(
            "55.755833, 37.617778",
            RecorderOsdFormat.coords(55.755833, 37.617778),
        )
        assertNull(RecorderOsdFormat.coords(null, 1.0))
        assertNull(RecorderOsdFormat.coords(1.0, null))
    }

    @Test
    fun dateTime_usesLocale() {
        val text = RecorderOsdFormat.dateTime(1_700_000_000_000L, Locale.US)
        assertTrue(text.isNotBlank())
        assertTrue(text.contains("2023") || text.contains("Nov") || text.contains("11"))
    }
}
