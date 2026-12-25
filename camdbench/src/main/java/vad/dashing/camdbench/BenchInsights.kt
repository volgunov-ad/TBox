package vad.dashing.camdbench

/**
 * Report sections that can be rebuilt from the sampler intervals: drawing-load phases,
 * minute averages, cpuset-based foreground switches, and totals without the stretch
 * when this test's own screen was in front.
 */
object BenchInsights {

    /** RenderThread at or above this percent of a core is the expensive drawing step. */
    const val EXPENSIVE_RENDER_PCT = 15.0
    /** Below this the drawing step is the cheap one seen in the baseline runs. */
    const val CHEAP_RENDER_PCT = 12.0
    /** A phase shorter than this is absorbed into its neighbour. */
    const val MIN_PHASE_SEC = 20.0
    private const val SMOOTH_SAMPLES = 4

    enum class DrawKind(val label: String) {
        CHEAP("дешёвая"),
        MID("средняя"),
        EXPENSIVE("дорогая"),
    }

    class Phase(
        val startSec: Double,
        val endSec: Double,
        val kind: DrawKind,
        val tbmPct: Double,
        val renderPct: Double,
        val mainPct: Double,
        val gpuPct: Double?,
        /** Share of the phase when TBM was in `/top-app`. */
        val tbmFrontShare: Double,
        val benchFrontShare: Double,
    ) {
        val durationSec: Double get() = (endSec - startSec).coerceAtLeast(0.0)
    }

    class Minute(
        val index: Int,
        val tbmPct: Double,
        val renderPct: Double,
        val mainPct: Double,
        val gpuPct: Double?,
        val tbmFrontShare: Double,
        val benchFrontShare: Double,
    )

    class Switch(
        val atSec: Double,
        val tbm: String,
        val bench: String,
        val dcl: String,
    )

    class Totals(
        val seconds: Double,
        val tbmPct: Double,
        val renderPct: Double,
        val mainPct: Double,
        val gpuPct: Double?,
    )

    fun phases(intervals: List<BenchAccumulator.Interval>): List<Phase> {
        if (intervals.isEmpty()) return emptyList()
        if (intervals.all { it.renderPct == 0.0 && it.tbmPct == 0.0 }) return emptyList()
        val labels = smoothKinds(intervals)
        val ranges = mergeShort(intervals, labels)
        return ranges.map { (from, to) ->
            val slice = intervals.subList(from, to)
            val renderPct = weighted(slice) { it.renderPct }
            Phase(
                startSec = slice.first().startSec,
                endSec = slice.last().endSec,
                kind = kindOf(renderPct),
                tbmPct = weighted(slice) { it.tbmPct },
                renderPct = renderPct,
                mainPct = weighted(slice) { it.mainPct },
                gpuPct = gpuAvg(slice),
                tbmFrontShare = share(slice) { it.tbmInFront },
                benchFrontShare = share(slice) { it.benchInFront },
            )
        }
    }

    fun minutes(intervals: List<BenchAccumulator.Interval>): List<Minute> {
        if (intervals.isEmpty()) return emptyList()
        return intervals.groupBy { (it.startSec / 60.0).toInt() }.toSortedMap().map { (index, slice) ->
            Minute(
                index = index,
                tbmPct = weighted(slice) { it.tbmPct },
                renderPct = weighted(slice) { it.renderPct },
                mainPct = weighted(slice) { it.mainPct },
                gpuPct = gpuAvg(slice),
                tbmFrontShare = share(slice) { it.tbmInFront },
                benchFrontShare = share(slice) { it.benchInFront },
            )
        }
    }

    fun switches(intervals: List<BenchAccumulator.Interval>): List<Switch> {
        if (intervals.isEmpty()) return emptyList()
        val result = ArrayList<Switch>()
        var last: Triple<String, String, String>? = null
        intervals.forEach { interval ->
            val now = Triple(frontLabel(interval.tbmCpuset), frontLabel(interval.benchCpuset), frontLabel(interval.dclCpuset))
            if (now != last) {
                result += Switch(interval.startSec, now.first, now.second, now.third)
                last = now
            }
        }
        return result
    }

    fun benchFrontRanges(intervals: List<BenchAccumulator.Interval>): List<Pair<Double, Double>> {
        val ranges = ArrayList<Pair<Double, Double>>()
        var start: Double? = null
        var end = 0.0
        intervals.forEach { interval ->
            if (interval.benchInFront) {
                if (start == null) start = interval.startSec
                end = interval.endSec
            } else if (start != null) {
                ranges += start!! to end
                start = null
            }
        }
        if (start != null) ranges += start!! to end
        return ranges
    }

    fun totals(intervals: List<BenchAccumulator.Interval>, skipBenchFront: Boolean): Totals? {
        val slice = if (skipBenchFront) intervals.filter { !it.benchInFront } else intervals
        if (slice.isEmpty()) return null
        return Totals(
            seconds = slice.sumOf { it.durationSec },
            tbmPct = weighted(slice) { it.tbmPct },
            renderPct = weighted(slice) { it.renderPct },
            mainPct = weighted(slice) { it.mainPct },
            gpuPct = gpuAvg(slice),
        )
    }

    private fun smoothKinds(intervals: List<BenchAccumulator.Interval>): List<DrawKind> {
        val render = intervals.map { it.renderPct }
        return render.indices.map { index ->
            val window = render.subList(maxOf(0, index - SMOOTH_SAMPLES + 1), index + 1)
            kindOf(median(window) ?: 0.0)
        }
    }

    private fun kindOf(renderPct: Double): DrawKind = when {
        renderPct >= EXPENSIVE_RENDER_PCT -> DrawKind.EXPENSIVE
        renderPct < CHEAP_RENDER_PCT -> DrawKind.CHEAP
        else -> DrawKind.MID
    }

    /**
     * Short runs first join each other, then a leftover shorter than [MIN_PHASE_SEC]
     * joins a neighbour. The phase kind is decided later from the merged average, so a
     * stretch of alternating steps is not painted with the first short label.
     */
    private fun mergeShort(
        intervals: List<BenchAccumulator.Interval>,
        labels: List<DrawKind>,
    ): List<Pair<Int, Int>> {
        var runs = ArrayList<Pair<Int, Int>>()
        var start = 0
        for (i in 1..labels.size) {
            if (i == labels.size || labels[i] != labels[start]) {
                runs += start to i
                start = i
            }
        }
        runs = joinAdjacentShort(intervals, runs)
        var changed = true
        while (changed && runs.size > 1) {
            changed = false
            val next = ArrayList<Pair<Int, Int>>()
            var i = 0
            while (i < runs.size) {
                val (from, to) = runs[i]
                if (durationOf(intervals, from, to) < MIN_PHASE_SEC) {
                    if (next.isNotEmpty()) {
                        val prev = next.removeAt(next.lastIndex)
                        next += prev.first to to
                    } else if (i + 1 < runs.size) {
                        val following = runs[i + 1]
                        runs[i + 1] = from to following.second
                    } else {
                        next += from to to
                    }
                    changed = true
                    i += 1
                    continue
                }
                next += from to to
                i += 1
            }
            runs = next
        }
        return joinSameKind(intervals, runs)
    }

    private fun joinAdjacentShort(
        intervals: List<BenchAccumulator.Interval>,
        runs: List<Pair<Int, Int>>,
    ): ArrayList<Pair<Int, Int>> {
        val joined = ArrayList<Pair<Int, Int>>()
        runs.forEach { run ->
            val short = durationOf(intervals, run.first, run.second) < MIN_PHASE_SEC
            val prevShort = joined.isNotEmpty() &&
                durationOf(intervals, joined.last().first, joined.last().second) < MIN_PHASE_SEC
            if (short && prevShort) {
                val prev = joined.removeAt(joined.lastIndex)
                joined += prev.first to run.second
            } else {
                joined += run
            }
        }
        return joined
    }

    private fun joinSameKind(
        intervals: List<BenchAccumulator.Interval>,
        runs: List<Pair<Int, Int>>,
    ): List<Pair<Int, Int>> {
        val joined = ArrayList<Pair<Int, Int>>()
        runs.forEach { run ->
            if (joined.isEmpty()) {
                joined += run
                return@forEach
            }
            val prev = joined.last()
            val prevKind = kindOf(weighted(intervals.subList(prev.first, prev.second)) { it.renderPct })
            val kind = kindOf(weighted(intervals.subList(run.first, run.second)) { it.renderPct })
            if (prevKind == kind) {
                joined[joined.lastIndex] = prev.first to run.second
            } else {
                joined += run
            }
        }
        return joined
    }

    private fun durationOf(intervals: List<BenchAccumulator.Interval>, from: Int, to: Int): Double =
        intervals[to - 1].endSec - intervals[from].startSec

    private fun weighted(slice: List<BenchAccumulator.Interval>, value: (BenchAccumulator.Interval) -> Double): Double {
        val seconds = slice.sumOf { it.durationSec }
        if (seconds <= 0.0) return 0.0
        return slice.sumOf { value(it) * it.durationSec } / seconds
    }

    private fun share(slice: List<BenchAccumulator.Interval>, predicate: (BenchAccumulator.Interval) -> Boolean): Double {
        val seconds = slice.sumOf { it.durationSec }
        if (seconds <= 0.0) return 0.0
        return slice.filter(predicate).sumOf { it.durationSec } / seconds
    }

    private fun gpuAvg(slice: List<BenchAccumulator.Interval>): Double? {
        val known = slice.mapNotNull { interval -> interval.gpuPct?.let { it to interval.durationSec } }
        val seconds = known.sumOf { it.second }
        if (seconds <= 0.0) return null
        return known.sumOf { it.first * it.second } / seconds
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private fun frontLabel(cpuset: String?): String = when (cpuset) {
        null -> "—"
        BenchAccumulator.TOP_APP -> "впереди"
        else -> cpuset.removePrefix("/")
    }
}
