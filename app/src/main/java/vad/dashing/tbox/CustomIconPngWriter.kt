package vad.dashing.tbox

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Writes an ARGB [Bitmap] as a PNG file without [Bitmap.compress]. */
internal object CustomIconPngWriter {

    fun write(bitmap: Bitmap, dest: File, maxBytes: Long): Boolean {
        val bytes = encode(bitmap) ?: return false
        if (bytes.isEmpty() || bytes.size.toLong() > maxBytes) return false
        return try {
            dest.writeBytes(bytes)
            dest.exists() && dest.length() > 0L && dest.length() <= maxBytes
        } catch (_: Exception) {
            dest.delete()
            false
        }
    }

    internal fun encode(bitmap: Bitmap): ByteArray? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val raw = ByteArray((width * 4 + 1) * height)
        var offset = 0
        var pixelIndex = 0
        repeat(height) {
            raw[offset++] = 0
            repeat(width) {
                val color = pixels[pixelIndex++]
                raw[offset++] = ((color ushr 16) and 0xFF).toByte()
                raw[offset++] = ((color ushr 8) and 0xFF).toByte()
                raw[offset++] = (color and 0xFF).toByte()
                raw[offset++] = ((color ushr 24) and 0xFF).toByte()
            }
        }
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        val compressed = try {
            deflater.setInput(raw)
            deflater.finish()
            val out = ByteArrayOutputStream(raw.size / 2)
            val buffer = ByteArray(8 * 1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                if (n > 0) out.write(buffer, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
        val png = ByteArrayOutputStream(compressed.size + 128)
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        writeChunk(png, "IHDR", ihdr(width, height))
        writeChunk(png, "IDAT", compressed)
        writeChunk(png, "IEND", ByteArray(0))
        return png.toByteArray()
    }

    private fun ihdr(width: Int, height: Int): ByteArray {
        val data = ByteArray(13)
        writeInt(data, 0, width)
        writeInt(data, 4, height)
        data[8] = 8
        data[9] = 6
        return data
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        writeInt(out, data.size)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeInt(out, crc.value.toInt())
    }

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeInt(target: ByteArray, offset: Int, value: Int) {
        target[offset] = ((value ushr 24) and 0xFF).toByte()
        target[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 3] = (value and 0xFF).toByte()
    }
}
