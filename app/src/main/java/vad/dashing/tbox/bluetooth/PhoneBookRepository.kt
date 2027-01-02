package vad.dashing.tbox.bluetooth

import vad.dashing.tbox.TboxRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory phone-book cache. Nothing is written to disk.
 * Every stock-service call runs on one worker thread, so a stuck service costs a caller at most
 * [waitMs]. Parallel callers share one check. Cached rows are served only while the service still
 * reports the same phone and the same row count. A result started before [invalidate] is dropped.
 */
class PhoneBookRepository(
    private val source: PhoneBookSource,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val contactsTtlMs: Long = CONTACTS_TTL_MS,
    private val callsTtlMs: Long = CALLS_TTL_MS,
    private val missRefreshMs: Long = MISS_REFRESH_MS,
    private val waitMs: Long = WAIT_MS,
    private val failHoldMs: Long = FAIL_HOLD_MS,
    private val syncGeneration: () -> Long = { ContactsSyncAutomation.syncGeneration() },
    private val log: (String) -> Unit = { message ->
        TboxRepository.addLog("INFO", "PhoneBook", message)
    },
) {
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "phone-book-read").apply { isDaemon = true }
    }
    private val generation = AtomicLong(0)
    private val contactsReads = AtomicInteger(0)
    private val callsReads = AtomicInteger(0)

    @Volatile
    private var contactsCache: Cached<PhoneContact>? = null

    @Volatile
    private var callsCache: Cached<PhoneCallLogEntry>? = null

    @Volatile
    private var contactsFail: FailHold? = null

    @Volatile
    private var callsFail: FailHold? = null

    @Volatile
    private var contactsFlight: Flight<PhoneContact>? = null

    @Volatile
    private var callsFlight: Flight<PhoneCallLogEntry>? = null

    @Volatile
    private var seenSyncGeneration: Long = syncGeneration()

    /** Worker thread only. */
    private var seenDeviceKey: String? = null

    fun contactsReadCount(): Int = contactsReads.get()
    fun callsReadCount(): Int = callsReads.get()

    fun invalidate() {
        synchronized(lock) {
            generation.incrementAndGet()
            forget()
        }
    }

    /** Drops rows without making finished checks stale: two waiting callers would restart each other. */
    private fun forget() {
        synchronized(lock) {
            contactsCache = null
            callsCache = null
            contactsFail = null
            callsFail = null
        }
    }

    fun clear() {
        invalidate()
    }

    fun contacts(): PhoneBookSnapshot<PhoneContact> = snapshot(Kind.CONTACTS)

    fun calls(): PhoneBookSnapshot<PhoneCallLogEntry> = snapshot(Kind.CALLS)

    fun lookup(query: String, limit: Int): PhoneBookLookupSnapshot {
        val first = contacts()
        if (first !is PhoneBookSnapshot.Ok) {
            return PhoneBookLookupSnapshot.Fail(first as PhoneBookSnapshot.Fail)
        }
        val (matches, total) = PhoneBookLookup.search(first.rows, query, limit)
        if (matches.isNotEmpty()) {
            return PhoneBookLookupSnapshot.Ok(matches, total, first.readAtEpochMs)
        }
        val age = clock() - first.readAtEpochMs
        if (age < missRefreshMs) {
            return PhoneBookLookupSnapshot.Ok(emptyList(), 0, first.readAtEpochMs)
        }
        invalidateContactsOnly()
        val second = contacts()
        if (second !is PhoneBookSnapshot.Ok) {
            return PhoneBookLookupSnapshot.Fail(second as PhoneBookSnapshot.Fail)
        }
        val again = PhoneBookLookup.search(second.rows, query, limit)
        return PhoneBookLookupSnapshot.Ok(again.first, again.second, second.readAtEpochMs)
    }

    private fun invalidateContactsOnly() {
        synchronized(lock) {
            generation.incrementAndGet()
            contactsCache = null
            contactsFail = null
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> snapshot(kind: Kind): PhoneBookSnapshot<T> {
        val hu = source.kind()
        if (hu != ContactsSyncAutomation.HeadUnitKind.A9 &&
            hu != ContactsSyncAutomation.HeadUnitKind.A10
        ) {
            return PhoneBookSnapshot.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        }
        if (kind == Kind.CALLS && hu != ContactsSyncAutomation.HeadUnitKind.A9) {
            return PhoneBookSnapshot.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        }
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMs)
        while (true) {
            val flight = startOrJoin<T>(kind)
            if (!flight.await(deadline - System.nanoTime())) {
                return PhoneBookSnapshot.Fail(PhoneBookFailReason.LOADING)
            }
            if (flight.generation != generation.get()) continue
            return when (val result = flight.result) {
                is PhoneBookRead.Ok -> PhoneBookSnapshot.Ok(result.rows, result.readAtEpochMs)
                is PhoneBookRead.Fail -> PhoneBookSnapshot.Fail(result.reason)
                null -> PhoneBookSnapshot.Fail(PhoneBookFailReason.UNAVAILABLE)
            }
        }
    }

    private fun noteSync() {
        val current = syncGeneration()
        if (current != seenSyncGeneration) {
            seenSyncGeneration = current
            invalidate()
        }
    }

    private fun cachedFresh(kind: Kind, link: PhoneBookLink.Connected): PhoneBookRead.Ok<*>? {
        val cached: Cached<*>
        val ttl: Long
        when (kind) {
            Kind.CONTACTS -> {
                cached = contactsCache ?: return null
                ttl = contactsTtlMs
            }
            Kind.CALLS -> {
                cached = callsCache ?: return null
                ttl = callsTtlMs
            }
        }
        if (cached.mark != markOf(kind, link)) return null
        if (clock() - cached.readAtEpochMs !in 0..ttl) return null
        return PhoneBookRead.Ok(cached.rows, cached.readAtEpochMs)
    }

    private fun heldFail(kind: Kind): PhoneBookFailReason? {
        val hold = when (kind) {
            Kind.CONTACTS -> contactsFail
            Kind.CALLS -> callsFail
        } ?: return null
        return hold.reason.takeIf { clock() - hold.atEpochMs in 0..failHoldMs }
    }

    private fun markOf(kind: Kind, link: PhoneBookLink.Connected): Int = when (kind) {
        Kind.CONTACTS -> link.contactsMark
        Kind.CALLS -> link.callsMark
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> startOrJoin(kind: Kind): Flight<T> {
        synchronized(lock) {
            when (kind) {
                Kind.CONTACTS -> {
                    contactsFlight?.let { return it as Flight<T> }
                    val flight = Flight<PhoneContact>()
                    contactsFlight = flight
                    executor.execute { runCheck(Kind.CONTACTS, flight) }
                    return flight as Flight<T>
                }
                Kind.CALLS -> {
                    callsFlight?.let { return it as Flight<T> }
                    val flight = Flight<PhoneCallLogEntry>()
                    callsFlight = flight
                    executor.execute { runCheck(Kind.CALLS, flight) }
                    return flight as Flight<T>
                }
            }
        }
    }

    private fun runCheck(kind: Kind, flight: Flight<*>) {
        flight.generation = generation.get()
        val outcome = try {
            check(kind, flight)
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
        synchronized(lock) {
            when (kind) {
                Kind.CONTACTS -> contactsFlight = null
                Kind.CALLS -> callsFlight = null
            }
        }
        @Suppress("UNCHECKED_CAST")
        (flight as Flight<Any>).complete(outcome as PhoneBookRead<Any>)
    }

    private fun check(kind: Kind, flight: Flight<*>): PhoneBookRead<*> {
        noteSync()
        val link = source.link()
        if (link is PhoneBookLink.Connected) {
            if (link.deviceKey != seenDeviceKey) {
                seenDeviceKey = link.deviceKey
                forget()
            }
        } else {
            forget()
        }
        flight.generation = generation.get()
        when (link) {
            PhoneBookLink.NoPhone -> return PhoneBookRead.Fail(PhoneBookFailReason.NO_PHONE)
            PhoneBookLink.Unavailable -> return PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
            is PhoneBookLink.Connected -> Unit
        }
        cachedFresh(kind, link)?.let { return it }
        heldFail(kind)?.let { return PhoneBookRead.Fail(it) }
        return readAndStore(kind, flight, link)
    }

    private fun readAndStore(
        kind: Kind,
        flight: Flight<*>,
        link: PhoneBookLink.Connected,
    ): PhoneBookRead<*> {
        val started = System.nanoTime()
        var read: PhoneBookRead<*> = try {
            when (kind) {
                Kind.CONTACTS -> {
                    contactsReads.incrementAndGet()
                    source.readContacts()
                }
                Kind.CALLS -> {
                    callsReads.incrementAndGet()
                    source.readCalls()
                }
            }
        } catch (_: Throwable) {
            PhoneBookRead.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
        if (read is PhoneBookRead.Ok && (source.link() as? PhoneBookLink.Connected)?.deviceKey != link.deviceKey) {
            read = PhoneBookRead.Fail(PhoneBookFailReason.NOT_READY)
        }
        val durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        noteSync()
        synchronized(lock) {
            if (flight.generation == generation.get()) store(kind, read, markOf(kind, link))
        }
        val rows = (read as? PhoneBookRead.Ok<*>)?.rows?.size ?: 0
        val outcome = when (read) {
            is PhoneBookRead.Ok -> "ok"
            is PhoneBookRead.Fail -> read.reason.name.lowercase()
        }
        log("${kind.name.lowercase()} $outcome rows=$rows durationMs=$durationMs")
        return read
    }

    @Suppress("UNCHECKED_CAST")
    private fun store(kind: Kind, read: PhoneBookRead<*>, mark: Int) {
        // NO_PHONE and NOT_READY come from cheap state calls and must clear as soon as the state does.
        val hold = (read as? PhoneBookRead.Fail)
            ?.takeIf { it.reason == PhoneBookFailReason.UNAVAILABLE }
            ?.let { FailHold(it.reason, clock()) }
        val ok = read as? PhoneBookRead.Ok<*>
        when (kind) {
            Kind.CONTACTS -> {
                contactsFail = hold
                contactsCache = ok?.let { Cached(it.rows as List<PhoneContact>, it.readAtEpochMs, mark) }
            }
            Kind.CALLS -> {
                callsFail = hold
                callsCache = ok?.let { Cached(it.rows as List<PhoneCallLogEntry>, it.readAtEpochMs, mark) }
            }
        }
    }

    private data class Cached<T>(val rows: List<T>, val readAtEpochMs: Long, val mark: Int)
    private data class FailHold(val reason: PhoneBookFailReason, val atEpochMs: Long)

    private class Flight<T> {
        /** Set by the worker before [complete]. */
        @Volatile
        var generation: Long = -1L

        @Volatile
        var result: PhoneBookRead<T>? = null
            private set
        private val done = CountDownLatch(1)

        fun complete(value: PhoneBookRead<T>) {
            result = value
            done.countDown()
        }

        fun await(timeoutNs: Long): Boolean =
            done.await(timeoutNs, TimeUnit.NANOSECONDS)
    }

    private enum class Kind { CONTACTS, CALLS }

    companion object {
        const val CONTACTS_TTL_MS = 10L * 60L * 1000L
        const val CALLS_TTL_MS = 30_000L
        const val MISS_REFRESH_MS = 2L * 60L * 1000L
        const val WAIT_MS = 8_000L
        const val FAIL_HOLD_MS = 10_000L
    }
}

sealed class PhoneBookSnapshot<out T> {
    data class Ok<T>(val rows: List<T>, val readAtEpochMs: Long) : PhoneBookSnapshot<T>()
    data class Fail(val reason: PhoneBookFailReason) : PhoneBookSnapshot<Nothing>() {
        val loading: Boolean get() = reason == PhoneBookFailReason.LOADING
    }
}

sealed class PhoneBookLookupSnapshot {
    data class Ok(
        val matches: List<PhoneLookupMatch>,
        val total: Int,
        val readAtEpochMs: Long,
    ) : PhoneBookLookupSnapshot()

    data class Fail(val fail: PhoneBookSnapshot.Fail) : PhoneBookLookupSnapshot()
}
