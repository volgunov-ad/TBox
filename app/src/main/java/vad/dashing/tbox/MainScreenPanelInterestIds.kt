package vad.dashing.tbox

/**
 * Interest / media source ids for main-screen panels.
 * Window-mode overlay must not share ids with fullscreen [MainActivity] panels so Activity
 * dispose does not clear overlay subscriptions. Floating screens add their own id for the same reason.
 */
internal object MainScreenPanelInterestIds {

    fun mbCanInterestSourceId(panelId: String, windowMode: Boolean, floatingScreenId: String? = null): String =
        if (floatingScreenId != null) {
            "$floatingScreenId:$panelId"
        } else if (windowMode) {
            "main-screen-window-$panelId"
        } else {
            "main-screen-$panelId"
        }

    fun mediaSourceId(panelId: String, windowMode: Boolean, floatingScreenId: String? = null): String =
        if (floatingScreenId != null) {
            "$floatingScreenId-dashboard:$panelId"
        } else if (windowMode) {
            "main-screen-window-dashboard-$panelId"
        } else {
            "main-screen-dashboard-$panelId"
        }
}
