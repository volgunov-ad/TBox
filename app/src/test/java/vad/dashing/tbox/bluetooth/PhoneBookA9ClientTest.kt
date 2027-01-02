package vad.dashing.tbox.bluetooth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the reflection path against a stand-in with the method and field names seen on the A9 probe. */
class PhoneBookA9ClientTest {
    @Test
    fun readContacts_keepsNumberRowsAndDropsFullRepeats() {
        val api = FakeA9Api()
        api.book = listOf(
            FakeContact("Alpha", "100"),
            FakeContact("Alpha", "101"),
            FakeContact("Alpha", "100"),
            FakeContact(null, "102"),
        )
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertEquals(
            listOf(PhoneContact("Alpha", "100"), PhoneContact("Alpha", "101"), PhoneContact("", "102")),
            read.rows,
        )
        assertEquals(0, api.syncCalls)
    }

    @Test
    fun readContacts_reportsStateAndSizeMismatch() {
        assertEquals(PhoneBookFailReason.NO_PHONE, contactsFail(FakeA9Api().apply { hfp = false }))
        assertEquals(PhoneBookFailReason.NOT_READY, contactsFail(FakeA9Api().apply { downloaded = false }))
        assertEquals(PhoneBookFailReason.NOT_READY, contactsFail(FakeA9Api().apply { syncState = 1 }))
        assertEquals(PhoneBookFailReason.NOT_READY, contactsFail(FakeA9Api().apply { reportedSize = 7 }))
        val noService = PhoneBookA9Client({ error("no-service") }, { "" })
        assertEquals(PhoneBookFailReason.UNAVAILABLE, (noService.readContacts() as PhoneBookRead.Fail).reason)
        assertEquals(PhoneBookLink.Unavailable, noService.link())
    }

    @Test
    fun readCalls_mapsLongTimeAndTypes() {
        val api = FakeA9Api()
        api.log = listOf(
            FakeCallLog("Alpha", "100", 3, 1_798_494_180_000L),
            FakeCallLog(null, "101", 2, 1_798_494_100_000L),
        )
        val read = client(api).readCalls() as PhoneBookRead.Ok
        assertEquals(
            listOf(
                PhoneCallLogEntry("Alpha", "100", 3, 1_798_494_180_000L),
                PhoneCallLogEntry("", "101", 2, 1_798_494_100_000L),
            ),
            read.rows,
        )
        api.callsState = 1
        assertEquals(PhoneBookFailReason.NOT_READY, (client(api).readCalls() as PhoneBookRead.Fail).reason)
    }

    @Test
    fun link_marksEachListSeparately() {
        val api = FakeA9Api().apply { callsState = 1 }
        assertEquals(PhoneBookLink.Connected("phone", 1, PhoneBookLink.NOT_READY), client(api).link())
        api.hfp = false
        assertEquals(PhoneBookLink.NoPhone, client(api).link())
    }

    @Test
    fun sync_succeedsOnlyAfterVisibleReload() {
        val api = FakeA9Api()
        // The sequence recorded on 29.12.2026: -1 with an empty list, then loading, then done.
        api.reload = ArrayDeque(listOf(-1, 1, 2))
        val ok = sync(api)
        assertTrue(ok.message, ok.success)
        assertEquals(1, api.syncCalls)

        val unchanged = sync(FakeA9Api())
        assertFalse(unchanged.success)
        assertTrue(unchanged.message.contains("a9-timeout"))
    }

    @Test
    fun sync_withoutPhoneOrWhenRefusedFails() {
        val noPhone = FakeA9Api().apply { hfp = false }
        assertTrue(sync(noPhone).message.contains("a9-no-phone"))
        assertEquals(0, noPhone.syncCalls)
        assertTrue(sync(FakeA9Api().apply { accept = false }).message.contains("a9-setAutoSyncPhoneBook"))
    }

    private fun sync(api: FakeA9Api) = runBlocking {
        ContactsSyncA9InProcess.sync(waitMs = 100L, pollMs = 1L) { api }
    }

    private fun client(api: FakeA9Api) = PhoneBookA9Client({ api }, { "phone" })

    private fun contactsFail(api: FakeA9Api) = (client(api).readContacts() as PhoneBookRead.Fail).reason

    class FakeContact(@JvmField val contactName: String?, @JvmField val phoneNumber: String)

    class FakeCallLog(
        @JvmField val callLogName: String?,
        @JvmField val phoneNumber: String,
        @JvmField val callLogType: Int,
        @JvmField val phoneTime: Long,
    )

    @Suppress("unused")
    class FakeA9Api {
        var hfp = true
        var downloaded = true
        var syncState = 2
        var callsState = 2
        var accept = true
        var reportedSize: Int? = null
        var book = listOf(FakeContact("Alpha", "100"))
        var log = listOf(FakeCallLog("Alpha", "100", 1, 1L))
        var reload = ArrayDeque<Int>()
        var syncCalls = 0

        fun isHeadsetClientConnected(): Boolean = hfp
        fun isPhoneBookDownloaded(): Boolean = downloaded
        fun getPhoneContactSyncState(): Int = syncState
        fun getCallLogsSyncState(): Int = callsState
        fun getContactSize(): Int {
            if (syncCalls > 0) {
                reload.removeFirstOrNull()?.let {
                    syncState = it
                    downloaded = it == 2
                }
            }
            return if (downloaded) reportedSize ?: book.size else 0
        }
        fun getContacts(): List<FakeContact> = book
        fun getCallLogSize(): Int = log.size
        fun getCallLogs(): List<FakeCallLog> = log
        fun setAutoSyncPhoneBook(enabled: Boolean): Boolean {
            if (enabled) syncCalls++
            return accept
        }
    }
}
