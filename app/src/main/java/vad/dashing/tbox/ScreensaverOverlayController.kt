package vad.dashing.tbox

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import java.lang.ref.WeakReference
import vad.dashing.tbox.newyear.NewYearGreetingOverlayController
import vad.dashing.tbox.ui.MyLifecycleOwner
import vad.dashing.tbox.ui.ScreensaverOverlayUI
import vad.dashing.tbox.ui.theme.TboxAppTheme

enum class ScreensaverShowResult {
    Shown,
    AlreadyShown,
    /** A hide arrived before the window was added. */
    Cancelled,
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
 *
 * Hide removes the window with [WindowManager.removeViewImmediate] and only then disposes
 * composition. If the view stays attached, the controller keeps [composeView] / [isShown]
 * so a later hide can retry instead of leaving an invisible touchable zombie.
 *
 * Compose/UI failure, uncaught exception, or host destroy uses [failClosedFromCrash]:
 * prefer closing the window; if it stays attached, mark it not touchable and hide the
 * view so a dead screensaver cannot keep eating taps.
 */
object ScreensaverOverlayController {
    private const val TAG = "ScreensaverOverlay"
    private const val CONNECT_WAIT_MS = 3_000L

    internal const val WINDOW_TITLE = "TBox Screensaver"

    private val restoreScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val showGate = ScreensaverShowGate()

    private val shownState = MutableStateFlow(false)
    val isShown: StateFlow<Boolean> = shownState.asStateFlow()

    @Volatile
    private var composeView: ComposeView? = null
    @Volatile
    private var windowRoot: View? = null
    @Volatile
    private var windowManager: WindowManager? = null
    @Volatile
    private var lifecycleOwner: MyLifecycleOwner? = null
    @Volatile
    private var activeSnapshot: ScreensaverDisplaySnapshot? = null

    /** Views this process added as the screensaver window, including leftovers after a failed hide. */
    private val hostedViews = mutableListOf<WeakReference<View>>()

    /** True only while the overlay view is still attached to a WindowManager. */
    private fun isActivelyShown(): Boolean {
        val root = windowRoot ?: composeView
        return shownState.value && root != null && root.isInWindowManager()
    }

    /**
     * `addView` sets the parent at once, but attaches only on the next frame. A window in that
     * gap still has to be removed, so it must not count as gone.
     */
    private fun View.isInWindowManager(): Boolean = isAttachedToWindow || parent != null

    suspend fun show(context: Context, snapshot: ScreensaverDisplaySnapshot): ScreensaverShowResult {
        if (isActivelyShown()) {
            return ScreensaverShowResult.AlreadyShown
        }
        val appContext = context.applicationContext
        return showGate.show(ScreensaverShowResult.Cancelled) { isCancelled ->
            showWindow(appContext, snapshot, isCancelled)
        }
    }

    private suspend fun showWindow(
        appContext: Context,
        snapshot: ScreensaverDisplaySnapshot,
        isCancelled: () -> Boolean,
    ): ScreensaverShowResult {
        if (isActivelyShown()) {
            return ScreensaverShowResult.AlreadyShown
        }
        val a11yWm = ensureAccessibilityWindowManager(appContext)
            ?: return ScreensaverShowResult.AccessibilityUnavailable
        val bgBitmap = withContext(Dispatchers.IO) {
            loadBgBitmap(appContext, snapshot.bgImageRelPath)
        }
        return withContext(Dispatchers.Main.immediate) {
            // Last suspension is behind: a hide cannot slip in before addView.
            if (isCancelled()) {
                return@withContext ScreensaverShowResult.Cancelled
            }
            if (isActivelyShown()) {
                return@withContext ScreensaverShowResult.AlreadyShown
            }
            // Clear zombie state left after a11y death (view gone, flags still "shown").
            // Do not restore ambient here — suppress runs after a successful show.
            if (!hideInternal(restoreAmbient = false, hostGone = false)) {
                if (isActivelyShown()) {
                    return@withContext ScreensaverShowResult.AlreadyShown
                }
                TboxRepository.addLog("ERROR", TAG, "show blocked: leftover screensaver window")
                return@withContext ScreensaverShowResult.Failed
            }
            removeLeftoverScreensaverWindows(a11yWm)
            if (hasAttachedScreensaverLeftover()) {
                TboxRepository.addLog("ERROR", TAG, "show blocked: leftover screensaver window")
                return@withContext ScreensaverShowResult.Failed
            }
            try {
                val owner = MyLifecycleOwner().also {
                    it.setCurrentState(Lifecycle.State.CREATED)
                    it.setCurrentState(Lifecycle.State.STARTED)
                    it.setCurrentState(Lifecycle.State.RESUMED)
                }
                val view = ComposeView(appContext).apply {
                    // ensureOnTop detaches the window, so the composition must be rebuilt
                    setViewCompositionStrategy(screensaverOverlayCompositionStrategy())
                    bindScreensaverOverlayTreeOwners(this, owner)
                    try {
                        setContent {
                            TboxAppTheme(theme = 2) {
                                ScreensaverOverlayUI(
                                    snapshot = snapshot,
                                    bgBitmap = bgBitmap,
                                    onDismiss = { hide() },
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        failClosedFromCrash("setContent: ${t.message}")
                        throw t
                    }
                }
                val host = ScreensaverOverlayHost(appContext).apply {
                    // WindowManager root: Compose looks up owners upward from this host.
                    bindScreensaverOverlayTreeOwners(this, owner)
                    addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
                applyImmersiveSticky(host)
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
                    title = WINDOW_TITLE
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                a11yWm.addView(host, params)
                rememberHostedView(host)
                composeView = view
                windowRoot = host
                windowManager = a11yWm
                lifecycleOwner = owner
                activeSnapshot = snapshot
                shownState.value = true
                // Stop ambient draw under the screensaver; restore after hide if it was on (M5).
                AmbientEffectOverlayController.suppressForScreensaver()
                NewYearGreetingOverlayController.ensureOnTop()
                TboxRepository.addLog("INFO", TAG, "shown ${widthPx}x${heightPx}")
                ScreensaverShowResult.Shown
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", TAG, "show failed: ${e.message}")
                hideInternal(restoreAmbient = true, hostGone = false)
                ScreensaverShowResult.Failed
            }
        }
    }

    /**
     * Re-adds the screensaver view last on its WindowManager so it stays above other
     * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] windows (floating panels).
     * No-op when not shown or not attached. Call from the main thread after panel
     * [WindowManager.addView] / remount / z-order sync.
     *
     * Detaching cancels the window recomposer, so [screensaverOverlayCompositionStrategy]
     * disposes the composition here and the re-add builds a new one. A composition kept across
     * the detach would neither redraw the clock nor react to the dismiss tap.
     */
    fun ensureOnTop() {
        val view = windowRoot ?: composeView ?: return
        val wm = windowManager ?: return
        if (!shownState.value || !view.isAttachedToWindow) return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val removed = try {
            wm.removeViewImmediate(view)
            !view.isAttachedToWindow
        } catch (e: Exception) {
            TboxRepository.addLog("WARN", TAG, "ensureOnTop remove failed: ${e.message}")
            false
        }
        if (!removed) {
            if (view.isAttachedToWindow) return
        }
        try {
            wm.addView(view, params)
        } catch (e: Exception) {
            TboxRepository.addLog("WARN", TAG, "ensureOnTop failed: ${e.message}")
            if (screensaverEnsureOnTopShouldHideAfterFailure(
                    removed = removed || !view.isAttachedToWindow,
                    added = view.isAttachedToWindow,
                )
            ) {
                hideInternal(restoreAmbient = true, hostGone = false)
            }
        }
    }

    fun hide() {
        showGate.cancelPending()
        // Fire-and-forget from Compose / UI / a11y detach; always hop to main.
        runOnMain { hideInternal(restoreAmbient = true, hostGone = false) }
    }

    /**
     * Clears controller state when the accessibility WindowManager token dies.
     * The system may already have removed the view; we must not leave
     * [isShown]=`true` / a stale [composeView] that makes [show] a permanent no-op.
     */
    fun onHostDisconnected() {
        showGate.cancelPending()
        runOnMain {
            hideInternal(restoreAmbient = true, hostGone = true)
            failClosedIfStillAttached("host disconnected")
        }
    }

    /**
     * Crash / UI failure: close the touch-capturing window if possible. If it stays
     * attached, make it not touchable instead of leaving a dead UI that eats taps.
     * Does not forget a still-attached window, and does not dispose composition
     * until the window is detached.
     */
    fun failClosedFromCrash(reason: String) {
        showGate.cancelPending()
        runOnMain {
            TboxRepository.addLog("ERROR", TAG, "fail-closed: $reason")
            hideInternal(restoreAmbient = true, hostGone = false)
            failClosedIfStillAttached(reason)
        }
    }

    suspend fun hideAwait() {
        showGate.cancelPending()
        withContext(Dispatchers.Main.immediate) {
            hideInternal(restoreAmbient = true, hostGone = false)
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

    /**
     * @return `true` when no screensaver window remains attached and controller state is cleared.
     */
    private fun hideInternal(restoreAmbient: Boolean, hostGone: Boolean): Boolean {
        val appContext = (windowRoot ?: composeView)?.context?.applicationContext
        val wasShown = shownState.value
        val view = windowRoot ?: composeView
        val compose = composeView
        val wm = windowManager ?: OverlayAccessibilityService.windowManager.value

        if (view != null) {
            val outcome = removeOwnedScreensaverWindow(view, wm)
            if (!screensaverHideMayDisposeAndClear(outcome) && !hostGone) {
                TboxRepository.addLog(
                    "ERROR",
                    TAG,
                    "hide failed: screensaver window still attached",
                )
                return false
            }
            if (!screensaverHideMayDisposeAndClear(outcome) && hostGone) {
                TboxRepository.addLog(
                    "WARN",
                    TAG,
                    "host gone: screensaver window still reports attached",
                )
                failClosedIfStillAttached("host gone")
            }
        }

        val leftoverAttached = removeLeftoverScreensaverWindows(wm)
        if (leftoverAttached && !hostGone) {
            TboxRepository.addLog(
                "ERROR",
                TAG,
                "hide failed: leftover screensaver window still attached",
            )
            // Owned window is gone, but a leftover still eats taps. Dispose the owned
            // composition if it was removed, keep shown=true so hide can retry leftovers.
            if (view != null && !view.isAttachedToWindow) {
                runCatching { compose?.disposeComposition() }
                forgetHostedView(view)
                lifecycleOwner?.setCurrentState(Lifecycle.State.DESTROYED)
                lifecycleOwner?.clear()
                composeView = null
                windowRoot = null
                windowManager = null
                lifecycleOwner = null
                activeSnapshot = null
            }
            return false
        }

        if (view != null) {
            if (view.isAttachedToWindow && hostGone) {
                failClosedIfStillAttached("host gone before dispose")
            }
            if (view.isAttachedToWindow) {
                return false
            }
            runCatching { compose?.disposeComposition() }
            forgetHostedView(view)
        }
        lifecycleOwner?.setCurrentState(Lifecycle.State.DESTROYED)
        lifecycleOwner?.clear()
        composeView = null
        windowRoot = null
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
        return !hasAttachedScreensaverLeftover()
    }

    private fun failClosedIfStillAttached(reason: String) {
        val wm = windowManager ?: OverlayAccessibilityService.windowManager.value
        val view = windowRoot ?: composeView
        if (view != null && view.isAttachedToWindow) {
            val result = failClosedTouchCapturingWindow(
                isAttached = { view.isAttachedToWindow },
                removeImmediate = {
                    val targetWm = wm
                        ?: throw IllegalStateException("screensaver WindowManager is null")
                    targetWm.removeViewImmediate(view)
                },
                makeUntouchable = { applyTouchCapturingFailClosedUntouchable(view, wm) },
            )
            TboxRepository.addLog("WARN", TAG, "fail-closed $reason: $result")
            if (result == TouchCapturingFailClosedResult.Closed) {
                hideInternal(restoreAmbient = true, hostGone = false)
            }
        }
        pruneHostedViews()
        hostedViews.mapNotNull { it.get() }.forEach { leftover ->
            if (leftover !== windowRoot && leftover !== composeView && leftover.isAttachedToWindow) {
                failClosedTouchCapturingWindow(
                    isAttached = { leftover.isAttachedToWindow },
                    removeImmediate = {
                        val targetWm = wm
                            ?: throw IllegalStateException("screensaver WindowManager is null")
                        targetWm.removeViewImmediate(leftover)
                    },
                    makeUntouchable = { applyTouchCapturingFailClosedUntouchable(leftover, wm) },
                )
            }
        }
        collectProcessScreensaverWindows().forEach { leftover ->
            if (leftover !== windowRoot && leftover !== composeView && leftover.isAttachedToWindow) {
                failClosedTouchCapturingWindow(
                    isAttached = { leftover.isAttachedToWindow },
                    removeImmediate = {
                        val targetWm = wm
                            ?: throw IllegalStateException("screensaver WindowManager is null")
                        targetWm.removeViewImmediate(leftover)
                    },
                    makeUntouchable = { applyTouchCapturingFailClosedUntouchable(leftover, wm) },
                )
            }
        }
    }

    private fun removeOwnedScreensaverWindow(
        view: View,
        wm: WindowManager?,
    ): ScreensaverOverlayRemoveResult {
        return removeScreensaverOverlayWindowImmediate(
            isAttached = { view.isInWindowManager() },
            removeImmediate = {
                val targetWm = wm ?: windowManager
                    ?: OverlayAccessibilityService.windowManager.value
                if (targetWm == null) {
                    throw IllegalStateException("screensaver WindowManager is null")
                }
                targetWm.removeViewImmediate(view)
            },
        )
    }

    private fun rememberHostedView(view: View) {
        pruneHostedViews()
        hostedViews.add(WeakReference(view))
    }

    private fun forgetHostedView(view: View) {
        hostedViews.removeAll { ref ->
            val hosted = ref.get()
            hosted == null || hosted === view
        }
    }

    private fun pruneHostedViews() {
        hostedViews.removeAll { it.get() == null }
    }

    /**
     * Best-effort sweep of leftover fullscreen screensaver windows that the controller
     * no longer holds in [composeView] (failed hide that already forgot state, or a
     * previous show that left a second window).
     *
     * @return `true` if any matching window is still attached after the sweep.
     */
    private fun removeLeftoverScreensaverWindows(wm: WindowManager?): Boolean {
        val targetWm = wm ?: windowManager
            ?: OverlayAccessibilityService.windowManager.value
        val candidates = LinkedHashSet<View>()
        pruneHostedViews()
        hostedViews.mapNotNullTo(candidates) { it.get() }
        collectProcessScreensaverWindows().forEach { candidates.add(it) }
        windowRoot?.let { candidates.remove(it) }
        composeView?.let { candidates.remove(it) }
        var stillAttached = false
        for (leftover in candidates) {
            val outcome = removeScreensaverOverlayWindowImmediate(
                isAttached = { leftover.isAttachedToWindow },
                removeImmediate = {
                    val removeWm = targetWm
                        ?: throw IllegalStateException("screensaver WindowManager is null")
                    removeWm.removeViewImmediate(leftover)
                },
            )
            if (screensaverHideMayDisposeAndClear(outcome)) {
                runCatching { disposeScreensaverComposition(leftover) }
                forgetHostedView(leftover)
            } else if (leftover.isAttachedToWindow) {
                stillAttached = true
            }
        }
        return stillAttached || hasAttachedScreensaverLeftover()
    }

    private fun hasAttachedScreensaverLeftover(): Boolean {
        pruneHostedViews()
        if (hostedViews.any { hosted ->
                val view = hosted.get()
                view?.isAttachedToWindow == true && view !== windowRoot && view !== composeView
            }
        ) {
            return true
        }
        return collectProcessScreensaverWindows().any { window ->
            window !== windowRoot && window !== composeView && window.isAttachedToWindow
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

    /** Decoded once per show, off the main thread; a missing image leaves the background color. */
    private suspend fun loadBgBitmap(appContext: Context, relPath: String?): ImageBitmap? {
        if (relPath.isNullOrBlank()) return null
        return runCatching {
            val lookup = SettingsManager(appContext).launcherAppIconLookup()
            ScreensaverBackgroundImageStorage.resolveFile(appContext.filesDir, relPath, lookup)
                ?.let { decodeFileToOwnedImageBitmap(it) }
        }.onFailure {
            TboxRepository.addLog("WARN", TAG, "background image failed: ${it.message}")
        }.getOrNull()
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

/**
 * The composition is bound to the window recomposer, which dies on detach, so it has to die
 * with it. [ScreensaverOverlayController.ensureOnTop] then gets a fresh one on re-attach.
 */
internal fun screensaverOverlayCompositionStrategy(): ViewCompositionStrategy =
    ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool

/**
 * Compose resolves ViewTreeLifecycleOwner from the window root upward.
 * The screensaver window root is [ScreensaverOverlayHost], so the same owner
 * already used on the child ComposeView must also sit on the host.
 */
internal fun bindScreensaverOverlayTreeOwners(
    view: View,
    owner: MyLifecycleOwner,
) {
    view.setViewTreeLifecycleOwner(owner)
    view.setViewTreeSavedStateRegistryOwner(owner)
    view.setViewTreeViewModelStoreOwner(owner)
}

internal enum class ScreensaverOverlayRemoveResult {
    NotAttached,
    Removed,
    StillAttached,
}

/**
 * Hide contract: retry [WindowManager.removeViewImmediate] and report whether the
 * window actually left the WindowManager. Callers must not dispose composition or
 * forget the controller while the result is [ScreensaverOverlayRemoveResult.StillAttached].
 */
internal fun removeScreensaverOverlayWindowImmediate(
    isAttached: () -> Boolean,
    removeImmediate: () -> Unit,
    maxAttempts: Int = 2,
): ScreensaverOverlayRemoveResult {
    if (!isAttached()) return ScreensaverOverlayRemoveResult.NotAttached
    repeat(maxAttempts.coerceAtLeast(1)) {
        runCatching { removeImmediate() }
        if (!isAttached()) return ScreensaverOverlayRemoveResult.Removed
    }
    return if (isAttached()) {
        ScreensaverOverlayRemoveResult.StillAttached
    } else {
        ScreensaverOverlayRemoveResult.Removed
    }
}

internal fun screensaverHideMayDisposeAndClear(
    outcome: ScreensaverOverlayRemoveResult,
): Boolean = outcome != ScreensaverOverlayRemoveResult.StillAttached

internal fun screensaverEnsureOnTopShouldHideAfterFailure(
    removed: Boolean,
    added: Boolean,
): Boolean = removed && !added

internal fun isScreensaverOverlayWindowTitle(title: CharSequence?): Boolean =
    title?.toString() == ScreensaverOverlayController.WINDOW_TITLE

internal fun isScreensaverOverlayLayoutParams(params: WindowManager.LayoutParams): Boolean =
    isScreensaverOverlayWindowTitle(params.title)

/**
 * Process-local screensaver windows, including leftovers the controller no longer owns.
 * Hidden [android.view.WindowManagerGlobal] lists; empty when reflection is blocked.
 */
@Suppress("UNCHECKED_CAST")
internal fun collectProcessScreensaverWindows(): List<View> {
    return try {
        val clazz = Class.forName("android.view.WindowManagerGlobal")
        val instance = clazz.getMethod("getInstance").invoke(null) ?: return emptyList()
        val viewsRaw = readWindowManagerGlobalField(clazz, instance, "mViews")
        val paramsRaw = readWindowManagerGlobalField(clazz, instance, "mParams")
        val views = windowManagerGlobalViewList(viewsRaw)
        val params = windowManagerGlobalParamsList(paramsRaw)
        views.zip(params).mapNotNull { (view, layoutParams) ->
            if (isScreensaverOverlayLayoutParams(layoutParams)) view else null
        }
    } catch (_: Throwable) {
        emptyList()
    }
}

private fun readWindowManagerGlobalField(
    clazz: Class<*>,
    instance: Any,
    name: String,
): Any? {
    val field = clazz.getDeclaredField(name)
    field.isAccessible = true
    return field.get(instance)
}

internal fun windowManagerGlobalViewList(raw: Any?): List<View> = when (raw) {
    is ArrayList<*> -> raw.filterIsInstance<View>()
    is Array<*> -> raw.filterIsInstance<View>()
    else -> emptyList()
}

internal fun windowManagerGlobalParamsList(raw: Any?): List<WindowManager.LayoutParams> = when (raw) {
    is ArrayList<*> -> raw.filterIsInstance<WindowManager.LayoutParams>()
    is Array<*> -> raw.filterIsInstance<WindowManager.LayoutParams>()
    else -> emptyList()
}

internal fun disposeScreensaverComposition(view: View) {
    when (view) {
        is ComposeView -> view.disposeComposition()
        is ViewGroup -> {
            for (i in 0 until view.childCount) {
                disposeScreensaverComposition(view.getChildAt(i))
            }
        }
    }
}

/**
 * Window root around the screensaver [ComposeView]. [ComposeView] is final, so
 * touch/draw fail-closed lives on this host.
 */
private class ScreensaverOverlayHost(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        return try {
            super.dispatchTouchEvent(ev)
        } catch (t: Throwable) {
            ScreensaverOverlayController.failClosedFromCrash("touch: ${t.message}")
            false
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        try {
            super.dispatchDraw(canvas)
        } catch (t: Throwable) {
            ScreensaverOverlayController.failClosedFromCrash("draw: ${t.message}")
        }
    }
}
