package vad.dashing.tbox.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A9MbCanRadioTest {

    @Test
    fun `radio plays only while audio source is RADIO`() {
        assertTrue(a9RadioState(2).isPlaying)
        assertFalse(a9RadioState(1).isPlaying)
        assertTrue(a9RadioState(1).backendAvailable)
        assertFalse(a9RadioState(null).isPlaying)
        assertFalse(a9RadioState(null).backendAvailable)
    }

    @Test
    fun `seek maps to mbCAN radio commands`() {
        assertEquals(2, A9MbCanRadio.seekCommand(next = true))
        assertEquals(3, A9MbCanRadio.seekCommand(next = false))
        assertEquals(1, A9MbCanRadio.SEEK_CMD_VALUE)
    }

    @Test
    fun `other player start is a transition to playing`() {
        val music = "ru.yandex.music"
        assertTrue(hasOtherPlayerStarted(emptyMap(), mapOf(music to true)))
        assertTrue(hasOtherPlayerStarted(mapOf(music to false), mapOf(music to true)))
        assertFalse(hasOtherPlayerStarted(mapOf(music to true), mapOf(music to true)))
        assertFalse(hasOtherPlayerStarted(mapOf(music to true), mapOf(music to false)))
        assertFalse(hasOtherPlayerStarted(null, mapOf(music to true)))
        assertFalse(hasOtherPlayerStarted(emptyMap(), mapOf(STOCK_RADIO_APP_PACKAGE to true)))
    }
}
