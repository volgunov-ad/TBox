package vad.dashing.tbox

import vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Boolean
import android.content.Context
import android.widget.Toast
import vad.dashing.tbox.fuel.FuelTypes
import vad.dashing.tbox.mbcan.SlaSpeedLimitDomain
import vad.dashing.tbox.newyear.NewYearGreetingPolicy
import vad.dashing.tbox.newyear.NewYearGreetingState
import vad.dashing.tbox.trip.ActiveTripCustomWidgetLayout
import vad.dashing.tbox.usbgnss.UsbGnssRepository
import vad.dashing.tbox.wifimodem.ModemSource

/**
 * Whole-panel fields from the tile dialog, applied in the same persistence write as [widgetsConfig]
 * to avoid lost updates when multiple coroutines read stale [mainScreenDashboards] snapshots.
 */
data class MainScreenWholePanelFieldsForWidgetDialogSave(
    val name: String,
    val rows: Int,
    val cols: Int,
    val showTboxDisconnectIndicator: Boolean,
    val clickAction: Boolean,
    val pageNumber: Int,
    val gridSpacingDp: Int,
    val collapseEdge: String,
    val collapseStripThicknessDp: Int,
    val collapseTouchZoneThicknessDp: Int,
    val collapseStripLengthPercentCollapsed: Int = DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
    val collapseStripLengthPercentExpanded: Int = DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
    val collapseStripPositionPercentCollapsed: Int = DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
    val collapseStripPositionPercentExpanded: Int = DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
    val collapseTouchZoneMatchStrip: Boolean = DEFAULT_PANEL_COLLAPSE_TOUCH_ZONE_MATCH_STRIP,
    val collapseStripColorLight: Int,
    val collapseStripColorDark: Int,
    val collapseStripExpandedColorLight: Int,
    val collapseStripExpandedColorDark: Int,
    val collapseOnStripTap: Boolean,
    val collapseOnStripDoubleTap: Boolean,
    val collapseOnTileTap: Boolean,
    val collapseOnTileTapDelaySec: Int,
    val panelBackgroundColorLight: Int? = null,
    val panelBackgroundColorDark: Int? = null,
    val panelBackgroundImageRelPathLight: String? = null,
    val panelBackgroundImageRelPathDark: String? = null,
    val panelShape: Int = DEFAULT_PANEL_SHAPE,
    /** Panel frame in percent of the main screen; null keeps the stored layout. */
    val relXPercent: Int? = null,
    val relYPercent: Int? = null,
    val relWidthPercent: Int? = null,
    val relHeightPercent: Int? = null,
)

data class FloatingWholePanelFieldsForWidgetDialogSave(
    val name: String,
    val rows: Int,
    val cols: Int,
    val showTboxDisconnectIndicator: Boolean,
    val clickAction: Boolean,
    val gridSpacingDp: Int,
    val collapseEdge: String,
    val collapseStripThicknessDp: Int,
    val collapseTouchZoneThicknessDp: Int,
    val collapseStripLengthPercentCollapsed: Int = DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
    val collapseStripLengthPercentExpanded: Int = DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
    val collapseStripPositionPercentCollapsed: Int = DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
    val collapseStripPositionPercentExpanded: Int = DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
    val collapseTouchZoneMatchStrip: Boolean = DEFAULT_PANEL_COLLAPSE_TOUCH_ZONE_MATCH_STRIP,
    val collapseStripColorLight: Int,
    val collapseStripColorDark: Int,
    val collapseStripExpandedColorLight: Int,
    val collapseStripExpandedColorDark: Int,
    val collapseOnStripTap: Boolean,
    val collapseOnStripDoubleTap: Boolean,
    val collapseOnTileTap: Boolean,
    val collapseOnTileTapDelaySec: Int,
    val panelBackgroundColorLight: Int? = null,
    val panelBackgroundColorDark: Int? = null,
    val panelBackgroundImageRelPathLight: String? = null,
    val panelBackgroundImageRelPathDark: String? = null,
    val panelShape: Int = DEFAULT_PANEL_SHAPE,
    /** Panel frame in px; null keeps the stored geometry. */
    val width: Int? = null,
    val height: Int? = null,
    val startX: Int? = null,
    val startY: Int? = null,
)

/** Merges widget list and optional whole-panel draft; used by [SettingsViewModel] and unit tests. */
internal fun mergeMainScreenPanelForWidgetDialogSave(
    current: MainScreenPanelConfig,
    widgetsConfig: List<FloatingDashboardWidgetConfig>,
    wholePanelFromWidgetDialog: MainScreenWholePanelFieldsForWidgetDialogSave?,
): MainScreenPanelConfig {
    val base = current.copy(widgetsConfig = widgetsConfig)
    val w = wholePanelFromWidgetDialog ?: return base
    return base.copy(
        name = w.name,
        rows = w.rows.coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
        cols = w.cols.coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
        showTboxDisconnectIndicator = w.showTboxDisconnectIndicator,
        clickAction = w.clickAction,
        pageNumber = w.pageNumber.coerceAtLeast(1),
        gridSpacingDp = normalizePanelGridSpacingDp(w.gridSpacingDp),
        collapseEdge = PanelCollapseEdge.fromStorage(w.collapseEdge).storageValue,
        collapseStripThicknessDp = normalizePanelCollapseStripThicknessDp(w.collapseStripThicknessDp),
        collapseTouchZoneThicknessDp = normalizePanelCollapseTouchZoneThicknessDp(
            w.collapseTouchZoneThicknessDp,
            normalizePanelCollapseStripThicknessDp(w.collapseStripThicknessDp),
        ),
        collapseStripLengthPercentCollapsed = normalizePanelCollapseStripLengthPercent(
            w.collapseStripLengthPercentCollapsed,
        ),
        collapseStripLengthPercentExpanded = normalizePanelCollapseStripLengthPercent(
            w.collapseStripLengthPercentExpanded,
        ),
        collapseStripPositionPercentCollapsed = normalizePanelCollapseStripPositionPercent(
            w.collapseStripPositionPercentCollapsed,
            w.collapseStripLengthPercentCollapsed,
        ),
        collapseStripPositionPercentExpanded = normalizePanelCollapseStripPositionPercent(
            w.collapseStripPositionPercentExpanded,
            w.collapseStripLengthPercentExpanded,
        ),
        collapseTouchZoneMatchStrip = w.collapseTouchZoneMatchStrip,
        collapseStripColorLight = w.collapseStripColorLight,
        collapseStripColorDark = w.collapseStripColorDark,
        collapseStripExpandedColorLight = w.collapseStripExpandedColorLight,
        collapseStripExpandedColorDark = w.collapseStripExpandedColorDark,
        collapseOnStripTap = w.collapseOnStripTap,
        collapseOnStripDoubleTap = w.collapseOnStripDoubleTap,
        collapseOnTileTap = w.collapseOnTileTap,
        collapseOnTileTapDelaySec = normalizePanelCollapseOnTileTapDelaySec(
            w.collapseOnTileTapDelaySec,
        ),
        panelBackgroundColorLight = w.panelBackgroundColorLight,
        panelBackgroundColorDark = w.panelBackgroundColorDark,
        panelBackgroundImageRelPathLight = w.panelBackgroundImageRelPathLight
            ?.takeIf { PanelBackgroundImageStorage.isAllowedStoredRelPath(it) },
        panelBackgroundImageRelPathDark = w.panelBackgroundImageRelPathDark
            ?.takeIf { PanelBackgroundImageStorage.isAllowedStoredRelPath(it) },
        panelShape = normalizePanelShape(w.panelShape),
        relX = w.relXPercent?.let { it.coerceIn(0, 100) / 100f } ?: current.relX,
        relY = w.relYPercent?.let { it.coerceIn(0, 100) / 100f } ?: current.relY,
        relWidth = w.relWidthPercent
            ?.let { it.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) / 100f }
            ?: current.relWidth,
        relHeight = w.relHeightPercent
            ?.let { it.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) / 100f }
            ?: current.relHeight,
    )
}

internal fun mergeFloatingDashboardForWidgetDialogSave(
    current: FloatingDashboardConfig,
    widgetsConfig: List<FloatingDashboardWidgetConfig>,
    wholePanelFromWidgetDialog: FloatingWholePanelFieldsForWidgetDialogSave?,
): FloatingDashboardConfig {
    val base = current.copy(widgetsConfig = widgetsConfig)
    val w = wholePanelFromWidgetDialog ?: return base
    return base.copy(
        name = w.name,
        rows = w.rows.coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
        cols = w.cols.coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
        showTboxDisconnectIndicator = w.showTboxDisconnectIndicator,
        clickAction = w.clickAction,
        gridSpacingDp = normalizePanelGridSpacingDp(w.gridSpacingDp),
        collapseEdge = PanelCollapseEdge.fromStorage(w.collapseEdge).storageValue,
        collapseStripThicknessDp = normalizePanelCollapseStripThicknessDp(w.collapseStripThicknessDp),
        collapseTouchZoneThicknessDp = normalizePanelCollapseTouchZoneThicknessDp(
            w.collapseTouchZoneThicknessDp,
            normalizePanelCollapseStripThicknessDp(w.collapseStripThicknessDp),
        ),
        collapseStripLengthPercentCollapsed = normalizePanelCollapseStripLengthPercent(
            w.collapseStripLengthPercentCollapsed,
        ),
        collapseStripLengthPercentExpanded = normalizePanelCollapseStripLengthPercent(
            w.collapseStripLengthPercentExpanded,
        ),
        collapseStripPositionPercentCollapsed = normalizePanelCollapseStripPositionPercent(
            w.collapseStripPositionPercentCollapsed,
            w.collapseStripLengthPercentCollapsed,
        ),
        collapseStripPositionPercentExpanded = normalizePanelCollapseStripPositionPercent(
            w.collapseStripPositionPercentExpanded,
            w.collapseStripLengthPercentExpanded,
        ),
        collapseTouchZoneMatchStrip = w.collapseTouchZoneMatchStrip,
        collapseStripColorLight = w.collapseStripColorLight,
        collapseStripColorDark = w.collapseStripColorDark,
        collapseStripExpandedColorLight = w.collapseStripExpandedColorLight,
        collapseStripExpandedColorDark = w.collapseStripExpandedColorDark,
        collapseOnStripTap = w.collapseOnStripTap,
        collapseOnStripDoubleTap = w.collapseOnStripDoubleTap,
        collapseOnTileTap = w.collapseOnTileTap,
        collapseOnTileTapDelaySec = normalizePanelCollapseOnTileTapDelaySec(
            w.collapseOnTileTapDelaySec,
        ),
        panelBackgroundColorLight = w.panelBackgroundColorLight,
        panelBackgroundColorDark = w.panelBackgroundColorDark,
        panelBackgroundImageRelPathLight = w.panelBackgroundImageRelPathLight
            ?.takeIf { PanelBackgroundImageStorage.isAllowedStoredRelPath(it) },
        panelBackgroundImageRelPathDark = w.panelBackgroundImageRelPathDark
            ?.takeIf { PanelBackgroundImageStorage.isAllowedStoredRelPath(it) },
        panelShape = normalizePanelShape(w.panelShape),
        width = w.width?.coerceAtLeast(MIN_FLOATING_PANEL_SIZE_PX) ?: current.width,
        height = w.height?.coerceAtLeast(MIN_FLOATING_PANEL_SIZE_PX) ?: current.height,
        startX = w.startX?.coerceAtLeast(FLOATING_PANEL_BEYOND_SCREEN_MIN_ORIGIN_PX) ?: current.startX,
        startY = w.startY?.coerceAtLeast(FLOATING_PANEL_BEYOND_SCREEN_MIN_ORIGIN_PX) ?: current.startY,
    )
}

internal fun applyPendingWallpaperPatches(
    base: MainScreenWallpaperSelectionsByPage,
    patches: Map<Pair<Int, Boolean>, String>,
): MainScreenWallpaperSelectionsByPage {
    if (patches.isEmpty()) return base
    var current = base
    patches.forEach { (key, fileName) ->
        current = current.withFileName(key.first, key.second, fileName)
    }
    return current
}

class SettingsViewModel(
    private val settingsManager: SettingsManager,
    /** False for extra overlay windows: they must not take over the theme flush hook. */
    private val ownsThemeFlushHook: Boolean = true,
) : ViewModel(), ScreenSource {

    companion object {
        private const val DEFAULT_LOG_LEVEL = "INFO"
        private const val DEFAULT_FLOATING_DASHBOARD_ID = "floating-1"
        private const val DEFAULT_FLOATING_DASHBOARD_ROWS = 1
        private const val DEFAULT_FLOATING_DASHBOARD_COLS = 1
        private const val DEFAULT_FLOATING_DASHBOARD_WIDTH = 100
        private const val DEFAULT_FLOATING_DASHBOARD_HEIGHT = 100
        private const val DEFAULT_FLOATING_DASHBOARD_START_X = 50
        private const val DEFAULT_FLOATING_DASHBOARD_START_Y = 50
        private const val DEFAULT_FLOATING_DASHBOARD_ENABLED = false
        private const val DEFAULT_FLOATING_DASHBOARD_BACKGROUND = false
        private const val DEFAULT_FLOATING_DASHBOARD_CLICK_ACTION = true
        private const val DEFAULT_FLOATING_DASHBOARD_SHOW_TBOX_DISCONNECT_INDICATOR = true
        private val DEFAULT_FLOATING_DASHBOARD_WIDGETS = emptyList<FloatingDashboardWidgetConfig>()
        private const val DEFAULT_MAIN_SCREEN_PANEL_ID = "main-screen-1"
        private const val MAIN_SCREEN_WALLPAPER_SELECTION_SAVE_DEBOUNCE_MS = 500L
        private const val MAIN_SCREEN_CURRENT_PAGE_SAVE_DEBOUNCE_MS = 500L
        private const val DEFAULT_MAIN_SCREEN_PANEL_ROWS = 1
        private const val DEFAULT_MAIN_SCREEN_PANEL_COLS = 1
        private const val DEFAULT_MAIN_SCREEN_PANEL_REL_X = 0.05f
        private const val DEFAULT_MAIN_SCREEN_PANEL_REL_Y = 0.1f
        private const val DEFAULT_MAIN_SCREEN_PANEL_REL_WIDTH = 0.4f
        private const val DEFAULT_MAIN_SCREEN_PANEL_REL_HEIGHT = 0.3f
        private const val DEFAULT_MAIN_SCREEN_PANEL_ENABLED = true
        private const val DEFAULT_MAIN_SCREEN_PANEL_BACKGROUND = false
        private const val DEFAULT_MAIN_SCREEN_PANEL_CLICK_ACTION = false
        private const val DEFAULT_MAIN_SCREEN_PANEL_SHOW_TBOX_DISCONNECT = false
        private val DEFAULT_MAIN_SCREEN_PANEL_WIDGETS = emptyList<FloatingDashboardWidgetConfig>()
    }

    val floatingScreens by lazy { FloatingScreensStore(settingsManager, viewModelScope) }

    private fun createDefaultMainScreenPanel(id: String, name: String, pageNumber: Int): MainScreenPanelConfig {
        return MainScreenPanelConfig(
            id = id,
            name = name,
            enabled = DEFAULT_MAIN_SCREEN_PANEL_ENABLED,
            widgetsConfig = DEFAULT_MAIN_SCREEN_PANEL_WIDGETS,
            rows = DEFAULT_MAIN_SCREEN_PANEL_ROWS,
            cols = DEFAULT_MAIN_SCREEN_PANEL_COLS,
            relX = DEFAULT_MAIN_SCREEN_PANEL_REL_X,
            relY = DEFAULT_MAIN_SCREEN_PANEL_REL_Y,
            relWidth = DEFAULT_MAIN_SCREEN_PANEL_REL_WIDTH,
            relHeight = DEFAULT_MAIN_SCREEN_PANEL_REL_HEIGHT,
            background = DEFAULT_MAIN_SCREEN_PANEL_BACKGROUND,
            clickAction = DEFAULT_MAIN_SCREEN_PANEL_CLICK_ACTION,
            showTboxDisconnectIndicator = DEFAULT_MAIN_SCREEN_PANEL_SHOW_TBOX_DISCONNECT,
            pageNumber = pageNumber.coerceAtLeast(1),
        )
    }

    private fun fallbackMainScreenPanel(id: String): MainScreenPanelConfig {
        return createDefaultMainScreenPanel(id, id, SettingsManager.DEFAULT_MAIN_SCREEN_PANEL_PAGE_NUMBER)
    }

    private val floatingDashboardConfigStates =
        mutableMapOf<String, StateFlow<FloatingDashboardConfig>>()
    private val mainScreenPanelConfigStates =
        mutableMapOf<String, StateFlow<MainScreenPanelConfig>>()
    private val selectedMainScreenPanelIdState = MutableStateFlow(DEFAULT_MAIN_SCREEN_PANEL_ID)
    private val _mainScreenPanelDeleteInProgressId = MutableStateFlow<String?>(null)
    override val mainScreenPanelDeleteInProgressId: StateFlow<String?> =
        _mainScreenPanelDeleteInProgressId.asStateFlow()
    private var latestDashboardWidgetsConfig: List<FloatingDashboardWidgetConfig> = emptyList()

    private val _showPermissionsDialog = MutableStateFlow(false)
    val showPermissionsDialog: StateFlow<Boolean> = _showPermissionsDialog.asStateFlow()

    private val _showVehicleFeatureSetupDialog = MutableStateFlow(false)
    val showVehicleFeatureSetupDialog: StateFlow<Boolean> =
        _showVehicleFeatureSetupDialog.asStateFlow()

    val isAutoModemRestartEnabled = settingsManager.autoModemRestartFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoTboxRebootEnabled = settingsManager.autoTboxRebootFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isWidgetShowIndicatorEnabled = settingsManager.widgetShowIndicatorFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isWidgetShowLocIndicatorEnabled = settingsManager.widgetShowLocIndicatorFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isMockLocationEnabled = settingsManager.mockLocationFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val mockPowerState = settingsManager.mockPowerStateFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.MockPowerState.OFF,
        )

    val mockLocationPeriodMs = settingsManager.mockLocationPeriodMsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 1000L
        )

    val mockRetentionAccuracyCeilingM = settingsManager.mockRetentionAccuracyCeilingMFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.MockRetentionAccuracy.DEFAULT_CEILING_M,
        )

    val mockCanSpeedMode = settingsManager.mockCanSpeedModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.MockCanSpeedMode.NONE,
        )

    val mockHeadingSource = settingsManager.mockHeadingSourceFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.MockHeadingSource.GYRO,
        )

    val mockJunkFixFilter = settingsManager.mockJunkFixFilterFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    val constantAutoCalibEnabled = settingsManager.constantAutoCalibEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val onlineYawCalibEnabled = settingsManager.onlineYawCalibEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val idleYawBiasCalibEnabled = settingsManager.idleYawBiasCalibEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val mockConsiderReverse = settingsManager.mockConsiderReverseFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    val mockRoadMatchEnabled = settingsManager.mockRoadMatchEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val mockRoadMatchMode = settingsManager.mockRoadMatchModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.roadmatch.RoadMatchMode.ORDINARY,
        )

    val mockRoadMatchTuning = settingsManager.mockRoadMatchTuningFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.location.roadmatch.RoadMatchTuning.DEFAULT,
        )

    val mapkitApiKey = settingsManager.mapkitApiKeyFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "",
        )

    val geoCalibNeeds = settingsManager.geoCalibNeedsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val geoCalibLastAtMs = settingsManager.geoCalibLastAtMsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L,
        )

    val isAutoSuspendTboxAppEnabled = settingsManager.autoSuspendTboxAppFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoStopTboxAppEnabled = settingsManager.autoStopTboxAppFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoSuspendTboxMdcEnabled = settingsManager.autoSuspendTboxMdcFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoStopTboxMdcEnabled = settingsManager.autoStopTboxMdcFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoSuspendTboxSwdEnabled = settingsManager.autoSuspendTboxSwdFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoSuspendTboxLocEnabled = settingsManager.autoSuspendTboxLocFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isAutoPreventTboxRestartEnabled = settingsManager.autoPreventTboxRestartFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isGetVoltagesEnabled = settingsManager.getVoltagesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isGetCanFrameEnabled = settingsManager.getCanFrameFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val noTboxConnect = settingsManager.noTboxConnectFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isGetCycleSignalEnabled = settingsManager.getCycleSignalFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val locationSource = settingsManager.locationSourceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), vad.dashing.tbox.esp.LocationSource.TBOX)

    val modemSource = settingsManager.modemSourceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), vad.dashing.tbox.wifimodem.ModemSource.TBOX)

    val wifiModemModel = settingsManager.wifiModemModelFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), vad.dashing.tbox.wifimodem.WifiModemModel.ZTE_MF79U)

    val wifiModemHost = settingsManager.wifiModemHostFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), vad.dashing.tbox.wifimodem.WifiModemModel.ZTE_MF79U.defaultHost)

    val wifiModemPassword = settingsManager.wifiModemPasswordFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val wifiModemPollIntervalSec = settingsManager.wifiModemPollIntervalSecFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 5)

    val huInternetProbeUrl = settingsManager.huInternetProbeUrlFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            vad.dashing.tbox.internet.HuInternetProbe.DEFAULT_URL,
        )

    val huInternetProbeIntervalSec = settingsManager.huInternetProbeIntervalSecFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            vad.dashing.tbox.internet.HuInternetProbe.DEFAULT_INTERVAL_SEC,
        )

    val huInternetProbeEnabled = settingsManager.huInternetProbeEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)


    val espCompanionEnabled = settingsManager.espCompanionEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val espSoftApRouterEnabled = settingsManager.espSoftApRouterEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val espSoftApSsid = settingsManager.espSoftApSsidFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val espSoftApPsk = settingsManager.espSoftApPskFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val espBleDeviceNames = settingsManager.espBleDeviceNamesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val adbLastHost = settingsManager.adbLastHostFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "127.0.0.1")

    val adbLastPort = settingsManager.adbLastPortFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 5555)

    val adbMode = settingsManager.adbModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "tcp")

    val huVirtualDisplaysJson = settingsManager.huVirtualDisplaysJsonFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _huVirtualDisplaysRefreshing = MutableStateFlow(false)
    val huVirtualDisplaysRefreshing: StateFlow<Boolean> = _huVirtualDisplaysRefreshing.asStateFlow()

    val elm327Enabled = settingsManager.elm327EnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val elm327DeviceAddress = settingsManager.elm327DeviceAddressFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val elm327PairingPin = settingsManager.elm327PairingPinFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val elm327SupportedPids = settingsManager.elm327SupportedPidsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val elm327DiscoveryAtMs = settingsManager.elm327DiscoveryAtMsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val usbGnssDeviceId = settingsManager.usbGnssDeviceIdFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val usbGnssBaud = settingsManager.usbGnssBaudFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            vad.dashing.tbox.usbgnss.UsbGnssDeviceIds.DEFAULT_BAUD,
        )

    val usbGnssRequestVtg = settingsManager.usbGnssRequestVtgFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val usbGnssRequestZda = settingsManager.usbGnssRequestZdaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val usbGnssRequestGst = settingsManager.usbGnssRequestGstFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val espUm980RequestVtg = settingsManager.espUm980RequestVtgFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val espUm980RequestZda = settingsManager.espUm980RequestZdaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val espUm980RequestGst = settingsManager.espUm980RequestGstFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val usbGnssModuleByDevice = settingsManager.usbGnssModuleByDeviceFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyMap(),
        )

    val isGetLocDataEnabled = settingsManager.getLocDataFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val isExpertModeEnabled = settingsManager.expertModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val externalApiEnabled = settingsManager.externalApiEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val externalApiPort = settingsManager.externalApiPortFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.externalapi.ExternalApiConstants.DEFAULT_PORT,
        )

    val externalApiDangerousEnabled = settingsManager.externalApiDangerousEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val externalApiWebPanelEnabled = settingsManager.externalApiWebPanelEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val phoneDirectEnabled = settingsManager.phoneDirectEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val isLeftMenuVisible = settingsManager.leftMenuVisibleFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val leftMenuWidthDp = settingsManager.leftMenuWidthDpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_LEFT_MENU_WIDTH_DP,
        )

    val floatingDashboards = settingsManager.floatingDashboardsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    override val panelCollapseStates = settingsManager.panelCollapseStatesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap(),
        )

    override fun setPanelCollapsed(panelId: String, collapsed: Boolean) {
        viewModelScope.launch {
            settingsManager.setPanelCollapsed(panelId, collapsed)
        }
    }

    val usageStatsHideFloatingWatchPackages = settingsManager.usageStatsHideFloatingWatchPackagesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val appListHiddenPackages = settingsManager.appListHiddenPackagesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet(),
        )

    val usageStatsHideFloatingPanelIds = settingsManager.usageStatsHideFloatingPanelIdsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val usageStatsForceShowFloatingWatchPackages = settingsManager.usageStatsForceShowFloatingWatchPackagesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val usageStatsForceShowFloatingPanelIds = settingsManager.usageStatsForceShowFloatingPanelIdsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    private val selectedFloatingDashboardIdState = MutableStateFlow(DEFAULT_FLOATING_DASHBOARD_ID)

    private val _floatingPanelDeleteInProgressId = MutableStateFlow<String?>(null)
    val floatingPanelDeleteInProgressId: StateFlow<String?> =
        _floatingPanelDeleteInProgressId.asStateFlow()

    val activeFloatingDashboardId = combine(floatingDashboards, selectedFloatingDashboardIdState) {
            configs, selected ->
        configs.firstOrNull { it.id == selected }?.id
            ?: configs.firstOrNull()?.id
            ?: DEFAULT_FLOATING_DASHBOARD_ID
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DEFAULT_FLOATING_DASHBOARD_ID
    )

    private val activeFloatingDashboardConfig = combine(
        floatingDashboards,
        activeFloatingDashboardId
    ) { configs, id ->
        configs.firstOrNull { it.id == id } ?: fallbackFloatingDashboard(id)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = fallbackFloatingDashboard(DEFAULT_FLOATING_DASHBOARD_ID)
    )

    val isFloatingDashboardEnabled = activeFloatingDashboardConfig
        .map { it.enabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_ENABLED
        )

    val floatingDashboardWidgetsConfig = activeFloatingDashboardConfig
        .map { it.widgetsConfig }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_WIDGETS
        )

    val floatingDashboardRows = activeFloatingDashboardConfig
        .map { it.rows }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_ROWS
        )

    val floatingDashboardCols = activeFloatingDashboardConfig
        .map { it.cols }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_COLS
        )

    val floatingDashboardGridSpacingDp = activeFloatingDashboardConfig
        .map { normalizePanelGridSpacingDp(it.gridSpacingDp) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_PANEL_GRID_SPACING_DP
        )

    val floatingPanelsLayoutSnapDp = settingsManager.floatingPanelsLayoutSnapDpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_PANEL_LAYOUT_SNAP_DP
        )

    val floatingPanelsAboveSystemBars = settingsManager.floatingPanelsAboveSystemBarsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val floatingPanelsAllowBeyondScreen = settingsManager.floatingPanelsAllowBeyondScreenFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val floatingPanelsLiveEditEnabled = settingsManager.floatingPanelsLiveEditEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val floatingPanelsShowOnServiceStartDelaySeconds =
        settingsManager.floatingPanelsShowOnServiceStartDelaySecondsFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = SettingsManager.DEFAULT_FLOATING_PANELS_SHOW_ON_SERVICE_START_DELAY_SECONDS,
            )

    val floatingDashboardHeight = activeFloatingDashboardConfig
        .map { it.height }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_HEIGHT
        )

    val floatingDashboardWidth = activeFloatingDashboardConfig
        .map { it.width }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_WIDTH
        )

    val floatingDashboardStartX = activeFloatingDashboardConfig
        .map { it.startX }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_START_X
        )

    val floatingDashboardStartY = activeFloatingDashboardConfig
        .map { it.startY }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_START_Y
        )

    val isFloatingDashboardClickAction = activeFloatingDashboardConfig
        .map { it.clickAction }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_CLICK_ACTION
        )

    val isFloatingDashboardShowTboxDisconnectIndicator = activeFloatingDashboardConfig
        .map { it.showTboxDisconnectIndicator }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_FLOATING_DASHBOARD_SHOW_TBOX_DISCONNECT_INDICATOR
        )

    val logLevel = settingsManager.logLevelFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_LOG_LEVEL
        )

    val crtVersion = settingsManager.getStringFlow("crt_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val appVersion = settingsManager.getStringFlow("app_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val mdcVersion = settingsManager.getStringFlow("mdc_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val swdVersion = settingsManager.getStringFlow("swd_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val udaVersion = settingsManager.getStringFlow("uda_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val locVersion = settingsManager.getStringFlow("loc_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val swVersion = settingsManager.getStringFlow("sw_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val hwVersion = settingsManager.getStringFlow("hw_version", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val vinCode = settingsManager.getStringFlow("vin_code", "")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val selectedTab = settingsManager.selectedTabFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsManager.MAIN_SCREEN_TAB_KEY
        )

    val lastMenuSections = settingsManager.lastMenuSectionsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap(),
        )

    /**
     * `null` until the first DataStore emission. Do not treat [LeftMenuLayout.default] as
     * loaded — that default has logs off and would race a persisted `selected_tab=logs`.
     */
    val leftMenuLayout: StateFlow<LeftMenuLayout?> = settingsManager.leftMenuLayoutJsonFlow
        .map { LeftMenuLayout.parse(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    val mainScreenSettingsButtonPosition = settingsManager.mainScreenSettingsButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenSettingsButtonPosition.Default
        )

    override val mainScreenAddButtonPosition = settingsManager.mainScreenAddButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenAddButtonPosition.Default
        )

    val mainScreenWindowModeGeometry = settingsManager.mainScreenWindowModeGeometryFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    override val mainScreenWindowModeExitButtonPosition = settingsManager.mainScreenWindowModeExitButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenWindowModeExitButtonPosition.Default,
        )

    val mainScreenWindowModeRestoreButtonPosition =
        settingsManager.mainScreenWindowModeRestoreButtonFlow
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = MainScreenWindowModeExitButtonPosition.RestoreFullscreenDefault,
            )

    val mainScreenWindowModeAutoGeometry = settingsManager.mainScreenWindowModeAutoGeometryFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    override val mainScreenPageCount = settingsManager.mainScreenPageCountFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsManager.DEFAULT_MAIN_SCREEN_PAGE_COUNT,
        )

    private val liveMainScreenCurrentPage = MutableStateFlow(SettingsManager.DEFAULT_MAIN_SCREEN_CURRENT_PAGE)

    override val mainScreenCurrentPage: StateFlow<Int> = liveMainScreenCurrentPage.asStateFlow()

    private val liveMainScreenWindowModeCurrentPage = MutableStateFlow<Int?>(null)

    override val mainScreenWindowModeCurrentPage: StateFlow<Int?> =
        liveMainScreenWindowModeCurrentPage.asStateFlow()

    override val mainScreenPagePrevButtonPosition = settingsManager.mainScreenPagePrevButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenPagePrevButtonPosition.Default,
        )

    override val mainScreenPageNextButtonPosition = settingsManager.mainScreenPageNextButtonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenPageNextButtonPosition.Default,
        )

    override val activeThemeUri = settingsManager.activeThemeUriFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = "")

    val activeThemeFingerprint = settingsManager.activeThemeFingerprintFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = "")

    val activeThemeSections = settingsManager.activeThemeSectionsFlow
    val activeThemeApplyTargets = settingsManager.activeThemeApplyTargetsFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = emptySet())

    override val themeActivationInProgress = settingsManager.themeActivationInProgressFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = false)

    val driveModeThemePaths = settingsManager.driveModeThemePathsFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = emptyMap())

    private var saveCurrentPageJob: Job? = null
    private var saveWindowModeCurrentPageJob: Job? = null
    private var pendingCurrentPage: Int? = null
    private var pendingWindowModeCurrentPage: Int? = null
    private val currentPageFlushMutex = Mutex()

    private var saveWallpaperSelectionJob: Job? = null
    private val wallpaperFlushMutex = Mutex()
    private val pendingWallpaperPatches = mutableMapOf<Pair<Int, Boolean>, String>()
    private val pendingWallpaperPatchesFlow = MutableStateFlow<Map<Pair<Int, Boolean>, String>>(emptyMap())

    private val preThemeActivationFlushHook: suspend () -> Unit = {
        val outgoingCacheKey = settingsManager.activeThemeUriFlow.first().trim()
        saveWallpaperSelectionJob?.cancel()
        saveWallpaperSelectionJob = null
        saveCurrentPageJob?.cancel()
        saveCurrentPageJob = null
        saveWindowModeCurrentPageJob?.cancel()
        saveWindowModeCurrentPageJob = null
        flushMainScreenWallpaperSelectionInternal()
        flushMainScreenCurrentPageInternal()
        flushMainScreenCurrentPageInternal(windowMode = true)
        if (ThemeCacheKeys.isLikelyCacheKey(outgoingCacheKey)) {
            settingsManager.snapshotMainScreenRuntimeToThemeCache(outgoingCacheKey)
            settingsManager.snapshotLiveLayoutToThemeCache(outgoingCacheKey)
        }
    }

    override val mainScreenWallpaperSelectionsByPage: StateFlow<MainScreenWallpaperSelectionsByPage> =
        combine(
            settingsManager.mainScreenWallpaperSelectionByPageFlow,
            pendingWallpaperPatchesFlow,
        ) { stored, patches ->
            applyPendingWallpaperPatches(stored, patches)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainScreenWallpaperSelectionsByPage.empty(),
        )

    fun markMainScreenUiReadyForThemeActivation() {
        settingsManager.preThemeActivationFlush = preThemeActivationFlushHook
        ThemeActivationCoordinator.markMainScreenUiReady()
    }

    override val mainScreenCornerButtonSizeDp = settingsManager.mainScreenCornerButtonSizeDpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 50
        )

    override val mainScreenCanvasBackgroundLight = settingsManager.mainScreenCanvasBackgroundLightFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LIGHT_THEME_BACKGROUND_COLOR_PRESET_2_INT
        )

    override val mainScreenCanvasBackgroundDark = settingsManager.mainScreenCanvasBackgroundDarkFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DARK_THEME_BACKGROUND_COLOR_PRESET_2_INT
        )

    override val mainScreenCornerButtonBackgroundLight = settingsManager.mainScreenCornerButtonBackgroundLightFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_WIDGET_BACKGROUND_COLOR_LIGHT_MAIN
        )

    override val mainScreenCornerButtonBackgroundDark = settingsManager.mainScreenCornerButtonBackgroundDarkFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_WIDGET_BACKGROUND_COLOR_DARK_MAIN
        )

    override val mainScreenCornerButtonIconLight = settingsManager.mainScreenCornerButtonIconLightFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_WIDGET_TEXT_COLOR_LIGHT
        )

    override val mainScreenCornerButtonIconDark = settingsManager.mainScreenCornerButtonIconDarkFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_WIDGET_TEXT_COLOR_DARK
        )

    val widgetColorPresetSlots = settingsManager.widgetColorPresetSlotsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsManager.DEFAULT_WIDGET_COLOR_PRESET_SLOTS
        )

    private val widgetColorPresetSlotSaveJobs =
        arrayOfNulls<Job>(SettingsManager.WIDGET_COLOR_PRESET_SLOT_COUNT)

    /** Debounced write so dragging color sliders does not flood DataStore. */
    fun saveWidgetColorPresetSlot(slotIndex: Int, color: Int) {
        require(slotIndex in 0 until SettingsManager.WIDGET_COLOR_PRESET_SLOT_COUNT)
        widgetColorPresetSlotSaveJobs[slotIndex]?.cancel()
        widgetColorPresetSlotSaveJobs[slotIndex] = viewModelScope.launch {
            delay(220)
            settingsManager.saveWidgetColorPresetSlot(slotIndex, color)
        }
    }

    override val isMainScreenOpenOnBootEnabled = settingsManager.mainScreenOpenOnBootFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    override val mainScreenOpenOnBootDelaySeconds = settingsManager.mainScreenOpenOnBootDelaySecondsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsManager.DEFAULT_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS
        )

    override val mainScreenWallpaperLightFolderUri = settingsManager.mainScreenWallpaperLightFolderUriFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    override val mainScreenWallpaperDarkFolderUri = settingsManager.mainScreenWallpaperDarkFolderUriFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    override val isMainScreenWallpaperCrop = settingsManager.mainScreenWallpaperCropFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    override val mainScreenWallpaperEpoch = settingsManager.mainScreenWallpaperRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L,
        )

    override val mainScreenDashboards = settingsManager.mainScreenDashboardsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList<MainScreenPanelConfig>()
        )

    override val activeMainScreenPanelId = combine(mainScreenDashboards, selectedMainScreenPanelIdState) {
            configs, selected ->
        configs.firstOrNull { it.id == selected }?.id
            ?: configs.firstOrNull()?.id
            ?: DEFAULT_MAIN_SCREEN_PANEL_ID
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DEFAULT_MAIN_SCREEN_PANEL_ID
    )

    private val activeMainScreenPanelConfig = combine(
        mainScreenDashboards,
        activeMainScreenPanelId
    ) { configs, id ->
        configs.firstOrNull { it.id == id } ?: fallbackMainScreenPanel(id)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = fallbackMainScreenPanel(DEFAULT_MAIN_SCREEN_PANEL_ID)
    )

    override val isMainScreenPanelEnabled = activeMainScreenPanelConfig
        .map { it.enabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_SCREEN_PANEL_ENABLED
        )

    override val isMainScreenPanelClickAction = activeMainScreenPanelConfig
        .map { it.clickAction }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_SCREEN_PANEL_CLICK_ACTION
        )

    override val isMainScreenPanelShowTboxDisconnectIndicator = activeMainScreenPanelConfig
        .map { it.showTboxDisconnectIndicator }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_SCREEN_PANEL_SHOW_TBOX_DISCONNECT
        )

    override val mainScreenPanelRows = activeMainScreenPanelConfig
        .map { it.rows }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_SCREEN_PANEL_ROWS
        )

    override val mainScreenPanelCols = activeMainScreenPanelConfig
        .map { it.cols }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_SCREEN_PANEL_COLS
        )

    override val mainScreenPanelGridSpacingDp = activeMainScreenPanelConfig
        .map { normalizePanelGridSpacingDp(it.gridSpacingDp) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_PANEL_GRID_SPACING_DP
        )

    override val mainScreenPanelsLayoutSnapDp = settingsManager.mainScreenPanelsLayoutSnapDpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_PANEL_LAYOUT_SNAP_DP
        )

    override val mainScreenPanelsLayoutSnapEnabled = settingsManager.mainScreenPanelsLayoutSnapEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    override val mainScreenShowLayoutGrid = settingsManager.mainScreenShowLayoutGridFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    override val mainScreenPanelsLiveEditEnabled = settingsManager.mainScreenPanelsLiveEditEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    override val mainScreenPanelPageNumber = activeMainScreenPanelConfig
        .map { it.pageNumber }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsManager.DEFAULT_MAIN_SCREEN_PANEL_PAGE_NUMBER,
        )

    override val mainScreenPanelRelXPercent = activeMainScreenPanelConfig
        .map { (it.relX * 100f).toInt().coerceIn(0, 100) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = (DEFAULT_MAIN_SCREEN_PANEL_REL_X * 100f).toInt()
        )

    override val mainScreenPanelRelYPercent = activeMainScreenPanelConfig
        .map { (it.relY * 100f).toInt().coerceIn(0, 100) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = (DEFAULT_MAIN_SCREEN_PANEL_REL_Y * 100f).toInt()
        )

    override val mainScreenPanelRelWidthPercent = activeMainScreenPanelConfig
        .map { (it.relWidth * 100f).toInt().coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = (DEFAULT_MAIN_SCREEN_PANEL_REL_WIDTH * 100f).toInt()
        )

    override val mainScreenPanelRelHeightPercent = activeMainScreenPanelConfig
        .map { (it.relHeight * 100f).toInt().coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = (DEFAULT_MAIN_SCREEN_PANEL_REL_HEIGHT * 100f).toInt()
        )

    val dashboardWidgetsConfig = settingsManager.dashboardWidgetsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList<FloatingDashboardWidgetConfig>()
        )

    val dashboardRows = settingsManager.dashboardRowsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 3
        )

    val dashboardCols = settingsManager.dashboardColsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 4
        )

    val dashboardChart = settingsManager.dashboardChartFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val dashboardGridSpacingDp = settingsManager.dashboardGridSpacingDpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_MAIN_TAB_DASHBOARD_GRID_SPACING_DP
        )

    val activeTripCustomWidgetLayout = settingsManager.activeTripCustomWidgetLayoutJsonFlow
        .map { ActiveTripCustomWidgetLayout.parse(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ActiveTripCustomWidgetLayout.default(),
        )

    val activeTripSimpleWidgetLayout = settingsManager.activeTripSimpleWidgetLayoutJsonFlow
        .map { ActiveTripCustomWidgetLayout.parseSimple(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ActiveTripCustomWidgetLayout.defaultSimplified(),
        )

    val canDataSaveCount = settingsManager.canDataSaveCountFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 5
        )

    val fuelTankLiters = settingsManager.fuelTankLitersFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 57
        )

    val speedLimiterTargetKmh = settingsManager.speedLimiterTargetKmhFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SlaSpeedLimitDomain.SPEED_LIMITER_KMH_DEFAULT,
        )

    val fuelCalibrationJson = settingsManager.fuelCalibrationJsonFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val fuelCalibrationZoneCount = settingsManager.fuelCalibrationZoneCountFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 5
        )

    val fuelCalibrationMaturityThreshold = settingsManager.fuelCalibrationMaturityThresholdFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 80
        )

    val fuelPriceFuelId = settingsManager.fuelPriceFuelIdFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = FuelTypes.DEFAULT_FUEL_ID
        )

    val splitTripTimeMinutes = settingsManager.splitTripTimeMinutesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 5
        )

    val trackRefuels = settingsManager.trackRefuelsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val wheelPressurePersistAcrossStops = settingsManager.wheelPressurePersistAcrossStopsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val uiClickSoundsEnabled = settingsManager.uiClickSoundsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val newYearGreetingState = settingsManager.newYearGreetingStateFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = NewYearGreetingState()
        )

    val followSystemDayNight = settingsManager.followSystemDayNightFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val appFontFamilyId = settingsManager.appFontFamilyIdFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = TboxFontFamily.Default.id
        )

    val appTextSizeScales = settingsManager.appTextSizeScalesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = TboxTextSizeScales.Default,
        )

    val updateChannel = settingsManager.updateChannelFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = vad.dashing.tbox.update.UpdateChannel.RELEASE,
        )

    val updateCheckEnabled = settingsManager.updateCheckEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    val headUnitCanMode = settingsManager.headUnitCanModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HeadUnitCanMode.Android9MbCan
        )

    val cruiseControlType = settingsManager.cruiseControlTypeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = GlobalCruiseControlType.DEFAULT,
        )

    val climateControlType = settingsManager.climateControlTypeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ClimateControlType.DEFAULT,
        )

    val vehicleFeatureTypesConfigured = settingsManager.vehicleFeatureTypesConfiguredFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    val launchMainInStockAppWindow = settingsManager.launchMainInStockAppWindowFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true,
        )

    val launchMainDclMode = settingsManager.launchMainDclModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MainDclLaunchMode.DEFAULT,
        )

    val dclLauncherEnvironmentEnabled = settingsManager.dclLauncherEnvironmentEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val huCaCertsAutoInstall = settingsManager.huCaCertsAutoInstallFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    val huDspMode = settingsManager.huDspModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HuDspMode.DEFAULT_MODE)

    val huDspAutoApply = settingsManager.huDspAutoApplyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val huUsbAudioAutoApply = settingsManager.huUsbAudioAutoApplyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val appDexoptAuto = settingsManager.appDexoptAutoFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val huAppNetworkAutoOpen = settingsManager.huAppNetworkAutoOpenFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false,
        )

    init {
        if (ownsThemeFlushHook) settingsManager.preThemeActivationFlush = preThemeActivationFlushHook
        ThemeActivationCoordinator.markMainScreenUiReady()
        viewModelScope.launch {
            if (!settingsManager.permissionsIntroSeenFlow.first()) {
                _showPermissionsDialog.value = true
            } else if (!settingsManager.vehicleFeatureTypesConfiguredFlow.first()) {
                _showVehicleFeatureSetupDialog.value = true
            }
        }
        // Users who enabled «Не подключаться к TBox» before Modem stayed available may still
        // have the Modem tab off / TBox modem source — re-apply menu + source constraints once.
        viewModelScope.launch {
            if (!settingsManager.noTboxConnectFlow.first()) return@launch
            val layout = LeftMenuLayout.parse(settingsManager.leftMenuLayoutJsonFlow.first())
            val fixed = LeftMenuLayout.applyNoTboxConnectDisable(layout)
            if (LeftMenuLayout.serialize(fixed) != LeftMenuLayout.serialize(layout)) {
                settingsManager.saveLeftMenuLayoutJson(LeftMenuLayout.serialize(fixed))
            }
            if (settingsManager.modemSourceFlow.first() == ModemSource.TBOX) {
                settingsManager.saveModemSourceSetting(ModemSource.WIFI_HTTP)
            }
        }
        viewModelScope.launch {
            val storedConfigs = settingsManager.floatingDashboardsFlow.first()
            selectedFloatingDashboardIdState.value =
                storedConfigs.firstOrNull()?.id ?: DEFAULT_FLOATING_DASHBOARD_ID
        }
        viewModelScope.launch {
            floatingDashboards.collect { configs ->
                val cur = selectedFloatingDashboardIdState.value
                if (configs.isEmpty()) {
                    selectedFloatingDashboardIdState.value = DEFAULT_FLOATING_DASHBOARD_ID
                    return@collect
                }
                if (configs.none { it.id == cur }) {
                    selectedFloatingDashboardIdState.value = configs.first().id
                }
            }
        }
        viewModelScope.launch {
            settingsManager.dashboardWidgetsFlow.collect { configs ->
                latestDashboardWidgetsConfig = configs
            }
        }
        viewModelScope.launch {
            settingsManager.mainScreenCurrentPageFlow.collect { stored ->
                if (pendingCurrentPage == null) {
                    liveMainScreenCurrentPage.value = stored
                }
            }
        }
        viewModelScope.launch {
            settingsManager.mainScreenWindowModeCurrentPageFlow.collect { stored ->
                if (pendingWindowModeCurrentPage == null) {
                    liveMainScreenWindowModeCurrentPage.value = stored
                }
            }
        }
        viewModelScope.launch {
            settingsManager.themeActivationInProgressFlow.collect { activating ->
                if (activating) {
                    saveWallpaperSelectionJob?.cancel()
                    saveWallpaperSelectionJob = null
                    saveCurrentPageJob?.cancel()
                    saveCurrentPageJob = null
                    saveWindowModeCurrentPageJob?.cancel()
                    saveWindowModeCurrentPageJob = null
                    pendingWallpaperPatches.clear()
                    pendingWallpaperPatchesFlow.value = emptyMap()
                    return@collect
                }
                saveWallpaperSelectionJob?.cancel()
                saveWallpaperSelectionJob = null
                saveCurrentPageJob?.cancel()
                saveCurrentPageJob = null
                saveWindowModeCurrentPageJob?.cancel()
                saveWindowModeCurrentPageJob = null
                pendingWallpaperPatches.clear()
                pendingWallpaperPatchesFlow.value = emptyMap()
                pendingCurrentPage = null
                pendingWindowModeCurrentPage = null
                liveMainScreenCurrentPage.value = settingsManager.mainScreenCurrentPageFlow.first()
                liveMainScreenWindowModeCurrentPage.value =
                    settingsManager.mainScreenWindowModeCurrentPageFlow.first()
            }
        }
        viewModelScope.launch {
            val storedMain = settingsManager.mainScreenDashboardsFlow.first()
            selectedMainScreenPanelIdState.value =
                storedMain.firstOrNull()?.id ?: DEFAULT_MAIN_SCREEN_PANEL_ID
        }
        viewModelScope.launch {
            mainScreenDashboards.collect { configs ->
                val cur = selectedMainScreenPanelIdState.value
                if (configs.isEmpty()) {
                    selectedMainScreenPanelIdState.value = DEFAULT_MAIN_SCREEN_PANEL_ID
                    return@collect
                }
                if (configs.none { it.id == cur }) {
                    selectedMainScreenPanelIdState.value = configs.first().id
                }
            }
        }
    }

    fun floatingDashboardConfig(panelId: String): StateFlow<FloatingDashboardConfig> {
        val resolvedId = panelId.ifBlank { DEFAULT_FLOATING_DASHBOARD_ID }
        return floatingDashboardConfigStates.getOrPut(resolvedId) {
            floatingDashboards
                .map { configs ->
                    configs.firstOrNull { it.id == resolvedId }
                        ?: fallbackFloatingDashboard(resolvedId)
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000),
                    initialValue = fallbackFloatingDashboard(resolvedId)
                )
        }
    }

    /**
     * Stored config only: emits nothing until the panel has been read from settings, unlike
     * [floatingDashboardConfig], which starts with a default placeholder.
     */
    fun floatingDashboardStoredConfig(panelId: String): Flow<FloatingDashboardConfig> =
        floatingDashboards.mapNotNull { configs -> configs.firstOrNull { it.id == panelId } }

    fun storedPanelCollapseStates(): Flow<Map<String, Boolean>> =
        settingsManager.panelCollapseStatesFlow

    fun storedFloatingPanelsAllowBeyondScreen(): Flow<Boolean> =
        settingsManager.floatingPanelsAllowBeyondScreenFlow

    override fun mainScreenPanelConfig(panelId: String): StateFlow<MainScreenPanelConfig> {
        val resolvedId = panelId.ifBlank { DEFAULT_MAIN_SCREEN_PANEL_ID }
        return mainScreenPanelConfigStates.getOrPut(resolvedId) {
            mainScreenDashboards
                .map { configs ->
                    configs.firstOrNull { it.id == resolvedId }
                        ?: fallbackMainScreenPanel(resolvedId)
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000),
                    initialValue = fallbackMainScreenPanel(resolvedId)
                )
        }
    }

    private fun createDefaultFloatingDashboard(
        id: String,
        name: String
    ): FloatingDashboardConfig {
        return FloatingDashboardConfig(
            id = id,
            name = name,
            enabled = DEFAULT_FLOATING_DASHBOARD_ENABLED,
            widgetsConfig = DEFAULT_FLOATING_DASHBOARD_WIDGETS,
            rows = DEFAULT_FLOATING_DASHBOARD_ROWS,
            cols = DEFAULT_FLOATING_DASHBOARD_COLS,
            width = DEFAULT_FLOATING_DASHBOARD_WIDTH,
            height = DEFAULT_FLOATING_DASHBOARD_HEIGHT,
            startX = DEFAULT_FLOATING_DASHBOARD_START_X,
            startY = DEFAULT_FLOATING_DASHBOARD_START_Y,
            background = DEFAULT_FLOATING_DASHBOARD_BACKGROUND,
            clickAction = DEFAULT_FLOATING_DASHBOARD_CLICK_ACTION,
            showTboxDisconnectIndicator = DEFAULT_FLOATING_DASHBOARD_SHOW_TBOX_DISCONNECT_INDICATOR
        )
    }

    private fun fallbackFloatingDashboard(id: String): FloatingDashboardConfig {
        return createDefaultFloatingDashboard(id, id)
    }

    private suspend fun applyMainScreenPanelUpdate(
        panelId: String,
        update: (MainScreenPanelConfig) -> MainScreenPanelConfig
    ) {
        val resolvedId = panelId.ifBlank { DEFAULT_MAIN_SCREEN_PANEL_ID }
        val updatedConfigs = mainScreenDashboards.value.toMutableList()
        val index = updatedConfigs.indexOfFirst { it.id == resolvedId }
        if (index < 0) return
        val updated = update(updatedConfigs[index])
        updatedConfigs[index] = updated
        settingsManager.saveMainScreenDashboards(updatedConfigs)
    }

    private fun updateMainScreenPanel(
        panelId: String,
        update: (MainScreenPanelConfig) -> MainScreenPanelConfig
    ) {
        viewModelScope.launch {
            applyMainScreenPanelUpdate(panelId, update)
        }
    }

    private fun updateSelectedMainScreenPanel(
        update: (MainScreenPanelConfig) -> MainScreenPanelConfig
    ) {
        viewModelScope.launch {
            val configs = mainScreenDashboards.value
            if (configs.isEmpty()) return@launch
            val panelId = activeMainScreenPanelId.value
            if (configs.none { it.id == panelId }) return@launch
            applyMainScreenPanelUpdate(panelId, update)
        }
    }

    private suspend fun applyFloatingDashboardUpdate(
        panelId: String,
        update: (FloatingDashboardConfig) -> FloatingDashboardConfig
    ) {
        val resolvedId = panelId.ifBlank { DEFAULT_FLOATING_DASHBOARD_ID }
        val updatedConfigs = floatingDashboards.value.toMutableList()
        val index = updatedConfigs.indexOfFirst { it.id == resolvedId }
        if (index < 0) return
        val updated = update(updatedConfigs[index])
        updatedConfigs[index] = updated
        settingsManager.saveFloatingDashboards(updatedConfigs)
    }

    private fun updateFloatingDashboard(
        panelId: String,
        update: (FloatingDashboardConfig) -> FloatingDashboardConfig
    ) {
        viewModelScope.launch {
            applyFloatingDashboardUpdate(panelId, update)
        }
    }

    private fun updateSelectedFloatingDashboard(
        update: (FloatingDashboardConfig) -> FloatingDashboardConfig
    ) {
        viewModelScope.launch {
            val configs = floatingDashboards.value
            if (configs.isEmpty()) return@launch
            val panelId = activeFloatingDashboardId.value
            if (configs.none { it.id == panelId }) return@launch
            applyFloatingDashboardUpdate(panelId, update)
        }
    }

    fun saveAutoRestartSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoModemRestartSetting(enabled)
        }
    }

    fun saveAutoTboxRebootSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoTboxRebootSetting(enabled)
        }
    }

    fun saveWidgetShowIndicatorSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWidgetShowIndicatorSetting(enabled)
        }
    }

    fun saveWidgetShowLocIndicatorSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWidgetShowLocIndicatorSetting(enabled)
        }
    }

    fun saveMockLocationSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMockLocationSetting(enabled)
        }
    }

    fun saveMockPowerStateSetting(power: vad.dashing.tbox.location.MockPowerState) {
        viewModelScope.launch {
            settingsManager.saveMockPowerStateSetting(power)
        }
    }

    fun saveMockPowerAndModeSetting(
        power: vad.dashing.tbox.location.MockPowerState,
        mode: vad.dashing.tbox.location.MockCanSpeedMode? = null,
    ) {
        viewModelScope.launch {
            settingsManager.saveMockPowerAndModeSetting(power, mode)
        }
    }

    fun cycleMockLocationWidgetMode() {
        val next = vad.dashing.tbox.location.MockLocationWidgetCycle.next(
            mockPowerState.value,
            mockCanSpeedMode.value,
        )
        viewModelScope.launch {
            settingsManager.saveMockPowerAndModeSetting(next.power, next.mode)
        }
    }

    fun saveMockLocationPeriodMs(periodMs: Long) {
        viewModelScope.launch {
            settingsManager.saveMockLocationPeriodMs(periodMs)
        }
    }

    fun saveMockRetentionAccuracyCeilingM(ceilingM: Int) {
        viewModelScope.launch {
            settingsManager.saveMockRetentionAccuracyCeilingM(ceilingM.toFloat())
        }
    }

    fun saveMockCanSpeedModeSetting(mode: vad.dashing.tbox.location.MockCanSpeedMode) {
        viewModelScope.launch {
            settingsManager.saveMockCanSpeedModeSetting(mode)
        }
    }

    fun saveMockHeadingSourceSetting(source: vad.dashing.tbox.location.MockHeadingSource) {
        viewModelScope.launch {
            settingsManager.saveMockHeadingSourceSetting(source)
        }
    }

    fun resetWheelHeadingCalibration() {
        viewModelScope.launch {
            settingsManager.resetWheelHeadingCalibration()
        }
    }

    fun resetPhoneGyroCalibration() {
        viewModelScope.launch {
            settingsManager.resetPhoneGyroCalibration()
        }
    }

    fun resetPhoneCompassCalibration() {
        viewModelScope.launch {
            settingsManager.resetPhoneCompassCalibration()
        }
    }

    fun saveCompanionCompassCalibration(
        calibration: vad.dashing.tbox.location.CompanionCompassCalibration,
    ) {
        viewModelScope.launch {
            settingsManager.saveCompanionCompassCalibration(calibration)
        }
    }

    fun resetCompanionCompassCalibration() {
        viewModelScope.launch {
            settingsManager.resetCompanionCompassCalibration()
        }
    }

    fun savePreferredPhoneTelemetryId(idHex: String?) {
        viewModelScope.launch {
            settingsManager.savePreferredPhoneTelemetryId(idHex)
        }
    }

    fun saveMockJunkFixFilterSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMockJunkFixFilterSetting(enabled)
        }
    }

    fun saveConstantAutoCalibEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveConstantAutoCalibEnabledSetting(enabled)
        }
    }

    fun saveOnlineYawCalibEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveOnlineYawCalibEnabledSetting(enabled)
        }
    }

    fun saveIdleYawBiasCalibEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveIdleYawBiasCalibEnabledSetting(enabled)
        }
    }

    fun saveMockConsiderReverseSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMockConsiderReverseSetting(enabled)
        }
    }

    fun saveMockRoadMatchEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMockRoadMatchEnabledSetting(enabled)
        }
    }

    fun saveMockRoadMatchModeSetting(mode: vad.dashing.tbox.location.roadmatch.RoadMatchMode) {
        viewModelScope.launch {
            settingsManager.saveMockRoadMatchModeSetting(mode)
        }
    }

    fun saveMockRoadMatchTuning(
        tuning: vad.dashing.tbox.location.roadmatch.RoadMatchTuning,
    ) {
        viewModelScope.launch {
            settingsManager.saveMockRoadMatchTuning(tuning)
        }
    }

    fun saveMapkitApiKey(key: String) {
        viewModelScope.launch {
            settingsManager.saveMapkitApiKey(key)
        }
    }

    suspend fun exportRoadMatchTuningToDownloads(context: android.content.Context): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tuning = settingsManager.mockRoadMatchTuningFlow.first()
                vad.dashing.tbox.location.roadmatch.RoadMatchTuningExport.exportToDownloads(
                    packageName = context.packageName,
                    tuning = tuning,
                ).absolutePath
            }
        }

    suspend fun importRoadMatchTuningFromJson(
        json: String,
    ): Result<vad.dashing.tbox.location.roadmatch.RoadMatchTuning> =
        settingsManager.importRoadMatchTuningJson(json)

    fun roadMapDownloadManager(context: android.content.Context): vad.dashing.tbox.location.roadmatch.RoadMapDownloadManager {
        return vad.dashing.tbox.location.roadmatch.RoadMapDownloadManagerHolder.getOrCreate(
            context = context,
            scope = viewModelScope,
            loadManifestJson = { settingsManager.loadRoadMapsInstalledJson() },
            saveManifestJson = { settingsManager.saveRoadMapsInstalledJson(it) },
        )
    }

    fun speedCamPackManager(context: android.content.Context): vad.dashing.tbox.speedcam.SpeedCamPackManager {
        return vad.dashing.tbox.speedcam.SpeedCamPackManagerHolder.get(
            context = context,
            settingsManager = settingsManager,
        )
    }

    fun saveGyroBiasOffsets(offsets: vad.dashing.tbox.location.GyroBiasOffsets) {
        viewModelScope.launch {
            settingsManager.saveGyroBiasOffsets(offsets)
        }
    }

    fun saveDriveCalibrationOffsets(offsets: vad.dashing.tbox.location.DriveCalibrationOffsets) {
        viewModelScope.launch {
            settingsManager.saveDriveCalibrationOffsets(offsets)
        }
    }

    fun saveSteerCalibrationOffsets(offsets: vad.dashing.tbox.location.SteerCalibrationOffsets) {
        viewModelScope.launch {
            settingsManager.saveSteerCalibrationOffsets(offsets)
        }
    }

    fun resetDriveCalibrationOffsets() {
        viewModelScope.launch {
            settingsManager.resetDriveCalibrationOffsets()
        }
    }

    fun resetWheelPulseCalibration() {
        viewModelScope.launch {
            settingsManager.resetWheelPulseCalibration()
        }
    }

    fun setWheelPulseFeatureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWheelPulseFeatureEnabled(enabled)
        }
    }

    fun setWheelPulseTripsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWheelPulseTripsEnabled(enabled)
        }
    }

    fun setWheelPulseMockDrEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWheelPulseMockDrEnabled(enabled)
        }
    }

    fun saveActiveTripCustomWidgetLayout(layout: ActiveTripCustomWidgetLayout) {
        viewModelScope.launch {
            settingsManager.saveActiveTripCustomWidgetLayoutJson(
                ActiveTripCustomWidgetLayout.serialize(layout)
            )
        }
    }

    fun saveActiveTripSimpleWidgetLayout(layout: ActiveTripCustomWidgetLayout) {
        viewModelScope.launch {
            settingsManager.saveActiveTripSimpleWidgetLayoutJson(
                ActiveTripCustomWidgetLayout.serialize(layout)
            )
        }
    }

    fun saveAutoSuspendTboxAppSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoSuspendTboxAppSetting(enabled)
        }
    }

    fun saveAutoStopTboxAppSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoStopTboxAppSetting(enabled)
        }
    }

    fun saveAutoSuspendTboxMdcSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoSuspendTboxMdcSetting(enabled)
        }
    }

    fun saveAutoStopTboxMdcSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoStopTboxMdcSetting(enabled)
        }
    }

    fun saveAutoSuspendTboxSwdSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoSuspendTboxSwdSetting(enabled)
        }
    }

    fun saveAutoSuspendTboxLocSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoSuspendTboxLocSetting(enabled)
        }
    }

    fun saveAutoPreventTboxRestartSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAutoPreventTboxRestartSetting(enabled)
        }
    }

    fun saveLogLevel(level: String) {
        viewModelScope.launch {
            settingsManager.saveLogLevel(level)
        }
    }

    fun saveGetVoltagesSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveGetVoltagesSetting(enabled)
        }
    }

    fun saveGetCanFrameSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveGetCanFrameSetting(enabled)
        }
    }

    /**
     * Enable or disable «Не подключаться к TBox».
     * When enabling: disables AT/CAN/car_data menu tabs, enables Modem (Wi‑Fi),
     * forces Android geo if source was TBox, switches modem source to Wi‑Fi if it was TBox,
     * optionally bulk-enables [FloatingDashboardWidgetConfig.useMbCanVhal] on eligible tiles.
     * When disabling: only clears the flag (does not re-enable menu tabs or reset useMbCanVhal).
     */
    fun saveNoTboxConnectSetting(enabled: Boolean, enableUseMbCanVhalOnTiles: Boolean = false) {
        viewModelScope.launch {
            if (enabled) {
                if (enableUseMbCanVhalOnTiles) {
                    bulkEnableUseMbCanVhalOnAllPanels()
                }
                val layout = LeftMenuLayout.parse(
                    settingsManager.leftMenuLayoutJsonFlow.first(),
                )
                val disabled = LeftMenuLayout.applyNoTboxConnectDisable(layout)
                settingsManager.saveLeftMenuLayoutJson(LeftMenuLayout.serialize(disabled))
                val currentTab = settingsManager.selectedTabFlow.first()
                if (!LeftMenuLayout.isSidebarTabEnabled(currentTab, disabled) &&
                    currentTab != SettingsManager.MAIN_SCREEN_TAB_KEY
                ) {
                    settingsManager.saveSelectedTab(LeftMenuLayout.firstVisibleTabKey(disabled))
                }
                if (settingsManager.locationSourceFlow.first() ==
                    vad.dashing.tbox.esp.LocationSource.TBOX
                ) {
                    settingsManager.saveLocationSourceSetting(
                        vad.dashing.tbox.esp.LocationSource.ANDROID,
                    )
                }
                if (settingsManager.modemSourceFlow.first() == ModemSource.TBOX) {
                    settingsManager.saveModemSourceSetting(ModemSource.WIFI_HTTP)
                }
            }
            settingsManager.saveNoTboxConnectSetting(enabled)
        }
    }

    private suspend fun bulkEnableUseMbCanVhalOnAllPanels() {
        fun List<FloatingDashboardWidgetConfig>.withMbCanOn(): List<FloatingDashboardWidgetConfig> =
            map { cfg ->
                if (WidgetsRepository.supportsUseMbCanVhal(cfg.dataKey) && !cfg.useMbCanVhal) {
                    cfg.copy(useMbCanVhal = true)
                } else {
                    cfg
                }
            }

        val dashboard = settingsManager.dashboardWidgetsFlow.first().withMbCanOn()
        settingsManager.saveDashboardWidgets(dashboard)

        val floating = settingsManager.floatingDashboardsFlow.first().map { panel ->
            panel.copy(widgetsConfig = panel.widgetsConfig.withMbCanOn())
        }
        settingsManager.saveFloatingDashboards(floating)

        val main = settingsManager.mainScreenDashboardsFlow.first().map { panel ->
            panel.copy(widgetsConfig = panel.widgetsConfig.withMbCanOn())
        }
        settingsManager.saveMainScreenDashboards(main)
        settingsManager.updateFloatingScreens { screens ->
            FloatingScreens.mapPanels(screens) { panels ->
                panels.map { panel -> panel.copy(widgetsConfig = panel.widgetsConfig.withMbCanOn()) }
            }
        }
    }

    fun saveGetCycleSignalSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveGetCycleSignalSetting(enabled)
        }
    }

    fun saveGetLocDataSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveGetLocDataSetting(enabled)
        }
    }

    fun saveLocationSourceSetting(source: vad.dashing.tbox.esp.LocationSource) {
        viewModelScope.launch {
            settingsManager.saveLocationSourceSetting(source)
        }
    }

    fun saveModemSourceSetting(source: vad.dashing.tbox.wifimodem.ModemSource) {
        viewModelScope.launch {
            settingsManager.saveModemSourceSetting(source)
        }
    }

    fun saveWifiModemModelSetting(model: vad.dashing.tbox.wifimodem.WifiModemModel) {
        viewModelScope.launch {
            settingsManager.saveWifiModemModelSetting(model)
        }
    }

    fun saveWifiModemHostSetting(host: String) {
        viewModelScope.launch {
            settingsManager.saveWifiModemHostSetting(host)
        }
    }

    fun saveWifiModemPasswordSetting(password: String) {
        viewModelScope.launch {
            settingsManager.saveWifiModemPasswordSetting(password)
        }
    }

    fun saveWifiModemPollIntervalSecSetting(seconds: Int) {
        viewModelScope.launch {
            settingsManager.saveWifiModemPollIntervalSecSetting(seconds)
        }
    }

    fun saveHuInternetProbeUrlSetting(url: String) {
        viewModelScope.launch {
            settingsManager.saveHuInternetProbeUrlSetting(url)
        }
    }

    fun saveHuInternetProbeIntervalSecSetting(seconds: Int) {
        viewModelScope.launch {
            settingsManager.saveHuInternetProbeIntervalSecSetting(seconds)
        }
    }

    fun saveHuInternetProbeEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveHuInternetProbeEnabledSetting(enabled)
        }
    }

    fun saveUsbGnssDeviceIdSetting(deviceId: String) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssDeviceIdSetting(deviceId)
        }
    }

    fun saveUsbGnssBaudSetting(baud: Int) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssBaudSetting(baud)
        }
    }

    fun requestUsbGnssAutoBaudDetect() {
        UsbGnssRepository.requestAutoBaudDetect()
    }

    fun requestUsbGnssReconnect() {
        UsbGnssRepository.requestReconnect()
    }

    fun saveUsbGnssRequestVtgSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssRequestVtgSetting(enabled)
        }
    }

    fun saveUsbGnssRequestZdaSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssRequestZdaSetting(enabled)
        }
    }

    fun saveUsbGnssRequestGstSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssRequestGstSetting(enabled)
        }
    }

    fun saveEspUm980RequestVtgSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveEspUm980RequestVtgSetting(enabled)
        }
    }

    fun saveEspUm980RequestZdaSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveEspUm980RequestZdaSetting(enabled)
        }
    }

    fun saveEspUm980RequestGstSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveEspUm980RequestGstSetting(enabled)
        }
    }

    fun saveUsbGnssModuleIdentity(
        stableId: String,
        identity: vad.dashing.tbox.usbgnss.GnssModuleIdentity,
    ) {
        viewModelScope.launch {
            settingsManager.saveUsbGnssModuleIdentity(stableId, identity)
        }
    }

    fun requestUsbGnssModuleProbe() {
        vad.dashing.tbox.usbgnss.UsbGnssRepository.requestModuleProbe()
    }

    fun saveEspCompanionEnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveEspCompanionEnabledSetting(enabled)
        }
    }

    fun saveEspSoftApRouterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveEspSoftApRouterEnabled(enabled)
        }
    }

    fun ensureEspSoftApIdentity() {
        viewModelScope.launch {
            settingsManager.ensureEspSoftApIdentity()
        }
    }

    fun saveEspSoftApIdentity(ssid: String, psk: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            if (settingsManager.saveEspSoftApIdentity(ssid, psk)) onSaved()
        }
    }

    fun saveEspBleDeviceName(mac: String, name: String) {
        viewModelScope.launch {
            settingsManager.saveEspBleDeviceName(mac, name)
        }
    }

    fun removeEspBleDeviceName(mac: String) {
        viewModelScope.launch {
            settingsManager.removeEspBleDeviceName(mac)
        }
    }

    fun clearEspBleDeviceNames(macs: Collection<String>? = null) {
        viewModelScope.launch {
            settingsManager.clearEspBleDeviceNames(macs)
        }
    }

    fun saveAdbLastHostSetting(host: String) {
        viewModelScope.launch {
            settingsManager.saveAdbLastHostSetting(host)
        }
    }

    fun saveAdbLastPortSetting(port: Int) {
        viewModelScope.launch {
            settingsManager.saveAdbLastPortSetting(port)
        }
    }

    fun saveAdbModeSetting(mode: String) {
        viewModelScope.launch {
            settingsManager.saveAdbModeSetting(mode)
        }
    }

    fun saveElm327EnabledSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveElm327EnabledSetting(enabled)
        }
    }

    fun saveElm327DeviceAddressSetting(address: String) {
        viewModelScope.launch {
            settingsManager.saveElm327DeviceAddressSetting(address)
        }
    }

    fun saveElm327PairingPinSetting(pin: String) {
        viewModelScope.launch {
            settingsManager.saveElm327PairingPinSetting(pin)
        }
    }

    fun clearElm327PidDiscoveryResult() {
        viewModelScope.launch {
            settingsManager.clearElm327PidDiscoveryResult()
        }
    }

    fun saveExpertModeSetting(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveExpertModeSetting(enabled)
        }
    }

    fun saveExternalApiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveExternalApiEnabled(enabled)
        }
    }

    fun saveExternalApiPort(port: Int) {
        viewModelScope.launch {
            settingsManager.saveExternalApiPort(port)
        }
    }

    fun saveExternalApiDangerousEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveExternalApiDangerousEnabled(enabled)
        }
    }

    fun saveExternalApiWebPanelEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveExternalApiWebPanelEnabled(enabled)
        }
    }

    fun savePhoneDirectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.savePhoneDirectEnabled(enabled)
        }
    }

    fun refreshHuAdbState() {
        viewModelScope.launch {
            vad.dashing.tbox.adb.HuAdbControl.refresh()
        }
    }

    fun setHuAdbTcpEnabled(enabled: Boolean) {
        viewModelScope.launch {
            vad.dashing.tbox.adb.HuAdbControl.setTcpEnabled(enabled)
        }
    }

    fun setHuAdbUsbEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            vad.dashing.tbox.adb.HuAdbControl.setUsbEnabled(context, enabled)
        }
    }

    fun consumeHuAdbError() {
        vad.dashing.tbox.adb.HuAdbControl.consumeError()
    }

    /**
     * Refreshes the global HU display cache via localhost ADB (restores previous TCP state).
     * [onDone] runs on the main thread.
     */
    fun refreshHuVirtualDisplays(
        context: android.content.Context,
        onDone: (vad.dashing.tbox.adb.VirtualDisplayAdb.RefreshOutcome) -> Unit,
    ) {
        if (_huVirtualDisplaysRefreshing.value) return
        viewModelScope.launch {
            _huVirtualDisplaysRefreshing.value = true
            val outcome = try {
                val result = withContext(Dispatchers.IO) {
                    vad.dashing.tbox.adb.VirtualDisplayAdb.refreshDisplayList(context)
                }
                if (result is vad.dashing.tbox.adb.VirtualDisplayAdb.RefreshOutcome.Success) {
                    settingsManager.saveHuVirtualDisplaysJson(
                        vad.dashing.tbox.adb.HuDisplayInfo.listToJson(result.displays),
                    )
                }
                result
            } finally {
                _huVirtualDisplaysRefreshing.value = false
            }
            onDone(outcome)
        }
    }

    /**
     * Launches [packageName] on [displayId] via localhost ADB; leaves ADB TCP enabled.
     * Remaps by stored [displayWidthPx]×[displayHeightPx] when the launcher recreates VDs.
     * [onDone] runs on the main thread.
     */
    fun launchAppOnVirtualDisplay(
        context: android.content.Context,
        packageName: String,
        displayId: Int,
        displayWidthPx: Int? = null,
        displayHeightPx: Int? = null,
        onDone: (vad.dashing.tbox.adb.VirtualDisplayAdb.LaunchOutcome) -> Unit = {},
    ) {
        viewModelScope.launch {
            val cached = vad.dashing.tbox.adb.HuDisplayInfo.listFromJson(
                settingsManager.huVirtualDisplaysJsonFlow.first(),
            )
            var refreshedDisplays: List<vad.dashing.tbox.adb.HuDisplayInfo>? = null
            val outcome = withContext(Dispatchers.IO) {
                vad.dashing.tbox.adb.VirtualDisplayAdb.launchOnDisplay(
                    context = context,
                    packageName = packageName,
                    displayId = displayId,
                    displayWidthPx = displayWidthPx,
                    displayHeightPx = displayHeightPx,
                    cachedDisplays = cached,
                    onDisplaysRefreshed = { refreshedDisplays = it },
                )
            }
            refreshedDisplays?.let { displays ->
                settingsManager.saveHuVirtualDisplaysJson(
                    vad.dashing.tbox.adb.HuDisplayInfo.listToJson(displays),
                )
            }
            // Refresh expert TCP toggle state if we left TCP on.
            vad.dashing.tbox.adb.HuAdbControl.refresh()
            onDone(outcome)
        }
    }

    /**
     * Double-tap on an app-shortcut tile: `am force-stop` via localhost ADB (no relaunch).
     * Restores ADB TCP only if this session enabled it. [onDone] runs on the main thread.
     */
    fun forceStopAppViaAdb(
        context: android.content.Context,
        packageName: String,
        onDone: (vad.dashing.tbox.automation.AutomationActionResult) -> Unit = {},
    ) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            onDone(
                vad.dashing.tbox.automation.AutomationActionResult.failure("empty package"),
            )
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                vad.dashing.tbox.adb.AdbAutomationActions.forceStopPackage(context, pkg)
            }
            vad.dashing.tbox.adb.HuAdbControl.refresh()
            onDone(result)
        }
    }

    fun openPermissionsDialog() {
        _showPermissionsDialog.value = true
    }

    fun dismissPermissionsDialog() {
        _showPermissionsDialog.value = false
        viewModelScope.launch {
            settingsManager.savePermissionsIntroSeen(true)
            if (!settingsManager.vehicleFeatureTypesConfiguredFlow.first()) {
                _showVehicleFeatureSetupDialog.value = true
            }
        }
    }

    /**
     * Persists cruise/climate types (defaults when the user dismisses without choosing)
     * and closes the setup dialog.
     */
    fun dismissVehicleFeatureSetupDialog(
        cruise: GlobalCruiseControlType = GlobalCruiseControlType.DEFAULT,
        climate: ClimateControlType = ClimateControlType.DEFAULT,
    ) {
        _showVehicleFeatureSetupDialog.value = false
        viewModelScope.launch {
            settingsManager.saveVehicleFeatureTypes(cruise, climate)
        }
    }

    fun saveLeftMenuVisibleSetting(visible: Boolean) {
        viewModelScope.launch {
            settingsManager.saveLeftMenuVisibleSetting(visible)
        }
    }

    fun saveLeftMenuWidthDp(widthDp: Int) {
        viewModelScope.launch {
            settingsManager.saveLeftMenuWidthDp(widthDp)
        }
    }

    fun saveSelectedFloatingDashboardId(panelId: String) {
        val resolvedId = panelId.ifBlank { DEFAULT_FLOATING_DASHBOARD_ID }
        selectedFloatingDashboardIdState.value = resolvedId
    }

    fun onSettingsTabSelected() {
        val list = floatingDashboards.value
        if (list.isEmpty()) return
        selectedFloatingDashboardIdState.value = list.first().id
    }

    override fun saveSelectedMainScreenPanelId(panelId: String) {
        val resolvedId = panelId.ifBlank { DEFAULT_MAIN_SCREEN_PANEL_ID }
        selectedMainScreenPanelIdState.value = resolvedId
    }

    fun onMainScreenSettingsTabSelected() {
        val list = mainScreenDashboards.value
        if (list.isEmpty()) return
        selectedMainScreenPanelIdState.value = list.first().id
    }

    fun saveSelectedTab(tabKey: String) {
        viewModelScope.launch {
            settingsManager.saveSelectedTab(tabKey)
        }
    }

    /** First DataStore emission for the horizontal section of [tabKey] (null if unset). */
    suspend fun peekLastMenuSection(tabKey: String): String? =
        settingsManager.lastMenuSectionsFlow.first()[tabKey]

    fun saveLastMenuSection(tabKey: String, sectionKey: String) {
        viewModelScope.launch {
            settingsManager.saveLastMenuSection(tabKey, sectionKey)
        }
    }

    /** Leave Main Screen for the left-menu console, restoring [SettingsManager.lastMenuTabFlow]. */
    fun openConsoleFromMain() {
        viewModelScope.launch {
            val last = settingsManager.lastMenuTabFlow.first()
            val layout = LeftMenuLayout.parse(settingsManager.leftMenuLayoutJsonFlow.first())
            settingsManager.saveSelectedTab(
                LeftMenuLayout.resolveOpenConsoleTab(last, layout),
            )
        }
    }

    fun saveLeftMenuLayout(layout: LeftMenuLayout) {
        viewModelScope.launch {
            settingsManager.saveLeftMenuLayoutJson(LeftMenuLayout.serialize(layout))
            val currentTab = settingsManager.selectedTabFlow.first()
            if (!LeftMenuLayout.isSidebarTabEnabled(currentTab, layout) &&
                currentTab != SettingsManager.MAIN_SCREEN_TAB_KEY
            ) {
                settingsManager.saveSelectedTab(LeftMenuLayout.firstVisibleTabKey(layout))
            }
        }
    }

    fun saveMainScreenSettingsButton(position: MainScreenSettingsButtonPosition) {
        viewModelScope.launch {
            settingsManager.saveMainScreenSettingsButton(position)
        }
    }

    override fun saveMainScreenAddButton(position: MainScreenAddButtonPosition) {
        viewModelScope.launch {
            settingsManager.saveMainScreenAddButton(position)
        }
    }

    fun saveMainScreenWindowModeGeometry(geometry: MainScreenWindowModeGeometry) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWindowModeGeometry(geometry)
        }
    }

    override fun saveMainScreenWindowModeExitButton(position: MainScreenWindowModeExitButtonPosition) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWindowModeExitButton(position)
        }
    }

    fun saveMainScreenWindowModeRestoreButton(position: MainScreenWindowModeExitButtonPosition) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWindowModeRestoreButton(position)
        }
    }

    fun saveMainScreenWindowModeAutoGeometry(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWindowModeAutoGeometry(enabled)
        }
    }

    override fun saveMainScreenOpenOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenOpenOnBoot(enabled)
            TboxRepository.addLog(
                "INFO",
                "Boot UI",
                "Setting mainScreenOpenOnBoot=$enabled",
            )
        }
    }

    override fun saveMainScreenOpenOnBootDelaySeconds(delaySeconds: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenOpenOnBootDelaySeconds(delaySeconds)
        }
    }

    override fun saveMainScreenCornerButtonSizeDp(sizeDp: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCornerButtonSizeDp(sizeDp)
        }
    }

    override fun saveMainScreenCornerButtonBackgroundLight(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCornerButtonBackgroundLight(color)
        }
    }

    override fun saveMainScreenCornerButtonBackgroundDark(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCornerButtonBackgroundDark(color)
        }
    }

    override fun saveMainScreenCornerButtonIconLight(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCornerButtonIconLight(color)
        }
    }

    override fun saveMainScreenCornerButtonIconDark(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCornerButtonIconDark(color)
        }
    }

    override fun saveMainScreenCanvasBackgroundLight(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCanvasBackgroundLight(color)
        }
    }

    override fun saveMainScreenCanvasBackgroundDark(color: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenCanvasBackgroundDark(color)
        }
    }

    override fun saveMainScreenWallpaperLightFolderUri(uriString: String?) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWallpaperLightFolderUri(uriString)
            settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    override fun saveMainScreenWallpaperDarkFolderUri(uriString: String?) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWallpaperDarkFolderUri(uriString)
            settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    /**
     * Picks one image via [GetContent]; copies into the active theme wallpaper folder when
     * wallpapers are part of the active theme, otherwise uses the parent folder URI for carousel.
     */
    override fun applyMainScreenWallpaperFromPickedImage(context: Context, pickedUri: Uri, forLightTheme: Boolean) {
        viewModelScope.launch {
            val res = resolveWallpaperSourceFromPickedImageUri(context, pickedUri)
            if (res == null) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.settings_main_screen_wallpaper_file_too_large),
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@launch
            }
            val page = liveMainScreenCurrentPage.value
            val syncCacheKey = settingsManager.activeThemeUriFlow.first().trim()
            val applyTargets = settingsManager.activeThemeApplyTargetsFlow.first()
            val importedIntoTheme = ThemeCacheKeys.isLikelyCacheKey(syncCacheKey) &&
                ThemeApplyTarget.MAIN_SCREEN_WALLPAPERS in applyTargets &&
                ThemeMaterialization.isMaterialized(context, syncCacheKey)
            if (importedIntoTheme) {
                val storedName = ThemeMaterialization.importPickedWallpaperIntoCache(
                    context = context,
                    cacheKey = syncCacheKey,
                    forLightTheme = forLightTheme,
                    pickedUri = pickedUri,
                    preferredFileName = res.selectedFileName,
                )
                if (storedName == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.settings_main_screen_wallpaper_file_too_large),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@launch
                }
                val folderUri = Uri.fromFile(
                    ThemeMaterialization.wallpaperFolderFile(context, syncCacheKey, forLightTheme),
                ).toString()
                if (forLightTheme) {
                    settingsManager.saveMainScreenWallpaperLightFolderAndSelection(
                        folderUri,
                        storedName,
                        page,
                    )
                } else {
                    settingsManager.saveMainScreenWallpaperDarkFolderAndSelection(
                        folderUri,
                        storedName,
                        page,
                    )
                }
            } else if (forLightTheme) {
                settingsManager.saveMainScreenWallpaperLightFolderAndSelection(
                    res.folderUriString,
                    res.selectedFileName,
                    page,
                )
            } else {
                settingsManager.saveMainScreenWallpaperDarkFolderAndSelection(
                    res.folderUriString,
                    res.selectedFileName,
                    page,
                )
            }
            if (ThemeCacheKeys.isLikelyCacheKey(syncCacheKey)) {
                settingsManager.syncThemeWallpaperSelection(
                    syncCacheKey,
                    settingsManager.mainScreenWallpaperSelectionByPageFlow.first(),
                )
            }
            settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    /** When [Environment.isExternalStorageManager] is true: set folder from absolute path or `file://` (validated). */
    override fun applyMainScreenWallpaperFilesystemFolderPath(rawPath: String, forLightTheme: Boolean) {
        viewModelScope.launch {
            val normalized = normalizeFilesystemWallpaperFolderPath(rawPath) ?: return@launch
            if (forLightTheme) {
                settingsManager.saveMainScreenWallpaperLightFolderUri(normalized)
            } else {
                settingsManager.saveMainScreenWallpaperDarkFolderUri(normalized)
            }
            settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    override fun scheduleSaveMainScreenWallpaperSelection(forLightTheme: Boolean, fileName: String, page: Int) {
        if (settingsManager.themeActivationInProgressFlow.value) return
        viewModelScope.launch {
            val stored = settingsManager.mainScreenWallpaperSelectionByPageFlow.first()
            if (stored.fileNameFor(page, forLightTheme) == fileName) return@launch
            pendingWallpaperPatches[page to forLightTheme] = fileName
            pendingWallpaperPatchesFlow.value = pendingWallpaperPatches.toMap()
            saveWallpaperSelectionJob?.cancel()
            saveWallpaperSelectionJob = launch {
                delay(MAIN_SCREEN_WALLPAPER_SELECTION_SAVE_DEBOUNCE_MS)
                flushMainScreenWallpaperSelectionInternal()
            }
        }
    }

    override fun flushMainScreenWallpaperSelection() {
        saveWallpaperSelectionJob?.cancel()
        saveWallpaperSelectionJob = null
        viewModelScope.launch {
            flushMainScreenWallpaperSelectionInternal()
        }
    }

    private suspend fun flushMainScreenWallpaperSelectionInternal() {
        wallpaperFlushMutex.withLock {
            if (pendingWallpaperPatches.isEmpty()) return
            if (settingsManager.themeActivationInProgressFlow.value) return
            val patches = pendingWallpaperPatches.toMap()
            val syncCacheKey = settingsManager.activeThemeUriFlow.first().trim()
            var merged = settingsManager.mainScreenWallpaperSelectionByPageFlow.first()
            patches.forEach { (key, fileName) ->
                merged = merged.withFileName(key.first, key.second, fileName)
            }
            settingsManager.saveMainScreenWallpaperSelectionsByPage(merged)
            if (settingsManager.themeActivationInProgressFlow.value) return
            if (settingsManager.activeThemeUriFlow.first().trim() != syncCacheKey) return
            if (ThemeCacheKeys.isLikelyCacheKey(syncCacheKey)) {
                settingsManager.syncThemeWallpaperSelectionReliable(syncCacheKey, merged)
            }
            settingsManager.mainScreenWallpaperSelectionByPageFlow.first { stored ->
                patches.all { (key, fileName) ->
                    stored.fileNameFor(key.first, key.second) == fileName
                }
            }
            patches.keys.forEach { pendingWallpaperPatches.remove(it) }
            pendingWallpaperPatchesFlow.value = pendingWallpaperPatches.toMap()
        }
    }

    override fun saveMainScreenWallpaperCrop(crop: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenWallpaperCrop(crop)
        }
    }

    val launcherAppIconRevision = settingsManager.launcherAppIconRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val tileBackgroundImageRevision = settingsManager.tileBackgroundImageRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val panelBackgroundImageRevision = settingsManager.panelBackgroundImageRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val httpRequestIconRevision = settingsManager.httpRequestIconRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val uiIconRevision = settingsManager.uiIconRevisionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0,
        )

    val uiIconPreserveColors = settingsManager.uiIconPreserveColorsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet(),
        )

    fun setCustomLauncherAppIconFromUri(
        packageName: String,
        sourceUri: Uri?,
        onResult: (SetLauncherAppCustomIconResult) -> Unit,
    ) {
        viewModelScope.launch {
            val r = settingsManager.setCustomLauncherAppIconFromUri(packageName, sourceUri)
            onResult(r)
        }
    }

    fun clearCustomLauncherAppIcon(packageName: String) {
        viewModelScope.launch {
            settingsManager.clearCustomLauncherAppIcon(packageName)
        }
    }

    suspend fun hasCustomLauncherAppIcon(packageName: String): Boolean =
        settingsManager.hasCustomLauncherAppIcon(packageName)

    suspend fun clearSharedLauncherAppIconsFolder() {
        settingsManager.clearSharedLauncherAppIconsFolder()
    }

    fun setCustomHttpRequestIconFromUri(
        iconKey: String,
        sourceUri: Uri?,
        onResult: (SetLauncherAppCustomIconResult) -> Unit,
    ) {
        viewModelScope.launch {
            val r = settingsManager.setCustomHttpRequestIconFromUri(iconKey, sourceUri)
            onResult(r)
        }
    }

    fun clearCustomHttpRequestIcon(iconKey: String) {
        viewModelScope.launch {
            settingsManager.clearCustomHttpRequestIcon(iconKey)
        }
    }

    suspend fun hasCustomHttpRequestIcon(iconKey: String): Boolean =
        settingsManager.hasCustomHttpRequestIcon(iconKey)

    suspend fun clearSharedHttpRequestIconsFolder() {
        settingsManager.clearSharedHttpRequestIconsFolder()
    }

    fun setCustomUiIconFromUri(
        iconKey: String,
        sourceUri: Uri?,
        variant: UiIconPaths.Variant = UiIconPaths.Variant.Day,
        onResult: (SetLauncherAppCustomIconResult) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(settingsManager.setCustomUiIconFromUri(iconKey, sourceUri, variant))
        }
    }

    fun clearCustomUiIcon(iconKey: String) {
        viewModelScope.launch {
            settingsManager.clearCustomUiIcon(iconKey)
        }
    }

    fun clearCustomUiIconVariant(iconKey: String, variant: UiIconPaths.Variant) {
        viewModelScope.launch {
            settingsManager.clearCustomUiIconVariant(iconKey, variant)
        }
    }

    fun setUiIconPreserveColors(iconKey: String, enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.setUiIconPreserveColors(iconKey, enabled)
        }
    }

    suspend fun hasCustomUiIcon(iconKey: String): Boolean =
        settingsManager.hasCustomUiIcon(iconKey)

    suspend fun clearSharedUiIconsFolder() {
        settingsManager.clearSharedUiIconsFolder()
    }

    suspend fun clearSharedTileBackgroundsFolder() {
        settingsManager.clearSharedTileBackgroundsFolder()
    }

    suspend fun clearSharedScreensaverBackgroundsFolder() {
        settingsManager.clearSharedScreensaverBackgroundsFolder()
    }

    fun setTileBackgroundImageFromUri(
        panelStorageId: String,
        widgetIndex: Int,
        darkTheme: Boolean,
        sourceUri: Uri?,
        onResult: (SetTileBackgroundImageResult, String?) -> Unit,
    ) {
        viewModelScope.launch {
            val (r, path) = settingsManager.setTileBackgroundImageFromUri(
                panelStorageId = panelStorageId,
                widgetIndex = widgetIndex,
                darkTheme = darkTheme,
                sourceUri = sourceUri,
            )
            onResult(r, path)
        }
    }

    fun setPanelBackgroundImageFromUri(
        panelStorageId: String,
        darkTheme: Boolean,
        sourceUri: Uri?,
        onResult: (SetTileBackgroundImageResult, String?) -> Unit,
    ) {
        viewModelScope.launch {
            val (r, path) = settingsManager.setPanelBackgroundImageFromUri(
                panelStorageId = panelStorageId,
                darkTheme = darkTheme,
                sourceUri = sourceUri,
            )
            onResult(r, path)
        }
    }

    fun setScreensaverBackgroundImageFromUri(
        panelStorageId: String,
        widgetIndex: Int,
        sourceUri: Uri?,
        onResult: (SetTileBackgroundImageResult, String?) -> Unit,
    ) {
        viewModelScope.launch {
            val (r, path) = settingsManager.setScreensaverBackgroundImageFromUri(
                panelStorageId = panelStorageId,
                widgetIndex = widgetIndex,
                sourceUri = sourceUri,
            )
            onResult(r, path)
        }
    }

    override fun saveMainScreenDashboardWidgets(
        panelId: String,
        config: List<FloatingDashboardWidgetConfig>,
        wholePanelFromWidgetDialog: MainScreenWholePanelFieldsForWidgetDialogSave?
    ) {
        viewModelScope.launch {
            applyMainScreenPanelUpdate(panelId) { cur ->
                mergeMainScreenPanelForWidgetDialogSave(cur, config, wholePanelFromWidgetDialog)
            }
        }
    }

    override fun saveMainScreenPanelLayout(
        panelId: String,
        relX: Float,
        relY: Float,
        relWidth: Float,
        relHeight: Float
    ) {
        updateMainScreenPanel(panelId) {
            it.copy(
                relX = relX.coerceIn(0f, 1f),
                relY = relY.coerceIn(0f, 1f),
                relWidth = relWidth.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f),
                relHeight = relHeight.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f)
            )
        }
    }

    override fun addMainScreenDashboard(defaultName: String, pageNumber: Int?) {
        viewModelScope.launch {
            val base = mainScreenDashboards.value.toMutableList()
            val newId = "main-screen-" + java.util.UUID.randomUUID().toString().take(8)
            val resolvedPage = pageNumber ?: liveMainScreenCurrentPage.value
            val newPanel = createDefaultMainScreenPanel(newId, defaultName, resolvedPage)
            base.add(newPanel)
            settingsManager.saveMainScreenDashboards(base)
            selectedMainScreenPanelIdState.value = newId
        }
    }

    /** Removes a main-screen panel immediately (e.g. from the widget dialog). */
    override fun deleteMainScreenDashboard(panelId: String) {
        viewModelScope.launch {
            val remaining = mainScreenDashboards.value.toMutableList()
            val idx = remaining.indexOfFirst { it.id == panelId }
            if (idx < 0) return@launch
            remaining.removeAt(idx)
            settingsManager.saveMainScreenDashboards(remaining)
            if (selectedMainScreenPanelIdState.value == panelId) {
                selectedMainScreenPanelIdState.value =
                    remaining.firstOrNull()?.id ?: DEFAULT_MAIN_SCREEN_PANEL_ID
            }
        }
    }

    /** Same delayed delete as floating panels when removing from settings. */
    override fun deleteMainScreenPanelFromSettings(panelId: String) {
        viewModelScope.launch {
            if (_mainScreenPanelDeleteInProgressId.value != null) return@launch
            val base = mainScreenDashboards.value
            val panelConfig = base.firstOrNull { it.id == panelId } ?: return@launch
            val wasAlreadyOff = !panelConfig.enabled
            _mainScreenPanelDeleteInProgressId.value = panelId
            try {
                if (!wasAlreadyOff) {
                    applyMainScreenPanelUpdate(panelId) { it.copy(enabled = false) }
                }
                delay(if (wasAlreadyOff) 1000 else 2000)
                val remaining = mainScreenDashboards.value.toMutableList()
                val idx = remaining.indexOfFirst { it.id == panelId }
                if (idx < 0) return@launch
                remaining.removeAt(idx)
                settingsManager.saveMainScreenDashboards(remaining)
                if (selectedMainScreenPanelIdState.value == panelId) {
                    selectedMainScreenPanelIdState.value =
                        remaining.firstOrNull()?.id ?: DEFAULT_MAIN_SCREEN_PANEL_ID
                }
            } finally {
                _mainScreenPanelDeleteInProgressId.value = null
            }
        }
    }

    override fun saveMainScreenPanelSetting(enabled: Boolean) {
        updateSelectedMainScreenPanel { it.copy(enabled = enabled) }
    }

    override fun saveMainScreenPanelClickAction(enabled: Boolean, panelId: String?) {
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
            { it.copy(clickAction = enabled) }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelShowTboxDisconnectIndicator(
        enabled: Boolean,
        panelId: String?
    ) {
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
            { it.copy(showTboxDisconnectIndicator = enabled) }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelRows(rows: Int, panelId: String?) {
        if (rows !in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) return
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
            { it.copy(rows = rows) }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelCols(cols: Int, panelId: String?) {
        if (cols !in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) return
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
            { it.copy(cols = cols) }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelGridSpacingDp(spacingDp: Int, panelId: String?) {
        val normalized = normalizePanelGridSpacingDp(spacingDp)
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
            { it.copy(gridSpacingDp = normalized) }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelBackgroundStyle(
        backgroundColorLight: Int?,
        backgroundColorDark: Int?,
        backgroundImageRelPathLight: String?,
        backgroundImageRelPathDark: String?,
        panelShape: Int,
        panelId: String?,
    ) {
        val update: (MainScreenPanelConfig) -> MainScreenPanelConfig = {
            it.copy(
                panelBackgroundColorLight = backgroundColorLight,
                panelBackgroundColorDark = backgroundColorDark,
                panelBackgroundImageRelPathLight = backgroundImageRelPathLight
                    ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
                panelBackgroundImageRelPathDark = backgroundImageRelPathDark
                    ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
                panelShape = normalizePanelShape(panelShape),
            )
        }
        if (panelId != null) {
            updateMainScreenPanel(panelId, update)
        } else {
            updateSelectedMainScreenPanel(update)
        }
    }

    override fun saveMainScreenPanelsLayoutSnapDp(snapDp: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenPanelsLayoutSnapDp(snapDp)
        }
    }

    override fun saveMainScreenPanelsLayoutSnapEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenPanelsLayoutSnapEnabled(enabled)
        }
    }

    override fun saveMainScreenPanelsLiveEditEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenPanelsLiveEditEnabled(enabled)
        }
    }

    override fun saveMainScreenShowLayoutGrid(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveMainScreenShowLayoutGrid(enabled)
        }
    }

    fun saveMainScreenPanelRelXPercent(percent: Int) {
        updateSelectedMainScreenPanel {
            it.copy(relX = (percent.coerceIn(0, 100)) / 100f)
        }
    }

    fun saveMainScreenPanelRelYPercent(percent: Int) {
        updateSelectedMainScreenPanel {
            it.copy(relY = (percent.coerceIn(0, 100)) / 100f)
        }
    }

    fun saveMainScreenPanelRelWidthPercent(percent: Int) {
        updateSelectedMainScreenPanel {
            it.copy(relWidth = (percent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100)) / 100f)
        }
    }

    fun saveMainScreenPanelRelHeightPercent(percent: Int) {
        updateSelectedMainScreenPanel {
            it.copy(relHeight = (percent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100)) / 100f)
        }
    }

    override fun saveSelectedMainScreenPanelRelLayoutPercent(
        xPercent: Int,
        yPercent: Int,
        widthPercent: Int,
        heightPercent: Int,
    ) {
        updateSelectedMainScreenPanel {
            it.copy(
                relX = (xPercent.coerceIn(0, 100)) / 100f,
                relY = (yPercent.coerceIn(0, 100)) / 100f,
                relWidth = (widthPercent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100)) / 100f,
                relHeight = (heightPercent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100)) / 100f,
            )
        }
    }

    override fun saveMainScreenPanelName(panelId: String, name: String) {
        updateMainScreenPanel(panelId) { it.copy(name = name) }
    }

    fun saveFloatingDashboardSetting(enabled: Boolean) {
        updateSelectedFloatingDashboard { it.copy(enabled = enabled) }
    }

    fun saveFloatingDashboardWidgets(
        panelId: String,
        config: List<FloatingDashboardWidgetConfig>,
        wholePanelFromWidgetDialog: FloatingWholePanelFieldsForWidgetDialogSave? = null
    ) {
        viewModelScope.launch {
            applyFloatingDashboardUpdate(panelId) { cur ->
                mergeFloatingDashboardForWidgetDialogSave(cur, config, wholePanelFromWidgetDialog)
            }
        }
    }

    fun saveFloatingDashboardRows(rows: Int, panelId: String? = null) {
        if (rows !in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) return
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig =
            { it.copy(rows = rows) }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingDashboardCols(cols: Int, panelId: String? = null) {
        if (cols !in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) return
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig =
            { it.copy(cols = cols) }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingDashboardGridSpacingDp(spacingDp: Int, panelId: String? = null) {
        val normalized = normalizePanelGridSpacingDp(spacingDp)
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig =
            { it.copy(gridSpacingDp = normalized) }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingDashboardBackgroundStyle(
        backgroundColorLight: Int?,
        backgroundColorDark: Int?,
        backgroundImageRelPathLight: String?,
        backgroundImageRelPathDark: String?,
        panelShape: Int,
        panelId: String? = null,
    ) {
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig = {
            it.copy(
                panelBackgroundColorLight = backgroundColorLight,
                panelBackgroundColorDark = backgroundColorDark,
                panelBackgroundImageRelPathLight = backgroundImageRelPathLight
                    ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
                panelBackgroundImageRelPathDark = backgroundImageRelPathDark
                    ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
                panelShape = normalizePanelShape(panelShape),
            )
        }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingPanelsLayoutSnapDp(snapDp: Int) {
        viewModelScope.launch {
            settingsManager.saveFloatingPanelsLayoutSnapDp(snapDp)
        }
    }

    fun saveFloatingPanelsAllowBeyondScreen(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveFloatingPanelsAllowBeyondScreen(enabled)
        }
    }

    fun saveFloatingPanelsLiveEditEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveFloatingPanelsLiveEditEnabled(enabled)
        }
    }

    fun saveFloatingPanelsAboveSystemBars(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveFloatingPanelsAboveSystemBars(enabled)
        }
    }

    fun saveFloatingPanelsShowOnServiceStartDelaySeconds(delaySeconds: Int) {
        viewModelScope.launch {
            settingsManager.saveFloatingPanelsShowOnServiceStartDelaySeconds(delaySeconds)
        }
    }

    fun saveFloatingDashboardWidth(width: Int) {
        updateSelectedFloatingDashboard { it.copy(width = width) }
    }

    fun saveFloatingDashboardHeight(height: Int) {
        updateSelectedFloatingDashboard { it.copy(height = height) }
    }

    fun saveFloatingDashboardSize(panelId: String, width: Int, height: Int) {
        updateFloatingDashboard(panelId) { it.copy(width = width, height = height) }
    }

    fun saveFloatingDashboardStartX(x: Int) {
        updateSelectedFloatingDashboard { it.copy(startX = x) }
    }

    fun saveFloatingDashboardStartY(y: Int) {
        updateSelectedFloatingDashboard { it.copy(startY = y) }
    }

    fun saveSelectedFloatingDashboardGeometry(
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
    ) {
        val origin = clampFloatingPanelOrigin(
            x = startX,
            y = startY,
            allowBeyondScreen = floatingPanelsAllowBeyondScreen.value,
        )
        updateSelectedFloatingDashboard {
            it.copy(
                width = width.coerceAtLeast(MIN_FLOATING_PANEL_SIZE_PX),
                height = height.coerceAtLeast(MIN_FLOATING_PANEL_SIZE_PX),
                startX = origin.x,
                startY = origin.y,
            )
        }
    }

    fun saveFloatingDashboardPosition(panelId: String, x: Int, y: Int) {
        updateFloatingDashboard(panelId) { it.copy(startX = x, startY = y) }
    }

    fun saveFloatingDashboardClickAction(enabled: Boolean, panelId: String? = null) {
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig =
            { it.copy(clickAction = enabled) }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingDashboardShowTboxDisconnectIndicator(
        enabled: Boolean,
        panelId: String? = null
    ) {
        val update: (FloatingDashboardConfig) -> FloatingDashboardConfig =
            { it.copy(showTboxDisconnectIndicator = enabled) }
        if (panelId != null) {
            updateFloatingDashboard(panelId, update)
        } else {
            updateSelectedFloatingDashboard(update)
        }
    }

    fun saveFloatingDashboardName(panelId: String, name: String) {
        updateFloatingDashboard(panelId) { it.copy(name = name) }
    }

    fun addFloatingDashboard(defaultName: String) {
        viewModelScope.launch {
            val base = floatingDashboards.value.toMutableList()
            val newId = "floating-" + java.util.UUID.randomUUID().toString().take(8)
            val newPanel = createDefaultFloatingDashboard(newId, defaultName)
            base.add(newPanel)
            settingsManager.saveFloatingDashboards(base)
            selectedFloatingDashboardIdState.value = newId
        }
    }

    fun deleteFloatingDashboard(panelId: String) {
        viewModelScope.launch {
            if (_floatingPanelDeleteInProgressId.value != null) return@launch
            val base = floatingDashboards.value
            val panelConfig = base.firstOrNull { it.id == panelId } ?: return@launch
            val wasAlreadyOff = !panelConfig.enabled
            _floatingPanelDeleteInProgressId.value = panelId
            try {
                if (!wasAlreadyOff) {
                    applyFloatingDashboardUpdate(panelId) { it.copy(enabled = false) }
                }
                delay(if (wasAlreadyOff) 1000 else 2000)
                val remaining = floatingDashboards.value.toMutableList()
                val idx = remaining.indexOfFirst { it.id == panelId }
                if (idx < 0) return@launch
                remaining.removeAt(idx)
                settingsManager.saveFloatingDashboards(remaining)
                if (selectedFloatingDashboardIdState.value == panelId) {
                    selectedFloatingDashboardIdState.value =
                        remaining.firstOrNull()?.id ?: DEFAULT_FLOATING_DASHBOARD_ID
                }
            } finally {
                _floatingPanelDeleteInProgressId.value = null
            }
        }
    }

    fun saveFloatingDashboards(configs: List<FloatingDashboardConfig>) {
        viewModelScope.launch {
            settingsManager.saveFloatingDashboards(configs)
        }
    }

    override fun saveMainScreenDashboards(configs: List<MainScreenPanelConfig>) {
        viewModelScope.launch {
            settingsManager.saveMainScreenDashboards(configs)
        }
    }

    fun saveUsageStatsFloatingOverlayRules(
        hideWatchPackages: Set<String>,
        hidePanelIds: Set<String>,
        showWatchPackages: Set<String>,
        showPanelIds: Set<String>,
    ) {
        viewModelScope.launch {
            settingsManager.saveUsageStatsFloatingOverlayRules(
                hideWatchPackages,
                hidePanelIds,
                showWatchPackages,
                showPanelIds,
            )
        }
    }

    fun setAppListPackageHidden(packageName: String, hidden: Boolean) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        viewModelScope.launch {
            val current = appListHiddenPackages.value
            val updated = if (hidden) current + pkg else current - pkg
            settingsManager.saveAppListHiddenPackages(updated)
        }
    }

    fun saveDashboardWidgets(config: List<FloatingDashboardWidgetConfig>) {
        latestDashboardWidgetsConfig = config
        viewModelScope.launch {
            settingsManager.saveDashboardWidgets(config)
        }
    }

    fun saveDashboardMediaSelectedPlayer(
        widgetIndex: Int,
        widgetCount: Int,
        selectedPackage: String
    ) {
        val normalizedConfigs = normalizeWidgetConfigs(
            configs = latestDashboardWidgetsConfig,
            widgetCount = widgetCount
        ).toMutableList()
        val currentConfig = normalizedConfigs.getOrNull(widgetIndex) ?: return
        if (!isMusicWidgetDataKey(currentConfig.dataKey)) return
        if (currentConfig.mediaSelectedPlayer == selectedPackage) return

        normalizedConfigs[widgetIndex] = currentConfig.copy(
            mediaSelectedPlayer = selectedPackage
        )
        saveDashboardWidgets(normalizedConfigs)
    }

    fun saveDashboardSeatHeatVentSelectedVariant(
        widgetIndex: Int,
        widgetCount: Int,
        selectedVariant: Int
    ) {
        val normalizedConfigs = normalizeWidgetConfigs(
            configs = latestDashboardWidgetsConfig,
            widgetCount = widgetCount
        ).toMutableList()
        val currentConfig = normalizedConfigs.getOrNull(widgetIndex) ?: return
        if (!isSeatHeatVentSingleWidgetDataKey(currentConfig.dataKey)) return
        val coerced = selectedVariant.coerceIn(0, 1)
        if (currentConfig.selectedVariant == coerced) return

        normalizedConfigs[widgetIndex] = currentConfig.copy(
            selectedVariant = coerced
        )
        saveDashboardWidgets(normalizedConfigs)
    }

    fun saveDashboardRows(config: Int) {
        if (config in 1..SettingsManager.MAIN_TAB_DASHBOARD_MAX_GRID_DIMENSION) {
            viewModelScope.launch {
                settingsManager.saveDashboardRows(config)
            }
        }
    }

    fun saveDashboardCols(config: Int) {
        if (config in 1..SettingsManager.MAIN_TAB_DASHBOARD_MAX_GRID_DIMENSION) {
            viewModelScope.launch {
                settingsManager.saveDashboardCols(config)
            }
        }
    }

    fun saveDashboardChart(config: Boolean) {
        viewModelScope.launch {
            settingsManager.saveDashboardChart(config)
        }
    }

    fun saveDashboardGridSpacingDp(config: Int) {
        viewModelScope.launch {
            settingsManager.saveDashboardGridSpacingDp(config)
        }
    }

    fun saveCanDataSaveCount(config: Int) {
        viewModelScope.launch {
            settingsManager.saveCanDataSaveCount(config)
        }
    }

    fun saveFuelTankLiters(liters: Int) {
        viewModelScope.launch {
            settingsManager.saveFuelTankLiters(liters)
        }
    }

    fun saveSpeedLimiterTargetKmh(kmh: Int) {
        viewModelScope.launch {
            settingsManager.saveSpeedLimiterTargetKmh(kmh)
        }
    }

    fun saveFuelPriceFuelId(fuelTypeId: Int) {
        viewModelScope.launch {
            settingsManager.saveFuelPriceFuelId(fuelTypeId)
        }
    }

    fun saveSplitTripTimeMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsManager.saveSplitTripTimeMinutes(minutes)
        }
    }

    fun saveTrackRefuels(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveTrackRefuelsSetting(enabled)
        }
    }

    fun saveWheelPressurePersistAcrossStops(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveWheelPressurePersistAcrossStopsSetting(enabled)
        }
    }

    fun saveUiClickSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveUiClickSoundsSetting(enabled)
        }
    }

    fun saveNewYearGreetingEnabled(enabled: Boolean) {
        val season = NewYearGreetingPolicy.seasonYear(LocalDate.now())
        viewModelScope.launch {
            settingsManager.saveNewYearGreetingEnabled(enabled, season)
        }
    }

    fun saveFollowSystemDayNight(enabled: Boolean) {
        viewModelScope.launch {
            val freezeTheme = if (!enabled) TboxRepository.currentTheme.value else null
            settingsManager.saveFollowSystemDayNightSetting(enabled, freezeTheme)
        }
    }

    fun saveUpdateCheckEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveUpdateCheckEnabledSetting(enabled)
        }
    }

    fun saveAppFontFamilyId(fontFamilyId: Int) {
        viewModelScope.launch {
            settingsManager.saveAppFontFamilyId(fontFamilyId)
        }
    }

    fun saveAppTextSizeScales(scales: TboxTextSizeScales) {
        viewModelScope.launch {
            settingsManager.saveAppTextSizeScales(scales)
        }
    }

    fun saveHeadUnitCanMode(mode: HeadUnitCanMode) {
        viewModelScope.launch {
            settingsManager.saveHeadUnitCanModeByUser(mode)
        }
    }

    fun saveCruiseControlType(type: GlobalCruiseControlType) {
        viewModelScope.launch {
            settingsManager.saveCruiseControlType(type)
        }
    }

    fun saveClimateControlType(type: ClimateControlType) {
        viewModelScope.launch {
            settingsManager.saveClimateControlType(type)
        }
    }

    fun saveLaunchMainInStockAppWindow(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveLaunchMainInStockAppWindow(enabled)
        }
    }

    fun saveLaunchMainDclMode(mode: MainDclLaunchMode) {
        viewModelScope.launch {
            settingsManager.saveLaunchMainDclMode(mode)
        }
    }

    fun saveDclLauncherEnvironmentEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveDclLauncherEnvironmentEnabled(enabled)
        }
    }

    /**
     * Remaps freeform / VD / stock app-shortcut tiles (main + floating + legacy dashboard)
     * and automation [vad.dashing.tbox.automation.AutomationAction.LaunchApplication] actions
     * to «Обычный». Callback runs on the main thread with remap counts.
     */
    fun bulkConvertLaunchModesToDclOrdinary(
        onDone: (shortcuts: Int, automations: Int) -> Unit,
    ) {
        viewModelScope.launch {
            val appContext = requireNotNull(AppContextHolder.appContextOrNull)
            val dashboard = settingsManager.dashboardWidgetsFlow.first()
            val mainPanels = settingsManager.mainScreenDashboardsFlow.first()
            val floating = settingsManager.floatingDashboardsFlow.first()
            val store = vad.dashing.tbox.automation.AutomationStore(appContext)
            val snapshot = store.snapshots.first()
            val result = vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting.applyBulkRemap(
                dashboardWidgets = dashboard,
                mainScreenPanels = mainPanels,
                floatingPanels = floating,
                document = snapshot.document,
            )
            if (result.shortcutCount > 0) {
                settingsManager.saveDashboardWidgets(result.dashboardWidgets)
                settingsManager.saveMainScreenDashboards(result.mainScreenPanels)
                settingsManager.saveFloatingDashboards(result.floatingPanels)
            }
            var floatingScreenCount = 0
            settingsManager.updateFloatingScreens { screens ->
                floatingScreenCount = 0
                FloatingScreens.mapPanels(screens) { panels ->
                    val (next, count) =
                        DclLauncherEnvironmentRouting.remapMainScreenPanelsToOrdinary(panels)
                    floatingScreenCount += count
                    next
                }
            }
            if (result.automationActionCount > 0) {
                store.save(result.document)
            }
            onDone(result.shortcutCount + floatingScreenCount, result.automationActionCount)
        }
    }

    suspend fun previewDclBulkConvertCounts():
        vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting.BulkRemapPreview {
        val appContext = requireNotNull(AppContextHolder.appContextOrNull)
        val dashboard = settingsManager.dashboardWidgetsFlow.first()
        val mainPanels = settingsManager.allScreenPanelsFlow.first()
        val floating = settingsManager.floatingDashboardsFlow.first()
        val store = vad.dashing.tbox.automation.AutomationStore(appContext)
        val snapshot = store.snapshots.first()
        return vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting.previewBulkRemap(
            dashboardWidgets = dashboard,
            mainScreenPanels = mainPanels,
            floatingPanels = floating,
            document = snapshot.document,
        )
    }

    fun saveHuCaCertsAutoInstall(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveHuCaCertsAutoInstall(enabled)
        }
    }

    fun saveHuAppNetworkAutoOpen(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveHuAppNetworkAutoOpen(enabled)
        }
    }

    fun saveHuDspMode(mode: Int) {
        viewModelScope.launch {
            settingsManager.saveHuDspMode(mode)
        }
    }

    fun saveHuDspAutoApply(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveHuDspAutoApply(enabled)
        }
    }

    fun saveHuUsbAudioAutoApply(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveHuUsbAudioAutoApply(enabled)
        }
    }

    fun saveAppDexoptAuto(enabled: Boolean) {
        viewModelScope.launch {
            settingsManager.saveAppDexoptAuto(enabled)
        }
    }

    override fun saveMainScreenPageCount(pageCount: Int) {
        viewModelScope.launch {
            settingsManager.saveMainScreenPageCount(pageCount)
            val normalized = PagingStateNormalizer.normalizePageCount(pageCount)
            liveMainScreenCurrentPage.value = PagingStateNormalizer.normalizeCurrentPage(
                liveMainScreenCurrentPage.value,
                normalized,
            )
            liveMainScreenWindowModeCurrentPage.value =
                liveMainScreenWindowModeCurrentPage.value?.let {
                    PagingStateNormalizer.normalizeCurrentPage(it, normalized)
                }
        }
    }

    override fun scheduleSaveMainScreenCurrentPage(page: Int, windowMode: Boolean) {
        if (settingsManager.themeActivationInProgressFlow.value) return
        if (windowMode) {
            liveMainScreenWindowModeCurrentPage.value = page
            pendingWindowModeCurrentPage = page
            saveWindowModeCurrentPageJob?.cancel()
            saveWindowModeCurrentPageJob = viewModelScope.launch {
                delay(MAIN_SCREEN_CURRENT_PAGE_SAVE_DEBOUNCE_MS)
                flushMainScreenCurrentPageInternal(windowMode = true)
            }
            return
        }
        liveMainScreenCurrentPage.value = page
        pendingCurrentPage = page
        saveCurrentPageJob?.cancel()
        saveCurrentPageJob = viewModelScope.launch {
            delay(MAIN_SCREEN_CURRENT_PAGE_SAVE_DEBOUNCE_MS)
            flushMainScreenCurrentPageInternal()
        }
    }

    /**
     * Normalizes a launcher-requested overlay page, then invokes [onApplied].
     *
     * This is a transient freeform-session pin, so it deliberately does not overwrite
     * DataStore or the active theme's `currentPageWindowMode`. Theme/drive-mode activation may
     * keep updating that underlying default while the session pin remains visible.
     */
    fun applyLauncherFreeformOverlayPage(page: Int, onApplied: (Int) -> Unit) {
        viewModelScope.launch {
            val pageCount = settingsManager.mainScreenPageCountFlow.first()
            val normalized = PagingStateNormalizer.normalizeCurrentPage(page, pageCount)
            onApplied(normalized)
        }
    }

    override fun flushMainScreenCurrentPage(windowMode: Boolean) {
        if (windowMode) {
            saveWindowModeCurrentPageJob?.cancel()
            saveWindowModeCurrentPageJob = null
        } else {
            saveCurrentPageJob?.cancel()
            saveCurrentPageJob = null
        }
        val toSave = if (windowMode) pendingWindowModeCurrentPage else pendingCurrentPage
        if (toSave != null) {
            if (windowMode) {
                liveMainScreenWindowModeCurrentPage.value = toSave
            } else {
                liveMainScreenCurrentPage.value = toSave
            }
        }
        viewModelScope.launch {
            flushMainScreenCurrentPageInternal(windowMode)
        }
    }

    private suspend fun flushMainScreenCurrentPageInternal(windowMode: Boolean = false) {
        currentPageFlushMutex.withLock {
            val pending = if (windowMode) pendingWindowModeCurrentPage else pendingCurrentPage
            if (pending == null) return
            if (settingsManager.themeActivationInProgressFlow.value) return
            val toSave = pending
            val syncCacheKey = settingsManager.activeThemeUriFlow.first().trim()
            if (windowMode) {
                pendingWindowModeCurrentPage = null
                settingsManager.saveMainScreenWindowModeCurrentPage(toSave)
            } else {
                pendingCurrentPage = null
                settingsManager.saveMainScreenCurrentPage(toSave)
            }
            if (settingsManager.activeThemeUriFlow.first().trim() != syncCacheKey) return
            if (ThemeCacheKeys.isLikelyCacheKey(syncCacheKey)) {
                if (windowMode) {
                    settingsManager.syncThemeWindowModeCurrentPage(syncCacheKey, toSave)
                } else {
                    settingsManager.syncThemeCurrentPage(syncCacheKey, toSave)
                }
            }
        }
    }

    override fun saveMainScreenPagePrevButton(position: MainScreenPagePrevButtonPosition) {
        viewModelScope.launch { settingsManager.saveMainScreenPagePrevButton(position) }
    }

    override fun saveMainScreenPageNextButton(position: MainScreenPageNextButtonPosition) {
        viewModelScope.launch { settingsManager.saveMainScreenPageNextButton(position) }
    }

    override fun saveMainScreenPanelPageNumber(pageNumber: Int, panelId: String?) {
        viewModelScope.launch {
            val pageCount = settingsManager.mainScreenPageCountFlow.first()
            val normalized = PagingStateNormalizer.normalizePanelPageNumber(pageNumber, pageCount)
            val update: (MainScreenPanelConfig) -> MainScreenPanelConfig =
                { it.copy(pageNumber = normalized) }
            if (panelId != null) {
                updateMainScreenPanel(panelId, update)
            } else {
                updateSelectedMainScreenPanel(update)
            }
        }
    }

    data class ThemeExportResult(
        val savedPath: String,
    )

    suspend fun exportThemeBundleToDownloads(
        context: Context,
        applyTargets: Set<ThemeApplyTarget>,
        baseName: String,
    ): Result<ThemeExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = ThemeBundleExport.downloadsThemeExportFile(baseName)
            ThemeBundleExport.exportBundleToFile(context, settingsManager, applyTargets, dest)
            ThemeExportResult(savedPath = dest.absolutePath)
        }
    }

    suspend fun exportThemeBundle(
        context: Context,
        output: java.io.OutputStream,
        applyTargets: Set<ThemeApplyTarget>,
    ) {
        ThemeBundleExport.exportBundle(context, settingsManager, applyTargets, output)
    }

    suspend fun applyThemeFromUri(
        context: Context,
        uriString: String,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<ThemeApply.ApplyResult> {
        return ThemeApply.applyFromUri(context, settingsManager, this, uriString, applyTargets)
    }

    suspend fun applyThemeBytes(
        context: Context,
        bytes: ByteArray,
        themeUri: String,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<ThemeApply.ApplyResult> {
        return ThemeApply.applyBytes(context, settingsManager, this, bytes, themeUri, applyTargets)
    }

    suspend fun assignDriveModeTheme(
        context: Context,
        rawValue: Int,
        sourceUri: String,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<Unit> {
        return runCatching {
            ThemeApply.materializeDriveModeThemeFromUri(
                context = context,
                settingsManager = settingsManager,
                rawValue = rawValue,
                sourceUri = sourceUri,
                applyTargets = applyTargets,
            ).getOrThrow()
            settingsManager.saveDriveModeThemePath(rawValue, sourceUri)
        }
    }

    fun saveDriveModeThemePath(rawValue: Int, uri: String) {
        viewModelScope.launch { settingsManager.saveDriveModeThemePath(rawValue, uri) }
    }

    fun clearDriveModeThemePath(rawValue: Int) {
        viewModelScope.launch { settingsManager.saveDriveModeThemePath(rawValue, "") }
    }

    fun clearActiveThemeSelection() {
        viewModelScope.launch {
            settingsManager.clearActiveTheme()
            settingsManager.bumpLauncherAppIconRevision()
            settingsManager.bumpHttpRequestIconRevision()
            settingsManager.bumpUiIconRevision()
            settingsManager.bumpTileBackgroundImageRevision()
            settingsManager.bumpPanelBackgroundImageRevision()
        }
    }

    suspend fun clearThemeStorage(context: Context) {
        val activeKey = settingsManager.activeThemeUriFlow.first().trim()
            .takeIf { ThemeCacheKeys.isLikelyCacheKey(it) && ThemeMaterialization.isMaterialized(context, it) }
        ThemeMaterialization.clearThemeCachesExcept(
            context = context,
            settingsManager = settingsManager,
            keepCacheKey = activeKey,
        )
        settingsManager.clearDriveModeThemePaths()
    }

    suspend fun formatActiveThemeRuntimeJsonDebugText(context: Context): String {
        return ThemeMaterialization.formatRuntimeJsonDebugText(
            context = context,
            cacheKeyRaw = settingsManager.activeThemeUriFlow.first(),
            dataStoreSelections = settingsManager.mainScreenWallpaperSelectionsSnapshot(),
        )
    }

    suspend fun validateThemeSettings(context: Context) {
        ThemeSettingsValidator.validateOnStartup(context, settingsManager)
    }

    override fun onCleared() {
        if (ThemeActivationCoordinator.preThemeActivationFlush === preThemeActivationFlushHook) {
            ThemeActivationCoordinator.preThemeActivationFlush = null
        }
        super.onCleared()
    }
}

class SettingsViewModelFactory(
    private val settingsManager: SettingsManager,
    private val ownsThemeFlushHook: Boolean = true,
) :
    ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return SettingsViewModel(settingsManager, ownsThemeFlushHook) as T
        }
        throw IllegalArgumentException("Unknown Settings ViewModel class")
    }
}
