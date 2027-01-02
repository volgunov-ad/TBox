package vad.dashing.tbox.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri

object InstallPermissionHelper {
    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = "package:${context.packageName}".toUri()
        }
    }
}
