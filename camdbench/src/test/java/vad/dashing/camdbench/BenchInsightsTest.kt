package vad.dashing.camdbench

import org.junit.Assert.assertEquals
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
