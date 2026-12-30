package vad.dashing.camd

import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal data class SnapSession(
    val sourceId: Int,
    val physicalId: Int,
    val look: SnapLook,
    val coldStart: Boolean,
    val seqAtRequest: Int,
)

internal sealed class SnapAcquireResult {
    data class Ok(val session: SnapSession) : SnapAcquireResult()
    data class Fail(val code: String) : SnapAcquireResult()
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
    private val sleeper: (Long) -> Unit = { ms -> Thread.sleep(ms) },
    private val pollMs: Long = 20L,
) {
    private val busy = AtomicBoolean(false)
    private val nextReq = AtomicInteger(1)
    private val cancelFlag = AtomicBoolean(false)

    fun cancel() {
        cancelFlag.set(true)
    }

    fun isBusy(): Boolean = busy.get()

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
                return SnapReply.error(fail)
            }
            val session = (acquired as SnapAcquireResult.Ok).session
            inputId = session.sourceId
            var lastSeq = session.seqAtRequest
            var skipLeft = if (session.coldStart) SnapLimits.COLD_SKIP_FRAMES else 0
            var sawEmpty = false
            var sawAny = false
            for (n in 1..command.count) {
                if (cancelled()) {
                    fail = "cancelled"
                    break
                }
                val frameStarted = elapsedMs()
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
                lastSeq = frame.raw.seq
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
                    store.writeJpeg(req, n, jpeg.bytes, jpeg.width, jpeg.height)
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
                    if (wait > 0) sleepInterruptible(wait)
                }
            }
        } catch (error: SnapStoreException) {
            fail = fail ?: error.code
        } catch (error: Throwable) {
            runCatching { Log.e(TAG, "SNAP", error) }
            fail = fail ?: "grabber_failed"
        } finally {
            runCatching { encoder.close() }
            runCatching { host.release() }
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

    private fun cancelled(): Boolean =
        cancelFlag.get() || host.cancelled() || Thread.currentThread().isInterrupted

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
            var raw = host.readFrame(session.physicalId)
            if (raw != null && raw.seq != seenSeq && raw.seq != lastSeq) {
                sawFrame = true
                seenSeq = raw.seq
                if (skipLeft > 0) {
                    skipLeft -= 1
                    sleepInterruptible(pollMs)
                    continue
                }
                // Re-read after copy: if the grabber moved on, take the newer frame.
                val again = host.readFrame(session.physicalId)
                if (again != null && again.seq != raw.seq) {
                    raw = again
                    seenSeq = raw.seq
                }
                val empty = SnapUyvy.isEmptySignal(raw.pixels, raw.width, raw.height)
                if (empty) {
                    emptyOnly = true
                    sleepInterruptible(pollMs)
                    continue
                }
                emptyOnly = false
                return WaitedFrame(raw, empty = false)
            }
            sleepInterruptible(pollMs)
        }
        if (sawFrame && emptyOnly) return WaitedFrame(
            SnapRawFrame(0, 0, seenSeq, java.nio.ByteBuffer.allocate(0)),
            empty = true,
        )
        return null
    }

    private fun sleepInterruptible(ms: Long) {
        try {
            sleeper(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            cancelFlag.set(true)
        }
    }

    private class WaitedFrame(val raw: SnapRawFrame, val empty: Boolean)

    private companion object {
        const val TAG = "CamdSnap"
    }
}
