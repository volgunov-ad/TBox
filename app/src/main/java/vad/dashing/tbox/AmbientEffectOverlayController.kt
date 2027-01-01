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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import vad.dashing.tbox.newyear.NewYearGreetingOverlayController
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
 * Fullscreen decorative overlay. Default host is
 * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY] (same as floating panels).
 * When «Панели поверх штатных баров» is on and [OverlayAccessibilityService] is already
 * connected, the overlay uses [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] on
 * that service WindowManager so [ensureOnTop] can sit above a11y panels. Never enables
 * accessibility by itself. The window is [WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE],
 * so every touch goes to the windows underneath. Hosted from the application context so
 * the tile and automations can show it while TBox Monitor is in the background or in the
 * Adayo window.
 */
object AmbientEffectOverlayController {
    private const val TAG = "AmbientEffectOverlay"

    private val shownState = MutableStateFlow(false)
    val isShown: StateFlow<Boolean> = shownState.asStateFlow()

    private val snapshotState = MutableStateFlow(ambientEffectDisplaySnapshotDefaults())
    val snapshot: StateFlow<AmbientEffectDisplaySnapshot> = snapshotState.asStateFlow()

    private val activeSourceKeyState = MutableStateFlow<String?>(null)
    val activeSourceKeyFlow: StateFlow<String?> = activeSourceKeyState.asStateFlow()

    val activeSourceKey: String?
        get() = activeSourceKeyState.value

    /**
     * When non-null, ambient was active (or requested) while the screensaver covered the
     * screen; restore after [restoreAfterScreensaverIfNeeded]. Cleared by an explicit hide.
     */
    @Volatile
    private var screensaverRestore: AmbientEffectScreensaverRestore? = null

    /** Application context kept so screensaver hide can restore without a live ComposeView. */
    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var composeView: ComposeView? = null
    @Volatile
    private var windowManager: WindowManager? = null
    @Volatile
    private var lifecycleOwner: MyLifecycleOwner? = null
    @Volatile
    private var hostedOnAccessibilityOverlay: Boolean = false

    private fun isActivelyShown(): Boolean {
        val view = composeView
        return shownState.value && view != null && view.isAttachedToWindow
    }

    /** True while a live overlay is up, or while ambient is deferred under the screensaver. */
    fun isShownOrPendingScreensaverRestore(): Boolean =
        shownState.value || screensaverRestore != null

    /** Source of the live overlay, or of the screensaver-deferred session. */
    fun effectiveSourceKey(): String? =
        activeSourceKey ?: screensaverRestore?.sourceKey

    suspend fun show(
        context: Context,
        snapshot: AmbientEffectDisplaySnapshot,
        sourceKey: String,
    ): AmbientEffectShowResult {
        val appContext = context.applicationContext
        appContextRef = appContext
        // Under the screensaver: stash only — do not mount or keep drawing (audit M5).
        if (ambientEffectShouldDeferShowForScreensaver(ScreensaverOverlayController.isShown.value)) {
            return withContext(Dispatchers.Main.immediate) {
                val hadPending = screensaverRestore != null || isActivelyShown()
                screensaverRestore = AmbientEffectScreensaverRestore(snapshot, sourceKey)
                if (isActivelyShown()) {
                    hideInternal(clearScreensaverRestore = false)
                }
                TboxRepository.addLog(
                    "INFO",
                    TAG,
                    "deferred under screensaver ${snapshot.effect.storageKey}",
                )
                if (hadPending) AmbientEffectShowResult.Replaced else AmbientEffectShowResult.Shown
            }
        }
        if (isActivelyShown()) {
            return withContext(Dispatchers.Main.immediate) {
                replaceInternal(snapshot, sourceKey)
                AmbientEffectShowResult.Replaced
            }
        }
        val panelsAboveBars = withContext(Dispatchers.IO) {
            SettingsManager(appContext).floatingPanelsAboveSystemBarsFlow.first()
        }
        val a11yWm = OverlayAccessibilityService.windowManager.value
        val useA11y = ambientEffectUsesAccessibilityOverlay(
            panelsAboveSystemBars = panelsAboveBars,
            accessibilityServiceConnected = a11yWm != null,
        )
        if (!useA11y && !Settings.canDrawOverlays(appContext)) {
            return AmbientEffectShowResult.OverlayPermissionMissing
        }
        val wm = if (useA11y) {
            a11yWm
        } else {
            appContext.getSystemService(WindowManager::class.java)
        } ?: return AmbientEffectShowResult.Failed
        return withContext(Dispatchers.Main.immediate) {
            if (ambientEffectShouldDeferShowForScreensaver(ScreensaverOverlayController.isShown.value)) {
                val hadPending = screensaverRestore != null || isActivelyShown()
                screensaverRestore = AmbientEffectScreensaverRestore(snapshot, sourceKey)
                if (isActivelyShown()) {
                    hideInternal(clearScreensaverRestore = false)
                }
                return@withContext if (hadPending) {
                    AmbientEffectShowResult.Replaced
                } else {
                    AmbientEffectShowResult.Shown
                }
            }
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
                    // ensureOnTop detaches the window, so the composition must be rebuilt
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
                    ambientEffectOverlayWindowType(useA11y),
                    ambientEffectOverlayWindowFlags(),
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                    title = "TBox Ambient Effect"
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                wm.addView(view, params)
                composeView = view
                windowManager = wm
                lifecycleOwner = owner
                hostedOnAccessibilityOverlay = useA11y
                snapshotState.value = snapshot
                activeSourceKeyState.value = sourceKey
                screensaverRestore = null
                shownState.value = true
                NewYearGreetingOverlayController.ensureOnTop()
                TboxRepository.addLog(
                    "INFO",
                    TAG,
                    "shown ${widthPx}x${heightPx} ${snapshot.effect.storageKey} " +
                        if (useA11y) "a11y" else "app-overlay",
                )
                AmbientEffectShowResult.Shown
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", TAG, "show failed: ${e.message}")
                hideInternal()
                AmbientEffectShowResult.Failed
            }
        }
    }

    /**
     * Re-adds the overlay last on its WindowManager so it stays above other windows of the
     * same type (floating panels on application or accessibility overlay).
     *
     * Detaching cancels the window recomposer, so [ambientEffectOverlayCompositionStrategy]
     * disposes the composition here and the re-add builds a new one. Particles respawn; a
     * composition kept across the detach would stop animating.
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

    /**
     * Moves a shown overlay between application and accessibility hosts when floating panels
     * switch layer. Main-thread only. Does not enable accessibility.
     *
     * @param accessibilityWm non-null while panels are on the a11y layer
     * @param applicationWm fallback [WindowManager] from the app / service context
     */
    fun remountForPanelHost(accessibilityWm: WindowManager?, applicationWm: WindowManager?) {
        val view = composeView ?: return
        if (!shownState.value) return
        val wantA11y = accessibilityWm != null
        val targetWm = if (wantA11y) accessibilityWm else applicationWm
        if (targetWm == null) {
            hideInternal()
            return
        }
        if (!wantA11y &&
            applicationWm != null &&
            !Settings.canDrawOverlays(view.context.applicationContext)
        ) {
            hideInternal()
            return
        }
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val targetType = ambientEffectOverlayWindowType(wantA11y)
        // App-overlay hosts from application vs service Context may be distinct objects;
        // stay put and only re-assert z-order when the layer already matches.
        val sameA11yHost = wantA11y && windowManager === targetWm
        val sameAppLayer = !wantA11y && !hostedOnAccessibilityOverlay
        if ((sameA11yHost || sameAppLayer) &&
            params.type == targetType &&
            view.isAttachedToWindow
        ) {
            ensureOnTop()
            return
        }
        val oldWm = windowManager
        try {
            if (view.isAttachedToWindow) {
                oldWm?.removeViewImmediate(view)
            }
            params.type = targetType
            // Accessibility WindowManager stamps its service token; clear before re-add.
            params.token = null
            targetWm.addView(view, params)
            windowManager = targetWm
            hostedOnAccessibilityOverlay = wantA11y
            TboxRepository.addLog(
                "INFO",
                TAG,
                "remounted ${if (wantA11y) "a11y" else "app-overlay"}",
            )
        } catch (e: Exception) {
            TboxRepository.addLog("WARN", TAG, "remountForPanelHost failed: ${e.message}")
            hideInternal()
        }
    }

    /**
     * Called when the screensaver is shown: tear down the ambient window so step/draw stop,
     * and remember the session for [restoreAfterScreensaverIfNeeded].
     */
    fun suppressForScreensaver() {
        runOnMain {
            val pending = ambientEffectSuppressForScreensaver(
                shown = isActivelyShown(),
                snapshot = if (isActivelyShown()) snapshotState.value else null,
                sourceKey = activeSourceKey,
            )
            if (pending != null) {
                screensaverRestore = pending
                hideInternal(clearScreensaverRestore = false)
                TboxRepository.addLog("INFO", TAG, "suppressed for screensaver")
            }
        }
    }

    /**
     * After the screensaver hides: remount ambient only if it was active (or requested)
     * before/during the screensaver. No-op when ambient was already off.
     */
    suspend fun restoreAfterScreensaverIfNeeded(context: Context? = null) {
        val pending = withContext(Dispatchers.Main.immediate) {
            val restore = ambientEffectRestoreAfterScreensaver(screensaverRestore)
            screensaverRestore = null
            restore
        } ?: return
        if (ScreensaverOverlayController.isShown.value) {
            // Screensaver reappeared before we could restore — keep the stash.
            withContext(Dispatchers.Main.immediate) {
                screensaverRestore = pending
            }
            return
        }
        val appContext = context?.applicationContext
            ?: appContextRef
            ?: return
        show(appContext, pending.snapshot, pending.sourceKey)
    }

    fun hide() {
        runOnMain { hideInternal() }
    }

    fun onHostDisconnected() {
        runOnMain { hideInternal() }
    }

    /**
     * Clears overlay state when the accessibility WindowManager token dies and this overlay
     * was hosted there. No-op while on [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY].
     */
    fun onAccessibilityHostDisconnected() {
        runOnMain {
            if (hostedOnAccessibilityOverlay) {
                hideInternal()
            }
        }
    }

    suspend fun hideAwait() {
        withContext(Dispatchers.Main.immediate) {
            hideInternal()
        }
    }

    private fun replaceInternal(snapshot: AmbientEffectDisplaySnapshot, sourceKey: String) {
        snapshotState.value = snapshot
        activeSourceKeyState.value = sourceKey
        screensaverRestore = null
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

    private fun hideInternal(clearScreensaverRestore: Boolean = true) {
        val view = composeView
        if (view != null) {
            runCatching {
                // Before the first frame the view has a parent but is not attached yet.
                if (view.isAttachedToWindow || view.parent != null) windowManager?.removeView(view)
            }
            runCatching { view.disposeComposition() }
        }
        lifecycleOwner?.setCurrentState(Lifecycle.State.DESTROYED)
        lifecycleOwner?.clear()
        composeView = null
        windowManager = null
        lifecycleOwner = null
        hostedOnAccessibilityOverlay = false
        activeSourceKeyState.value = null
        snapshotState.value = ambientEffectDisplaySnapshotDefaults()
        if (clearScreensaverRestore) {
            screensaverRestore = null
        }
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
 * The composition is bound to the window recomposer, which dies on detach, so it has to die
 * with it. [AmbientEffectOverlayController.ensureOnTop] then gets a fresh one on re-attach.
 */
internal fun ambientEffectOverlayCompositionStrategy(): ViewCompositionStrategy =
    ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool
