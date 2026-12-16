package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderMediaIoBlockTest {

    @Test
    fun staysBlockedWhileProbeKeepsPassing() {
        var state = RecorderMediaIoBlock.engage()
        state = RecorderMediaIoBlock.afterProbe(state, writable = true)
        assertTrue(state.blocked)
        assertFalse(state.seenUnwritable)
        state = RecorderMediaIoBlock.afterProbe(state, writable = true)
        assertTrue(state.blocked)
    }

    @Test
    fun clearsOnlyAfterUnwritableThenWritable() {
        var state = RecorderMediaIoBlock.engage()
        state = RecorderMediaIoBlock.afterProbe(state, writable = false)
        assertTrue(state.blocked)
        assertTrue(state.seenUnwritable)
        state = RecorderMediaIoBlock.afterProbe(state, writable = true)
        assertEquals(RecorderMediaIoBlock.clear(), state)
    }

    @Test
    fun clearResetsLatch() {
        assertEquals(RecorderMediaIoBlock.clear(), RecorderMediaIoBlock.afterProbe(RecorderMediaIoBlock.clear(), false))
    }
}
