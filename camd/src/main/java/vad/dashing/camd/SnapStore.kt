package vad.dashing.camd

import android.system.Os
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * JPEG shots live only in the grabber tmpfs `/mnt/camd-ram/shots-<uid>/`.
 * TTL is 60 s from the reply, counted with [elapsedMs] so HU clock jumps at boot
 * do not keep or drop files. Cap: 20 files and 8 MB. Never writes to eMMC or sdcard.
 */
internal class SnapStore(
    private val ramRoot: File = File(GrabberScripts.FRAME_RAM),
    private val uid: Int = android.os.Process.myUid(),
    private val elapsedMs: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val wallMs: () -> Long = { System.currentTimeMillis() },
    private val requireTmpfs: Boolean = true,
    private val randomHex: () -> String = { randomHex16() },
    private val scheduler: SnapScheduler = SnapScheduler.real(),
) {
    private val lock = Any()
    private val files = LinkedHashMap<String, Entry>()
    private val reqFiles = HashMap<Int, MutableList<String>>()
    private val timers = HashMap<Int, ScheduledFuture<*>>()
    private var currentReq: Int? = null

    val directory: File = File(ramRoot, "shots-$uid")

    fun wipeOnStart() = synchronized(lock) {
        cancelAllTimersLocked()
        files.clear()
        reqFiles.clear()
        currentReq = null
        // Wipe leftovers even if tmpfs is not mounted yet: never leave shots behind.
        // Creating the directory still requires tmpfs so a missing mount cannot land on eMMC.
        if (directory.exists()) {
            directory.listFiles()?.forEach { child -> runCatching { child.delete() } }
            directory.delete()
        }
    }

    fun beginRequest(req: Int) = synchronized(lock) {
        currentReq = req
        reqFiles.getOrPut(req) { ArrayList() }
    }

    fun writeJpeg(req: Int, n: Int, jpeg: ByteArray, width: Int, height: Int): SnapShot {
        synchronized(lock) {
            if (!ensureDirLocked()) throw SnapStoreException("no_space")
            expireLocked()
            makeRoomLocked(jpeg.size.toLong(), protectReq = req)
            if (readyCountLocked() >= SnapLimits.MAX_FILES ||
                readyBytesLocked() + jpeg.size > SnapLimits.MAX_BYTES
            ) {
                throw SnapStoreException("no_space")
            }
            val name = "$req-$n-${randomHex()}.jpg"
            val part = File(directory, "$name.part")
            val dest = File(directory, name)
            try {
                part.writeBytes(jpeg)
                chmodFile(part)
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true)
                    part.delete()
                }
                chmodFile(dest)
            } catch (error: Throwable) {
                runCatching { part.delete() }
                runCatching { dest.delete() }
                if (error is SnapStoreException) throw error
                throw SnapStoreException("no_space")
            }
            val entry = Entry(
                req = req,
                path = dest.absolutePath,
                bytes = dest.length(),
                width = width,
                height = height,
                wallMs = wallMs(),
                bornElapsed = elapsedMs(),
                ready = true,
            )
            files[entry.path] = entry
            reqFiles.getOrPut(req) { ArrayList() }.add(entry.path)
            return SnapShot(entry.path, entry.bytes, width, height, entry.wallMs)
        }
    }

    fun finishRequest(req: Int, delivered: Boolean) = synchronized(lock) {
        deletePartsLocked(req)
        expireLocked()
        evictOverflowLocked(protectReq = null)
        if (!delivered) {
            deleteReqLocked(req)
        } else if (reqFiles[req].orEmpty().isNotEmpty()) {
            val now = elapsedMs()
            reqFiles[req].orEmpty().forEach { path ->
                files[path]?.bornElapsed = now
            }
            armTtlLocked(req)
        }
        if (currentReq == req) currentReq = null
        cleanupEmptyDirLocked()
    }

    fun free(req: Int) = synchronized(lock) {
        deleteReqLocked(req)
        cleanupEmptyDirLocked()
    }

    fun expireOverdue() = synchronized(lock) {
        expireLocked()
        evictOverflowLocked(protectReq = currentReq)
        cleanupEmptyDirLocked()
    }

    /** Stop of this instance: only files this store registered, not a newer process. */
    fun wipeOwn() = synchronized(lock) {
        cancelAllTimersLocked()
        files.keys.toList().forEach { path ->
            runCatching { File(path).delete() }
        }
        files.clear()
        reqFiles.clear()
        currentReq = null
        cleanupEmptyDirLocked()
    }

    fun listedPaths(): List<String> = synchronized(lock) { files.keys.toList() }

    fun fileCount(): Int = synchronized(lock) { files.size }

    fun totalBytes(): Long = synchronized(lock) { files.values.sumOf { it.bytes } }

    private fun ramReady(): Boolean {
        if (!requireTmpfs) return ramRoot.exists() || ramRoot.mkdirs()
        return isTmpfsMounted(ramRoot)
    }

    private fun ensureDirLocked(): Boolean {
        if (!ramReady()) return false
        if (!directory.exists() && !directory.mkdirs()) return false
        chmodDir(directory)
        return directory.isDirectory
    }

    private fun expireLocked() {
        val now = elapsedMs()
        val ttlMs = SnapLimits.TTL_SEC * 1000L
        val expired = files.values.filter { now - it.bornElapsed >= ttlMs }.map { it.path }
        expired.forEach { deletePathLocked(it) }
        timers.keys.toList().forEach { req ->
            if (reqFiles[req].isNullOrEmpty()) {
                timers.remove(req)?.cancel(false)
            }
        }
    }

    private fun makeRoomLocked(needed: Long, protectReq: Int) {
        expireLocked()
        evictOverflowLocked(protectReq, extraBytes = needed, extraFiles = 1)
    }

    private fun evictOverflowLocked(
        protectReq: Int?,
        extraBytes: Long = 0L,
        extraFiles: Int = 0,
    ) {
        while (
            readyCountLocked() + extraFiles > SnapLimits.MAX_FILES ||
            readyBytesLocked() + extraBytes > SnapLimits.MAX_BYTES
        ) {
            val victim = files.values
                .filter { it.ready && it.req != protectReq }
                .minByOrNull { it.bornElapsed }
                ?: break
            deletePathLocked(victim.path)
        }
    }

    private fun readyCountLocked(): Int = files.values.count { it.ready }

    private fun readyBytesLocked(): Long = files.values.filter { it.ready }.sumOf { it.bytes }

    private fun deletePartsLocked(req: Int) {
        directory.listFiles()
            ?.filter { it.name.startsWith("$req-") && it.name.endsWith(".part") }
            ?.forEach { runCatching { it.delete() } }
    }

    private fun deleteReqLocked(req: Int) {
        timers.remove(req)?.cancel(false)
        reqFiles.remove(req).orEmpty().forEach { deletePathLocked(it) }
        deletePartsLocked(req)
    }

    private fun deletePathLocked(path: String) {
        val entry = files.remove(path) ?: return
        reqFiles[entry.req]?.remove(path)
        runCatching { File(path).delete() }
        File(path + ".part").delete()
    }

    private fun armTtlLocked(req: Int) {
        timers.remove(req)?.cancel(false)
        timers[req] = scheduler.schedule(SnapLimits.TTL_SEC * 1000L) {
            synchronized(lock) { deleteReqLocked(req) }
        }
    }

    private fun cancelAllTimersLocked() {
        timers.values.forEach { it.cancel(false) }
        timers.clear()
    }

    private fun cleanupEmptyDirLocked() {
        if (files.isEmpty()) {
            directory.listFiles()?.forEach { child ->
                if (child.name.endsWith(".part") || child.name.endsWith(".jpg")) {
                    // Leave files of another instance; wipeOwn / wipeOnStart handle those.
                }
            }
        }
    }

    private fun chmodDir(dir: File) {
        runCatching { Os.chmod(dir.absolutePath, 0b111001001) } // 0711
        dir.setReadable(true, true)
        dir.setWritable(true, true)
        dir.setExecutable(true, false)
    }

    private fun chmodFile(file: File) {
        runCatching { Os.chmod(file.absolutePath, 0b110100100) } // 0644
        file.setReadable(true, false)
        file.setWritable(true, true)
        file.setExecutable(false, false)
    }

    private class Entry(
        val req: Int,
        val path: String,
        val bytes: Long,
        val width: Int,
        val height: Int,
        val wallMs: Long,
        var bornElapsed: Long,
        val ready: Boolean,
    )

    companion object {
        private val RNG = SecureRandom()

        fun randomHex16(): String {
            val bytes = ByteArray(8)
            RNG.nextBytes(bytes)
            return bytes.joinToString("") { b -> "%02x".format(b) }
        }

        fun isTmpfsMounted(ramRoot: File): Boolean {
            val mounts = runCatching { File("/proc/mounts").readText() }.getOrNull() ?: return false
            val path = ramRoot.absolutePath
            return mounts.lineSequence().any { line ->
                val parts = line.split(' ')
                parts.size >= 3 && parts[1] == path && parts[2] == "tmpfs"
            }
        }
    }
}

internal class SnapStoreException(val code: String) : RuntimeException(code)

internal fun interface SnapScheduler {
    fun schedule(delayMs: Long, task: () -> Unit): ScheduledFuture<*>

    companion object {
        fun real(): SnapScheduler {
            val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "camd-snap-ttl").apply { isDaemon = true }
            }
            return SnapScheduler { delayMs, task ->
                executor.schedule(task, delayMs, TimeUnit.MILLISECONDS)
            }
        }

        fun manual(): ManualSnapScheduler = ManualSnapScheduler()
    }
}

internal class ManualSnapScheduler : SnapScheduler {
    private data class Job(val due: Long, val task: () -> Unit, var cancelled: Boolean = false)

    private val jobs = ArrayList<Job>()
    var nowMs: Long = 0L

    override fun schedule(delayMs: Long, task: () -> Unit): ScheduledFuture<*> {
        val job = Job(nowMs + delayMs, task)
        jobs.add(job)
        return object : ScheduledFuture<Unit> {
            override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
                job.cancelled = true
                return true
            }
            override fun isCancelled(): Boolean = job.cancelled
            override fun isDone(): Boolean = job.cancelled
            override fun get(): Unit = Unit
            override fun get(timeout: Long, unit: TimeUnit): Unit = Unit
            override fun getDelay(unit: TimeUnit): Long = 0
            override fun compareTo(other: java.util.concurrent.Delayed): Int = 0
        }
    }

    fun advanceTo(elapsed: Long) {
        nowMs = elapsed
        jobs.filter { !it.cancelled && it.due <= nowMs }.forEach { job ->
            job.cancelled = true
            job.task()
        }
    }
}
