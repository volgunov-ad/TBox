package vad.dashing.camd

/**
 * Sticky block after EIO / repeated segment-open failures: [RecorderController.nextSegment]
 * keeps returning null so engines stay in WAITING_MEDIA instead of opening stubs every ~3 s.
 *
 * While parked the folder is still polled with [RecorderFiles.isWritable]. After a delay one
 * camera may open a probe segment even if the volume never went unwritable (brief EIO on a
 * live stick). A failed probe re-parks with backoff so a dead stick is not hammered.
 * Unplug/replug (probe fail, then ok) retries as soon as the folder writes again.
 * Folder change / recording restart still clear the latch immediately.
 *
 * Pure state machine for unit tests; [nowMs] is injected.
 */
internal object RecorderMediaIoBlock {
    /** How long a probe segment must stay open before the other cameras resume. */
    const val PROBE_HOLD_MS = RecorderSegmentFault.MEDIA_WAIT_MS

    /** First wait after park before the probe segment (same as the media poll). */
    const val FIRST_RETRY_MS = RecorderSegmentFault.MEDIA_WAIT_MS

    /** Cap for backoff after repeated failed probes. */
    const val MAX_RETRY_MS = 60_000L

    data class State(
        val blocked: Boolean = false,
        val seenUnwritable: Boolean = false,
        val consecutiveParks: Int = 0,
        val nextRetryAtMs: Long = 0L,
        val probing: Boolean = false,
        val probeInputId: Int? = null,
        val probeStartedAtMs: Long = 0L,
    )

    fun retryDelayMs(consecutiveParks: Int): Long {
        val shift = (consecutiveParks - 1).coerceAtLeast(0).coerceAtMost(4)
        return (FIRST_RETRY_MS shl shift).coerceAtMost(MAX_RETRY_MS)
    }

    /**
     * Park after a media I/O fault. A second camera failing on the same volume does
     * not stretch the backoff: only the transition into park counts.
     */
    fun engage(nowMs: Long, previous: State = State()): State {
        if (previous.blocked) return previous
        val parks = previous.consecutiveParks + 1
        return State(
            blocked = true,
            consecutiveParks = parks,
            nextRetryAtMs = nowMs + retryDelayMs(parks),
        )
    }

    /**
     * Advance the latch from one [RecorderFiles.isWritable] probe.
     * When [allowsSegment] is true, the caller may open a file for that camera.
     */
    fun afterProbe(state: State, writable: Boolean, nowMs: Long): State {
        if (state.probing) {
            if (!writable) {
                return state.copy(
                    blocked = true,
                    seenUnwritable = true,
                    probing = false,
                    probeInputId = null,
                    probeStartedAtMs = 0L,
                    nextRetryAtMs = nowMs,
                )
            }
            if (probeHeld(state, nowMs)) return clear()
            return state
        }
        if (!state.blocked) return state
        if (!writable) return state.copy(seenUnwritable = true)
        val remounted = state.seenUnwritable
        if (remounted || nowMs >= state.nextRetryAtMs) {
            return state.copy(
                blocked = false,
                seenUnwritable = false,
                probing = true,
                probeInputId = null,
                probeStartedAtMs = nowMs,
            )
        }
        return state
    }

    /** First camera to open a file during [State.probing] owns the probe. */
    fun assignProbe(state: State, inputId: Int, nowMs: Long): State {
        if (!state.probing || state.probeInputId != null) return state
        return state.copy(probeInputId = inputId, probeStartedAtMs = nowMs)
    }

    fun allowsSegment(state: State, inputId: Int): Boolean {
        if (!state.blocked && !state.probing) return true
        if (state.blocked) return false
        val owner = state.probeInputId
        return owner == null || owner == inputId
    }

    fun probeHeld(state: State, nowMs: Long): Boolean =
        state.probing &&
            state.probeStartedAtMs > 0L &&
            nowMs - state.probeStartedAtMs >= PROBE_HOLD_MS

    fun clear(): State = State()
}
