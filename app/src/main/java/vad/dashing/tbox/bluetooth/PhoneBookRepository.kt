package vad.dashing.tbox.bluetooth

import vad.dashing.tbox.TboxRepository
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory phone-book cache. Nothing is written to disk.
 * Parallel callers share one read. A result started before [invalidate] is dropped.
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

    fun contactsReadCount(): Int = contactsReads.get()
    fun callsReadCount(): Int = callsReads.get()

    fun invalidate() {
        synchronized(lock) {
            generation.incrementAndGet()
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
        noteSync()
        val head = source.kind()
        if (head != ContactsSyncAutomation.HeadUnitKind.A9) {
            return PhoneBookSnapshot.Fail(PhoneBookFailReason.NOT_SUPPORTED)
        }
        if (!source.headsetConnected()) {
            invalidate()
            return PhoneBookSnapshot.Fail(PhoneBookFailReason.NO_PHONE)
        }
        cachedFresh(kind)?.let { return it as PhoneBookSnapshot<T> }
        heldFail(kind)?.let { return PhoneBookSnapshot.Fail(it) }
        val flight = startOrJoin<T>(kind)
        val finished = flight.await(waitMs)
        if (!finished) {
            return PhoneBookSnapshot.Fail(PhoneBookFailReason.LOADING)
        }
        val result = flight.result
        if (flight.generation != generation.get()) {
            return snapshot(kind)
        }
        return when (result) {
            is PhoneBookRead.Ok -> PhoneBookSnapshot.Ok(result.rows as List<T>, result.readAtEpochMs)
            is PhoneBookRead.Fail -> PhoneBookSnapshot.Fail(result.reason)
            null -> PhoneBookSnapshot.Fail(PhoneBookFailReason.UNAVAILABLE)
        }
    }

    private fun noteSync() {
        val current = syncGeneration()
        if (current != seenSyncGeneration) {
            seenSyncGeneration = current
            invalidate()
        }
    }

    private fun cachedFresh(kind: Kind): PhoneBookSnapshot.Ok<*>? {
        val now = clock()
        return when (kind) {
            Kind.CONTACTS -> contactsCache?.takeIf { now - it.readAtEpochMs <= contactsTtlMs }
                ?.let { PhoneBookSnapshot.Ok(it.rows, it.readAtEpochMs) }
            Kind.CALLS -> callsCache?.takeIf { now - it.readAtEpochMs <= callsTtlMs }
                ?.let { PhoneBookSnapshot.Ok(it.rows, it.readAtEpochMs) }
        }
    }

    private fun heldFail(kind: Kind): PhoneBookFailReason? {
        val hold = when (kind) {
            Kind.CONTACTS -> contactsFail
            Kind.CALLS -> callsFail
        } ?: return null
        if (clock() - hold.atEpochMs > failHoldMs) return null
        return hold.reason
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> startOrJoin(kind: Kind): Flight<T> {
        synchronized(lock) {
            when (kind) {
                Kind.CONTACTS -> {
                    contactsFlight?.let { return it as Flight<T> }
                    val flight = Flight<PhoneContact>(generation.get())
                    contactsFlight = flight
                    executor.execute { runRead(Kind.CONTACTS, flight) }
                    return flight as Flight<T>
                }
                Kind.CALLS -> {
                    callsFlight?.let { return it as Flight<T> }
                    val flight = Flight<PhoneCallLogEntry>(generation.get())
                    callsFlight = flight
                    executor.execute { runRead(Kind.CALLS, flight) }
                    return flight as Flight<T>
                }
            }
        }
    }

    private fun runRead(kind: Kind, flight: Flight<*>) {
        val started = clock()
        val read: PhoneBookRead<*> = try {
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
        val duration = clock() - started
        synchronized(lock) {
            val currentGen = generation.get()
            val stale = flight.generation != currentGen
            when (kind) {
                Kind.CONTACTS -> contactsFlight = null
                Kind.CALLS -> callsFlight = null
            }
            if (!stale) {
                when (read) {
                    is PhoneBookRead.Ok -> {
                        when (kind) {
                            Kind.CONTACTS -> {
                                contactsCache = Cached(read.rows as List<PhoneContact>, read.readAtEpochMs)
                                contactsFail = null
                            }
                            Kind.CALLS -> {
                                callsCache = Cached(read.rows as List<PhoneCallLogEntry>, read.readAtEpochMs)
                                callsFail = null
                            }
                        }
                    }
                    is PhoneBookRead.Fail -> {
                        val hold = FailHold(read.reason, clock())
                        when (kind) {
                            Kind.CONTACTS -> {
                                contactsFail = hold
                                if (read.reason == PhoneBookFailReason.NO_PHONE) {
                                    contactsCache = null
                                    callsCache = null
                                }
                            }
                            Kind.CALLS -> {
                                callsFail = hold
                                if (read.reason == PhoneBookFailReason.NO_PHONE) {
                                    contactsCache = null
                                    callsCache = null
                                }
                            }
                        }
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            (flight as Flight<Any>).complete(read as PhoneBookRead<Any>)
        }
        val rows = (read as? PhoneBookRead.Ok<*>)?.rows?.size ?: 0
        val outcome = when (read) {
            is PhoneBookRead.Ok -> "ok"
            is PhoneBookRead.Fail -> read.reason.name.lowercase()
        }
        log("${kind.name.lowercase()} $outcome rows=$rows durationMs=$duration")
    }

    private data class Cached<T>(val rows: List<T>, val readAtEpochMs: Long)
    private data class FailHold(val reason: PhoneBookFailReason, val atEpochMs: Long)

    private class Flight<T>(val generation: Long) {
        @Volatile
        var result: PhoneBookRead<T>? = null
            private set
        private val done = java.util.concurrent.CountDownLatch(1)

        fun complete(value: PhoneBookRead<T>) {
            result = value
            done.countDown()
        }

        fun await(timeoutMs: Long): Boolean =
            done.await(timeoutMs, TimeUnit.MILLISECONDS)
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
