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
            val useCards = cardMethodsPresent(api)
            val rows = LinkedHashSet<PhoneContact>()
            for (index in 0 until size) {
                val name = StockBluetoothBinder.stringCall(api, "getContactName", index)
                if (useCards) {
                    val cards = StockBluetoothBinder.intCall(api, "getContactCardNumberTotal", index)
                    if (cards < 0 || cards > MAX_ROWS) {
                        return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
                    }
                    if (cards == 0) {
                        rows.add(
                            PhoneContact(
                                name = name,
                                number = StockBluetoothBinder.stringCall(api, "getContactNumber", index),
                            ),
                        )
                    } else {
                        for (card in 0 until cards) {
                            rows.add(
                                PhoneContact(
                                    name = name,
                                    number = StockBluetoothBinder.stringCall(
                                        api,
                                        "getContactCardNumber",
                                        index,
                                        card,
                                    ),
                                ),
                            )
                            if (rows.size > MAX_ROWS) {
                                return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
                            }
                        }
                    }
                } else {
                    rows.add(
                        PhoneContact(
                            name = name,
                            number = StockBluetoothBinder.stringCall(api, "getContactNumber", index),
                        ),
                    )
                }
                if (rows.size > MAX_ROWS) {
                    return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
                }
            }
            if (!phoneConnected(api) || !contactsReady(api)) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            val sizeAfter = StockBluetoothBinder.intCall(api, "getContactListTotal")
            val stateAfter = StockBluetoothBinder.intCall(api, "getDownloadState")
            if (sizeAfter != size || stateAfter != ContactsSyncLogic.A10_STATE_SAVED) {
                return PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
            }
            PhoneBookRead.Ok(rows.toList(), started)
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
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
