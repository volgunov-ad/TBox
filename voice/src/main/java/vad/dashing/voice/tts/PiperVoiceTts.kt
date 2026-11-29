package vad.dashing.voice.tts

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * Piper RU (Irina) via sherpa-onnx OfflineTts.
 * Model files live under assets ([PiperModelPaths]); espeak-ng-data is copied
 * once to app filesDir because espeak needs real filesystem paths.
 *
 * Native [OfflineTts.generate] and [OfflineTts.release] share [engineLock].
 * [stop] bumps [generation] and interrupts the speaker so a sleep/wait aborts,
 * and [release] takes the same lock so it cannot delete the engine mid-generate.
 */
class PiperVoiceTts(
    context: Context,
) : VoiceTts {
    private val appContext = context.applicationContext
    private val engineLock = ReentrantLock()
    private val installLock = Any()
    private val generation = AtomicLong(0)
    private val released = AtomicBoolean(false)

    @Volatile
    private var tts: OfflineTts? = null

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var speakThread: Thread? = null

    private val focusSlots = GenerationResource<AudioFocusRequest>()

    @Volatile
    private var readyError: String? = null

    val lastError: String?
        get() = readyError

    override fun ensureReady() {
        if (released.get() || tts != null) return
        val assets = appContext.assets
        if (!AssetTreeCopy.assetExists(assets, PiperModelPaths.MARKER_ASSET)) {
            readyError = "Модель TTS не найдена в APK (запустите tools/fetch_voice_tts_model.py)"
            Log.w(TAG, readyError!!)
            return
        }
        val dataDir = try {
            installEspeakData(assets)
        } catch (t: Throwable) {
            readyError = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "Failed to copy espeak data", t)
            return
        }
        engineLock.lock()
        try {
            if (released.get() || tts != null) return
            val vits = OfflineTtsVitsModelConfig().apply {
                model = PiperModelPaths.MODEL_ONNX
                tokens = PiperModelPaths.TOKENS
                lexicon = ""
                this.dataDir = dataDir
                dictDir = ""
            }
            val modelConfig = OfflineTtsModelConfig().apply {
                this.vits = vits
                numThreads = 2
                debug = false
                provider = "cpu"
            }
            val config = OfflineTtsConfig().apply {
                model = modelConfig
                maxNumSentences = 1
            }
            tts = OfflineTts(assets, config)
            readyError = null
            Log.i(TAG, "Piper TTS ready, sampleRate=${tts!!.sampleRate()}")
        } catch (t: Throwable) {
            readyError = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "Failed to init Piper TTS", t)
            tts = null
        } finally {
            engineLock.unlock()
        }
    }

    override fun speak(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || released.get()) return
        val gen = generation.incrementAndGet()
        // A cancelled coroutine may have left the interrupt flag on this pooled thread.
        Thread.interrupted()
        stopPlayback()
        if (aborted(gen)) return
        ensureReady()
        if (aborted(gen)) return
        speakThread = Thread.currentThread()
        requestSpeechFocus(gen)
        try {
            val chunks = TtsTextChunker.chunk(trimmed)
            for (chunk in chunks) {
                if (aborted(gen)) return
                val audio = try {
                    engineLock.lockInterruptibly()
                    try {
                        val engine = tts
                        if (engine == null || aborted(gen)) {
                            null
                        } else {
                            engine.generate(chunk, sid = 0, speed = 1.0f)
                        }
                    } finally {
                        engineLock.unlock()
                    }
                } catch (_: InterruptedException) {
                    Thread.interrupted()
                    return
                } catch (t: Throwable) {
                    readyError = t.message ?: t.javaClass.simpleName
                    Log.e(TAG, "speak failed", t)
                    return
                }
                val samples = audio?.samples
                if (samples == null || samples.isEmpty() || aborted(gen)) return
                playFloatPcm(samples, audio.sampleRate, gen)
            }
        } finally {
            abandonSpeechFocus(gen)
            if (speakThread === Thread.currentThread()) speakThread = null
        }
    }

    override fun stop() {
        val active = generation.get()
        generation.incrementAndGet()
        abandonSpeechFocus(active)
        val thread = speakThread
        stopPlayback()
        thread?.interrupt()
    }

    override fun release() {
        released.set(true)
        stop()
        engineLock.lock()
        try {
            stopPlayback()
            val engine = tts
            tts = null
            try {
                engine?.release()
            } catch (_: Throwable) {
            }
        } finally {
            engineLock.unlock()
        }
    }

    private fun aborted(gen: Long): Boolean {
        val interrupted = Thread.interrupted()
        return released.get() || gen != generation.get() || interrupted
    }

    private fun installEspeakData(assets: AssetManager): String {
        synchronized(installLock) {
            val destRoot = File(appContext.filesDir, "tts")
            val marker = File(destRoot, "${PiperModelPaths.ESPEAK_ASSET_DIR}/.installed")
            if (!marker.isFile) {
                if (destRoot.exists()) {
                    destRoot.deleteRecursively()
                }
                destRoot.mkdirs()
                AssetTreeCopy.copyAssetDir(assets, PiperModelPaths.ESPEAK_ASSET_DIR, destRoot)
                marker.parentFile?.mkdirs()
                marker.writeText("1")
            }
            return File(destRoot, PiperModelPaths.ESPEAK_ASSET_DIR).absolutePath
        }
    }

    private fun speechAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private fun requestSpeechFocus(gen: Long) {
        if (released.get() || gen != generation.get()) return
        val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttributes())
            .setOnAudioFocusChangeListener { }
            .build()
        if (released.get() || gen != generation.get()) return
        val held = focusSlots.hold(gen, request) ?: return
        held.previous?.let { abandonRequest(manager, it) }
        if (released.get() || gen != generation.get()) {
            focusSlots.release(gen)?.let { abandonRequest(manager, it) }
            return
        }
        try {
            manager.requestAudioFocus(request)
        } catch (t: Throwable) {
            Log.w(TAG, "audio focus request failed", t)
        }
    }

    /** Releases focus only when [gen] still owns it, so an older speak cannot drop a newer one. */
    private fun abandonSpeechFocus(gen: Long) {
        val request = focusSlots.release(gen) ?: return
        val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        abandonRequest(manager, request)
    }

    private fun abandonRequest(manager: AudioManager, request: AudioFocusRequest) {
        try {
            manager.abandonAudioFocusRequest(request)
        } catch (_: Throwable) {
        }
    }

    private fun stopPlayback() {
        val local = track
        try {
            local?.pause()
            local?.flush()
            local?.stop()
        } catch (_: Throwable) {
        }
    }

    private fun playFloatPcm(samples: FloatArray, sampleRate: Int, gen: Long) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        if (minBuf <= 0) {
            readyError = "AudioTrack buffer size invalid ($minBuf)"
            return
        }
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setSampleRate(sampleRate)
            .build()
        val local = AudioTrack(
            speechAttributes(),
            format,
            maxOf(minBuf, samples.size * 4),
            AudioTrack.MODE_STREAM,
            AudioManager.AUDIO_SESSION_ID_GENERATE,
        )
        val previous = track
        track = local
        try {
            previous?.release()
        } catch (_: Throwable) {
        }
        try {
            local.play()
        } catch (t: Throwable) {
            Log.w(TAG, "AudioTrack.play failed", t)
            releaseTrack(local)
            return
        }
        var offset = 0
        while (offset < samples.size && !aborted(gen)) {
            val count = minOf(PLAY_CHUNK, samples.size - offset)
            val written = try {
                local.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
            } catch (_: Throwable) {
                break
            }
            if (written <= 0) break
            offset += written
        }
        if (!aborted(gen)) {
            val ms = (samples.size.toLong() * 1000L) / sampleRate
            waitForDrain(gen, ms.coerceAtLeast(50L))
        }
        releaseTrack(local)
    }

    private fun waitForDrain(gen: Long, durationMs: Long) {
        val deadline = SystemClock.elapsedRealtime() + durationMs.coerceAtMost(30_000L)
        while (!aborted(gen)) {
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0L) return
            try {
                Thread.sleep(minOf(left, 50L))
            } catch (_: InterruptedException) {
                Thread.interrupted()
                return
            }
        }
    }

    private fun releaseTrack(local: AudioTrack) {
        if (track === local) track = null
        try {
            local.stop()
        } catch (_: Throwable) {
        }
        try {
            local.release()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "PiperVoiceTts"
        private const val PLAY_CHUNK = 2_048

        fun createOrNoOp(context: Context): VoiceTts {
            val assets = context.applicationContext.assets
            return if (AssetTreeCopy.assetExists(assets, PiperModelPaths.MARKER_ASSET)) {
                PiperVoiceTts(context)
            } else {
                Log.w(TAG, "TTS model missing — using NoOpVoiceTts")
                NoOpVoiceTts()
            }
        }
    }
}
