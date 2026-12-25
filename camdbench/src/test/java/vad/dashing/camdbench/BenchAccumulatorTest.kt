package vad.dashing.camdbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchAccumulatorTest {

    private fun feed(text: String): BenchAccumulator =
        BenchAccumulator().also { acc -> text.trimIndent().lines().forEach(acc::feed) }

    // Two cores, 100 ticks/s, samples 2 s apart: each interval has 400 ticks of total CPU.
    private val twoSamples = """
        K 100
        N 2
        ZT 0 cpu-0
        T 1000 1700000000000
        C 10000 8000
        F 0 1000000
        F 1 2000000
        Z 0 40000
        M 512000
        P 10 500 vad.dashing.camd
        H 10 11 100 camd-rec-4
        H 10 12 50 RenderThread
        P 20 300 camd_grab
        P 30 1000 surfaceflinger
        T 3000 1700000002000
        C 10400 8200
        F 0 1500000
        F 1 2000000
        Z 0 50000
        M 256000
        P 10 600 vad.dashing.camd
        H 10 11 180 camd-rec-4
        P 20 400 camd_grab
        E
    """

    @Test
    fun cpuBusyIsShareOfAllCores() {
        val s = feed(twoSamples).snapshot()
        assertEquals(2, s.samples)
        assertEquals(2.0, s.durationSec, 1e-9)
        assertEquals(2, s.cores)
        // 400 total, 200 idle in the interval.
        assertEquals(50.0, s.cpuBusyPct, 1e-9)
        assertEquals(50.0, s.cpuBusyMaxPct, 1e-9)
        assertTrue(s.ended)
    }

    @Test
    fun processPercentIsOfOneCore() {
        val s = feed(twoSamples).snapshot()
        // 100 ticks over 2 s at 100 Hz = 0.5 core.
        assertEquals(50.0, s.process("vad.dashing.camd")!!.avgPct, 1e-9)
        assertEquals(50.0, s.process("camd_grab")!!.avgPct, 1e-9)
        // Not printed in the second sample: idle, not missing.
        assertEquals(0.0, s.process("surfaceflinger")!!.avgPct, 1e-9)
    }

    @Test
    fun threadsAreKeyedByOwnerAndName() {
        val s = feed(twoSamples).snapshot()
        val rec = s.threads.first { it.name == "vad.dashing.camd/camd-rec-4" }
        assertEquals(40.0, rec.avgPct, 1e-9)
        assertEquals(0.0, s.threads.first { it.name == "vad.dashing.camd/RenderThread" }.avgPct, 1e-9)
    }

    @Test
    fun renamedThreadIsCountedByTid() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 10 0 vad.dashing.tbox
            H 10 77 0 Thread-100
            H 10 78 0 RenderThread
            T 2000 0
            C 200 100
            P 10 40 vad.dashing.tbox
            H 10 77 20 Thread-226
            H 10 78 10 RenderThread
            Q 77 6 20
            E
            """,
        ).snapshot()
        val renamed = s.threads.single { it.name.contains("имя менялось") }
        assertEquals("vad.dashing.tbox/Thread-226 (tid 77, имя менялось)", renamed.name)
        assertEquals(10.0, renamed.avgPct, 1e-9)
        assertTrue(s.threads.none { it.name == "vad.dashing.tbox/Thread-100" })
        assertTrue(s.threads.none { it.name == "vad.dashing.tbox/Thread-226" })
        assertEquals(5.0, s.threads.first { it.name == "vad.dashing.tbox/RenderThread" }.avgPct, 1e-9)
        assertEquals(6, s.threadCores.getValue(renamed.name).single().first)
    }

    @Test
    fun reusedTidKeepsTheEarlierThreadCpu() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 10 0 vad.dashing.tbox
            H 10 77 0 worker
            T 2000 0
            C 200 100
            P 10 20 vad.dashing.tbox
            H 10 77 20 worker
            Q 77 3 20
            T 4000 0
            C 400 200
            P 10 25 vad.dashing.tbox
            H 10 77 5 other
            E
            """,
        ).snapshot()
        assertEquals(5.0, s.threads.first { it.name == "vad.dashing.tbox/worker" }.avgPct, 1e-9)
        assertEquals(1.25, s.threads.first { it.name == "vad.dashing.tbox/other" }.avgPct, 1e-9)
        assertEquals(3, s.threadCores.getValue("vad.dashing.tbox/worker").single().first)
    }

    @Test
    fun twoThreadsWithTheSameNameStaySeparate() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 10 0 vad.dashing.tbox
            H 10 21 0 DefaultDispatch
            H 10 22 0 DefaultDispatch
            T 2000 0
            C 200 100
            P 10 30 vad.dashing.tbox
            H 10 21 20 DefaultDispatch
            H 10 22 10 DefaultDispatch
            E
            """,
        ).snapshot()
        assertEquals(10.0, s.threads.first { it.name == "vad.dashing.tbox/DefaultDispatch (tid 21)" }.avgPct, 1e-9)
        assertEquals(5.0, s.threads.first { it.name == "vad.dashing.tbox/DefaultDispatch (tid 22)" }.avgPct, 1e-9)
    }

    @Test
    fun freqZonesAndMemory() {
        val s = feed(twoSamples).snapshot()
        assertEquals(1250.0, s.freqMhz[0], 1e-9)
        assertEquals(2000.0, s.freqMhz[1], 1e-9)
        assertEquals(1000.0, s.freqMinMhz[0], 1e-9)
        assertEquals(1500.0, s.freqMaxMhz[0], 1e-9)
        assertEquals(2000.0, s.freqMinMhz[1], 1e-9)
        assertEquals(2000.0, s.freqMaxMhz[1], 1e-9)
        assertNull(s.gpu)
        assertNull(s.gpuNodes)
        assertEquals("cpu-0", s.zones.single().name)
        assertEquals(45.0, s.zones.single().avgC, 1e-9)
        assertEquals(50.0, s.zones.single().maxC, 1e-9)
        assertEquals(250L, s.memAvailableMinMb)
    }

    @Test
    fun processStartedDuringRunCountsFromZero() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            T 1000 0
            C 100 50
            P 40 30 newproc
            E
            """,
        ).snapshot()
        assertEquals(30.0, s.process("newproc")!!.avgPct, 1e-9)
    }

    @Test
    fun reusedPidWithLowerTicksIsANewProcess() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 7 1000 old
            T 1000 0
            C 100 0
            P 7 20 fresh
            E
            """,
        ).snapshot()
        assertEquals(20.0, s.process("fresh")!!.avgPct, 1e-9)
        assertEquals(0.0, s.process("old")!!.avgPct, 1e-9)
    }

    @Test
    fun peakIsTheBusiestInterval() {
        val s = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 1 0 a
            T 1000 0
            C 100 90
            P 1 10 a
            T 2000 0
            C 200 110
            P 1 90 a
            E
            """,
        ).snapshot()
        assertEquals(45.0, s.process("a")!!.avgPct, 1e-9)
        assertEquals(80.0, s.process("a")!!.maxPct, 1e-9)
        assertEquals(80.0, s.cpuBusyMaxPct, 1e-9)
        assertEquals(45.0, s.cpuBusyPct, 1e-9)
    }

    @Test
    fun liveShowsTheLastClosedInterval() {
        val acc = feed(
            """
            K 100
            N 1
            T 0 0
            C 0 0
            P 10 0 vad.dashing.camd
            T 1000 0
            C 100 75
            P 10 25 vad.dashing.camd
            T 2000 0
            """,
        )
        val live = acc.live()
        assertEquals(25.0, live.cpuBusyPct, 1e-9)
        assertEquals(25.0, live.camdPct, 1e-9)
        assertEquals(0.0, live.grabPct, 1e-9)
        assertFalse(acc.snapshot().ended)
    }

    // kB, 1024 = 1 MB. Read before the first sample, during the second one and at the end: the
    // last sample has a reading of its own, which the final one with the kinds replaces.
    private val memoryRun = """
        K 100
        N 8
        MT 8388608 2097152
        U 10 102400 150000 0 20480 vad.dashing.tbox
        UK 10 30720 51200 10240 20480 10240
        U 20 51200 60000 1024 0 vad.dashing.camdbench
        UK 20 10240 20480 10240 0 10240
        U 30 10240 20000 0 0 dclwm
        UK 30 5120 5120 0 0 0
        T 0 0
        M 4194304 0
        T 10000 0
        M 3145728 10240
        U 10 153600 200000 0 20480 vad.dashing.tbox
        U 20 51200 60000 1024 0 vad.dashing.camdbench
        U 40 61440 90000 0 10240 ras.dashing.tbox.launcher
        T 20000 0
        M 2097152 5120
        U 10 158720 200000 0 20480 vad.dashing.tbox
        U 20 51200 60000 1024 0 vad.dashing.camdbench
        U 40 61440 90000 0 10240 ras.dashing.tbox.launcher
        U 10 163840 210000 2048 20480 vad.dashing.tbox
        UK 10 81920 61440 10240 20480 10240
        U 20 51200 60000 1024 0 vad.dashing.camdbench
        UK 20 10240 20480 10240 0 10240
        U 40 63488 90000 0 10240 ras.dashing.tbox.launcher
        UK 40 20480 20480 10240 20480 2048
        E
    """

    @Test
    fun processMemoryIsPssWithSwapAndGpu() {
        val memory = feed(memoryRun).snapshot().ourMemory!!
        assertEquals(3, memory.readings)
        assertTrue(memory.hasGpu)
        assertEquals(
            listOf("vad.dashing.tbox", "ras.dashing.tbox.launcher", "vad.dashing.camdbench", "dclwm"),
            memory.processes.map { it.name },
        )
        val tbox = memory.processes[0]
        assertEquals(120.0, tbox.startMb!!, 1e-9)
        assertEquals(182.0, tbox.endMb!!, 1e-9)
        assertEquals(182.0, tbox.maxMb, 1e-9)
        assertEquals((120.0 + 170.0 + 182.0) / 3, tbox.avgMb, 1e-9)
        assertEquals(62.0, tbox.growthMb!!, 1e-9)
        // 20 s run: windows are the two halves. Readings 120 @0 s, 170 @10 s, 182 @20 s.
        assertEquals(145.0, tbox.firstWindowMedianMb!!, 1e-9)
        assertEquals(176.0, tbox.lastWindowMedianMb!!, 1e-9)
        assertEquals(31.0, tbox.medianGrowthMb!!, 1e-9)
        assertEquals(20.0, tbox.peakAtSec!!, 1e-9)
        assertFalse(tbox.isRss)
    }

    @Test
    fun memoryKindsAreKeptForTheStartAndTheEnd() {
        val tbox = feed(memoryRun).snapshot().ourMemory!!.processes[0]
        assertEquals(30.0, tbox.startKinds.getValue(BenchAccumulator.MemoryKind.JAVA), 1e-9)
        assertEquals(80.0, tbox.endKinds.getValue(BenchAccumulator.MemoryKind.JAVA), 1e-9)
        assertEquals(60.0, tbox.endKinds.getValue(BenchAccumulator.MemoryKind.NATIVE), 1e-9)
        assertEquals(10.0, tbox.endKinds.getValue(BenchAccumulator.MemoryKind.CODE), 1e-9)
        assertEquals(20.0, tbox.endKinds.getValue(BenchAccumulator.MemoryKind.GPU), 1e-9)
        assertEquals(2.0, tbox.endKinds.getValue(BenchAccumulator.MemoryKind.SWAP), 1e-9)
        assertEquals(tbox.endMb!!, tbox.endKinds.values.sum(), 1e-9)
    }

    @Test
    fun processThatRanOnlyPartOfTheTimeHasNoGrowth() {
        val processes = feed(memoryRun).snapshot().ourMemory!!.processes.associateBy { it.name }
        val launcher = processes.getValue(OurApps.DCL_LAUNCHER)
        assertNull(launcher.startMb)
        assertEquals(72.0, launcher.endMb!!, 1e-9)
        assertEquals(71.0, launcher.avgMb, 1e-9)
        assertNull(launcher.growthMb)
        val window = processes.getValue(OurApps.DCL_WM)
        assertEquals(10.0, window.avgMb, 1e-9)
        assertNull(window.endMb)
        assertTrue(window.endKinds.isEmpty())
    }

    @Test
    fun totalMemorySumsEachReadingWithoutThisTest() {
        val total = feed(memoryRun).snapshot().ourMemory!!.total
        assertEquals(130.0, total.startMb!!, 1e-9)
        assertEquals(254.0, total.endMb!!, 1e-9)
        assertEquals(254.0, total.maxMb, 1e-9)
        assertEquals((130.0 + 240.0 + 254.0) / 3, total.avgMb, 1e-9)
    }

    @Test
    fun systemMemoryAndSwap() {
        val system = feed(memoryRun).snapshot().systemMemory!!
        assertEquals(8192.0, system.totalMb, 1e-9)
        assertEquals(3072.0, system.availableAvgMb, 1e-9)
        assertEquals(4096.0, system.availableStartMb, 1e-9)
        assertEquals(2048.0, system.availableEndMb, 1e-9)
        assertEquals(2048.0, system.swapTotalMb, 1e-9)
        assertEquals(10.0, system.swapMaxMb, 1e-9)
    }

    @Test
    fun withoutPssTheMemoryIsRss() {
        val memory = feed(
            """
            U 10 -1 20480 1024 -1 vad.dashing.tbox
            U 20 2048 9000 0 0 dclwm
            U 21 1024 9000 0 0 dclwm
            T 0 0
            """,
        ).snapshot().ourMemory!!
        assertEquals(21.0, memory.processes[0].avgMb, 1e-9)
        assertTrue(memory.processes[0].isRss)
        // Two processes under one name are one row.
        assertEquals(3.0, memory.processes[1].avgMb, 1e-9)
        assertFalse(memory.processes[1].isRss)
        assertTrue(memory.total.isRss)
        assertFalse(memory.hasGpu)
    }

    @Test
    fun liveMemoryIsTheLastCompleteReading() {
        val lines = memoryRun.trimIndent().lines()
        val acc = BenchAccumulator()
        lines.take(lines.indexOf("T 0 0")).forEach(acc::feed)
        assertEquals(0.0, acc.live().ourMemoryMb, 1e-9)
        acc.feed("T 0 0")
        assertEquals(130.0, acc.live().ourMemoryMb, 1e-9)
        lines.subList(lines.indexOf("T 0 0") + 1, lines.indexOf("T 20000 0")).forEach(acc::feed)
        assertEquals(130.0, acc.live().ourMemoryMb, 1e-9)
        acc.feed("T 20000 0")
        assertEquals(240.0, acc.live().ourMemoryMb, 1e-9)
    }

    @Test
    fun gpuBusyClockAndCeiling() {
        val s = feed(
            """
            K 100
            N 8
            GX 800000
            T 0 0
            GB 10
            GF 300000
            T 2000 0
            GB 80
            GF 800000
            T 4000 0
            GB 40
            GF 576000
            E
            """,
        ).snapshot()
        val gpu = s.gpu!!
        assertEquals((10 + 80 + 40) / 3.0, gpu.avgPct, 1e-9)
        assertEquals(80.0, gpu.maxPct, 1e-9)
        assertEquals((300000 + 800000 + 576000) / 3.0 / 1000.0, gpu.avgMhz!!, 1e-9)
        assertEquals(300.0, gpu.minMhz!!, 1e-9)
        assertEquals(800.0, gpu.maxMhz!!, 1e-9)
        assertEquals(800.0, gpu.ceilingMhz!!, 1e-9)
    }

    @Test
    fun missingGpuNodesAreRecorded() {
        val s = feed(
            """
            K 100
            N 8
            GN - - -
            T 0 0
            T 2000 0
            E
            """,
        ).snapshot()
        assertNull(s.gpu)
        assertEquals("-", s.gpuNodes!!.busy)
        assertEquals("-", s.gpuNodes!!.clock)
        assertEquals("-", s.gpuNodes!!.ceiling)
        assertFalse(s.gpuNodes!!.busyPresent)
    }

    @Test
    fun kgsl3d0GpuNodeIsKeptWithBusySamples() {
        val s = feed(
            """
            K 100
            N 8
            GN /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/clock_mhz -
            T 0 0
            GB 10
            GF 300000
            T 2000 0
            GB 30
            GF 400000
            E
            """,
        ).snapshot()
        assertEquals(20.0, s.gpu!!.avgPct, 1e-9)
        assertEquals("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", s.gpuNodes!!.busy)
        assertEquals("/sys/class/kgsl/kgsl-3d0/clock_mhz", s.gpuNodes!!.clock)
        assertEquals("-", s.gpuNodes!!.ceiling)
    }

    @Test
    fun gpuBusyWithoutClockKeepsBusyOnly() {
        val s = feed(
            """
            K 100
            N 2
            T 0 0
            GB 55
            T 2000 0
            GB 65
            E
            """,
        ).snapshot()
        val gpu = s.gpu!!
        assertEquals(60.0, gpu.avgPct, 1e-9)
        assertEquals(65.0, gpu.maxPct, 1e-9)
        assertNull(gpu.avgMhz)
        assertNull(gpu.ceilingMhz)
    }

    @Test
    fun emptyInputIsSafe() {
        val s = BenchAccumulator().snapshot()
        assertEquals(0, s.samples)
        assertEquals(0.0, s.cpuBusyPct, 1e-9)
        assertNull(s.process("vad.dashing.camd"))
        assertNotNull(s.freqMhz)
        assertNull(s.ourMemory)
        assertNull(s.systemMemory)
    }
}
