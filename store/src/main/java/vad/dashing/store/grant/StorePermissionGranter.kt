package vad.dashing.store.grant

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import vad.dashing.store.dexopt.StoreAdbAvailability
import vad.dashing.store.dexopt.StoreAdbShell
import vad.dashing.tbox.adb.AdbShellResults

sealed interface StoreGrantState {
    data object Idle : StoreGrantState
    data class Running(val appId: String) : StoreGrantState
    data class Done(val appId: String, val granted: Int) : StoreGrantState
    data class Partial(val appId: String, val granted: Int, val failed: Int) : StoreGrantState
    data class Failed(val appId: String, val message: String) : StoreGrantState
}

object StoreGrantErrors {
    const val ADB_UNAVAILABLE = "adb_unavailable"
    const val NOT_INSTALLED = "not_installed"
    const val EMPTY_LIST = "empty_list"
    const val TIMEOUT = "grant_timeout"
    const val GENERIC = "grant_failed"
}

/**
 * Grants the catalog [grantPermissions] list through the Store localhost ADB
 * shell. Does not enable TCP, does not use `su`, and does not read the APK
 * manifest.
 */
class StorePermissionGranter(context: Context) {
    private val app = context.applicationContext

    fun grant(
        packageName: String,
        entries: List<StoreGrantPermission>,
        installed: Boolean,
    ): StoreGrantState {
        val commands = StoreGrantPermissions.commands(packageName, entries)
        if (!installed) return StoreGrantState.Failed("", StoreGrantErrors.NOT_INSTALLED)
        if (commands.isEmpty()) return StoreGrantState.Failed("", StoreGrantErrors.EMPTY_LIST)
        if (!StoreAdbAvailability.isQuietlyAvailable(app)) {
            return StoreGrantState.Failed("", StoreGrantErrors.ADB_UNAVAILABLE)
        }
        return try {
            StoreAdbShell.open(
                File(app.filesDir, "adb"),
                StoreAdbAvailability.CLIENT_NAME,
                readTimeoutMs = COMMAND_TIMEOUT_MS,
                maxIdleMs = SESSION_TIMEOUT_MS,
            ).use { shell ->
                var granted = 0
                var failed = 0
                for (command in commands) {
                    val result = shell.execute(command)
                    if (AdbShellResults.failureDetail(result) == null) {
                        granted += 1
                    } else {
                        failed += 1
                        Log.w(TAG, "grant failed: $command → ${AdbShellResults.failureDetail(result)}")
                    }
                }
                when {
                    failed == 0 -> StoreGrantState.Done("", granted)
                    granted == 0 -> StoreGrantState.Failed("", StoreGrantErrors.GENERIC)
                    else -> StoreGrantState.Partial("", granted, failed)
                }
            }
        } catch (error: IOException) {
            Log.w(TAG, "ADB grant connect failed: ${error.message}", error)
            StoreGrantState.Failed("", StoreGrantErrors.ADB_UNAVAILABLE)
        } catch (error: Exception) {
            Log.w(TAG, "ADB grant failed: ${error.message}", error)
            StoreGrantState.Failed("", StoreGrantErrors.GENERIC)
        }
    }

    companion object {
        private const val TAG = "StorePermissionGranter"
        const val COMMAND_TIMEOUT_MS = 8_000
        const val SESSION_TIMEOUT_MS = 30_000L
        const val GRANT_TIMEOUT_MS = 30_000L
    }
}
