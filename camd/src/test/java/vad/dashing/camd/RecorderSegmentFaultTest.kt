package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RecorderSegmentFaultTest {

    @Test
    fun detectsEioOpenFailedMessage() {
        val error = IOException(
            "/storage/E478/DashingREC/cam9_2026-12-15_19-01-01.mp4: open failed: EIO (I/O error)",
        )
        assertTrue(RecorderSegmentFault.isMediaIoFailure(error))
    }

    @Test
    fun detectsEnospcAndNestedCause() {
        assertTrue(RecorderSegmentFault.isMediaIoFailure(IOException("ENOSPC")))
        assertTrue(
            RecorderSegmentFault.isMediaIoFailure(
                RuntimeException("muxer", IOException("write failed: I/O error")),
            ),
        )
    }

    @Test
    fun ignoresUnrelatedMuxerGlitch() {
        assertFalse(RecorderSegmentFault.isMediaIoFailure(IllegalStateException("encoder surface")))
        assertFalse(RecorderSegmentFault.isMediaIoFailure(RuntimeException("unexpected null")))
    }

    @Test
    fun parksImmediatelyOnMediaIoOtherwiseAfterThreshold() {
        assertTrue(RecorderSegmentFault.shouldPark(1, mediaIo = true))
        assertFalse(RecorderSegmentFault.shouldPark(1, mediaIo = false))
        assertFalse(
            RecorderSegmentFault.shouldPark(
                RecorderSegmentFault.MAX_TRANSIENT_FAILURES - 1,
                mediaIo = false,
            ),
        )
        assertTrue(
            RecorderSegmentFault.shouldPark(
                RecorderSegmentFault.MAX_TRANSIENT_FAILURES,
                mediaIo = false,
            ),
        )
    }

    @Test
    fun waitingMessageIsClearForMediaIo() {
        val msg = RecorderSegmentFault.waitingMessage(
            inputId = 9,
            mediaIo = true,
            detail = "open failed: EIO (I/O error)",
        )
        assertTrue(msg.contains("ошибка носителя"))
        assertTrue(msg.contains("смените папку или флешку"))
        assertTrue(msg.contains("EIO"))
        assertFalse(msg.contains("сегмент пропущен"))
    }

    @Test
    fun skipMessageKeepsLegacyWording() {
        assertEquals(
            "камера 8: сегмент пропущен — boom",
            RecorderSegmentFault.skipMessage(8, "boom"),
        )
    }
}
