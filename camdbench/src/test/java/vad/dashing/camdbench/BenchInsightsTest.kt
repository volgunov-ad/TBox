package vad.dashing.camdbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchInsightsTest {

    private fun interval(
        start: Double,
        render: Double,
        tbm: Double = render + 20,
        main: Double = 12.0,
        gpu: Double? = 40.0,
        tbmSet: String = "/top-app",
        benchSet: String = "/foreground",
        dclSet: String? = null,
    ) = BenchAccumulator.Interval(
        startSec = start,
        endSec = start + 2.0,
        tbmPct = tbm,
        renderPct = render,
        mainPct = main,
        gpuPct = gpu,
        tbmCpuset = tbmSet,
        benchCpuset = benchSet,
        dclCpuset = dclSet,
    )

    @Test
    fun expensiveAndCheapDrawingBecomeTwoPhases() {
        val intervals = (0 until 20).map { interval(it * 2.0, 7.0) } +
            (20 until 50).map { interval(it * 2.0, 24.0) } +
            (50 until 70).map { interval(it * 2.0, 8.0) }
        val phases = BenchInsights.phases(intervals)
        assertEquals(3, phases.size)
        assertEquals(BenchInsights.DrawKind.CHEAP, phases[0].kind)
        assertEquals(BenchInsights.DrawKind.EXPENSIVE, phases[1].kind)
        assertEquals(BenchInsights.DrawKind.CHEAP, phases[2].kind)
        assertEquals(24.0, phases[1].renderPct, 1.5)
        assertTrue(phases[1].tbmFrontShare > 0.9)
    }

    @Test
    fun alternatingShortStepsBecomeOnePhaseOfTheRightKind() {
        val cheap = (0 until 20).map { interval(it * 2.0, 7.0) }
        val alternating = (0 until 30).flatMap { step ->
            val render = if (step % 2 == 0) 25.0 else 13.5
            (0 until 5).map { sample -> interval(40.0 + step * 10.0 + sample * 2.0, render) }
        }
        val phases = BenchInsights.phases(cheap + alternating)
        assertTrue(phases.size >= 2)
        assertEquals(BenchInsights.DrawKind.CHEAP, phases.first().kind)
        val later = phases.last()
        assertEquals(BenchInsights.DrawKind.EXPENSIVE, later.kind)
        assertTrue(later.renderPct >= BenchInsights.EXPENSIVE_RENDER_PCT)
        assertTrue(phases.none { it.kind == BenchInsights.DrawKind.CHEAP && it.renderPct >= BenchInsights.CHEAP_RENDER_PCT })
    }

    @Test
    fun restartedTbmUsesTheNewPid() {
        val acc = BenchAccumulator()
        val lines = ArrayList<String>()
        lines += listOf("K 100", "N 8", "T 0 0", "C 0 0")
        lines += listOf("P 100 0 vad.dashing.tbox", "H 100 100 0 ad.dashing.tbox", "A 100 0-7 /foreground")
        var ticks = 0L
        var cpu = 0L
        var idle = 0L
        for (sample in 1..2) {
            ticks += 20
            cpu += 1600
            idle += 1200
            lines += listOf(
                "T ${sample * 2000} 0", "C $cpu $idle",
                "P 100 $ticks vad.dashing.tbox", "H 100 100 $ticks ad.dashing.tbox",
            )
        }
        var newTicks = 0L
        for (sample in 3..10) {
            newTicks += 20
            cpu += 1600
            idle += 1200
            lines += listOf(
                "T ${sample * 2000} 0", "C $cpu $idle",
                "P 200 $newTicks vad.dashing.tbox", "H 200 200 $newTicks ad.dashing.tbox",
                "A 200 0-7 /top-app",
            )
        }
        lines += "E"
        lines.forEach(acc::feed)
        val snapshot = acc.snapshot()
        // The interval that closes as the new pid appears still belongs to the previous sample.
        val after = snapshot.intervals.filter { it.startSec >= 6.0 }
        assertTrue(after.isNotEmpty())
        after.forEach { interval ->
            assertEquals("/top-app", interval.tbmCpuset)
            assertEquals(10.0, interval.mainPct, 1e-9)
        }
        val placement = snapshot.placement("vad.dashing.tbox")!!
        val clockTop = placement.cpusetsByClock.first { it.first == "/top-app" }.second
        val clockFg = placement.cpusetsByClock.firstOrNull { it.first == "/foreground" }?.second ?: 0.0
        assertTrue("top $clockTop fg $clockFg", clockTop > 0.6 && clockFg < 0.4)
    }

    @Test
    fun shortLivedSameNamePidDoesNotInflateTheLiveProcess() {
        val acc = BenchAccumulator()
        val lines = ArrayList<String>()
        lines += listOf("K 100", "N 8", "T 0 0", "C 0 0")
        lines += listOf(
            "P 100 1000 vad.dashing.tbox", "H 100 100 400 ad.dashing.tbox", "A 100 0-7 /top-app",
            "P 1 5000 init",
        )
        var tbmTicks = 1000L
        var initTicks = 5000L
        var cpu = 0L
        var idle = 0L
        for (sample in 1..6) {
            tbmTicks += 80
            initTicks += 2
            cpu += 1600
            idle += 1200
            lines += listOf(
                "T ${sample * 2000} 0", "C $cpu $idle",
                "P 100 $tbmTicks vad.dashing.tbox", "H 100 100 ${400 + sample * 20} ad.dashing.tbox",
                "P 1 $initTicks init",
            )
            if (sample == 3) {
                // Same sample: a short-lived child still named like TBM, and a second init.
                lines += listOf(
                    "P 200 12 vad.dashing.tbox", "H 200 200 12 ad.dashing.tbox",
                    "P 9 3 init",
                )
            }
        }
        lines += "E"
        lines.forEach(acc::feed)
        val snapshot = acc.snapshot()
        val tbm = snapshot.process("vad.dashing.tbox")!!
        // 80 ticks every 2 s = 40 %, plus the child's 12 ticks once.
        assertEquals(41.0, tbm.avgPct, 1e-9)
        assertTrue("tbm max ${tbm.maxPct}", tbm.maxPct < 50.0)
        snapshot.intervals.forEach { interval ->
            assertEquals("/top-app", interval.tbmCpuset)
            assertTrue("tbm interval ${interval.tbmPct}", interval.tbmPct < 50.0)
        }
        val init = snapshot.process("init")!!
        assertTrue("init avg ${init.avgPct} max ${init.maxPct}", init.avgPct < 5.0 && init.maxPct < 10.0)
    }

    @Test
    fun missingCpusetRecordsAreReportedAsNoData() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8",
            "T 0 0", "C 0 0",
            "P 10 0 vad.dashing.tbox", "H 10 11 0 RenderThread",
            "T 2000 0", "C 1600 1200",
            "P 10 40 vad.dashing.tbox", "H 10 11 20 RenderThread",
            "E",
        ).forEach(acc::feed)
        val snapshot = acc.snapshot()
        assertFalse(snapshot.hasCpuset)
        val text = BenchReport.text(
            BenchRun(
                startedAt = "t", camdVersion = "нет", grabVersion = "?",
                statusStart = "", statusEnd = "", grabCopy = emptyList(),
                recorderSegments = emptyList(), segmentFps = emptyList(), recorderFolder = null,
            ),
            snapshot,
        )
        assertTrue(text, text.contains("нет данных о группах cpuset"))
        assertFalse(text, text.contains("не был впереди"))
    }

    @Test
    fun shortBlipIsAbsorbedIntoTheNeighbour() {
        val intervals = (0 until 20).map { interval(it * 2.0, 24.0) } +
            listOf(interval(40.0, 7.0), interval(42.0, 7.0)) +
            (22 until 40).map { interval(it * 2.0, 24.0) }
        val phases = BenchInsights.phases(intervals)
        assertEquals(1, phases.size)
        assertEquals(BenchInsights.DrawKind.EXPENSIVE, phases.single().kind)
    }

    @Test
    fun switchesAndBenchFrontRangesFollowCpuset() {
        val intervals = listOf(
            interval(0.0, 8.0, benchSet = "/top-app", tbmSet = "/foreground"),
            interval(2.0, 8.0, benchSet = "/top-app", tbmSet = "/foreground"),
            interval(4.0, 8.0, benchSet = "/foreground", tbmSet = "/top-app"),
            interval(6.0, 8.0, benchSet = "/foreground", tbmSet = "/top-app"),
        )
        val switches = BenchInsights.switches(intervals)
        assertEquals(2, switches.size)
        assertEquals("foreground", switches[0].tbm)
        assertEquals("впереди", switches[0].bench)
        assertEquals("впереди", switches[1].tbm)
        val ranges = BenchInsights.benchFrontRanges(intervals)
        assertEquals(listOf(0.0 to 4.0), ranges)
        val without = BenchInsights.totals(intervals, skipBenchFront = true)!!
        assertEquals(4.0, without.seconds, 1e-9)
    }

    @Test
    fun clockCpusetShareIsNotWeightedByCpuTime() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8",
            "T 0 0", "C 0 0",
            "P 40 0 vad.dashing.camdbench", "A 40 0-7 /top-app",
            "T 2000 0", "C 1600 1200",
            "P 40 80 vad.dashing.camdbench",
            "T 4000 0", "C 3200 2400",
            "P 40 90 vad.dashing.camdbench", "A 40 0-7 /foreground",
            "T 6000 0", "C 4800 3600",
            "P 40 100 vad.dashing.camdbench",
            "E",
        ).forEach(acc::feed)
        val placement = acc.snapshot().placement(OurApps.BENCH)!!
        val cpuTop = placement.cpusets.first { it.first == "/top-app" }.second
        val clockTop = placement.cpusetsByClock.first { it.first == "/top-app" }.second
        assertTrue("cpu $cpuTop clock $clockTop", cpuTop > clockTop + 0.2)
        val text = BenchReport.text(
            BenchRun(
                startedAt = "t", camdVersion = "нет", grabVersion = "?",
                statusStart = "", statusEnd = "", grabCopy = emptyList(),
                recorderSegments = emptyList(), segmentFps = emptyList(), recorderFolder = null,
            ),
            acc.snapshot(),
        )
        assertTrue(text, text.contains("по времени процессора"))
        assertTrue(text, text.contains("по часам"))
        assertTrue(text, text.contains("== Передний план =="))
        assertTrue(text, text.contains("== Экран этого теста =="))
    }
}
