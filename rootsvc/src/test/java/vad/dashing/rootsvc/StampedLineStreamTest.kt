package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.policy.StampedLineStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class StampedLineStreamTest {
    @Test
    fun stampsOncePerLineAcrossPartialWrites() {
        val sink = ByteArrayOutputStream()
        var now = 0L
        val stream = StampedLineStream(sink, StampedLineStream.Clock { now })
        stream.write("hel".toByteArray(StandardCharsets.UTF_8))
        now = 1_000L
        stream.write("lo\nwor".toByteArray(StandardCharsets.UTF_8))
        stream.write("ld\n".toByteArray(StandardCharsets.UTF_8))
        stream.flush()
        val text = sink.toString("UTF-8")
        val lines = text.split('\n').filter { it.isNotEmpty() }
        assertEquals(2, lines.size)
        assertTrue(lines[0].endsWith(" hello"))
        assertTrue(lines[1].endsWith(" world"))
        assertEquals(2, lines[0].split(" hello").size)
        assertEquals(1, Regex(" hello").findAll(lines[0]).count())
        val stamp = Regex("""^\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} """)
        assertTrue(stamp.containsMatchIn(lines[0]))
        assertTrue(stamp.containsMatchIn(lines[1]))
    }

    @Test
    fun utf8PayloadSurvives() {
        val sink = ByteArrayOutputStream()
        val stream = StampedLineStream(sink, StampedLineStream.Clock { 0L })
        stream.write("причина\n".toByteArray(StandardCharsets.UTF_8))
        stream.flush()
        val text = sink.toString("UTF-8")
        assertTrue(text.contains("причина"))
    }
}
