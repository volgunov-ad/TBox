package vad.dashing.camd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetEditorStateTest {
    @Test
    fun cropShiftAndWidthLimitEachOther() {
        val wide = PresetEditorState.applyCrop(CamdCrop.IDENTITY, w = 1f, x = 0.4f)
        assertEquals(0f, wide.x, 0.0001f)
        assertEquals(1f, wide.w, 0.0001f)
        val shifted = PresetEditorState.applyCrop(CamdCrop(0f, 0f, 0.5f, 1f), x = 0.8f)
        assertEquals(0.5f, shifted.x, 0.0001f)
        assertEquals(0.5f, shifted.w, 0.0001f)
        val narrowed = PresetEditorState.applyCrop(CamdCrop(0.6f, 0f, 0.5f, 1f), w = 0.3f)
        assertEquals(0.6f, narrowed.x, 0.0001f)
        assertEquals(0.3f, narrowed.w, 0.0001f)
    }

    @Test
    fun draftDirtyAndBuiltinReset() {
        val factory = CamdBuiltinPresets.byName("front_left")!!
        assertFalse(PresetEditorState.isDirty(factory, factory))
        val edited = factory.copy(rotation = 90)
        assertTrue(PresetEditorState.isDirty(factory, edited))
        assertEquals(factory, PresetEditorState.resetDraft(edited))
        val user = CamdPreset("my_corner", 8, rotation = 45, crop = CamdCrop(0.1f, 0.1f, 0.5f, 0.5f))
        val cleared = PresetEditorState.resetDraft(user)
        assertEquals(0, cleared.rotation)
        assertEquals(CamdCrop.IDENTITY, cleared.crop)
        assertTrue(cleared.defaultCorrection)
        assertEquals("my_corner", cleared.name)
        assertEquals(8, cleared.cameraId)
    }

    @Test
    fun correctionChoiceFollowsStockAndDefaultFlag() {
        val camera = CamdLensCorrection(k1 = -0.2f)
        val own = CamdLensCorrection(k1 = 0.4f)
        assertEquals(
            CamdLensCorrection.IDENTITY,
            PresetEditorState.resolvedLens(40, defaultCorrection = false, own = own, cameraLens = camera),
        )
        assertEquals(camera, PresetEditorState.resolvedLens(8, true, own, camera))
        assertEquals(own, PresetEditorState.resolvedLens(8, false, own, camera))
        val look = PresetEditorState.lookForPreset(
            CamdPreset("front_left", 8, crop = CamdCrop(0f, 0f, 0.5f, 1f)),
            camera,
            stockView = null,
            withoutSettings = false,
        )
        assertEquals(camera, look.lens)
        assertEquals(CamdCrop(0f, 0f, 0.5f, 1f), look.crop)
        val raw = PresetEditorState.lookForPreset(
            CamdPreset("front_left", 8, rotation = 90),
            camera,
            stockView = null,
            withoutSettings = true,
        )
        assertEquals(0, raw.rotation)
        assertTrue(raw.crop.isIdentity())
    }

    @Test
    fun staleRenderTokensAreDropped() {
        val gate = PreviewRenderGate()
        val first = gate.next()
        val second = gate.next()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun titlesAndGroupsCoverBuiltins() {
        val grouped = PresetEditorState.grouped(CamdBuiltinPresets.all)
        assertEquals(
            listOf(
                PresetEditorState.Group.FULL,
                PresetEditorState.Group.PART,
                PresetEditorState.Group.DCL,
                PresetEditorState.Group.STOCK,
            ),
            grouped.map { it.first },
        )
        assertEquals("Перед, левая половина", PresetEditorState.displayTitle(CamdBuiltinPresets.byName("front_left")!!))
        assertTrue(PresetEditorState.commandLine(CamdBuiltinPresets.byName("front_left")!!).startsWith("front_left · 8 ·"))
    }
}
