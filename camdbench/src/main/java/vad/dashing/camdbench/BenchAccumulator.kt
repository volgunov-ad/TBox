package vad.dashing.camdbench

/**
 * Turns the sampler's text records (see camdbench_sampler.cpp) into per-process and
 * per-thread CPU usage and the memory of our processes. Fed line by line, so the service
 * can tail the raw file live and the final report reuses the same state.
 *
 * Threads are counted by tid. A thread whose `comm` changes (the TBM CAN receive thread
 * is renamed `Thread-N` on every sample) stays one row; the report marks that the name moved.
 * A reused tid keeps the earlier thread's CPU time as its own row.
 *
 * Process ticks are cumulative; a process seen in the first sample is its own baseline,
 * one that appears later (or a reused pid whose ticks went down) counts from zero.
 * The sampler prints a process only when its ticks changed, so a missing line means "idle".
 * Memory is printed for every running process of ours, so there a missing line means "gone".
 */
class BenchAccumulator {

    class Usage(val name: String, val avgPct: Double, val maxPct: Double)

    class Zone(val name: String, val avgC: Double, val maxC: Double)

    class Core(val cpu: Int, val avgPct: Double, val maxPct: Double)

    /** GPU busy and clock from kgsl; null when the kernel tells nothing. */
    class Gpu(
        val avgPct: Double,
        val maxPct: Double,
        /** Null when the kernel does not tell the clock. */
        val avgMhz: Double?,
        val minMhz: Double?,
        val maxMhz: Double?,
        /** What the driver allows at most; null when not told. */
        val ceilingMhz: Double?,
    )

    /**
     * Which kgsl nodes the sampler looked at. `-` means that counter file was not there.
     * Null on a run whose sampler did not write `GN` (before 1.4.1).
     */
    class GpuNodes(
        val busy: String,
        val clock: String,
        val ceiling: String,
    ) {
        val busyPresent: Boolean get() = busy != "-"
        val clockPresent: Boolean get() = clock != "-"
        val ceilingPresent: Boolean get() = ceiling != "-"
    }

    /**
     * Where one of our processes ran: allowed cores (last seen), share of its CPU time per
     * cpuset (top-app, foreground, background…), share of clock time in each cpuset, and
     * share of CPU time per core. Shares are fractions of 1.
     */
    class Placement(
        val name: String,
        val allowedCpus: String,
        val cpusets: List<Pair<String, Double>>,
        val cores: List<Pair<Int, Double>>,
        /** Clock-time share of each cpuset; empty on a snapshot built before 1.6.0. */
        val cpusetsByClock: List<Pair<String, Double>> = emptyList(),
    )

    /** What the memory of a process consists of; the sampler sorts it, see `memory_kind()` there. */
    enum class MemoryKind(val key: String, val label: String) {
        JAVA("java", "Java"),
        NATIVE("native", "native"),
        GPU("gpu", "графика"),
        CODE("code", "код"),
        OTHER("other", "прочее"),
        SWAP("swap", "подкачка"),
    }

    /**
     * Memory of one of our processes, MB. Start and end are null when it was not running then;
     * the kinds are read only at the start and at the end.
     */
    class Memory(
        val name: String,
        val avgMb: Double,
        val maxMb: Double,
        val startMb: Double?,
        val endMb: Double?,
        val startKinds: Map<MemoryKind, Double>,
        val endKinds: Map<MemoryKind, Double>,
        /** The kernel gave no PSS, so this is RSS: pages shared with others count in full. */
        val isRss: Boolean,
        /** Median of the first two minutes; on a short run, of the first half. */
        val firstWindowMedianMb: Double? = null,
        /** Median of the last two minutes; on a short run, of the second half. */
        val lastWindowMedianMb: Double? = null,
        /** Seconds from the start of the run to the peak reading. */
        val peakAtSec: Double? = null,
    ) {
        /** Last reading minus first; kept so old summaries stay comparable. */
        val growthMb: Double?
            get() = if (startMb != null && endMb != null) endMb - startMb else null

        /** Last-window median minus first-window median: a spike at either end does not dominate. */
        val medianGrowthMb: Double?
            get() = if (firstWindowMedianMb != null && lastWindowMedianMb != null) {
                lastWindowMedianMb - firstWindowMedianMb
            } else {
                null
            }
    }

    /** Our processes, largest first; [total] sums each reading and leaves out this test app. */
    class OurMemory(
        val processes: List<Memory>,
        val total: Memory,
        val readings: Int,
        /** False when the driver does not tell GPU memory and the numbers lack it. */
        val hasGpu: Boolean,
    )

    /** `/proc/meminfo` over the run, MB. */
    class SystemMemory(
        val totalMb: Double,
        val availableAvgMb: Double,
        val availableStartMb: Double,
        val availableEndMb: Double,
        val swapTotalMb: Double,
        val swapMaxMb: Double,
    )

    class Snapshot(
        val samples: Int,
        val durationSec: Double,
        val cores: Int,
        val cpuBusyPct: Double,
        val cpuBusyMaxPct: Double,
        val processes: List<Usage>,
        val threads: List<Usage>,
        val freqMhz: List<Double>,
        val freqMinMhz: List<Double>,
        val freqMaxMhz: List<Double>,
        val zones: List<Zone>,
        val gpu: Gpu?,
        val gpuNodes: GpuNodes? = null,
        val memAvailableMinMb: Long,
        val ended: Boolean,
        val cpuCores: List<Core> = emptyList(),
        val placements: List<Placement> = emptyList(),
        /** Thread key (`process/thread`) → share of its CPU time per core, largest first. */
        val threadCores: Map<String, List<Pair<Int, Double>>> = emptyMap(),
        val ourMemory: OurMemory? = null,
        val systemMemory: SystemMemory? = null,
        /** Closed 2 s intervals, in order; empty when the run has fewer than two samples. */
        val intervals: List<Interval> = emptyList(),
        /** Wall clock of the first `T` record, ms; 0 when the sampler did not write it. */
        val firstWallMs: Long = 0L,
        /** False when the sampler wrote no `A` records (runs before 1.2.0). */
        val hasCpuset: Boolean = false,
    ) {
        fun process(name: String): Usage? = processes.firstOrNull { it.name == name }

        fun placement(name: String): Placement? = placements.firstOrNull { it.name == name }
    }

    /**
     * One closed sampler interval. Percents are of one core, like `top`. Cpuset is the
     * group at the sample that closed the interval (`/top-app` means that process was in front).
     * A switch can therefore appear up to one sample (~2 s) earlier than the real change.
     */
    class Interval(
        val startSec: Double,
        val endSec: Double,
        val tbmPct: Double,
        val renderPct: Double,
        val mainPct: Double,
        val gpuPct: Double?,
        val tbmCpuset: String?,
        val benchCpuset: String?,
        val dclCpuset: String?,
    ) {
        val durationSec: Double get() = (endSec - startSec).coerceAtLeast(0.0)
        val tbmInFront: Boolean get() = tbmCpuset == TOP_APP
        val benchInFront: Boolean get() = benchCpuset == TOP_APP
        val dclInFront: Boolean get() = dclCpuset == TOP_APP
    }

    class Live(
        val elapsedSec: Double,
        val cpuBusyPct: Double,
        val camdPct: Double,
        val grabPct: Double,
        val ourMemoryMb: Double,
    )

    private class ProcessMemory(val name: String, val kb: Long, val swapKb: Long, val isRss: Boolean) {
        /** Stays empty in the readings between the first and the last one. */
        var kinds: Map<MemoryKind, Long> = emptyMap()
    }

    private class FinishedThread(
        val tid: Int,
        val owner: String,
        val lastName: String,
        val renamed: Boolean,
        val ticks: Long,
        val maxPct: Double,
        val coreTicks: Map<Int, Long>,
    )

    private var clkTck = 100L
    private var cores = 1
    private val zoneNames = HashMap<Int, String>()

    private var samples = 0
    private var firstUptime = -1L
    private var prevUptime = -1L
    private var curUptime = -1L
    private var ended = false

    private var firstTotal = -1L
    private var firstIdle = -1L
    private var prevTotal = -1L
    private var prevIdle = -1L
    private var lastTotal = -1L
    private var lastIdle = -1L
    private var cpuBusyMax = 0.0
    private var lastIntervalBusy = 0.0

    private val procTicks = HashMap<Int, Long>()
    private val procNames = HashMap<Int, String>()
    /**
     * Pid used for cpuset, main thread and clock share of our processes.
     * A second live process with the same name does not erase the other pid's ticks.
     */
    private val livePidByName = HashMap<String, Int>()
    /** Live pid of each of our names at the start of the current sample. */
    private val livePidAtSampleStart = HashMap<String, Int>()
    private val pidsSeenThisSample = HashSet<Int>()
    private var hasCpuset = false
    private val procTotal = HashMap<String, Long>()
    private val procInterval = HashMap<String, Long>()
    private val procMax = HashMap<String, Double>()
    private val lastIntervalProc = HashMap<String, Double>()

    private val threadTicks = HashMap<Int, Long>()
    private val threadOwner = HashMap<Int, String>()
    private val threadLastName = HashMap<Int, String>()
    private val threadRenamed = HashSet<Int>()
    private val threadTotal = HashMap<Int, Long>()
    private val threadInterval = HashMap<Int, Long>()
    private val threadMax = HashMap<Int, Double>()
    /** Threads whose tid was later reused; their CPU time stays in the report. */
    private val finishedThreads = ArrayList<FinishedThread>()

    private val coreFirst = HashMap<Int, LongArray>()
    private val coreLast = HashMap<Int, LongArray>()
    private val corePrev = HashMap<Int, LongArray>()
    private val coreMax = HashMap<Int, Double>()

    private val placementByPid = HashMap<Int, Pair<String, String>>()
    private val allowedByName = HashMap<String, String>()
    private val cpusetTicks = HashMap<String, HashMap<String, Long>>()
    private val cpusetClockMs = HashMap<String, HashMap<String, Long>>()
    private val threadCoreTicks = HashMap<Int, HashMap<Int, Long>>()
    private val procCoreTicks = HashMap<String, HashMap<Int, Long>>()
    private val intervals = ArrayList<Interval>()
    private var lastGpuPct: Int? = null
    private var firstWallMs = 0L
    private var curWallMs = 0L

    private val freqSum = HashMap<Int, Long>()
    private val freqCount = HashMap<Int, Int>()
    private val freqMin = HashMap<Int, Long>()
    private val freqMax = HashMap<Int, Long>()
    private var gpuPctSum = 0L
    private var gpuPctCount = 0
    private var gpuPctMax = 0
    private var gpuKhzSum = 0L
    private var gpuKhzCount = 0
    private var gpuKhzMin = Long.MAX_VALUE
    private var gpuKhzMax = 0L
    private var gpuCeilingKhz: Long? = null
    private var gpuNodes: GpuNodes? = null
    private val zoneSum = HashMap<Int, Long>()
    private val zoneCount = HashMap<Int, Int>()
    private val zoneMax = HashMap<Int, Long>()
    private var memMinKb = Long.MAX_VALUE
    private var memTotalKb = 0L
    private var memFirstKb = 0L
    private var memLastKb = 0L
    private var memSumKb = 0L
    private var memCount = 0
    private var swapTotalKb = 0L
    private var swapMaxKb = 0L

    /** One map pid → memory per reading, in the order of time. */
    private val memoryReadings = ArrayList<LinkedHashMap<Int, ProcessMemory>>()
    /** Uptime of each memory reading, same index as [memoryReadings]; 0 before the first sample. */
    private val memoryUptimeMs = ArrayList<Long>()
    private var memoryReadingOpen = false
    private var memoryHasGpu = true
    private var lastOurMemoryKb = 0L

    fun feed(line: String) {
        val parts = line.trim().split(' ')
        if (parts.isEmpty()) return
        when (parts[0]) {
            "K" -> parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { clkTck = it }
            "N" -> parts.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { cores = it }
            "ZT" -> {
                val zone = parts.getOrNull(1)?.toIntOrNull() ?: return
                zoneNames[zone] = parts.drop(2).joinToString(" ").ifBlank { "zone$zone" }
            }
            "T" -> startSample(
                parts.getOrNull(1)?.toLongOrNull() ?: return,
                parts.getOrNull(2)?.toLongOrNull() ?: 0L,
            )
            "C" -> cpu(parts)
            "CC" -> core(parts)
            "A" -> placement(parts)
            "Q" -> coreTicks(parts)
            "F" -> {
                val cpu = parts.getOrNull(1)?.toIntOrNull() ?: return
                val khz = parts.getOrNull(2)?.toLongOrNull() ?: return
                freqSum[cpu] = (freqSum[cpu] ?: 0L) + khz
                freqCount[cpu] = (freqCount[cpu] ?: 0) + 1
                if (khz > 0) {
                    if (khz < (freqMin[cpu] ?: Long.MAX_VALUE)) freqMin[cpu] = khz
                    if (khz > (freqMax[cpu] ?: Long.MIN_VALUE)) freqMax[cpu] = khz
                }
            }
            "GX" -> parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { gpuCeilingKhz = it }
            "GN" -> gpuNodes(parts)
            "GB" -> {
                val pct = parts.getOrNull(1)?.toIntOrNull() ?: return
                if (pct !in 0..100) return
                gpuPctSum += pct
                gpuPctCount += 1
                if (pct > gpuPctMax) gpuPctMax = pct
                lastGpuPct = pct
            }
            "GF" -> {
                val khz = parts.getOrNull(1)?.toLongOrNull() ?: return
                if (khz <= 0) return
                gpuKhzSum += khz
                gpuKhzCount += 1
                if (khz < gpuKhzMin) gpuKhzMin = khz
                if (khz > gpuKhzMax) gpuKhzMax = khz
            }
            "Z" -> {
                val zone = parts.getOrNull(1)?.toIntOrNull() ?: return
                val milli = parts.getOrNull(2)?.toLongOrNull() ?: return
                zoneSum[zone] = (zoneSum[zone] ?: 0L) + milli
                zoneCount[zone] = (zoneCount[zone] ?: 0) + 1
                if (milli > (zoneMax[zone] ?: Long.MIN_VALUE)) zoneMax[zone] = milli
            }
            "MT" -> {
                memTotalKb = parts.getOrNull(1)?.toLongOrNull() ?: return
                swapTotalKb = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            }
            "M" -> meminfo(parts)
            "U" -> memory(parts)
            "UK" -> memoryKinds(parts)
            "P" -> process(parts)
            "H" -> thread(parts)
            "E" -> {
                closeInterval()
                ended = true
            }
        }
    }

    private fun startSample(uptime: Long, wallMs: Long) {
        closeInterval()
        closeMemoryReading()
        if (firstUptime < 0) {
            firstUptime = uptime
            firstWallMs = wallMs
        }
        curUptime = uptime
        curWallMs = wallMs
        samples += 1
        livePidAtSampleStart.clear()
        livePidAtSampleStart.putAll(livePidByName)
        pidsSeenThisSample.clear()
    }

    private fun cpu(parts: List<String>) {
        val total = parts.getOrNull(1)?.toLongOrNull() ?: return
        val idle = parts.getOrNull(2)?.toLongOrNull() ?: return
        if (firstTotal < 0) {
            firstTotal = total
            firstIdle = idle
        }
        lastTotal = total
        lastIdle = idle
    }

    private fun core(parts: List<String>) {
        val cpu = parts.getOrNull(1)?.toIntOrNull() ?: return
        val total = parts.getOrNull(2)?.toLongOrNull() ?: return
        val idle = parts.getOrNull(3)?.toLongOrNull() ?: return
        val value = longArrayOf(total, idle)
        coreFirst.putIfAbsent(cpu, value)
        coreLast[cpu] = value
    }

    private fun placement(parts: List<String>) {
        val pid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val cpus = parts.getOrNull(2) ?: return
        val cpuset = parts.drop(3).joinToString(" ").ifBlank { "/" }
        hasCpuset = true
        placementByPid[pid] = cpus to cpuset
        procNames[pid]?.let { allowedByName[it] = cpus }
    }

    private fun coreTicks(parts: List<String>) {
        val tid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val cpu = parts.getOrNull(2)?.toIntOrNull() ?: return
        val ticks = parts.getOrNull(3)?.toLongOrNull()?.takeIf { it > 0 } ?: return
        val owner = threadOwner[tid] ?: return
        threadCoreTicks.getOrPut(tid) { HashMap() }.merge(cpu, ticks, Long::plus)
        procCoreTicks.getOrPut(owner) { HashMap() }.merge(cpu, ticks, Long::plus)
    }

    private fun gpuNodes(parts: List<String>) {
        val busy = parts.getOrNull(1) ?: return
        val clock = parts.getOrNull(2) ?: return
        val ceiling = parts.getOrNull(3) ?: return
        gpuNodes = GpuNodes(busy, clock, ceiling)
    }

    private fun meminfo(parts: List<String>) {
        val available = parts.getOrNull(1)?.toLongOrNull() ?: return
        if (memCount == 0) memFirstKb = available
        memLastKb = available
        memSumKb += available
        memCount += 1
        if (available < memMinKb) memMinKb = available
        val swap = parts.getOrNull(2)?.toLongOrNull() ?: return
        if (swap > swapMaxKb) swapMaxKb = swap
    }

    private fun memory(parts: List<String>) {
        val pid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val pss = parts.getOrNull(2)?.toLongOrNull() ?: return
        val rss = parts.getOrNull(3)?.toLongOrNull() ?: return
        val swap = parts.getOrNull(4)?.toLongOrNull() ?: return
        val gpu = parts.getOrNull(5)?.toLongOrNull() ?: return
        val name = parts.drop(6).joinToString(" ").ifBlank { "pid$pid" }
        if (gpu < 0) memoryHasGpu = false
        if (!memoryReadingOpen) {
            memoryReadings += LinkedHashMap()
            memoryUptimeMs += if (curUptime >= 0) curUptime else if (prevUptime >= 0) prevUptime else 0L
            memoryReadingOpen = true
        }
        val kb = (if (pss < 0) rss else pss) + swap + gpu.coerceAtLeast(0)
        // By pid: the reading after the last sample replaces the one made during that sample.
        memoryReadings.last()[pid] = ProcessMemory(name, kb, swap, isRss = pss < 0)
    }

    private fun memoryKinds(parts: List<String>) {
        val pid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val process = memoryReadings.lastOrNull()?.get(pid) ?: return
        val values = parts.drop(2).map { it.toLongOrNull() ?: return }
        if (values.size < SAMPLER_KINDS.size) return
        process.kinds = SAMPLER_KINDS.zip(values).toMap() + (MemoryKind.SWAP to process.swapKb)
    }

    private fun closeMemoryReading() {
        if (!memoryReadingOpen) return
        memoryReadingOpen = false
        lastOurMemoryKb = memoryReadings.last().values.filter { it.name != OurApps.BENCH }.sumOf { it.kb }
    }

    private fun process(parts: List<String>) {
        val pid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val ticks = parts.getOrNull(2)?.toLongOrNull() ?: return
        val name = parts.drop(3).joinToString(" ").ifBlank { "pid$pid" }
        val prev = procTicks[pid]
        val delta = when {
            prev == null && samples <= 1 -> 0L
            prev == null -> ticks
            ticks < prev || procNames[pid] != name -> ticks
            else -> ticks - prev
        }
        if (procNames[pid] != null && procNames[pid] != name) placementByPid.remove(pid)
        procTicks[pid] = ticks
        rememberProcess(pid, name)
        placementByPid[pid]?.let { (cpus, cpuset) ->
            allowedByName[name] = cpus
            if (delta > 0) cpusetTicks.getOrPut(name) { HashMap() }.merge(cpuset, delta, Long::plus)
        }
        if (delta > 0) {
            procTotal[name] = (procTotal[name] ?: 0L) + delta
            procInterval[name] = (procInterval[name] ?: 0L) + delta
        } else {
            procTotal.putIfAbsent(name, 0L)
        }
    }

    private fun thread(parts: List<String>) {
        val pid = parts.getOrNull(1)?.toIntOrNull() ?: return
        val tid = parts.getOrNull(2)?.toIntOrNull() ?: return
        val ticks = parts.getOrNull(3)?.toLongOrNull() ?: return
        val threadName = parts.drop(4).joinToString(" ").ifBlank { "tid$tid" }
        val owner = procNames[pid] ?: "pid$pid"
        val prev = threadTicks[tid]
        val reused = prev != null && ticks < prev
        if (prev == null || reused) {
            if (reused) archiveThread(tid)
            threadOwner[tid] = owner
            threadLastName[tid] = threadName
            threadRenamed.remove(tid)
            if (reused) {
                threadTotal[tid] = 0L
                threadMax.remove(tid)
                threadCoreTicks.remove(tid)
            }
        } else {
            threadOwner[tid] = owner
            if (threadLastName[tid] != threadName) threadRenamed += tid
            threadLastName[tid] = threadName
        }
        val delta = when {
            prev == null && samples <= 1 -> 0L
            prev == null -> ticks
            ticks < prev -> ticks
            else -> ticks - prev
        }
        threadTicks[tid] = ticks
        if (delta > 0) {
            threadTotal[tid] = (threadTotal[tid] ?: 0L) + delta
            threadInterval[tid] = (threadInterval[tid] ?: 0L) + delta
        } else {
            threadTotal.putIfAbsent(tid, 0L)
        }
    }

    private fun archiveThread(tid: Int) {
        val owner = threadOwner[tid] ?: return
        val last = threadLastName[tid] ?: return
        finishedThreads += FinishedThread(
            tid = tid,
            owner = owner,
            lastName = last,
            renamed = tid in threadRenamed,
            ticks = threadTotal[tid] ?: 0L,
            maxPct = threadMax[tid] ?: 0.0,
            coreTicks = threadCoreTicks[tid]?.toMap().orEmpty(),
        )
    }

    /**
     * Stable name keeps `process/thread` so old comparisons still match. A thread whose
     * `comm` changed is one row with the tid; two live threads with the same name get the tid too.
     */
    private fun threadDisplayKey(
        owner: String,
        last: String,
        tid: Int,
        renamed: Boolean,
        nameCounts: Map<String, Int>,
    ): String {
        val duplicate = (nameCounts["$owner/$last"] ?: 0) > 1
        return when {
            renamed -> "$owner/$last (tid $tid, имя менялось)"
            duplicate -> "$owner/$last (tid $tid)"
            else -> "$owner/$last"
        }
    }

    private fun threadNameCounts(rows: List<ThreadRow>): Map<String, Int> {
        val counts = HashMap<String, Int>()
        rows.forEach { row ->
            if (row.renamed) return@forEach
            val key = "${row.owner}/${row.lastName}"
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts
    }

    private class ThreadRow(
        val tid: Int,
        val owner: String,
        val lastName: String,
        val renamed: Boolean,
        val ticks: Long,
        val maxPct: Double,
        val coreTicks: Map<Int, Long>,
    )

    private fun threadRows(): List<ThreadRow> {
        val live = threadTotal.keys.map { tid ->
            ThreadRow(
                tid = tid,
                owner = threadOwner[tid] ?: "tid$tid",
                lastName = threadLastName[tid] ?: "tid$tid",
                renamed = tid in threadRenamed,
                ticks = threadTotal[tid] ?: 0L,
                maxPct = threadMax[tid] ?: 0.0,
                coreTicks = threadCoreTicks[tid].orEmpty(),
            )
        }
        val finished = finishedThreads.map { thread ->
            ThreadRow(
                tid = thread.tid,
                owner = thread.owner,
                lastName = thread.lastName,
                renamed = thread.renamed,
                ticks = thread.ticks,
                maxPct = thread.maxPct,
                coreTicks = thread.coreTicks,
            )
        }
        return live + finished
    }

    /** Closes the interval that ends at the current sample: peaks and the live view. */
    private fun closeInterval() {
        if (curUptime < 0) return
        if (prevUptime >= 0 && curUptime > prevUptime) {
            val seconds = (curUptime - prevUptime) / 1000.0
            if (prevTotal >= 0 && lastTotal > prevTotal) {
                val dt = (lastTotal - prevTotal).toDouble()
                val busy = 100.0 * (dt - (lastIdle - prevIdle)) / dt
                lastIntervalBusy = busy.coerceIn(0.0, 100.0)
                if (lastIntervalBusy > cpuBusyMax) cpuBusyMax = lastIntervalBusy
            }
            lastIntervalProc.clear()
            procInterval.forEach { (name, ticks) ->
                val pct = pct(ticks, seconds)
                lastIntervalProc[name] = pct
                if (pct > (procMax[name] ?: 0.0)) procMax[name] = pct
            }
            coreLast.forEach { (cpu, last) ->
                val prev = corePrev[cpu] ?: return@forEach
                val dt = (last[0] - prev[0]).toDouble()
                if (dt <= 0) return@forEach
                val busy = (100.0 * (dt - (last[1] - prev[1])) / dt).coerceIn(0.0, 100.0)
                if (busy > (coreMax[cpu] ?: 0.0)) coreMax[cpu] = busy
            }
            threadInterval.forEach { (tid, ticks) ->
                val pct = pct(ticks, seconds)
                if (pct > (threadMax[tid] ?: 0.0)) threadMax[tid] = pct
            }
            recordInterval(seconds)
            recordCpusetClock(curUptime - prevUptime)
        }
        procInterval.clear()
        threadInterval.clear()
        prevUptime = curUptime
        prevTotal = lastTotal
        prevIdle = lastIdle
        corePrev.clear()
        corePrev.putAll(coreLast)
        curUptime = -1L
    }

    /** CPU time as percent of one core, like `top`. */
    private fun pct(ticks: Long, seconds: Double): Double =
        if (seconds <= 0.0) 0.0 else 100.0 * ticks / clkTck / seconds

    private fun durationSec(): Double {
        val last = if (curUptime >= 0) curUptime else prevUptime
        return if (firstUptime < 0 || last <= firstUptime) 0.0 else (last - firstUptime) / 1000.0
    }

    private fun <K> shares(ticks: Map<K, Long>): List<Pair<K, Double>> {
        val total = ticks.values.sum().toDouble()
        if (total <= 0) return emptyList()
        return ticks.map { it.key to it.value / total }.sortedByDescending { it.second }
    }

    private fun ourMemory(): OurMemory? {
        if (memoryReadings.isEmpty()) return null
        val names = memoryReadings.flatMap { reading -> reading.values.map { it.name } }.distinct()
        return OurMemory(
            processes = names.map { name -> memoryOf(name) { it == name } }.sortedByDescending { it.avgMb },
            total = memoryOf("") { it != OurApps.BENCH },
            readings = memoryReadings.size,
            hasGpu = memoryHasGpu,
        )
    }

    /** Several processes are summed within each reading; the average skips readings without them. */
    private fun memoryOf(name: String, belongs: (String) -> Boolean): Memory {
        val readings = memoryReadings.map { reading -> reading.values.filter { belongs(it.name) } }
        val sums = readings.map { processes -> if (processes.isEmpty()) null else mb(processes.sumOf { it.kb }) }
        val running = sums.filterNotNull()
        val times = memoryUptimeMs.map { uptime ->
            if (firstUptime < 0 || uptime <= 0L) 0.0 else (uptime - firstUptime) / 1000.0
        }
        val peakIndex = running.indices.maxByOrNull { running[it] }
        val peakAt = peakIndex?.let { index ->
            val readingIndex = sums.withIndex().filter { it.value != null }.getOrNull(index)?.index
            readingIndex?.let { times.getOrNull(it) }
        }
        val duration = times.lastOrNull() ?: 0.0
        return Memory(
            name = name,
            avgMb = if (running.isEmpty()) 0.0 else running.average(),
            maxMb = running.maxOrNull() ?: 0.0,
            startMb = sums.first(),
            endMb = sums.last(),
            startKinds = kindsOf(readings.first()),
            endKinds = kindsOf(readings.last()),
            isRss = readings.any { processes -> processes.any { it.isRss } },
            firstWindowMedianMb = windowMedian(sums, times, duration, first = true),
            lastWindowMedianMb = windowMedian(sums, times, duration, first = false),
            peakAtSec = peakAt,
        )
    }

    /**
     * Median of readings in the first or last two minutes. A run shorter than four minutes
     * uses the first or second half so the two windows do not overlap.
     */
    private fun windowMedian(
        sums: List<Double?>,
        times: List<Double>,
        durationSec: Double,
        first: Boolean,
    ): Double? {
        val window = if (durationSec >= 240.0) 120.0 else durationSec / 2.0
        val values = sums.mapIndexedNotNull { index, mb ->
            val t = times.getOrNull(index) ?: return@mapIndexedNotNull null
            if (mb == null) return@mapIndexedNotNull null
            val inWindow = if (first) t <= window + 1e-6 else t >= durationSec - window - 1e-6
            if (inWindow) mb else null
        }
        return median(values)
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private fun kindsOf(processes: List<ProcessMemory>): Map<MemoryKind, Double> {
        val known = processes.filter { it.kinds.isNotEmpty() }
        if (known.isEmpty()) return emptyMap()
        return MemoryKind.entries.associateWith { kind -> mb(known.sumOf { it.kinds[kind] ?: 0L }) }
    }

    private fun systemMemory(): SystemMemory? = if (memCount == 0) null else SystemMemory(
        totalMb = mb(memTotalKb),
        availableAvgMb = mb(memSumKb) / memCount,
        availableStartMb = mb(memFirstKb),
        availableEndMb = mb(memLastKb),
        swapTotalMb = mb(swapTotalKb),
        swapMaxMb = mb(swapMaxKb),
    )

    private fun mb(kb: Long): Double = kb / 1024.0

    fun live(): Live = Live(
        elapsedSec = durationSec(),
        cpuBusyPct = lastIntervalBusy,
        camdPct = lastIntervalProc[CAMD_APP] ?: 0.0,
        grabPct = lastIntervalProc[CAMD_GRAB] ?: 0.0,
        ourMemoryMb = mb(lastOurMemoryKb),
    )

    fun snapshot(): Snapshot {
        val seconds = durationSec()
        val busy = if (lastTotal > firstTotal && firstTotal >= 0) {
            val dt = (lastTotal - firstTotal).toDouble()
            (100.0 * (dt - (lastIdle - firstIdle)) / dt).coerceIn(0.0, 100.0)
        } else {
            0.0
        }
        val processes = procTotal.map { (name, ticks) ->
            Usage(name, pct(ticks, seconds), procMax[name] ?: 0.0)
        }.sortedByDescending { it.avgPct }
        val rows = threadRows()
        val nameCounts = threadNameCounts(rows)
        val keyed = rows.map { row ->
            val key = threadDisplayKey(row.owner, row.lastName, row.tid, row.renamed, nameCounts)
            key to row
        }
        val threads = keyed.groupBy({ it.first }, { it.second }).map { (key, group) ->
            Usage(
                key,
                pct(group.sumOf { it.ticks }, seconds),
                group.maxOf { it.maxPct },
            )
        }.sortedByDescending { it.avgPct }
        val freq = (0 until cores).map { cpu ->
            val count = freqCount[cpu] ?: 0
            if (count == 0) 0.0 else (freqSum[cpu] ?: 0L) / count / 1000.0
        }
        val freqLo = (0 until cores).map { freqMin[it]?.div(1000.0) ?: 0.0 }
        val freqHi = (0 until cores).map { freqMax[it]?.div(1000.0) ?: 0.0 }
        val gpu = if (gpuPctCount == 0) null else Gpu(
            avgPct = gpuPctSum.toDouble() / gpuPctCount,
            maxPct = gpuPctMax.toDouble(),
            avgMhz = if (gpuKhzCount == 0) null else gpuKhzSum.toDouble() / gpuKhzCount / 1000.0,
            minMhz = if (gpuKhzCount == 0) null else gpuKhzMin / 1000.0,
            maxMhz = if (gpuKhzCount == 0) null else gpuKhzMax / 1000.0,
            ceilingMhz = gpuCeilingKhz?.let { it / 1000.0 },
        )
        val zones = zoneSum.keys.sorted().map { zone ->
            val count = zoneCount[zone] ?: 1
            Zone(
                zoneNames[zone] ?: "zone$zone",
                (zoneSum[zone] ?: 0L) / count / 1000.0,
                (zoneMax[zone] ?: 0L) / 1000.0,
            )
        }
        val cpuCores = coreLast.keys.sorted().mapNotNull { cpu ->
            val first = coreFirst[cpu] ?: return@mapNotNull null
            val last = coreLast.getValue(cpu)
            val dt = (last[0] - first[0]).toDouble()
            val busy = if (dt > 0) (100.0 * (dt - (last[1] - first[1])) / dt).coerceIn(0.0, 100.0) else 0.0
            Core(cpu, busy, coreMax[cpu] ?: 0.0)
        }
        val placements = (allowedByName.keys + procCoreTicks.keys + cpusetClockMs.keys).distinct().map { name ->
            Placement(
                name = name,
                allowedCpus = allowedByName[name] ?: "?",
                cpusets = shares(cpusetTicks[name].orEmpty()),
                cores = shares(procCoreTicks[name].orEmpty()),
                cpusetsByClock = shares(cpusetClockMs[name].orEmpty()),
            )
        }
        return Snapshot(
            samples = samples,
            durationSec = seconds,
            cores = cores,
            cpuBusyPct = busy,
            cpuBusyMaxPct = cpuBusyMax,
            processes = processes,
            threads = threads,
            freqMhz = freq,
            freqMinMhz = freqLo,
            freqMaxMhz = freqHi,
            zones = zones,
            gpu = gpu,
            gpuNodes = gpuNodes,
            memAvailableMinMb = if (memMinKb == Long.MAX_VALUE) 0 else memMinKb / 1024,
            ended = ended,
            cpuCores = cpuCores,
            placements = placements,
            threadCores = keyed.groupBy({ it.first }, { it.second }).mapValues { (_, group) ->
                val merged = HashMap<Int, Long>()
                group.forEach { row ->
                    row.coreTicks.forEach { (cpu, ticks) -> merged.merge(cpu, ticks, Long::plus) }
                }
                shares(merged)
            }.filterValues { it.isNotEmpty() },
            ourMemory = ourMemory(),
            systemMemory = systemMemory(),
            intervals = intervals.toList(),
            firstWallMs = firstWallMs,
            hasCpuset = hasCpuset,
        )
    }

    /**
     * Remember [pid] under [name]. Another live pid with the same name stays in
     * [procNames] so its later samples still count as a delta, not as a fresh start.
     * For our processes the live pid follows a restart, and returns to the earlier
     * process if that pid writes `P` again in the same sample.
     */
    private fun rememberProcess(pid: Int, name: String) {
        val oldName = procNames[pid]
        if (oldName != null && oldName != name && livePidByName[oldName] == pid) {
            livePidByName.remove(oldName)
        }
        procNames[pid] = name
        pidsSeenThisSample += pid
        if (!OurApps.isOurs(name)) return
        val started = livePidAtSampleStart[name]
        if (started == pid || started == null || started !in pidsSeenThisSample) {
            livePidByName[name] = pid
        }
    }

    private fun recordInterval(seconds: Double) {
        val startSec = if (firstUptime < 0) 0.0 else (prevUptime - firstUptime) / 1000.0
        val endSec = startSec + seconds
        intervals += Interval(
            startSec = startSec,
            endSec = endSec,
            tbmPct = pct(procInterval[TBM_APP] ?: 0L, seconds),
            renderPct = threadPct(TBM_APP, RENDER_THREAD, seconds),
            mainPct = mainPct(TBM_APP, seconds),
            gpuPct = lastGpuPct?.toDouble(),
            tbmCpuset = cpusetOf(TBM_APP),
            benchCpuset = cpusetOf(OurApps.BENCH),
            dclCpuset = cpusetOf(OurApps.DCL_LAUNCHER),
        )
    }

    private fun recordCpusetClock(dtMs: Long) {
        if (dtMs <= 0) return
        livePidByName.forEach { (name, pid) ->
            if (!OurApps.isOurs(name)) return@forEach
            val placement = placementByPid[pid] ?: procNames.entries.firstNotNullOfOrNull { (other, otherName) ->
                if (otherName == name) placementByPid[other] else null
            } ?: return@forEach
            cpusetClockMs.getOrPut(name) { HashMap() }.merge(placement.second, dtMs, Long::plus)
        }
    }

    private fun cpusetOf(name: String): String? {
        val pid = livePidByName[name]
        pid?.let { placementByPid[it]?.second }?.let { return it }
        procNames.forEach { (other, otherName) ->
            if (otherName == name) placementByPid[other]?.second?.let { return it }
        }
        return null
    }

    private fun threadPct(owner: String, threadName: String, seconds: Double): Double {
        var ticks = 0L
        threadInterval.forEach { (tid, value) ->
            if (threadOwner[tid] == owner && threadLastName[tid] == threadName) ticks += value
        }
        return pct(ticks, seconds)
    }

    /** Main thread tid equals the process pid; `comm` is the truncated package name. */
    private fun mainPct(owner: String, seconds: Double): Double {
        val live = livePidByName[owner]
        val liveTicks = live?.let { threadInterval[it] } ?: 0L
        if (liveTicks > 0L) return pct(liveTicks, seconds)
        procNames.forEach { (pid, name) ->
            if (name == owner) {
                val ticks = threadInterval[pid] ?: 0L
                if (ticks > 0L) return pct(ticks, seconds)
            }
        }
        return 0.0
    }

    companion object {
        const val CAMD_APP = "vad.dashing.camd"
        const val CAMD_GRAB = "camd_grab"
        const val TBM_APP = "vad.dashing.tbox"
        const val RENDER_THREAD = "RenderThread"
        const val TOP_APP = "/top-app"

        /** Order of the values in the sampler's `UK` record. */
        private val SAMPLER_KINDS =
            listOf(MemoryKind.JAVA, MemoryKind.NATIVE, MemoryKind.CODE, MemoryKind.GPU, MemoryKind.OTHER)
    }
}
