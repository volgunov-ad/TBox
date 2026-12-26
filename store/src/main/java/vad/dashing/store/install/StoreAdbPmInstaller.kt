package vad.dashing.store.install

import android.content.Context
import java.io.File
import java.io.IOException
import vad.dashing.store.dexopt.StoreAdbAvailability
import vad.dashing.store.dexopt.StoreAdbShell
import vad.dashing.tbox.adb.AdbShellResult

/**
 * Quiet install through the Store's existing ADB shell (no `su`, no new client).
 * The APK is copied to app-specific external storage so the shell user can read it;
 * `pm install` then runs as that shell, same uid as `cmd package compile`.
 */
object StoreAdbPmInstaller {
    const val INSTALL_READ_TIMEOUT_MS = 180_000
    const val STAGE_DIR = "store-adb-install"

    fun installCommand(apkPath: String): String =
        "pm install -r ${shellQuote(apkPath)}"

    fun isSuccess(result: AdbShellResult): Boolean {
        val text = "${result.stdout}\n${result.stderr}"
        if (text.contains("Failure", ignoreCase = true)) return false
        if (result.exitCode != null && result.exitCode != 0) return false
        return text.contains("Success")
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun stageApk(context: Context, apkFile: File): File {
        if (!apkFile.isFile) throw IOException("apk missing")
        val root = context.getExternalFilesDir(null)
            ?: throw IOException("external files dir unavailable")
        val dir = File(root, STAGE_DIR).apply { mkdirs() }
        makeTraversable(root)
        makeTraversable(dir)
        val staged = File(dir, apkFile.name.ifBlank { "install.apk" })
        apkFile.copyTo(staged, overwrite = true)
        staged.setReadable(true, false)
        staged.setWritable(true, true)
        return staged
    }

    fun install(context: Context, apkFile: File) {
        val staged = stageApk(context, apkFile)
        try {
            val keysDir = File(context.filesDir, "adb")
            StoreAdbShell.open(
                keysDir,
                StoreAdbAvailability.CLIENT_NAME,
                readTimeoutMs = INSTALL_READ_TIMEOUT_MS,
            ).use { shell ->
                val result = shell.execute(installCommand(staged.absolutePath))
                if (!isSuccess(result)) {
                    val detail = listOf(result.stderr, result.stdout)
                        .firstOrNull { it.isNotBlank() }
                        .orEmpty()
                        .ifBlank { "pm install failed" }
                    throw IOException(detail)
                }
            }
        } finally {
            staged.delete()
        }
    }

    private fun makeTraversable(dir: File) {
        dir.setReadable(true, false)
        dir.setExecutable(true, false)
    }
}
