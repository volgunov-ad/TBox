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
    fun release(sourceId: Int) {
        held.remove(sourceId)
    }

    @Synchronized
    fun releaseAll() {
        held.clear()
    }

    @Synchronized
    fun sourceIds(): Set<Int> = held.toSet()

    @Synchronized
    fun isHeld(sourceId: Int): Boolean = sourceId in held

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
}

/**
 * Order of a SNAP capture for surround inputs: stop AVM and wait, then publish
 * the id in `grab.desired`. The reverse order makes the grabber fail with error 22.
 */
internal object CaptureAcquireOrder {
    const val STOP_AVM = "stop_avm"
    const val WRITE_DESIRED = "write_desired"
    const val PREPARE = "prepare"

    fun steps(needsAvmStop: Boolean, avmRunning: Boolean): List<String> {
        val steps = ArrayList<String>(3)
        if (needsAvmStop && avmRunning) steps.add(STOP_AVM)
        steps.add(WRITE_DESIRED)
        steps.add(PREPARE)
        return steps
    }
}
