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

    /** Anything other than a confirmed stop still owns the surround inputs. */
    fun avmBusy(state: String): Boolean = state != "stopped"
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
        synchronized(avmLock) {
            if (needsStop() && AvmRestartPolicy.avmBusy(readStateUncached())) {
                stopAndWait()
                onStep(STOP_AVM)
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
