package vad.dashing.tbox

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.ui.floatingScreenHandleAt
import vad.dashing.tbox.ui.isFloatingScreenFrameButtonVisible

class FloatingScreenFrameEditTest {
    private val config = FloatingScreenConfig("floating-screen-1", fullscreen = false, x = 100, y = 100, width = 800, height = 600)
    private val edit = FloatingScreenFrameEdit.start(config, 1920, 1080)
    private val from = edit.bounds

    @Test
    fun move_staysOnDisplay() {
        assertEquals(PanelPxBounds(150, 80, 800, 600), edit.moved(from, 50, -20).bounds)
        assertEquals(PanelPxBounds(1120, 0, 800, 600), edit.moved(from, 5000, -5000).bounds)
    }

    @Test
    fun resize_keepsOppositeCornerAndMinimum() {
        assertEquals(PanelPxBounds(200, 150, 700, 550), edit.resized(from, FloatingScreenFrameHandle.TOP_LEFT, 100, 50).bounds)
        assertEquals(PanelPxBounds(100, 100, 320, 240), edit.resized(from, FloatingScreenFrameHandle.BOTTOM_RIGHT, -5000, -5000).bounds)
        assertEquals(PanelPxBounds(580, 460, 320, 240), edit.resized(from, FloatingScreenFrameHandle.TOP_LEFT, 5000, 5000).bounds)
        assertEquals(PanelPxBounds(100, 0, 1820, 700), edit.resized(from, FloatingScreenFrameHandle.TOP_RIGHT, 5000, -5000).bounds)
        assertEquals(PanelPxBounds(0, 100, 900, 980), edit.resized(from, FloatingScreenFrameHandle.BOTTOM_LEFT, -5000, 5000).bounds)
    }

    @Test
    fun firstResize_leavesFullscreen() {
        val full = config.copy(fullscreen = true)
        val start = FloatingScreenFrameEdit.start(full, 1920, 1080)
        assertEquals(full, start.moved(start.bounds, 30, 30).applyTo(full))
        assertEquals(full, start.resized(start.bounds, FloatingScreenFrameHandle.BOTTOM_RIGHT, 10, 10).applyTo(full))
        val saved = start.resized(start.bounds, FloatingScreenFrameHandle.BOTTOM_RIGHT, -920, -80).applyTo(full)
        assertFalse(saved.fullscreen)
        assertEquals(PanelPxBounds(0, 0, 1000, 1000), FloatingScreenGeometry.resolve(saved, 1920, 1080))
    }

    @Test
    fun handles_areAtCorners() {
        assertEquals(FloatingScreenFrameHandle.TOP_LEFT, floatingScreenHandleAt(from, Offset(110f, 110f), 60f))
        assertEquals(FloatingScreenFrameHandle.BOTTOM_RIGHT, floatingScreenHandleAt(from, Offset(890f, 690f), 60f))
        assertNull(floatingScreenHandleAt(from, Offset(500f, 400f), 60f))
        assertNull(floatingScreenHandleAt(from, Offset(50f, 50f), 60f))
    }

    @Test
    fun button_needsLiveEdit() {
        assertTrue(isFloatingScreenFrameButtonVisible(true, panelEditing = true, revealed = false))
        assertTrue(isFloatingScreenFrameButtonVisible(true, panelEditing = false, revealed = true))
        assertFalse(isFloatingScreenFrameButtonVisible(true, panelEditing = false, revealed = false))
        assertFalse(isFloatingScreenFrameButtonVisible(false, panelEditing = true, revealed = true))
    }
}
