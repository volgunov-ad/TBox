package vad.dashing.camdbench

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything one run knows besides the CPU and memory samples. */
class BenchRun(
    val startedAt: String,
    val camdVersion: String,
    val grabVersion: String,
    val statusStart: String,
    val statusEnd: String,
    val grabCopy: List<BenchLogs.GrabCopy>,
    val recorderSegments: List<BenchLogs.RecorderSegment>,
    val segmentFps: List<BenchLogs.SegmentFps>,
    val recorderFolder: String?,
    val notes: List<String> = emptyList(),
    val usbUnlock: List<String> = emptyList(),
    val identity: BenchIdentity = BenchIdentity.missing(),
    val focus: List<BenchSidecar.Focus> = emptyList(),
    val frames: List<BenchSidecar.Frames> = emptyList(),
    val marks: List<BenchSidecar.Mark> = emptyList(),
)

/**
 * Human-readable report and the machine-readable summary (TSV) of one run.
 * The summary is what [BenchCompare] reads back for the A/B comparison.
 */
object BenchReport {

    private const val TOP_PROCESSES = 20
    private const val TOP_THREADS_PER_APP = 15
    private const val MIN_SHOWN_PCT = 0.05
    private const val TOP_ZONES = 6
    private const val MIN_SHOWN_MB = 0.05
    private const val MIN_CHANGE_MB = 1.0
    /** Above this average busy with the clock at the ceiling the report names the GPU a suspect. */
    private const val GPU_BUSY_NARROW_PCT = 70.0
    /** Busy/clock: kgsl-3d0 first, then kgsl. Must match camdbench_sampler.cpp. */
    const val KGSL_3D0 = "/sys/class/kgsl/kgsl-3d0"
    const val KGSL_DEV = "/sys/class/kgsl/kgsl"

    private val focus = listOf(BenchAccumulator.CAMD_APP, BenchAccumulator.CAMD_GRAB)

    /**
     * camd took part in the run: the recorder was on at some point, camd itself was busy, or
     * the grabber copied frames. Only then the camd sections and recorder warnings apply.
     */
    fun camdInvolved(run: BenchRun, s: BenchAccumulator.Snapshot): Boolean {
        val recording = BenchLogs.statusFields(run.statusStart)["rec_active"] == "1" ||
            BenchLogs.statusFields(run.statusEnd)["rec_active"] == "1"
        return recording || (s.process(BenchAccumulator.CAMD_APP)?.avgPct ?: 0.0) >= 1.0 || run.grabCopy.isNotEmpty()
    }

    fun warnings(run: BenchRun, snapshot: BenchAccumulator.Snapshot): List<String> {
        val result = ArrayList<String>()
        val start = BenchLogs.statusFields(run.statusStart)
        val end = BenchLogs.statusFields(run.statusEnd)
        val recStart = start["rec_active"] == "1"
        val recEnd = end["rec_active"] == "1"
        if (recStart != recEnd) {
            result += "регистратор писал не всё время (rec_active в начале ${start["rec_active"] ?: "?"}, в конце ${end["rec_active"] ?: "?"}) — сравнение записи camd некорректно"
        }
        val windows = start["windows"]
        if ((recStart || recEnd) && windows != null && windows != "none") {
            result += "были открыты окна камер ($windows) — они тоже грузят процессор; для чистого сравнения записи закройте окна"
        }
        if (snapshot.durationSec < 120) {
            result += "замер короче 2 минут — цифры шумные"
        }
        if (!snapshot.ended) {
            result += "сэмплер не дописал конец файла — замер мог оборваться"
        }
        if (snapshot.ourMemory?.total?.isRss == true) {
            result += "ядро отдало PSS не для всех наших процессов — для остальных показан RSS: общие страницы посчитаны в каждом, сумма памяти завышена"
        }
        return result + run.notes
    }

    fun text(run: BenchRun, s: BenchAccumulator.Snapshot): String = buildString {
        val camdOn = camdInvolved(run, s)
        appendLine("Нагрузка ГУ — отчёт")
        appendLine("Начало: ${run.startedAt}")
        appendLine("Длительность: ${fmt(s.durationSec, 0)} с, выборок ${s.samples}, ядер ${s.cores}")
        appendLine("TBM: ${run.identity.tbmVersion}")
        appendLine("Нагрузка ГУ: ${run.identity.benchVersion}")
        appendLine("DCL: ${run.identity.dclVersion ?: "не установлен"}")
        appendLine("Лаунчер: ${BenchIdentity.launcherRunning(s.processes.map { it.name })}")
        appendLine("ГУ: ${run.identity.huModel}")
        if (camdOn) {
            appendLine("camd: ${run.camdVersion}, camd_grab: ${run.grabVersion}")
            appendLine("STATUS в начале: ${run.statusStart}")
            appendLine("STATUS в конце:  ${run.statusEnd}")
        }
        val warn = warnings(run, s)
        if (warn.isNotEmpty()) {
            appendLine()
            warn.forEach { appendLine("ВНИМАНИЕ: $it") }
        }

        phasesAndMinutes(s)
        foregroundSection(run, s)
        marksSection(run, s)
        framesSection(run)

        appendLine()
        appendLine("== Процессор целиком ==")
        appendLine("Занято в среднем: ${fmt(s.cpuBusyPct)} % всех ядер (≈ ${fmt(s.cpuBusyPct * s.cores / 100, 2)} ядра), пик за выборку ${fmt(s.cpuBusyMaxPct)} %")
        appendLine("(% ядра — как в top: 100 % = одно ядро занято полностью)")
        appendLine()
        appendLine("== Ядра процессора ==")
        if (s.cpuCores.isEmpty()) appendLine("нет данных (замер версией до 1.2.0)")
        s.cpuCores.forEach {
            val mhz = s.freqMhz.getOrNull(it.cpu)?.takeIf { f -> f > 0 }?.let { f ->
                val lo = s.freqMinMhz.getOrNull(it.cpu)
                val hi = s.freqMaxMhz.getOrNull(it.cpu)
                val range = if (lo != null && hi != null && lo > 0 && hi > lo) " (${fmt(lo, 0)}–${fmt(hi, 0)})" else ""
                ", ${fmt(f, 0)} МГц$range"
            } ?: ""
            appendLine("cpu${it.cpu}: занято сред. ${fmt(it.avgPct)} %, пик ${fmt(it.maxPct)} %$mhz")
        }

        gpuSection(s)

        val ours = s.processes.filter { OurApps.isOurs(it.name) }
        appendLine()
        appendLine("== Наши приложения и DCL ==")
        appendLine(String.format(Locale.US, "%8s %8s  %s", "сред.%", "пик%", "процесс"))
        ours.forEach {
            appendLine(String.format(Locale.US, "%8.1f %8.1f  %s", it.avgPct, it.maxPct, OurApps.label(it.name)))
        }
        appendLine(String.format(Locale.US, "%8.1f %8s  %s", ours.sumOf { it.avgPct }, "", "всего"))

        appendLine()
        systemMemory(s)
        appendLine()
        ourMemory(s.ourMemory)

        appendLine()
        appendLine("== Где работают наши процессы и DCL ==")
        ours.filter { it.avgPct >= MIN_SHOWN_PCT }.forEach { process ->
            val placement = s.placement(process.name) ?: return@forEach
            appendLine("${OurApps.label(process.name)}: ${fmt(process.avgPct)} % ядра")
            appendLine("  разрешённые ядра: ${placement.allowedCpus}")
            if (placement.cpusets.isNotEmpty() || placement.cpusetsByClock.isNotEmpty()) {
                if (placement.cpusets.isNotEmpty()) {
                    appendLine(
                        "  группа (cpuset) по времени процессора: " +
                            placement.cpusets.joinToString(", ") { (name, share) -> "$name ${percent(share)}" },
                    )
                }
                if (placement.cpusetsByClock.isNotEmpty()) {
                    appendLine(
                        "  группа (cpuset) по часам: " +
                            placement.cpusetsByClock.joinToString(", ") { (name, share) -> "$name ${percent(share)}" },
                    )
                }
            }
            if (placement.cores.isNotEmpty()) appendLine("  по ядрам: ${coreShares(placement.cores, limit = 8)}")
        }

        appendLine()
        appendLine("== Процессы, топ $TOP_PROCESSES по среднему ==")
        appendLine(String.format(Locale.US, "%8s %8s  %s", "сред.%", "пик%", "процесс"))
        s.processes.take(TOP_PROCESSES).forEach {
            appendLine(String.format(Locale.US, "%8.1f %8.1f  %s", it.avgPct, it.maxPct, it.name))
        }

        val threadsByOwner = s.threads.groupBy { OurApps.ownerOf(it.name) }
        ours.filter { it.avgPct >= MIN_SHOWN_PCT }.forEach { process ->
            val threads = threadsByOwner[process.name].orEmpty()
                .filter { it.avgPct >= MIN_SHOWN_PCT }
                .take(TOP_THREADS_PER_APP)
            if (threads.isEmpty()) return@forEach
            appendLine()
            appendLine("== Потоки ${OurApps.label(process.name)}: ${fmt(process.avgPct)} % ядра ==")
            appendLine(String.format(Locale.US, "%8s %8s  %s", "сред.%", "пик%", "поток"))
            threads.forEach {
                val cores = s.threadCores[it.name]?.let { shares -> "  [${coreShares(shares)}]" } ?: ""
                appendLine(String.format(Locale.US, "%8.1f %8.1f  %s%s", it.avgPct, it.maxPct, it.name, cores))
            }
        }
        appendLine("[ядро:доля] — на каких ядрах поток провёл своё время процессора (выборки 5 раз в секунду)")

        if (camdOn) {
            val camd = s.process(BenchAccumulator.CAMD_APP)
            val grab = s.process(BenchAccumulator.CAMD_GRAB)
            appendLine()
            appendLine("== Камеры ГУ (camd) ==")
            appendLine("camd (приложение): ${fmt(camd?.avgPct ?: 0.0)} % ядра, пик ${fmt(camd?.maxPct ?: 0.0)} %")
            appendLine("camd_grab (root):  ${fmt(grab?.avgPct ?: 0.0)} % ядра, пик ${fmt(grab?.maxPct ?: 0.0)} %")
            appendLine("camd всего:        ${fmt((camd?.avgPct ?: 0.0) + (grab?.avgPct ?: 0.0))} % ядра")
            appendLine()
            appendLine("== Запись: фактическая частота кадров по готовым роликам ==")
            if (run.recorderFolder == null) appendLine("папка регистратора не найдена")
            else appendLine("папка: ${run.recorderFolder}")
            val fps = BenchLogs.summarizeFps(run.segmentFps)
            if (fps.isEmpty()) appendLine("готовых роликов за время замера нет (сегмент длиннее замера?)")
            fps.forEach {
                appendLine("cam${it.inputId}: ${fmt(it.fps)} кадр/с — роликов ${it.segments}, кадров ${it.frames}, ${fmt(it.seconds, 0)} с")
            }
            run.segmentFps.forEach {
                appendLine("  ${it.file}: ${it.frames} кадров, ${fmt(it.seconds)} с, ${fmt(it.fps)} кадр/с")
            }

            appendLine()
            appendLine("== camd_grab: копирование кадра (camd_grab 5+) ==")
            val copy = BenchLogs.summarizeCopy(run.grabCopy)
            if (copy.isEmpty()) appendLine("строк copy нет (старый camd_grab или граббер не работал)")
            copy.forEach {
                appendLine("вход ${it.inputId}: memcpy сред. ${fmt(it.avgMs, 2)} мс, макс ${fmt(it.maxMs, 2)} мс, ${fmt(it.fps)} кадр/с (${it.periods} периодов по 30 с)")
            }

            appendLine()
            appendLine("== CamdRecorder: сегменты (camd 0.9.5+) ==")
            if (run.recorderSegments.isEmpty()) appendLine("строк нет (старый camd или сегменты не закрывались)")
            run.recorderSegments.forEach {
                appendLine("cam${it.inputId} ${it.file}: кадров ${it.frames}, пропущено ${it.skipped}, ${fmt(it.seconds)} с")
            }

            if (run.usbUnlock.isNotEmpty()) {
                appendLine()
                appendLine("== camd: запасная разблокировка флешек (camd 0.9.15+) ==")
                run.usbUnlock.forEach { appendLine(it) }
            }
        }

        if (s.cpuCores.isEmpty()) {
            appendLine()
            appendLine("== Частоты ядер (средние) ==")
            appendLine(s.freqMhz.mapIndexed { cpu, mhz -> "cpu$cpu ${fmt(mhz, 0)} МГц" }.joinToString(", "))
        }
        appendLine()
        appendLine("== Температуры, самые горячие ==")
        s.zones.sortedByDescending { it.maxC }.take(TOP_ZONES).forEach {
            appendLine("${it.name}: сред. ${fmt(it.avgC)} °C, макс ${fmt(it.maxC)} °C")
        }
    }

    /**
     * Load is printed when the sampler recorded `GB`. When it wrote `GN` and found no busy
     * node, the section stays and names the missing files. A run from before 1.4.1 has
     * neither record, and the section stays absent.
     */
    private fun StringBuilder.gpuSection(s: BenchAccumulator.Snapshot) {
        val gpu = s.gpu
        val nodes = s.gpuNodes
        if (gpu == null && nodes == null) return
        appendLine()
        appendLine("== Графический процессор ==")
        if (gpu != null) {
            nodes?.busy?.takeIf { it != "-" }?.let { appendLine("Узел загрузки: $it") }
            appendLine("Занято в среднем: ${fmt(gpu.avgPct)} %, пик за выборку ${fmt(gpu.maxPct)} %")
            gpu.avgMhz?.let { avg ->
                val range = if (gpu.minMhz != null && gpu.maxMhz != null && gpu.maxMhz > gpu.minMhz) {
                    " (${fmt(gpu.minMhz, 0)}–${fmt(gpu.maxMhz, 0)})"
                } else {
                    ""
                }
                val ceiling = gpu.ceilingMhz?.let { ", потолок ${fmt(it, 0)} МГц" } ?: ""
                appendLine("Частота: средняя ${fmt(avg, 0)} МГц$range$ceiling")
            }
            val atCeiling = gpu.ceilingMhz != null && gpu.maxMhz != null && gpu.maxMhz * 100.0 >= gpu.ceilingMhz * 99.0
            if (gpu.avgPct >= GPU_BUSY_NARROW_PCT && atCeiling) {
                appendLine("Высокая загрузка и частота у потолка — похоже, GPU упирается в свой предел")
            }
            return
        }
        val checked = nodes!!
        if (!checked.busyPresent) {
            appendLine(
                "нет узла загрузки GPU: сэмплер читает $KGSL_3D0/{gpu_busy_percentage,gpubusy}, " +
                    "затем $KGSL_DEV/{gpu_busy_percentage,gpubusy}",
            )
        } else {
            appendLine("узел загрузки GPU есть (${checked.busy}), но чтений за замер нет")
        }
        appendLine("проверено: busy ${nodeLabel(checked.busy)}, clock ${nodeLabel(checked.clock)}, потолок ${nodeLabel(checked.ceiling)}")
    }

    private fun nodeLabel(path: String): String = if (path == "-") "нет" else path

    private fun StringBuilder.systemMemory(s: BenchAccumulator.Snapshot) {
        appendLine("== Память ГУ целиком ==")
        val memory = s.systemMemory
        if (memory == null) {
            appendLine("нет данных")
            return
        }
        appendLine("Всего ${fmt(memory.totalMb, 0)} МБ, доступно (MemAvailable) в среднем ${fmt(memory.availableAvgMb, 0)} МБ, минимум ${s.memAvailableMinMb} МБ")
        appendLine("Доступно в начале ${fmt(memory.availableStartMb, 0)} МБ, в конце ${fmt(memory.availableEndMb, 0)} МБ (${signed(memory.availableEndMb - memory.availableStartMb, 0)} МБ)")
        appendLine(
            if (memory.swapTotalMb > 0) "Подкачка: занято до ${fmt(memory.swapMaxMb, 0)} из ${fmt(memory.swapTotalMb, 0)} МБ"
            else "Подкачки нет",
        )
    }

    private fun StringBuilder.ourMemory(memory: BenchAccumulator.OurMemory?) {
        appendLine("== Память наших приложений и DCL, МБ ==")
        if (memory == null) {
            appendLine("нет данных")
            return
        }
        appendLine(
            String.format(
                Locale.US, "%8s %8s %8s %8s %8s %8s  %s",
                "сред.", "пик", "начало", "конец", "рост", "пик с", "процесс",
            ),
        )
        memory.processes.forEach { memoryRow(it, OurApps.label(it.name) + if (it.isRss) " — RSS" else "") }
        val hasBench = memory.processes.any { it.name == OurApps.BENCH }
        memoryRow(memory.total, if (hasBench) "всего без этого теста" else "всего")
        appendLine("(PSS, подкачка и графика, как TOTAL в dumpsys meminfo; чтений за замер ${memory.readings})")
        appendLine("(рост — медиана последних двух минут минус медиана первых двух; начало и конец — отдельные чтения)")
        memory.processes.filter { it.peakAtSec != null }.forEach { process ->
            appendLine(
                "пик ${OurApps.label(process.name)}: ${fmt(process.maxMb)} МБ на ${fmt(process.peakAtSec!!, 0)} с" +
                    (process.firstWindowMedianMb?.let { first ->
                        process.lastWindowMedianMb?.let { last ->
                            ", медианы окон ${fmt(first)} → ${fmt(last)} МБ"
                        }
                    } ?: ""),
            )
        }
        if (!memory.hasGpu) appendLine("(графика вне PSS не учтена: драйвер GPU её не отдаёт)")

        appendLine()
        appendLine("== Из чего состоит память в конце замера, МБ ==")
        val known = memory.processes.filter { it.endKinds.isNotEmpty() }
        if (known.isEmpty()) {
            appendLine("нет данных")
            return
        }
        known.forEach { process ->
            val kinds = process.endKinds.filterValues { it >= MIN_SHOWN_MB }.map { (kind, mb) ->
                val change = process.startKinds[kind]?.let { mb - it }?.takeIf { abs(it) >= MIN_CHANGE_MB }
                "${kind.label} ${fmt(mb)}" + (change?.let { " (${signed(it)})" } ?: "")
            }
            appendLine("${OurApps.label(process.name)}: ${kinds.joinToString(", ")}")
        }
        appendLine("(в скобках — изменение с начала замера, если оно от 1 МБ)")
    }

    private fun StringBuilder.memoryRow(memory: BenchAccumulator.Memory, label: String) {
        val growth = memory.medianGrowthMb ?: memory.growthMb
        appendLine(
            String.format(
                Locale.US, "%8s %8s %8s %8s %8s %8s  %s",
                fmt(memory.avgMb), fmt(memory.maxMb), memory.startMb?.let { fmt(it) } ?: "—", memory.endMb?.let { fmt(it) } ?: "—",
                // Rounded first: a stable process must not show a minus zero.
                growth?.let { signed(Math.round(it * 10.0) / 10.0) } ?: "—",
                memory.peakAtSec?.let { fmt(it, 0) } ?: "—",
                label,
            ),
        )
    }

    private fun StringBuilder.phasesAndMinutes(s: BenchAccumulator.Snapshot) {
        val phases = BenchInsights.phases(s.intervals)
        val minutes = BenchInsights.minutes(s.intervals)
        if (phases.isEmpty() && minutes.isEmpty()) return
        appendLine()
        appendLine("== Фазы отрисовки ==")
        if (phases.isEmpty()) {
            appendLine("нет потока RenderThread TBM — фазы не выделены")
        } else {
            appendLine("Дорогая фаза: RenderThread от ${fmt(BenchInsights.EXPENSIVE_RENDER_PCT, 0)} % ядра; дешёвая — ниже ${fmt(BenchInsights.CHEAP_RENDER_PCT, 0)} %. Короче ${fmt(BenchInsights.MIN_PHASE_SEC, 0)} с сливаются с соседней.")
            appendLine(String.format(Locale.US, "%7s %7s %8s %8s %8s %8s %8s %8s  %s", "с", "до", "длит.", "TBM", "Render", "main", "GPU", "TBM впер.", "фаза"))
            phases.forEach { phase ->
                appendLine(
                    String.format(
                        Locale.US, "%7.0f %7.0f %8.0f %8.1f %8.1f %8.1f %8s %7.0f%%  %s",
                        phase.startSec, phase.endSec, phase.durationSec,
                        phase.tbmPct, phase.renderPct, phase.mainPct,
                        phase.gpuPct?.let { fmt(it) } ?: "—",
                        phase.tbmFrontShare * 100, phase.kind.label,
                    ),
                )
            }
        }
        if (minutes.isNotEmpty()) {
            appendLine()
            appendLine("== По минутам ==")
            appendLine(String.format(Locale.US, "%6s %8s %8s %8s %8s %8s %8s", "мин", "TBM", "Render", "main", "GPU", "TBM впер.", "тест впер."))
            minutes.forEach { minute ->
                appendLine(
                    String.format(
                        Locale.US, "%6d %8.1f %8.1f %8.1f %8s %7.0f%% %7.0f%%",
                        minute.index, minute.tbmPct, minute.renderPct, minute.mainPct,
                        minute.gpuPct?.let { fmt(it) } ?: "—",
                        minute.tbmFrontShare * 100, minute.benchFrontShare * 100,
                    ),
                )
            }
        }
        val all = BenchInsights.totals(s.intervals, skipBenchFront = false)
        val without = BenchInsights.totals(s.intervals, skipBenchFront = true)
        val benchRanges = BenchInsights.benchFrontRanges(s.intervals)
        appendLine()
        appendLine("== Экран этого теста ==")
        if (benchRanges.isEmpty()) {
            appendLine("экран «Нагрузка ГУ» не был впереди (группа /top-app)")
        } else {
            appendLine("экран «Нагрузка ГУ» был впереди:")
            benchRanges.forEach { (from, to) ->
                appendLine("  ${fmt(from, 0)}–${fmt(to, 0)} с (${fmt(to - from, 0)} с)")
            }
        }
        if (all != null) {
            appendLine("итог за весь замер: TBM ${fmt(all.tbmPct)} %, RenderThread ${fmt(all.renderPct)} %, main ${fmt(all.mainPct)} % ядра" +
                (all.gpuPct?.let { ", GPU ${fmt(it)} %" } ?: ""))
        }
        if (without != null && benchRanges.isNotEmpty()) {
            appendLine(
                "итог без отрезков, когда экран этого теста был впереди (${fmt(without.seconds, 0)} с): " +
                    "TBM ${fmt(without.tbmPct)} %, RenderThread ${fmt(without.renderPct)} %, main ${fmt(without.mainPct)} % ядра" +
                    (without.gpuPct?.let { ", GPU ${fmt(it)} %" } ?: ""),
            )
        }
    }

    private fun StringBuilder.foregroundSection(run: BenchRun, s: BenchAccumulator.Snapshot) {
        appendLine()
        appendLine("== Передний план ==")
        val focusSwitches = BenchSidecar.focusSwitches(run.focus)
        if (focusSwitches.isNotEmpty()) {
            appendLine("какая программа была впереди (dumpsys, раз в 2 с):")
            focusSwitches.forEach { sample ->
                appendLine("  ${wallOffset(run, s, sample.wallMs)}  ${sample.component}")
            }
        } else {
            appendLine("журнал окон не записан — ниже смена по группе /top-app из raw.txt")
        }
        val switches = BenchInsights.switches(s.intervals)
        if (switches.isEmpty()) {
            appendLine("смен групп TBM / этот тест / DCL нет")
            return
        }
        appendLine("смены групп: время, TBM, этот тест, DCL")
        switches.forEach { change ->
            appendLine("  ${fmt(change.atSec, 0)} с  TBM ${change.tbm}, тест ${change.bench}, DCL ${change.dcl}")
        }
    }

    private fun StringBuilder.marksSection(run: BenchRun, s: BenchAccumulator.Snapshot) {
        if (run.marks.isEmpty()) return
        appendLine()
        appendLine("== Метки ==")
        run.marks.forEach { mark ->
            val at = if (s.firstWallMs > 0L) (mark.wallMs - s.firstWallMs) / 1000.0 else mark.elapsedSec
            appendLine("  ${fmt(at, 0)} с  ${mark.label}")
        }
    }

    private fun StringBuilder.framesSection(run: BenchRun) {
        val deltas = BenchSidecar.frameDeltas(run.frames)
        if (run.frames.isEmpty()) return
        appendLine()
        appendLine("== Кадры окон (dumpsys gfxinfo) ==")
        if (deltas.isEmpty()) {
            appendLine("чтений меньше двух — прирост кадров не посчитать")
            run.frames.forEach {
                appendLine("  ${it.packageName}: кадров ${it.total}, медленных ${it.janky}")
            }
            return
        }
        deltas.forEach { delta ->
            appendLine(
                "${delta.packageName}: кадров ${delta.frames} за ${fmt(delta.seconds, 0)} с " +
                    "(${fmt(delta.fps)} кадр/с), медленных ${delta.janky}",
            )
        }
    }

    private fun wallOffset(run: BenchRun, s: BenchAccumulator.Snapshot, wallMs: Long): String {
        if (s.firstWallMs > 0L) return "${fmt((wallMs - s.firstWallMs) / 1000.0, 0)} с"
        return run.startedAt
    }

    /** One record per line, tab-separated: `<kind>\t<key>\t<values…>`. */
    fun summary(run: BenchRun, s: BenchAccumulator.Snapshot): String = buildString {
        fun row(vararg cells: Any) = appendLine(cells.joinToString("\t"))
        row("format", "1")
        row("info", "started", run.startedAt)
        row("info", "camd", run.camdVersion)
        row("info", "grab", run.grabVersion)
        row("info", "tbm", run.identity.tbmVersion)
        row("info", "huload", run.identity.benchVersion)
        row("info", "dcl", run.identity.dclVersion ?: "не установлен")
        row("info", "launcher", BenchIdentity.launcherRunning(s.processes.map { it.name }))
        row("info", "hu", run.identity.huModel)
        row("info", "status_start", run.statusStart)
        row("info", "status_end", run.statusEnd)
        warnings(run, s).forEach { row("warn", "-", it) }
        row("metric", "duration_s", fmt(s.durationSec, 0))
        row("metric", "cores", s.cores)
        row("metric", "cpu_busy_pct", fmt(s.cpuBusyPct, 2))
        row("metric", "cpu_busy_max_pct", fmt(s.cpuBusyMaxPct, 2))
        row("metric", "cpu_cores_used", fmt(s.cpuBusyPct * s.cores / 100, 3))
        s.gpu?.let { gpu ->
            row("metric", "gpu_busy_avg_pct", fmt(gpu.avgPct))
            row("metric", "gpu_busy_max_pct", fmt(gpu.maxPct))
            gpu.avgMhz?.let { row("metric", "gpu_freq_avg_mhz", fmt(it)) }
            gpu.minMhz?.let { row("metric", "gpu_freq_min_mhz", fmt(it)) }
            gpu.maxMhz?.let { row("metric", "gpu_freq_max_mhz", fmt(it)) }
            gpu.ceilingMhz?.let { row("metric", "gpu_freq_ceiling_mhz", fmt(it)) }
        }
        s.gpuNodes?.let { nodes ->
            row("info", "gpu_busy_node", nodes.busy)
            row("info", "gpu_clock_node", nodes.clock)
            row("info", "gpu_ceiling_node", nodes.ceiling)
        }
        val camd = s.process(BenchAccumulator.CAMD_APP)?.avgPct ?: 0.0
        val grab = s.process(BenchAccumulator.CAMD_GRAB)?.avgPct ?: 0.0
        row("metric", "camd_app_pct", fmt(camd, 2))
        row("metric", "camd_grab_pct", fmt(grab, 2))
        row("metric", "camd_total_pct", fmt(camd + grab, 2))
        row("metric", "mem_available_min_mb", s.memAvailableMinMb)
        s.systemMemory?.let {
            row("metric", "mem_total_mb", fmt(it.totalMb, 0))
            row("metric", "mem_available_avg_mb", fmt(it.availableAvgMb))
            row("metric", "swap_max_mb", fmt(it.swapMaxMb))
        }
        s.ourMemory?.let { memory ->
            row("metric", "our_mem_avg_mb", fmt(memory.total.avgMb))
            row("metric", "our_mem_max_mb", fmt(memory.total.maxMb))
            memory.total.growthMb?.let { row("metric", "our_mem_growth_mb", fmt(Math.round(it * 10.0) / 10.0)) }
            memory.total.medianGrowthMb?.let { row("metric", "our_mem_growth_median_mb", fmt(Math.round(it * 10.0) / 10.0)) }
            memory.total.peakAtSec?.let { row("metric", "our_mem_peak_at_s", fmt(it, 0)) }
            memory.processes.forEach { process ->
                row(
                    "mem", process.name, fmt(process.avgMb), fmt(process.maxMb),
                    process.startMb?.let { fmt(it) } ?: "", process.endMb?.let { fmt(it) } ?: "",
                )
                process.endKinds.forEach { (kind, mb) -> row("memkind", "${process.name}/${kind.key}", fmt(mb)) }
            }
        }
        s.cpuCores.forEach { row("core", "cpu${it.cpu}", fmt(it.avgPct, 2), fmt(it.maxPct, 2)) }
        s.placements.filter { OurApps.isOurs(it.name) }.forEach { placement ->
            placement.cores.forEach { (cpu, share) -> row("placement", "${placement.name}@cpu$cpu", fmt(share * 100, 2)) }
        }
        BenchLogs.summarizeFps(run.segmentFps).forEach {
            row("fps", "cam${it.inputId}", fmt(it.fps, 2))
        }
        BenchLogs.summarizeCopy(run.grabCopy).forEach {
            row("copy", "cam${it.inputId}", fmt(it.avgMs, 3), fmt(it.maxMs, 3))
        }
        val procNames = (
            s.processes.take(TOP_PROCESSES).map { it.name } + focus + s.processes.map { it.name }.filter(OurApps::isOurs)
        ).distinct()
        procNames.forEach { name ->
            val u = s.process(name)
            row("proc", name, fmt(u?.avgPct ?: 0.0, 2), fmt(u?.maxPct ?: 0.0, 2))
        }
        BenchCompare.threadsForCompare(s.threads).groupBy { OurApps.ownerOf(it.name) }.values.forEach { threads ->
            threads.take(TOP_THREADS_PER_APP).forEach {
                row("thread", it.name, fmt(it.avgPct, 2), fmt(it.maxPct, 2))
            }
        }
    }

    private fun percent(share: Double): String = "${(share * 100).roundToInt()} %"

    /** `6:55% 7:40% 0:5%`, shares under 1 % dropped. */
    private fun coreShares(shares: List<Pair<Int, Double>>, limit: Int = 4): String =
        shares.filter { it.second >= 0.01 }.take(limit).joinToString(" ") { (cpu, share) ->
            "$cpu:${(share * 100).roundToInt()}%"
        }

    fun fmt(value: Double, digits: Int = 1): String = String.format(Locale.US, "%.${digits}f", value)

    private fun signed(value: Double, digits: Int = 1): String = String.format(Locale.US, "%+.${digits}f", value)
}
