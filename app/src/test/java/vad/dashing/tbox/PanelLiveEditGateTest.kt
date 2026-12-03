package vad.dashing.tbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelLiveEditGateTest {

    @Test
    fun afterLongPress_entersWhenEnabled() {
        assertTrue(PanelLiveEditGate.afterLongPress(editingEnabled = true, currentlyEditing = false))
    }

    @Test
    fun afterLongPress_exitsWhenEnabled() {
        assertFalse(PanelLiveEditGate.afterLongPress(editingEnabled = true, currentlyEditing = true))
    }

    @Test
    fun afterLongPress_doesNotEnterWhenDisabled() {
        assertFalse(PanelLiveEditGate.afterLongPress(editingEnabled = false, currentlyEditing = false))
    }

    @Test
    fun afterLongPress_exitsActiveSessionWhenDisabled() {
        assertFalse(PanelLiveEditGate.afterLongPress(editingEnabled = false, currentlyEditing = true))
    }

    @Test
    fun whileEnabled_keepsSessionOnlyWhenEditingIsAllowed() {
        assertTrue(PanelLiveEditGate.whileEnabled(editingEnabled = true, currentlyEditing = true))
        assertFalse(PanelLiveEditGate.whileEnabled(editingEnabled = true, currentlyEditing = false))
        assertFalse(PanelLiveEditGate.whileEnabled(editingEnabled = false, currentlyEditing = true))
        assertFalse(PanelLiveEditGate.whileEnabled(editingEnabled = false, currentlyEditing = false))
    }
}
