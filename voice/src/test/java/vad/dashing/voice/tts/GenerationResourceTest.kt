package vad.dashing.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenerationResourceTest {
    @Test
    fun olderGenerationDoesNotReleaseNewerFocus() {
        val slots = GenerationResource<String>()
        assertNull(slots.hold(1, "focus-a")!!.previous)
        val replaced = slots.hold(2, "focus-b")
        assertEquals("focus-a", replaced!!.previous)
        assertNull(slots.release(1))
        assertEquals("focus-b", slots.release(2))
        assertNull(slots.release(2))
    }

    @Test
    fun olderGenerationCannotStealTheCurrentFocus() {
        val slots = GenerationResource<String>()
        slots.hold(2, "focus-b")
        assertNull(slots.hold(1, "stale"))
        assertEquals("focus-b", slots.release(2))
    }
}
