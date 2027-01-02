package vad.dashing.tbox

import android.app.Activity
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import vad.dashing.tbox.dcl.DclAppLaunchHelper
import vad.dashing.tbox.dcl.DclLauncherApiRepository
import vad.dashing.tbox.dcl.DclLauncherEnvironmentSetting
import vad.dashing.tbox.freeform.WindowModeUiGuard
import vad.dashing.tbox.mbcan.UniversalCanRepository

enum class TileEditOwner { FLOATING_PANEL, FLOATING_SCREEN }

/** Tile to edit on the main screen; [floatingScreenId] is set for panels of a floating screen. */
data class TileEditRequest(
    val panelId: String,
    val widgetIndex: Int,
    val floatingScreenId: String? = null,
) {
    val owner: TileEditOwner
        get() = if (floatingScreenId == null) TileEditOwner.FLOATING_PANEL else TileEditOwner.FLOATING_SCREEN
}

/**
 * Delivers a «edit floating dashboard tile» request from [MainActivity] into Compose (main screen).
 */
object FloatingDashboardTileEditRequestBus {
    private val _pending = MutableStateFlow<TileEditRequest?>(null)
    val pending: StateFlow<TileEditRequest?> = _pending.asStateFlow()

    fun post(panelId: String, widgetIndex: Int, floatingScreenId: String? = null) {
        _pending.value = TileEditRequest(panelId, widgetIndex, floatingScreenId)
    }

    fun clear() {
        _pending.value = null
    }
}

/** Delivers an external «open .tboxtheme file» request from [MainActivity] into Compose. */
object ThemeOpenRequestBus {
    private val _pending = MutableStateFlow<ThemeOpenRequest?>(null)
    val pending: StateFlow<ThemeOpenRequest?> = _pending.asStateFlow()

    fun post(request: ThemeOpenRequest) {
        _pending.value = request
    }

    fun clear() {
        _pending.value = null
    }
}

/**
 * Programmatic open of [MainActivity] (widgets, boot/autostart, broadcasts).
 *
 * This is the **only** place that applies Main DCL mode.
 * [MainActivity] itself never calls DCL `launchApp` on its own package (dock/launcher owns
 * that layout). A10 Adayo ActivityView for *external* starts is a separate path in
 * [MainActivity] and does not run while DCL environment is on.
 *
 * Fallback intents use [Intent.FLAG_ACTIVITY_CLEAR_TOP], [Intent.FLAG_ACTIVITY_SINGLE_TOP],
 * and [Intent.FLAG_ACTIVITY_REORDER_TO_FRONT]; [Intent.FLAG_ACTIVITY_NEW_TASK] only when
 * [context] is not an [Activity].
 */
object MainActivityIntentHelper {

    const val EXTRA_FLOATING_DASHBOARD_PANEL_ID = "extra_floating_dashboard_panel_id"
    const val EXTRA_FLOATING_DASHBOARD_WIDGET_INDEX = "extra_floating_dashboard_widget_index"
    const val EXTRA_FLOATING_SCREEN_ID = "extra_floating_screen_id"

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun applyBringToFrontFlags(intent: Intent, context: Context) {
        intent.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createBringToFrontIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).also { applyBringToFrontFlags(it, context) }

    /**
     * Intent for home-screen widgets / [android.app.PendingIntent]: trampoline that applies
     * stock-window vs fullscreen at click time.
     */
    fun createBringToFrontRouterIntent(context: Context): Intent =
        Intent(context, MainActivityLaunchRouterActivity::class.java).also {
            applyBringToFrontFlags(it, context)
        }

    /**
     * Finish a running [MainActivity] when entering freeform window mode (overlay hosts MainScreen).
     * No-op if MainActivity is not alive.
     */
    const val ACTION_FINISH_FOR_WINDOW_MODE = "vad.dashing.tbox.FINISH_MAIN_FOR_WINDOW_MODE"

    fun requestFinishForWindowMode(context: Context) {
        try {
            context.sendBroadcast(
                Intent(ACTION_FINISH_FOR_WINDOW_MODE).setPackage(context.packageName),
            )
        } catch (_: Exception) {
        }
    }

    /**
     * Opens [MainActivity] on the home main screen to edit one tile of a floating overlay panel.
     */
    fun createFloatingDashboardTileEditIntent(
        context: Context,
        panelId: String,
        widgetIndex: Int,
        floatingScreenId: String? = null,
    ): Intent =
        createBringToFrontIntent(context).apply {
            if (floatingScreenId != null) putExtra(EXTRA_FLOATING_SCREEN_ID, floatingScreenId)
            putExtra(EXTRA_FLOATING_DASHBOARD_PANEL_ID, panelId)
            putExtra(EXTRA_FLOATING_DASHBOARD_WIDGET_INDEX, widgetIndex)
        }

    /**
     * Programmatic bring-to-front; honors Main DCL mode / A10 stock app-window setting.
     * Used by widgets, boot/autostart, and broadcasts — not by [MainActivity] DCL self-reopen.
     */
    fun bringToFront(context: Context): Boolean =
        launchMain(context, createBringToFrontIntent(context))

    /**
     * Opens main screen to edit a floating-panel tile. Posts [FloatingDashboardTileEditRequestBus]
     * before launch so Adayo stock-window path (no custom extras) still opens the editor.
     */
    fun openForFloatingDashboardTileEdit(
        context: Context,
        panelId: String,
        widgetIndex: Int,
        floatingScreenId: String? = null,
    ): Boolean {
        if (panelId.isBlank() || widgetIndex < 0) return false
        if (WindowModeUiGuard.blockEditingIfActive(context)) return false
        FloatingDashboardTileEditRequestBus.post(panelId, widgetIndex, floatingScreenId)
        ioScope.launch {
            runCatching {
                SettingsManager(context.applicationContext)
                    .saveSelectedTab(SettingsManager.MAIN_SCREEN_TAB_KEY)
            }
        }
        return launchMain(
            context,
            createFloatingDashboardTileEditIntent(context, panelId, widgetIndex, floatingScreenId),
        )
    }

    fun resolveMainAppWindowBackend(context: Context): MainAppWindowBackend =
        LaunchMainInStockAppWindowDecision.resolveBackend(
            dclEnvironmentEnabled = DclLauncherEnvironmentSetting.enabled,
            mainDclMode = MainDclLaunchModeSetting.mode,
            legacyStockWindowEnabled = LaunchMainInStockAppWindowSetting.enabled,
            dclApiAvailable = DclLauncherApiRepository.available.value,
            dclCapabilities = DclLauncherApiRepository.capabilities.value,
            headUnitIsAndroid10 =
                UniversalCanRepository.mode.value == HeadUnitCanMode.Android10Vhal,
            adayoLauncherAvailable = AdayoStockAppWindow.isAvailable(context),
        )

    fun shouldLaunchInStockAppWindow(context: Context): Boolean =
        resolveMainAppWindowBackend(context) != MainAppWindowBackend.NONE

    fun shouldShowMainAppWindowSwitch(
        headUnitIsAndroid10: Boolean,
        dclApiAvailable: Boolean = DclLauncherApiRepository.available.value,
        dclEnvironmentEnabled: Boolean = DclLauncherEnvironmentSetting.enabled,
    ): Boolean =
        LaunchMainInStockAppWindowDecision.shouldShowMainAppWindowSwitch(
            headUnitIsAndroid10 = headUnitIsAndroid10,
            dclApiAvailable = dclApiAvailable,
            dclEnvironmentEnabled = dclEnvironmentEnabled,
        )

    fun shouldShowMainDclLaunchModePicker(
        dclEnvironmentEnabled: Boolean = DclLauncherEnvironmentSetting.enabled,
    ): Boolean =
        LaunchMainInStockAppWindowDecision.shouldShowMainDclLaunchModePicker(
            dclEnvironmentEnabled = dclEnvironmentEnabled,
        )

    private fun launchMain(context: Context, fallbackIntent: Intent): Boolean {
        when (val backend = resolveMainAppWindowBackend(context)) {
            MainAppWindowBackend.DCL_APP_AREA,
            MainAppWindowBackend.DCL_FULL_WIDTH,
            MainAppWindowBackend.DCL_FULLSCREEN,
            -> {
                val mode = LaunchMainInStockAppWindowDecision.dclModeForBackend(backend)
                    ?: return startFallback(context, fallbackIntent)
                DclAppLaunchHelper.launch(
                    context = context,
                    packageName = context.packageName,
                    mode = mode,
                    activityClass = MainActivity::class.java.name,
                    onRawFallback = {
                        val stockOk = backend != MainAppWindowBackend.DCL_FULLSCREEN &&
                            AdayoStockAppWindow.launchInAppWindow(
                                context = context,
                                packageName = context.packageName,
                                activityClass = MainActivity::class.java.name,
                            )
                        if (!stockOk) {
                            runCatching { context.startActivity(fallbackIntent) }
                        }
                    },
                )
                return true
            }
            MainAppWindowBackend.ADAYO_STOCK -> {
                val ok = AdayoStockAppWindow.launchInAppWindow(
                    context = context,
                    packageName = context.packageName,
                    activityClass = MainActivity::class.java.name,
                )
                if (ok) return true
            }
            MainAppWindowBackend.NONE -> Unit
        }
        return startFallback(context, fallbackIntent)
    }

    private fun startFallback(context: Context, fallbackIntent: Intent): Boolean =
        try {
            context.startActivity(fallbackIntent)
            true
        } catch (_: Exception) {
            false
        }

    /**
     * Third-party app [Intent] from [android.content.pm.PackageManager.getLaunchIntentForPackage]:
     * bring an existing task forward; [Intent.FLAG_ACTIVITY_NEW_TASK] only when [context] is not an [Activity].
     */
    fun applyExternalAppLaunchFlags(intent: Intent, context: Context) {
        intent.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
