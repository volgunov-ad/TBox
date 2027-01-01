package vad.dashing.tbox.newyear

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.annotation.RawRes
import java.util.concurrent.ConcurrentHashMap
import vad.dashing.tbox.R
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.phone.PhoneCallState
import vad.dashing.tbox.phone.PhoneCallStateRepository

internal enum class NewYearGreetingSound(@param:RawRes val resId: Int, val volume: Float) {
    LAUNCH(R.raw.new_year_launch, 0.35f),
    BURST(R.raw.new_year_burst, 0.7f),
    POPPER(R.raw.new_year_popper, 0.6f),
}

internal interface NewYearGreetingSounds {
    /** @param pan -1 = left, 1 = right. */
    fun play(sound: NewYearGreetingSound, pan: Float)
    fun release()
}

/**
 * Plays at the media volume without requesting audio focus, so music keeps playing.
 * A sound that failed to load is skipped; the animation does not depend on it.
 */
internal class SoundPoolNewYearGreetingSounds(
    context: Context,
    private val isCallInProgress: () -> Boolean = {
        isNewYearGreetingMutedByCall(PhoneCallStateRepository.snapshot.value.callState)
    },
) : NewYearGreetingSounds {
    private val pool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val loaded: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val ids: Map<NewYearGreetingSound, Int>

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loaded.add(sampleId)
            } else {
                TboxRepository.addLog("WARN", TAG, "sound load failed: $status")
            }
        }
        val appContext = context.applicationContext
        ids = NewYearGreetingSound.entries.associateWith { pool.load(appContext, it.resId, 1) }
    }

    override fun play(sound: NewYearGreetingSound, pan: Float) {
        val id = ids[sound]?.takeIf { it in loaded } ?: return
        if (isCallInProgress()) return
        val left = sound.volume * (1f - pan.coerceIn(0f, 1f) * PAN_DEPTH)
        val right = sound.volume * (1f + pan.coerceIn(-1f, 0f) * PAN_DEPTH)
        pool.play(id, left, right, 1, 0, 1f)
    }

    override fun release() {
        pool.release()
    }

    private companion object {
        const val TAG = "NewYearGreeting"
        const val MAX_STREAMS = 8
        const val PAN_DEPTH = 0.6f
    }
}

internal object SilentNewYearGreetingSounds : NewYearGreetingSounds {
    override fun play(sound: NewYearGreetingSound, pan: Float) = Unit
    override fun release() = Unit
}

internal fun isNewYearGreetingMutedByCall(state: PhoneCallState): Boolean = when (state) {
    PhoneCallState.DIALING,
    PhoneCallState.ACTIVE,
    PhoneCallState.INCOMING,
    PhoneCallState.HELD,
    -> true
    PhoneCallState.IDLE, PhoneCallState.UNKNOWN -> false
}
