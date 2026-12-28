package vad.dashing.tbox.bluetooth

/**
 * In-process A9 phone-book and call-log reads through `wt.bluetooth`.
 * Does not start a download. Names and numbers stay in the returned lists only.
 */
class PhoneBookA9Client(
    private val apiProvider: () -> Any,
    private val deviceKey: () -> String,
) {
    fun link(): PhoneBookLink = try {
        val api = apiProvider()
        if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected")) {
            PhoneBookLink.NoPhone
        } else {
            PhoneBookLink.Connected(
                deviceKey = deviceKey(),
                contactsMark = if (contactsReady(api)) {
                    StockBluetoothBinder.intCall(api, "getContactSize")
                } else {
                    PhoneBookLink.NOT_READY
                },
                callsMark = if (callsReady(api)) {
                    StockBluetoothBinder.intCall(api, "getCallLogSize")
                } else {
                    PhoneBookLink.NOT_READY
                },
            )
        }
    } catch (_: Throwable) {
        PhoneBookLink.Unavailable
    }

    fun readContacts(): PhoneBookRead<PhoneContact> {
        val started = System.currentTimeMillis()
        return try {
            val api = apiProvider()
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
            val api = apiProvider()
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected")) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NO_PHONE)
            }
            if (!callsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val size = StockBluetoothBinder.intCall(api, "getCallLogSize")
            if (size < 0 || size > MAX_ROWS) {
                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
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
            if (!StockBluetoothBinder.boolCall(api, "isHeadsetClientConnected") || !callsReady(api)) {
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

    private fun callsReady(api: Any): Boolean =
        StockBluetoothBinder.intCall(api, "getCallLogsSyncState") == ContactsSyncLogic.A9_SYNC_DONE

    companion object {
        const val MAX_ROWS = 10_000
    }
}
