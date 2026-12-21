package vad.dashing.tbox

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import vad.dashing.tbox.ui.MyLifecycleOwner
import vad.dashing.tbox.ui.ScreensaverOverlayUI
import vad.dashing.tbox.ui.theme.TboxAppTheme

enum class ScreensaverShowResult {
    Shown,
    AlreadyShown,
    AccessibilityUnavailable,
    Failed,
}

/**
 * Fullscreen screensaver hosted as [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]
 * (L8). Never uses [WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON] (L18). Floating panels
 * stay mounted underneath (L10); [ensureOnTop] re-asserts that after panel remounts on the
 * same accessibility WindowManager.
 *
 * Size uses the **real** display metrics (not [WindowManager.LayoutParams.MATCH_PARENT]): on
 * A10 Adayo, MATCH_PARENT resolves to the app area above SystemUI `CarNavigationBar`
 * (e.g. 1920×960 while the bar occupies y=960..1080), so the stock Home/apps/climate
 * strip stayed visible.
 *
 * When shown, suppresses [AmbientEffectOverlayController] so ambient step/draw stop under the
 * screensaver (audit M5); on hide, restores ambient only if it was active before.
 */
object ScreensaverOverlayController {
    private const val TAG = "ScreensaverOverlay"
    private const val CONNECT_WAIT_MS = 3_000L

    private val restoreScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val shownState = MutableStateFlow(false)
    val isShown: StateFlow<Boolean> = shownState.asStateFlow()

    @Volatile
    private var composeView: ComposeView? = null
    @Volatile
    private var windowManager: WindowManager? = null
    @Volatile
    private var lifecycleOwner: MyLifecycleOwner? = null
    @Volatile
    private var activeSnapshot: ScreensaverDisplaySnapshot? = null

    /** True only while the overlay view is still attached to a WindowManager. */
    private fun isActivelyShown(): Boolean {
        val view = composeView
        return shownState.value && view != null && view.isAttachedToWindow
    }

    suspend fun show(context: Context, snapshot: ScreensaverDisplaySnapshot): ScreensaverShowResult {
        if (isActivelyShown()) {
            return ScreensaverShowResult.AlreadyShown
        }
        val appContext = context.applicationContext
        val a11yWm = ensureAccessibilityWindowManager(appContext)
            ?: return ScreensaverShowResult.AccessibilityUnavailable
        return withContext(Dispatchers.Main.immediate) {
            if (isActivelyShown()) {
                return@withContext ScreensaverShowResult.AlreadyShown
            }
            // Clear zombie state left after a11y death (view gone, flags still "shown").
            // Do not restore ambient here — suppress runs after a successful show.
            hideInternal(restoreAmbient = false)
            try {
                val bgImageFile = withContext(Dispatchers.IO) {
                    resolveBgImageFile(appContext, snapshot.bgImageRelPath)
                }
                val owner = MyLifecycleOwner().also {
                    it.setCurrentState(Lifecycle.State.CREATED)
                    it.setCurrentState(Lifecycle.State.STARTED)
                    it.setCurrentState(Lifecycle.State.RESUMED)
                }
                val view = ComposeView(appContext).apply {
                    setViewTreeLifecycleOwner(owner)
                    setViewTreeSavedStateRegistryOwner(owner)
                    setViewTreeViewModelStoreOwner(owner)
                    setContent {
                        TboxAppTheme(theme = 2) {
                            ScreensaverOverlayUI(
                                snapshot = snapshot,
                                bgImageFile = bgImageFile,
                                onDismiss = { hide() },
                            )
                        }
                    }
                }
                applyImmersiveSticky(view)
                val (widthPx, heightPx) = realDisplaySizePx(a11yWm)
                val params = WindowManager.LayoutParams(
                    widthPx,
                    heightPx,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    // Touchable + modal (touches do not fall through). No FLAG_KEEP_SCREEN_ON (L18).
                    // FLAG_LAYOUT_NO_LIMITS lets the explicit real-pixel size draw over the nav bar.
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                    title = "TBox Screensaver"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                a11yWm.addView(view, params)
                composeView = view
                windowManager = a11yWm
                lifecycleOwner = owner
                activeSnapshot = snapshot
                shownState.value = true
                // Stop ambient draw under the screensaver; restore after hide if it was on (M5).
                AmbientEffectOverlayController.suppressForScreensaver()
                TboxRepository.addLog("INFO", TAG, "shown ${widthPx}x${heightPx}")
                ScreensaverShowResult.Shown
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", TAG, "show failed: ${e.message}")
                hideInternal(restoreAmbient = true)
                ScreensaverShowResult.Failed
            }
        }
    }

    /**
     * Re-adds the screensaver view last on its WindowManager so it stays above other
     * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] windows (floating panels).
     * No-op when not shown or not attached. Call from the main thread after panel
     * [WindowManager.addView] / remount / z-order sync.
     */
    fun ensureOnTop() {
        val view = composeView ?: return
        val wm = windowManager ?: return
        if (!shownState.value || !view.isAttachedToWindow) return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        try {
            wm.removeViewImmediate(view)
            wm.addView(view, params)
        } catch (e: Exception) {
            TboxRepository.addLog("WARN", TAG, "ensureOnTop failed: ${e.message}")
        }
    }

    fun hide() {
        // Fire-and-forget from Compose / UI / a11y detach; always hop to main.
        runOnMain { hideInternal(restoreAmbient = true) }
    }

    /**
     * Clears controller state when the accessibility WindowManager token dies.
     * The system may already have removed the view; we must not leave
     * [isShown]=`true` / a stale [composeView] that makes [show] a permanent no-op.
     */
    fun onHostDisconnected() {
        runOnMain { hideInternal(restoreAmbient = true) }
    }

    suspend fun hideAwait() {
        withContext(Dispatchers.Main.immediate) {
            hideInternal(restoreAmbient = true)
        }
    }

    private fun runOnMain(block: () -> Unit) {
        // Unit tests: Looper.getMainLooper() throws (not mocked) — run inline.
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            block()
        } else {
            Handler(mainLooper).post(block)
        }
    }

    private fun hideInternal(restoreAmbient: Boolean) {
        val appContext = composeView?.context?.applicationContext
        val wasShown = shownState.value
        val view = composeView
        if (view != null) {
            runCatching {
                if (view.isAttachedToWindow) windowManager?.removeView(view)
            }
            runCatching { view.disposeComposition() }
        }
        lifecycleOwner?.setCurrentState(Lifecycle.State.DESTROYED)
        lifecycleOwner?.clear()
        composeView = null
        windowManager = null
        lifecycleOwner = null
        activeSnapshot = null
        if (wasShown) {
            shownState.value = false
            TboxRepository.addLog("INFO", TAG, "hidden")
            if (restoreAmbient) {
                restoreScope.launch {
                    AmbientEffectOverlayController.restoreAfterScreensaverIfNeeded(appContext)
                }
            }
        }
    }

    private suspend fun ensureAccessibilityWindowManager(appContext: Context): WindowManager? {
        OverlayAccessibilityService.windowManager.value?.let { return it }
        if (!OverlayAccessibilityService.connected.value) {
            val enabled = withContext(Dispatchers.IO) {
                OverlayAccessibilityEnabler.apply(appContext, true)
            }
            if (!enabled) return null
            val connected = withTimeoutOrNull(CONNECT_WAIT_MS) {
                OverlayAccessibilityService.connected.first { it }
            }
            if (connected == null) return null
        }
        return withTimeoutOrNull(CONNECT_WAIT_MS) {
            OverlayAccessibilityService.windowManager.first { it != null }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveSticky(view: View) {
        view.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )
    }

    /**
     * Physical display size for a fullscreen overlay. Prefer real metrics over app metrics:
     * A10 overrides app height to exclude SystemUI CarNavigationBar (960 vs real 1080).
     */
    @Suppress("DEPRECATION")
    internal fun realDisplaySizePx(wm: WindowManager): Pair<Int, Int> {
        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                val bounds = wm.maximumWindowMetrics.bounds
                chooseScreensaverOverlaySizePx(
                    realWidth = bounds.width(),
                    realHeight = bounds.height(),
                )
            } else {
                val metrics = DisplayMetrics()
                wm.defaultDisplay.getRealMetrics(metrics)
                chooseScreensaverOverlaySizePx(
                    realWidth = metrics.widthPixels,
                    realHeight = metrics.heightPixels,
                )
            }
        } catch (_: Exception) {
            chooseScreensaverOverlaySizePx(realWidth = 0, realHeight = 0)
        }
    }

    private suspend fun resolveBgImageFile(appContext: Context, relPath: String?): File? {
        if (relPath.isNullOrBlank()) return null
        val lookup = SettingsManager(appContext).launcherAppIconLookup()
        return ScreensaverBackgroundImageStorage.resolveFile(appContext.filesDir, relPath, lookup)
    }
}

/**
 * Picks explicit pixel size for the screensaver overlay. Positive real metrics win;
 * otherwise fall back to MATCH_PARENT (best-effort on broken Display APIs).
 */
internal fun chooseScreensaverOverlaySizePx(
    realWidth: Int,
    realHeight: Int,
): Pair<Int, Int> {
    if (realWidth > 0 && realHeight > 0) {
        return realWidth to realHeight
    }
    return WindowManager.LayoutParams.MATCH_PARENT to WindowManager.LayoutParams.MATCH_PARENT
}
