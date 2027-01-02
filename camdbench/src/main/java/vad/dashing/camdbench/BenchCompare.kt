package vad.dashing.camdbench

import java.util.Locale

/** Side-by-side comparison of two runs from their `summary.tsv`. */
object BenchCompare {

    private const val THREADS_PER_APP = 12
    private const val MIN_SHOWN_PCT = 0.05
    private const val MIN_SHOWN_MB = 1.0
    private const val RENAMED_MARK = " (имя менялось)"
    private val TID_RENAMED = Regex(""" \(tid \d+, имя менялось\)$""")
    private val TID_SUFFIX = Regex(""" \(tid \d+\)$""")
    private val TRAILING_NUMBER = Regex("""\d+$""")
    private val THREAD_NUMBER = Regex("""^Thread-\d+$""")

    class Summary(
        val info: Map<String, String>,
        val warnings: List<String>,
        val metrics: Map<String, Double>,
        val fps: Map<String, Double>,
        val copyAvgMs: Map<String, Double>,
        val proc: Map<String, Double>,
        val threads: Map<String, Double>,
        val cores: Map<String, Double> = emptyMap(),
        /** `<process>@cpuN` → percent of the process CPU time on that core. */
        val placement: Map<String, Double> = emptyMap(),
        /** Process → average memory, MB. */
        val memory: Map<String, Double> = emptyMap(),
        /** `<process>/<kind>` → MB at the end of the run. */
        val memoryKinds: Map<String, Double> = emptyMap(),
    )

    fun parse(text: String): Summary {
        val info = LinkedHashMap<String, String>()
        val warnings = ArrayList<String>()
        val metrics = LinkedHashMap<String, Double>()
        val fps = LinkedHashMap<String, Double>()
        val copy = LinkedHashMap<String, Double>()
        val proc = LinkedHashMap<String, Double>()
        val threads = LinkedHashMap<String, Double>()
        val cores = LinkedHashMap<String, Double>()
        val placement = LinkedHashMap<String, Double>()
        val memory = LinkedHashMap<String, Double>()
        val memoryKinds = LinkedHashMap<String, Double>()
        text.lineSequence().forEach { line ->
            val cells = line.split('\t')
            if (cells.size < 3) return@forEach
            val key = cells[1]
            val value = cells[2]
            when (cells[0]) {
                "info" -> info[key] = value
                "warn" -> warnings += value
                "metric" -> value.toDoubleOrNull()?.let { metrics[key] = it }
                "fps" -> value.toDoubleOrNull()?.let { fps[key] = it }
                "copy" -> value.toDoubleOrNull()?.let { copy[key] = it }
                "proc" -> value.toDoubleOrNull()?.let { proc[key] = it }
                "thread" -> value.toDoubleOrNull()?.let { pct ->
                    val stable = stableThreadKey(key)
                    threads[stable] = (threads[stable] ?: 0.0) + pct
                }
                "core" -> value.toDoubleOrNull()?.let { cores[key] = it }
                "placement" -> value.toDoubleOrNull()?.let { placement[key] = it }
                "mem" -> value.toDoubleOrNull()?.let { memory[key] = it }
                "memkind" -> value.toDoubleOrNull()?.let { memoryKinds[key] = it }
            }
        }
        return Summary(info, warnings, metrics, fps, copy, proc, threads, cores, placement, memory, memoryKinds)
    }

    /**
     * Same rule as [BenchReport.camdInvolved], read back from `summary.tsv` so old
     * and new runs stay comparable: recording, camd at least 1 % of a core, or grabber copies.
     */
    fun camdInvolved(s: Summary): Boolean {
        val recording = BenchLogs.statusFields(s.info["status_start"].orEmpty())["rec_active"] == "1" ||
            BenchLogs.statusFields(s.info["status_end"].orEmpty())["rec_active"] == "1"
        return recording ||
            (s.metrics["camd_app_pct"] ?: 0.0) >= 1.0 ||
            s.copyAvgMs.isNotEmpty()
    }

    /**
     * Comparison key without tid or a changing `Thread-N` number, so two runs match.
     * Duplicate names such as `DefaultDispatch` are summed. Already-stable keys stay as they are.
     */
    fun stableThreadKey(key: String): String {
        val renamedTid = TID_RENAMED.find(key)
        val renamedBare = key.endsWith(RENAMED_MARK)
        if (renamedTid != null || renamedBare) {
            var base = key.replace(TID_RENAMED, "")
            if (base.endsWith(RENAMED_MARK)) base = base.removeSuffix(RENAMED_MARK)
            if (base.endsWith("*")) return "$base$RENAMED_MARK"
            val owner = base.substringBefore('/')
            val name = base.substringAfter('/', missingDelimiterValue = base)
            val stem = name.replace(TRAILING_NUMBER, "").trimEnd('-', '_', '.', ' ')
            val label = if (stem.isEmpty()) "имя менялось" else "$stem*$RENAMED_MARK"
            return if (owner == base) label else "$owner/$label"
        }
        return stripStableThreadNumber(key.replace(TID_SUFFIX, ""))
    }

    /** Drop a trailing `Thread-N` index so a constant `Thread-5` matches across runs. */
    private fun stripStableThreadNumber(key: String): String {
        val owner = key.substringBefore('/')
        val name = key.substringAfter('/', missingDelimiterValue = key)
        val stripped = THREAD_NUMBER.replace(name, "Thread*")
        return if (owner == key) stripped else "$owner/$stripped"
    }

    /** Sum rows that share a stable name; used when writing `summary.tsv`. */
    fun threadsForCompare(threads: List<BenchAccumulator.Usage>): List<BenchAccumulator.Usage> {
        val grouped = LinkedHashMap<String, MutableList<BenchAccumulator.Usage>>()
        threads.forEach { usage ->
            grouped.getOrPut(stableThreadKey(usage.name)) { ArrayList() } += usage
        }
        return grouped.map { (key, group) ->
            BenchAccumulator.Usage(key, group.sumOf { it.avgPct }, group.maxOf { it.maxPct })
        }.sortedByDescending { it.avgPct }
    }

    private val metricLabels = listOf(
        "cpu_busy_pct" to "Процессор занят, % всех ядер",
        "cpu_cores_used" to "Процессор занят, ядер",
        "cpu_busy_max_pct" to "Пик за выборку, % всех ядер",
        "gpu_busy_avg_pct" to "GPU занят в среднем, %",
        "gpu_busy_max_pct" to "GPU занят, пик за выборку, %",
        "gpu_freq_avg_mhz" to "Частота GPU средняя, МГц",
        "gpu_freq_max_mhz" to "Частота GPU максимальная, МГц",
        "gpu_freq_ceiling_mhz" to "Потолок частоты GPU, МГц",
        "our_mem_avg_mb" to "Память наших и DCL в среднем, МБ",
        "our_mem_growth_mb" to "Рост памяти наших и DCL за замер, МБ",
        "our_mem_growth_median_mb" to "Рост памяти по медианам окон, МБ",
        "mem_available_avg_mb" to "MemAvailable в среднем, МБ",
        "mem_available_min_mb" to "Минимум MemAvailable, МБ",
        "duration_s" to "Длительность, с",
    )

    private val camdMetricLabels = listOf(
        "camd_app_pct" to "camd (приложение), % ядра",
        "camd_grab_pct" to "camd_grab, % ядра",
        "camd_total_pct" to "camd всего, % ядра",
    )

    fun text(a: Summary, b: Summary, nameA: String, nameB: String): String = buildString {
        val camdOn = camdInvolved(a) || camdInvolved(b)
        appendLine("Сравнение замеров")
        appendLine(runHeader("A", nameA, a))
        appendLine(runHeader("B", nameB, b))
        a.warnings.forEach { appendLine("ВНИМАНИЕ (A): $it") }
        b.warnings.forEach { appendLine("ВНИМАНИЕ (B): $it") }
        appendLine()
        header("Итог")
        metricLabels.forEach { (key, label) ->
            row(label, a.metrics[key], b.metrics[key])
            if (key == "cpu_cores_used" && camdOn) {
                camdMetricLabels.forEach { (camdKey, camdLabel) ->
                    row(camdLabel, a.metrics[camdKey], b.metrics[camdKey])
                }
            }
        }
        if (camdOn) {
            row("Всё остальное (не camd), % ядра", othersPct(a), othersPct(b))

            appendLine()
            header("Фактическая частота записи, кадр/с")
            (a.fps.keys + b.fps.keys).distinct().sorted().forEach { row(it, a.fps[it], b.fps[it]) }

            appendLine()
            header("camd_grab: memcpy кадра, мс")
            (a.copyAvgMs.keys + b.copyAvgMs.keys).distinct().sorted().forEach { row(it, a.copyAvgMs[it], b.copyAvgMs[it]) }
        }

        appendLine()
        header("Процессы, % ядра")
        rankedKeys(a.proc, b.proc, 15).forEach { row(it, a.proc[it], b.proc[it]) }

        if (a.cores.isNotEmpty() || b.cores.isNotEmpty()) {
            appendLine()
            header("Ядра: занято в среднем, %")
            (a.cores.keys + b.cores.keys).distinct().sortedBy { it.removePrefix("cpu").toIntOrNull() ?: 0 }
                .forEach { row(it, a.cores[it], b.cores[it]) }
        }

        val ours = rankedKeys(a.proc.filterKeys(OurApps::isOurs), b.proc.filterKeys(OurApps::isOurs), Int.MAX_VALUE)
        appendLine()
        header("Наши приложения и DCL, % ядра")
        ours.forEach { row(it, a.proc[it], b.proc[it]) }

        val withMemory = rankedKeys(a.memory, b.memory, Int.MAX_VALUE)
        if (withMemory.isNotEmpty()) {
            appendLine()
            header("Память наших приложений и DCL в среднем, МБ")
            withMemory.forEach { row(it, a.memory[it], b.memory[it]) }
        }
        withMemory.forEach { owner ->
            val kinds = BenchAccumulator.MemoryKind.entries.map { it to "$owner/${it.key}" }
                .filter { (_, key) -> maxOf(a.memoryKinds[key] ?: 0.0, b.memoryKinds[key] ?: 0.0) >= MIN_SHOWN_MB }
            if (kinds.isEmpty()) return@forEach
            appendLine()
            header("${OurApps.label(owner)}: память в конце, МБ")
            kinds.forEach { (kind, key) -> row(kind.label, a.memoryKinds[key], b.memoryKinds[key]) }
        }

        ours.forEach { owner ->
            val threadsA = a.threads.filterKeys { OurApps.ownerOf(it) == owner }
            val threadsB = b.threads.filterKeys { OurApps.ownerOf(it) == owner }
            val keys = rankedKeys(threadsA, threadsB, THREADS_PER_APP)
                .filter { maxOf(threadsA[it] ?: 0.0, threadsB[it] ?: 0.0) >= MIN_SHOWN_PCT }
            val placementKeys = (a.placement.keys + b.placement.keys).filter { it.substringBeforeLast('@') == owner }
                .distinct().sortedBy { it.substringAfterLast("@cpu").toIntOrNull() ?: 0 }
            if (placementKeys.isNotEmpty()) {
                appendLine()
                header("${OurApps.label(owner)}: доля времени по ядрам, %")
                placementKeys.forEach { row(it.substringAfterLast('@'), a.placement[it], b.placement[it]) }
            }
            if (keys.isEmpty()) return@forEach
            appendLine()
            header("Потоки ${OurApps.label(owner)}, % ядра")
            keys.forEach { row(it.substringAfter('/'), threadsA[it], threadsB[it]) }
        }
        appendLine()
        appendLine("«—» — значения нет в этом замере (старая версия его не пишет или процесс не работал).")
    }

    private fun runHeader(mark: String, name: String, s: Summary): String = buildString {
        append("$mark: $name — TBM ${s.info["tbm"] ?: "?"}")
        if (camdInvolved(s)) {
            append(", camd ${s.info["camd"] ?: "?"}, camd_grab ${s.info["grab"] ?: "?"}")
        }
        val started = s.info["started"].orEmpty()
        if (started.isNotEmpty()) append(", $started")
    }

    /** Load outside camd; when it differs a lot, the total CPU of the two runs is not comparable. */
    private fun othersPct(s: Summary): Double? {
        val cores = s.metrics["cpu_cores_used"] ?: return null
        val camd = s.metrics["camd_total_pct"] ?: return null
        return cores * 100 - camd
    }

    /** Keys from both runs, ordered by the larger of the two values. */
    private fun rankedKeys(a: Map<String, Double>, b: Map<String, Double>, limit: Int): List<String> =
        (a.keys + b.keys).distinct()
            .sortedByDescending { maxOf(a[it] ?: 0.0, b[it] ?: 0.0) }
            .take(limit)

    private fun StringBuilder.header(title: String) {
        appendLine("== $title ==")
        appendLine(String.format(Locale.US, "%-44s %10s %10s %10s %8s", "", "A", "B", "B−A", "B/A"))
    }

    private fun StringBuilder.row(label: String, a: Double?, b: Double?) {
        val diff = if (a != null && b != null) signed(b - a) else "—"
        val ratio = if (a != null && b != null && a > 0.0) String.format(Locale.US, "%.2f", b / a) else "—"
        appendLine(
            String.format(
                Locale.US, "%-44s %10s %10s %10s %8s",
                label.take(44), a?.let { num(it) } ?: "—", b?.let { num(it) } ?: "—", diff, ratio,
            ),
        )
    }

    private fun num(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun signed(value: Double): String = String.format(Locale.US, "%+.2f", value)
}
