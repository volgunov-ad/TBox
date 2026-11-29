package vad.dashing.voice.stt

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import org.vosk.Model
import org.vosk.Recognizer
import vad.dashing.voice.tts.AssetTreeCopy
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

/**
 * Vosk small-ru STT. The model is copied from assets once (Vosk needs real paths).
 *
 * Does not use [org.vosk.android.SpeechService]: its recognizer thread keeps
 * calling [AudioRecord.read] after a failed startRecording, and `shutdown()`
 * releases the recorder while that thread is still in `read`, which throws
 * `RuntimeException("error reading audio buffer")` and crashes the process.
 * This class owns the recorder loop, treats `nread < 0` as a normal error,
 * and releases the recorder only after the reader thread has left `read`.
 */
class VoskVoiceStt(
    context: Context,
) : VoiceStt {
    private val appContext = context.applicationContext
    private val modelLock = Any()
    private val installLock = Any()
    private val sessionLock = Any()
    private val sessionGate = ReentrantLock()

    @Volatile
    private var model: Model? = null

    @Volatile
    private var active: ListenSession? = null

    @Volatile
    override var isReady: Boolean = false
        private set

    @Volatile
    override var lastError: String? = null
        private set

    private val listening = AtomicBoolean(false)

    override fun ensureReady() {
        if (model != null) {
            isReady = true
            return
        }
        val assets = appContext.assets
        if (!AssetTreeCopy.assetExists(assets, VoskModelPaths.MARKER_ASSET)) {
            lastError = "Модель STT не найдена в APK (gradlew :voice:fetchSttModel)"
            isReady = false
            Log.w(TAG, lastError!!)
            return
        }
        try {
            // Asset extract uses [installLock], not [modelLock], so release can close
            // a previous native model without waiting on the copy.
            val modelDir = installModel(assets)
            synchronized(modelLock) {
                if (model == null) {
                    model = Model(modelDir)
                }
                isReady = true
                lastError = null
                Log.i(TAG, "Vosk model ready: $modelDir")
            }
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            isReady = false
            Log.e(TAG, "Failed to init Vosk", t)
        }
    }

    override fun startListening(
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onEnded: (ListenEndReason) -> Unit,
    ) {
        ensureReady()
        val mdl = model
        if (mdl == null) {
            onEnded(ListenEndReason.ERROR)
            return
        }
        sessionGate.lock()
        try {
            cancelActiveAndJoin()
            val session = try {
                openSession(mdl, onPartial, onFinal, onEnded)
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                Log.e(TAG, "startListening failed", t)
                onEnded(ListenEndReason.ERROR)
                return
            }
            synchronized(sessionLock) { active = session }
            listening.set(true)
            session.thread.start()
        } finally {
            sessionGate.unlock()
        }
    }

    override fun stopListening() {
        if (!trySessionGate()) {
            requestStop(currentSession())
            return
        }
        try {
            cancelActiveAndJoin()
        } finally {
            sessionGate.unlock()
        }
    }

    override fun release() {
        if (trySessionGate()) {
            try {
                cancelActiveAndJoin()
            } finally {
                sessionGate.unlock()
            }
        } else {
            requestStop(currentSession())
        }
        synchronized(modelLock) {
            try {
                model?.close()
            } catch (_: Throwable) {
            }
            model = null
            isReady = false
        }
    }

    private fun openSession(
        mdl: Model,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onEnded: (ListenEndReason) -> Unit,
    ): ListenSession {
        val recognizer = Recognizer(mdl, VoskModelPaths.SAMPLE_RATE)
        val recorder = try {
            createRecorder()
        } catch (t: Throwable) {
            recognizer.close()
            throw t
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            try {
                recorder.release()
            } catch (_: Throwable) {
            }
            recognizer.close()
            lastError = "Микрофон занят"
            error(lastError!!)
        }
        val session = ListenSession(
            recognizer = recognizer,
            recorder = recorder,
            onPartial = onPartial,
            onFinal = onFinal,
            onEnded = onEnded,
        )
        val thread = Thread({ runLoop(session) }, "vosk-listen")
        thread.uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error ->
            lastError = error.message ?: "STT error"
            Log.e(TAG, "STT thread crashed", error)
            finishSession(session, ListenEndReason.ERROR)
        }
        session.thread = thread
        return session
    }

    private fun runLoop(session: ListenSession) {
        val recorder = session.recorder
        val recognizer = session.recognizer
        try {
            try {
                recorder.startRecording()
            } catch (t: Throwable) {
                lastError = t.message ?: "Микрофон занят"
                Log.e(TAG, "startRecording failed", t)
                finishSession(session, ListenEndReason.ERROR)
                return
            }
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                lastError = "Микрофон занят"
                Log.w(TAG, lastError!!)
                finishSession(session, ListenEndReason.ERROR)
                return
            }
            val buffer = ShortArray(bufferShorts())
            val deadline = SystemClock.elapsedRealtime() + VoskModelPaths.LISTEN_TIMEOUT_MS
            while (!session.stopRequested.get() && !Thread.currentThread().isInterrupted) {
                if (SystemClock.elapsedRealtime() >= deadline) {
                    deliverFinal(session)
                    finishSession(session, ListenEndReason.TIMEOUT)
                    return
                }
                val nread = try {
                    recorder.read(buffer, 0, buffer.size)
                } catch (t: Throwable) {
                    lastError = t.message ?: "AudioRecord read failed"
                    Log.e(TAG, "AudioRecord.read failed", t)
                    finishSession(session, ListenEndReason.ERROR)
                    return
                }
                if (session.stopRequested.get()) break
                if (nread < 0) {
                    if (session.stopRequested.get()) break
                    lastError = "AudioRecord read error $nread"
                    Log.w(TAG, lastError!!)
                    finishSession(session, ListenEndReason.ERROR)
                    return
                }
                if (nread == 0) continue
                try {
                    val hypothesis = if (recognizer.acceptWaveForm(buffer, nread)) {
                        recognizer.result
                    } else {
                        recognizer.partialResult
                    }
                    val text = VoskHypothesisParser.extractText(hypothesis)
                    if (text.isNotEmpty()) session.onPartial(text)
                } catch (t: Throwable) {
                    lastError = t.message ?: "STT error"
                    Log.e(TAG, "acceptWaveForm failed", t)
                    finishSession(session, ListenEndReason.ERROR)
                    return
                }
            }
            deliverFinal(session)
            finishSession(session, ListenEndReason.STOPPED)
        } catch (t: Throwable) {
            lastError = t.message ?: "STT error"
            Log.e(TAG, "listen loop failed", t)
            finishSession(session, ListenEndReason.ERROR)
        }
    }

    private fun deliverFinal(session: ListenSession) {
        try {
            val text = VoskHypothesisParser.extractText(session.recognizer.finalResult)
            if (text.isNotEmpty()) session.onFinal(text)
        } catch (t: Throwable) {
            Log.w(TAG, "finalResult failed", t)
        }
    }

    /**
     * Releases the recorder only after the caller has left [AudioRecord.read]
     * (this runs on the reader thread, or after [Thread.join] when the thread
     * is already dead). [onEnded] runs after release so the UI can start TTS
     * without the mic still open.
     */
    private fun finishSession(session: ListenSession, reason: ListenEndReason) {
        if (!session.ended.compareAndSet(false, true)) return
        releaseRecorder(session.recorder)
        try {
            session.recognizer.close()
        } catch (_: Throwable) {
        }
        synchronized(sessionLock) {
            if (active === session) active = null
        }
        listening.set(false)
        try {
            session.onEnded(reason)
        } catch (t: Throwable) {
            Log.w(TAG, "onEnded failed", t)
        }
    }

    private fun cancelActiveAndJoin() {
        val session = currentSession() ?: return
        requestStop(session)
        if (Thread.currentThread() !== session.thread && session.thread.isAlive) {
            try {
                session.thread.join(JOIN_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        if (!session.ended.get() && !session.thread.isAlive) {
            finishSession(session, ListenEndReason.STOPPED)
        }
    }

    private fun requestStop(session: ListenSession?) {
        if (session == null) return
        session.stopRequested.set(true)
        session.thread.interrupt()
        try {
            if (session.recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                session.recorder.stop()
            }
        } catch (_: Throwable) {
        }
    }

    private fun currentSession(): ListenSession? = synchronized(sessionLock) { active }

    private fun trySessionGate(): Boolean =
        try {
            sessionGate.tryLock(JOIN_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }

    private fun releaseRecorder(recorder: AudioRecord) {
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                recorder.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            recorder.release()
        } catch (_: Throwable) {
        }
    }

    private fun createRecorder(): AudioRecord {
        val sampleRate = VoskModelPaths.SAMPLE_RATE.toInt()
        val shorts = bufferShorts()
        return AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            shorts * 2,
        )
    }

    private fun bufferShorts(): Int {
        val sampleRate = VoskModelPaths.SAMPLE_RATE.toInt()
        val minBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val minShorts = if (minBytes > 0) minBytes / 2 else 0
        val window = (sampleRate * 0.2f).toInt()
        return maxOf(minShorts, window, 160)
    }

    private fun installModel(assets: AssetManager): String {
        val destRoot = File(appContext.filesDir, "stt")
        val finalDir = File(destRoot, VoskModelPaths.MODEL_DIR)
        if (SttModelInstall.isInstalled(finalDir)) return finalDir.absolutePath
        synchronized(installLock) {
            if (SttModelInstall.isInstalled(finalDir)) return finalDir.absolutePath
            val stagingParent = File(destRoot, "staging")
            if (stagingParent.exists()) stagingParent.deleteRecursively()
            stagingParent.mkdirs()
            try {
                AssetTreeCopy.copyAssetDir(assets, VoskModelPaths.MODEL_DIR, stagingParent)
                val staged = File(stagingParent, VoskModelPaths.MODEL_DIR)
                if (!File(staged, "conf/model.conf").isFile) {
                    error("STT model copy incomplete")
                }
                SttModelInstall.commit(staged, finalDir)
            } finally {
                if (stagingParent.exists()) stagingParent.deleteRecursively()
            }
        }
        return finalDir.absolutePath
    }

    private class ListenSession(
        val recognizer: Recognizer,
        val recorder: AudioRecord,
        val onPartial: (String) -> Unit,
        val onFinal: (String) -> Unit,
        val onEnded: (ListenEndReason) -> Unit,
    ) {
        lateinit var thread: Thread
        val stopRequested = AtomicBoolean(false)
        val ended = AtomicBoolean(false)
    }

    companion object {
        private const val TAG = "VoskVoiceStt"
        private const val JOIN_MS = 5_000L

        fun createOrNoOp(context: Context): VoiceStt {
            val assets = context.applicationContext.assets
            return if (AssetTreeCopy.assetExists(assets, VoskModelPaths.MARKER_ASSET)) {
                VoskVoiceStt(context)
            } else {
                Log.w(TAG, "STT model missing — using NoOpVoiceStt")
                NoOpVoiceStt()
            }
        }
    }
}
