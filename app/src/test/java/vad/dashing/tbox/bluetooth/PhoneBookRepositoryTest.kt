package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class PhoneBookRepositoryTest {
    @Test
    fun parallelContacts_shareOneRead() {
        val source = FakeSource()
        source.blockReads = CountDownLatch(1)
        val repo = repository(source)
        val started = CountDownLatch(2)
        val threads = List(2) {
            Thread {
                started.countDown()
                repo.contacts()
            }.apply { start() }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        Thread.sleep(50)
        source.blockReads?.countDown()
        threads.forEach { it.join(2_000) }
        assertEquals(1, source.contactReads.get())
        repo.clear()
    }

    @Test
    fun cache_honorsTtlAndSyncGeneration() {
        val source = FakeSource()
        val now = AtomicLong(1_000L)
        val sync = AtomicLong(0L)
        val repo = repository(source, clock = { now.get() }, syncGeneration = { sync.get() })
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
        assertEquals(1, source.contactReads.get())
        now.addAndGet(1_000L)
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
        assertEquals(1, source.contactReads.get())
        now.addAndGet(PhoneBookRepository.CONTACTS_TTL_MS + 1)
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
        assertEquals(2, source.contactReads.get())
        sync.incrementAndGet()
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
        assertEquals(3, source.contactReads.get())
        repo.clear()
    }

    @Test
    fun disconnect_clearsCacheAndDoesNotReturnOldRows() {
        val source = FakeSource()
        val repo = repository(source)
        val first = repo.contacts() as PhoneBookSnapshot.Ok
        assertEquals(2, first.rows.size)
        source.connected = false
        val second = repo.contacts()
        assertTrue(second is PhoneBookSnapshot.Fail)
        assertEquals(PhoneBookFailReason.NO_PHONE, (second as PhoneBookSnapshot.Fail).reason)
        source.connected = true
        source.contacts = listOf(PhoneContact("Other", "200"))
        val third = repo.contacts() as PhoneBookSnapshot.Ok
        assertEquals("200", third.rows.single().number)
        repo.clear()
    }

    @Test
    fun phoneSwap_betweenRequestsDoesNotServePreviousPhone() {
        val source = FakeSource()
        val repo = repository(source, clock = { 1L })
        repo.contacts()
        source.device = "phone-b"
        source.contacts = listOf(PhoneContact("Other", "200"), PhoneContact("Next", "201"))
        val rows = (repo.contacts() as PhoneBookSnapshot.Ok).rows
        assertEquals(listOf("200", "201"), rows.map { it.number })
        assertEquals(2, source.contactReads.get())
    }

    @Test
    fun phoneSwap_duringReadIsNotReady() {
        val source = FakeSource()
        source.onRead = { source.device = "phone-b" }
        val result = repository(source).contacts() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.NOT_READY, result.reason)
    }

    @Test
    fun rowCountChange_dropsCachedRows() {
        val source = FakeSource()
        val repo = repository(source, clock = { 1L })
        repo.contacts()
        source.contacts = source.contacts + PhoneContact("Gamma", "102")
        assertEquals(3, (repo.contacts() as PhoneBookSnapshot.Ok).rows.size)
    }

    @Test
    fun missingService_isUnavailableNotDisconnected() {
        val source = FakeSource().apply { serviceMissing = true }
        val result = repository(source).contacts() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.UNAVAILABLE, result.reason)
        assertEquals(0, source.contactReads.get())
    }

    @Test
    fun stuckServiceState_returnsLoadingInsteadOfHanging() {
        val source = FakeSource().apply { blockLink = CountDownLatch(1) }
        val result = repository(source, waitMs = 30L).contacts() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.LOADING, result.reason)
        source.blockLink?.countDown()
    }

    @Test
    fun notReady_isRetriedOnNextRequest() {
        val source = FakeSource().apply { contactFail = PhoneBookFailReason.NOT_READY }
        val repo = repository(source, clock = { 1L })
        assertTrue(repo.contacts() is PhoneBookSnapshot.Fail)
        source.contactFail = null
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
    }

    @Test
    fun syncFinishedDuringRead_isReadAgain() {
        val source = FakeSource()
        val sync = AtomicLong(0L)
        source.onRead = { if (source.contactReads.get() == 1) sync.incrementAndGet() }
        val repo = repository(source, syncGeneration = { sync.get() })
        assertTrue(repo.contacts() is PhoneBookSnapshot.Ok)
        assertEquals(2, source.contactReads.get())
    }

    @Test
    fun failedRead_isHeldWithoutRetry() {
        val source = FakeSource()
        source.contactFail = PhoneBookFailReason.UNAVAILABLE
        val now = AtomicLong(5_000L)
        val repo = repository(source, clock = { now.get() })
        val first = repo.contacts() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.UNAVAILABLE, first.reason)
        assertEquals(1, source.contactReads.get())
        now.addAndGet(1_000L)
        repo.contacts()
        assertEquals(1, source.contactReads.get())
        now.addAndGet(PhoneBookRepository.FAIL_HOLD_MS + 1)
        repo.contacts()
        assertEquals(2, source.contactReads.get())
        repo.clear()
    }

    @Test
    fun waitTimeout_returnsLoading() {
        val source = FakeSource()
        source.blockReads = CountDownLatch(1)
        val repo = repository(source, waitMs = 30L)
        val result = repo.contacts()
        assertTrue(result is PhoneBookSnapshot.Fail)
        assertEquals(PhoneBookFailReason.LOADING, (result as PhoneBookSnapshot.Fail).reason)
        source.blockReads?.countDown()
        repo.clear()
    }

    @Test
    fun lookupMiss_rereadsAfterTwoMinutes() {
        val source = FakeSource()
        val now = AtomicLong(10_000L)
        val repo = repository(source, clock = { now.get() })
        val miss = repo.lookup("nobody", 5) as PhoneBookLookupSnapshot.Ok
        assertEquals(0, miss.total)
        assertEquals(1, source.contactReads.get())
        now.addAndGet(PhoneBookRepository.MISS_REFRESH_MS + 1)
        source.contacts = source.contacts + PhoneContact("Nobody Here", "300")
        val hit = repo.lookup("nobody", 5) as PhoneBookLookupSnapshot.Ok
        assertEquals(1, hit.total)
        assertEquals(2, source.contactReads.get())
        repo.clear()
    }

    @Test
    fun a10_readsContactsAndLookupWithoutCalls() {
        val source = FakeSource()
        source.kind = ContactsSyncAutomation.HeadUnitKind.A10
        val repo = repository(source)
        val contacts = repo.contacts() as PhoneBookSnapshot.Ok
        assertEquals(2, contacts.rows.size)
        assertEquals(1, source.contactReads.get())
        val lookup = repo.lookup("alpha", 5) as PhoneBookLookupSnapshot.Ok
        assertEquals(1, lookup.total)
        val calls = repo.calls() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.NOT_SUPPORTED, calls.reason)
        assertEquals(0, source.callReads.get())
        repo.clear()
    }

    @Test
    fun unknownHeadUnit_isNotSupportedWithoutReading() {
        val source = FakeSource()
        source.kind = ContactsSyncAutomation.HeadUnitKind.UNKNOWN
        val repo = repository(source)
        val result = repo.contacts() as PhoneBookSnapshot.Fail
        assertEquals(PhoneBookFailReason.NOT_SUPPORTED, result.reason)
        assertEquals(0, source.contactReads.get())
        repo.clear()
    }

    @Test
    fun logs_neverContainNamesOrNumbers() {
        val source = FakeSource()
        val lines = mutableListOf<String>()
        val repo = PhoneBookRepository(
            source = source,
            log = { lines.add(it) },
        )
        repo.contacts()
        repo.calls()
        repo.lookup("alpha", 5)
        val joined = lines.joinToString("\n")
        assertFalse(joined.contains("Alpha"))
        assertFalse(joined.contains("100"))
        assertTrue(joined.contains("rows="))
        repo.clear()
    }

    @Test
    fun reads_doNotStartSync() {
        val source = FakeSource()
        val repo = repository(source)
        repo.contacts()
        repo.calls()
        repo.lookup("alpha", 5)
        assertEquals(0, source.syncCalls.get())
        repo.clear()
    }

    private fun repository(
        source: FakeSource,
        clock: () -> Long = { System.currentTimeMillis() },
        waitMs: Long = PhoneBookRepository.WAIT_MS,
        syncGeneration: () -> Long = { 0L },
    ) = PhoneBookRepository(
        source = source,
        clock = clock,
        waitMs = waitMs,
        syncGeneration = syncGeneration,
        log = {},
    )

    private class FakeSource : PhoneBookSource {
        var kind = ContactsSyncAutomation.HeadUnitKind.A9
        var connected = true
        var contacts = listOf(
            PhoneContact("Alpha", "100"),
            PhoneContact("Beta", "101"),
        )
        var calls = listOf(PhoneCallLogEntry("Alpha", "100", 1, 20L))
        var contactFail: PhoneBookFailReason? = null
        var blockReads: CountDownLatch? = null
        var blockLink: CountDownLatch? = null
        var serviceMissing = false
        @Volatile
        var device = "phone-a"
        var onRead: () -> Unit = {}
        val contactReads = AtomicInteger(0)
        val callReads = AtomicInteger(0)
        val syncCalls = AtomicInteger(0)

        override fun kind(): ContactsSyncAutomation.HeadUnitKind = kind
        override fun link(): PhoneBookLink {
            blockLink?.await(2, TimeUnit.SECONDS)
            return when {
                serviceMissing -> PhoneBookLink.Unavailable
                !connected -> PhoneBookLink.NoPhone
                else -> PhoneBookLink.Connected(device, contacts.size, calls.size)
            }
        }

        override fun readContacts(): PhoneBookRead<PhoneContact> {
            contactReads.incrementAndGet()
            blockReads?.await(2, TimeUnit.SECONDS)
            onRead()
            contactFail?.let { return PhoneBookRead.Fail(it) }
            return PhoneBookRead.Ok(contacts, 1L)
        }

        override fun readCalls(): PhoneBookRead<PhoneCallLogEntry> {
            callReads.incrementAndGet()
            return PhoneBookRead.Ok(calls, 1L)
        }
    }
}
