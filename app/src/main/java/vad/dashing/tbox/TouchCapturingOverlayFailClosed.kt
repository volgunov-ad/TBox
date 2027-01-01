package vad.dashing.tbox

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.core.view.isGone
import vad.dashing.tbox.automation.AutomationUserMessageOverlay
import vad.dashing.tbox.externalapi.ExternalApiConnectPromptOverlay
import vad.dashing.tbox.newyear.NewYearGreetingOverlayController

/**
 * Fail-closed teardown for TBM windows that capture touches.
 *
 * Prefer removing the window. If it stays attached after a crash or host loss,
 * mark it [WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE] and hide the view so
 * a dead UI cannot keep eating taps. Ambient overlay is already not touchable
 * and is not registered here.
 */
internal enum class TouchCapturingFailClosedResult {
    Closed,
    MadeUntouchable,
    StillBlocking,
}

internal fun touchCapturingOverlayFailClosedFlags(currentFlags: Int): Int =
    currentFlags or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

internal fun failClosedTouchCapturingWindow(
    isAttached: () -> Boolean,
    removeImmediate: () -> Unit,
    makeUntouchable: () -> Boolean,
    maxRemoveAttempts: Int = 4,
): TouchCapturingFailClosedResult {
    val outcome = removeScreensaverOverlayWindowImmediate(
        isAttached = isAttached,
        removeImmediate = removeImmediate,
        maxAttempts = maxRemoveAttempts,
    )
    if (screensaverHideMayDisposeAndClear(outcome)) {
        return TouchCapturingFailClosedResult.Closed
    }
    return if (makeUntouchable()) {
        TouchCapturingFailClosedResult.MadeUntouchable
    } else {
        TouchCapturingFailClosedResult.StillBlocking
    }
}

internal fun applyTouchCapturingFailClosedUntouchable(
    view: View,
    wm: WindowManager?,
): Boolean {
    val params = view.layoutParams as? WindowManager.LayoutParams ?: return false
    params.flags = touchCapturingOverlayFailClosedFlags(params.flags)
    view.isGone = true
    val targetWm = wm ?: return false
    return try {
        targetWm.updateViewLayout(view, params)
        true
    } catch (_: Exception) {
        // GONE still helps if the OEM keeps the window; flags may not apply.
        view.isGone
    }
}

internal object TouchCapturingOverlayFailClosed {
    private const val TAG = "TouchOverlayFailClosed"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { failClosedRegistered("uncaught ${thread.name}: ${error.message}") }
            previous?.uncaughtException(thread, error)
        }
    }

    fun failClosedRegistered(reason: String) {
        val run = {
            runCatching { ScreensaverOverlayController.failClosedFromCrash(reason) }
            runCatching { AutomationUserMessageOverlay.failClosedFromCrash(reason) }
            runCatching { ExternalApiConnectPromptOverlay.failClosedFromCrash(reason) }
            runCatching { NewYearGreetingOverlayController.failClosedFromCrash(reason) }
        }
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            run()
        } else {
            Handler(mainLooper).post { run() }
            run()
        }
        TboxRepository.addLog("ERROR", TAG, "fail-closed: $reason")
    }
}
