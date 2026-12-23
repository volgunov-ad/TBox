package vad.dashing.tbox.mbcan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpbParkLampDomainTest {
    @Test
    fun decodeOn_assumedCemSwitchScale() {
        assertEquals(true, EpbParkLampDomain.decodeOn(2))
        assertEquals(false, EpbParkLampDomain.decodeOn(1))
        assertEquals(false, EpbParkLampDomain.decodeOn(0))
        assertNull(EpbParkLampDomain.decodeOn(-1))
        assertNull(EpbParkLampDomain.decodeOn(3))
    }

    @Test
    fun decodeIcmInfoDisplayApplied_journal20261201() {
        // 22:40:07 / 22:40:33 brake applied (40), 22:40:22 / 22:29:34 releasing (39).
        assertEquals(true, EpbParkLampDomain.decodeIcmInfoDisplayApplied(40))
        assertEquals(false, EpbParkLampDomain.decodeIcmInfoDisplayApplied(39))
    }

    @Test
    fun decodeIcmInfoDisplayApplied_zeroIsNotARelease() {
        // Journal 22:40:11 / 22:40:38: the cluster drops back to 0 ~4 s after the apply
        // event while the brake stays applied (0x4F0 and the user confirm it). 0 must not
        // switch the lamp off, so it decodes to null like any unrelated tell-tale.
        assertNull(EpbParkLampDomain.decodeIcmInfoDisplayApplied(0))
    }

    @Test
    fun decodeIcmInfoDisplayApplied_unrelatedTellTalesKeepLastState() {
        // Values never seen over mbCAN (they are TBox 0x393 bitmaps, a different encoding);
        // anything other than 39 / 40 must decode to null so the latch is kept.
        assertNull(EpbParkLampDomain.decodeIcmInfoDisplayApplied(42))
        assertNull(EpbParkLampDomain.decodeIcmInfoDisplayApplied(11))
        assertNull(EpbParkLampDomain.decodeIcmInfoDisplayApplied(22))
        assertNull(EpbParkLampDomain.decodeIcmInfoDisplayApplied(-1))
    }
}
