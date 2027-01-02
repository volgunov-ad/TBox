package vad.dashing.tbox

import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import vad.dashing.tbox.ui.FloatingScreenOverlayUI
import vad.dashing.tbox.ui.MyLifecycleOwner

/** Layer the floating screen windows are attached to. */
internal class FloatingScreenLayer(
    val windowManager: WindowManager,
    val windowType: Int,
    val flags: Int,
)

/** Geometry of one mounted window; [override] holds bounds while the user drags the frame. */
internal class FloatingScreenWindowState(
    initial: PanelPxBounds,
    val displayWidth: Int,
    val displayHeight: Int,
    private val onOverrideChanged: () -> Unit,
) {
    private val _bounds = MutableStateFlow(initial)
    val bounds: StateFlow<PanelPxBounds> = _bounds.asStateFlow()

    var override: PanelPxBounds? = null
        private set

    fun setOverride(bounds: PanelPxBounds?) {
        override = bounds
        onOverrideChanged()
    }

    internal fun publish(bounds: PanelPxBounds) {
        _bounds.value = bounds
    }
}

/** One window per visible floating screen. Every method runs on the main thread. */
internal class FloatingScreenOverlayHost(
    private val context: Context,
    private val settingsManager: SettingsManager,
    private val appDataManager: AppDataManager,
    private val scope: CoroutineScope,
    private val canDraw: () -> Boolean,
    private val layer: () -> FloatingScreenLayer?,
    private val displaySize: () -> Pair<Int, Int>,
    private val onWindowsAdded: () -> Unit,
    private val onRebootTbox: () -> Unit,
    private val onTripFinishAndStart: () -> Unit,
) {
    private class Window(
        val view: ComposeView,
        val params: WindowManager.LayoutParams,
        val windowManager: WindowManager,
        val owner: MyLifecycleOwner,
        val state: FloatingScreenWindowState,
    )

    private val windows = linkedMapOf<String, Window>()
    private var session: CoroutineScope? = null
    private var store: FloatingScreensStore? = null
    private var firstShowAllowedAtMs = Long.MAX_VALUE
    private var suspended = false

    fun start(allowedAtMs: Long) {
        stop()
        firstShowAllowedAtMs = allowedAtMs
        FloatingScreenController.attach(canDraw)
        FloatingScreenController.update { it.copy(suspended = suspended) }
        val session = CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext[Job]) + Dispatchers.Main.immediate)
        this.session = session
        session.launch {
            val store = FloatingScreensStore(
                settingsManager,
                session,
                settingsManager.floatingScreensFlow.first(),
                settingsManager.floatingScreensRuntimeFlow.first(),
            )
            this@FloatingScreenOverlayHost.store = store
            launch {
                store.screens.collect { screens ->
                    FloatingScreenController.update {
                        it.sync(screens, SystemClock.elapsedRealtime(), firstShowAllowedAtMs)
                    }
                    reconcile()
                }
            }
            launch {
                settingsManager.themeActivationInProgressFlow.collect { applying ->
                    FloatingScreenController.update { it.copy(themeApplying = applying) }
                }
            }
            launch {
                combine(FloatingScreenController.policy, FloatingScreenController.editorDeadlineMs) { policy, editor ->
                    listOfNotNull(policy.nextDueAtMs, editor.takeIf { it != 0L }).minOrNull()
                }.collectLatest { due ->
                    if (due == null) return@collectLatest
                    delay((due - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    val now = maxOf(SystemClock.elapsedRealtime(), due)
                    FloatingScreenController.tickEditor(now)
                    FloatingScreenController.update { it.showDue(now) }
                }
            }
            launch {
                delay((firstShowAllowedAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                reconcile()
                FloatingScreenController.policy.collect { reconcile() }
            }
        }
    }

    fun stop() {
        session?.cancel()
        session = null
        store = null
        firstShowAllowedAtMs = Long.MAX_VALUE
        closeAll()
        FloatingScreenController.detach()
    }

    fun setSuspended(value: Boolean) {
        suspended = value
        FloatingScreenController.update { it.copy(suspended = value) }
        if (value) closeAll() else reconcile()
    }

    /** Recreates the windows on the current layer. */
    fun remount() {
        if (windows.isEmpty()) return
        closeAll()
        reconcile()
    }

    fun closeAll() {
        windows.keys.toList().forEach(::close)
    }

    private fun reconcile() {
        val store = store ?: return
        if (SystemClock.elapsedRealtime() < firstShowAllowedAtMs) return
        val visible = FloatingScreenController.policy.value.visible
        windows.keys.filter { it !in visible }.forEach(::close)
        if (visible.isEmpty()) return
        val (displayW, displayH) = displaySize()
        var added = false
        visible.forEach { id ->
            val config = store.source(id).config.value
            val stored = FloatingScreenGeometry.resolve(config, displayW, displayH)
            val window = windows[id]
            if (window == null) {
                if (open(id, store, stored, displayW, displayH)) added = true
            } else {
                applyBounds(window, window.state.override ?: stored)
            }
        }
        if (added) onWindowsAdded()
    }

    private fun applyBounds(window: Window, bounds: PanelPxBounds) {
        window.state.publish(bounds)
        val p = window.params
        if (p.x == bounds.x && p.y == bounds.y && p.width == bounds.width && p.height == bounds.height) return
        p.x = bounds.x
        p.y = bounds.y
        p.width = bounds.width
        p.height = bounds.height
        try {
            window.windowManager.updateViewLayout(window.view, p)
        } catch (e: Exception) {
            Log.w(TAG, "updateViewLayout failed", e)
        }
    }

    private fun open(
        id: String,
        store: FloatingScreensStore,
        bounds: PanelPxBounds,
        displayW: Int,
        displayH: Int,
    ): Boolean {
        if (!canDraw()) {
            TboxRepository.addLog("WARN", TAG, "Cannot draw $id: no overlay permission")
            return false
        }
        val layer = layer() ?: return false
        val owner = MyLifecycleOwner().apply {
            setCurrentState(Lifecycle.State.CREATED)
            setCurrentState(Lifecycle.State.STARTED)
            setCurrentState(Lifecycle.State.RESUMED)
        }
        val params = WindowManager.LayoutParams(
            bounds.width,
            bounds.height,
            layer.windowType,
            layer.flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bounds.x
            y = bounds.y
            title = id
        }
        val state = FloatingScreenWindowState(bounds, displayW, displayH) { reconcile() }
        val view = ComposeView(context)
        try {
            view.setViewTreeLifecycleOwner(owner)
            view.setViewTreeSavedStateRegistryOwner(owner)
            view.setViewTreeViewModelStoreOwner(owner)
            view.setContent {
                FloatingScreenOverlayUI(
                    source = store.source(id),
                    settingsManager = settingsManager,
                    appDataManager = appDataManager,
                    onRebootTbox = onRebootTbox,
                    onTripFinishAndStart = onTripFinishAndStart,
                )
            }
            layer.windowManager.addView(view, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show $id", e)
            TboxRepository.addLog("ERROR", TAG, "Failed to show $id: ${e.message}")
            destroy(owner)
            return false
        }
        windows[id] = Window(view, params, layer.windowManager, owner, state)
        return true
    }

    private fun close(id: String) {
        val window = windows.remove(id) ?: return
        // Same order as the window-mode overlay.
        destroy(window.owner)
        runCatching { window.view.disposeComposition() }
            .onFailure { Log.w(TAG, "disposeComposition failed", it) }
        failClosedTouchCapturingWindow(
            isAttached = { window.view.isAttachedToWindow || window.view.parent != null },
            removeImmediate = { window.windowManager.removeViewImmediate(window.view) },
            makeUntouchable = { applyTouchCapturingFailClosedUntouchable(window.view, window.windowManager) },
        )
    }

    private fun destroy(owner: MyLifecycleOwner) {
        runCatching { owner.setCurrentState(Lifecycle.State.DESTROYED) }
        runCatching { owner.clear() }
    }

    private companion object {
        const val TAG = "FloatingScreens"
    }
}
