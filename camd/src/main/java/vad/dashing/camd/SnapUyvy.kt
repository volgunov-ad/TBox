package vad.dashing.camd

import java.nio.ByteBuffer

/**
 * Empty-frame probe matching `camd_grab`: an 8×8 grid of UYVY pairs. All-zero
 * UYVY paints green; Y≈41 / U≈240 / V≈110 paints blue. Other pictures, even
 * uniform ones, are treated as a real frame.
 */
internal object SnapUyvy {
    private const val GRID = 8
    private const val SPREAD = 6

    fun isEmptySignal(pixels: ByteBuffer, width: Int, height: Int, stride: Int = width * 2): Boolean {
        if (width < 2 || height < 2) return false
        var minY = 255
        var maxY = 0
        var minU = 255
        var maxU = 0
        var minV = 255
        var maxV = 0
        val pairsPerRow = width / 2
        val view = pixels.duplicate()
        for (gy in 0 until GRID) {
            val row = (height * (2 * gy + 1)) / (2 * GRID)
            for (gx in 0 until GRID) {
                val pair = (pairsPerRow * (2 * gx + 1)) / (2 * GRID)
                val offset = row * stride + pair * 4
                if (offset + 3 >= view.capacity()) return false
                val u = view.get(offset).toInt() and 0xff
                val y = view.get(offset + 1).toInt() and 0xff
                val v = view.get(offset + 2).toInt() and 0xff
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (u < minU) minU = u
                if (u > maxU) maxU = u
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
        }
        val uniform = maxY - minY <= SPREAD && maxU - minU <= SPREAD && maxV - minV <= SPREAD
        if (!uniform) return false
        val y = (minY + maxY) / 2
        val u = (minU + maxU) / 2
        val v = (minV + maxV) / 2
        val green = y <= SPREAD && u <= SPREAD && v <= SPREAD
        val blue = kotlin.math.abs(y - 41) <= SPREAD &&
            kotlin.math.abs(u - 240) <= SPREAD &&
            kotlin.math.abs(v - 110) <= SPREAD
        return green || blue
    }
}
