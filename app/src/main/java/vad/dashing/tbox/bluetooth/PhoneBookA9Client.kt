package vad.dashing.tbox.bluetooth

import android.content.Context

/**
 * In-process A9 phone-book and call-log reads through {@code wt.bluetooth}.
 * Does not start a download. Names and numbers stay in the returned lists only.
 */
class PhoneBookA9Client(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun headsetConnected(): Boolean {
        val api = apiOrNull() ?: return false
        return runCatching { StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected") }
            .getOrDefault(false)
    }

    fun readContacts(): PhoneBookRead<PhoneContact> {
        val started = System.currentTimeMillis()
        return try {
            val api = StockBluetoothBinder.a9Api(appContext)
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected")) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NO_PHONE)
            }
            if (!contactsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val size = StockBluetoothBinder.intCall(api, "getContactSize")
            if (size < 0 || size > MAX_ROWS) {
                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
            @Suppress("UNCHECKED_CAST")
            val raw = StockBluetoothBinder.invoke(api, "getContacts", emptyArray()) as? List<*>
                ?: return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            val rows = LinkedHashSet<PhoneContact>()
            for (item in raw) {
                if (item == null) continue
                rows.add(
                    PhoneContact(
                        name = StockBluetoothBinder.stringField(item, "contactName"),
                        number = StockBluetoothBinder.stringField(item, "phoneNumber"),
                    ),
                )
                if (rows.size > MAX_ROWS) {
                    return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
                }
            }
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected") || !contactsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val sizeAfter = StockBluetoothBinder.intCall(api, "getContactSize")
            if (sizeAfter != size || raw.size != size) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            PhoneBookRead.Ok(rows.toList(), started)
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
    }

    fun readCalls(): PhoneBookRead<PhoneCallLogEntry> {
        val started = System.currentTimeMillis()
        return try {
            val api = StockBluetoothBinder.a9Api(appContext)
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected")) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NO_PHONE)
            }
            if (StockBluetoothBinder.intCall(api, "getCallLogsSyncState") != ContactsSyncLogic.A9_SYNC_DONE) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val size = StockBluetoothBinder.intCall(api, "getCallLogSize")
            if (size < 0 || size > MAX_ROWS) {
                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
            @Suppress("UNCHECKED_CAST")
            val raw = StockBluetoothBinder.invoke(api, "getCallLogs", emptyArray()) as? List<*>
                ?: return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            val rows = ArrayList<PhoneCallLogEntry>(raw.size)
            for (item in raw) {
                if (item == null) continue
                rows.add(
                    PhoneCallLogEntry(
                        name = StockBluetoothBinder.stringField(item, "callLogName"),
                        number = StockBluetoothBinder.stringField(item, "phoneNumber"),
                        typeCode = StockBluetoothBinder.intField(item, "callLogType"),
                        timeMs = StockBluetoothBinder.longField(item, "phoneTime"),
                    ),
                )
                if (rows.size > MAX_ROWS) {
                    return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
                }
            }
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected") ||
                StockBluetoothBinder.intCall(api, "getCallLogsSyncState") != ContactsSyncLogic.A9_SYNC_DONE
            ) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val sizeAfter = StockBluetoothBinder.intCall(api, "getCallLogSize")
            if (sizeAfter != size || raw.size != size) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            PhoneBookRead.Ok(PhoneBookCalls.sortedNewestFirst(rows), started)
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
    }

    private fun contactsReady(api: Any): Boolean =
        StockBluetoothBinder.boolCall(api, "isPhoneBookDownloaded") &&
            StockBluetoothBinder.intCall(api, "getPhoneContactSyncState") == ContactsSyncLogic.A9_SYNC_DONE

    private fun apiOrNull(): Any? = runCatching { StockBluetoothBinder.a9Api(appContext) }.getOrNull()

    companion object {
        const val MAX_ROWS = 10_000
    }
}
