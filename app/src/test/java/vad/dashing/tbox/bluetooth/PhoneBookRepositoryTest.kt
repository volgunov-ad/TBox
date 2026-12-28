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
    fun a10_isNotSupportedWithoutReading() {
        val source = FakeSource()
        source.kind = ContactsSyncAutomation.HeadUnitKind.A10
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
        val contactReads = AtomicInteger(0)
        val syncCalls = AtomicInteger(0)

        override fun kind(): ContactsSyncAutomation.HeadUnitKind = kind
        override fun headsetConnected(): Boolean = connected && kind == ContactsSyncAutomation.HeadUnitKind.A9

        override fun readContacts(): PhoneBookRead<PhoneContact> {
            contactReads.incrementAndGet()
            blockReads?.await(2, TimeUnit.SECONDS)
            contactFail?.let { return PhoneBookRead.Fail(it) }
            return PhoneBookRead.Ok(contacts, 1L)
        }

        override fun readCalls(): PhoneBookRead<PhoneCallLogEntry> =
            PhoneBookRead.Ok(calls, 1L)
    }
}
