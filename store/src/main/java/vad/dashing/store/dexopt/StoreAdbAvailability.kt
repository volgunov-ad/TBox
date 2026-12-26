package vad.dashing.store.dexopt

import java.io.File

/**
 * Quiet check used on Install: the same localhost ADB path as «Компилировать»
 * (`StoreAdbShell` → 127.0.0.1:5555 via `:adbcore`). Does not restart adbd.
 * A closed TCP port means ADB is not available for the prompt.
 */
object StoreAdbAvailability {
    const val CLIENT_NAME = "dashing-store"
    private const val PROBE_COMMAND = "echo store-adb-ok"

    fun check(keysDir: File): Boolean {
        if (!StoreAdbShell.isPortOpen()) return false
        return try {
            StoreAdbShell.open(keysDir, CLIENT_NAME).use { shell ->
                val result = shell.execute(PROBE_COMMAND)
                result.stdout.contains("store-adb-ok")
            }
        } catch (_: Exception) {
            false
        }
    }
}
