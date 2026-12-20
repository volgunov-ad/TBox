package vad.dashing.tbox

/**
 * A10-only gate: an external Main start (launcher shortcut, ADB, another app) on
 * display 0 should be handed to the stock Adayo ActivityView.
 *
 * Independent of DCL: when «Работа в среде лаунчера DCL» is on, this path stays
 * off so Main does not reopen itself and DCL keeps the layout it already chose.
 * Programmatic opens still go through [MainActivityIntentHelper].
 */
internal object AdayoExternalLaunchRedirect {
    const val SETTINGS_TIMEOUT_MS = 300L
    const val COOLDOWN_MS = 3_000L
    const val DEFAULT_DISPLAY_ID = 0

    fun shouldRedirect(
        dclEnvironmentEnabled: Boolean,
        stockWindowEnabled: Boolean,
        headUnitIsAndroid10: Boolean,
        adayoLauncherAvailable: Boolean,
        freshInstance: Boolean,
        displayId: Int,
        nowMs: Long,
        lastRedirectAtMs: Long,
    ): Boolean {
        if (dclEnvironmentEnabled) return false
        if (!stockWindowEnabled) return false
        if (!headUnitIsAndroid10 || !adayoLauncherAvailable) return false
        if (!freshInstance || displayId != DEFAULT_DISPLAY_ID) return false
        if (lastRedirectAtMs > 0L && nowMs - lastRedirectAtMs < COOLDOWN_MS) {
            return false
        }
        return true
    }
}
