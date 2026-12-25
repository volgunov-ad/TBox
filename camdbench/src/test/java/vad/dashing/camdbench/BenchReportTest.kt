package vad.dashing.camdbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchReportTest {

    private fun snapshot(camdTicks: Long, grabTicks: Long, seconds: Int = 300): BenchAccumulator.Snapshot {
        val acc = BenchAccumulator()
        val lines = listOf(
            "K 100", "N 8",
            "T 0 0", "C 0 0",
            "P 10 0 vad.dashing.camd", "H 10 11 0 camd-rec-4", "P 20 0 camd_grab",
            "T ${seconds * 1000} 0", "C ${seconds * 800L} ${seconds * 600L}",
            "P 10 $camdTicks vad.dashing.camd", "H 10 11 ${camdTicks / 2} camd-rec-4", "P 20 $grabTicks camd_grab",
            "E",
        )
        lines.forEach(acc::feed)
        return acc.snapshot()
    }

    private fun run(
        statusStart: String = "OK windows=none rec_active=1",
        statusEnd: String = "OK windows=none rec_active=1",
        camd: String = "0.9.4 (22)",
        identity: BenchIdentity = BenchIdentity(
            tbmVersion = "1.2.40 (240)",
            benchVersion = "1.4.1 (9)",
            dclVersion = "0.8.2 (82)",
            huModel = "X50 (TINNOVE, Android 9)",
        ),
    ) = BenchRun(
        startedAt = "2026-11-25 10:00:00",
        camdVersion = camd,
        grabVersion = "4",
        statusStart = statusStart,
        statusEnd = statusEnd,
        grabCopy = listOf(BenchLogs.GrabCopy(4, 750, 25.0, 9.5, 15.0)),
        recorderSegments = emptyList(),
        segmentFps = listOf(BenchLogs.SegmentFps(4, "cam4_x.mp4", 751, 60.0)),
        recorderFolder = "/storage/usb/dvr",
        identity = identity,
    )

    @Test
    fun reportHasHeadlineNumbers() {
        val text = BenchReport.text(run(), snapshot(camdTicks = 15_000, grabTicks = 9_000))
        assertTrue(text, text.contains("camd (приложение): 50.0 % ядра"))
        assertTrue(text, text.contains("camd_grab (root):  30.0 % ядра"))
        assertTrue(text, text.contains("Занято в среднем: 25.0 %"))
        assertTrue(text, text.contains("cam4: 12.5 кадр/с"))
        assertTrue(text, text.contains("memcpy сред. 9.50 мс"))
        assertTrue(text, text.contains("vad.dashing.camd/camd-rec-4"))
        assertTrue(text, text.contains("TBM: 1.2.40 (240)"))
        assertTrue(text, text.contains("Нагрузка ГУ: 1.4.1 (9)"))
        assertTrue(text, text.contains("DCL: 0.8.2 (82)"))
        assertTrue(text, text.contains("ГУ: X50 (TINNOVE, Android 9)"))
    }

    @Test
    fun warningsCatchAnUnfairRun() {
        val warnings = BenchReport.warnings(
            run(statusStart = "OK windows=4 rec_active=1", statusEnd = "OK windows=4 rec_active=0"),
            snapshot(100, 100, seconds = 60),
        )
        assertEquals(3, warnings.size)
        assertTrue(warnings[0].contains("регистратор"))
        assertTrue(warnings[1].contains("окна"))
        assertTrue(warnings[2].contains("2 минут"))
    }

    @Test
    fun summaryRoundTripsIntoComparison() {
        val a = BenchCompare.parse(BenchReport.summary(run(), snapshot(15_000, 9_000)))
        val b = BenchCompare.parse(BenchReport.summary(run(camd = "0.9.5 (23)"), snapshot(12_000, 9_000)))
        assertEquals("0.9.4 (22)", a.info["camd"])
        assertEquals("1.2.40 (240)", a.info["tbm"])
        assertEquals("1.4.1 (9)", a.info["huload"])
        assertEquals("0.8.2 (82)", a.info["dcl"])
        assertEquals("X50 (TINNOVE, Android 9)", a.info["hu"])
        assertEquals(50.0, a.metrics.getValue("camd_app_pct"), 1e-9)
        assertEquals(80.0, a.metrics.getValue("camd_total_pct"), 1e-9)
        assertEquals(2.0, a.metrics.getValue("cpu_cores_used"), 1e-9)
        assertEquals(12.5, a.fps.getValue("cam4"), 1e-9)
        assertEquals(9.5, a.copyAvgMs.getValue("cam4"), 1e-9)
        assertEquals(25.0, a.threads.getValue("vad.dashing.camd/camd-rec-4"), 1e-9)
        assertTrue(a.warnings.isEmpty())

        val text = BenchCompare.text(a, b, "run-a", "run-b")
        val camdRow = text.lines().first { it.startsWith("camd (приложение), % ядра") }
        assertTrue(camdRow, camdRow.contains("50.00") && camdRow.contains("40.00") && camdRow.contains("-10.00") && camdRow.contains("0.80"))
        assertTrue(text, text.contains("0.9.5 (23)"))
        assertTrue(text, text.contains("A: run-a — TBM 1.2.40 (240), camd 0.9.4 (22)"))
        val othersRow = text.lines().first { it.startsWith("Всё остальное (не camd)") }
        assertTrue(othersRow, othersRow.contains("120.00"))
    }

    @Test
    fun compareWithoutCamdHidesCamdRows() {
        val idle = "format\t1\ninfo\ttbm\t1.2.62-ru (262)\ninfo\tstarted\t2026-12-24 09:38:48\n" +
            "info\tstatus_start\tOK windows=none rec_active=0\n" +
            "info\tstatus_end\tOK windows=none rec_active=0\n" +
            "metric\tcamd_app_pct\t0\nmetric\tcpu_busy_pct\t10\n"
        val a = BenchCompare.parse(idle)
        val b = BenchCompare.parse(idle.replace("cpu_busy_pct\t10", "cpu_busy_pct\t12"))
        assertTrue(!BenchCompare.camdInvolved(a))
        val text = BenchCompare.text(a, b, "huload_a", "huload_b")
        assertTrue(text, text.contains("A: huload_a — TBM 1.2.62-ru (262), 2026-12-24 09:38:48"))
        assertTrue(text, !text.contains("camd (приложение)"))
        assertTrue(text, !text.contains("Всё остальное (не camd)"))
        assertTrue(text, !text.contains("camd_grab: memcpy"))
        assertTrue(text, !text.contains("Фактическая частота записи"))
    }

    @Test
    fun compareShowsDashForMissingValues() {
        val a = BenchCompare.parse("format\t1\nmetric\tcamd_app_pct\t10\n")
        val b = BenchCompare.parse("format\t1\nmetric\tcamd_app_pct\t5\ncopy\tcam4\t3.0\t4.0\n")
        val text = BenchCompare.text(a, b, "a", "b")
        val copyRow = text.lines().first { it.startsWith("cam4") }
        assertTrue(copyRow, copyRow.contains("—"))
    }

    @Test
    fun ourAppsAndDclGetProcessAndThreadSections() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "T 0 0", "C 0 0",
            "P 30 0 vad.dashing.tbox", "H 30 31 0 main", "H 30 32 0 mbcan-state-apply",
            "P 40 0 ras.dashing.tbox.launcher", "H 40 41 0 RenderThread",
            "P 50 0 dclwm", "P 60 0 surfaceflinger",
            "T 100000 0", "C 80000 60000",
            "P 30 2000 vad.dashing.tbox", "H 30 31 1500 main", "H 30 32 500 mbcan-state-apply",
            "P 40 1000 ras.dashing.tbox.launcher", "H 40 41 1000 RenderThread",
            "P 50 100 dclwm", "P 60 3000 surfaceflinger",
            "E",
        ).forEach(acc::feed)
        val s = acc.snapshot()
        val text = BenchReport.text(run(), s)
        assertTrue(text, text.contains("Лаунчер: DCL (ras.dashing.tbox.launcher)"))
        assertTrue(text, text.contains("== Наши приложения и DCL =="))
        assertTrue(text, text.contains("vad.dashing.tbox (TBox Monitor)"))
        assertTrue(text, text.contains("dclwm (DCL окна, root)"))
        assertTrue(text, text.contains("== Потоки ras.dashing.tbox.launcher (DCL лаунчер): 10.0 % ядра =="))
        assertTrue(text, text.contains("vad.dashing.tbox/mbcan-state-apply"))
        val ours = text.substringAfter("== Наши приложения и DCL ==").substringBefore("\n\n")
        assertTrue(ours, !ours.contains("surfaceflinger"))
        assertTrue(ours, ours.lines().last().contains("31.0") && ours.lines().last().contains("всего"))

        val a = BenchCompare.parse(BenchReport.summary(run(), s))
        assertEquals(5.0, a.threads.getValue("vad.dashing.tbox/mbcan-state-apply"), 1e-9)
        val compare = BenchCompare.text(a, a, "a", "b")
        assertTrue(compare, compare.contains("== Наши приложения и DCL, % ядра =="))
        assertTrue(compare, compare.contains("== Потоки vad.dashing.tbox (TBox Monitor), % ядра =="))
        val row = compare.lines().first { it.startsWith("mbcan-state-apply") }
        assertTrue(row, row.contains("5.00") && row.contains("+0.00"))
    }

    @Test
    fun labelsKeepServiceProcessSuffix() {
        assertEquals("vad.dashing.tbox:api (TBox Monitor, api)", OurApps.label("vad.dashing.tbox:api"))
        assertEquals("vad.dashing.rootsvc.daemon.ServiceMain (служба TBox Root)", OurApps.label("vad.dashing.rootsvc.daemon.ServiceMain"))
        assertEquals("system_server", OurApps.label("system_server"))
        assertTrue(OurApps.isOurs("vad.dashing.rootsvc.daemon.ServiceMain"))
        assertTrue(OurApps.isOurs("vad.dashing.voice"))
        assertTrue(!OurApps.isOurs("com.wt.launcher3"))
    }

    @Test
    fun coresPlacementAndThreadCores() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "T 0 0", "C 0 0", "CC 0 0 0", "CC 6 0 0",
            "P 40 0 ras.dashing.tbox.launcher", "A 40 0-7 /top-app", "H 40 41 0 RenderThread",
            "T 100000 0", "C 80000 60000", "CC 0 10000 7500", "CC 6 10000 2000",
            "P 40 1000 ras.dashing.tbox.launcher", "H 40 41 1000 RenderThread",
            "Q 41 6 600", "Q 41 7 300", "Q 41 0 100",
            "T 200000 0", "C 160000 120000", "CC 0 20000 15000", "CC 6 20000 4000",
            "P 40 2000 ras.dashing.tbox.launcher", "A 40 0-5 /background", "H 40 41 2000 RenderThread",
            "Q 41 6 1000",
            "E",
        ).forEach(acc::feed)
        val s = acc.snapshot()
        assertEquals(25.0, s.cpuCores.first { it.cpu == 0 }.avgPct, 1e-9)
        assertEquals(80.0, s.cpuCores.first { it.cpu == 6 }.maxPct, 1e-9)
        val dcl = s.placement(OurApps.DCL_LAUNCHER)!!
        assertEquals("0-5", dcl.allowedCpus)
        assertEquals("/top-app", dcl.cpusets.first().first)
        assertEquals(1.0, dcl.cpusets.first().second, 1e-9)
        assertEquals(6, dcl.cores.first().first)
        assertEquals(0.8, dcl.cores.first().second, 1e-9)

        val text = BenchReport.text(run(), s)
        assertTrue(text, text.contains("cpu6: занято сред. 80.0 %"))
        assertTrue(text, text.contains("разрешённые ядра: 0-5"))
        assertTrue(text, text.contains("группа (cpuset) по времени процессора: /top-app 100 %"))
        assertTrue(text, text.contains("группа (cpuset) по часам:"))
        assertTrue(text, text.contains("ras.dashing.tbox.launcher/RenderThread  [6:80% 7:15% 0:5%]"))

        val a = BenchCompare.parse(BenchReport.summary(run(), s))
        assertEquals(80.0, a.cores.getValue("cpu6"), 1e-9)
        assertEquals(80.0, a.placement.getValue("ras.dashing.tbox.launcher@cpu6"), 1e-9)
        val compare = BenchCompare.text(a, a, "a", "b")
        assertTrue(compare, compare.contains("== Ядра: занято в среднем, % =="))
        assertTrue(compare, compare.contains("доля времени по ядрам"))
        assertTrue(compare, compare.lines().any { it.startsWith("cpu7") && it.contains("15.00") })
    }

    private fun memorySnapshot(tboxEndKb: Long, pss: Boolean = true): BenchAccumulator.Snapshot {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "MT 8388608 2097152",
            "U 30 ${if (pss) 102400 else -1} 153600 0 20480 vad.dashing.tbox",
            "UK 30 30720 51200 10240 20480 10240",
            "U 40 51200 60000 0 0 vad.dashing.camdbench", "UK 40 10240 20480 10240 0 10240",
            "T 0 0", "C 0 0", "M 4194304 0", "P 30 0 vad.dashing.tbox",
            "T 300000 0", "C 240000 180000", "M 3145728 10240", "P 30 3000 vad.dashing.tbox",
            "U 30 $tboxEndKb 200000 1024 20480 vad.dashing.tbox",
            "UK 30 30720 ${tboxEndKb - 51200} 10240 20480 10240",
            "U 40 51200 60000 0 0 vad.dashing.camdbench", "UK 40 10240 20480 10240 0 10240",
            "U 50 61440 90000 0 10240 ras.dashing.tbox.launcher", "UK 50 20480 20480 10240 20480 0",
            "E",
        ).forEach(acc::feed)
        return acc.snapshot()
    }

    @Test
    fun memoryOfOurAppsAndDclHasItsSections() {
        val s = memorySnapshot(tboxEndKb = 153600)
        assertTrue(BenchReport.warnings(run(), s).isEmpty())
        val text = BenchReport.text(run(), s)
        val system = text.substringAfter("== Память ГУ целиком ==").substringBefore("\n\n")
        assertTrue(system, system.contains("Всего 8192 МБ") && system.contains("минимум 3072 МБ") && system.contains("(-1024 МБ)"))
        assertTrue(system, system.contains("Подкачка: занято до 10 из 2048 МБ"))

        val rows = text.substringAfter("== Память наших приложений и DCL, МБ ==").substringBefore("\n\n").lines()
        fun row(end: String) = rows.first { it.endsWith(end) }.trim().split(Regex(" +")).take(6)
        assertEquals(listOf("145.5", "171.0", "120.0", "171.0"), row("(TBox Monitor)").take(4))
        assertEquals(listOf("70.0", "70.0", "—", "70.0", "—"), row("(DCL лаунчер)").take(5))
        assertEquals(listOf("50.0", "50.0", "50.0", "50.0", "+0.0"), row("(этот тест)").take(5))
        assertEquals(listOf("180.5", "241.0", "120.0", "241.0"), row("всего без этого теста").take(4))
        assertTrue(text, text.contains("рост — медиана последних двух минут"))
        assertTrue(text, text.contains("пик vad.dashing.tbox"))
        assertTrue(s.ourMemory!!.total.medianGrowthMb != null)

        val kinds = text.substringAfter("== Из чего состоит память в конце замера, МБ ==").substringBefore("\n\n")
        assertTrue(kinds, kinds.contains("vad.dashing.tbox (TBox Monitor): Java 30.0, native 100.0 (+50.0), графика 20.0, код 10.0, прочее 10.0, подкачка 1.0 (+1.0)"))
        assertTrue(kinds, kinds.contains("ras.dashing.tbox.launcher (DCL лаунчер): Java 20.0, native 20.0, графика 20.0, код 10.0\n"))
    }

    @Test
    fun memoryRoundTripsIntoComparison() {
        val a = BenchCompare.parse(BenchReport.summary(run(), memorySnapshot(tboxEndKb = 153600)))
        val b = BenchCompare.parse(BenchReport.summary(run(), memorySnapshot(tboxEndKb = 102400)))
        assertEquals(180.5, a.metrics.getValue("our_mem_avg_mb"), 1e-9)
        assertEquals(121.0, a.metrics.getValue("our_mem_growth_mb"), 1e-9)
        assertEquals(145.5, a.memory.getValue("vad.dashing.tbox"), 1e-9)
        assertEquals(100.0, a.memoryKinds.getValue("vad.dashing.tbox/native"), 1e-9)

        val text = BenchCompare.text(a, b, "a", "b")
        val total = text.lines().first { it.startsWith("Память наших и DCL в среднем, МБ") }
        assertTrue(total, total.contains("180.50") && total.contains("155.50") && total.contains("-25.00"))
        val processes = text.substringAfter("== Память наших приложений и DCL в среднем, МБ ==").substringBefore("\n\n")
        assertTrue(processes, processes.lines().any { it.startsWith("vad.dashing.tbox ") && it.contains("145.50") && it.contains("120.50") })
        val kinds = text.substringAfter("== vad.dashing.tbox (TBox Monitor): память в конце, МБ ==").substringBefore("\n\n")
        assertTrue(kinds, kinds.lines().any { it.startsWith("native ") && it.contains("100.00") && it.contains("50.00") })

        // A run of an older version has no memory: dashes instead of numbers.
        val old = BenchCompare.parse("format\t1\nmetric\tcpu_busy_pct\t10\nproc\tvad.dashing.tbox\t5\t6\n")
        val mixed = BenchCompare.text(old, b, "old", "b").lines().first { it.startsWith("Память наших и DCL в среднем, МБ") }
        assertTrue(mixed, mixed.contains("—") && mixed.contains("155.50"))
        assertTrue(!BenchCompare.text(old, old, "a", "b").contains("== Память наших приложений"))
    }

    @Test
    fun missingPssIsMarkedAndWarned() {
        val s = memorySnapshot(tboxEndKb = 153600, pss = false)
        assertTrue(BenchReport.warnings(run(), s).single().contains("RSS"))
        val text = BenchReport.text(run(), s)
        assertTrue(text, text.contains("vad.dashing.tbox (TBox Monitor) — RSS"))
        assertTrue(text, !text.contains("(DCL лаунчер) — RSS"))
    }

    @Test
    fun gpuSectionMarksTheCeilingAsASuspect() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "GX 800000",
            "T 0 0", "GB 75", "GF 800000",
            "T 2000 0", "GB 85", "GF 800000",
            "E",
        ).forEach(acc::feed)
        val s = acc.snapshot()
        val text = BenchReport.text(run(), s)
        assertTrue(text, text.contains("== Графический процессор =="))
        assertTrue(text, text.contains("Занято в среднем: 80.0 %, пик за выборку 85.0 %"))
        assertTrue(text, text.contains("Частота: средняя 800 МГц, потолок 800 МГц"))
        assertTrue(text, text.contains("GPU упирается"))

        val summary = BenchCompare.parse(BenchReport.summary(run(), s))
        assertEquals(80.0, summary.metrics.getValue("gpu_busy_avg_pct"), 1e-9)
        assertEquals(800.0, summary.metrics.getValue("gpu_freq_ceiling_mhz"), 1e-9)
        val other = BenchCompare.parse(BenchReport.summary(run(), memorySnapshot(tboxEndKb = 153600)))
        val cmp = BenchCompare.text(summary, other, "a", "b")
        assertTrue(cmp, cmp.lines().any { it.startsWith("GPU занят в среднем, %") && it.contains("80.00") })
        assertTrue(cmp, cmp.lines().any { it.startsWith("Потолок частоты GPU, МГц") && it.contains("800.00") })
        assertTrue(cmp, cmp.lines().any { it.startsWith("Частота GPU средняя, МГц") && it.contains("—") })
    }

    @Test
    fun withoutGpuRecordsTheSectionIsAbsent() {
        val text = BenchReport.text(run(), memorySnapshot(tboxEndKb = 153600))
        assertTrue(!text.contains("Графический процессор"))
    }

    @Test
    fun missingGpuNodeIsNamedInTheReport() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "GN - - -",
            "T 0 0", "C 0 0",
            "T 2000 0", "C 1600 1200",
            "E",
        ).forEach(acc::feed)
        val text = BenchReport.text(run(), acc.snapshot())
        assertTrue(text, text.contains("== Графический процессор =="))
        assertTrue(text, text.contains("нет узла загрузки GPU"))
        assertTrue(text, text.contains("/sys/class/kgsl/kgsl-3d0/{gpu_busy_percentage,gpubusy}"))
        assertTrue(text, text.contains("/sys/class/kgsl/kgsl/{gpu_busy_percentage,gpubusy}"))
        assertTrue(
            text,
            text.indexOf("/sys/class/kgsl/kgsl-3d0/") < text.indexOf("/sys/class/kgsl/kgsl/{"),
        )
        assertTrue(text, text.contains("проверено: busy нет, clock нет, потолок нет"))
        val summary = BenchCompare.parse(BenchReport.summary(run(), acc.snapshot()))
        assertEquals("-", summary.info["gpu_busy_node"])
        assertTrue(!summary.metrics.containsKey("gpu_busy_avg_pct"))
    }

    @Test
    fun gpuLoadFromKgsl3d0NodeIsReported() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8",
            "GN /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/clock_mhz /sys/class/kgsl/kgsl-3d0/max_clock_mhz",
            "GX 800000",
            "T 0 0", "GB 40", "GF 600000",
            "T 2000 0", "GB 60", "GF 800000",
            "E",
        ).forEach(acc::feed)
        val s = acc.snapshot()
        assertEquals("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", s.gpuNodes!!.busy)
        assertTrue(s.gpuNodes!!.busyPresent)
        val text = BenchReport.text(run(), s)
        assertTrue(text, text.contains("Узел загрузки: /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"))
        assertTrue(text, text.contains("Занято в среднем: 50.0 %, пик за выборку 60.0 %"))
        assertTrue(text, !text.contains("нет узла загрузки GPU"))
        val summary = BenchCompare.parse(BenchReport.summary(run(), s))
        assertEquals("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", summary.info["gpu_busy_node"])
        assertEquals(50.0, summary.metrics.getValue("gpu_busy_avg_pct"), 1e-9)
    }

    @Test
    fun gpuLoadFallsBackToKgslNode() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8",
            "GN /sys/class/kgsl/kgsl/gpubusy /sys/class/kgsl/kgsl/gpuclk /sys/class/kgsl/kgsl/max_gpuclk",
            "T 0 0", "GB 20",
            "T 2000 0", "GB 30",
            "E",
        ).forEach(acc::feed)
        val text = BenchReport.text(run(), acc.snapshot())
        assertTrue(text, text.contains("Узел загрузки: /sys/class/kgsl/kgsl/gpubusy"))
        assertTrue(text, text.contains("Занято в среднем: 25.0 %"))
        assertTrue(text, !text.contains("нет узла загрузки GPU"))
    }

    @Test
    fun renamedCanThreadAppearsOnceInTheReport() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8",
            "T 0 0", "C 0 0",
            "P 30 0 vad.dashing.tbox", "H 30 77 0 Thread-100", "H 30 31 0 main",
            "T 100000 0", "C 80000 60000",
            "P 30 2000 vad.dashing.tbox", "H 30 77 1000 Thread-226", "H 30 31 500 main",
            "E",
        ).forEach(acc::feed)
        val text = BenchReport.text(run(), acc.snapshot())
        assertTrue(text, text.contains("vad.dashing.tbox/Thread-226 (tid 77, имя менялось)"))
        assertTrue(text, !text.contains("Thread-100"))
        val summary = BenchCompare.parse(BenchReport.summary(run(), acc.snapshot()))
        assertEquals(10.0, summary.threads.getValue("vad.dashing.tbox/Thread* (имя менялось)"), 1e-9)
    }

    @Test
    fun compareMatchesThreadsWhenTidsDiffer() {
        fun runWithTids(canTid: Int, dispatchA: Int, dispatchB: Int, canTicks: Long, dispatchTicks: Long): BenchAccumulator.Snapshot {
            val acc = BenchAccumulator()
            listOf(
                "K 100", "N 8",
                "T 0 0", "C 0 0",
                "P 30 0 vad.dashing.tbox",
                "H 30 $canTid 0 Thread-100",
                "H 30 $dispatchA 0 DefaultDispatch",
                "H 30 $dispatchB 0 DefaultDispatch",
                "H 30 31 0 main",
                "T 100000 0", "C 80000 60000",
                "P 30 ${canTicks + dispatchTicks + 500} vad.dashing.tbox",
                "H 30 $canTid $canTicks Thread-226",
                "H 30 $dispatchA $dispatchTicks DefaultDispatch",
                "H 30 $dispatchB ${dispatchTicks / 2} DefaultDispatch",
                "H 30 31 500 main",
                "E",
            ).forEach(acc::feed)
            return acc.snapshot()
        }
        val a = BenchCompare.parse(BenchReport.summary(run(), runWithTids(77, 21, 22, 1000, 400)))
        val b = BenchCompare.parse(BenchReport.summary(run(), runWithTids(88, 41, 42, 800, 200)))
        assertEquals(10.0, a.threads.getValue("vad.dashing.tbox/Thread* (имя менялось)"), 1e-9)
        assertEquals(8.0, b.threads.getValue("vad.dashing.tbox/Thread* (имя менялось)"), 1e-9)
        assertEquals(6.0, a.threads.getValue("vad.dashing.tbox/DefaultDispatch"), 1e-9)
        assertEquals(3.0, b.threads.getValue("vad.dashing.tbox/DefaultDispatch"), 1e-9)
        val text = BenchCompare.text(a, b, "run-a", "run-b")
        val canRow = text.lines().first { it.contains("Thread* (имя менялось)") }
        assertTrue(canRow, canRow.contains("10.00") && canRow.contains("8.00") && canRow.contains("-2.00"))
        assertTrue(canRow, !canRow.contains("—"))
        val dispatchRow = text.lines().first { it.trimStart().startsWith("DefaultDispatch") }
        assertTrue(dispatchRow, dispatchRow.contains("6.00") && dispatchRow.contains("3.00") && dispatchRow.contains("-3.00"))
        assertTrue(dispatchRow, !dispatchRow.contains("—"))
        assertTrue(text, !text.contains("tid 77") && !text.contains("tid 88"))
    }

    @Test
    fun oldTidThreadKeysStillCompare() {
        val a = BenchCompare.parse(
            "format\t1\n" +
                "thread\tvad.dashing.tbox/Thread-226 (tid 77, имя менялось)\t10.00\t12.00\n" +
                "thread\tvad.dashing.tbox/DefaultDispatch (tid 21)\t4.00\t5.00\n" +
                "thread\tvad.dashing.tbox/DefaultDispatch (tid 22)\t2.00\t3.00\n" +
                "proc\tvad.dashing.tbox\t20\t20\n",
        )
        val b = BenchCompare.parse(
            "format\t1\n" +
                "thread\tvad.dashing.tbox/Thread* (имя менялось)\t8.00\t9.00\n" +
                "thread\tvad.dashing.tbox/DefaultDispatch\t3.00\t4.00\n" +
                "proc\tvad.dashing.tbox\t16\t16\n",
        )
        assertEquals(10.0, a.threads.getValue("vad.dashing.tbox/Thread* (имя менялось)"), 1e-9)
        assertEquals(6.0, a.threads.getValue("vad.dashing.tbox/DefaultDispatch"), 1e-9)
        assertEquals(
            "vad.dashing.tbox/Thread*",
            BenchCompare.stableThreadKey("vad.dashing.tbox/Thread-5"),
        )
        assertEquals(
            "vad.dashing.tbox/Thread*",
            BenchCompare.stableThreadKey("vad.dashing.tbox/Thread-5 (tid 12)"),
        )
        val text = BenchCompare.text(a, b, "old", "new")
        val canRow = text.lines().first { it.contains("Thread* (имя менялось)") }
        assertTrue(canRow, canRow.contains("10.00") && canRow.contains("8.00") && !canRow.contains("—"))
    }

    @Test
    fun compareIgnoresFpsWhenCamdDidNotTakePart() {
        val idle = "format\t1\ninfo\ttbm\t1.2.62-ru (262)\n" +
            "info\tstatus_start\tOK windows=none rec_active=0\n" +
            "info\tstatus_end\tOK windows=none rec_active=0\n" +
            "metric\tcamd_app_pct\t0\nmetric\tcpu_busy_pct\t10\n" +
            "fps\tcam4\t12.5\n"
        val a = BenchCompare.parse(idle)
        val b = BenchCompare.parse(idle.replace("cpu_busy_pct\t10", "cpu_busy_pct\t12"))
        assertTrue(!BenchCompare.camdInvolved(a))
        val text = BenchCompare.text(a, b, "huload_a", "huload_b")
        assertTrue(text, !text.contains("camd (приложение)"))
        assertTrue(text, !text.contains("Фактическая частота записи"))
    }

    @Test
    fun stockLauncherIsNamedWhenItsProcessRan() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 8", "T 0 0", "C 0 0",
            "P 30 0 vad.dashing.tbox", "P 80 0 com.wt.launcher3",
            "T 100000 0", "C 80000 60000",
            "P 30 1000 vad.dashing.tbox", "P 80 500 com.wt.launcher3",
            "E",
        ).forEach(acc::feed)
        val text = BenchReport.text(
            run(identity = BenchIdentity("1.2.40 (240)", "1.4.1 (9)", null, "X50")),
            acc.snapshot(),
        )
        assertTrue(text, text.contains("DCL: не установлен"))
        assertTrue(text, text.contains("Лаунчер: штатный (com.wt.launcher3)"))
        assertEquals("штатный (com.wt.launcher3)", BenchIdentity.launcherRunning(listOf("com.wt.launcher3")))
        assertEquals("DCL (ras.dashing.tbox.launcher)", BenchIdentity.launcherRunning(listOf("ras.dashing.tbox.launcher")))
        assertEquals("не видно в списке процессов", BenchIdentity.launcherRunning(emptyList()))
    }

    @Test
    fun coreFrequencyLineShowsTheRange() {
        val acc = BenchAccumulator()
        listOf(
            "K 100", "N 2",
            "T 0 0", "CC 0 1000 900", "CC 1 1000 500", "F 0 300000", "F 1 1800000",
            "T 2000 0", "CC 0 3000 2700", "CC 1 3000 2000", "F 0 800000", "F 1 1800000",
            "E",
        ).forEach(acc::feed)
        val text = BenchReport.text(run(), acc.snapshot())
        assertTrue(text, text.contains("550 МГц (300–800)"))
        assertTrue(text, text.contains(", 1800 МГц"))
    }

    @Test
    fun runWithoutCamdHasNoCamdSectionsOrRecorderWarnings() {
        val idle = run(statusStart = "OK windows=4 rec_active=0", statusEnd = "OK windows=none rec_active=0")
        val noCamd = BenchRun(
            startedAt = idle.startedAt, camdVersion = "не установлен", grabVersion = "?",
            statusStart = idle.statusStart, statusEnd = idle.statusEnd, grabCopy = emptyList(),
            recorderSegments = emptyList(), segmentFps = emptyList(), recorderFolder = null,
        )
        val s = snapshot(camdTicks = 0, grabTicks = 0)
        assertTrue(BenchReport.warnings(noCamd, s).isEmpty())
        val text = BenchReport.text(noCamd, s)
        assertTrue(text, text.startsWith("Нагрузка ГУ — отчёт"))
        assertTrue(text, !text.contains("== Камеры ГУ (camd) =="))
        assertTrue(text, !text.contains("STATUS в начале"))
        assertTrue(text, text.indexOf("== Наши приложения и DCL ==") < text.indexOf("== Процессы, топ"))
    }
}
