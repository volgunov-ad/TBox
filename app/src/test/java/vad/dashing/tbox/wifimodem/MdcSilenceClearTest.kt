package vad.dashing.tbox.wifimodem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MdcSilenceClearTest {
    @Test
    fun notArmedNeverClears() {
        assertFalse(MdcSilenceClear.shouldClear(missCount = 0, armed = false))
        assertFalse(MdcSilenceClear.shouldClear(missCount = 3, armed = false))
        assertFalse(MdcSilenceClear.shouldClear(missCount = 99, armed = false))
    }

    @Test
    fun armedClearsOnlyAfterThreshold() {
        assertFalse(MdcSilenceClear.shouldClear(missCount = 0, armed = true))
        assertFalse(MdcSilenceClear.shouldClear(missCount = 1, armed = true))
        assertFalse(MdcSilenceClear.shouldClear(missCount = 2, armed = true))
        assertTrue(MdcSilenceClear.shouldClear(missCount = 3, armed = true))
        assertTrue(MdcSilenceClear.shouldClear(missCount = 4, armed = true))
    }

    @Test
    fun unavailableMdcNeverClearsEvenWhenArmed() {
        assertFalse(
            MdcSilenceClear.shouldClear(
                missCount = 99,
                armed = true,
                mdcAvailable = false,
            ),
        )
    }
}
