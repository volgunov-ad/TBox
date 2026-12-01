package vad.dashing.voice.tts

/**
 * One resource owned by a speak generation.
 * [release] of an older generation does not drop the resource a newer speak holds.
 */
internal class GenerationResource<T : Any> {
    private val lock = Any()
    private var ownerGen = Long.MIN_VALUE
    private var resource: T? = null

    data class Held<T>(val previous: T?)

    /** Install [value] for [gen]. Null when [gen] is older than the current owner. */
    fun hold(gen: Long, value: T): Held<T>? = synchronized(lock) {
        if (gen < ownerGen) return null
        val previous = if (resource === value) null else resource
        resource = value
        ownerGen = gen
        Held(previous)
    }

    /** Drop the resource only while [gen] still owns it. */
    fun release(gen: Long): T? = synchronized(lock) {
        if (ownerGen != gen) return null
        val current = resource
        resource = null
        ownerGen = Long.MIN_VALUE
        current
    }
}
