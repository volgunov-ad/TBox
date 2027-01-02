package vad.dashing.tbox

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/** Corner buttons a screen may draw. */
enum class ScreenButton { SETTINGS, ADD, WALLPAPER_ARROWS, CLOSE, RESTORE }

object ScreenButtons {
    val MAIN: Set<ScreenButton> = setOf(ScreenButton.SETTINGS, ScreenButton.ADD, ScreenButton.WALLPAPER_ARROWS)
    val WINDOW_MODE: Set<ScreenButton> = setOf(
        ScreenButton.SETTINGS,
        ScreenButton.WALLPAPER_ARROWS,
        ScreenButton.CLOSE,
        ScreenButton.RESTORE,
    )
    val FLOATING: Set<ScreenButton> = setOf(ScreenButton.ADD, ScreenButton.WALLPAPER_ARROWS, ScreenButton.CLOSE)

    fun of(source: ScreenSource, windowMode: Boolean): Set<ScreenButton> = when {
        source.floatingScreenId != null -> FLOATING
        windowMode -> WINDOW_MODE
        else -> MAIN
    }
}

/**
 * Settings and panels of one screen with pages: the main screen ([SettingsViewModel]) or one
 * floating screen (one instance per screen id). Member names follow the main-screen API.
 */
interface ScreenSource {
    /** Null for the main screen. */
    val floatingScreenId: String? get() = null

    val activeMainScreenPanelId: StateFlow<String>
    val activeThemeUri: StateFlow<String>
    val isMainScreenOpenOnBootEnabled: StateFlow<Boolean>
    val isMainScreenPanelClickAction: StateFlow<Boolean>
    val isMainScreenPanelEnabled: StateFlow<Boolean>
    val isMainScreenPanelShowTboxDisconnectIndicator: StateFlow<Boolean>
    val isMainScreenWallpaperCrop: StateFlow<Boolean>
    val mainScreenAddButtonPosition: StateFlow<MainScreenAddButtonPosition>
    val mainScreenCanvasBackgroundDark: StateFlow<Int>
    val mainScreenCanvasBackgroundLight: StateFlow<Int>
    val mainScreenCornerButtonBackgroundDark: StateFlow<Int>
    val mainScreenCornerButtonBackgroundLight: StateFlow<Int>
    val mainScreenCornerButtonIconDark: StateFlow<Int>
    val mainScreenCornerButtonIconLight: StateFlow<Int>
    val mainScreenCornerButtonSizeDp: StateFlow<Int>
    val mainScreenCurrentPage: StateFlow<Int>
    val mainScreenDashboards: StateFlow<List<MainScreenPanelConfig>>
    val mainScreenOpenOnBootDelaySeconds: StateFlow<Int>
    val mainScreenPageCount: StateFlow<Int>
    val mainScreenPageNextButtonPosition: StateFlow<MainScreenPageNextButtonPosition>
    val mainScreenPagePrevButtonPosition: StateFlow<MainScreenPagePrevButtonPosition>
    val mainScreenPanelCols: StateFlow<Int>
    val mainScreenPanelDeleteInProgressId: StateFlow<String?>
    val mainScreenPanelGridSpacingDp: StateFlow<Int>
    val mainScreenPanelPageNumber: StateFlow<Int>
    val mainScreenPanelRows: StateFlow<Int>
    val mainScreenPanelsLayoutSnapDp: StateFlow<Int>
    val mainScreenPanelsLayoutSnapEnabled: StateFlow<Boolean>
    val mainScreenPanelsLiveEditEnabled: StateFlow<Boolean>
    val mainScreenShowLayoutGrid: StateFlow<Boolean>
    val mainScreenWallpaperDarkFolderUri: StateFlow<String>
    val mainScreenWallpaperEpoch: StateFlow<Long>
    val mainScreenWallpaperLightFolderUri: StateFlow<String>
    val mainScreenWallpaperSelectionsByPage: StateFlow<MainScreenWallpaperSelectionsByPage>
    val mainScreenWindowModeCurrentPage: StateFlow<Int?>
    val mainScreenWindowModeExitButtonPosition: StateFlow<MainScreenWindowModeExitButtonPosition>
    val panelCollapseStates: StateFlow<Map<String, Boolean>>
    val themeActivationInProgress: StateFlow<Boolean>
    val mainScreenPanelRelXPercent: StateFlow<Int>
    val mainScreenPanelRelYPercent: StateFlow<Int>
    val mainScreenPanelRelWidthPercent: StateFlow<Int>
    val mainScreenPanelRelHeightPercent: StateFlow<Int>

    fun addMainScreenDashboard(defaultName: String, pageNumber: Int? = null)
    fun applyMainScreenWallpaperFilesystemFolderPath(rawPath: String, forLightTheme: Boolean)
    fun applyMainScreenWallpaperFromPickedImage(context: Context, pickedUri: Uri, forLightTheme: Boolean)
    fun deleteMainScreenDashboard(panelId: String)
    fun deleteMainScreenPanelFromSettings(panelId: String)
    fun flushMainScreenCurrentPage(windowMode: Boolean = false)
    fun flushMainScreenWallpaperSelection()
    fun saveMainScreenAddButton(position: MainScreenAddButtonPosition)
    fun saveMainScreenCanvasBackgroundDark(color: Int)
    fun saveMainScreenCanvasBackgroundLight(color: Int)
    fun saveMainScreenCornerButtonBackgroundDark(color: Int)
    fun saveMainScreenCornerButtonBackgroundLight(color: Int)
    fun saveMainScreenCornerButtonIconDark(color: Int)
    fun saveMainScreenCornerButtonIconLight(color: Int)
    fun saveMainScreenCornerButtonSizeDp(sizeDp: Int)
    fun saveMainScreenDashboards(configs: List<MainScreenPanelConfig>)
    fun saveMainScreenDashboardWidgets(panelId: String, config: List<FloatingDashboardWidgetConfig>, wholePanelFromWidgetDialog: MainScreenWholePanelFieldsForWidgetDialogSave? = null)
    fun saveMainScreenOpenOnBoot(enabled: Boolean)
    fun saveMainScreenOpenOnBootDelaySeconds(delaySeconds: Int)
    fun saveMainScreenPageCount(pageCount: Int)
    fun saveMainScreenPageNextButton(position: MainScreenPageNextButtonPosition)
    fun saveMainScreenPagePrevButton(position: MainScreenPagePrevButtonPosition)
    fun saveMainScreenPanelBackgroundStyle(backgroundColorLight: Int?, backgroundColorDark: Int?, backgroundImageRelPathLight: String?, backgroundImageRelPathDark: String?, panelShape: Int, panelId: String? = null)
    fun saveMainScreenPanelClickAction(enabled: Boolean, panelId: String? = null)
    fun saveMainScreenPanelCols(cols: Int, panelId: String? = null)
    fun saveMainScreenPanelGridSpacingDp(spacingDp: Int, panelId: String? = null)
    fun saveMainScreenPanelLayout(panelId: String, relX: Float, relY: Float, relWidth: Float, relHeight: Float)
    fun saveMainScreenPanelName(panelId: String, name: String)
    fun saveMainScreenPanelPageNumber(pageNumber: Int, panelId: String? = null)
    fun saveMainScreenPanelRows(rows: Int, panelId: String? = null)
    fun saveMainScreenPanelSetting(enabled: Boolean)
    fun saveMainScreenPanelShowTboxDisconnectIndicator(enabled: Boolean, panelId: String? = null)
    fun saveMainScreenPanelsLayoutSnapDp(snapDp: Int)
    fun saveMainScreenPanelsLayoutSnapEnabled(enabled: Boolean)
    fun saveMainScreenPanelsLiveEditEnabled(enabled: Boolean)
    fun saveMainScreenShowLayoutGrid(enabled: Boolean)
    fun saveMainScreenWallpaperCrop(crop: Boolean)
    fun saveMainScreenWallpaperDarkFolderUri(uriString: String?)
    fun saveMainScreenWallpaperLightFolderUri(uriString: String?)
    fun saveMainScreenWindowModeExitButton(position: MainScreenWindowModeExitButtonPosition)
    fun saveSelectedMainScreenPanelId(panelId: String)
    fun scheduleSaveMainScreenCurrentPage(page: Int, windowMode: Boolean = false)
    fun scheduleSaveMainScreenWallpaperSelection(forLightTheme: Boolean, fileName: String, page: Int)
    fun setPanelCollapsed(panelId: String, collapsed: Boolean)
    fun saveSelectedMainScreenPanelRelLayoutPercent(xPercent: Int, yPercent: Int, widthPercent: Int, heightPercent: Int)
    fun mainScreenPanelConfig(panelId: String): StateFlow<MainScreenPanelConfig>
}
