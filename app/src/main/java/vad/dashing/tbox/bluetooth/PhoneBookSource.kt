package vad.dashing.tbox.bluetooth

import android.content.Context
import vad.dashing.tbox.phone.PhoneCallStateRepository

interface PhoneBookSource {
    fun kind(): ContactsSyncAutomation.HeadUnitKind
    fun link(): PhoneBookLink
    fun readContacts(): PhoneBookRead<PhoneContact>
    fun readCalls(): PhoneBookRead<PhoneCallLogEntry>
}

class LivePhoneBookSource(
    context: Context,
) : PhoneBookSource {
    private val appContext = context.applicationContext
    private val a9 = PhoneBookA9Client(
        apiProvider = { StockBluetoothBinder.a9Api(appContext) },
        deviceKey = PhoneCallStateRepository::connectedHeadsetClientKey,
    )

    override fun kind(): ContactsSyncAutomation.HeadUnitKind =
        ContactsSyncAutomation.detect(appContext)

    override fun link(): PhoneBookLink = a9.link()

    override fun readContacts(): PhoneBookRead<PhoneContact> =
        if (kind() != ContactsSyncAutomation.HeadUnitKind.A9) {
            PhoneBookRead.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        } else {
            a9.readContacts()
        }

    override fun readCalls(): PhoneBookRead<PhoneCallLogEntry> =
        if (kind() != ContactsSyncAutomation.HeadUnitKind.A9) {
            PhoneBookRead.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        } else {
            a9.readCalls()
        }
}
