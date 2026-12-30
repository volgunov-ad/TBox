package vad.dashing.camd

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Copies one published UYVY slot and re-checks `seq` so a torn frame is dropped. */
internal object SnapFrameReader {
    fun currentSeq(physicalId: Int): Int {
        val mapped = map(physicalId) ?: return 0
        return try {
            mapped.buffer.getInt(16)
        } finally {
            mapped.close()
        }
    }

    fun read(physicalId: Int): SnapRawFrame? {
        val mapped = map(physicalId) ?: return null
        return try {
            val slot = readUyvySlot(mapped.buffer) ?: return null
            val bytes = slot.slotBytes
            val offset = UYVY_HEADER + slot.slot * bytes
            val copy = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            val view = mapped.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            view.position(offset)
            view.limit(offset + bytes)
            copy.put(view)
            if (mapped.buffer.getInt(16) != slot.seq) return null
            copy.position(0)
            SnapRawFrame(slot.width, slot.height, slot.seq, copy)
        } finally {
            mapped.close()
        }
    }

    private fun map(physicalId: Int): Mapped? {
        val frame = File(GrabberScripts.frame(physicalId))
        if (!frame.isFile) return null
        val probe = runCatching { RandomAccessFile(frame, "r") }.getOrNull() ?: return null
        val length = runCatching { probe.length() }.getOrDefault(0L)
        if (length < UYVY_HEADER) {
            runCatching { probe.close() }
            return null
        }
        val buffer = runCatching {
            probe.channel.map(FileChannel.MapMode.READ_ONLY, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        }.getOrNull()
        if (buffer == null) {
            runCatching { probe.close() }
            return null
        }
        return Mapped(probe, buffer)
    }

    private class Mapped(
        val source: RandomAccessFile,
        val buffer: ByteBuffer,
    ) {
        fun close() {
            runCatching { source.close() }
        }
    }
}
