package vad.dashing.tbox.ui

import vad.dashing.tbox.LeftMenuLayout
import vad.dashing.tbox.LeftMenuTabField
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxTabLabel
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.TboxTextStyles
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.AppDataManager
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.AppDataViewModelFactory
import vad.dashing.tbox.automation.AutomationUiEventReporter
import vad.dashing.tbox.automation.AutomationVisibleScreen
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.CycleDataViewModel
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModelFactory
import vad.dashing.tbox.dexopt.AppDexoptCompiler
import kotlinx.coroutines.flow.first
import vad.dashing.tbox.update.UpdateUiState
import vad.dashing.tbox.update.UpdateViewModel
import vad.dashing.tbox.update.UpdateViewModelFactory
import java.text.SimpleDateFormat
import java.util.Locale
import vad.dashing.tbox.AppListDialogRequestBus
import vad.dashing.tbox.ThemeOpenRequestBus
import vad.dashing.tbox.ui.theme.TboxAppTheme

@Composable
fun TboxApp(
    settingsManager: SettingsManager,
    appDataManager: AppDataManager,
    onTboxRestart: () -> Unit,
    onSaveToFile: (String, List<String>) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onExportSettingsBackupWithoutTrips: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onServiceCommand: (String, String, String) -> Unit,
    onMockLocationSettingChanged: (vad.dashing.tbox.location.MockPowerState) -> Unit,
    onTripFinishAndStart: () -> Unit,
    onRequestWallpaperStorageAccess: ((() -> Unit) -> Unit)? = null,
    onOpenInstallPermissionSettings: () -> Unit = {},
) {
    val viewModel: TboxViewModel = viewModel()
    val canViewModel: CanDataViewModel = viewModel()
    val context = LocalContext.current

    val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(
        settingsManager
    )
    )
    val appDataViewModel: AppDataViewModel = viewModel(factory = AppDataViewModelFactory(
        appDataManager,
        settingsManager,
    )
    )
    val updateViewModel: UpdateViewModel = viewModel(
        factory = UpdateViewModelFactory(
            application = context.applicationContext as android.app.Application,
            settingsManager = settingsManager,
        ),
    )

    val currentTheme by viewModel.currentTheme.collectAsStateWithLifecycle()
    val appFontFamilyId by settingsViewModel.appFontFamilyId.collectAsStateWithLifecycle()
    val appTextSizeScales by settingsViewModel.appTextSizeScales.collectAsStateWithLifecycle()
    val selectedTab by settingsViewModel.selectedTab.collectAsStateWithLifecycle()
    val uiClickSoundsEnabled by settingsViewModel.uiClickSoundsEnabled.collectAsStateWithLifecycle()
    val pendingThemeOpen by ThemeOpenRequestBus.pending.collectAsStateWithLifecycle()
    val showPermissionsDialog by settingsViewModel.showPermissionsDialog.collectAsStateWithLifecycle()
    val showVehicleFeatureSetupDialog by
        settingsViewModel.showVehicleFeatureSetupDialog.collectAsStateWithLifecycle()
    val showAppListDialog by AppListDialogRequestBus.visible.collectAsStateWithLifecycle()
    var showAppDexoptHint by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        settingsViewModel.validateThemeSettings(context)
    }

    LaunchedEffect(Unit) {
        showAppDexoptHint = !BuildConfig.DEBUG &&
            !settingsManager.appDexoptAutoFlow.first() &&
            AppDexoptCompiler.shouldOfferHint(context)
    }

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdateOnStartupIfEnabled()
    }

    LaunchedEffect(selectedTab) {
        AutomationUiEventReporter.reportScreen(
            if (selectedTab == SettingsManager.MAIN_SCREEN_TAB_KEY) {
                AutomationVisibleScreen.MAIN
            } else {
                AutomationVisibleScreen.MENU
            },
        )
    }

    TboxAppTheme(theme = currentTheme, fontFamilyId = appFontFamilyId, textSizeScales = appTextSizeScales) {
        UiIconRuntimeProvider(settingsViewModel, currentTheme = currentTheme) {
        CompositionLocalProvider(LocalClickSoundEnabled provides uiClickSoundsEnabled) {
        if (selectedTab == SettingsManager.MAIN_SCREEN_TAB_KEY) {
            MainScreen(
                tboxViewModel = viewModel,
                canViewModel = canViewModel,
                appDataViewModel = appDataViewModel,
                settingsViewModel = settingsViewModel,
                onOpenConsole = {
                    settingsViewModel.openConsoleFromMain()
                },
                onTboxRestart = onTboxRestart,
                onTripFinishAndStart = onTripFinishAndStart,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            TboxScreen(
                viewModel = viewModel,
                settingsViewModel = settingsViewModel,
                appDataViewModel = appDataViewModel,
                onTboxRestart = onTboxRestart,
                onSaveToFile = onSaveToFile,
                onExportSettingsBackup = onExportSettingsBackup,
                onExportSettingsBackupWithoutTrips = onExportSettingsBackupWithoutTrips,
                onImportSettingsBackup = onImportSettingsBackup,
                onServiceCommand = onServiceCommand,
                onMockLocationSettingChanged = onMockLocationSettingChanged,
                onTripFinishAndStart = onTripFinishAndStart,
                onRequestWallpaperStorageAccess = onRequestWallpaperStorageAccess,
                updateViewModel = updateViewModel,
                onOpenInstallPermissionSettings = onOpenInstallPermissionSettings,
            )
        }
        pendingThemeOpen?.let { request ->
            ThemeOpenConfirmDialog(
                request = request,
                settingsViewModel = settingsViewModel,
                onDismiss = { ThemeOpenRequestBus.clear() },
            )
        }
        if (showPermissionsDialog) {
            PermissionsDialog(
                onDismiss = { settingsViewModel.dismissPermissionsDialog() },
            )
        }
        if (showVehicleFeatureSetupDialog && !showPermissionsDialog) {
            VehicleFeatureSetupDialog(
                settingsViewModel = settingsViewModel,
                onDismiss = { cruise, climate ->
                    settingsViewModel.dismissVehicleFeatureSetupDialog(cruise, climate)
                },
            )
        }
        if (showAppListDialog) {
            AppListDialog(
                visible = true,
                settingsViewModel = settingsViewModel,
                onDismiss = { AppListDialogRequestBus.dismiss() },
            )
        }
        if (showAppDexoptHint && !showPermissionsDialog && !showVehicleFeatureSetupDialog) {
            AppDexoptHintDialog(onDismiss = { showAppDexoptHint = false })
        }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TboxScreen(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    appDataViewModel: AppDataViewModel,
    onTboxRestart: () -> Unit,
    onSaveToFile: (String, List<String>) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onExportSettingsBackupWithoutTrips: () -> Unit,
    onImportSettingsBackup: () -> Unit,
    onServiceCommand: (String, String, String) -> Unit,
    onMockLocationSettingChanged: (vad.dashing.tbox.location.MockPowerState) -> Unit,
    onTripFinishAndStart: () -> Unit,
    onRequestWallpaperStorageAccess: ((() -> Unit) -> Unit)? = null,
    updateViewModel: UpdateViewModel,
    onOpenInstallPermissionSettings: () -> Unit,
) {
    val canViewModel: CanDataViewModel = viewModel()
    val cycleViewModel: CycleDataViewModel = viewModel()

    val selectedTab by settingsViewModel.selectedTab.collectAsStateWithLifecycle()
    val leftMenuLayoutLoaded by settingsViewModel.leftMenuLayout.collectAsStateWithLifecycle()
    // Until DataStore emits, paint default chrome only — never use it to rewrite selected_tab.
    val leftMenuLayout = leftMenuLayoutLoaded ?: LeftMenuLayout.default()

    val tboxConnected by viewModel.tboxConnected.collectAsStateWithLifecycle()
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()
    val currentTheme by viewModel.currentTheme.collectAsStateWithLifecycle()
    val tboxConnectionTime by viewModel.tboxConnectionTime.collectAsStateWithLifecycle()
    val serviceStartTime by viewModel.serviceStartTime.collectAsStateWithLifecycle()
    val isMenuVisible by settingsViewModel.isLeftMenuVisible.collectAsStateWithLifecycle()
    val leftMenuWidthDp by settingsViewModel.leftMenuWidthDp.collectAsStateWithLifecycle()
    val updateUiState by updateViewModel.uiState.collectAsStateWithLifecycle()
    val showUpdateMenuEntry = when (val state = updateUiState) {
        is UpdateUiState.Available,
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.ReadyToInstall -> true
        is UpdateUiState.Error -> state.cachedInfo != null
        else -> false
    }

    // Используем remember для форматтеров даты
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val conTime = remember(tboxConnectionTime) { timeFormat.format(tboxConnectionTime) }
    val serviceTime = remember(serviceStartTime) { timeFormat.format(serviceStartTime) }

    val context = LocalContext.current
    val packageInfo = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
    val versionName = remember { packageInfo.versionName.orEmpty() }

    val scrollState = rememberScrollState()

    val menuIconSize = 28.dp
    val menuButtonSize = 64.dp

    LaunchedEffect(selectedTab, leftMenuLayoutLoaded) {
        LeftMenuLayout.disabledSelectedTabFallback(selectedTab, leftMenuLayoutLoaded)?.let { fallback ->
            settingsViewModel.saveSelectedTab(fallback)
            return@LaunchedEffect
        }
        when (selectedTab) {
            LeftMenuTabField.MODEM.id -> onServiceCommand(
                BackgroundServiceContract.ACTION_MODEM_CHECK,
                "",
                "",
            )
            LeftMenuTabField.SETTINGS.id -> settingsViewModel.onSettingsTabSelected()
            LeftMenuTabField.MAIN_SCREEN_SETTINGS.id ->
                settingsViewModel.onMainScreenSettingsTabSelected()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(if (isMenuVisible) leftMenuWidthDp.dp else menuButtonSize)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                vertical = 16.dp,
                                horizontal = 8.dp
                            ),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        CustomizableUiIcon(
                            iconKey = if (isMenuVisible) UiIconCatalog.MENU_CLOSE else UiIconCatalog.MENU_OPEN,
                            drawableRes = if (isMenuVisible) R.drawable.menu_icon_close else R.drawable.menu_icon_open,
                            contentDescription = if (isMenuVisible) stringResource(R.string.menu_hide) else stringResource(R.string.menu_show),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .size(menuIconSize)
                                .clickableWithSound {
                                    if (isMenuVisible) {
                                        settingsViewModel.saveLeftMenuVisibleSetting(false)
                                    } else {
                                        settingsViewModel.saveLeftMenuVisibleSetting(true)
                                    }
                                }
                        )
                    }

                    TabMenuItem(
                        title = stringResource(R.string.menu_navigate_home),
                        iconKey = UiIconCatalog.MENU_HOME,
                        icon = ImageVector.vectorResource(R.drawable.ic_menu_home),
                        selected = false,
                        showText = isMenuVisible,
                        onClick = {
                            settingsViewModel.saveSelectedTab(SettingsManager.MAIN_SCREEN_TAB_KEY)
                        }
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.Center
                    ) {
                        for (row in leftMenuLayout.rows) {
                            if (!row.enabled) continue
                            val field = row.field
                            TabMenuItem(
                                title = stringResource(field.labelRes),
                                iconKey = field.iconKey,
                                icon = field.menuIcon(),
                                selected = selectedTab == field.id,
                                showText = isMenuVisible,
                                onClick = {
                                    settingsViewModel.saveSelectedTab(field.id)
                                }
                            )
                        }
                    }

                    if (showUpdateMenuEntry) {
                        TabMenuItem(
                            title = stringResource(R.string.update_menu_available),
                            iconKey = UiIconCatalog.MENU_UPDATE,
                            icon = ImageVector.vectorResource(R.drawable.ic_menu_update),
                            selected = selectedTab == SettingsManager.UPDATE_TAB_KEY,
                            showText = isMenuVisible,
                            onClick = {
                                settingsViewModel.saveSelectedTab(SettingsManager.UPDATE_TAB_KEY)
                            },
                        )
                    }

                    if (isMenuVisible) {
                        if (!noTboxConnect) {
                            Text(
                                text = if (tboxConnected) {
                                    stringResource(R.string.tbox_connected_at, conTime)
                                } else {
                                    stringResource(R.string.tbox_disconnected_at, conTime)
                                },
                                style = MaterialTheme.typography.tboxCaption,
                                color = if (tboxConnected) Color(0xFF4CAF50) else Color(0xFFFF0000),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.service_started_at, serviceTime),
                            style = MaterialTheme.typography.tboxCaption,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(horizontal = 8.dp)
                        )
                    } else if (!noTboxConnect) {
                        Text(
                            text = stringResource(R.string.tbox_short),
                            style = MaterialTheme.typography.tboxCaption,
                            color = if (tboxConnected) Color(0xFF4CAF50) else Color(0xFFFF0000),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                        )
                    }

                    if (isMenuVisible) {
                        Text(
                            text = stringResource(R.string.program_version, versionName),
                            style = MaterialTheme.typography.tboxCaption,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(horizontal = 8.dp)
                        )
                        if (!noTboxConnect) {
                            Text(
                                text = stringResource(
                                    R.string.tbox_proxy_version,
                                    BuildConfig.TBOX_PROXY_VERSION
                                ),
                                style = MaterialTheme.typography.tboxCaption,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(horizontal = 8.dp)
                            )
                        }
                    }
                }


            }

            // Содержимое справа
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                when (selectedTab) {
                    LeftMenuTabField.MODEM.id -> ModemTab(viewModel, settingsViewModel, onServiceCommand)
                    LeftMenuTabField.AT_COMMANDS.id -> ATcmdTab(viewModel, onServiceCommand)
                    LeftMenuTabField.ADB.id -> AdbTab(settingsViewModel)
                    LeftMenuTabField.GEOPOSITION.id -> LocationTab(
                        viewModel,
                        settingsViewModel,
                        onServiceCommand,
                        onMockLocationSettingChanged,
                    )
                    LeftMenuTabField.ESP_COMPANION.id -> EspCompanionTab(settingsViewModel)
                    LeftMenuTabField.ELM327.id -> Elm327Tab(settingsViewModel)
                    LeftMenuTabField.CAR_DATA.id -> CarDataTab(
                        canViewModel,
                        cycleViewModel,
                        appDataViewModel,
                        settingsViewModel,
                    )
                    LeftMenuTabField.TRIPS.id -> TripsTab(
                        appDataViewModel = appDataViewModel,
                        settingsViewModel = settingsViewModel,
                        onTripFinishAndStart = onTripFinishAndStart,
                        onSaveToFile = onSaveToFile,
                    )
                    LeftMenuTabField.REFUELS.id -> RefuelsTab(
                        appDataViewModel = appDataViewModel,
                        settingsViewModel = settingsViewModel,
                        onSaveToFile = onSaveToFile,
                        onServiceCommand = onServiceCommand,
                    )
                    LeftMenuTabField.AUTOMATIONS.id -> AutomationsTab(
                        settingsViewModel = settingsViewModel,
                        onServiceCommand = onServiceCommand,
                    )
                    LeftMenuTabField.SETTINGS.id -> SettingsTab(
                        viewModel,
                        settingsViewModel,
                        appDataViewModel,
                        updateViewModel,
                        onTboxRestart,
                        onServiceCommand,
                        onExportSettingsBackup = onExportSettingsBackup,
                        onExportSettingsBackupWithoutTrips = onExportSettingsBackupWithoutTrips,
                        onImportSettingsBackup = onImportSettingsBackup,
                    )
                    LeftMenuTabField.FLOATING_PANELS_SETTINGS.id -> FloatingPanelsSettingsTab(
                        settingsViewModel = settingsViewModel,
                    )
                    LeftMenuTabField.THEMES.id -> ThemesTab(
                        settingsViewModel = settingsViewModel,
                        onRequestStorageAccess = onRequestWallpaperStorageAccess,
                    )
                    LeftMenuTabField.LOGS.id -> LogsTab(viewModel, settingsViewModel, onSaveToFile)
                    LeftMenuTabField.INFO.id -> InfoTab(viewModel, settingsViewModel, onServiceCommand)
                    LeftMenuTabField.CAN.id -> CanTab(viewModel, canViewModel, onSaveToFile)
                    LeftMenuTabField.WIDGETS.id -> MainDashboardTab(
                        viewModel,
                        canViewModel,
                        settingsViewModel,
                        appDataViewModel,
                        onTboxRestart,
                        onTripFinishAndStart = onTripFinishAndStart,
                    )
                    LeftMenuTabField.MAIN_SCREEN_SETTINGS.id -> MainScreenSettingsTab(
                        settingsViewModel = settingsViewModel,
                        currentTheme = currentTheme,
                        onRequestWallpaperStorageAccess = onRequestWallpaperStorageAccess,
                    )
                    LeftMenuTabField.FLOATING_SCREENS_SETTINGS.id -> FloatingScreensSettingsTab(
                        settingsViewModel = settingsViewModel,
                        currentTheme = currentTheme,
                        onRequestWallpaperStorageAccess = onRequestWallpaperStorageAccess,
                    )
                    LeftMenuTabField.CAR_SETTINGS.id -> CarSettingsTab(
                        settingsViewModel = settingsViewModel,
                    )
                    LeftMenuTabField.EXPERIMENTS.id -> ExperimentsTab(onServiceCommand = onServiceCommand)
                    SettingsManager.UPDATE_TAB_KEY -> UpdateTab(
                        updateViewModel = updateViewModel,
                        onOpenInstallPermissionSettings = onOpenInstallPermissionSettings,
                    )
                    else -> ModemTab(viewModel, settingsViewModel, onServiceCommand)
                }
            }
        }
    }
}

@Composable
fun ModemTab(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onServiceCommand: (String, String, String) -> Unit,
) {
    ModemTabContent(
        viewModel = viewModel,
        settingsViewModel = settingsViewModel,
        onServiceCommand = onServiceCommand
    )
}

@Composable
fun ModemModeSelector(
    selectedMode: Int,
    onServiceCommand: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    ModemModeSelectorContent(
        selectedMode = selectedMode,
        onServiceCommand = onServiceCommand,
        modifier = modifier
    )
}

@Composable
fun ThemesTab(
    settingsViewModel: SettingsViewModel,
    onRequestStorageAccess: ((() -> Unit) -> Unit)? = null,
) {
    ThemesTabContent(
        settingsViewModel = settingsViewModel,
        onRequestStorageAccess = onRequestStorageAccess,
    )
}

@Composable
fun FloatingPanelsSettingsTab(
    settingsViewModel: SettingsViewModel,
) {
    FloatingPanelsSettingsTabContent(settingsViewModel = settingsViewModel)
}

@Composable
fun SettingsTab(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    appDataViewModel: AppDataViewModel,
    updateViewModel: UpdateViewModel,
    onTboxRestartClick: () -> Unit,
    onServiceCommand: (String, String, String) -> Unit,
    onExportSettingsBackup: () -> Unit,
    onExportSettingsBackupWithoutTrips: () -> Unit,
    onImportSettingsBackup: () -> Unit,
) {
    SettingsTabContent(
        viewModel = viewModel,
        settingsViewModel = settingsViewModel,
        appDataViewModel = appDataViewModel,
        updateViewModel = updateViewModel,
        onTboxRestartClick = onTboxRestartClick,
        onServiceCommand = onServiceCommand,
        onExportSettingsBackup = onExportSettingsBackup,
        onExportSettingsBackupWithoutTrips = onExportSettingsBackupWithoutTrips,
        onImportSettingsBackup = onImportSettingsBackup,
    )
}

@Composable
fun LocationTab(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onServiceCommand: (String, String, String) -> Unit,
    onMockLocationSettingChanged: (vad.dashing.tbox.location.MockPowerState) -> Unit,
) {
    LocationTabContent(
        viewModel = viewModel,
        onServiceCommand = onServiceCommand,
        settingsViewModel = settingsViewModel,
        onMockLocationSettingChanged = onMockLocationSettingChanged,
    )
}

@Composable
fun EspCompanionTab(
    settingsViewModel: SettingsViewModel,
) {
    EspCompanionTabContent(settingsViewModel = settingsViewModel)
}

@Composable
fun InfoTab(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onServiceCommand: (String, String, String) -> Unit
) {
    InfoTabContent(
        viewModel = viewModel,
        settingsViewModel = settingsViewModel,
        onServiceCommand = onServiceCommand
    )
}

@Composable
fun CarDataTab(
    canViewModel: CanDataViewModel,
    cycleViewModel: CycleDataViewModel,
    appDataViewModel: AppDataViewModel,
    settingsViewModel: SettingsViewModel,
) {
    CarDataTabContent(
        canViewModel = canViewModel,
        cycleViewModel = cycleViewModel,
        appDataViewModel = appDataViewModel,
        settingsViewModel = settingsViewModel
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsTab(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onSaveToFile: (String, List<String>) -> Unit
) {
    LogsTabContent(
        viewModel = viewModel,
        settingsViewModel = settingsViewModel,
        onSaveToFile = onSaveToFile
    )
}

@Composable
fun CanTab(
    viewModel: TboxViewModel,
    canViewModel: CanDataViewModel,
    onSaveToFile: (String, List<String>) -> Unit
) {
    CanTabContent(
        viewModel = viewModel,
        canViewModel = canViewModel,
        onSaveToFile = onSaveToFile
    )
}

@Composable
fun AdbTab(
    settingsViewModel: SettingsViewModel,
) {
    AdbTabContent(settingsViewModel = settingsViewModel)
}

@Composable
fun ExperimentsTab(
    onServiceCommand: (String, String, String) -> Unit,
) {
    ExperimentsTabContent(onServiceCommand = onServiceCommand)
}

@Composable
fun ATcmdTab(
    viewModel: TboxViewModel,
    onServiceCommand: (String, String, String) -> Unit
) {
    ATcmdTabContent(
        viewModel = viewModel,
        onServiceCommand = onServiceCommand
    )
}