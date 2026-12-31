package vad.dashing.camd

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * One mapping of a grabber UYVY file for a SNAP series. [currentSeq] peeks the
 * header; [read] copies a slot only when the caller already saw a new seq.
 */
internal class SnapMappedFrames(
    private val physicalId: Int,
) {
    private var source: RandomAccessFile? = null
    private var buffer: ByteBuffer? = null
    private var inode = 0L
    private var length = 0L

    fun currentSeq(): Int {
        val mapped = ensureMapped() ?: return 0
        return mapped.getInt(16)
    }

    fun read(): SnapRawFrame? {
        val mapped = ensureMapped() ?: return null
        val slot = readUyvySlot(mapped) ?: return null
        val bytes = slot.slotBytes
        val offset = UYVY_HEADER + slot.slot * bytes
        val copy = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        val view = mapped.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        view.position(offset)
        view.limit(offset + bytes)
        copy.put(view)
        if (mapped.getInt(16) != slot.seq) return null
        copy.position(0)
        return SnapRawFrame(slot.width, slot.height, slot.seq, copy)
    }

    fun close() {
        runCatching { source?.close() }
        source = null
        buffer = null
        inode = 0L
        length = 0L
    }

    private fun ensureMapped(): ByteBuffer? {
        val frame = File(GrabberScripts.frame(physicalId))
        if (!frame.isFile) {
            close()
            return null
        }
        val current = source
        val mapped = buffer
        if (current != null && mapped != null) {
            val stat = runCatching { android.system.Os.stat(frame.absolutePath) }.getOrNull()
            if (stat != null && stat.st_ino == inode && stat.st_size == length) {
                return mapped
            }
            close()
        }
        val probe = runCatching { RandomAccessFile(frame, "r") }.getOrNull() ?: return null
        val stat = runCatching { android.system.Os.fstat(probe.fd) }.getOrNull()
        val size = runCatching { probe.length() }.getOrDefault(0L)
        if (stat == null || size < UYVY_HEADER) {
            runCatching { probe.close() }
            return null
        }
        val mappedNew = runCatching {
            probe.channel.map(FileChannel.MapMode.READ_ONLY, 0, size).order(ByteOrder.LITTLE_ENDIAN)
        }.getOrNull()
        if (mappedNew == null) {
            runCatching { probe.close() }
            return null
        }
        source = probe
        buffer = mappedNew
        inode = stat.st_ino
        length = size
        return mappedNew
    }

    companion object {
        fun currentSeq(physicalId: Int): Int {
            val frames = SnapMappedFrames(physicalId)
            return try {
                frames.currentSeq()
            } finally {
                frames.close()
            }
        }
    }
}
