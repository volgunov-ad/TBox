package vad.dashing.tbox

/**
 * Live gesture edit on a dashboard panel: long-press enters drag/resize.
 * Tile and layout editors opened from Settings are not gated here.
 */
object PanelLiveEditGate {
    /**
     * Edit-mode flag after a widget long-press.
     * When [editingEnabled] is false, long-press never turns editing on
     * and a press during an active session turns it off.
     */
    fun afterLongPress(editingEnabled: Boolean, currentlyEditing: Boolean): Boolean =
        if (editingEnabled) !currentlyEditing else false

    /**
     * Edit-mode flag while the preference may have changed mid-session.
     * Turning editing off exits an in-progress session.
     */
    fun whileEnabled(editingEnabled: Boolean, currentlyEditing: Boolean): Boolean =
        editingEnabled && currentlyEditing
}
