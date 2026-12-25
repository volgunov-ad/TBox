package vad.dashing.tbox.ui

/**
 * Turning HU client Wi-Fi off from the tile needs a second tap: the first tap
 * only arms the confirmation, because losing Wi-Fi also drops network ADB.
 */
internal object WifiOffConfirm {
    const val WINDOW_MS = 4_000L

    fun shouldTurnOff(radioEnabled: Boolean, armedAtMs: Long, nowMs: Long): Boolean {
        if (!radioEnabled) return true
        return armedAtMs > 0L && nowMs - armedAtMs in 0..WINDOW_MS
    }
}
