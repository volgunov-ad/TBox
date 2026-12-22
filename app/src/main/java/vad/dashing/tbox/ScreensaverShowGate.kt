package vad.dashing.tbox

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Showing the screensaver suspends (service bind, image decode) before the window exists.
 * The gate runs one show at a time and lets a hide that arrives in between cancel it.
 */
internal class ScreensaverShowGate {
    private val mutex = Mutex()
    private val hideGeneration = AtomicInteger()

    /** Cancels every show that is running or queued now. Safe from any thread. */
    fun cancelPending() {
        hideGeneration.incrementAndGet()
    }

    /**
     * @param block must check `isCancelled` after its last suspension, before it adds the window.
     * @return [cancelled] without running [block] when a hide arrived while this call was queued.
     */
    suspend fun <T> show(cancelled: T, block: suspend (isCancelled: () -> Boolean) -> T): T {
        val generation = hideGeneration.get()
        val isCancelled = { generation != hideGeneration.get() }
        return mutex.withLock { if (isCancelled()) cancelled else block(isCancelled) }
    }
}
