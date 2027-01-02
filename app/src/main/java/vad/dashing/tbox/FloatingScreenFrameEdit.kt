package vad.dashing.tbox

import kotlin.math.roundToInt

enum class FloatingScreenFrameHandle(val left: Boolean, val top: Boolean) {
    TOP_LEFT(true, true),
    TOP_RIGHT(false, true),
    BOTTOM_LEFT(true, false),
    BOTTOM_RIGHT(false, false),
}

/** Geometry of a floating screen while it is edited on screen. Every change is saved when the finger lifts. */
data class FloatingScreenFrameEdit(
    val bounds: PanelPxBounds,
    val fullscreen: Boolean,
    val displayWidth: Int,
    val displayHeight: Int,
    /** Windowed bounds kept while [fullscreen], restored when full screen is switched off. */
    val windowedBounds: PanelPxBounds,
    /** Grid step in px; below 1 the grid is off. */
    val snapStepPx: Float = 0f,
) {
    fun moved(from: PanelPxBounds, dx: Int, dy: Int): FloatingScreenFrameEdit {
        if (fullscreen) return this
        val moved = from.copy(x = from.x + snap(dx), y = from.y + snap(dy))
        return copy(bounds = FloatingScreenGeometry.clamp(moved, displayWidth, displayHeight))
    }

    /** The opposite corner stays in place. The first size change leaves full screen. */
    fun resized(from: PanelPxBounds, handle: FloatingScreenFrameHandle, dx: Int, dy: Int): FloatingScreenFrameEdit {
        val minW = minOf(FloatingScreenGeometry.MIN_WIDTH, displayWidth)
        val minH = minOf(FloatingScreenGeometry.MIN_HEIGHT, displayHeight)
        var left = from.x
        var top = from.y
        var right = from.x + from.width
        var bottom = from.y + from.height
        if (handle.left) left = (left + snap(dx)).coerceIn(0, right - minW) else right = (right + snap(dx)).coerceIn(left + minW, displayWidth)
        if (handle.top) top = (top + snap(dy)).coerceIn(0, bottom - minH) else bottom = (bottom + snap(dy)).coerceIn(top + minH, displayHeight)
        val next = PanelPxBounds(left, top, right - left, bottom - top)
        if (next == bounds) return this
        return copy(bounds = next, fullscreen = false, windowedBounds = next)
    }

    fun withFullscreen(on: Boolean): FloatingScreenFrameEdit = when {
        on == fullscreen -> this
        on -> copy(bounds = PanelPxBounds(0, 0, displayWidth, displayHeight), fullscreen = true, windowedBounds = bounds)
        else -> copy(bounds = FloatingScreenGeometry.clamp(windowedBounds, displayWidth, displayHeight), fullscreen = false)
    }

    fun applyTo(config: FloatingScreenConfig): FloatingScreenConfig =
        config.copy(fullscreen = fullscreen).withBounds(if (fullscreen) windowedBounds else bounds)

    private fun snap(delta: Int): Int =
        if (snapStepPx < 1f) delta else (delta / snapStepPx).roundToInt() * snapStepPx.roundToInt()

    companion object {
        const val TIMEOUT_MS = 300_000L

        fun start(
            config: FloatingScreenConfig,
            displayWidth: Int,
            displayHeight: Int,
            snapStepPx: Float = 0f,
        ) = FloatingScreenFrameEdit(
            bounds = FloatingScreenGeometry.resolve(config, displayWidth, displayHeight),
            fullscreen = config.fullscreen,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            windowedBounds = FloatingScreenGeometry.resolveWindow(config, displayWidth, displayHeight),
            snapStepPx = snapStepPx,
        )
    }
}
