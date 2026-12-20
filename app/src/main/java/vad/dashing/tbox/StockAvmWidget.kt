package vad.dashing.tbox

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
 * Opens stock AVM the same way the head-unit launcher does.
 * A9: `startService` `com.mengbo.avm.showView`.
 * A10: broadcast `action.adayo.app.avm.panoramic_parking`.
 * On A9, refuse while camd holds stock AVM stopped.
 */
internal fun launchStockAvm(context: Context): StockAvmLaunchResult {
    val app = context.applicationContext
    val pm = app.packageManager
    val target = resolveStockAvmTarget(
        a10Installed = stockAvmPackageInstalled(pm, STOCK_AVM_A10_PACKAGE),
        a9Installed = stockAvmPackageInstalled(pm, STOCK_AVM_A9_PACKAGE),
        mode = UniversalCanRepository.mode.value,
    )
    return when (target) {
        StockAvmTarget.A9 -> launchA9StockAvm(app)
        StockAvmTarget.A10 -> launchA10StockAvm(app)
    }
}

private fun launchA9StockAvm(context: Context): StockAvmLaunchResult {
    if (!stockAvmPackageInstalled(context.packageManager, STOCK_AVM_A9_PACKAGE)) {
        return StockAvmLaunchResult.Missing
    }
    if (CamdStatusRepository.status.value?.keepAvm == true) {
        return StockAvmLaunchResult.HeldOff
    }
    val intent = Intent(STOCK_AVM_A9_SHOW_ACTION).setPackage(STOCK_AVM_A9_PACKAGE)
    return try {
        if (context.startService(intent) == null) {
            StockAvmLaunchResult.Failed
        } else {
            StockAvmLaunchResult.Opened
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
