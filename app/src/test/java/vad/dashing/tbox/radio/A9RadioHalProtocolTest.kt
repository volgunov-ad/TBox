package vad.dashing.tbox.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A9RadioHalProtocolTest {

    @Test
    fun `parseSnapshot reads fm khz and station name`() {
        val snapshot = A9RadioHalProtocol.parseSnapshot(
            "OK available=1 band=1 freq=101900 muted=0 name=Radio_Record",
        )
        assertTrue(snapshot.available)
        assertEquals(RadioBand.FM, snapshot.band)
        assertEquals(101900, snapshot.frequencyRaw)
        assertFalse(snapshot.muted)
        assertEquals("Radio Record", snapshot.stationName)
        assertTrue(snapshot.bandConfirmed)
    }

    @Test
    fun `parseSnapshot reads am and mute`() {
        val snapshot = A9RadioHalProtocol.parseSnapshot(
            "OK available=1 band=0 freq=531 muted=1 name=-",
        )
        assertEquals(RadioBand.AM, snapshot.band)
        assertEquals(531, snapshot.frequencyRaw)
        assertTrue(snapshot.muted)
        assertNull(snapshot.stationName)
    }

    @Test
    fun `parseSnapshot error is unavailable`() {
        val snapshot = A9RadioHalProtocol.parseSnapshot("ERR no_radio_modules")
        assertFalse(snapshot.available)
        assertEquals("no_radio_modules", snapshot.error)
    }

    @Test
    fun `commands encode mute seek and band`() {
        assertEquals("MUTE 1", A9RadioHalProtocol.muteCommand(true))
        assertEquals("SEEK 0", A9RadioHalProtocol.seekCommand(next = false))
        assertEquals("BAND 0", A9RadioHalProtocol.bandCommand(RadioBand.AM))
        assertEquals("BAND 1", A9RadioHalProtocol.bandCommand(RadioBand.FM))
    }
}
