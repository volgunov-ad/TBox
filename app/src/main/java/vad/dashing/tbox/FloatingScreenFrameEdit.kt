package vad.dashing.tbox

enum class FloatingScreenFrameHandle(val left: Boolean, val top: Boolean) {
    TOP_LEFT(true, true),
    TOP_RIGHT(false, true),
    BOTTOM_LEFT(true, false),
    BOTTOM_RIGHT(false, false),
}

/** Draft geometry while the user drags the frame of a floating screen. */
data class FloatingScreenFrameEdit(
    val bounds: PanelPxBounds,
    val fullscreen: Boolean,
    val displayWidth: Int,
    val displayHeight: Int,
) {
    fun moved(from: PanelPxBounds, dx: Int, dy: Int): FloatingScreenFrameEdit =
        copy(bounds = FloatingScreenGeometry.clamp(from.copy(x = from.x + dx, y = from.y + dy), displayWidth, displayHeight))

    /** The opposite corner stays in place. */
    fun resized(from: PanelPxBounds, handle: FloatingScreenFrameHandle, dx: Int, dy: Int): FloatingScreenFrameEdit {
        val minW = minOf(FloatingScreenGeometry.MIN_WIDTH, displayWidth)
        val minH = minOf(FloatingScreenGeometry.MIN_HEIGHT, displayHeight)
        var left = from.x
        var top = from.y
        var right = from.x + from.width
        var bottom = from.y + from.height
        if (handle.left) left = (left + dx).coerceIn(0, right - minW) else right = (right + dx).coerceIn(left + minW, displayWidth)
        if (handle.top) top = (top + dy).coerceIn(0, bottom - minH) else bottom = (bottom + dy).coerceIn(top + minH, displayHeight)
        val next = PanelPxBounds(left, top, right - left, bottom - top)
        val resized = next.width != bounds.width || next.height != bounds.height
        return copy(bounds = next, fullscreen = fullscreen && !resized)
    }

    fun applyTo(config: FloatingScreenConfig): FloatingScreenConfig =
        if (fullscreen) config else config.copy(fullscreen = false).withBounds(bounds)

    companion object {
        const val TIMEOUT_MS = 300_000L

        fun start(config: FloatingScreenConfig, displayWidth: Int, displayHeight: Int) = FloatingScreenFrameEdit(
            bounds = FloatingScreenGeometry.resolve(config, displayWidth, displayHeight),
            fullscreen = config.fullscreen,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )
    }
}
