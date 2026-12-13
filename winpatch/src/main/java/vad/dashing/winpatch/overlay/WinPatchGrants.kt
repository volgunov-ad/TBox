package vad.dashing.winpatch.overlay

import android.os.Build
import vad.dashing.winpatch.WinPatchCodec
import vad.dashing.winpatch.device.RootShell

/**
 * Grants the overlay button what it needs through the same root shell the installer already
 * uses: draw-over-apps, WRITE_SECURE_SETTINGS, and this app's accessibility service.
 * Other accessibility services already enabled on the head unit are left in the list.
 */
object WinPatchGrants {
    const val SERVICE_CLASS = "vad.dashing.winpatch.overlay.WinPatchAccessibilityService"

    private val lock = Any()

    fun component(packageName: String): String = "$packageName/$SERVICE_CLASS"

    fun overlayCommand(packageName: String): String =
        WinPatchCodec.grantOverlayPermissionCommand(packageName)

    fun writeSecureSettingsCommand(packageName: String): String =
        "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"

    fun postNotificationsCommand(packageName: String): String =
        "pm grant $packageName android.permission.POST_NOTIFICATIONS"

    fun readServicesCommand(): String = "settings get secure enabled_accessibility_services"

    fun writeServicesCommand(value: String): String =
        if (value.isEmpty()) {
            "settings put secure enabled_accessibility_services \"\""
        } else {
            "settings put secure enabled_accessibility_services $value"
        }

    fun accessibilityEnabledCommand(enabled: Boolean): String =
        "settings put secure accessibility_enabled ${if (enabled) 1 else 0}"

    fun normalize(raw: String?): String = entries(raw).joinToString(":")

    fun withService(raw: String?, component: String): String {
        val list = entries(raw)
        return if (list.any { sameComponent(it, component) }) {
            list.joinToString(":")
        } else {
            (list + component).joinToString(":")
        }
    }

    fun withoutService(raw: String?, component: String): String =
        entries(raw).filterNot { sameComponent(it, component) }.joinToString(":")

    fun applyEnable(
        shell: RootShell,
        packageName: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
        stillWanted: () -> Boolean = { true },
    ) {
        synchronized(lock) {
            if (!stillWanted()) return
            shell.rootText(overlayCommand(packageName))
            runCatching { shell.rootText(writeSecureSettingsCommand(packageName)) }
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { shell.rootText(postNotificationsCommand(packageName)) }
            }
            if (!stillWanted()) return
            val component = component(packageName)
            val current = shell.rootText(readServicesCommand())
            val updated = withService(current, component)
            if (updated != normalize(current)) {
                shell.rootText(writeServicesCommand(updated))
            }
            shell.rootText(accessibilityEnabledCommand(true))
        }
    }

    fun applyDisable(shell: RootShell, packageName: String) {
        synchronized(lock) {
            val component = component(packageName)
            val current = shell.rootText(readServicesCommand())
            val normalized = normalize(current)
            val updated = withoutService(current, component)
            if (updated != normalized) {
                shell.rootText(writeServicesCommand(updated))
            }
            if (updated.isEmpty() && normalized.isNotEmpty()) {
                shell.rootText(accessibilityEnabledCommand(false))
            }
        }
    }

    private fun entries(raw: String?): List<String> =
        raw.orEmpty()
            .split(':', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" && '\'' !in it }

    private fun sameComponent(a: String, b: String): Boolean = expand(a) == expand(b)

    private fun expand(entry: String): String {
        val slash = entry.indexOf('/')
        if (slash <= 0) return entry
        val pkg = entry.substring(0, slash)
        val cls = entry.substring(slash + 1)
        return if (cls.startsWith(".")) "$pkg/$pkg$cls" else entry
    }
}
