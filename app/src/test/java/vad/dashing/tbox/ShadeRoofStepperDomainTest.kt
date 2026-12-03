package vad.dashing.tbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.mbcan.BodyComfortDomain
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId

class ShadeRoofStepperDomainTest {
    @Test
    fun snapPercent_roundsToTen() {
        assertEquals(0, ShadeRoofStepperDomain.snapPercent(0))
        assertEquals(10, ShadeRoofStepperDomain.snapPercent(10))
        assertEquals(20, ShadeRoofStepperDomain.snapPercent(15))
        assertEquals(20, ShadeRoofStepperDomain.snapPercent(24))
        assertEquals(100, ShadeRoofStepperDomain.snapPercent(99))
        assertEquals(100, ShadeRoofStepperDomain.snapPercent(150))
        assertEquals(0, ShadeRoofStepperDomain.snapPercent(-5))
    }

    @Test
    fun normalizePercent_fromLiveAndTilt() {
        assertEquals(0, ShadeRoofStepperDomain.normalizePercent(null, allowTilt = false))
        assertEquals(50, ShadeRoofStepperDomain.normalizePercent(50, allowTilt = false))
        assertEquals(0, ShadeRoofStepperDomain.normalizePercent(0, allowTilt = false))
        assertEquals(
            BodyComfortDomain.ROOF_TILT_PERCENT,
            ShadeRoofStepperDomain.normalizePercent(
                BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = true,
            ),
        )
        assertEquals(
            BodyComfortDomain.ROOF_TILT_PERCENT,
            ShadeRoofStepperDomain.normalizePercent(
                MbCanKnownVehiclePropertyId.SUNROOF_TILT,
                allowTilt = true,
            ),
        )
        assertEquals(
            0,
            ShadeRoofStepperDomain.normalizePercent(
                BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = false,
            ),
        )
    }

    @Test
    fun stepPercent_movesByTenWithinRange() {
        assertEquals(60, ShadeRoofStepperDomain.stepPercent(50, allowTilt = false, increase = true))
        assertEquals(40, ShadeRoofStepperDomain.stepPercent(50, allowTilt = false, increase = false))
        assertEquals(100, ShadeRoofStepperDomain.stepPercent(100, allowTilt = false, increase = true))
        assertEquals(0, ShadeRoofStepperDomain.stepPercent(0, allowTilt = false, increase = false))
        assertEquals(
            20,
            ShadeRoofStepperDomain.stepPercent(
                BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = true,
                increase = true,
            ),
        )
        assertEquals(
            0,
            ShadeRoofStepperDomain.stepPercent(
                BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = true,
                increase = false,
            ),
        )
    }

    @Test
    fun writeValue_mapsPercentToShadeCommand() {
        assertEquals(1, ShadeRoofStepperDomain.writeValue(0))
        assertEquals(2, ShadeRoofStepperDomain.writeValue(10))
        assertEquals(6, ShadeRoofStepperDomain.writeValue(50))
        assertEquals(11, ShadeRoofStepperDomain.writeValue(100))
    }

    @Test
    fun isUnknownDisplay_whenNoLivePercentIncludingTilt() {
        assertTrue(ShadeRoofStepperDomain.isUnknownDisplay(null))
        assertFalse(ShadeRoofStepperDomain.isUnknownDisplay(40))
        assertTrue(
            ShadeRoofStepperDomain.isUnknownDisplay(BodyComfortDomain.SUNROOF_STATUS_TILT),
        )
        assertTrue(
            ShadeRoofStepperDomain.isUnknownDisplay(MbCanKnownVehiclePropertyId.SUNROOF_TILT),
        )
    }

    @Test
    fun displayPercent_prefersPendingOverBus() {
        assertEquals(
            70,
            ShadeRoofStepperDomain.displayPercent(
                pendingPercent = 70,
                busRaw = 20,
                allowTilt = false,
            ),
        )
        assertEquals(
            20,
            ShadeRoofStepperDomain.displayPercent(
                pendingPercent = null,
                busRaw = 20,
                allowTilt = false,
            ),
        )
    }

    @Test
    fun isUnknownDisplay_falseWhilePendingPreview() {
        assertFalse(
            ShadeRoofStepperDomain.isUnknownDisplay(
                pendingPercent = 40,
                busRaw = null,
            ),
        )
        assertTrue(
            ShadeRoofStepperDomain.isUnknownDisplay(
                pendingPercent = null,
                busRaw = null,
            ),
        )
    }

    @Test
    fun stepFromPercent_chainsFromPendingPreview() {
        assertEquals(50, ShadeRoofStepperDomain.stepFromPercent(40, increase = true))
        assertEquals(30, ShadeRoofStepperDomain.stepFromPercent(40, increase = false))
        val afterPlus = ShadeRoofStepperDomain.stepFromPercent(50, increase = true)
        assertEquals(70, ShadeRoofStepperDomain.stepFromPercent(afterPlus, increase = true))
    }

    @Test
    fun centerTogglePercent_opensFromClosedAndClosesFromOpen() {
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, 0, allowTilt = false))
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, 0, allowTilt = true))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 10, allowTilt = false))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 10, allowTilt = true))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 50, allowTilt = true))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 100, allowTilt = false))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 100, allowTilt = true))
        // Same snap as the label: 4 % displays as 0 % and opens; 6 % displays as 10 % and closes.
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, 4, allowTilt = false))
        assertEquals(0, ShadeRoofStepperDomain.centerTogglePercent(null, 6, allowTilt = true))
    }

    @Test
    fun centerTogglePercent_tiltClosesAndNeverWritesTilt() {
        assertEquals(
            0,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = null,
                busRaw = BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = true,
            ),
        )
        assertEquals(
            0,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = null,
                busRaw = MbCanKnownVehiclePropertyId.SUNROOF_TILT,
                allowTilt = true,
            ),
        )
        // Sunshade has no tilt: a tilt raw is not a percent, so the tap opens.
        assertEquals(
            100,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = null,
                busRaw = BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = false,
            ),
        )
        val close = ShadeRoofStepperDomain.centerTogglePercent(null, 40, allowTilt = true)
        val open = ShadeRoofStepperDomain.centerTogglePercent(null, 0, allowTilt = true)
        assertEquals(1, ShadeRoofStepperDomain.writeValue(close))
        assertEquals(11, ShadeRoofStepperDomain.writeValue(open))
        assertTrue(ShadeRoofStepperDomain.writeValue(close) != MbCanKnownVehiclePropertyId.SUNROOF_TILT)
        assertTrue(ShadeRoofStepperDomain.writeValue(open) != MbCanKnownVehiclePropertyId.SUNROOF_TILT)
    }

    @Test
    fun centerTogglePercent_unknownOpensAndPendingPreviewWins() {
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, null, allowTilt = false))
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, null, allowTilt = true))
        assertEquals(100, ShadeRoofStepperDomain.centerTogglePercent(null, -1, allowTilt = true))
        assertEquals(
            100,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = 0,
                busRaw = 80,
                allowTilt = true,
            ),
        )
        assertEquals(
            100,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = 0,
                busRaw = BodyComfortDomain.SUNROOF_STATUS_TILT,
                allowTilt = true,
            ),
        )
        assertEquals(
            0,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = 20,
                busRaw = 0,
                allowTilt = false,
            ),
        )
        assertEquals(
            0,
            ShadeRoofStepperDomain.centerTogglePercent(
                pendingPercent = 100,
                busRaw = 0,
                allowTilt = true,
            ),
        )
    }
}
