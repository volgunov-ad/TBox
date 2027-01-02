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

    @Volatile
    private var settingsSnapshot = SettingsSnapshot(
        ready = false,
        dclEnvironmentEnabled = false,
        stockWindowEnabled = true,
        storedMode = null,
    )

    fun currentSettings(): SettingsSnapshot = settingsSnapshot

    fun updateSettings(
        dclEnvironmentEnabled: Boolean,
        stockWindowEnabled: Boolean,
        storedMode: HeadUnitCanMode,
    ) {
        settingsSnapshot = SettingsSnapshot(
            ready = true,
            dclEnvironmentEnabled = dclEnvironmentEnabled,
            stockWindowEnabled = stockWindowEnabled,
            storedMode = storedMode,
        )
    }

    /**
     * Ready Application cache wins. If the cache is not filled yet, keep the
     * DCL / stock-window process caches and leave CAN mode unset so a default
     * Android 9 is not treated as "not A10".
     */
    fun resolveSettingsForRedirect(
        snapshot: SettingsSnapshot,
        fallbackDclEnvironmentEnabled: Boolean,
        fallbackStockWindowEnabled: Boolean,
    ): SettingsSnapshot {
        if (snapshot.ready) return snapshot
        return SettingsSnapshot(
            ready = false,
            dclEnvironmentEnabled = fallbackDclEnvironmentEnabled,
            stockWindowEnabled = fallbackStockWindowEnabled,
            storedMode = null,
        )
    }

    data class SettingsSnapshot(
        val ready: Boolean,
        val dclEnvironmentEnabled: Boolean,
        val stockWindowEnabled: Boolean,
        val storedMode: HeadUnitCanMode?,
    )

    fun shouldRedirect(
        dclEnvironmentEnabled: Boolean,
        stockWindowEnabled: Boolean,
        headUnitIsAndroid10: Boolean,
        adayoLauncherAvailable: Boolean,
        instanceMayRedirect: Boolean,
        displayId: Int,
        nowMs: Long,
        lastRedirectAtMs: Long,
    ): Boolean {
        if (dclEnvironmentEnabled) return false
        if (!stockWindowEnabled) return false
        if (!headUnitIsAndroid10 || !adayoLauncherAvailable) return false
        if (!instanceMayRedirect || displayId != DEFAULT_DISPLAY_ID) return false
        if (lastRedirectAtMs > 0L && nowMs - lastRedirectAtMs < COOLDOWN_MS) {
            return false
        }
        return true
    }

    /**
     * Stored CAN mode wins when DataStore finished. A timed-out read must not
     * treat the process default [HeadUnitCanMode.Android9MbCan] as "not A10":
     * fall back to the Adayo launcher package instead of waiting for CAN bind.
     */
    fun headUnitIsAndroid10ForRedirect(
        storedMode: HeadUnitCanMode?,
        adayoLauncherAvailable: Boolean,
        adayoLauncherPackagePresent: Boolean,
    ): Boolean {
        if (storedMode != null) {
            return storedMode == HeadUnitCanMode.Android10Vhal
        }
        return adayoLauncherAvailable && adayoLauncherPackagePresent
    }

    /**
     * `launchInAppWindow == true` only means LAUNCH_APP was accepted by this
     * process. Finish display-0 Main and record cooldown only after that accept.
     * A detected failure keeps fullscreen Main and leaves cooldown unset.
     */
    fun afterLaunchAttempt(launchAccepted: Boolean): AfterLaunchAttempt =
        if (launchAccepted) {
            AfterLaunchAttempt(
                startBackgroundService = true,
                finishDisplay0Main = true,
                recordCooldown = true,
            )
        } else {
            AfterLaunchAttempt(
                startBackgroundService = false,
                finishDisplay0Main = false,
                recordCooldown = false,
            )
        }

    data class AfterLaunchAttempt(
        val startBackgroundService: Boolean,
        val finishDisplay0Main: Boolean,
        val recordCooldown: Boolean,
    )
}
