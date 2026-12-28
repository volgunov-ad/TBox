package vad.dashing.tbox.bluetooth

import android.content.Context
import vad.dashing.tbox.automation.AutomationActionResult
import vad.dashing.tbox.ruEn

/**
 * A9 contacts sync from the Monitor process through {@code wt.bluetooth}.
 * Does not open localhost ADB. Success only after a visible reload.
 */
object ContactsSyncA9InProcess {
    private const val WAIT_MS = 30_000L
    private const val POLL_MS = 500L

    fun sync(context: Context): AutomationActionResult {
        return try {
            val api = StockBluetoothBinder.a9Api(context.applicationContext)
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected")) {
                return fail("a9-no-phone")
            }
            val before = StockBluetoothBinder.intCall(api, "getContactSize")
            val accepted = StockBluetoothBinder.invoke(
                api,
                "setAutoSyncPhoneBook",
                arrayOf(Boolean::class.javaPrimitiveType!!),
                true,
            )
            if (accepted !is Boolean || !accepted) {
                return fail("a9-setAutoSyncPhoneBook")
            }
            val deadline = System.currentTimeMillis() + WAIT_MS
            var sawReload = false
            var last = before
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(POLL_MS)
                val size = StockBluetoothBinder.intCall(api, "getContactSize")
                val downloaded = StockBluetoothBinder.boolCall(api, "isPhoneBookDownloaded")
                val sync = StockBluetoothBinder.intCall(api, "getPhoneContactSyncState")
                if (ContactsSyncLogic.a9SawReload(before, size, downloaded, sync)) {
                    sawReload = true
                }
                last = size
                if (ContactsSyncLogic.a9Accept(sawReload, downloaded, sync)) {
                    return AutomationActionResult.ok(
                        ruEn(
                            "Контакты синхронизированы (A9, $last)",
                            "Contacts synchronized (A9, $last)",
                        ),
                    )
                }
            }
            fail("a9-timeout")
        } catch (_: Throwable) {
            fail("a9-unavailable")
        }
    }

    private fun fail(reason: String): AutomationActionResult =
        AutomationActionResult.failure(
            ruEn(
                "Синхронизация контактов не удалась: $reason",
                "Contact sync failed: $reason",
            ),
        )
}
