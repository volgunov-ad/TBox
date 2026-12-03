package vad.dashing.tbox

import android.accessibilityservice.AccessibilityService
import android.content.Context
import vad.dashing.tbox.automation.AutomationBuiltinActionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Dashboard tile: Android soft-nav Back (`GLOBAL_ACTION_BACK`). */
const val ANDROID_NAV_BACK_WIDGET_DATA_KEY = "androidNavBackWidget"

/** Dashboard tile: Android soft-nav Home (`GLOBAL_ACTION_HOME`). */
const val ANDROID_NAV_HOME_WIDGET_DATA_KEY = "androidNavHomeWidget"

private const val ANDROID_NAV_CONNECT_WAIT_MS = 3_000L
private const val ANDROID_NAV_TAG = "AndroidNav"

fun isAndroidNavWidgetDataKey(dataKey: String): Boolean =
    dataKey == ANDROID_NAV_BACK_WIDGET_DATA_KEY || dataKey == ANDROID_NAV_HOME_WIDGET_DATA_KEY

/**
 * Accessibility global-action id for a nav tile, or null when [dataKey] is not one.
 * Soft navigation only — not a CAN / hard-key code.
 */
fun globalActionForAndroidNavWidget(dataKey: String): Int? = when (dataKey) {
    ANDROID_NAV_BACK_WIDGET_DATA_KEY -> AccessibilityService.GLOBAL_ACTION_BACK
    ANDROID_NAV_HOME_WIDGET_DATA_KEY -> AccessibilityService.GLOBAL_ACTION_HOME
    else -> null
}

/**
 * True when [OverlayAccessibilityService] should be switched on.
 * Callers must not use a false result to disable the service: the settings
 * switch «Панели поверх штатных баров» is the only disable path, and removing
 * nav tiles must not clear a service the user left on for panels.
 */
fun overlayAccessibilityEnsureEnabled(
    navWidgetsPresent: Boolean,
    panelsAboveSystemBars: Boolean,
): Boolean = navWidgetsPresent || panelsAboveSystemBars

object AndroidNavWidgetPresence {
    fun isPresent(
        dashboardWidgets: List<FloatingDashboardWidgetConfig>,
        floatingPanels: List<FloatingDashboardConfig>,
        mainScreenPanels: List<MainScreenPanelConfig>,
    ): Boolean {
        if (dashboardWidgets.any { isAndroidNavWidgetDataKey(it.dataKey) }) return true
        if (floatingPanels.any { panel ->
                panel.widgetsConfig.any { isAndroidNavWidgetDataKey(it.dataKey) }
            }
        ) {
            return true
        }
        return mainScreenPanels.any { panel ->
            panel.widgetsConfig.any { isAndroidNavWidgetDataKey(it.dataKey) }
        }
    }
}

/**
 * Widget data key for a nav builtin, or null when [type] is not Home/Back.
 * Tiles and automations share [globalActionForAndroidNavWidget].
 */
fun androidNavWidgetDataKey(type: AutomationBuiltinActionType): String? =
    when (type) {
        AutomationBuiltinActionType.NAV_HOME -> ANDROID_NAV_HOME_WIDGET_DATA_KEY
        AutomationBuiltinActionType.NAV_BACK -> ANDROID_NAV_BACK_WIDGET_DATA_KEY
        else -> null
    }

/**
 * Tap handler for [ANDROID_NAV_BACK_WIDGET_DATA_KEY] / [ANDROID_NAV_HOME_WIDGET_DATA_KEY].
 * Enables [OverlayAccessibilityService] the same way floating panels do when it is not
 * connected yet, waits briefly, then performs the global action. Does not disable the service.
 */
object AndroidNavActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun perform(context: Context, dataKey: String) {
        scope.launch { performAwait(context, dataKey) }
    }

    /**
     * Same sequence as [perform], but returns whether the global action ran.
     * Automations and the External API await this; tiles fire [perform].
     */
    suspend fun performAwait(context: Context, dataKey: String): Boolean {
        val action = globalActionForAndroidNavWidget(dataKey) ?: return false
        val appContext = context.applicationContext
        if (!OverlayAccessibilityService.connected.value) {
            val enabled = withContext(Dispatchers.IO) {
                OverlayAccessibilityEnabler.apply(appContext, true)
            }
            if (!enabled) {
                TboxRepository.addLog("ERROR", ANDROID_NAV_TAG, "accessibility enable failed")
                return false
            }
            val connected = withTimeoutOrNull(ANDROID_NAV_CONNECT_WAIT_MS) {
                OverlayAccessibilityService.connected.first { it }
            }
            if (connected == null) {
                TboxRepository.addLog("ERROR", ANDROID_NAV_TAG, "accessibility not connected")
                return false
            }
        }
        val ok = OverlayAccessibilityService.performGlobalAction(action)
        if (!ok) {
            TboxRepository.addLog("ERROR", ANDROID_NAV_TAG, "global action $action failed")
        }
        return ok
    }
}
