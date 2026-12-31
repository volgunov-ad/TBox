package vad.dashing.camd

import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal data class SnapSession(
    val sourceId: Int,
    val physicalId: Int,
    val look: SnapLook,
    val coldStart: Boolean,
)

internal sealed class SnapAcquireResult {
    data class Ok(val session: SnapSession) : SnapAcquireResult()
    data class Fail(val code: String) : SnapAcquireResult()
}

/** One raw UYVY frame for the preset editor. No JPEG and no file. */
internal sealed class SnapRawCapture {
    data class Ok(
        val frame: SnapRawFrame,
        val sourceId: Int,
        val physicalId: Int,
        val timeMs: Long,
        val stockView: CamdStockView?,
    ) : SnapRawCapture()
    data class Fail(val code: String) : SnapRawCapture()
    data object Busy : SnapRawCapture()
}

internal interface SnapHost {
    fun acquire(command: CamdCommand.Snap): SnapAcquireResult
    fun release()
    fun cancelled(): Boolean
    fun readFrame(physicalId: Int): SnapRawFrame?
    fun currentSeq(physicalId: Int): Int
}

internal interface SnapEncoder {
    fun open() {}
    fun encode(frame: SnapRawFrame, look: SnapLook): SnapJpeg
    fun close() {}
}

/**
 * One SNAP at a time. Reply is a single line after the whole burst.
 * Errors for SNAP are codes without spaces; exception text goes to logcat.
 */
internal class SnapController(
    private val store: SnapStore,
    private val host: SnapHost,
    private val encoder: SnapEncoder,
    private val elapsedMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val wallMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: (Long) -> Unit = { ms -> Thread.sleep(ms) },
    private val pollMs: Long = 20L,
) {
    private val busy = AtomicBoolean(false)
    private val nextReq = AtomicInteger(1)
    private val cancelFlag = AtomicBoolean(false)
    @Volatile
    private var captureCancelled: () -> Boolean = { false }

    fun cancel() {
        cancelFlag.set(true)
    }

    fun isBusy(): Boolean = busy.get()

    /**
     * Hold the camera, take one raw frame, then release. Shares [busy] with [snap]:
     * [SnapHost.release] drops every temporary hold, so a second owner would lose the camera.
     */
    fun captureRaw(sourceId: Int, extraCancelled: () -> Boolean = { false }): SnapRawCapture {
        if (!busy.compareAndSet(false, true)) return SnapRawCapture.Busy
        cancelFlag.set(false)
        captureCancelled = extraCancelled
        try {
            val acquired = host.acquire(CamdCommand.Snap(sourceId))
            if (acquired is SnapAcquireResult.Fail) {
                return SnapRawCapture.Fail(acquired.code)
            }
            val session = (acquired as SnapAcquireResult.Ok).session
            val lastSeq = host.currentSeq(session.physicalId)
            val skip = if (session.coldStart) SnapLimits.COLD_SKIP_FRAMES else 0
            val waited = waitFreshFrame(session, lastSeq, skip)
            if (waited == null) {
                return SnapRawCapture.Fail(if (cancelled()) "cancelled" else "frame_timeout")
            }
            if (waited.empty) return SnapRawCapture.Fail("no_signal")
            return SnapRawCapture.Ok(
                frame = copyRaw(waited.raw),
                sourceId = session.sourceId,
                physicalId = session.physicalId,
                timeMs = wallMs(),
                stockView = session.look.stockView,
            )
        } catch (error: Throwable) {
            runCatching { Log.e(TAG, "preview capture", error) }
            return SnapRawCapture.Fail("grabber_failed")
        } finally {
            // Release, including the AVM restart sleeps, must finish even if the editor closed.
            releaseHost("preview AVM restart")
            captureCancelled = { false }
            busy.set(false)
        }
    }

    fun snap(command: CamdCommand.Snap): String {
        if (!busy.compareAndSet(false, true)) {
            return SnapReply.error("busy")
        }
        cancelFlag.set(false)
        val req = nextReq.getAndIncrement()
        store.beginRequest(req)
        val shots = ArrayList<SnapShot>()
        var inputId = command.inputId
        var fail: String? = null
        try {
            encoder.open()
            val acquired = host.acquire(command)
            if (acquired is SnapAcquireResult.Fail) {
                fail = acquired.code
            } else {
                val session = (acquired as SnapAcquireResult.Ok).session
                inputId = session.sourceId
                var skipLeft = if (session.coldStart) SnapLimits.COLD_SKIP_FRAMES else 0
                var sawEmpty = false
                var sawAny = false
                for (n in 1..command.count) {
                    if (cancelled()) {
                        fail = "cancelled"
                        break
                    }
                    val frameStarted = elapsedMs()
                    val lastSeq = host.currentSeq(session.physicalId)
                    val frame = waitFreshFrame(session, lastSeq, skipLeft)
                    skipLeft = 0
                    if (frame == null) {
                        fail = when {
                            cancelled() -> "cancelled"
                            sawEmpty && !sawAny -> "no_signal"
                            else -> "frame_timeout"
                        }
                        break
                    }
                    if (frame.empty) {
                        sawEmpty = true
                        fail = "no_signal"
                        break
                    }
                    sawAny = true
                    val frameTimeMs = wallMs()
                    val jpeg = try {
                        encoder.encode(frame.raw, session.look)
                    } catch (error: SnapStoreException) {
                        fail = error.code
                        break
                    } catch (error: Throwable) {
                        runCatching { Log.e(TAG, "SNAP encode", error) }
                        fail = "encode_failed"
                        break
                    }
                    val shot = try {
                        store.writeJpeg(req, n, jpeg.bytes, jpeg.width, jpeg.height, frameTimeMs)
                    } catch (error: SnapStoreException) {
                        fail = error.code
                        break
                    } catch (error: Throwable) {
                        runCatching { Log.e(TAG, "SNAP write", error) }
                        fail = "no_space"
                        break
                    }
                    shots.add(shot)
                    if (n < command.count) {
                        val spent = elapsedMs() - frameStarted
                        val wait = command.intervalMs - spent
                        if (wait > 0) sleepCancellable(wait)
                    }
                }
            }
        } catch (error: SnapStoreException) {
            fail = fail ?: error.code
        } catch (error: Throwable) {
            runCatching { Log.e(TAG, "SNAP", error) }
            fail = fail ?: "grabber_failed"
        } finally {
            runCatching { encoder.close() }
            releaseHost("SNAP AVM restart")
            busy.set(false)
        }
        return when {
            shots.isEmpty() -> {
                store.finishRequest(req, delivered = false)
                SnapReply.error(fail ?: "frame_timeout")
            }
            shots.size < command.count -> {
                store.finishRequest(req, delivered = true)
                SnapReply.success(req, inputId, shots, command.count, fail ?: "frame_timeout")
            }
            else -> {
                store.finishRequest(req, delivered = true)
                SnapReply.success(req, inputId, shots, command.count)
            }
        }
    }

    fun free(req: Int) {
        store.free(req)
    }

    fun discardUndelivered(reply: String) {
        val req = SnapReply.reqOf(reply) ?: return
        store.free(req)
    }

    /**
     * [SnapHost.release] waits for grabber files and then starts AVMapp, and that wait
     * uses [Thread.sleep]. An interrupt left by editor close must not skip the restart.
     */
    private fun releaseHost(logLabel: String) {
        val interrupted = Thread.interrupted()
        try {
            host.release()
        } catch (error: Throwable) {
            runCatching { Log.e(TAG, logLabel, error) }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun cancelled(): Boolean =
        cancelFlag.get() || captureCancelled() || host.cancelled() || Thread.currentThread().isInterrupted

    private fun waitFreshFrame(
        session: SnapSession,
        lastSeq: Int,
        skipStart: Int,
    ): WaitedFrame? {
        val deadline = elapsedMs() + SnapLimits.FRAME_TIMEOUT_MS
        var skipLeft = skipStart
        var seenSeq = lastSeq
        var emptyOnly = true
        var sawFrame = false
        while (elapsedMs() < deadline) {
            if (cancelled()) return null
            val seq = host.currentSeq(session.physicalId)
            if (seq == 0 || seq == lastSeq || seq == seenSeq) {
                sleepCancellable(pollMs)
                continue
            }
            var raw = host.readFrame(session.physicalId)
            if (raw != null && raw.seq != lastSeq && raw.seq != seenSeq) {
                sawFrame = true
                seenSeq = raw.seq
                if (skipLeft > 0) {
                    skipLeft -= 1
                    sleepCancellable(pollMs)
                    continue
                }
                val againSeq = host.currentSeq(session.physicalId)
                if (againSeq != 0 && againSeq != raw.seq) {
                    val again = host.readFrame(session.physicalId)
                    if (again != null && again.seq != raw.seq) {
                        raw = again
                        seenSeq = raw.seq
                    }
                }
                val empty = SnapUyvy.isEmptySignal(raw.pixels, raw.width, raw.height)
                if (empty) {
                    emptyOnly = true
                    sleepCancellable(pollMs)
                    continue
                }
                emptyOnly = false
                return WaitedFrame(raw, empty = false)
            }
            sleepCancellable(pollMs)
        }
        if (sawFrame && emptyOnly) return WaitedFrame(
            SnapRawFrame(0, 0, seenSeq, java.nio.ByteBuffer.allocate(0)),
            empty = true,
        )
        return null
    }

    private fun sleepCancellable(ms: Long) {
        var left = ms
        while (left > 0 && !cancelled()) {
            val slice = minOf(left, SnapLimits.CANCEL_SLICE_MS)
            try {
                sleeper(slice)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                cancelFlag.set(true)
                return
            }
            left -= slice
        }
    }

    private fun copyRaw(frame: SnapRawFrame): SnapRawFrame {
        val src = frame.pixels.duplicate()
        src.position(0)
        val copy = ByteBuffer.allocateDirect(src.remaining()).order(ByteOrder.nativeOrder())
        copy.put(src)
        copy.position(0)
        return SnapRawFrame(frame.width, frame.height, frame.seq, copy)
    }

    private class WaitedFrame(val raw: SnapRawFrame, val empty: Boolean)

    private companion object {
        const val TAG = "CamdSnap"
    }
}
