package vad.dashing.tbox.newyear

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * Plain view instead of Compose: a Compose recomposer dies each time the window is re-added to
 * restore z-order, while this view just keeps drawing from the same start time.
 */
@SuppressLint("ViewConstructor")
internal class NewYearGreetingView(
    context: Context,
    private val scene: NewYearGreetingScene,
    private val startedAtMs: Long,
    private val onTouch: () -> Unit,
    private val onDrawFailed: (Throwable) -> Unit,
) : View(context) {
    private var failed = false

    override fun onDraw(canvas: Canvas) {
        if (failed) return
        try {
            val elapsed = SystemClock.uptimeMillis() - startedAtMs
            scene.draw(canvas, width, height, elapsed)
            if (elapsed < NewYearGreetingTimeline.END_MS) postInvalidateDelayed(FRAME_INTERVAL_MS)
        } catch (t: Throwable) {
            failed = true
            onDrawFailed(t)
        }
    }

    /** Any touch closes the greeting; it is consumed and never reaches the window underneath. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) onTouch()
        return true
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 33L
    }
}
