package vad.dashing.tbox

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Dashboard tile: fullscreen screensaver overlay. */
const val SCREENSAVER_WIDGET_DATA_KEY = "screensaverWidget"

const val SCREENSAVER_BG_COLOR_DEFAULT = 0xFF000000.toInt()
const val SCREENSAVER_CLOCK_COLOR_DEFAULT = 0xFFFFFFFF.toInt()
const val SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT = 1.0f

enum class ScreensaverClockMode(val storageKey: String) {
    NONE("none"),
    DIGITAL("digital"),
    ANALOG("analog"),
    ;

    companion object {
        val DEFAULT = DIGITAL

        fun fromStorageKey(raw: String?): ScreensaverClockMode {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageKey == key } ?: DEFAULT
        }
    }
}

enum class ScreensaverDismissMode(val storageKey: String) {
    SINGLE("single"),
    DOUBLE("double"),
    ;

    companion object {
        val DEFAULT = SINGLE

        /** Removed dismiss gesture; saved tiles with this key become [SINGLE]. */
        const val LEGACY_LONG_PRESS_STORAGE_KEY = "long_press"

        fun fromStorageKey(raw: String?): ScreensaverDismissMode {
            val key = raw?.trim()?.lowercase().orEmpty()
            if (key == LEGACY_LONG_PRESS_STORAGE_KEY) return SINGLE
            return entries.firstOrNull { it.storageKey == key } ?: DEFAULT
        }
    }
}

fun isScreensaverWidgetDataKey(dataKey: String): Boolean =
    dataKey == SCREENSAVER_WIDGET_DATA_KEY

fun normalizeScreensaverClockMode(raw: String?): ScreensaverClockMode =
    ScreensaverClockMode.fromStorageKey(raw)

fun normalizeScreensaverDismissMode(raw: String?): ScreensaverDismissMode =
    ScreensaverDismissMode.fromStorageKey(raw)

fun normalizeScreensaverClockSizeScale(raw: Float): Float =
    normalizeWidgetScale(raw)

fun normalizeScreensaverBgColor(raw: Int): Int = raw

fun normalizeScreensaverClockColor(raw: Int): Int = raw

/** Display fields snapshotted at show (L17) — later tile edits do not affect the open session. */
data class ScreensaverDisplaySnapshot(
    val bgColor: Int = SCREENSAVER_BG_COLOR_DEFAULT,
    val bgImageRelPath: String? = null,
    val clockMode: ScreensaverClockMode = ScreensaverClockMode.DEFAULT,
    val clockColor: Int = SCREENSAVER_CLOCK_COLOR_DEFAULT,
    val clockSizeScale: Float = SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT,
    val dismissMode: ScreensaverDismissMode = ScreensaverDismissMode.DEFAULT,
)

fun screensaverDisplaySnapshotOf(config: FloatingDashboardWidgetConfig): ScreensaverDisplaySnapshot {
    val imagePath = config.screensaverBgImageRelPath
        ?.takeIf { ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(it) }
    return ScreensaverDisplaySnapshot(
        bgColor = config.screensaverBgColor,
        bgImageRelPath = imagePath,
        clockMode = config.screensaverClockMode,
        clockColor = config.screensaverClockColor,
        clockSizeScale = normalizeScreensaverClockSizeScale(config.screensaverClockSizeScale),
        dismissMode = normalizeScreensaverDismissMode(config.screensaverDismissMode.storageKey),
    )
}

fun screensaverDisplaySnapshotDefaults(): ScreensaverDisplaySnapshot = ScreensaverDisplaySnapshot()

/**
 * Prefer a customized screensaver tile (non-default display fields) across dashboard →
 * floating → main-screen panels; else the first screensaver tile; else defaults.
 * Used by automations / External API when no specific tile config is provided.
 */
fun resolveScreensaverDisplaySnapshot(
    dashboardWidgets: List<FloatingDashboardWidgetConfig>,
    floatingPanels: List<FloatingDashboardConfig>,
    mainScreenPanels: List<MainScreenPanelConfig>,
): ScreensaverDisplaySnapshot {
    val candidates = buildList {
        dashboardWidgets.filter { isScreensaverWidgetDataKey(it.dataKey) }.forEach(::add)
        floatingPanels.forEach { panel ->
            panel.widgetsConfig.filter { isScreensaverWidgetDataKey(it.dataKey) }.forEach(::add)
        }
        mainScreenPanels.forEach { panel ->
            panel.widgetsConfig.filter { isScreensaverWidgetDataKey(it.dataKey) }.forEach(::add)
        }
    }
    if (candidates.isEmpty()) return screensaverDisplaySnapshotDefaults()
    val defaults = screensaverDisplaySnapshotDefaults()
    val customized = candidates.firstOrNull { screensaverDisplaySnapshotOf(it) != defaults }
    return screensaverDisplaySnapshotOf(customized ?: candidates.first())
}

/**
 * Show / hide entry points for the screensaver tile, buttonBinding, automations, and External API.
 * Show is a no-op while the overlay is already up (L9). Hide is always safe.
 */
object ScreensaverActions {
    private const val TAG = "Screensaver"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun show(context: Context, snapshot: ScreensaverDisplaySnapshot) {
        scope.launch { showAwait(context, snapshot) }
    }

    fun hide() {
        scope.launch { hideAwait() }
    }

    suspend fun showAwait(context: Context, snapshot: ScreensaverDisplaySnapshot): Boolean =
        when (showAwaitResult(context, snapshot)) {
            ScreensaverShowResult.Shown,
            ScreensaverShowResult.AlreadyShown,
            ScreensaverShowResult.Cancelled,
            -> true
            ScreensaverShowResult.AccessibilityUnavailable,
            ScreensaverShowResult.Failed,
            -> false
        }

    suspend fun showAwaitResult(
        context: Context,
        snapshot: ScreensaverDisplaySnapshot,
    ): ScreensaverShowResult {
        val appContext = context.applicationContext
        val result = ScreensaverOverlayController.show(appContext, snapshot)
        when (result) {
            ScreensaverShowResult.Shown,
            ScreensaverShowResult.AlreadyShown,
            ScreensaverShowResult.Cancelled,
            -> Unit
            ScreensaverShowResult.AccessibilityUnavailable -> {
                toast(appContext, R.string.screensaver_a11y_unavailable)
                TboxRepository.addLog("ERROR", TAG, "accessibility not connected")
            }
            ScreensaverShowResult.Failed -> {
                toast(appContext, R.string.screensaver_show_failed)
                TboxRepository.addLog("ERROR", TAG, "show failed")
            }
        }
        return result
    }

    suspend fun hideAwait(): Boolean {
        ScreensaverOverlayController.hideAwait()
        return true
    }

    private fun toast(context: Context, resId: Int) {
        mainHandler.post {
            Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
        }
    }
}
