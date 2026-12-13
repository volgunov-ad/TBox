package vad.dashing.winpatch.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import vad.dashing.winpatch.MainActivity
import vad.dashing.winpatch.WinPatchCodec
import vad.dashing.winpatch.WinPatchCodec.Layout
import vad.dashing.winpatch.device.RootShell

/**
 * Foreground service that displays a draggable floating toggle button over Android Auto
 * to switch between fullscreen-between-bars (1920x864) and launcher window (1327x865).
 */
class FloatingToggleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val shellMutex = Mutex()
    private var rootShell: RootShell? = null
    private var pollJob: Job? = null
    private var toggleJob: Job? = null
    private var hostJob: Job? = null

    @Volatile
    private var grantsWanted: Boolean = true

    private lateinit var windowManager: WindowManager
    private var overlayView: FloatingToggleButtonView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    @Volatile
    private var currentLayout: Layout = Layout.Bars

    @Volatile
    private var switching: Boolean = false

    @Volatile
    private var temporaryOverrideActive: Boolean = false

    @Volatile
    private var lastToggleElapsedMs: Long = 0L

    private val keysDir: File get() = File(filesDir, "adb")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        grantsWanted = true
        currentLayout = OverlayPrefs.defaultLayout(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startInForeground()
        _isRunning.value = true
        activeInstance = this
        startOverlayHost()
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(EXTRA_RESET_DEFAULT_LAYOUT, false) == true) {
            val defaultLayout = OverlayPrefs.defaultLayout(this)
            temporaryOverrideActive = false
            scope.launch {
                runCatching {
                    shellMutex.withLock {
                        val shell = ensureShell()
                        shell.rootText(WinPatchCodec.setLayoutCommand(defaultLayout))
                    }
                    currentLayout = defaultLayout
                    withContext(Dispatchers.Main) {
                        overlayView?.setMode(defaultLayout)
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        grantsWanted = false
        if (activeInstance === this) {
            activeInstance = null
        }
        _isRunning.value = false
        hostJob?.cancel()
        pollJob?.cancel()
        toggleJob?.cancel()
        detachOverlay()
        val dropGrants = !OverlayPrefs.isEnabled(this)
        val pkg = packageName
        val keys = keysDir
        scope.cancel()
        if (dropGrants) {
            Thread {
                runCatching {
                    RootShell.open(keys, "winpatch-overlay-grant@${Build.MODEL}").use { shell ->
                        WinPatchGrants.applyDisable(shell, pkg)
                    }
                }
            }.start()
        }
        val shellToClose = rootShell
        rootShell = null
        if (shellToClose != null) {
            Thread { runCatching { shellToClose.close() } }.start()
        }
        super.onDestroy()
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Плавающая кнопка Android Auto",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AA/CarPlay окна ГУ")
            .setContentText("Кнопка переключения режима Android Auto активна")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startOverlayHost() {
        hostJob?.cancel()
        hostJob = scope.launch {
            if (grantsWanted && OverlayPrefs.isEnabled(this@FloatingToggleService)) {
                runCatching {
                    shellMutex.withLock {
                        WinPatchGrants.applyEnable(
                            shell = ensureShell(),
                            packageName = packageName,
                            stillWanted = { grantsWanted && OverlayPrefs.isEnabled(this@FloatingToggleService) },
                        )
                    }
                }
            }
            if (!isActive || !grantsWanted) return@launch
            val connected = withTimeoutOrNull(HOST_WAIT_MS) {
                WinPatchAccessibilityService.windowManager.first { it != null }
            }
            withContext(Dispatchers.Main) {
                val a11y = connected ?: WinPatchAccessibilityService.windowManager.value
                if (a11y != null) {
                    windowManager = a11y
                    if (overlayView == null) attachOverlay()
                } else if (overlayView == null && Settings.canDrawOverlays(this@FloatingToggleService)) {
                    attachOverlay()
                }
            }
            WinPatchAccessibilityService.windowManager.collect { a11y ->
                if (a11y == null) return@collect
                withContext(Dispatchers.Main) { moveToAccessibility(a11y) }
            }
        }
    }

    private fun moveToAccessibility(a11yWm: WindowManager) {
        if (!grantsWanted) return
        if (windowManager === a11yWm &&
            layoutParams?.type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        ) {
            return
        }
        val view = overlayView
        if (view == null) {
            windowManager = a11yWm
            attachOverlay()
            return
        }
        val params = layoutParams ?: return
        runCatching { windowManager.removeView(view) }
        windowManager = a11yWm
        params.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        params.token = null
        runCatching { windowManager.addView(view, params) }
    }

    private fun attachOverlay() {
        if (overlayView != null) return
        val density = resources.displayMetrics.density
        val sizePx = (BUTTON_SIZE_DP * density).toInt()
        val (screenW, screenH) = screenSize()

        val saved = OverlayPrefs.savedPosition(this)
        val initialX = saved?.first?.coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
            ?: (screenW - sizePx - (24 * density).toInt()).coerceAtLeast(0)
        val initialY = saved?.second?.coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
            ?: (116 * density).toInt().coerceAtMost((screenH - sizePx).coerceAtLeast(0))

        val aboveBars = windowManager === WinPatchAccessibilityService.windowManager.value
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            if (aboveBars) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val view = FloatingToggleButtonView(this).apply {
            visibility = View.GONE
            setMode(currentLayout)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { v, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    view.setPressedState(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val (w, h) = screenSize()
                        lp.x = (startX + dx).coerceIn(0, (w - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(0, (h - lp.height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(v, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.setPressedState(false)
                    if (dragging) {
                        OverlayPrefs.savePosition(this, lp.x, lp.y)
                    } else {
                        v.performClick()
                        onToggleClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.setPressedState(false)
                    true
                }
                else -> false
            }
        }

        layoutParams = params
        overlayView = view
        windowManager.addView(view, params)
    }

    private fun detachOverlay() {
        val view = overlayView ?: return
        overlayView = null
        layoutParams = null
        runCatching { windowManager.removeView(view) }
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var initializedDefault = false
            var missingAaPolls = 0
            while (isActive) {
                if (switching) {
                    delay(POLL_INTERVAL_MS)
                    continue
                }
                val defaultLayout = OverlayPrefs.defaultLayout(this@FloatingToggleService)
                val probe = runCatching {
                    shellMutex.withLock {
                        val shell = ensureShell()
                        val out = shell.rootText(WinPatchCodec.aaVisibilityProbeCommand())
                        val parsed = WinPatchCodec.parseAaProbe(out, packageName)
                        if (!initializedDefault && parsed.layoutUnset) {
                            shell.rootText(WinPatchCodec.setLayoutCommand(defaultLayout))
                            initializedDefault = true
                            parsed.copy(layout = defaultLayout, layoutUnset = false)
                        } else {
                            initializedDefault = true
                            if (parsed.aaWindowPresent) {
                                missingAaPolls = 0
                                parsed
                            } else if (temporaryOverrideActive &&
                                parsed.layout != defaultLayout &&
                                SystemClock.elapsedRealtime() - lastToggleElapsedMs >= RESET_GRACE_MS
                            ) {
                                missingAaPolls++
                                if (missingAaPolls >= MISSING_AA_POLLS_TO_RESET) {
                                    shell.rootText(WinPatchCodec.setLayoutCommand(defaultLayout))
                                    temporaryOverrideActive = false
                                    missingAaPolls = 0
                                    parsed.copy(layout = defaultLayout, layoutUnset = false)
                                } else {
                                    parsed
                                }
                            } else {
                                if (parsed.layout == defaultLayout) {
                                    temporaryOverrideActive = false
                                }
                                missingAaPolls = 0
                                parsed
                            }
                        }
                    }
                }.onFailure {
                    shellMutex.withLock { closeShellLocked() }
                }.getOrNull()

                if (probe != null && !switching) {
                    currentLayout = probe.layout
                    withContext(Dispatchers.Main) {
                        val view = overlayView ?: return@withContext
                        view.setMode(probe.layout)
                        val targetVisibility = if (probe.aaVisible) View.VISIBLE else View.GONE
                        if (view.visibility != targetVisibility) {
                            view.visibility = targetVisibility
                        }
                    }
                    delay(POLL_INTERVAL_MS)
                } else {
                    delay(RETRY_INTERVAL_MS)
                }
            }
        }
    }

    private fun onToggleClick() {
        if (switching || toggleJob?.isActive == true) return
        val nextLayout = if (currentLayout == Layout.Bars) Layout.Window else Layout.Bars
        val defaultLayout = OverlayPrefs.defaultLayout(this)
        toggleJob = scope.launch {
            switching = true
            lastToggleElapsedMs = SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) {
                overlayView?.setBusy(true)
            }
            try {
                val script = WinPatchCodec.aaLayoutToggleScript(nextLayout)
                val output = shellMutex.withLock {
                    val shell = ensureShell()
                    shell.rootText("mkdir -p ${WinPatchCodec.WORK_DIR} && chmod 700 ${WinPatchCodec.WORK_DIR}")
                    shell.writeFile(WinPatchCodec.LAYOUT_SCRIPT, script.toByteArray(Charsets.UTF_8))
                    val result = shell.root("sh ${WinPatchCodec.LAYOUT_SCRIPT}")
                    "${result.stdout}\n${result.stderr}"
                }
                if (WinPatchCodec.LAYOUT_MARKER in output) {
                    currentLayout = WinPatchCodec.parseLayout(output)
                    temporaryOverrideActive = currentLayout != defaultLayout
                    lastToggleElapsedMs = SystemClock.elapsedRealtime()
                }
                delay(POST_TOGGLE_SETTLE_MS)
            } catch (_: Exception) {
                shellMutex.withLock { closeShellLocked() }
            } finally {
                switching = false
                withContext(Dispatchers.Main) {
                    overlayView?.apply {
                        setMode(currentLayout)
                        setBusy(false)
                    }
                }
            }
        }
    }

    private fun ensureShell(): RootShell {
        rootShell?.let { return it }
        val opened = RootShell.open(keysDir, "winpatch-overlay@${Build.MODEL}")
        rootShell = opened
        return opened
    }

    private fun closeShellLocked() {
        runCatching { rootShell?.close() }
        rootShell = null
    }

    companion object {
        private const val CHANNEL_ID = "winpatch_floating_toggle"
        private const val NOTIFICATION_ID = 1042
        private const val BUTTON_SIZE_DP = 56
        private const val POLL_INTERVAL_MS = 700L
        private const val RETRY_INTERVAL_MS = 2_500L
        private const val POST_TOGGLE_SETTLE_MS = 900L
        private const val RESET_GRACE_MS = 5_000L
        private const val MISSING_AA_POLLS_TO_RESET = 4
        private const val HOST_WAIT_MS = 4_000L

        const val EXTRA_RESET_DEFAULT_LAYOUT = "reset_default_layout"

        @Volatile
        private var activeInstance: FloatingToggleService? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, resetDefaultLayout: Boolean = false) {
            val intent = Intent(context, FloatingToggleService::class.java).apply {
                putExtra(EXTRA_RESET_DEFAULT_LAYOUT, resetDefaultLayout)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingToggleService::class.java))
        }

        fun onDefaultLayoutChanged(layout: Layout) {
            activeInstance?.let { service ->
                service.temporaryOverrideActive = false
                service.currentLayout = layout
            }
        }
    }
}

/**
 * Compact translucent circular button with custom-drawn expand/collapse icon and spinner state.
 */
private class FloatingToggleButtonView(context: Context) : View(context) {
    private var mode: Layout = Layout.Bars
    private var busy: Boolean = false
    private var pressedVisual: Boolean = false
    private var spinAngle: Float = 0f

    private val density = resources.displayMetrics.density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.argb(120, 255, 255, 255)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val spinnerRect = RectF()

    init {
        contentDescription = "Свернуть Android Auto в окно лаунчера"
    }

    fun setMode(layout: Layout) {
        if (mode == layout) return
        mode = layout
        contentDescription = if (layout == Layout.Bars) {
            "Свернуть Android Auto в окно лаунчера"
        } else {
            "Развернуть Android Auto почти на весь экран"
        }
        invalidate()
    }

    fun setBusy(isBusy: Boolean) {
        if (busy == isBusy) return
        busy = isBusy
        invalidate()
    }

    fun setPressedState(isPressed: Boolean) {
        if (pressedVisual == isPressed) return
        pressedVisual = isPressed
        invalidate()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 2f * density

        bgPaint.color = when {
            pressedVisual -> Color.argb(230, 0, 102, 204)
            busy -> Color.argb(215, 30, 36, 43)
            else -> Color.argb(195, 24, 29, 36)
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)
        canvas.drawCircle(cx, cy, radius, borderPaint)

        if (busy) {
            val r = radius * 0.48f
            spinnerRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(spinnerRect, spinAngle, 260f, false, iconPaint)
            spinAngle = (spinAngle + 10f) % 360f
            postInvalidateOnAnimation()
            return
        }

        val s = radius * 0.46f
        val arm = s * 0.62f

        if (mode == Layout.Bars) {
            // Currently fullscreen-between-bars -> draw collapse-to-window (inward arrows)
            val inset = s * 0.18f
            // Top-right inward corner
            canvas.drawLine(cx + s, cy - s, cx + inset, cy - inset, iconPaint)
            canvas.drawLine(cx + inset, cy - inset, cx + inset + arm, cy - inset, iconPaint)
            canvas.drawLine(cx + inset, cy - inset, cx + inset, cy - inset - arm, iconPaint)
            // Bottom-left inward corner
            canvas.drawLine(cx - s, cy + s, cx - inset, cy + inset, iconPaint)
            canvas.drawLine(cx - inset, cy + inset, cx - inset - arm, cy + inset, iconPaint)
            canvas.drawLine(cx - inset, cy + inset, cx - inset, cy + inset + arm, iconPaint)
        } else {
            // Currently launcher window -> draw expand-to-fullscreen (outward corner arrows)
            // Top-right outward corner
            canvas.drawLine(cx + s * 0.2f, cy - s * 0.2f, cx + s, cy - s, iconPaint)
            canvas.drawLine(cx + s - arm, cy - s, cx + s, cy - s, iconPaint)
            canvas.drawLine(cx + s, cy - s, cx + s, cy - s + arm, iconPaint)
            // Bottom-left outward corner
            canvas.drawLine(cx - s * 0.2f, cy + s * 0.2f, cx - s, cy + s, iconPaint)
            canvas.drawLine(cx - s, cy + s - arm, cx - s, cy + s, iconPaint)
            canvas.drawLine(cx - s, cy + s, cx - s + arm, cy + s, iconPaint)
        }
    }
}
