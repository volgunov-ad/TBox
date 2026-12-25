package vad.dashing.camdbench

import java.io.File

/** Marks the person pressed during a run: overlay button or the measurement screen. */
object BenchMarks {

    private val marks = ArrayList<BenchSidecar.Mark>()
    @Volatile
    private var startedWallMs = 0L

    @Synchronized
    fun reset(startedWallMs: Long) {
        marks.clear()
        this.startedWallMs = startedWallMs
    }

    @Synchronized
    fun add(label: String, nowMs: Long = System.currentTimeMillis()) {
        val elapsed = if (startedWallMs > 0L) (nowMs - startedWallMs) / 1000.0 else 0.0
        marks += BenchSidecar.Mark(nowMs, elapsed, label)
    }

    @Synchronized
    fun snapshot(): List<BenchSidecar.Mark> = marks.toList()

    @Synchronized
    fun write(file: File) {
        file.writeText(marks.joinToString("") { BenchSidecar.formatMark(it.wallMs, it.elapsedSec, it.label) })
    }
}
