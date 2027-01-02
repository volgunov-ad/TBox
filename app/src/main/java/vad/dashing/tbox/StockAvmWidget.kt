package vad.dashing.tbox

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import vad.dashing.tbox.mbcan.UniversalCanRepository

/** Tile that opens the head-unit stock surround-view app. */
const val STOCK_AVM_WIDGET_DATA_KEY = "stockAvmWidget"

/** Fixed center label on [STOCK_AVM_WIDGET_DATA_KEY]. */
const val STOCK_AVM_WIDGET_CENTER_LABEL = "AVM"

internal const val STOCK_AVM_A9_PACKAGE = "com.mengbo.avm"
internal const val STOCK_AVM_A9_SHOW_ACTION = "com.mengbo.avm.showView"
internal const val STOCK_AVM_A10_PACKAGE = "com.adayo.app.avm"
internal const val STOCK_AVM_A10_OPEN_ACTION = "action.adayo.app.avm.panoramic_parking"

internal enum class StockAvmTarget {
    A9,
    A10,
}

internal enum class StockAvmLaunchResult {
    Opened,
    Missing,
    HeldOff,
    Failed,
}

internal enum class StockAvmA9LaunchKind {
    LauncherActivity,
    ShowViewService,
}

/**
 * Prefer the stock AVM package that is actually installed. CAN mode is only the fallback
 * when neither package is visible yet.
 */
internal fun resolveStockAvmTarget(
    a10Installed: Boolean,
    a9Installed: Boolean,
    mode: HeadUnitCanMode,
): StockAvmTarget = when {
    a10Installed -> StockAvmTarget.A10
    a9Installed -> StockAvmTarget.A9
    mode == HeadUnitCanMode.Android10Vhal -> StockAvmTarget.A10
    else -> StockAvmTarget.A9
}

internal fun stockAvmPackageInstalled(pm: PackageManager, packageName: String): Boolean =
    try {
        pm.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

/**
 * A9 stock AVM must stay stopped while camd holds it off.
 * Unknown STATUS is a hold when the camd package is installed: the cache can still be empty
 * before the first poll, and treating that as “no hold” would start `showView` anyway.
 */
internal fun stockAvmA9BlockedByCamdHold(
    camdInstalled: Boolean,
    status: CamdServiceStatus?,
): Boolean {
    if (!camdInstalled) return false
    return status == null || status.keepAvm
}

/**
 * Launcher icon path wins when the installed package publishes MAIN/LAUNCHER.
 * `showView` is the fallback when there is no launcher activity.
 */
internal fun resolveStockAvmA9LaunchKind(
    hasLauncherIntent: Boolean,
    hasShowViewService: Boolean,
): StockAvmA9LaunchKind? = when {
    hasLauncherIntent -> StockAvmA9LaunchKind.LauncherActivity
    hasShowViewService -> StockAvmA9LaunchKind.ShowViewService
    else -> null
}

/** Overlay / service contexts are not visible Activities; API 28 rejects their background startService. */
internal fun stockAvmA9NeedsTrampolineActivity(callerIsActivity: Boolean): Boolean = !callerIsActivity

internal fun stockAvmA9LauncherIntent(pm: PackageManager): Intent? =
    pm.getLaunchIntentForPackage(STOCK_AVM_A9_PACKAGE)

internal fun stockAvmA9ShowViewServiceAvailable(pm: PackageManager): Boolean {
    val intent = Intent(STOCK_AVM_A9_SHOW_ACTION).setPackage(STOCK_AVM_A9_PACKAGE)
    val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentServices(intent, 0)
    }
    return matches.isNotEmpty()
}

/**
 * Opens stock AVM the same way the head-unit launcher does.
 * A9: launcher MAIN/LAUNCHER intent when the package publishes one, otherwise `showView`.
 * The start runs from a visible Activity; overlay taps go through [StockAvmLaunchActivity].
 * A10: broadcast `action.adayo.app.avm.panoramic_parking`.
 * On A9, refresh camd STATUS first and refuse while camd holds stock AVM stopped.
 */
internal suspend fun launchStockAvm(context: Context): StockAvmLaunchResult {
    val app = context.applicationContext
    val pm = app.packageManager
    val target = resolveStockAvmTarget(
        a10Installed = stockAvmPackageInstalled(pm, STOCK_AVM_A10_PACKAGE),
        a9Installed = stockAvmPackageInstalled(pm, STOCK_AVM_A9_PACKAGE),
        mode = UniversalCanRepository.mode.value,
    )
    return when (target) {
        StockAvmTarget.A9 -> launchA9StockAvm(context, app)
        StockAvmTarget.A10 -> launchA10StockAvm(app)
    }
}

private suspend fun launchA9StockAvm(caller: Context, app: Context): StockAvmLaunchResult {
    if (!stockAvmPackageInstalled(app.packageManager, STOCK_AVM_A9_PACKAGE)) {
        return StockAvmLaunchResult.Missing
    }
    CamdStatusRepository.ensureStarted(app)
    CamdStatusRepository.refreshNow()
    if (stockAvmA9BlockedByCamdHold(
            camdInstalled = isCamdPackageInstalled(app.packageManager),
            status = CamdStatusRepository.status.value,
        )
    ) {
        return StockAvmLaunchResult.HeldOff
    }
    if (stockAvmA9NeedsTrampolineActivity(caller is Activity)) {
        return if (StockAvmLaunchActivity.start(caller)) {
            StockAvmLaunchResult.Opened
        } else {
            StockAvmLaunchResult.Failed
        }
    }
    return startA9StockAvmFromVisibleContext(caller)
}

/** Starts A9 stock AVM from a visible Activity (main screen or [StockAvmLaunchActivity]). */
internal fun startA9StockAvmFromVisibleContext(context: Context): StockAvmLaunchResult {
    val pm = context.packageManager
    if (!stockAvmPackageInstalled(pm, STOCK_AVM_A9_PACKAGE)) {
        return StockAvmLaunchResult.Missing
    }
    val kind = resolveStockAvmA9LaunchKind(
        hasLauncherIntent = stockAvmA9LauncherIntent(pm) != null,
        hasShowViewService = stockAvmA9ShowViewServiceAvailable(pm),
    ) ?: return StockAvmLaunchResult.Failed
    return try {
        when (kind) {
            StockAvmA9LaunchKind.LauncherActivity -> {
                val intent = stockAvmA9LauncherIntent(pm) ?: return StockAvmLaunchResult.Failed
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                StockAvmLaunchResult.Opened
            }
            StockAvmA9LaunchKind.ShowViewService -> {
                val intent = Intent(STOCK_AVM_A9_SHOW_ACTION).setPackage(STOCK_AVM_A9_PACKAGE)
                if (context.startService(intent) == null) {
                    StockAvmLaunchResult.Failed
                } else {
                    StockAvmLaunchResult.Opened
                }
            }
        }
    } catch (_: RuntimeException) {
        StockAvmLaunchResult.Failed
    }
}

private fun launchA10StockAvm(context: Context): StockAvmLaunchResult {
    if (!stockAvmPackageInstalled(context.packageManager, STOCK_AVM_A10_PACKAGE)) {
        return StockAvmLaunchResult.Missing
    }
    val intent = Intent(STOCK_AVM_A10_OPEN_ACTION).setPackage(STOCK_AVM_A10_PACKAGE)
    return try {
        context.sendBroadcast(intent)
        StockAvmLaunchResult.Opened
    } catch (_: RuntimeException) {
        StockAvmLaunchResult.Failed
    }
}
