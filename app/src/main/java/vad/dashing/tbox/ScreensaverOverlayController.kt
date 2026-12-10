package vad.dashing.tbox

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 */
object ScreensaverOverlayController {
    private const val TAG = "ScreensaverOverlay"
    private const val CONNECT_WAIT_MS = 3_000L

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

    suspend fun show(context: Context, snapshot: ScreensaverDisplaySnapshot): ScreensaverShowResult {
        if (shownState.value && composeView != null) {
            return ScreensaverShowResult.AlreadyShown
        }
        val appContext = context.applicationContext
        val a11yWm = ensureAccessibilityWindowManager(appContext)
            ?: return ScreensaverShowResult.AccessibilityUnavailable
        return withContext(Dispatchers.Main.immediate) {
            if (shownState.value && composeView != null) {
                return@withContext ScreensaverShowResult.AlreadyShown
            }
            hideInternal()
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
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    // Touchable + modal (touches do not fall through). No FLAG_KEEP_SCREEN_ON (L18).
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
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
                TboxRepository.addLog("INFO", TAG, "shown")
                ScreensaverShowResult.Shown
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", TAG, "show failed: ${e.message}")
                hideInternal()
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
        // Fire-and-forget from Compose / UI; hideInternal is main-safe when already on Main.
        val view = composeView
        if (view != null && view.handler != null) {
            view.post { hideInternal() }
        } else {
            hideInternal()
        }
    }

    suspend fun hideAwait() {
        withContext(Dispatchers.Main.immediate) {
            hideInternal()
        }
    }

    private fun hideInternal() {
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
        if (shownState.value) {
            shownState.value = false
            TboxRepository.addLog("INFO", TAG, "hidden")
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

    private suspend fun resolveBgImageFile(appContext: Context, relPath: String?): File? {
        if (relPath.isNullOrBlank()) return null
        val lookup = SettingsManager(appContext).launcherAppIconLookup()
        return ScreensaverBackgroundImageStorage.resolveFile(appContext.filesDir, relPath, lookup)
    }
}
