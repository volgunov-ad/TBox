package vad.dashing.tbox.ui

import vad.dashing.tbox.FLOATING_SCREEN_WIDGET_DATA_KEY
import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.backgroundServiceIntent
import android.appwidget.AppWidgetHost
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.R
import vad.dashing.tbox.boardVoltageFromHeadUnit
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.DashboardManager
import vad.dashing.tbox.DashboardWidget
import vad.dashing.tbox.FloatingDashboardWidgetConfig
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.ACC_CRUISE_WIDGET_DATA_KEY
import vad.dashing.tbox.CRUISE_STATUS_WIDGET_DATA_KEY
import vad.dashing.tbox.VehicleFeatureSettings
import vad.dashing.tbox.ACTIVE_TRIP_WIDGET_CUSTOM_DATA_KEY
import vad.dashing.tbox.ACTIVE_TRIP_WIDGET_DATA_KEY
import vad.dashing.tbox.ACTIVE_TRIP_WIDGET_MINI_DATA_KEY
import vad.dashing.tbox.ACTIVE_TRIP_WIDGET_SIMPLE_DATA_KEY
import vad.dashing.tbox.TRIP_METRIC_WIDGET_DATA_KEY
import vad.dashing.tbox.OBD_METRIC_WIDGET_DATA_KEY
import vad.dashing.tbox.GEOPOSITION_DATA_WIDGET_DATA_KEY
import vad.dashing.tbox.ROAD_MATCH_MAP_WIDGET_DATA_KEY
import vad.dashing.tbox.MOCK_LOCATION_MODE_WIDGET_DATA_KEY
import vad.dashing.tbox.GNSS_DEBUG_WIDGET_DATA_KEY
import vad.dashing.tbox.TRIP_WIDGET_SOURCE_PERSISTENT
import vad.dashing.tbox.normalizeTripWidgetSource
import vad.dashing.tbox.AVERAGE_FUEL_CONSUMPTION_WIDGET_DATA_KEY
import vad.dashing.tbox.AVG_FUEL_CONSUMPTION_SOURCE_CURRENT_TRIP
import vad.dashing.tbox.AVG_FUEL_CONSUMPTION_SOURCE_DAILY_TRIP
import vad.dashing.tbox.normalizeAvgFuelConsumptionSource
import vad.dashing.tbox.FUEL_LEVEL_LITERS_WIDGET_DATA_KEY
import vad.dashing.tbox.FUEL_LEVEL_LITERS_ACTUAL_WIDGET_DATA_KEY
import vad.dashing.tbox.FUEL_LITERS_DISPLAY_TO_FULL
import vad.dashing.tbox.normalizeFuelLitersDisplayMode
import vad.dashing.tbox.trip.TripRepository
import vad.dashing.tbox.APP_LAUNCHER_WIDGET_DATA_KEY
import vad.dashing.tbox.APP_LIST_WIDGET_DATA_KEY
import vad.dashing.tbox.ANDROID_NAV_BACK_WIDGET_DATA_KEY
import vad.dashing.tbox.ANDROID_NAV_HOME_WIDGET_DATA_KEY
import vad.dashing.tbox.AMBIENT_EFFECT_WIDGET_DATA_KEY
import vad.dashing.tbox.AmbientEffectOverlayController
import vad.dashing.tbox.ambientEffectTileIsActive
import vad.dashing.tbox.ambientEffectTileSourceKey
import vad.dashing.tbox.SCREENSAVER_WIDGET_DATA_KEY
import vad.dashing.tbox.EMPTY_TILE_WIDGET_DATA_KEY
import vad.dashing.tbox.EspRelayWidgetMode
import vad.dashing.tbox.esp.ESP_BLE_RELAY_UNSET_VALUE_KEY
import vad.dashing.tbox.esp.ESP_BLE_RELAY_WIDGET_DATA_KEY
import vad.dashing.tbox.esp.EspBleRelayChannel
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.esp.espBleRelayValueKey
import vad.dashing.tbox.AUTOMATION_TRIGGER_WIDGET_DATA_KEY
import vad.dashing.tbox.CAMD_KEEP_AVM_WIDGET_DATA_KEY
import vad.dashing.tbox.CAMD_RECORDER_SOS_WIDGET_DATA_KEY
import vad.dashing.tbox.CAMD_RECORDER_WIDGET_DATA_KEY
import vad.dashing.tbox.CAMD_WINDOW_WIDGET_DATA_KEY
import vad.dashing.tbox.STOCK_AVM_WIDGET_DATA_KEY
import vad.dashing.tbox.CamdWindowCrop
import vad.dashing.tbox.HTTP_REQUEST_WIDGET_DATA_KEY
import vad.dashing.tbox.normalizeCamdWindowFrameMode
import vad.dashing.tbox.HttpRequestIconPaths
import vad.dashing.tbox.PHONE_DIAL_WIDGET_DATA_KEY
import vad.dashing.tbox.HIDE_FLOATING_PANELS_WIDGET_DATA_KEY
import vad.dashing.tbox.TOGGLE_FLOATING_PANELS_ENABLED_WIDGET_DATA_KEY
import vad.dashing.tbox.FRONT_LEFT_SEAT_HEAT_VENT_SINGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.FRONT_RIGHT_SEAT_HEAT_VENT_SINGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.REAR_LEFT_SEAT_HEAT_WIDGET_DATA_KEY
import vad.dashing.tbox.REAR_RIGHT_SEAT_HEAT_WIDGET_DATA_KEY
import vad.dashing.tbox.MEDIA_VOLUME_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.MEDIA_VOLUME_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.MUSIC_BUTTONS_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.MUSIC_BUTTONS_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.MUSIC_COVER_WIDGET_DATA_KEY
import vad.dashing.tbox.MUSIC_SQUARE_WIDGET_DATA_KEY
import vad.dashing.tbox.MUSIC_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_BLOW_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_BLOW_MODE_PANEL_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HVAC_BLOW_MODE_PANEL_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.HVAC_FAN_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HVAC_FAN_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.HVAC_SYNC_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_TEMP_LEFT_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HVAC_TEMP_LEFT_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.HVAC_TEMP_RIGHT_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HVAC_TEMP_RIGHT_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.HUD_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HUD_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.HU_SCREEN_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.HU_SCREEN_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.ICM_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.ICM_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.SUNROOF_POSITION_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.SUNROOF_POSITION_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.SUNSHADE_POSITION_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.SUNSHADE_POSITION_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.TRUNK_DOOR_WIDGET_DATA_KEY
import vad.dashing.tbox.DAY_NIGHT_THEME_WIDGET_DATA_KEY
import vad.dashing.tbox.MAIN_SCREEN_PAGE_SELECTOR_WIDGET_HORIZONTAL_DATA_KEY
import vad.dashing.tbox.MAIN_SCREEN_PAGE_SELECTOR_WIDGET_VERTICAL_DATA_KEY
import vad.dashing.tbox.MIRROR_ADJUST_MODE_WIDGET_DATA_KEY
import vad.dashing.tbox.MIRROR_FOLD_WIDGET_DATA_KEY
import vad.dashing.tbox.DRIVE_MODE_WIDGET_DATA_KEY
import vad.dashing.tbox.DRIVE_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.PARKING_RADAR_WIDGET_DATA_KEY
import vad.dashing.tbox.REAR_FOG_WIDGET_DATA_KEY
import vad.dashing.tbox.HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.AVH_WIDGET_DATA_KEY
import vad.dashing.tbox.BLUETOOTH_TOGGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.WIFI_TOGGLE_WIDGET_DATA_KEY
import vad.dashing.tbox.HDC_WIDGET_DATA_KEY
import vad.dashing.tbox.ESP_OFF_WIDGET_DATA_KEY
import vad.dashing.tbox.GAS_BRAKE_WIDGET_DATA_KEY
import vad.dashing.tbox.LDW_WIDGET_DATA_KEY
import vad.dashing.tbox.LKA_WIDGET_DATA_KEY
import vad.dashing.tbox.TJA_ICA_WIDGET_DATA_KEY
import vad.dashing.tbox.HMA_WIDGET_DATA_KEY
import vad.dashing.tbox.HIGH_BEAM_WIDGET_DATA_KEY
import vad.dashing.tbox.EPB_PARK_LAMP_WIDGET_DATA_KEY
import vad.dashing.tbox.ENGINE_OIL_PRESSURE_WIDGET_DATA_KEY
import vad.dashing.tbox.BRAKE_FLUID_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_AC_MAX_WIDGET_DATA_KEY
import vad.dashing.tbox.HVAC_CUSTOM_MODE_CYCLE_WIDGET_DATA_KEY
import vad.dashing.tbox.SLA_SPEED_LIMIT_WIDGET_DATA_KEY
import vad.dashing.tbox.OSM_SPEED_LIMIT_WIDGET_DATA_KEY
import vad.dashing.tbox.SPEED_LIMITER_WIDGET_DATA_KEY
import vad.dashing.tbox.WIPER_MAINTENANCE_WIDGET_DATA_KEY
import vad.dashing.tbox.WidgetsRepository
import vad.dashing.tbox.usesDefaultControlColors

@Composable
fun DashboardWidgetRenderer(
    widget: DashboardWidget,
    widgetConfig: FloatingDashboardWidgetConfig,
    settingsViewModel: SettingsViewModel,
    tboxViewModel: TboxViewModel,
    canViewModel: CanDataViewModel,
    appDataViewModel: AppDataViewModel,
    dataProvider: DataProvider,
    dashboardManager: DashboardManager,
    dashboardChart: Boolean,
    tboxConnected: Boolean,
    restartEnabled: Boolean,
    onTripFinishAndStart: () -> Unit,
    widgetTextColor: Color,
    widgetBackgroundColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMusicSelectedPlayerChange: (String) -> Unit,
    onSeatHeatVentSelectedVariantChange: (Int) -> Unit = {},
    onRoadMatchHeadingUpChange: (Boolean) -> Unit = {},
    onHideFloatingPanelsDoubleClick: () -> Unit = {},
    onToggleFloatingPanelsEnabledDoubleClick: () -> Unit = {},
    onRestartRequested: () -> Unit,
    externalWidgetHost: AppWidgetHost? = null,
    isEditMode: Boolean = false,
    elevation: Dp = 4.dp,
    shape: Dp = 12.dp,
    enableInnerInteractions: Boolean = true,
    panelStorageId: String = "",
) {
    val launcherAppIconRevision by settingsViewModel.launcherAppIconRevision.collectAsStateWithLifecycle()
    val httpRequestIconRevision by settingsViewModel.httpRequestIconRevision.collectAsStateWithLifecycle()
    val themeActivating by settingsViewModel.themeActivationInProgress.collectAsStateWithLifecycle()
    val iconLookup = rememberLauncherAppIconLookup(settingsViewModel)
    val activeTripCustomLayout by settingsViewModel.activeTripCustomWidgetLayout.collectAsStateWithLifecycle()
    val activeTripSimpleLayout by settingsViewModel.activeTripSimpleWidgetLayout.collectAsStateWithLifecycle()
    val mapkitApiKey by settingsViewModel.mapkitApiKey.collectAsStateWithLifecycle()
    val globalCruiseType by VehicleFeatureSettings.cruiseControlTypeFlow.collectAsStateWithLifecycle()
    val titleOverride = widgetConfig.customTitle
    val valueAccuracy = widgetConfig.valueAccuracy
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()
    val voltageFromHeadUnit = widgetConfig.boardVoltageFromHeadUnit(noTboxConnect)
    val currentTheme by tboxViewModel.currentTheme.collectAsStateWithLifecycle()
    val controlAppearance = rememberResolvedControlAppearance(
        config = widgetConfig,
        currentTheme = currentTheme,
        tileTextColor = widgetTextColor,
        dataKey = widget.dataKey,
    )
    CompositionLocalProvider(
        LocalWidgetControlAppearance provides controlAppearance,
        LocalWidgetControlUsesDefaults provides widgetConfig.usesDefaultControlColors(),
    ) {
    when (widget.dataKey) {
        "netWidget" -> {
            DashboardNetWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                viewModel = tboxViewModel,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "netWidgetNew" -> {
            DashboardNetNewWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                viewModel = tboxViewModel,
                color = widgetTextColor,
                textColor = widgetTextColor,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "netWidgetColored" -> {
            DashboardNetNewWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                viewModel = tboxViewModel,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitleRes = R.string.data_title_net_widget_colored,
                iconScale = widgetConfig.iconScale
            )
        }

        WIFI_TOGGLE_WIDGET_DATA_KEY -> {
            DashboardWifiToggleWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        BLUETOOTH_TOGGLE_WIDGET_DATA_KEY -> {
            DashboardBluetoothToggleWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        "locWidget" -> {
            val context = LocalContext.current
            var rebootGuardUntilMs by remember { mutableLongStateOf(0L) }
            DashboardLocWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    val now = System.currentTimeMillis()
                    if (now >= rebootGuardUntilMs) {
                        rebootGuardUntilMs = now + 3_000L
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_GNSS_MODULE_REBOOT
                            },
                        )
                    }
                },
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        GEOPOSITION_DATA_WIDGET_DATA_KEY -> {
            DashboardGeopositionDataWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                showRowDividers = widgetConfig.tripWidgetShowRowDividers,
                labelColumnWidthPercent = widgetConfig.tripWidgetLabelColumnWidthPercent,
            )
        }

        ROAD_MATCH_MAP_WIDGET_DATA_KEY -> {
            DashboardRoadMatchMapWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                isEditMode = isEditMode,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                headingUp = widgetConfig.roadMatchHeadingUp,
                onHeadingUpChange = onRoadMatchHeadingUpChange,
                mapKitBasemap = BuildConfig.MAPKIT_ENABLED &&
                    widgetConfig.roadMatchMapKitBasemap,
                basemapTransparencyPercent = widgetConfig.roadMatchBasemapTransparencyPercent,
                mapkitApiKey = mapkitApiKey,
            )
        }

        MOCK_LOCATION_MODE_WIDGET_DATA_KEY -> {
            DashboardMockLocationModeWidgetItem(
                settingsViewModel = settingsViewModel,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        GNSS_DEBUG_WIDGET_DATA_KEY -> {
            DashboardGnssDebugWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        "voltage" -> {
            DashboardWidgetItem(
                widget = if (voltageFromHeadUnit) {
                    widget.copy(dataKey = VOLTAGE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "voltage+engineTemperatureWidget" -> {
            DashboardVoltEngTempWidgetItem(
                widget = widget,
                useHeadUnit = voltageFromHeadUnit,
                onClick = onClick,
                onLongClick = onLongClick,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        "gearBoxWidget" -> {
            DashboardGearBoxWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        DRIVE_MODE_WIDGET_DATA_KEY -> {
            DashboardDriveModeWidgetItem(
                selectedDriveModeRawValue = widgetConfig.selectedDriveMode,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride
            )
        }

        DRIVE_MODE_CYCLE_WIDGET_DATA_KEY -> {
            DashboardDriveModeCycleWidgetItem(
                selectedDriveModes = widgetConfig.selectedDriveModes,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride
            )
        }

        "wheelsPressureWidget" -> {
            DashboardWheelsPressureWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                canViewModel = canViewModel,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                useMbCan = widgetConfig.useMbCanVhal,
            )
        }

        "wheelsPressureTemperatureWidget" -> {
            DashboardWheelsPressureTemperatureWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                canViewModel = canViewModel,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                useMbCan = widgetConfig.useMbCanVhal,
            )
        }

        "tempInOutWidget" -> {
            DashboardTempInOutWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        "fuelLevelWidget" -> {
            DashboardFuelLevelWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                fuelLitersDisplayMode = widgetConfig.fuelLitersDisplayMode,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        "airQualityWidget" -> {
            DashboardAirQualityWidgetItem(
                widget = widget,
                onClick = onClick,
                onLongClick = onLongClick,
                dataProvider = dataProvider,
                valueAccuracy = valueAccuracy,
                elevation = elevation,
                shape = shape,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                useMbCan = widgetConfig.useMbCanVhal,
            )
        }

        "steeringWheelHeatWidget" -> {
            DashboardSteeringWheelHeatWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        WIPER_MAINTENANCE_WIDGET_DATA_KEY -> {
            DashboardWiperMaintenanceWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        PARKING_RADAR_WIDGET_DATA_KEY -> {
            DashboardParkingRadarWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        REAR_FOG_WIDGET_DATA_KEY -> {
            DashboardRearFogWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        HEADLIGHT_MODE_CYCLE_WIDGET_DATA_KEY -> {
            DashboardHeadlightModeCycleWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        AVH_WIDGET_DATA_KEY -> {
            DashboardAvhWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        HDC_WIDGET_DATA_KEY -> {
            DashboardHdcWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        ESP_OFF_WIDGET_DATA_KEY -> {
            DashboardEspOffWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        LDW_WIDGET_DATA_KEY -> {
            DashboardLdwWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        LKA_WIDGET_DATA_KEY -> {
            DashboardLkaWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        TJA_ICA_WIDGET_DATA_KEY -> {
            DashboardTjaIcaWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        HMA_WIDGET_DATA_KEY -> {
            DashboardHmaWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        HIGH_BEAM_WIDGET_DATA_KEY -> {
            DashboardHighBeamWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        EPB_PARK_LAMP_WIDGET_DATA_KEY -> {
            DashboardEpbParkLampWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
                useMbCan = widgetConfig.useMbCanVhal,
            )
        }

        ENGINE_OIL_PRESSURE_WIDGET_DATA_KEY -> {
            DashboardEngineOilPressureWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        BRAKE_FLUID_WIDGET_DATA_KEY -> {
            DashboardBrakeFluidWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        HVAC_CUSTOM_MODE_CYCLE_WIDGET_DATA_KEY -> {
            DashboardHvacCustomModeCycleWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        HVAC_AC_MAX_WIDGET_DATA_KEY -> {
            DashboardHvacAcMaxWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        SLA_SPEED_LIMIT_WIDGET_DATA_KEY -> {
            DashboardSlaSpeedLimitWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        OSM_SPEED_LIMIT_WIDGET_DATA_KEY -> {
            DashboardOsmSpeedLimitWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                activeColor = controlAppearance.activeContent,
                inactiveColor = controlAppearance.inactiveContent,
                showCameras = widgetConfig.mapsCamShowCameras,
                showCurrentLimit = widgetConfig.mapsCamShowCurrentLimit,
                showAheadLimit = widgetConfig.mapsCamShowAheadLimit,
                overageKmh = widgetConfig.speedCamOverageKmh,
                radarHoldDistanceM = widgetConfig.mapsCamRadarHoldDistanceM,
            )
        }

        SPEED_LIMITER_WIDGET_DATA_KEY -> {
            DashboardSpeedLimiterWidgetItem(
                settingsViewModel = settingsViewModel,
                isVertical = true,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        "frontWindscreenHeatWidget" -> {
            DashboardFrontWindscreenHeatWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "rearWindowMirrorsDefrostWidget" -> {
            DashboardRearWindowMirrorsDefrostWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        "hvacAirRecirculationWidget" -> {
            DashboardHvacAirRecirculationWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        "hvacAcWidget" -> {
            DashboardHvacAcWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        "hvacAcCleanWhenLockedWidget" -> {
            DashboardHvacAcCleanWhenLockedWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "hvacAutoWidget" -> {
            DashboardHvacAutoWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "hvacDefrosterFrontWidget" -> {
            DashboardHvacDefrosterFrontWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        HVAC_SYNC_WIDGET_DATA_KEY -> {
            DashboardHvacSyncWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        HVAC_FAN_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHvacFanWidgetItem(
                isVertical = false,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HVAC_FAN_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHvacFanWidgetItem(
                isVertical = true,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HVAC_TEMP_LEFT_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHvacTempLeftWidgetItem(
                isVertical = false,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
                hvacTempStepTenths = widgetConfig.hvacTempStepTenths,
            )
        }

        HVAC_TEMP_LEFT_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHvacTempLeftWidgetItem(
                isVertical = true,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
                hvacTempStepTenths = widgetConfig.hvacTempStepTenths,
            )
        }

        HVAC_TEMP_RIGHT_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHvacTempRightWidgetItem(
                isVertical = false,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
                hvacTempStepTenths = widgetConfig.hvacTempStepTenths,
            )
        }

        HVAC_TEMP_RIGHT_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHvacTempRightWidgetItem(
                isVertical = true,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
                hvacTempStepTenths = widgetConfig.hvacTempStepTenths,
            )
        }

        HVAC_BLOW_MODE_CYCLE_WIDGET_DATA_KEY -> {
            DashboardHvacBlowModeCycleWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        HVAC_BLOW_MODE_PANEL_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHvacBlowModePanelWidgetItem(
                isVertical = false,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        HVAC_BLOW_MODE_PANEL_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHvacBlowModePanelWidgetItem(
                isVertical = true,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        TRUNK_DOOR_WIDGET_DATA_KEY -> {
            DashboardTrunkDoorWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        DAY_NIGHT_THEME_WIDGET_DATA_KEY -> {
            DashboardDayNightThemeWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        MAIN_SCREEN_PAGE_SELECTOR_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardMainScreenPageSelectorWidgetItem(
                isVertical = false,
                settingsViewModel = settingsViewModel,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        MAIN_SCREEN_PAGE_SELECTOR_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardMainScreenPageSelectorWidgetItem(
                isVertical = true,
                settingsViewModel = settingsViewModel,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        MIRROR_ADJUST_MODE_WIDGET_DATA_KEY -> {
            DashboardMirrorAdjustModeWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        MIRROR_FOLD_WIDGET_DATA_KEY -> {
            DashboardMirrorFoldWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        ACC_CRUISE_WIDGET_DATA_KEY -> {
            DashboardAccCruiseWidgetItem(
                targetKmh = widgetConfig.accCruiseTargetKmh,
                increaseIntervalMs = widgetConfig.accCruiseIncreaseIntervalMs,
                decreaseIntervalMs = widgetConfig.accCruiseDecreaseIntervalMs,
                cruiseControlType = globalCruiseType.toCruiseControlType(),
                widgetKey = "$panelStorageId:${widget.id}",
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        CRUISE_STATUS_WIDGET_DATA_KEY -> {
            DashboardCruiseStatusWidgetItem(
                cruiseControlType = globalCruiseType.toCruiseControlType(),
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {},
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        "frontLeftSeatHeatVentWidget" -> {
            DashboardFrontLeftSeatHeatVentWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        FRONT_LEFT_SEAT_HEAT_VENT_SINGLE_WIDGET_DATA_KEY -> {
            DashboardFrontLeftSeatHeatVentSingleWidgetItem(
                selectedVariant = widgetConfig.selectedVariant,
                onSelectedVariantChange = onSeatHeatVentSelectedVariantChange,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        "frontRightSeatHeatVentWidget" -> {
            DashboardFrontRightSeatHeatVentWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        FRONT_RIGHT_SEAT_HEAT_VENT_SINGLE_WIDGET_DATA_KEY -> {
            DashboardFrontRightSeatHeatVentSingleWidgetItem(
                selectedVariant = widgetConfig.selectedVariant,
                onSelectedVariantChange = onSeatHeatVentSelectedVariantChange,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        REAR_LEFT_SEAT_HEAT_WIDGET_DATA_KEY -> {
            DashboardRearLeftSeatHeatWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        REAR_RIGHT_SEAT_HEAT_WIDGET_DATA_KEY -> {
            DashboardRearRightSeatHeatWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                enableInnerInteractions = enableInnerInteractions,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale
            )
        }

        WidgetsRepository.EXTERNAL_WIDGET_DATA_KEY -> {
            ExternalAppWidgetItem(
                widgetConfig = widgetConfig,
                appWidgetHost = externalWidgetHost,
                isEditMode = isEditMode,
                handleClick = false,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_external_app_widget)
            )
        }

        APP_LAUNCHER_WIDGET_DATA_KEY -> {
            val context = LocalContext.current
            val pkg = widgetConfig.launcherAppPackage
            DashboardAppLauncherWidgetItem(
                widget = widget,
                packageName = pkg,
                customIconRevision = launcherAppIconRevision,
                iconLookup = iconLookup,
                suppressCustomIcon = themeActivating,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = if (enableInnerInteractions && !isEditMode && pkg.isNotBlank()) {
                    {
                        forceStopAppFromWidget(context, pkg, settingsViewModel)
                    }
                } else {
                    null
                },
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        APP_LIST_WIDGET_DATA_KEY -> {
            DashboardAppListWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        ANDROID_NAV_BACK_WIDGET_DATA_KEY -> {
            DashboardAndroidNavWidgetItem(
                iconRes = R.drawable.ic_widget_nav_back,
                defaultTitleRes = R.string.data_title_android_nav_back_widget,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        ANDROID_NAV_HOME_WIDGET_DATA_KEY -> {
            DashboardAndroidNavWidgetItem(
                iconRes = R.drawable.ic_widget_nav_home,
                defaultTitleRes = R.string.data_title_android_nav_home_widget,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        SCREENSAVER_WIDGET_DATA_KEY -> {
            DashboardAndroidNavWidgetItem(
                iconRes = R.drawable.ic_widget_screensaver,
                defaultTitleRes = R.string.data_title_screensaver_widget,
                onClick = onClick,
                onLongClick = onLongClick,
                // Single or double physical-button binding both show the screensaver.
                onDoubleClick = onClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
            )
        }

        FLOATING_SCREEN_WIDGET_DATA_KEY -> {
            val screens by settingsViewModel.floatingScreens.screens.collectAsStateWithLifecycle()
            val visibility by FloatingScreenController.policy.collectAsStateWithLifecycle()
            val target = screens.firstOrNull { it.id == widgetConfig.floatingScreenId }
            DashboardAndroidNavWidgetItem(
                iconRes = R.drawable.ic_widget_floating_screen,
                defaultTitleRes = R.string.data_title_floating_screen_widget,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = onClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride.trim().ifBlank { target?.displayName.orEmpty() },
                iconScale = widgetConfig.iconScale,
                active = target != null && visibility.isRequested(target.id),
                centerLabel = if (target == null) stringResource(R.string.floating_screen_choose) else null,
            )
        }

        AMBIENT_EFFECT_WIDGET_DATA_KEY -> {
            val ambientShown by AmbientEffectOverlayController.isShown.collectAsStateWithLifecycle()
            val ambientSourceKey by AmbientEffectOverlayController.activeSourceKeyFlow
                .collectAsStateWithLifecycle()
            val tileSourceKey = ambientEffectTileSourceKey(panelStorageId, widget.id)
            DashboardAndroidNavWidgetItem(
                iconRes = R.drawable.ic_widget_ambient_effect,
                defaultTitleRes = R.string.data_title_ambient_effect_widget,
                onClick = onClick,
                onLongClick = onLongClick,
                // Single or double physical-button binding both toggle the overlay.
                onDoubleClick = onClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                iconScale = widgetConfig.iconScale,
                active = ambientEffectTileIsActive(
                    shown = ambientShown,
                    activeSourceKey = ambientSourceKey,
                    tileSourceKey = tileSourceKey,
                ),
            )
        }

        HTTP_REQUEST_WIDGET_DATA_KEY -> {
            DashboardHttpRequestWidgetItem(
                widget = widget,
                iconKey = HttpRequestIconPaths.iconKey(panelStorageId, widget.id),
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                customIconRevision = httpRequestIconRevision,
                iconLookup = iconLookup,
                suppressCustomIcon = themeActivating,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        PHONE_DIAL_WIDGET_DATA_KEY -> {
            DashboardPhoneDialWidgetItem(
                widget = widget,
                phoneNumber = widgetConfig.dialPhoneNumber,
                showNumber = widgetConfig.dialShowNumber,
                confirmBeforeCall = widgetConfig.dialConfirmBeforeCall,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_phone_dial_widget),
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
            )
        }

        AUTOMATION_TRIGGER_WIDGET_DATA_KEY -> {
            DashboardAutomationTriggerWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_automation_trigger_widget),
                automationTriggerId = widgetConfig.automationTriggerId
            )
        }

        CAMD_WINDOW_WIDGET_DATA_KEY -> {
            DashboardCamdWindowWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                cameraId = widgetConfig.camdWindowCameraId,
                x = widgetConfig.camdWindowX,
                y = widgetConfig.camdWindowY,
                w = widgetConfig.camdWindowW,
                h = widgetConfig.camdWindowH,
                frameMode = normalizeCamdWindowFrameMode(widgetConfig.camdWindowFrameMode),
                presetName = widgetConfig.camdWindowPresetName,
                circle = widgetConfig.camdWindowCircle,
                rotation = widgetConfig.camdWindowRotation,
                flipH = widgetConfig.camdWindowFlipH,
                flipV = widgetConfig.camdWindowFlipV,
                crop = if (widgetConfig.camdWindowCropEnabled) {
                    CamdWindowCrop(
                        widgetConfig.camdWindowCropX,
                        widgetConfig.camdWindowCropY,
                        widgetConfig.camdWindowCropW,
                        widgetConfig.camdWindowCropH,
                    )
                } else {
                    null
                },
            )
        }

        CAMD_KEEP_AVM_WIDGET_DATA_KEY -> {
            DashboardCamdKeepAvmWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        STOCK_AVM_WIDGET_DATA_KEY -> {
            DashboardStockAvmWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        CAMD_RECORDER_WIDGET_DATA_KEY -> {
            DashboardCamdRecorderWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        CAMD_RECORDER_SOS_WIDGET_DATA_KEY -> {
            DashboardCamdRecorderSosWidgetItem(
                isEditMode = isEditMode,
                onEditClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
            )
        }

        EMPTY_TILE_WIDGET_DATA_KEY -> {
            DashboardEmptyTileWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_empty_tile_widget)
            )
        }

        MUSIC_WIDGET_DATA_KEY -> {
            DashboardMusicWidgetItem(
                widget = widget,
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                canViewModel = canViewModel,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onSelectedPlayerChange = onMusicSelectedPlayerChange,
                elevation = elevation,
                shape = shape,
                enableInnerInteractions = enableInnerInteractions,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        MUSIC_COVER_WIDGET_DATA_KEY -> {
            DashboardMusicCoverWidgetItem(
                widget = widget,
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                canViewModel = canViewModel,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onSelectedPlayerChange = onMusicSelectedPlayerChange,
                elevation = elevation,
                shape = shape,
                enableInnerInteractions = enableInnerInteractions,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
            )
        }

        MUSIC_SQUARE_WIDGET_DATA_KEY -> {
            DashboardMusicSquareWidgetItem(
                widget = widget,
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                canViewModel = canViewModel,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onSelectedPlayerChange = onMusicSelectedPlayerChange,
                elevation = elevation,
                shape = shape,
                enableInnerInteractions = enableInnerInteractions,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
            )
        }

        MUSIC_BUTTONS_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardMusicButtonsWidgetItem(
                widget = widget,
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                canViewModel = canViewModel,
                isVertical = false,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onSelectedPlayerChange = onMusicSelectedPlayerChange,
                elevation = elevation,
                shape = shape,
                enableInnerInteractions = enableInnerInteractions,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        MUSIC_BUTTONS_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardMusicButtonsWidgetItem(
                widget = widget,
                widgetConfig = widgetConfig,
                settingsViewModel = settingsViewModel,
                canViewModel = canViewModel,
                isVertical = true,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                onSelectedPlayerChange = onMusicSelectedPlayerChange,
                elevation = elevation,
                shape = shape,
                enableInnerInteractions = enableInnerInteractions,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        MEDIA_VOLUME_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardMediaVolumeWidgetItem(
                widget = widget,
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        MEDIA_VOLUME_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardMediaVolumeWidgetItem(
                widget = widget,
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HU_SCREEN_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHuScreenBrightnessWidgetItem(
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HU_SCREEN_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHuScreenBrightnessWidgetItem(
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        ICM_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardIcmBrightnessWidgetItem(
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        ICM_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardIcmBrightnessWidgetItem(
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HUD_BRIGHTNESS_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardHudBrightnessWidgetItem(
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        HUD_BRIGHTNESS_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardHudBrightnessWidgetItem(
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        SUNSHADE_POSITION_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardSunshadePositionWidgetItem(
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        SUNSHADE_POSITION_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardSunshadePositionWidgetItem(
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        SUNROOF_POSITION_WIDGET_HORIZONTAL_DATA_KEY -> {
            DashboardSunroofPositionWidgetItem(
                isVertical = false,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        SUNROOF_POSITION_WIDGET_VERTICAL_DATA_KEY -> {
            DashboardSunroofPositionWidgetItem(
                isVertical = true,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                onClick = onClick,
                onLongClick = onLongClick,
                enableInnerInteractions = enableInnerInteractions,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                stepperAdjustIconStyle = widgetConfig.stepperAdjustIconStyle,
            )
        }

        "motorHoursWidget" -> {
            DashboardMotorHoursWidgetItem(
                widget = widget,
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    appDataViewModel.setMotorHours(0f)
                },
                elevation = elevation,
                shape = shape,
                units = widgetConfig.showUnit,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                singleLineDualMetrics = widgetConfig.singleLineDualMetrics,
                valueAccuracy = widgetConfig.valueAccuracy,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        ACTIVE_TRIP_WIDGET_CUSTOM_DATA_KEY -> {
            val persistentTripDefaultName = stringResource(R.string.trips_persistent_trip)
            DashboardActiveTripWidgetItem(
                widget = widget,
                appDataViewModel = appDataViewModel,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                customTripLayout = activeTripCustomLayout,
                simpleTripLayout = activeTripSimpleLayout,
                showRowDividers = widgetConfig.tripWidgetShowRowDividers,
                labelColumnWidthPercent = widgetConfig.tripWidgetLabelColumnWidthPercent,
                tripWidgetSource = widgetConfig.tripWidgetSource,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    // Read TripRepository directly: AppDataViewModel.activeTrip is stateIn
                    // (WhileSubscribed) and can lag behind the live active trip on overlays.
                    when (normalizeTripWidgetSource(widgetConfig.tripWidgetSource)) {
                        TRIP_WIDGET_SOURCE_PERSISTENT -> {
                            if (TripRepository.persistentTrip() != null) {
                                appDataViewModel.resetPersistentTrip(persistentTripDefaultName)
                            }
                        }
                        else -> {
                            if (TripRepository.activeTrip.value?.isCurrentActive == true) {
                                onTripFinishAndStart()
                            }
                        }
                    }
                },
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        ACTIVE_TRIP_WIDGET_DATA_KEY, ACTIVE_TRIP_WIDGET_SIMPLE_DATA_KEY, ACTIVE_TRIP_WIDGET_MINI_DATA_KEY -> {
            val persistentTripDefaultName = stringResource(R.string.trips_persistent_trip)
            DashboardActiveTripWidgetItem(
                widget = widget,
                appDataViewModel = appDataViewModel,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                simpleTripLayout = activeTripSimpleLayout,
                showRowDividers = widgetConfig.tripWidgetShowRowDividers,
                labelColumnWidthPercent = widgetConfig.tripWidgetLabelColumnWidthPercent,
                tripWidgetSource = widgetConfig.tripWidgetSource,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    when (normalizeTripWidgetSource(widgetConfig.tripWidgetSource)) {
                        TRIP_WIDGET_SOURCE_PERSISTENT -> {
                            if (TripRepository.persistentTrip() != null) {
                                appDataViewModel.resetPersistentTrip(persistentTripDefaultName)
                            }
                        }
                        else -> {
                            if (TripRepository.activeTrip.value?.isCurrentActive == true) {
                                onTripFinishAndStart()
                            }
                        }
                    }
                },
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor
            )
        }

        TRIP_METRIC_WIDGET_DATA_KEY -> {
            val persistentTripDefaultName = stringResource(R.string.trips_persistent_trip)
            DashboardTripMetricWidgetItem(
                appDataViewModel = appDataViewModel,
                tripWidgetSource = widgetConfig.tripWidgetSource,
                tripMetricFieldId = widgetConfig.tripMetricFieldId,
                valueAccuracy = widgetConfig.valueAccuracy,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                showUnit = widgetConfig.showUnit,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    when (normalizeTripWidgetSource(widgetConfig.tripWidgetSource)) {
                        TRIP_WIDGET_SOURCE_PERSISTENT -> {
                            if (TripRepository.persistentTrip() != null) {
                                appDataViewModel.resetPersistentTrip(persistentTripDefaultName)
                            }
                        }
                        else -> {
                            if (TripRepository.activeTrip.value?.isCurrentActive == true) {
                                onTripFinishAndStart()
                            }
                        }
                    }
                },
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
            )
        }

        OBD_METRIC_WIDGET_DATA_KEY -> {
            DashboardObdMetricWidgetItem(
                obdPidId = widgetConfig.obdPidId,
                valueAccuracy = widgetConfig.valueAccuracy,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                showUnit = widgetConfig.showUnit,
                onClick = onClick,
                onLongClick = onLongClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
            )
        }

        "restartTbox" -> {
            DashboardWidgetItem(
                widget = widget,
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = onRestartRequested,
                dashboardManager = dashboardManager,
                dashboardChart = false,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = if (restartEnabled) {
                    if (tboxConnected) {
                        Color(0xD900A400)
                    } else {
                        Color(0xD9FF0000)
                    }
                } else {
                    Color(0xD97E4C4C)
                }
            )
        }

        HIDE_FLOATING_PANELS_WIDGET_DATA_KEY -> {
            DashboardHideFloatingPanelsWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = onHideFloatingPanelsDoubleClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_hide_floating_panels_widget)
            )
        }

        TOGGLE_FLOATING_PANELS_ENABLED_WIDGET_DATA_KEY -> {
            DashboardHideFloatingPanelsWidgetItem(
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = onToggleFloatingPanelsEnabledDoubleClick,
                elevation = elevation,
                shape = shape,
                textColor = widgetTextColor,
                backgroundColor = widgetBackgroundColor,
                showTitle = widgetConfig.showTitle,
                titleOverride = titleOverride,
                defaultTitle = stringResource(R.string.data_title_toggle_floating_panels_enabled_widget)
            )
        }

        "engineRPM" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = ENGINE_RPM_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "engineTemperature" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = ENGINE_TEMPERATURE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "carSpeed" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = CAR_SPEED_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "gearBoxMode" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = GEAR_BOX_MODE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "gearBoxCurrentGear" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = GEAR_BOX_CURRENT_GEAR_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "gearBoxPreparedGear" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = GEAR_BOX_PREPARED_GEAR_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "odometer" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = ODOMETER_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "fuelLevelPercentage" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = FUEL_LEVEL_PERCENTAGE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "outsideTemperature" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = OUTSIDE_TEMPERATURE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "currentFuelConsumption" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = CURRENT_FUEL_CONSUMPTION_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        AVERAGE_FUEL_CONSUMPTION_WIDGET_DATA_KEY -> {
            val remappedKey = when (
                normalizeAvgFuelConsumptionSource(widgetConfig.avgFuelConsumptionSource)
            ) {
                AVG_FUEL_CONSUMPTION_SOURCE_CURRENT_TRIP ->
                    AVERAGE_FUEL_CONSUMPTION_CURRENT_TRIP_FLOW_KEY
                AVG_FUEL_CONSUMPTION_SOURCE_DAILY_TRIP ->
                    AVERAGE_FUEL_CONSUMPTION_DAILY_TRIP_FLOW_KEY
                else -> AVERAGE_FUEL_CONSUMPTION_CAN_FLOW_KEY
            }
            DashboardWidgetItem(
                widget = widget.copy(dataKey = remappedKey),
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        FUEL_LEVEL_LITERS_WIDGET_DATA_KEY, FUEL_LEVEL_LITERS_ACTUAL_WIDGET_DATA_KEY -> {
            val toFull = normalizeFuelLitersDisplayMode(widgetConfig.fuelLitersDisplayMode) ==
                FUEL_LITERS_DISPLAY_TO_FULL
            val remappedKey = when {
                toFull && widget.dataKey == FUEL_LEVEL_LITERS_ACTUAL_WIDGET_DATA_KEY ->
                    FUEL_LEVEL_LITERS_ACTUAL_TO_FULL_FLOW_KEY
                toFull -> FUEL_LEVEL_LITERS_TO_FULL_FLOW_KEY
                else -> widget.dataKey
            }
            val litersTitleOverride = when {
                titleOverride.isNotBlank() -> titleOverride
                toFull -> stringResource(R.string.data_title_fuel_to_full)
                else -> titleOverride
            }
            DashboardWidgetItem(
                widget = widget.copy(dataKey = remappedKey),
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = litersTitleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "distanceToNextMaintenance" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = DISTANCE_TO_NEXT_MAINTENANCE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "distanceToFuelEmpty" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = DISTANCE_TO_FUEL_EMPTY_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "insideAirQuality" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = INSIDE_AIR_QUALITY_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "outsideAirQuality" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = OUTSIDE_AIR_QUALITY_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "steerAngle" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = STEER_ANGLE_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "steerSpeed" -> {
            DashboardWidgetItem(
                widget = if (widgetConfig.useMbCanVhal) {
                    widget.copy(dataKey = STEER_SPEED_CAN_FLOW_KEY)
                } else {
                    widget
                },
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        "espRelay0", "espRelay1" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            val channel = if (widget.dataKey == "espRelay0") 0 else 1
            val relayMode = widgetConfig.espRelayMode
            fun startRelayToggle() {
                context.startService(
                    backgroundServiceIntent(context).apply {
                        action = BackgroundServiceContract.ACTION_ESP_RELAY_TOGGLE
                        putExtra(BackgroundServiceContract.EXTRA_ESP_RELAY_CHANNEL, channel)
                    }
                )
            }
            fun startRelayPulse() {
                context.startService(
                    backgroundServiceIntent(context).apply {
                        action = BackgroundServiceContract.ACTION_ESP_RELAY_PULSE
                        putExtra(BackgroundServiceContract.EXTRA_ESP_RELAY_CHANNEL, channel)
                        putExtra(
                            BackgroundServiceContract.EXTRA_ESP_RELAY_DURATION_MS,
                            EspRelayWidgetMode.BUTTON_PULSE_MS,
                        )
                    }
                )
            }
            DashboardWidgetItem(
                widget = widget,
                dataProvider = dataProvider,
                onClick = {
                    if (enableInnerInteractions && !isEditMode) {
                        when (relayMode) {
                            EspRelayWidgetMode.BUTTON -> startRelayPulse()
                            EspRelayWidgetMode.RELAY -> startRelayToggle()
                        }
                    } else {
                        onClick()
                    }
                },
                onDoubleClick = if (enableInnerInteractions && !isEditMode) {
                    { startRelayToggle() }
                } else {
                    {}
                },
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = false,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }

        ESP_BLE_RELAY_WIDGET_DATA_KEY, "espBleRelay0", "espBleRelay1" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            val relayId = EspBleRelayIds.normalize(widgetConfig.espBleRelayId)
            val channel = widgetConfig.espBleRelayChannel
            val relayMode = widgetConfig.espRelayMode
            fun startRelay(action: String, pulse: Boolean) {
                if (relayId.isEmpty() || !EspBleRelayChannel.inRange(channel)) return
                context.startService(
                    backgroundServiceIntent(context).apply {
                        this.action = action
                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_ID, relayId)
                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_CHANNEL, channel)
                        if (pulse) {
                            putExtra(
                                BackgroundServiceContract.EXTRA_ESP_RELAY_DURATION_MS,
                                EspRelayWidgetMode.BUTTON_PULSE_MS,
                            )
                        }
                    },
                )
            }
            DashboardWidgetItem(
                widget = widget,
                dataProvider = dataProvider,
                onClick = {
                    if (enableInnerInteractions && !isEditMode) {
                        when (relayMode) {
                            EspRelayWidgetMode.BUTTON -> startRelay(
                                BackgroundServiceContract.ACTION_ESP_BLE_RELAY_PULSE,
                                pulse = true,
                            )
                            EspRelayWidgetMode.RELAY -> startRelay(
                                BackgroundServiceContract.ACTION_ESP_BLE_RELAY_TOGGLE,
                                pulse = false,
                            )
                        }
                    } else {
                        onClick()
                    }
                },
                onDoubleClick = if (enableInnerInteractions && !isEditMode) {
                    {
                        startRelay(
                            BackgroundServiceContract.ACTION_ESP_BLE_RELAY_TOGGLE,
                            pulse = false,
                        )
                    }
                } else {
                    {}
                },
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = false,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
                valueKey = if (relayId.isEmpty()) {
                    ESP_BLE_RELAY_UNSET_VALUE_KEY
                } else {
                    espBleRelayValueKey(relayId, channel)
                },
            )
        }

        GAS_BRAKE_WIDGET_DATA_KEY -> {
            DashboardGasBrakeWidgetItem(
                widget = widget,
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor,
            )
        }

        else -> {
            val remappedWidget = if (widgetConfig.useMbCanVhal) {
                when (widget.dataKey) {
                    "wheel1Pressure" -> widget.copy(dataKey = WHEEL1_PRESSURE_CAN_FLOW_KEY)
                    "wheel2Pressure" -> widget.copy(dataKey = WHEEL2_PRESSURE_CAN_FLOW_KEY)
                    "wheel3Pressure" -> widget.copy(dataKey = WHEEL3_PRESSURE_CAN_FLOW_KEY)
                    "wheel4Pressure" -> widget.copy(dataKey = WHEEL4_PRESSURE_CAN_FLOW_KEY)
                    "wheel1Temperature" -> widget.copy(dataKey = WHEEL1_TEMPERATURE_CAN_FLOW_KEY)
                    "wheel2Temperature" -> widget.copy(dataKey = WHEEL2_TEMPERATURE_CAN_FLOW_KEY)
                    "wheel3Temperature" -> widget.copy(dataKey = WHEEL3_TEMPERATURE_CAN_FLOW_KEY)
                    "wheel4Temperature" -> widget.copy(dataKey = WHEEL4_TEMPERATURE_CAN_FLOW_KEY)
                    else -> widget
                }
            } else {
                widget
            }
            DashboardWidgetItem(
                widget = remappedWidget,
                dataProvider = dataProvider,
                onClick = onClick,
                onLongClick = onLongClick,
                onDoubleClick = {
                    if (widget.dataKey == "motorHours") {
                        appDataViewModel.setMotorHours(0f)
                    }
                },
                dashboardManager = dashboardManager,
                dashboardChart = dashboardChart,
                elevation = elevation,
                shape = shape,
                title = widgetConfig.showTitle,
                titleOverride = titleOverride,
                units = widgetConfig.showUnit,
                dateTimeFormat = widgetConfig.dateTimeFormat,
                backgroundColor = widgetBackgroundColor,
                textColor = widgetTextColor
            )
        }
    }
    }
}
