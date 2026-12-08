package vad.dashing.tbox.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class CompanionCompassMathTest {

    @Test
    fun fromStorage_mapsAlwaysToConstant() {
        assertEquals(MockCanSpeedMode.CONSTANT, MockCanSpeedMode.fromStorage("ALWAYS"))
        assertEquals(MockCanSpeedMode.CONSTANT, MockCanSpeedMode.fromStorage("always"))
    }

    @Test
    fun companionCompass_fromStorage() {
        assertEquals(
            MockHeadingSource.COMPANION_COMPASS,
            MockHeadingSource.fromStorage("COMPANION_COMPASS"),
        )
        assertTrue(MockHeadingSource.COMPANION_COMPASS.usesCompanionCompass)
        assertFalse(MockHeadingSource.PHONE_COMPASS.usesCompanionCompass)
    }

    @Test
    fun hardIronFit_needsCoverage() {
        assertNull(CompanionCompassMath.fitHardIron(emptyList()))
        val circle = (0 until 32).map { i ->
            val rad = Math.toRadians(i * 11.25)
            (40f * cos(rad).toFloat() + 3f) to (40f * sin(rad).toFloat() - 2f)
        }
        val fit = CompanionCompassMath.fitHardIron(circle)
        assertNotNull(fit)
        assertEquals(3f, fit!!.cxUt, 1.5f)
        assertEquals(-2f, fit.cyUt, 1.5f)
        assertTrue(fit.fieldRefUt in 30f..50f)
    }

    @Test
    fun magneticHeading_appliesOffset() {
        val calib = CompanionCompassCalibration(
            hardIronCxUt = 0f,
            hardIronCyUt = 0f,
            hardIronReady = true,
            yawOffsetDeg = 10f,
            yawOffsetReady = true,
        )
        // atan2(0, 1) = 0°; +10 offset
        assertEquals(10f, CompanionCompassMath.magneticHeadingDeg(1f, 0f, calib), 0.5f)
    }

    @Test
    fun rejectReason_gates() {
        val ready = CompanionCompassCalibration(
            hardIronReady = true,
            yawOffsetReady = true,
            fieldRefUt = 45f,
        )
        assertEquals("mag_not_ok", CompanionCompassMath.rejectReason(false, 0L, 45f, ready))
        assertEquals("mag_stale", CompanionCompassMath.rejectReason(true, 5_000L, 45f, ready))
        assertEquals(
            "uncalibrated",
            CompanionCompassMath.rejectReason(true, 0L, 45f, CompanionCompassCalibration()),
        )
        assertNull(CompanionCompassMath.rejectReason(true, 100L, 45f, ready))
    }
}
