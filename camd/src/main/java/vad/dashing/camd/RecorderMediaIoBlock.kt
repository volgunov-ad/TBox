package vad.dashing.camd

/**
 * Sticky block after EIO / repeated segment-open failures: [nextSegment] must keep
 * returning null until the folder remounts (probe fails, then succeeds), the user
 * picks another folder, or recording restarts. Pure state machine for unit tests.
 */
internal object RecorderMediaIoBlock {
    data class State(
        val blocked: Boolean = false,
        val seenUnwritable: Boolean = false,
    )

    /**
     * Advance the latch from one [RecorderFiles.isWritable] probe.
     * When [State.blocked] becomes false, the caller may open the next segment.
     */
    fun afterProbe(state: State, writable: Boolean): State {
        if (!state.blocked) return state
        return when {
            !writable -> state.copy(seenUnwritable = true)
            state.seenUnwritable -> State(blocked = false, seenUnwritable = false)
            else -> state
        }
    }

    fun engage(): State = State(blocked = true, seenUnwritable = false)

    fun clear(): State = State()
}
