package vad.dashing.voice

/**
 * Decides when a LISTEN intent should open the microphone.
 *
 * Day/night recreate delivers the same LISTEN intent again. Replaying it
 * restarts the mic. A hard key while the screen is already open must still
 * start a new listen, including after that recreate — so the id counter is
 * restored and is not reused against the consumed id.
 */
internal class ListenSessionGate {
    var nextId: Long = 0
        private set
    var consumedId: Long = 0
        private set

    private var pendingId: Long = 0
    private var pendingSource: String? = null

    data class Pending(val id: Long, val source: String)

    fun open(
        restoring: Boolean,
        launchSource: String?,
        savedNextId: Long = 0,
        savedConsumedId: Long = 0,
        savedPendingId: Long = 0,
        savedPendingSource: String? = null,
    ) {
        if (restoring) {
            restore(savedNextId, savedConsumedId, savedPendingId, savedPendingSource)
        } else {
            nextId = 0
            consumedId = 0
            pendingId = 0
            pendingSource = null
            if (!launchSource.isNullOrBlank()) publish(launchSource)
        }
    }

    fun onNewListen(source: String) {
        publish(source)
    }

    fun pendingSource(): String? =
        pendingSource?.takeIf { pendingId != 0L && pendingId != consumedId }

    fun pendingRequest(): Pending? {
        val source = pendingSource() ?: return null
        return Pending(pendingId, source)
    }

    fun consume() {
        if (pendingId != 0L) consumedId = pendingId
        pendingId = 0
        pendingSource = null
    }

    private fun restore(
        savedNextId: Long,
        savedConsumedId: Long,
        savedPendingId: Long,
        savedPendingSource: String?,
    ) {
        nextId = savedNextId
        consumedId = savedConsumedId
        if (!savedPendingSource.isNullOrBlank() &&
            savedPendingId != 0L &&
            savedPendingId != savedConsumedId
        ) {
            pendingId = savedPendingId
            pendingSource = savedPendingSource
        } else {
            pendingId = 0
            pendingSource = null
        }
    }

    private fun publish(source: String) {
        nextId += 1
        pendingId = nextId
        pendingSource = source
    }
}
