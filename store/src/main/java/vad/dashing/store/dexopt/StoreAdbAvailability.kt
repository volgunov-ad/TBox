package vad.dashing.store.dexopt

import android.content.Context

/**
 * Quiet check used on Install. Same rule as card-open status reads:
 * TCP 5555 is already open and the Store ADB key is already authorized.
 * Does not restart adbd and does not open a session that would show
 * «Разрешить отладку». The Compile button still asks for authorization.
 */
object StoreAdbAvailability {
    const val CLIENT_NAME = "dashing-store"
    const val PREFS = "store_dexopt"
    const val KEY_ADB_AUTHORIZED = "adb_authorized"
    const val CHECK_TIMEOUT_MS = 5_000L

    fun isQuietlyAvailable(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return isQuietlyAvailable(
            authorized = prefs.getBoolean(KEY_ADB_AUTHORIZED, false),
            portOpen = StoreAdbShell.isPortOpen(),
        )
    }

    fun isQuietlyAvailable(authorized: Boolean, portOpen: Boolean): Boolean =
        authorized && portOpen
}
