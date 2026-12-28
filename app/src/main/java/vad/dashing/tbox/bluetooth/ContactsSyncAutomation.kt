package vad.dashing.tbox.bluetooth

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.adb.AdbAutomationActions
import vad.dashing.tbox.automation.AutomationActionResult
import vad.dashing.tbox.automation.AutomationSignalCatalog
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.ruEn
import java.util.concurrent.atomic.AtomicLong

/**
 * Contacts sync. A9 talks to `wt.bluetooth` in the Monitor process.
 * A10 still uses localhost ADB and [ContactsSyncHelper], same session path as [AdbAutomationActions].
 * Contacts stay in the stock Bluetooth store, not Android ContactsContract.
 */
object ContactsSyncAutomation {
    const val MAIN_CLASS = "vad.dashing.tbox.bluetooth.ContactsSyncHelper"
    const val A9_PACKAGE = "com.wt.wtbtservice"
    const val A10_PACKAGE = "com.adayo.bt"

    private val syncGenerationCounter = AtomicLong(0)

    fun syncGeneration(): Long = syncGenerationCounter.get()

    internal fun usesLocalAdb(kind: HeadUnitKind): Boolean = kind == HeadUnitKind.A10

    internal fun noteSyncFinished() {
        syncGenerationCounter.incrementAndGet()
    }

    enum class HeadUnitKind { A9, A10, UNKNOWN }

    fun detect(context: Context): HeadUnitKind {
        val pm = context.packageManager
        val a9 = packageInstalled(pm, A9_PACKAGE)
        val a10 = packageInstalled(pm, A10_PACKAGE)
        if (a9 && !a10) return HeadUnitKind.A9
        if (a10 && !a9) return HeadUnitKind.A10
        val mode = UniversalCanRepository.mode.value
        return when {
            a9 -> HeadUnitKind.A9
            mode == HeadUnitCanMode.Android10Vhal -> HeadUnitKind.A10
            mode == HeadUnitCanMode.Android9MbCan -> HeadUnitKind.A9
            AutomationSignalCatalog.headUnitMode == HeadUnitCanMode.Android10Vhal -> HeadUnitKind.A10
            else -> HeadUnitKind.UNKNOWN
        }
    }

    fun shellCommand(apkPath: String): String {
        val quoted = "'" + apkPath.replace("'", "'\\''") + "'"
        return "CLASSPATH=$quoted app_process /system/bin $MAIN_CLASS"
    }

    suspend fun sync(context: Context): AutomationActionResult {
        val kind = detect(context)
        val result = try {
            when (kind) {
                HeadUnitKind.UNKNOWN -> AutomationActionResult.failure(
                    ruEn(
                        "Не удалось определить головное устройство для синхронизации контактов",
                        "Could not detect the head unit for contact sync",
                    ),
                )
                HeadUnitKind.A9 -> withContext(Dispatchers.IO) {
                    ContactsSyncA9InProcess.sync(context)
                }
                HeadUnitKind.A10 -> syncA10OverAdb(context)
            }
        } finally {
            noteSyncFinished()
        }
        return result
    }

    private suspend fun syncA10OverAdb(context: Context): AutomationActionResult {
        val apk = context.applicationInfo.sourceDir
        if (apk.isNullOrBlank()) {
            return AutomationActionResult.failure(ruEn("Не найден APK Monitor", "Monitor APK path is missing"))
        }
        val result = AdbAutomationActions.runShellCommand(context, shellCommand(apk))
        if (result.message.contains("TBOX_CONTACTS_SYNC") || result.success) {
            return parseHelperOutput(result.message, HeadUnitKind.A10)
        }
        return result
    }

    internal fun parseHelperOutput(output: String, kind: HeadUnitKind): AutomationActionResult {
        if (output.contains("TBOX_CONTACTS_SYNC ok=1")) {
            val count = Regex("count=(\\d+)").find(output)?.groupValues?.getOrNull(1)
            val hu = if (kind == HeadUnitKind.A9) "A9" else "A10"
            return AutomationActionResult.ok(
                if (count != null) {
                    ruEn("Контакты синхронизированы ($hu, $count)", "Contacts synchronized ($hu, $count)")
                } else {
                    ruEn("Контакты синхронизированы ($hu)", "Contacts synchronized ($hu)")
                },
            )
        }
        val reason = Regex("reason=(\\S+)").find(output)?.groupValues?.getOrNull(1)
        return AutomationActionResult.failure(
            ruEn(
                "Синхронизация контактов не удалась" + (reason?.let { ": $it" } ?: ""),
                "Contact sync failed" + (reason?.let { ": $it" } ?: ""),
            ),
        )
    }

    private fun packageInstalled(pm: PackageManager, packageName: String): Boolean =
        runCatching {
            pm.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
}
