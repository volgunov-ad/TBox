package vad.dashing.tbox

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Adayo Android 10 launcher embeds apps in an ActivityView via
 * [ACTION_LAUNCH_APP] (stock “app window” ~1327×865).
 */
object AdayoStockAppWindow {
    const val LAUNCHER_PACKAGE = "com.adayo.launcher"
    const val ACTION_LAUNCH_APP = "com.adayo.launcher.LAUNCH_APP"
    private const val EXTRA_APP_PKG = "app_pkg"
    private const val EXTRA_APP_CLS = "app_cls"
    private const val EXTRA_APP_ACTION = "app_action"

    fun isAvailable(context: Context): Boolean {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(LAUNCHER_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun isLauncherPackagePresent(context: Context): Boolean = isAvailable(context)

    /**
     * True when the stock launcher can handle [ACTION_LAUNCH_APP].
     * A later [launchInAppWindow] still has to start the intent; this only
     * detects a missing handler before treating the call as success.
     */
    fun canHandleLaunchApp(context: Context): Boolean {
        if (!isAvailable(context)) return false
        val intent = launchAppIntent(packageName = context.packageName)
        return try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Asks the stock launcher to start [packageName] inside its ActivityView.
     * Returns false if the handler is missing or the intent cannot be started
     * (caller should fall back). A true result is not proof that ActivityView
     * actually showed the app.
     */
    fun launchInAppWindow(
        context: Context,
        packageName: String,
        activityClass: String? = null,
        action: String? = null,
    ): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return false
        if (!canHandleLaunchApp(context)) return false
        val intent = launchAppIntent(
            packageName = pkg,
            activityClass = activityClass,
            action = action,
        )
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    internal fun launchAppIntent(
        packageName: String,
        activityClass: String? = null,
        action: String? = null,
    ): Intent {
        return Intent(ACTION_LAUNCH_APP).apply {
            setPackage(LAUNCHER_PACKAGE)
            putExtra(EXTRA_APP_PKG, packageName)
            if (!activityClass.isNullOrBlank()) {
                putExtra(EXTRA_APP_CLS, activityClass.trim())
            }
            if (!action.isNullOrBlank()) {
                putExtra(EXTRA_APP_ACTION, action.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
