package vad.dashing.tbox.bluetooth

/**
 * In-process A10 phone-book reads through `com.adayo.service.BTService`.
 * Does not start a download. Names and numbers stay in the returned lists only.
 * Call logs are not read here.
 */
class PhoneBookA10Client(
    private val apiProvider: () -> Any,
    private val deviceKey: () -> String,
) {
    fun link(): PhoneBookLink = try {
        val api = apiProvider()
        if (!phoneConnected(api)) {
            PhoneBookLink.NoPhone
        } else {
            PhoneBookLink.Connected(
                deviceKey = deviceKey(),
                contactsMark = if (contactsReady(api)) {
                    StockBluetoothBinder.intCall(api, "getContactListTotal")
                } else {
                    PhoneBookLink.NOT_READY
                },
                callsMark = PhoneBookLink.NOT_READY,
            )
        }
    } catch (_: Throwable) {
        PhoneBookLink.Unavailable
    }

    fun readContacts(): PhoneBookRead<PhoneContact> {
        val started = System.currentTimeMillis()
        return try {
            val api = apiProvider()
            if (!phoneConnected(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NO_PHONE)
            }
            if (!contactsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val size = StockBluetoothBinder.intCall(api, "getContactListTotal")
            if (size < 0 || size > MAX_ROWS) {
                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
            // A reload empties the list, so an index call may throw; the state check below explains it.
            val rows = runCatching { readRows(api, size) }.getOrNull()
            if (!phoneConnected(api) || !contactsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val sizeAfter = StockBluetoothBinder.intCall(api, "getContactListTotal")
            if (sizeAfter != size) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            if (rows == null) {
                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
            PhoneBookRead.Ok(rows, started)
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
    }

    /** Null when the service reports more rows than [MAX_ROWS]. */
    private fun readRows(api: Any, size: Int): List<PhoneContact>? {
        val useCards = cardMethodsPresent(api)
        val rows = LinkedHashSet<PhoneContact>()
        for (index in 0 until size) {
            val name = StockBluetoothBinder.stringCall(api, "getContactName", index)
            val cards = if (useCards) {
                StockBluetoothBinder.intCall(api, "getContactCardNumberTotal", index)
            } else {
                1
            }
            if (cards > MAX_ROWS) return null
            numbers(api, index, cards).forEach { rows.add(PhoneContact(name = name, number = it)) }
            if (rows.size > MAX_ROWS) return null
        }
        return rows.toList()
    }

    /**
     * The primary number comes from `getContactNumber`, which is confirmed on the head unit.
     * `getContactCardNumber` is not, so a failed or blank card never costs the primary number.
     */
    private fun numbers(api: Any, index: Int, cards: Int): List<String> {
        val primary = StockBluetoothBinder.stringCall(api, "getContactNumber", index)
        if (cards <= 1) return listOf(primary)
        val extra = (0 until cards).mapNotNull { card ->
            runCatching {
                StockBluetoothBinder.stringCall(api, "getContactCardNumber", index, card)
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
        return if (primary.isBlank() && extra.isNotEmpty()) extra else listOf(primary) + extra
    }

    private fun phoneConnected(api: Any): Boolean =
        ContactsSyncLogic.a10PhoneConnected(StockBluetoothBinder.intCall(api, "getConnState"))

    /** Ready only when the phone is connected and the download state is SAVED. */
    private fun contactsReady(api: Any): Boolean =
        phoneConnected(api) &&
            StockBluetoothBinder.intCall(api, "getDownloadState") == ContactsSyncLogic.A10_STATE_SAVED

    private fun cardMethodsPresent(api: Any): Boolean =
        StockBluetoothBinder.hasMethod(api, "getContactCardNumberTotal", Integer.TYPE) &&
            StockBluetoothBinder.hasMethod(api, "getContactCardNumber", Integer.TYPE, Integer.TYPE)

    companion object {
        const val MAX_ROWS = 10_000
    }
}
