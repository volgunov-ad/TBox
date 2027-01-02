package vad.dashing.tbox

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.ui.FloatingScreenHoldAction
import vad.dashing.tbox.ui.floatingScreenHandleAt
import vad.dashing.tbox.ui.floatingScreenHoldAction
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
    fun move_snapsFromGestureStart() {
        val snapped = edit.copy(snapStepPx = 20f)
        assertEquals(PanelPxBounds(140, 100, 800, 600), snapped.moved(from, 44, 9).bounds)
        assertEquals(from, snapped.moved(from, 9, -9).bounds)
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
    fun release_savesBounds() {
        val moved = edit.moved(from, 50, -20)
        assertEquals(config.withBounds(moved.bounds), moved.applyTo(config))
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
    fun fullscreenSwitch_restoresWindowedBounds() {
        val full = config.copy(fullscreen = true)
        val start = FloatingScreenFrameEdit.start(full, 1920, 1080)
        assertEquals(PanelPxBounds(0, 0, 1920, 1080), start.bounds)
        val windowed = start.withFullscreen(false)
        assertEquals(from, windowed.bounds)
        assertEquals(full.copy(fullscreen = false), windowed.applyTo(full))
        val back = windowed.moved(from, 10, 10).withFullscreen(true)
        assertEquals(PanelPxBounds(0, 0, 1920, 1080), back.bounds)
        assertEquals(full.withBounds(PanelPxBounds(110, 110, 800, 600)), back.applyTo(full))
        assertEquals(start, start.withFullscreen(true))
    }

    @Test
    fun fullscreenSwitch_withoutStoredSize_usesHalfDisplay() {
        val full = FloatingScreenConfig("floating-screen-2")
        val windowed = FloatingScreenFrameEdit.start(full, 1920, 1080).withFullscreen(false)
        assertEquals(PanelPxBounds(0, 0, 960, 540), windowed.bounds)
    }

    @Test
    fun handles_areAtCorners() {
        assertEquals(FloatingScreenFrameHandle.TOP_LEFT, floatingScreenHandleAt(from, Offset(110f, 110f), 60f))
        assertEquals(FloatingScreenFrameHandle.BOTTOM_RIGHT, floatingScreenHandleAt(from, Offset(890f, 690f), 60f))
        assertNull(floatingScreenHandleAt(from, Offset(500f, 400f), 60f))
        assertNull(floatingScreenHandleAt(from, Offset(50f, 50f), 60f))
    }

    @Test
    fun hold_startsOrEndsFrameEdit() {
        assertEquals(FloatingScreenHoldAction.START_FRAME_EDIT, floatingScreenHoldAction(frameEditEnabled = true, frameEditing = false))
        assertEquals(FloatingScreenHoldAction.NONE, floatingScreenHoldAction(frameEditEnabled = false, frameEditing = false))
        assertEquals(FloatingScreenHoldAction.END_FRAME_EDIT, floatingScreenHoldAction(frameEditEnabled = false, frameEditing = true))
        assertEquals(FloatingScreenHoldAction.END_FRAME_EDIT, floatingScreenHoldAction(frameEditEnabled = true, frameEditing = true))
    }

    @Test
    fun button_showsOnlyInPanelEdit() {
        assertTrue(isFloatingScreenFrameButtonVisible(panelEditing = true, frameEditing = false))
        assertFalse(isFloatingScreenFrameButtonVisible(panelEditing = false, frameEditing = false))
        assertFalse(isFloatingScreenFrameButtonVisible(panelEditing = true, frameEditing = true))
    }

    @Test
    fun settingsRequest_needsShownScreen() {
        FloatingScreenController.detach()
        assertFalse(FloatingScreenController.requestFrameEdit("floating-screen-1"))
        FloatingScreenController.attach { true }
        try {
            assertFalse(FloatingScreenController.requestFrameEdit("floating-screen-1"))
            FloatingScreenController.apply("floating-screen-1", FloatingScreenOp.SHOW)
            assertTrue(FloatingScreenController.requestFrameEdit("floating-screen-1"))
            assertTrue("floating-screen-1" in FloatingScreenController.frameEditRequests.value)
            FloatingScreenController.consumeFrameEditRequest("floating-screen-1")
            assertTrue(FloatingScreenController.frameEditRequests.value.isEmpty())
            FloatingScreenController.update { it.copy(suspended = true) }
            assertFalse(FloatingScreenController.requestFrameEdit("floating-screen-1"))
        } finally {
            FloatingScreenController.detach()
        }
    }
}
