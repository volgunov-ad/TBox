package vad.dashing.camdbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchSidecarTest {

    @Test
    fun focusFramesAndMarksParse() {
        val focus = BenchSidecar.parseFocus(
            "F 1000 vad.dashing.camdbench/vad.dashing.camdbench.MainActivity\n" +
                "F 3000 vad.dashing.tbox/vad.dashing.tbox.MainActivity\n" +
                "F 5000 vad.dashing.tbox/vad.dashing.tbox.MainActivity\n",
        )
        assertEquals(3, focus.size)
        assertEquals("vad.dashing.tbox", focus[1].packageName)
        assertEquals(2, BenchSidecar.focusSwitches(focus).size)

        val dump = """
            ** Graphics info for pid 1 [vad.dashing.tbox] **
            Total frames rendered: 120
            Janky frames: 4 (3.33%)
        """.trimIndent()
        val parsed = BenchSidecar.parseGfxinfoDump("vad.dashing.tbox", dump, 1000)!!
        assertEquals(120, parsed.total)
        assertEquals(4, parsed.janky)

        val frames = BenchSidecar.parseFrames("G 1000 vad.dashing.tbox 100 2\nG 11000 vad.dashing.tbox 160 5\n")
        val delta = BenchSidecar.frameDeltas(frames).single()
        assertEquals(60, delta.frames)
        assertEquals(3, delta.janky)
        assertEquals(6.0, delta.fps, 1e-9)

        val marks = BenchSidecar.parseMarks("M 2000 12.0 Листаю\n")
        assertEquals("Листаю", marks.single().label)
        assertEquals(
            "vad.dashing.tbox/vad.dashing.tbox.MainActivity",
            BenchSidecar.componentFromDumpsys("  mCurrentFocus=Window{abc u0 vad.dashing.tbox/vad.dashing.tbox.MainActivity}"),
        )
        assertTrue(BenchSidecar.formatMark(1, 2.0, "Снег").startsWith("M 1 2.0 Снег"))
    }
}
