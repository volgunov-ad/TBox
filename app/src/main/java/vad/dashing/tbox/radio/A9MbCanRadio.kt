package vad.dashing.tbox.radio

import com.mengbo.mbCan.defines.MBAudioSource
import com.mengbo.mbCan.defines.MBRadioCmdType
import kotlinx.coroutines.delay
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.mbcan.MbCanRepository
import java.util.concurrent.atomic.AtomicLong

/** Stock A9 player app that hosts the radio UI. */
const val STOCK_RADIO_APP_PACKAGE = "com.wt.multimedia.local"

/** Sessions of the stock radio itself; their playback must not switch the radio off. */
private val STOCK_RADIO_SESSION_PACKAGES = setOf(STOCK_RADIO_APP_PACKAGE, "com.wt.autopai.radio")

/**
 * A9 stock radio over mbCAN. On / off is the audio source (RADIO / MEDIA), station seek is
 * `canRadioSet`. The tuner itself stays owned by the stock software.
 */
internal object A9MbCanRadio {
    private const val TAG = "RadioPlayer"
    const val SEEK_CMD_VALUE = 1

    /** mbCAN may not be ready yet right after boot (autoplay). */
    private const val PLAY_ATTEMPTS = 5
    private const val PAUSE_ATTEMPTS = 2
    private const val RETRY_DELAY_MS = 1_000L

    /** A newer source switch cancels retries of the older one. */
    private val switchGeneration = AtomicLong()

    /** True while the radio was switched on from Monitor. */
    @Volatile
    private var startedHere = false

    fun isRadioSource(source: Int?): Boolean = source == MBAudioSource.eAUDIO_SOURCE_RADIO.value

    fun seekCommand(next: Boolean): Int = if (next) {
        MBRadioCmdType.eMBRADIO_CMDTYPE_SEEK_UP
    } else {
        MBRadioCmdType.eMBRADIO_CMDTYPE_SEEK_DOWN
    }.value

    suspend fun play() {
        startedHere = true
        switchSource(MBAudioSource.eAUDIO_SOURCE_RADIO, PLAY_ATTEMPTS)
    }

    suspend fun pause() {
        startedHere = false
        switchSource(MBAudioSource.eAUDIO_SOURCE_MEDIA, PAUSE_ATTEMPTS)
    }

    suspend fun togglePlayPause() {
        if (isRadioSource(MbCanRepository.readAudioSource())) pause() else play()
    }

    suspend fun seek(next: Boolean) {
        val error = MbCanRepository.sendRadioCmd(seekCommand(next), SEEK_CMD_VALUE) ?: return
        TboxRepository.addLog("ERROR", TAG, "Radio seek failed: $error")
    }

    suspend fun stopForOtherPlayer(radioRequested: Boolean) {
        if (!radioRequested && !startedHere) return
        // Also drops a pending "radio on" retry: the other player is newer.
        val generation = switchGeneration.incrementAndGet()
        val source = MbCanRepository.readAudioSource()
        if (switchGeneration.get() == generation && isRadioSource(source)) pause()
    }

    private suspend fun switchSource(target: MBAudioSource, attempts: Int) {
        val generation = switchGeneration.incrementAndGet()
        var error = ""
        repeat(attempts) { attempt ->
            if (switchGeneration.get() != generation) return
            val result = MbCanRepository.setAudioSource(target.value)
            if (result.success) return
            error = result.message
            if (attempt + 1 < attempts) delay(RETRY_DELAY_MS)
        }
        TboxRepository.addLog("ERROR", TAG, "Audio source ${target.name} failed: $error")
    }
}

/** UI state for A9: mbCAN tells only whether the radio is the active audio source. */
internal fun a9RadioState(audioSource: Int?): RadioPlayerState = RadioPlayerState(
    backendAvailable = audioSource != null,
    band = RadioBand.FM,
    frequencyRaw = 0,
    isPlaying = A9MbCanRadio.isRadioSource(audioSource),
    tuningReported = false,
)

/**
 * True when some player other than the stock radio went from not playing to playing.
 * [previous] is null for the first snapshot: players already running are not a start.
 */
internal fun hasOtherPlayerStarted(
    previous: Map<String, Boolean>?,
    current: Map<String, Boolean>,
): Boolean {
    if (previous == null) return false
    return current.any { (packageName, playing) ->
        playing && packageName !in STOCK_RADIO_SESSION_PACKAGES && previous[packageName] != true
    }
}
