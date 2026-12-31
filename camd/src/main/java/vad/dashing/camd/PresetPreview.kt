package vad.dashing.camd

import android.graphics.Bitmap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal data class FrozenPreviewFrame(
    val raw: SnapRawFrame,
    val sourceId: Int,
    val timeMs: Long,
    val stockView: CamdStockView?,
)

internal sealed class PreviewCaptureState {
    data object Idle : PreviewCaptureState()
    data object Capturing : PreviewCaptureState()
    data class Ready(val frame: FrozenPreviewFrame) : PreviewCaptureState()
    data class Failed(val code: String) : PreviewCaptureState()
    data object Busy : PreviewCaptureState()
}

/**
 * One frozen camera frame for the editor. Capture uses the shared [SnapController]
 * busy flag, then the camera is released. Slider moves only redraw this frame.
 */
internal class PresetPreview(
    private val snaps: SnapController,
) {
    private val captureExec = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "camd-preview-cap").apply { isDaemon = true }
    }
    private val renderExec = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "camd-preview-gl").apply { isDaemon = true }
    }
    private val renderer by lazy { SnapRenderer() }
    private val gate = PreviewRenderGate()
    private val closed = AtomicBoolean(false)
    private val captureCancelled = AtomicBoolean(false)
    private val rendererOpen = AtomicBoolean(false)

    fun capture(sourceId: Int, onState: (PreviewCaptureState) -> Unit) {
        if (closed.get()) return
        captureCancelled.set(false)
        onState(PreviewCaptureState.Capturing)
        captureExec.execute {
            if (closed.get() || captureCancelled.get()) return@execute
            var result = snaps.captureRaw(sourceId) { closed.get() || captureCancelled.get() }
            var waits = 0
            while (result is SnapRawCapture.Busy && waits < 40 && !closed.get() && !captureCancelled.get()) {
                onState(PreviewCaptureState.Busy)
                sleepUnlessClosed(150)
                waits += 1
                result = snaps.captureRaw(sourceId) { closed.get() || captureCancelled.get() }
            }
            if (closed.get()) return@execute
            when (result) {
                is SnapRawCapture.Busy -> onState(PreviewCaptureState.Failed("busy"))
                is SnapRawCapture.Fail -> onState(PreviewCaptureState.Failed(result.code))
                is SnapRawCapture.Ok -> onState(
                    PreviewCaptureState.Ready(
                        FrozenPreviewFrame(
                            raw = result.frame,
                            sourceId = result.sourceId,
                            timeMs = result.timeMs,
                            stockView = result.stockView,
                        ),
                    ),
                )
            }
        }
    }

    fun render(frame: FrozenPreviewFrame, look: SnapLook, onBitmap: (Bitmap?) -> Unit) {
        if (closed.get()) return
        val token = gate.next()
        renderExec.execute {
            if (closed.get() || !gate.isCurrent(token)) return@execute
            val bitmap = try {
                if (!rendererOpen.get()) {
                    renderer.open()
                    rendererOpen.set(true)
                }
                renderer.renderBitmap(frame.raw, look)
            } catch (_: Throwable) {
                null
            }
            // A newer slider value skips the next draw, but a finished draw of this
            // frame is still shown. Dropping it leaves the picture frozen until the finger pauses.
            if (closed.get()) {
                bitmap?.recycle()
                return@execute
            }
            onBitmap(bitmap)
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Do not interrupt: release() restarts AVM with sleeps that throw if the thread is interrupted.
        captureCancelled.set(true)
        captureExec.shutdown()
        renderExec.execute {
            if (rendererOpen.get()) {
                runCatching { renderer.close() }
                rendererOpen.set(false)
            }
        }
        renderExec.shutdown()
    }

    private fun sleepUnlessClosed(ms: Long) {
        val deadline = System.currentTimeMillis() + ms
        while (!closed.get() && !captureCancelled.get() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }
}
