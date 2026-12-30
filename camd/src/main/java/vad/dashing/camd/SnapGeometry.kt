package vad.dashing.camd

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Output size of a SNAP JPEG: frame × crop, sides swapped when rotation is closer
 * to 90°/270° than to 0°/180°, long side capped at 1280 without upscaling.
 */
internal object SnapGeometry {
    data class Size(val width: Int, val height: Int)

    fun outputSize(
        frameWidth: Int,
        frameHeight: Int,
        crop: CamdCrop,
        rotation: Int,
    ): Size {
        val croppedW = max(1, (frameWidth * crop.w).roundToInt())
        val croppedH = max(1, (frameHeight * crop.h).roundToInt())
        val swapped = sidesSwap(rotation)
        var width = if (swapped) croppedH else croppedW
        var height = if (swapped) croppedW else croppedH
        val longSide = max(width, height)
        if (longSide > SnapLimits.MAX_LONG_SIDE) {
            val scale = SnapLimits.MAX_LONG_SIDE.toFloat() / longSide.toFloat()
            width = max(1, (width * scale).roundToInt())
            height = max(1, (height * scale).roundToInt())
        }
        return Size(width, height)
    }

    /** True when [rotation] is strictly closer to 90° or 270° than to 0° or 180°. */
    fun sidesSwap(rotation: Int): Boolean {
        val r = ((rotation % 360) + 360) % 360
        val dist90 = min(abs(r - 90), abs(r - 270))
        val dist0 = min(min(r, 360 - r), abs(r - 180))
        return dist90 < dist0
    }
}
