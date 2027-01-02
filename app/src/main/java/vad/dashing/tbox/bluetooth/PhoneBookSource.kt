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
    private val a10 = PhoneBookA10Client(
        apiProvider = { StockBluetoothBinder.a10Api(appContext) },
        deviceKey = PhoneCallStateRepository::connectedHeadsetClientKey,
    )

    override fun kind(): ContactsSyncAutomation.HeadUnitKind =
        ContactsSyncAutomation.detect(appContext)

    override fun link(): PhoneBookLink = when (kind()) {
        ContactsSyncAutomation.HeadUnitKind.A9 -> a9.link()
        ContactsSyncAutomation.HeadUnitKind.A10 -> a10.link()
        ContactsSyncAutomation.HeadUnitKind.UNKNOWN -> PhoneBookLink.Unavailable
    }

    override fun readContacts(): PhoneBookRead<PhoneContact> = when (kind()) {
        ContactsSyncAutomation.HeadUnitKind.A9 -> a9.readContacts()
        ContactsSyncAutomation.HeadUnitKind.A10 -> a10.readContacts()
        ContactsSyncAutomation.HeadUnitKind.UNKNOWN ->
            PhoneBookRead.Fail(PhoneBookFailReason.NOT_SUPPORTED)
    }

    override fun readCalls(): PhoneBookRead<PhoneCallLogEntry> =
        if (kind() != ContactsSyncAutomation.HeadUnitKind.A9) {
            PhoneBookRead.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        } else {
            a9.readCalls()
        }
}
