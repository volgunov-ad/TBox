package vad.dashing.tbox.bluetooth

import android.content.Context

interface PhoneBookSource {
    fun kind(): ContactsSyncAutomation.HeadUnitKind
    fun headsetConnected(): Boolean
    fun readContacts(): PhoneBookRead<PhoneContact>
    fun readCalls(): PhoneBookRead<PhoneCallLogEntry>
}

class LivePhoneBookSource(
    context: Context,
) : PhoneBookSource {
    private val appContext = context.applicationContext
    private val a9 = PhoneBookA9Client(appContext)

    override fun kind(): ContactsSyncAutomation.HeadUnitKind =
        ContactsSyncAutomation.detect(appContext)

    override fun headsetConnected(): Boolean =
        kind() == ContactsSyncAutomation.HeadUnitKind.A9 && a9.headsetConnected()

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
