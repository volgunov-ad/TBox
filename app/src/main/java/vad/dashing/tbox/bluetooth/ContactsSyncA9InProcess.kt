package vad.dashing.tbox.bluetooth

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import vad.dashing.tbox.automation.AutomationActionResult
import vad.dashing.tbox.ruEn
import java.util.concurrent.TimeUnit

/**
 * A9 contacts sync from the Monitor process through `wt.bluetooth`.
 * Does not open localhost ADB. Success only after a visible reload.
 */
object ContactsSyncA9InProcess {
    private const val WAIT_MS = 30_000L
    private const val POLL_MS = 500L

    suspend fun sync(context: Context): AutomationActionResult =
        sync(apiProvider = { StockBluetoothBinder.a9Api(context.applicationContext) })

    internal suspend fun sync(
        waitMs: Long = WAIT_MS,
        pollMs: Long = POLL_MS,
        apiProvider: () -> Any,
    ): AutomationActionResult {
        return try {
            val api = apiProvider()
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
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMs)
            var sawReload = false
            var last = before
            while (System.nanoTime() - deadline < 0) {
                delay(pollMs)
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
        } catch (error: CancellationException) {
            throw error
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
