package vad.dashing.camd

/**
 * SNAP holds a camera without putting it in [CameraWindows] `openIds`, so
 * `STATUS windows=` stays unchanged.
 */
internal class CaptureHold {
    private val held = LinkedHashSet<Int>()

    @Synchronized
    fun acquire(sourceId: Int) {
        held.add(sourceId)
    }

    @Synchronized
    fun releaseAll() {
        held.clear()
    }

    @Synchronized
    fun sourceIds(): Set<Int> = held.toSet()

    @Synchronized
    fun anyHeldByAvm(): Boolean = held.any { CamdSources.heldByAvm(it) }
}

/** Pure AVM start/stop predicates shared by windows, the recorder and SNAP. */
internal object AvmRestartPolicy {
    fun needsAvmStop(
        recorderActive: Boolean,
        recorderHeldByAvm: Boolean,
        openHeldByAvm: Boolean,
        captureHeldByAvm: Boolean,
    ): Boolean = (recorderActive && recorderHeldByAvm) || openHeldByAvm || captureHeldByAvm

    fun shouldStart(
        recorderActive: Boolean,
        keepAvmStopped: Boolean,
        avmStoppedByUs: Boolean,
        needsAvmStop: Boolean,
    ): Boolean = !(recorderActive || keepAvmStopped || !avmStoppedByUs || needsAvmStop)

    /**
     * Recheck after the wait for grabber files to disappear. A SNAP or OPEN that
     * arrived during the wait must keep AVM stopped.
     */
    fun shouldStartAfterWait(
        recorderActive: Boolean,
        keepAvmStopped: Boolean,
        avmStoppedByUs: Boolean,
        needsAvmStop: Boolean,
    ): Boolean = shouldStart(recorderActive, keepAvmStopped, avmStoppedByUs, needsAvmStop)

    /**
     * Surround inputs are owned only while AVMapp is running or starting.
     * An empty or unreadable property is not treated as running.
     */
    fun avmBusy(state: String): Boolean {
        val value = state.trim()
        return value == "running" || value == "starting" || value == "restarting"
    }
}

/**
 * Real OPEN/SNAP order: register the hold so [needsAvmStop] is true, then under
 * [avmLock] read AVMapp uncached and stop it, then publish `grab.desired`.
 */
internal class AvmHoldSequencer(
    private val avmLock: Any,
    private val readStateUncached: () -> String,
    private val stopAndWait: () -> Unit,
) {
    fun holdStopPublish(
        registerHold: () -> Unit,
        needsStop: () -> Boolean,
        publishDesired: () -> Unit,
        onStep: (String) -> Unit = {},
    ) {
        registerHold()
        onStep(HOLD)
        // Cabin inputs 0/1/3 do not own AVM: skip the lock so CLOSE 8 can restart it.
        if (needsStop()) {
            synchronized(avmLock) {
                if (needsStop() && AvmRestartPolicy.avmBusy(readStateUncached())) {
                    stopAndWait()
                    onStep(STOP_AVM)
                }
            }
        }
        publishDesired()
        onStep(WRITE_DESIRED)
    }

    companion object {
        const val HOLD = "hold"
        const val STOP_AVM = "stop_avm"
        const val WRITE_DESIRED = "write_desired"
    }
}

/** OPEN hold/stop and grabber prepare share one failure path so a thrown stop rolls the window back. */
internal object OpenHoldPrepare {
    fun run(holdStopPublish: () -> Unit, prepare: () -> Unit): Result<Unit> =
        runCatching {
            holdStopPublish()
            prepare()
        }
}
