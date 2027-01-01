package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the reflection path against a stand-in with the A10 index methods. */
class PhoneBookA10ClientTest {
    @Test
    fun readContacts_indexStartsAtZeroAndKeepsOneRowPerCard() {
        val api = FakeA10Api()
        api.book = listOf(
            FakeA10Contact("Alpha", listOf("100", "101")),
            FakeA10Contact(null, listOf("102")),
            FakeA10Contact("Alpha", listOf("100")),
        )
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertEquals(
            listOf(
                PhoneContact("Alpha", "100"),
                PhoneContact("Alpha", "101"),
                PhoneContact("", "102"),
            ),
            read.rows,
        )
        assertEquals(0, api.downloadCalls)
        assertEquals(listOf(0, 1, 2), api.nameIndexes)
    }

    @Test
    fun readContacts_fallsBackToPrimaryNumberWithoutCardMethods() {
        val api = FakeA10ApiWithoutCards()
        api.book = listOf(FakeA10Contact("Alpha", listOf("100", "101")))
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertEquals(listOf(PhoneContact("Alpha", "100")), read.rows)
        assertEquals(0, api.downloadCalls)
    }

    @Test
    fun readContacts_reportsStateAndSizeMismatch() {
        assertEquals(PhoneBookFailReason.NO_PHONE, contactsFail(FakeA10Api().apply { conn = 0 }))
        assertEquals(
            PhoneBookFailReason.NOT_READY,
            contactsFail(FakeA10Api().apply { state = ContactsSyncLogic.A10_STATE_FINISHED }),
        )
        assertEquals(
            PhoneBookFailReason.NOT_READY,
            contactsFail(
                FakeA10Api().apply {
                    state = ContactsSyncLogic.A10_STATE_FINISHED
                    book = emptyList()
                },
            ),
        )
        assertEquals(
            PhoneBookFailReason.UNAVAILABLE,
            contactsFail(FakeA10Api().apply { reportedSize = 7 }),
        )
        val changing = FakeA10Api().apply { growDuringRead = true }
        assertEquals(PhoneBookFailReason.NOT_READY, contactsFail(changing))
        val noService = PhoneBookA10Client({ error("no-service") }, { "" })
        assertEquals(PhoneBookFailReason.UNAVAILABLE, (noService.readContacts() as PhoneBookRead.Fail).reason)
        assertEquals(PhoneBookLink.Unavailable, noService.link())
    }

    @Test
    fun readContacts_failingCardCallKeepsPrimaryNumbers() {
        val api = FakeA10Api()
        api.book = listOf(
            FakeA10Contact("Alpha", listOf("100", "101")),
            FakeA10Contact("Beta", listOf("200")),
        )
        api.cardNumber = { _, _ -> error("card") }
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertEquals(listOf(PhoneContact("Alpha", "100"), PhoneContact("Beta", "200")), read.rows)
    }

    @Test
    fun readContacts_blankCardDoesNotReplacePrimaryNumber() {
        val api = FakeA10Api()
        api.book = listOf(FakeA10Contact("Alpha", listOf("100", "101")))
        api.cardNumber = { index, card -> if (card == 0) null else api.book[index].numbers[card] }
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertEquals(listOf(PhoneContact("Alpha", "100"), PhoneContact("Alpha", "101")), read.rows)
    }

    @Test
    fun readContacts_reloadDuringReadIsNotReady() {
        val api = FakeA10Api()
        api.book = listOf(FakeA10Contact("Alpha", listOf("100")), FakeA10Contact("Beta", listOf("200")))
        api.onName = { index ->
            if (index == 1) {
                api.book = emptyList()
                api.state = ContactsSyncLogic.A10_STATE_LOADING
            }
        }
        assertEquals(PhoneBookFailReason.NOT_READY, contactsFail(api))
    }

    @Test
    fun savedEmptyBook_isReady() {
        val api = FakeA10Api().apply { book = emptyList() }
        val read = client(api).readContacts() as PhoneBookRead.Ok
        assertTrue(read.rows.isEmpty())
        assertEquals(PhoneBookLink.Connected("phone", 0, PhoneBookLink.NOT_READY), client(api).link())
    }

    @Test
    fun link_marksCallsNotReady() {
        val api = FakeA10Api()
        assertEquals(PhoneBookLink.Connected("phone", 1, PhoneBookLink.NOT_READY), client(api).link())
        api.state = ContactsSyncLogic.A10_STATE_FINISHED
        assertEquals(
            PhoneBookLink.Connected("phone", PhoneBookLink.NOT_READY, PhoneBookLink.NOT_READY),
            client(api).link(),
        )
        api.conn = 0
        assertEquals(PhoneBookLink.NoPhone, client(api).link())
    }

    @Test
    fun readContacts_doesNotStartDownload() {
        val api = FakeA10Api()
        client(api).readContacts()
        client(api).link()
        assertEquals(0, api.downloadCalls)
        assertFalse(api.startDownloadCalled)
    }

    private fun client(api: Any) = PhoneBookA10Client({ api }, { "phone" })

    private fun contactsFail(api: Any) = (client(api).readContacts() as PhoneBookRead.Fail).reason

    class FakeA10Contact(val name: String?, val numbers: List<String>)

    @Suppress("unused")
    class FakeA10Api {
        var conn = ContactsSyncLogic.A10_CONN_CONNECTED
        var state = ContactsSyncLogic.A10_STATE_SAVED
        var reportedSize: Int? = null
        var growDuringRead = false
        var book = listOf(FakeA10Contact("Alpha", listOf("100")))
        var downloadCalls = 0
        var startDownloadCalled = false
        val nameIndexes = mutableListOf<Int>()
        var onName: (Int) -> Unit = {}
        var cardNumber: (Int, Int) -> String? = { index, card -> book[index].numbers[card] }

        fun getConnState(): Int = conn
        fun getDownloadState(): Int = state
        fun getContactListTotal(): Int = reportedSize ?: book.size
        fun getContactName(index: Int): String? {
            nameIndexes.add(index)
            onName(index)
            if (growDuringRead) reportedSize = book.size + 1
            return book[index].name
        }
        fun getContactNumber(index: Int): String = book[index].numbers.first()
        fun getContactCardNumberTotal(index: Int): Int = book[index].numbers.size
        fun getContactCardNumber(index: Int, card: Int): String? = cardNumber(index, card)
        fun startDownload(type: Int) {
            downloadCalls++
            startDownloadCalled = true
        }
    }

    @Suppress("unused")
    class FakeA10ApiWithoutCards {
        var conn = ContactsSyncLogic.A10_CONN_CONNECTED
        var state = ContactsSyncLogic.A10_STATE_SAVED
        var book = listOf(FakeA10Contact("Alpha", listOf("100", "101")))
        var downloadCalls = 0

        fun getConnState(): Int = conn
        fun getDownloadState(): Int = state
        fun getContactListTotal(): Int = book.size
        fun getContactName(index: Int): String? = book[index].name
        fun getContactNumber(index: Int): String = book[index].numbers.first()
        fun startDownload(type: Int) {
            downloadCalls++
        }
    }
}
