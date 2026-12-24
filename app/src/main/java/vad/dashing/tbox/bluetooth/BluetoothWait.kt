package vad.dashing.tbox.bluetooth

/** Polls [predicate] until it is true or [timeoutMs] elapses. */
object BluetoothWait {
    suspend fun until(
        timeoutMs: Long,
        pollMs: Long,
        nowMs: () -> Long,
        delayMs: suspend (Long) -> Unit,
        predicate: () -> Boolean,
    ): Boolean {
        val deadline = nowMs() + timeoutMs
        while (nowMs() < deadline) {
            if (predicate()) return true
            delayMs(pollMs)
        }
        return predicate()
    }
}
