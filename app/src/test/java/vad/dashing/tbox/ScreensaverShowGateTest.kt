package vad.dashing.tbox

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreensaverShowGateTest {

    @Test
    fun secondShow_waitsForTheFirstOne() = runBlocking {
        val gate = ScreensaverShowGate()
        val release = CompletableDeferred<Unit>()
        var running = 0
        var maxRunning = 0
        suspend fun show() = gate.show("cancelled") {
            running++
            maxRunning = maxOf(maxRunning, running)
            release.await()
            running--
            "shown"
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { show() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { show() }
        yield()
        release.complete(Unit)
        assertEquals("shown", first.await())
        assertEquals("shown", second.await())
        assertEquals(1, maxRunning)
    }

    @Test
    fun hide_cancelsRunningAndQueuedShows_butNotLaterOnes() = runBlocking {
        val gate = ScreensaverShowGate()
        val release = CompletableDeferred<Unit>()
        suspend fun show() = gate.show("cancelled") { isCancelled ->
            release.await()
            if (isCancelled()) "cancelled" else "shown"
        }
        val running = async(start = CoroutineStart.UNDISPATCHED) { show() }
        val queued = async(start = CoroutineStart.UNDISPATCHED) { show() }
        gate.cancelPending()
        val later = async(start = CoroutineStart.UNDISPATCHED) { show() }
        release.complete(Unit)
        assertEquals("cancelled", running.await())
        assertEquals("cancelled", queued.await())
        assertEquals("shown", later.await())
    }
}
