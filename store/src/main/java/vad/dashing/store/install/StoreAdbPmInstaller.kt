package vad.dashing.store.install

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import vad.dashing.store.dexopt.StoreAdbAvailability
import vad.dashing.store.dexopt.StoreAdbShell
import vad.dashing.tbox.adb.AdbShellResult

/**
 * Quiet install through the Store's existing ADB shell (no `su`, no new client).
 * The APK is staged where the shell can read it, then copied by that same shell
 * into `/data/local/tmp` so `system_server` can read it even if SELinux is enforcing.
 */
object StoreAdbPmInstaller {
    const val INSTALL_TIMEOUT_MS = 180_000L
    const val STAGE_DIR = "store-adb-install"
    const val TMP_APK = "/data/local/tmp/dashing-store-install.apk"
    private const val TAG = "StoreAdbPmInstaller"

    fun installCommand(apkPath: String): String =
        "pm install -r ${shellQuote(apkPath)}"

    fun copyToTmpCommand(stagedPath: String): String =
        "cp ${shellQuote(stagedPath)} ${shellQuote(TMP_APK)} && chmod 644 ${shellQuote(TMP_APK)}"

    fun removeTmpApkCommand(): String = "rm -f ${shellQuote(TMP_APK)}"

    fun isSuccess(result: AdbShellResult): Boolean {
        val text = "${result.stdout}\n${result.stderr}"
        if (text.contains("Failure", ignoreCase = true)) return false
        if (result.exitCode != null && result.exitCode != 0) return false
        return text.contains("Success")
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun stageDir(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(it, STAGE_DIR) }

    fun clearStaging(context: Context) {
        stageDir(context)?.deleteRecursively()
    }

    fun stageApk(context: Context, apkFile: File): File {
        if (!apkFile.isFile) throw IOException("apk missing")
        val dir = stageDir(context) ?: throw IOException("external files dir unavailable")
        dir.mkdirs()
        val staged = File(dir, apkFile.name.ifBlank { "install.apk" })
        apkFile.copyTo(staged, overwrite = true)
        staged.setReadable(true, false)
        return staged
    }

    fun install(context: Context, apkFile: File) {
        val staged = stageApk(context, apkFile)
        try {
            val keysDir = File(context.filesDir, "adb")
            StoreAdbShell.open(
                keysDir,
                StoreAdbAvailability.CLIENT_NAME,
                readTimeoutMs = INSTALL_TIMEOUT_MS.toInt(),
                maxIdleMs = INSTALL_TIMEOUT_MS,
            ).use { shell ->
                try {
                    runCatching { shell.execute(removeTmpApkCommand()) }
                    val copied = shell.execute(copyToTmpCommand(staged.absolutePath))
                    staged.delete()
                    if (copied.exitCode != null && copied.exitCode != 0) {
                        throw IOException(shellDetail(copied).ifBlank { "copy to /data/local/tmp failed" })
                    }
                    val result = shell.execute(installCommand(TMP_APK))
                    if (!isSuccess(result)) {
                        throw IOException(shellDetail(result).ifBlank { "pm install failed" })
                    }
                } finally {
                    runCatching { shell.execute(removeTmpApkCommand()) }
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "quiet install failed: ${error.message}", error)
            throw error
        } finally {
            staged.delete()
        }
    }

    private fun shellDetail(result: AdbShellResult): String =
        listOf(result.stderr, result.stdout)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .trim()
}
