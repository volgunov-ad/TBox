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
    private val renderer = SnapRenderer()
    private val gate = PreviewRenderGate()
    private val closed = AtomicBoolean(false)
    private val rendererOpen = AtomicBoolean(false)

    fun capture(sourceId: Int, onState: (PreviewCaptureState) -> Unit) {
        if (closed.get()) return
        onState(PreviewCaptureState.Capturing)
        captureExec.execute {
            if (closed.get()) return@execute
            var result = snaps.captureRaw(sourceId)
            var waits = 0
            while (result is SnapRawCapture.Busy && waits < 40 && !closed.get()) {
                onState(PreviewCaptureState.Busy)
                try {
                    Thread.sleep(150)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return@execute
                }
                waits += 1
                result = snaps.captureRaw(sourceId)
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
        captureExec.shutdownNow()
        renderExec.execute {
            if (rendererOpen.get()) {
                runCatching { renderer.close() }
                rendererOpen.set(false)
            }
        }
        renderExec.shutdown()
    }
}
