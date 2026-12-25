package vad.dashing.camdbench

import java.util.Locale

/**
 * Sidecar files written next to the sampler during a run: focused app, gfxinfo frame
 * counts, and marks the person pressed. Old runs have none of these files.
 */
object BenchSidecar {

    class Focus(val wallMs: Long, val component: String) {
        val packageName: String get() = component.substringBefore('/')
    }

    class Frames(val wallMs: Long, val packageName: String, val total: Int, val janky: Int)

    class Mark(val wallMs: Long, val elapsedSec: Double, val label: String)

    class FrameDelta(
        val packageName: String,
        val frames: Int,
        val janky: Int,
        val seconds: Double,
    ) {
        val fps: Double get() = if (seconds > 0) frames / seconds else 0.0
    }

    private val focusLine = Regex("""^F\s+(\d+)\s+(\S+)(?:\s+(\S+))?""")
    private val framesLine = Regex("""^G\s+(\d+)\s+(\S+)\s+(\d+)\s+(\d+)""")
    private val markLine = Regex("""^M\s+(\d+)\s+([\d.]+)\s+(.*)$""")
    private val totalFrames = Regex("""Total frames rendered:\s+(\d+)""")
    private val jankyFrames = Regex("""Janky frames:\s+(\d+)""")
    private val focusComponent = Regex("""([A-Za-z0-9._]+)/([A-Za-z0-9._$]+)""")

    fun parseFocus(text: String): List<Focus> = text.lineSequence().mapNotNull { line ->
        val match = focusLine.find(line.trim()) ?: return@mapNotNull null
        val component = match.groupValues[2]
        if (component == "?" || component == "none") Focus(match.groupValues[1].toLong(), "?")
        else Focus(match.groupValues[1].toLong(), component)
    }.toList()

    fun parseFrames(text: String): List<Frames> = text.lineSequence().mapNotNull { line ->
        val match = framesLine.find(line.trim()) ?: return@mapNotNull null
        Frames(
            match.groupValues[1].toLong(),
            match.groupValues[2],
            match.groupValues[3].toInt(),
            match.groupValues[4].toInt(),
        )
    }.toList()

    fun parseMarks(text: String): List<Mark> = text.lineSequence().mapNotNull { line ->
        val match = markLine.find(line.trim()) ?: return@mapNotNull null
        Mark(match.groupValues[1].toLong(), match.groupValues[2].toDouble(), match.groupValues[3].ifBlank { "метка" })
    }.toList()

    fun parseGfxinfoDump(packageName: String, dump: String, wallMs: Long): Frames? {
        val total = totalFrames.find(dump)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val janky = jankyFrames.find(dump)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return Frames(wallMs, packageName, total, janky)
    }

    fun componentFromDumpsys(dump: String): String {
        val line = dump.lineSequence().firstOrNull {
            it.contains("mCurrentFocus") || it.contains("mFocusedApp") || it.contains("mResumedActivity")
        } ?: return "?"
        return focusComponent.find(line)?.value ?: "?"
    }

    fun focusSwitches(samples: List<Focus>): List<Focus> {
        val result = ArrayList<Focus>()
        var last: String? = null
        samples.forEach { sample ->
            if (sample.component != last) {
                result += sample
                last = sample.component
            }
        }
        return result
    }

    fun frameDeltas(samples: List<Frames>): List<FrameDelta> {
        return samples.groupBy { it.packageName }.mapNotNull { (pkg, rows) ->
            val ordered = rows.sortedBy { it.wallMs }
            if (ordered.size < 2) return@mapNotNull null
            val first = ordered.first()
            val last = ordered.last()
            val seconds = (last.wallMs - first.wallMs) / 1000.0
            FrameDelta(
                packageName = pkg,
                frames = (last.total - first.total).coerceAtLeast(0),
                janky = (last.janky - first.janky).coerceAtLeast(0),
                seconds = seconds,
            )
        }
    }

    fun formatMark(wallMs: Long, elapsedSec: Double, label: String): String =
        "M $wallMs ${String.format(Locale.US, "%.1f", elapsedSec)} $label\n"
}
