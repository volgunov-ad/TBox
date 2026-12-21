package vad.dashing.tbox

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import vad.dashing.tbox.ui.AmbientEffectOverlayUI
import vad.dashing.tbox.ui.MyLifecycleOwner
import vad.dashing.tbox.ui.theme.TboxAppTheme

enum class AmbientEffectShowResult {
    Shown,
    Replaced,
    OverlayPermissionMissing,
    Failed,
}

/**
 * Fullscreen decorative overlay hosted as [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY],
 * the same default layer floating panels use. Does not enable or require an accessibility
 * service. The window is [WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE], so every touch goes
 * to the windows underneath. Hosted from the application context so the tile and automations
 * can show it while TBox Monitor is in the background or in the Adayo window.
 */
object AmbientEffectOverlayController {
    private const val TAG = "AmbientEffectOverlay"

    private val shownState = MutableStateFlow(false)
    val isShown: StateFlow<Boolean> = shownState.asStateFlow()

    private val snapshotState = MutableStateFlow(ambientEffectDisplaySnapshotDefaults())
    val snapshot: StateFlow<AmbientEffectDisplaySnapshot> = snapshotState.asStateFlow()

    @Volatile
    var activeSourceKey: String? = null
        private set

    @Volatile
    private var composeView: ComposeView? = null
    @Volatile
    private var windowManager: WindowManager? = null
    @Volatile
    private var lifecycleOwner: MyLifecycleOwner? = null

    private fun isActivelyShown(): Boolean {
        val view = composeView
        return shownState.value && view != null && view.isAttachedToWindow
    }

    suspend fun show(
        context: Context,
        snapshot: AmbientEffectDisplaySnapshot,
        sourceKey: String,
    ): AmbientEffectShowResult {
        if (isActivelyShown()) {
            return withContext(Dispatchers.Main.immediate) {
                replaceInternal(snapshot, sourceKey)
                AmbientEffectShowResult.Replaced
            }
        }
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) {
            return AmbientEffectShowResult.OverlayPermissionMissing
        }
        val wm = appContext.getSystemService(WindowManager::class.java)
            ?: return AmbientEffectShowResult.Failed
        return withContext(Dispatchers.Main.immediate) {
            if (isActivelyShown()) {
                replaceInternal(snapshot, sourceKey)
                return@withContext AmbientEffectShowResult.Replaced
            }
            hideInternal()
            try {
                val owner = MyLifecycleOwner().also {
                    it.setCurrentState(Lifecycle.State.CREATED)
                    it.setCurrentState(Lifecycle.State.STARTED)
                    it.setCurrentState(Lifecycle.State.RESUMED)
                }
                val view = ComposeView(appContext).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    // keep composition across ensureOnTop detach/re-add (owned lifecycle)
                    setViewCompositionStrategy(ambientEffectOverlayCompositionStrategy())
                    setViewTreeLifecycleOwner(owner)
                    setViewTreeSavedStateRegistryOwner(owner)
                    setViewTreeViewModelStoreOwner(owner)
                    setContent {
                        TboxAppTheme(theme = 2) {
                            val current by snapshotState.collectAsState()
                            AmbientEffectOverlayUI(snapshot = current)
                        }
                    }
                }
                val (widthPx, heightPx) = realDisplaySizePx(wm)
                val params = WindowManager.LayoutParams(
                    widthPx,
                    heightPx,
                    ambientEffectOverlayWindowType(),
                    ambientEffectOverlayWindowFlags(),
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                    title = "TBox Ambient Effect"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                wm.addView(view, params)
                composeView = view
                windowManager = wm
                lifecycleOwner = owner
                snapshotState.value = snapshot
                activeSourceKey = sourceKey
                shownState.value = true
                TboxRepository.addLog("INFO", TAG, "shown ${widthPx}x${heightPx} ${snapshot.effect.storageKey}")
                AmbientEffectShowResult.Shown
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", TAG, "show failed: ${e.message}")
                hideInternal()
                AmbientEffectShowResult.Failed
            }
        }
    }

    /**
     * Re-adds the overlay last on its WindowManager so it stays above other
     * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY] windows such as floating panels.
     *
     * The [ComposeView] uses [ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed]
     * so this detach/re-add does not dispose the particle composition (default
     * [ViewCompositionStrategy.DisposeOnDetachedFromWindow] would respawn effects).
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
        runOnMain { hideInternal() }
    }

    fun onHostDisconnected() {
        runOnMain { hideInternal() }
    }

    suspend fun hideAwait() {
        withContext(Dispatchers.Main.immediate) {
            hideInternal()
        }
    }

    private fun replaceInternal(snapshot: AmbientEffectDisplaySnapshot, sourceKey: String) {
        snapshotState.value = snapshot
        activeSourceKey = sourceKey
        TboxRepository.addLog("INFO", TAG, "replaced ${snapshot.effect.storageKey}")
    }

    private fun runOnMain(block: () -> Unit) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            block()
        } else {
            Handler(mainLooper).post(block)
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
        activeSourceKey = null
        snapshotState.value = ambientEffectDisplaySnapshotDefaults()
        if (shownState.value) {
            shownState.value = false
            TboxRepository.addLog("INFO", TAG, "hidden")
        }
    }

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
}

/**
 * Composition lives until [MyLifecycleOwner] is destroyed in [AmbientEffectOverlayController]
 * hide paths — not when [AmbientEffectOverlayController.ensureOnTop] briefly detaches the view.
 */
internal fun ambientEffectOverlayCompositionStrategy(): ViewCompositionStrategy =
    ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
