package vad.dashing.tbox

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import vad.dashing.tbox.freeform.WindowModeUiGuard

enum class FloatingScreenCommandResult { OK, UNKNOWN_SCREEN, NO_PERMISSION, SERVICE_STOPPED }

/**
 * Time during which floating screens stay hidden for the tile editor on the main screen.
 * Ends when the editor closes, MainActivity leaves, or the editor never appears.
 */
data class FloatingScreenEditorSession(
    val phase: Phase = Phase.IDLE,
    val deadlineMs: Long = 0L,
) {
    enum class Phase { IDLE, LAUNCHING, OPEN, LEAVING, AWAITING_RESULT, PICKER }

    val active: Boolean get() = phase != Phase.IDLE

    fun launch(nowMs: Long) = FloatingScreenEditorSession(Phase.LAUNCHING, nowMs + LAUNCH_TIMEOUT_MS)

    fun editorShown(): FloatingScreenEditorSession =
        if (active && phase != Phase.PICKER) FloatingScreenEditorSession(Phase.OPEN) else this

    /** A short grace covers MainActivity being recreated on another display. */
    fun left(nowMs: Long): FloatingScreenEditorSession =
        if (phase == Phase.OPEN) FloatingScreenEditorSession(Phase.LEAVING, nowMs + LEAVE_GRACE_MS) else this

    /** The editor opened a file picker and stays open behind it. */
    fun resultRequested(nowMs: Long): FloatingScreenEditorSession =
        if (phase == Phase.OPEN) {
            FloatingScreenEditorSession(Phase.AWAITING_RESULT, nowMs + PICKER_TIMEOUT_MS)
        } else {
            this
        }

    fun resultReturned(): FloatingScreenEditorSession =
        if (phase == Phase.AWAITING_RESULT) FloatingScreenEditorSession(Phase.OPEN) else this

    /** The editor closed itself to hand over to the widget picker. */
    fun pickerStarted(nowMs: Long): FloatingScreenEditorSession =
        if (active) FloatingScreenEditorSession(Phase.PICKER, nowMs + PICKER_TIMEOUT_MS) else this

    fun pickerFinished(): FloatingScreenEditorSession =
        if (phase == Phase.PICKER) FloatingScreenEditorSession() else this

    fun closed(): FloatingScreenEditorSession =
        if (phase == Phase.PICKER) this else FloatingScreenEditorSession()

    fun tick(nowMs: Long): FloatingScreenEditorSession =
        if (deadlineMs != 0L && nowMs >= deadlineMs) FloatingScreenEditorSession() else this

    companion object {
        const val LAUNCH_TIMEOUT_MS = 10_000L
        const val LEAVE_GRACE_MS = 1_500L
        const val PICKER_TIMEOUT_MS = 5 * 60_000L
    }
}

/** Process-wide runtime visibility of floating screens; the service owns the windows. */
object FloatingScreenController {
    private val _policy = MutableStateFlow(FloatingScreenVisibilityPolicy())
    val policy: StateFlow<FloatingScreenVisibilityPolicy> = _policy.asStateFlow()

    private val _lastTouched = MutableStateFlow<String?>(null)

    /** Only this screen keeps neighboring wallpapers decoded. */
    val lastTouched: StateFlow<String?> = _lastTouched.asStateFlow()

    @Volatile
    private var canDraw: (() -> Boolean)? = null
    private var editor = FloatingScreenEditorSession()

    val isRunning: Boolean get() = canDraw != null

    @Synchronized
    internal fun attach(canDraw: () -> Boolean) {
        this.canDraw = canDraw
        editor = FloatingScreenEditorSession()
        _editorDeadlineMs.value = 0L
        _policy.value = FloatingScreenVisibilityPolicy()
        _frameEditRequests.value = emptyMap()
    }

    @Synchronized
    internal fun detach() {
        canDraw = null
        editor = FloatingScreenEditorSession()
        _editorDeadlineMs.value = 0L
        _policy.value = FloatingScreenVisibilityPolicy()
        _lastTouched.value = null
        _frameEditRequests.value = emptyMap()
    }

    internal fun update(transform: (FloatingScreenVisibilityPolicy) -> FloatingScreenVisibilityPolicy) {
        _policy.update(transform)
    }

    fun apply(id: String, op: FloatingScreenOp): FloatingScreenCommandResult {
        if (!FloatingScreens.isKnownId(id)) return FloatingScreenCommandResult.UNKNOWN_SCREEN
        val draw = canDraw ?: return FloatingScreenCommandResult.SERVICE_STOPPED
        val showing = op == FloatingScreenOp.SHOW ||
            (op == FloatingScreenOp.TOGGLE && !_policy.value.isRequested(id))
        if (showing && !draw()) return FloatingScreenCommandResult.NO_PERMISSION
        _policy.update { it.apply(id, op) }
        return FloatingScreenCommandResult.OK
    }

    fun hideAll() = update { it.hideAll() }

    private val _frameEditRequests = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Screens asked from settings to start frame edit, with a counter so a repeat is seen. */
    val frameEditRequests: StateFlow<Map<String, Long>> = _frameEditRequests.asStateFlow()

    private var frameEditRequestSeq = 0L

    /** «Изменить на экране»: works whatever the hold switches say. False if the screen is not shown. */
    @Synchronized
    fun requestFrameEdit(id: String): Boolean {
        if (canDraw == null || id !in _policy.value.visible) return false
        frameEditRequestSeq += 1
        _frameEditRequests.update { it + (id to frameEditRequestSeq) }
        return true
    }

    fun consumeFrameEditRequest(id: String) {
        _frameEditRequests.update { it - id }
    }

    fun markTouched(id: String) {
        _lastTouched.value = id
    }

    private val _editorDeadlineMs = MutableStateFlow(0L)
    internal val editorDeadlineMs: StateFlow<Long> = _editorDeadlineMs.asStateFlow()

    @Synchronized
    private fun editSession(transform: (FloatingScreenEditorSession) -> FloatingScreenEditorSession) {
        val next = transform(editor)
        val ended = editor.active && !next.active
        editor = next
        _editorDeadlineMs.value = next.deadlineMs
        if (ended && FloatingDashboardTileEditRequestBus.pending.value?.floatingScreenId != null) {
            FloatingDashboardTileEditRequestBus.clear()
        }
        _policy.update { it.copy(editorOpen = next.active) }
    }

    /**
     * Opens the tile editor of a floating screen on the main screen. [launch] must post the
     * request before starting MainActivity.
     */
    internal fun openEditor(
        blocked: () -> Boolean,
        launch: () -> Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): Boolean {
        if (blocked()) return false
        editSession { FloatingScreenEditorSession().launch(nowMs) }
        if (launch()) return true
        editSession { it.closed() }
        return false
    }

    fun openEditor(context: Context, screenId: String, panelId: String, widgetIndex: Int): Boolean =
        openEditor(
            blocked = { WindowModeUiGuard.blockEditingIfActive(context) },
            launch = {
                MainActivityIntentHelper.openForFloatingDashboardTileEdit(context, panelId, widgetIndex, screenId)
            },
        )

    fun onEditorShown() = editSession { it.editorShown() }

    fun onEditorClosed() = editSession { it.closed() }

    fun onEditorLeft(nowMs: Long = SystemClock.elapsedRealtime()) = editSession { it.left(nowMs) }

    fun onResultRequested(nowMs: Long = SystemClock.elapsedRealtime()) = editSession { it.resultRequested(nowMs) }

    fun onResultReturned() = editSession { it.resultReturned() }

    fun onPickerStarted(nowMs: Long = SystemClock.elapsedRealtime()) = editSession { it.pickerStarted(nowMs) }

    fun onPickerFinished() = editSession { it.pickerFinished() }

    internal fun tickEditor(nowMs: Long) = editSession { it.tick(nowMs) }
}
