package vad.dashing.tbox.newyear

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vad.dashing.tbox.AmbientEffectOverlayController
import vad.dashing.tbox.OverlayAccessibilityService
import vad.dashing.tbox.R
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.TouchCapturingFailClosedResult
import vad.dashing.tbox.applyTouchCapturingFailClosedUntouchable
import vad.dashing.tbox.failClosedTouchCapturingWindow

/**
 * Fullscreen New Year greeting. Uses the accessibility layer when [OverlayAccessibilityService]
 * is already connected (covers the system bars), else the application overlay layer; it never
 * enables the service itself. Any touch or the end of the timeline removes the window.
 */
internal object NewYearGreetingOverlayController {
    private const val TAG = "NewYearGreeting"
    private const val WINDOW_TITLE = "TBox New Year Greeting"

    /** A cue this late (busy main thread after boot) would no longer match the picture. */
    private const val MAX_CUE_LAG_MS = 150L

    private class Session(
        val view: View,
        val windowManager: WindowManager,
        val onAccessibilityLayer: Boolean,
        val sounds: NewYearGreetingSounds,
    )

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val timers by lazy { Handler(Looper.getMainLooper()) }

    /** Written on the main thread, except when a crash handler tears the window down inline. */
    @Volatile
    private var session: Session? = null

    val isShown: Boolean get() = session != null

    fun canShow(context: Context): Boolean =
        OverlayAccessibilityService.windowManager.value != null ||
            Settings.canDrawOverlays(context)

    /**
     * Takes ownership of [sounds] only when it returns true.
     */
    suspend fun show(
        context: Context,
        year: Int,
        sounds: NewYearGreetingSounds,
        isWanted: () -> Boolean = { true },
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        isWanted() && showOnMain(context, year, sounds)
    }

    private fun showOnMain(context: Context, year: Int, sounds: NewYearGreetingSounds): Boolean {
        if (session != null) return false
        val appContext = context.applicationContext
        val scene = NewYearGreetingScene(appContext.getString(R.string.new_year_greeting_title), year)
        val startedAt = SystemClock.uptimeMillis()
        val view = NewYearGreetingView(
            context = appContext,
            scene = scene,
            startedAtMs = startedAt,
            onTouch = { hideOnMain("touch") },
            // Removing a window from inside its own draw pass is not safe.
            onDrawFailed = { error -> mainHandler.post { hideOnMain("draw failed: ${error.message}") } },
        )
        val added = addToFirstAvailableLayer(appContext, view) ?: return false
        session = Session(view, added.first, added.second, sounds)
        scene.cues.forEach { cue -> scheduleCue(startedAt, cue, sounds) }
        // Independent of drawing, so a stalled animation cannot keep the window on screen.
        timers.postAtTime({ hideOnMain("finished") }, startedAt + NewYearGreetingTimeline.END_MS)
        TboxRepository.addLog("INFO", TAG, "shown on ${if (added.second) "a11y" else "app"} layer")
        return true
    }

    private fun scheduleCue(startedAt: Long, cue: NewYearGreetingCue, sounds: NewYearGreetingSounds) {
        val at = startedAt + cue.atMs
        timers.postAtTime(
            {
                if (SystemClock.uptimeMillis() - at <= MAX_CUE_LAG_MS) sounds.play(cue.sound, cue.pan)
            },
            at,
        )
    }

    private fun addToFirstAvailableLayer(
        context: Context,
        view: View,
    ): Pair<WindowManager, Boolean>? {
        val a11yWm = OverlayAccessibilityService.windowManager.value
        if (a11yWm != null && tryAdd(a11yWm, view, accessibilityLayer = true)) return a11yWm to true
        if (!Settings.canDrawOverlays(context)) return null
        val appWm = context.getSystemService(WindowManager::class.java) ?: return null
        return if (tryAdd(appWm, view, accessibilityLayer = false)) appWm to false else null
    }

    private fun tryAdd(wm: WindowManager, view: View, accessibilityLayer: Boolean): Boolean = try {
        wm.addView(view, layoutParams(wm, accessibilityLayer))
        true
    } catch (e: Exception) {
        TboxRepository.addLog("ERROR", TAG, "addView failed: ${e.message}")
        false
    }

    private fun layoutParams(wm: WindowManager, accessibilityLayer: Boolean): WindowManager.LayoutParams {
        // Real pixels: on A10 MATCH_PARENT stops above the vehicle navigation bar.
        val (widthPx, heightPx) = AmbientEffectOverlayController.realDisplaySizePx(wm)
        return WindowManager.LayoutParams(
            widthPx,
            heightPx,
            if (accessibilityLayer) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = WINDOW_TITLE
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** Re-adds the window last on its layer after another overlay was added. Main thread only. */
    fun ensureOnTop() {
        val current = session ?: return
        val view = current.view
        try {
            current.windowManager.removeViewImmediate(view)
            current.windowManager.addView(view, view.layoutParams)
        } catch (e: Exception) {
            hideOnMain("ensureOnTop failed: ${e.message}")
        }
    }

    fun hide(reason: String) = runOnMain { hideOnMain(reason) }

    /** The system drops accessibility-layer windows together with the service. */
    fun onAccessibilityHostDisconnected() = runOnMain {
        if (session?.onAccessibilityLayer == true) hideOnMain("accessibility service disconnected")
    }

    /** Runs on the calling thread: while the process is dying, the main looper may never get to it. */
    fun failClosedFromCrash(reason: String) = hideOnMain("fail-closed: $reason")

    private fun hideOnMain(reason: String) {
        val current = session ?: return
        session = null
        timers.removeCallbacksAndMessages(null)
        runCatching { current.sounds.release() }
        val view = current.view
        val result = failClosedTouchCapturingWindow(
            // Before the first frame the view has a parent but is not attached yet.
            isAttached = { view.isAttachedToWindow || view.parent != null },
            removeImmediate = { current.windowManager.removeViewImmediate(view) },
            makeUntouchable = { applyTouchCapturingFailClosedUntouchable(view, current.windowManager) },
        )
        val suffix = if (result == TouchCapturingFailClosedResult.Closed) "" else " ($result)"
        TboxRepository.addLog("INFO", TAG, "hidden: $reason$suffix")
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }
}
