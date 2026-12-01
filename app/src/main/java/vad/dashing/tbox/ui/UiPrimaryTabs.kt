package vad.dashing.tbox.ui

import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.TboxTextStyles
import android.content.Context
import vad.dashing.tbox.showSafely
import vad.dashing.tbox.startActivitySafely
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import vad.dashing.tbox.MainActivityIntentHelper
import vad.dashing.tbox.MainDclLaunchMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.OverlayAccessibilityEnabler
import vad.dashing.tbox.OverlayAccessibilityService
import vad.dashing.tbox.BackgroundService
import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.ClimateControlType
import vad.dashing.tbox.GlobalCruiseControlType
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.ui.LEFT_MENU_WIDTH_STEP_DP
import vad.dashing.tbox.ui.MAX_LEFT_MENU_WIDTH_DP
import vad.dashing.tbox.ui.MIN_LEFT_MENU_WIDTH_DP
import vad.dashing.tbox.MIN_PANEL_GRID_SPACING_DP
import vad.dashing.tbox.MAX_PANEL_GRID_SPACING_DP
import vad.dashing.tbox.MIN_PANEL_LAYOUT_SNAP_DP
import vad.dashing.tbox.MAX_PANEL_LAYOUT_SNAP_DP
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.wifimodem.WifiModemModel
import vad.dashing.tbox.wifimodem.netStatusLabel
import vad.dashing.tbox.wifimodem.regStatusLabel
import vad.dashing.tbox.wifimodem.simStatusLabel
import vad.dashing.tbox.wifimodem.ModemSource
import vad.dashing.tbox.wifimodem.ModemThroughputFormat
import vad.dashing.tbox.wifimodem.WifiModemLinkStatus
import vad.dashing.tbox.internet.HuInternetProbe
import vad.dashing.tbox.internet.HuInternetStatus
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.adb.HuAdbControl
import vad.dashing.tbox.adb.HuRebootAdb
import vad.dashing.tbox.adb.HuRebootResult
import vad.dashing.tbox.update.UpdateChannel
import vad.dashing.tbox.update.UpdateViewModel
import vad.dashing.tbox.mbcan.MbCanAvailability
import vad.dashing.tbox.mbcan.MbCanDiagnostics
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId
import vad.dashing.tbox.mbcan.MbCanSignal
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.valueToString
import java.text.SimpleDateFormat
import java.util.Locale
import vad.dashing.tbox.utils.MockLocationUtils
import vad.dashing.tbox.utils.canUseMockLocation
import vad.dashing.tbox.utils.isAppSelectedAsMockProvider
import vad.dashing.tbox.esp.EspCompanionProtocol
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.esp.LocationSource
import vad.dashing.tbox.usbgnss.GnssModuleCommands
import vad.dashing.tbox.usbgnss.GnssModuleFamily
import vad.dashing.tbox.usbgnss.GnssModuleProbe
import vad.dashing.tbox.usbgnss.UsbGnssDevice
import vad.dashing.tbox.usbgnss.UsbGnssDeviceIds
import vad.dashing.tbox.usbgnss.UsbGnssDeviceScanner
import vad.dashing.tbox.usbgnss.UsbGnssRepository
import vad.dashing.tbox.drsensor.DrSensorRepository
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.location.GnssFreshness
import vad.dashing.tbox.location.HeadingFallbackStatusRepository
import vad.dashing.tbox.location.HeadingMotionDebug
import vad.dashing.tbox.location.HeadingMotionDebugChannel
import vad.dashing.tbox.location.LocationIncomingBitRate
import vad.dashing.tbox.location.PhoneTelemetryRepository
import vad.dashing.tbox.location.WheelHeadingIntegrator
import vad.dashing.tbox.location.headingMotionDebug
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
fun ModemTabContent(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onServiceCommand: (String, String, String) -> Unit,
) {
    val netState by viewModel.netState.collectAsStateWithLifecycle()
    val netValues by viewModel.netValues.collectAsStateWithLifecycle()
    val apn1State by viewModel.apn1State.collectAsStateWithLifecycle()
    val apn2State by viewModel.apn2State.collectAsStateWithLifecycle()
    val apnStatus by viewModel.apnStatus.collectAsStateWithLifecycle()
    val modemStatus by viewModel.modemStatus.collectAsStateWithLifecycle()
    val modemSource by settingsViewModel.modemSource.collectAsStateWithLifecycle()
    val wifiModemModel by settingsViewModel.wifiModemModel.collectAsStateWithLifecycle()
    val wifiModemHost by settingsViewModel.wifiModemHost.collectAsStateWithLifecycle()
    val wifiModemPassword by settingsViewModel.wifiModemPassword.collectAsStateWithLifecycle()
    val wifiModemPollIntervalSec by settingsViewModel.wifiModemPollIntervalSec.collectAsStateWithLifecycle()
    val wifiModemLinkStatus by viewModel.wifiModemLinkStatus.collectAsStateWithLifecycle()
    val huInternetProbeUrl by settingsViewModel.huInternetProbeUrl.collectAsStateWithLifecycle()
    val huInternetProbeIntervalSec by settingsViewModel.huInternetProbeIntervalSec.collectAsStateWithLifecycle()
    val huInternetProbeEnabled by settingsViewModel.huInternetProbeEnabled.collectAsStateWithLifecycle()
    val huInternetStatus by viewModel.huInternetStatus.collectAsStateWithLifecycle()
    val isAutoRestartEnabled by settingsViewModel.isAutoModemRestartEnabled.collectAsStateWithLifecycle()
    val isAutoTboxRebootEnabled by settingsViewModel.isAutoTboxRebootEnabled.collectAsStateWithLifecycle()
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()

    var hostDraft by remember(wifiModemHost) { mutableStateOf(wifiModemHost) }
    var passwordDraft by remember(wifiModemPassword) { mutableStateOf(wifiModemPassword) }
    var huInternetUrlDraft by remember(huInternetProbeUrl) { mutableStateOf(huInternetProbeUrl) }
    LaunchedEffect(wifiModemHost) { hostDraft = wifiModemHost }
    LaunchedEffect(wifiModemPassword) { passwordDraft = wifiModemPassword }
    LaunchedEffect(huInternetProbeUrl) { huInternetUrlDraft = huInternetProbeUrl }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val noDataLabel = stringResource(R.string.value_no_data)
    val connectedLabel = stringResource(R.string.value_connected)
    val disconnectedLabel = stringResource(R.string.value_disconnected)
    val formattedConnectionChangeTime = remember(netState.connectionChangeTime, noDataLabel) {
        netState.connectionChangeTime?.let { timeFormat.format(it) } ?: noDataLabel
    }
    val formattedAPN1ChangeTime = remember(apn1State.changeTime, noDataLabel) {
        apn1State.changeTime?.let { timeFormat.format(it) } ?: noDataLabel
    }
    val formattedAPN2ChangeTime = remember(apn2State.changeTime, noDataLabel) {
        apn2State.changeTime?.let { timeFormat.format(it) } ?: noDataLabel
    }

    val sourceLabel = when (modemSource) {
        ModemSource.TBOX -> stringResource(R.string.settings_modem_source_tbox)
        ModemSource.WIFI_HTTP -> stringResource(R.string.settings_modem_source_wifi_http)
    }

    val sections = ModemSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.MODEM.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_modem),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        ModemSection.Data -> R.string.modem_tab_data
                        ModemSection.Settings -> R.string.modem_tab_settings
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )

        LazyColumn(modifier = Modifier.weight(1f)) {
            when (selectedSection) {
                ModemSection.Data -> {
                    item {
                        StatusRow(
                            stringResource(R.string.settings_modem_source_title),
                            sourceLabel,
                        )
                    }
                    item { StatusHeader(stringResource(R.string.hu_internet_header)) }
                    item {
                        val statusLabel = when (huInternetStatus) {
                            HuInternetStatus.UNKNOWN -> stringResource(R.string.hu_internet_status_unknown)
                            HuInternetStatus.CHECKING -> stringResource(R.string.hu_internet_status_checking)
                            HuInternetStatus.ONLINE -> stringResource(R.string.hu_internet_status_online)
                            HuInternetStatus.OFFLINE -> stringResource(R.string.hu_internet_status_offline)
                        }
                        StatusRow(stringResource(R.string.status_hu_internet), statusLabel)
                    }
                    item { StatusHeader(stringResource(R.string.modem_sim_data_header)) }
                    item { StatusRow(stringResource(R.string.status_imei), netValues.imei) }
                    item { StatusRow(stringResource(R.string.status_iccid), netValues.iccid) }
                    item { StatusRow(stringResource(R.string.status_imsi), netValues.imsi) }
                    item { StatusRow(stringResource(R.string.status_operator), netValues.operator) }

                    item { StatusHeader(stringResource(R.string.connection_data_header)) }
                    item {
                        StatusRow(
                            stringResource(R.string.status_csq),
                            if (netState.csq != 99) netState.csq.toString() else "-",
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_signal_level),
                            if (netState.signalLevel > 0) netState.signalLevel.toString() else "-",
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_signal_dbm),
                            netState.signalDbm?.let { "$it" } ?: "-",
                        )
                    }
                    if (modemSource == ModemSource.WIFI_HTTP) {
                        item {
                            StatusRow(
                                stringResource(R.string.status_download_speed),
                                ModemThroughputFormat.formatBps(netState.downloadSpeedBps),
                            )
                        }
                        item {
                            StatusRow(
                                stringResource(R.string.status_upload_speed),
                                ModemThroughputFormat.formatBps(netState.uploadSpeedBps),
                            )
                        }
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_registration),
                            regStatusLabel(netState.regStatus),
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_sim),
                            simStatusLabel(netState.simStatus),
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_network),
                            netStatusLabel(netState.netStatus),
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_apn),
                            if (apnStatus) connectedLabel else disconnectedLabel,
                        )
                    }
                    item {
                        StatusRow(
                            stringResource(R.string.status_connection_time),
                            formattedConnectionChangeTime,
                        )
                    }

                    item { StatusHeader(stringResource(R.string.status_apn_1_header)) }
                    item {
                        StatusRow(
                            stringResource(R.string.status_apn_value),
                            valueToString(
                                apn1State.apnStatus,
                                booleanTrue = connectedLabel,
                                booleanFalse = disconnectedLabel,
                            ),
                        )
                    }
                    item { StatusRow(stringResource(R.string.status_apn_type), apn1State.apnType) }
                    item { StatusRow(stringResource(R.string.status_ip_apn), apn1State.apnIP) }
                    item { StatusRow(stringResource(R.string.status_apn_gateway), apn1State.apnGate) }
                    item { StatusRow(stringResource(R.string.status_dns1_apn), apn1State.apnDNS1) }
                    item { StatusRow(stringResource(R.string.status_dns2_apn), apn1State.apnDNS2) }
                    item {
                        StatusRow(
                            stringResource(R.string.status_change_time),
                            formattedAPN1ChangeTime,
                        )
                    }

                    item { StatusHeader(stringResource(R.string.status_apn_2_header)) }
                    item {
                        StatusRow(
                            stringResource(R.string.status_apn2_value),
                            valueToString(
                                apn2State.apnStatus,
                                booleanTrue = connectedLabel,
                                booleanFalse = disconnectedLabel,
                            ),
                        )
                    }
                    item { StatusRow(stringResource(R.string.status_apn2_type), apn2State.apnType) }
                    item { StatusRow(stringResource(R.string.status_ip_apn2), apn2State.apnIP) }
                    item { StatusRow(stringResource(R.string.status_apn2_gateway), apn2State.apnGate) }
                    item { StatusRow(stringResource(R.string.status_dns1_apn2), apn2State.apnDNS1) }
                    item { StatusRow(stringResource(R.string.status_dns2_apn2), apn2State.apnDNS2) }
                    item {
                        StatusRow(
                            stringResource(R.string.status_change_time),
                            formattedAPN2ChangeTime,
                        )
                    }
                }

                ModemSection.Settings -> {
                    item {
                        val sourceOptions = buildList {
                            if (!noTboxConnect) {
                                add(
                                    ModemSourceOption(
                                        ModemSource.TBOX,
                                        stringResource(R.string.settings_modem_source_tbox),
                                    ),
                                )
                            }
                            add(
                                ModemSourceOption(
                                    ModemSource.WIFI_HTTP,
                                    stringResource(R.string.settings_modem_source_wifi_http),
                                ),
                            )
                        }
                        val selectedSource = sourceOptions.firstOrNull { it.source == modemSource }
                            ?: sourceOptions.first()
                        SettingDropdownGeneric(
                            selectedValue = selectedSource,
                            onValueChange = { option ->
                                settingsViewModel.saveModemSourceSetting(option.source)
                            },
                            text = stringResource(R.string.settings_modem_source_title),
                            description = stringResource(R.string.settings_modem_source_desc),
                            enabled = true,
                            options = sourceOptions,
                            selectorWidth = 220.dp,
                        )
                    }
                    if (modemSource == ModemSource.WIFI_HTTP) {
                        item {
                            val modelOptions = WifiModemModel.entries.map { model ->
                                WifiModemModelOption(model, model.displayName)
                            }
                            val selectedModel = modelOptions.firstOrNull { it.model == wifiModemModel }
                                ?: modelOptions.first()
                            SettingDropdownGeneric(
                                selectedValue = selectedModel,
                                onValueChange = { option ->
                                    settingsViewModel.saveWifiModemModelSetting(option.model)
                                    if (hostDraft.isBlank() ||
                                        hostDraft == wifiModemModel.defaultHost
                                    ) {
                                        hostDraft = option.model.defaultHost
                                        settingsViewModel.saveWifiModemHostSetting(
                                            option.model.defaultHost,
                                        )
                                    }
                                },
                                text = stringResource(R.string.settings_wifi_modem_model_title),
                                description = stringResource(R.string.settings_wifi_modem_model_desc),
                                enabled = true,
                                options = modelOptions,
                                selectorWidth = 220.dp,
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = hostDraft,
                                onValueChange = { hostDraft = it },
                                label = {
                                    Text(stringResource(R.string.settings_wifi_modem_host_title))
                                },
                                supportingText = {
                                    Text(stringResource(R.string.settings_wifi_modem_host_desc))
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = passwordDraft,
                                onValueChange = { passwordDraft = it },
                                label = {
                                    Text(stringResource(R.string.settings_wifi_modem_password_title))
                                },
                                supportingText = {
                                    Text(stringResource(R.string.settings_wifi_modem_password_desc))
                                },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            )
                        }
                        if (wifiModemLinkStatus != WifiModemLinkStatus.IDLE &&
                            wifiModemLinkStatus != WifiModemLinkStatus.OK
                        ) {
                            item {
                                val linkMsg = when (wifiModemLinkStatus) {
                                    WifiModemLinkStatus.AUTH_FAILED ->
                                        stringResource(R.string.wifi_modem_link_auth_failed)
                                    WifiModemLinkStatus.UNREACHABLE ->
                                        stringResource(R.string.wifi_modem_link_unreachable)
                                    WifiModemLinkStatus.ERROR ->
                                        stringResource(R.string.wifi_modem_link_error)
                                    else -> ""
                                }
                                if (linkMsg.isNotEmpty()) {
                                    Text(
                                        text = linkMsg,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        item {
                            Button(
                                onClick = {
                                    settingsViewModel.saveWifiModemHostSetting(hostDraft)
                                    settingsViewModel.saveWifiModemPasswordSetting(passwordDraft)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(stringResource(R.string.action_save))
                            }
                        }
                    }
                    item {
                        val intervalOptions = listOf(2, 3, 5, 10, 15, 30, 60).map { sec ->
                            WifiModemPollIntervalOption(sec, sec.toString())
                        }
                        val selectedInterval = intervalOptions.firstOrNull {
                            it.seconds == wifiModemPollIntervalSec
                        } ?: intervalOptions.first { it.seconds == 5 }
                        SettingDropdownGeneric(
                            selectedValue = selectedInterval,
                            onValueChange = { option ->
                                settingsViewModel.saveWifiModemPollIntervalSecSetting(option.seconds)
                            },
                            text = stringResource(R.string.settings_modem_poll_interval_title),
                            description = stringResource(R.string.settings_modem_poll_interval_desc),
                            enabled = true,
                            options = intervalOptions,
                            selectorWidth = 160.dp,
                        )
                    }

                    item { StatusHeader(stringResource(R.string.hu_internet_header)) }
                    item {
                        SettingSwitch(
                            huInternetProbeEnabled,
                            { enabled ->
                                settingsViewModel.saveHuInternetProbeEnabledSetting(enabled)
                            },
                            stringResource(R.string.settings_hu_internet_control_title),
                            stringResource(R.string.settings_hu_internet_control_desc),
                            true,
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = huInternetUrlDraft,
                            onValueChange = { huInternetUrlDraft = it },
                            label = { Text(stringResource(R.string.settings_hu_internet_url_title)) },
                            supportingText = {
                                Text(stringResource(R.string.settings_hu_internet_url_desc))
                            },
                            singleLine = true,
                            enabled = huInternetProbeEnabled,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        )
                    }
                    item {
                        val huIntervalOptions = listOf(5, 10, 15, 30, 60).map { sec ->
                            HuInternetProbeIntervalOption(sec, sec.toString())
                        }
                        val selectedHuInterval = huIntervalOptions.firstOrNull {
                            it.seconds == huInternetProbeIntervalSec
                        } ?: huIntervalOptions.first {
                            it.seconds == HuInternetProbe.DEFAULT_INTERVAL_SEC
                        }
                        SettingDropdownGeneric(
                            selectedValue = selectedHuInterval,
                            onValueChange = { option ->
                                settingsViewModel.saveHuInternetProbeIntervalSecSetting(
                                    option.seconds,
                                )
                            },
                            text = stringResource(R.string.settings_hu_internet_interval_title),
                            description = stringResource(
                                R.string.settings_hu_internet_interval_desc,
                            ),
                            enabled = huInternetProbeEnabled,
                            options = huIntervalOptions,
                            selectorWidth = 160.dp,
                        )
                    }
                    item {
                        Button(
                            onClick = {
                                settingsViewModel.saveHuInternetProbeUrlSetting(huInternetUrlDraft)
                            },
                            enabled = huInternetProbeEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.action_save))
                        }
                    }

                    item {
                        SettingsTitle(stringResource(R.string.settings_network_control_title))
                    }
                    item {
                        val networkControlEnabled =
                            modemSource == ModemSource.WIFI_HTTP || !noTboxConnect
                        SettingSwitch(
                            isAutoRestartEnabled,
                            { enabled ->
                                settingsViewModel.saveAutoRestartSetting(enabled)
                            },
                            stringResource(R.string.settings_auto_modem_restart_title),
                            stringResource(R.string.settings_auto_modem_restart_desc),
                            networkControlEnabled,
                        )
                    }
                    item {
                        val networkControlEnabled =
                            modemSource == ModemSource.WIFI_HTTP || !noTboxConnect
                        val rebootTitle = when (modemSource) {
                            ModemSource.TBOX ->
                                stringResource(R.string.settings_auto_tbox_reboot_title)
                            ModemSource.WIFI_HTTP ->
                                stringResource(R.string.settings_auto_wifi_modem_reboot_title)
                        }
                        val rebootDesc = when (modemSource) {
                            ModemSource.TBOX ->
                                stringResource(R.string.settings_auto_tbox_reboot_desc)
                            ModemSource.WIFI_HTTP ->
                                stringResource(R.string.settings_auto_wifi_modem_reboot_desc)
                        }
                        SettingSwitch(
                            isAutoTboxRebootEnabled,
                            { enabled ->
                                settingsViewModel.saveAutoTboxRebootSetting(enabled)
                            },
                            rebootTitle,
                            rebootDesc,
                            networkControlEnabled && isAutoRestartEnabled,
                        )
                    }
                }
            }
        }

        when {
            selectedSection == ModemSection.Settings && modemSource == ModemSource.TBOX -> {
                ModemModeSelectorContent(
                    selectedMode = modemStatus,
                    onServiceCommand = onServiceCommand,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            selectedSection == ModemSection.Settings && modemSource == ModemSource.WIFI_HTTP -> {
                WifiModemControlButtonsContent(
                    dataConnected = apnStatus,
                    onServiceCommand = onServiceCommand,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private enum class ModemSection {
    Data,
    Settings,
}

@Composable
fun WifiModemControlButtonsContent(
    dataConnected: Boolean,
    onServiceCommand: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var buttonsEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(buttonsEnabled) {
        if (!buttonsEnabled) {
            delay(3000)
            buttonsEnabled = true
        }
    }
    Column(modifier = modifier.padding(top = 8.dp, bottom = 8.dp)) {
        Text(
            text = stringResource(R.string.wifi_modem_control_title),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ModeButton(
                text = stringResource(R.string.wifi_modem_data_on),
                isSelected = dataConnected,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(BackgroundService.ACTION_WIFI_MODEM_DATA_ON, "", "")
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            ModeButton(
                text = stringResource(R.string.wifi_modem_data_off),
                isSelected = !dataConnected,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(BackgroundService.ACTION_WIFI_MODEM_DATA_OFF, "", "")
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            ModeButton(
                text = stringResource(R.string.wifi_modem_reboot),
                isSelected = false,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(BackgroundService.ACTION_WIFI_MODEM_REBOOT, "", "")
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f),
            )
        }
    }
}



@Composable
fun ModemModeSelectorContent(
    selectedMode: Int,
    onServiceCommand: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var buttonsEnabled by remember { mutableStateOf(true) }

    LaunchedEffect(buttonsEnabled) {
        if (!buttonsEnabled) {
            delay(1000)
            buttonsEnabled = true
        }
    }

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.modem_mode_title),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ModeButton(
                text = stringResource(R.string.modem_mode_enabled),
                isSelected = selectedMode == 1,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(
                            BackgroundService.ACTION_MODEM_ON,
                            "",
                            ""
                        )
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            ModeButton(
                text = stringResource(R.string.modem_mode_flight),
                isSelected = selectedMode == 4,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(
                            BackgroundService.ACTION_MODEM_FLY,
                            "",
                            ""
                        )
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            ModeButton(
                text = stringResource(R.string.modem_mode_disabled),
                isSelected = selectedMode == 0,
                onClick = {
                    if (buttonsEnabled) {
                        buttonsEnabled = false
                        onServiceCommand(
                            BackgroundService.ACTION_MODEM_OFF,
                            "",
                            ""
                        )
                    }
                },
                enabled = buttonsEnabled,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun SettingsTabContent(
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
    val isAutoRestartEnabled by settingsViewModel.isAutoModemRestartEnabled.collectAsStateWithLifecycle()
    val isAutoTboxRebootEnabled by settingsViewModel.isAutoTboxRebootEnabled.collectAsStateWithLifecycle()
    val isAutoSuspendTboxAppEnabled by settingsViewModel.isAutoSuspendTboxAppEnabled.collectAsStateWithLifecycle()
    val isAutoSuspendTboxMdcEnabled by settingsViewModel.isAutoSuspendTboxMdcEnabled.collectAsStateWithLifecycle()
    val isAutoSuspendTboxSwdEnabled by settingsViewModel.isAutoSuspendTboxSwdEnabled.collectAsStateWithLifecycle()
    val isAutoStopTboxAppEnabled by settingsViewModel.isAutoStopTboxAppEnabled.collectAsStateWithLifecycle()
    val isAutoStopTboxMdcEnabled by settingsViewModel.isAutoStopTboxMdcEnabled.collectAsStateWithLifecycle()
    val isAutoPreventTboxRestartEnabled by settingsViewModel.isAutoPreventTboxRestartEnabled.collectAsStateWithLifecycle()
    val isGetCanFrameEnabled by settingsViewModel.isGetCanFrameEnabled.collectAsStateWithLifecycle()
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()
    val isGetCycleSignalEnabled by settingsViewModel.isGetCycleSignalEnabled.collectAsStateWithLifecycle()
    val isWidgetShowIndicatorEnabled by settingsViewModel.isWidgetShowIndicatorEnabled.collectAsStateWithLifecycle()
    val isWidgetShowLocIndicatorEnabled by settingsViewModel.isWidgetShowLocIndicatorEnabled.collectAsStateWithLifecycle()
    val isExpertModeEnabled by settingsViewModel.isExpertModeEnabled.collectAsStateWithLifecycle()
    val huAdbState by HuAdbControl.state.collectAsStateWithLifecycle()
    val huAdbError by HuAdbControl.lastError.collectAsStateWithLifecycle()
    val headUnitCanMode by settingsViewModel.headUnitCanMode.collectAsStateWithLifecycle()
    val cruiseControlType by settingsViewModel.cruiseControlType.collectAsStateWithLifecycle()
    val climateControlType by settingsViewModel.climateControlType.collectAsStateWithLifecycle()
    val launchMainInStockAppWindow by
        settingsViewModel.launchMainInStockAppWindow.collectAsStateWithLifecycle()
    val launchMainDclMode by
        settingsViewModel.launchMainDclMode.collectAsStateWithLifecycle()
    val huCaCertsAutoInstall by settingsViewModel.huCaCertsAutoInstall.collectAsStateWithLifecycle()
    val huAppNetworkAutoOpen by settingsViewModel.huAppNetworkAutoOpen.collectAsStateWithLifecycle()
    val huDspMode by settingsViewModel.huDspMode.collectAsStateWithLifecycle()
    val huDspAutoApply by settingsViewModel.huDspAutoApply.collectAsStateWithLifecycle()
    val huUsbAudioAutoApply by settingsViewModel.huUsbAudioAutoApply.collectAsStateWithLifecycle()
    val appDexoptAuto by settingsViewModel.appDexoptAuto.collectAsStateWithLifecycle()
    val isMbCanDiagnosticsEnabled by MbCanDiagnostics.enabled.collectAsStateWithLifecycle()
    val isMbCanDeepDiagnosticsEnabled by MbCanDiagnostics.deepEnabled.collectAsStateWithLifecycle()

    val dashboardCols by settingsViewModel.dashboardCols.collectAsStateWithLifecycle()
    val dashboardRows by settingsViewModel.dashboardRows.collectAsStateWithLifecycle()
    val dashboardGridSpacingDp by settingsViewModel.dashboardGridSpacingDp.collectAsStateWithLifecycle()
    val dashboardChart by settingsViewModel.dashboardChart.collectAsStateWithLifecycle()

    val canDataSaveCount by settingsViewModel.canDataSaveCount.collectAsStateWithLifecycle()
    val fuelTankLiters by settingsViewModel.fuelTankLiters.collectAsStateWithLifecycle()
    var miscTankLitersDraft by remember { mutableStateOf(fuelTankLiters.toString()) }
    LaunchedEffect(fuelTankLiters) {
        miscTankLitersDraft = fuelTankLiters.toString()
    }
    val splitTripTimeMinutes by settingsViewModel.splitTripTimeMinutes.collectAsStateWithLifecycle()
    var splitTripTimeDraft by remember { mutableStateOf(splitTripTimeMinutes.toString()) }
    LaunchedEffect(splitTripTimeMinutes) {
        splitTripTimeDraft = splitTripTimeMinutes.toString()
    }
    var canDataSaveCountDraft by remember { mutableStateOf(canDataSaveCount.toString()) }
    LaunchedEffect(canDataSaveCount) {
        canDataSaveCountDraft = canDataSaveCount.toString()
    }
    val trackRefuels by settingsViewModel.trackRefuels.collectAsStateWithLifecycle()
    val wheelPressurePersistAcrossStops by settingsViewModel.wheelPressurePersistAcrossStops.collectAsStateWithLifecycle()
    val uiClickSoundsEnabled by settingsViewModel.uiClickSoundsEnabled.collectAsStateWithLifecycle()
    val followSystemDayNight by settingsViewModel.followSystemDayNight.collectAsStateWithLifecycle()
    val appFontFamilyId by settingsViewModel.appFontFamilyId.collectAsStateWithLifecycle()
    val leftMenuWidthDp by settingsViewModel.leftMenuWidthDp.collectAsStateWithLifecycle()
    val appTextSizeScales by settingsViewModel.appTextSizeScales.collectAsStateWithLifecycle()
    val updateChannel by settingsViewModel.updateChannel.collectAsStateWithLifecycle()
    val updateCheckEnabled by settingsViewModel.updateCheckEnabled.collectAsStateWithLifecycle()

    val tboxConnected by viewModel.tboxConnected.collectAsStateWithLifecycle()

    val scrollState = rememberScrollState()

    val context = LocalContext.current
    val warningTitle = stringResource(R.string.warning_title)
    val warningSuspendStop = stringResource(R.string.warning_suspend_stop_manual_reboot)
    val expertModeWarning = stringResource(R.string.settings_expert_mode_warning_desc)

    LaunchedEffect(headUnitCanMode) {
        UniversalCanRepository.setMode(headUnitCanMode)
        UniversalCanRepository.warmUpAvailabilityForUi()
    }

    LaunchedEffect(Unit) {
        settingsViewModel.refreshHuAdbState()
    }

    val huAdbErrorTitle = stringResource(R.string.settings_adb_apply_error_title)
    LaunchedEffect(huAdbError) {
        if (huAdbError != null) {
            showAlertDialog(huAdbErrorTitle, huAdbError!!, context)
            settingsViewModel.consumeHuAdbError()
        }
    }

    var restartButtonEnabled by remember { mutableStateOf(true) }

    var backgroundServiceRestartButtonEnabled by remember { mutableStateOf(true) }

    var huRebootButtonEnabled by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()
    val huRebootErrorTitle = stringResource(R.string.hu_reboot_error_title)
    val huRebootErrorNoSu = stringResource(R.string.hu_reboot_error_nosu)
    val huRebootErrorFailed = stringResource(R.string.hu_reboot_error_failed)
    val mbCanAvailability by UniversalCanRepository.availability.collectAsStateWithLifecycle()
    val mbCanAvailable = mbCanAvailability is MbCanAvailability.Available

    var showExportBackupDialog by remember { mutableStateOf(false) }
    var showExportBackupNoTripsDialog by remember { mutableStateOf(false) }
    var showImportBackupDialog by remember { mutableStateOf(false) }
    var showLeftMenuConfigDialog by remember { mutableStateOf(false) }
    var showUiIconSettingsDialog by remember { mutableStateOf(false) }
    var showNoTboxConnectCanDialog by remember { mutableStateOf(false) }
    var showKeyPressDiagnosticsDialog by remember { mutableStateOf(false) }
    var showExpertRawGetSetDialog by remember { mutableStateOf(false) }
    var showHuSpecialOptionsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(restartButtonEnabled) {
        if (!restartButtonEnabled) {
            delay(15000)
            restartButtonEnabled = true
        }
    }

    LaunchedEffect(backgroundServiceRestartButtonEnabled) {
        if (!backgroundServiceRestartButtonEnabled) {
            delay(15000)
            backgroundServiceRestartButtonEnabled = true
        }
    }

    LaunchedEffect(huRebootButtonEnabled) {
        if (!huRebootButtonEnabled) {
            delay(300_000L)
            huRebootButtonEnabled = true
        }
    }

    val sections = SettingsSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.SETTINGS.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        SettingsSection.CAR -> R.string.settings_tab_car
                        SettingsSection.TRIPS -> R.string.settings_tab_trips
                        SettingsSection.INTERFACE -> R.string.settings_tab_interface
                        SettingsSection.SYSTEM -> R.string.settings_tab_system
                        SettingsSection.API -> R.string.settings_tab_api
                        SettingsSection.HOTSPOT -> R.string.settings_tab_hotspot
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {
            when (selectedSection) {
                SettingsSection.CAR -> {
        SettingsTitle(stringResource(R.string.settings_hu_type_title))
        Text(
            text = stringResource(R.string.settings_hu_type_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModeButton(
                text = stringResource(R.string.settings_hu_type_android9),
                isSelected = headUnitCanMode == HeadUnitCanMode.Android9MbCan,
                onClick = { settingsViewModel.saveHeadUnitCanMode(HeadUnitCanMode.Android9MbCan) },
                enabled = true,
                modifier = Modifier.weight(1f)
            )
            ModeButton(
                text = stringResource(R.string.settings_hu_type_android10),
                isSelected = headUnitCanMode == HeadUnitCanMode.Android10Vhal,
                onClick = { settingsViewModel.saveHeadUnitCanMode(HeadUnitCanMode.Android10Vhal) },
                enabled = true,
                modifier = Modifier.weight(1f)
            )
        }
        val dclEnvEnabled by
            settingsViewModel.dclLauncherEnvironmentEnabled.collectAsStateWithLifecycle()
        val dclApiAvailable by
            vad.dashing.tbox.dcl.DclLauncherApiRepository.available.collectAsStateWithLifecycle()
        val dclCapabilities by
            vad.dashing.tbox.dcl.DclLauncherApiRepository.capabilities.collectAsStateWithLifecycle()
        val resources = LocalResources.current
        SettingSwitch(
            dclEnvEnabled,
            { enabled -> settingsViewModel.saveDclLauncherEnvironmentEnabled(enabled) },
            stringResource(R.string.settings_dcl_launcher_environment_title),
            stringResource(R.string.settings_dcl_launcher_environment_desc),
            true,
        )
        Text(
            text = if (dclApiAvailable) {
                stringResource(
                    R.string.settings_dcl_launcher_api_status_available,
                    dclCapabilities?.apiVersion ?: 1,
                )
            } else {
                stringResource(R.string.settings_dcl_launcher_api_status_unavailable)
            },
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val dclSmartAcc by
            vad.dashing.tbox.dcl.DclLauncherApiRepository.smartAccState.collectAsStateWithLifecycle()
        var smartAccBusy by remember { mutableStateOf(false) }
        val smartAccControlsEnabled = dclApiAvailable && !smartAccBusy
        val naLabel = stringResource(R.string.settings_dcl_smart_acc_value_na)
        fun kmhOrNa(value: Int?): String =
            if (value == null) {
                naLabel
            } else {
                resources.getString(R.string.settings_dcl_smart_acc_kmh, value)
            }
        SettingsTitle(stringResource(R.string.settings_dcl_smart_acc_title))
        Text(
            text = stringResource(R.string.settings_dcl_smart_acc_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (!dclApiAvailable) {
            Text(
                text = stringResource(R.string.settings_dcl_smart_acc_unavailable),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        } else {
            SettingSwitch(
                dclSmartAcc?.smartAccActive == true,
                { enabled ->
                    if (smartAccBusy) return@SettingSwitch
                    smartAccBusy = true
                    coroutineScope.launch {
                        val result = vad.dashing.tbox.dcl.DclLauncherApiRepository.setSmartAcc(
                            enabled = enabled,
                            context = context,
                        )
                        smartAccBusy = false
                        if (result !is vad.dashing.tbox.dcl.DclCallResult.Ok) {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.settings_dcl_smart_acc_error),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                stringResource(R.string.settings_dcl_smart_acc_active),
                "",
                smartAccControlsEnabled,
            )
            SettingSwitch(
                dclSmartAcc?.smartAccConfigEnabled == true,
                { enabled ->
                    if (smartAccBusy) return@SettingSwitch
                    smartAccBusy = true
                    coroutineScope.launch {
                        val currentActive = dclSmartAcc?.smartAccActive == true
                        val result = vad.dashing.tbox.dcl.DclLauncherApiRepository.setSmartAcc(
                            enabled = currentActive,
                            configEnabled = enabled,
                            context = context,
                        )
                        smartAccBusy = false
                        if (result !is vad.dashing.tbox.dcl.DclCallResult.Ok) {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.settings_dcl_smart_acc_error),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
                stringResource(R.string.settings_dcl_smart_acc_config),
                stringResource(R.string.settings_dcl_smart_acc_config_desc),
                smartAccControlsEnabled,
            )
            Text(
                text = stringResource(
                    R.string.settings_dcl_smart_acc_cruise_state,
                    dclSmartAcc?.cruiseState?.takeIf { it.isNotBlank() } ?: naLabel,
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                text = stringResource(
                    R.string.settings_dcl_smart_acc_limit,
                    kmhOrNa(dclSmartAcc?.effectiveSpeedLimit),
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                text = stringResource(
                    R.string.settings_dcl_smart_acc_offset,
                    kmhOrNa(dclSmartAcc?.adasAccSpeedOffset),
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                text = stringResource(
                    R.string.settings_dcl_smart_acc_target,
                    kmhOrNa(dclSmartAcc?.targetSpeed),
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        var showBulkConvertConfirm by remember { mutableStateOf(false) }
        var bulkConvertBusy by remember { mutableStateOf(false) }
        OutlinedButton(
            onClick = { showBulkConvertConfirm = true },
            enabled = !bulkConvertBusy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_dcl_bulk_convert_button),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        if (showBulkConvertConfirm) {
            var previewText by remember {
                mutableStateOf(
                    resources.getString(R.string.settings_dcl_bulk_convert_confirm_loading),
                )
            }
            LaunchedEffect(Unit) {
                val preview = runCatching {
                    settingsViewModel.previewDclBulkConvertCounts()
                }.getOrNull()
                previewText = if (preview == null) {
                    resources.getString(R.string.settings_dcl_bulk_convert_confirm_error)
                } else {
                    resources.getString(
                        R.string.settings_dcl_bulk_convert_confirm_body,
                        preview.shortcutCount,
                        preview.automationActionCount,
                    )
                }
            }
            AlertDialog(
                onDismissRequest = { if (!bulkConvertBusy) showBulkConvertConfirm = false },
                title = {
                    Text(stringResource(R.string.settings_dcl_bulk_convert_confirm_title))
                },
                text = {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.tboxBody,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = !bulkConvertBusy,
                        onClick = {
                            bulkConvertBusy = true
                            settingsViewModel.bulkConvertLaunchModesToDclOrdinary { shortcuts, autos ->
                                bulkConvertBusy = false
                                showBulkConvertConfirm = false
                                Toast.makeText(
                                    context,
                                    resources.getString(
                                        R.string.settings_dcl_bulk_convert_done,
                                        shortcuts,
                                        autos,
                                    ),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_dcl_bulk_convert_confirm_ok))
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !bulkConvertBusy,
                        onClick = { showBulkConvertConfirm = false },
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
        }
        if (MainActivityIntentHelper.shouldShowMainDclLaunchModePicker(dclEnvEnabled)) {
            SettingsTitle(stringResource(R.string.settings_launch_main_dcl_mode_title))
            Text(
                text = stringResource(R.string.settings_launch_main_dcl_mode_desc),
                style = MaterialTheme.typography.tboxBody,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeButton(
                    text = stringResource(R.string.settings_launch_main_dcl_mode_fullscreen),
                    isSelected = launchMainDclMode == MainDclLaunchMode.FULLSCREEN,
                    onClick = {
                        settingsViewModel.saveLaunchMainDclMode(MainDclLaunchMode.FULLSCREEN)
                    },
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ModeButton(
                    text = stringResource(R.string.settings_launch_main_dcl_mode_full_width),
                    isSelected = launchMainDclMode == MainDclLaunchMode.FULL_WIDTH,
                    onClick = {
                        settingsViewModel.saveLaunchMainDclMode(MainDclLaunchMode.FULL_WIDTH)
                    },
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ModeButton(
                    text = stringResource(R.string.settings_launch_main_dcl_mode_app_area),
                    isSelected = launchMainDclMode == MainDclLaunchMode.APP_AREA,
                    onClick = {
                        settingsViewModel.saveLaunchMainDclMode(MainDclLaunchMode.APP_AREA)
                    },
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val showMainAppWindowSwitch =
                MainActivityIntentHelper.shouldShowMainAppWindowSwitch(
                    headUnitIsAndroid10 = headUnitCanMode == HeadUnitCanMode.Android10Vhal,
                    dclApiAvailable = dclApiAvailable,
                    dclEnvironmentEnabled = dclEnvEnabled,
                )
            if (showMainAppWindowSwitch) {
                SettingSwitch(
                    launchMainInStockAppWindow,
                    { enabled -> settingsViewModel.saveLaunchMainInStockAppWindow(enabled) },
                    stringResource(R.string.settings_launch_main_in_stock_app_window_title),
                    stringResource(R.string.settings_launch_main_in_stock_app_window_desc),
                    true,
                )
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_cruise_type_title))
        Text(
            text = stringResource(R.string.settings_cruise_type_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModeButton(
                text = stringResource(R.string.settings_cruise_type_ccs),
                isSelected = cruiseControlType == GlobalCruiseControlType.CCS,
                onClick = { settingsViewModel.saveCruiseControlType(GlobalCruiseControlType.CCS) },
                enabled = true,
                modifier = Modifier.weight(1f),
            )
            ModeButton(
                text = stringResource(R.string.settings_cruise_type_acc),
                isSelected = cruiseControlType == GlobalCruiseControlType.ACC,
                onClick = { settingsViewModel.saveCruiseControlType(GlobalCruiseControlType.ACC) },
                enabled = true,
                modifier = Modifier.weight(1f),
            )
        }
        SettingsTitle(stringResource(R.string.settings_climate_type_title))
        Text(
            text = stringResource(R.string.settings_climate_type_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModeButton(
                text = stringResource(R.string.settings_climate_type_ordinary),
                isSelected = climateControlType == ClimateControlType.ORDINARY_AC,
                onClick = {
                    settingsViewModel.saveClimateControlType(ClimateControlType.ORDINARY_AC)
                },
                enabled = true,
                modifier = Modifier.weight(1f),
            )
            ModeButton(
                text = stringResource(R.string.settings_climate_type_single),
                isSelected = climateControlType == ClimateControlType.SINGLE_ZONE,
                onClick = {
                    settingsViewModel.saveClimateControlType(ClimateControlType.SINGLE_ZONE)
                },
                enabled = true,
                modifier = Modifier.weight(1f),
            )
            ModeButton(
                text = stringResource(R.string.settings_climate_type_dual),
                isSelected = climateControlType == ClimateControlType.DUAL_ZONE,
                onClick = {
                    settingsViewModel.saveClimateControlType(ClimateControlType.DUAL_ZONE)
                },
                enabled = true,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_data_from_tbox_title))
        SettingSwitch(
            noTboxConnect,
            { enabled ->
                if (enabled) {
                    showNoTboxConnectCanDialog = true
                } else {
                    settingsViewModel.saveNoTboxConnectSetting(false)
                }
            },
            stringResource(R.string.settings_no_tbox_connect_title),
            stringResource(R.string.settings_no_tbox_connect_desc),
            true
        )
        SettingSwitch(
            isGetCanFrameEnabled,
            { enabled ->
                settingsViewModel.saveGetCanFrameSetting(enabled)
            },
            stringResource(R.string.settings_get_can_data_title),
            "",
            !noTboxConnect
        )
        if (!noTboxConnect) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_prevent_reboot_title))
        SettingSwitch(
            isAutoSuspendTboxAppEnabled,
            { enabled ->
                settingsViewModel.saveAutoSuspendTboxAppSetting(enabled)
                if (enabled && isAutoStopTboxAppEnabled) {
                    settingsViewModel.saveAutoStopTboxAppSetting(false)
                    showAlertDialog(
                        warningTitle,
                        warningSuspendStop,
                        context
                    )
                }
            },
            stringResource(R.string.settings_auto_suspend_app_title),
            stringResource(R.string.settings_auto_suspend_app_desc),
            !noTboxConnect
        )
        SettingSwitch(
            isAutoStopTboxAppEnabled,
            { enabled ->
                settingsViewModel.saveAutoStopTboxAppSetting(enabled)
                if (enabled && isAutoSuspendTboxAppEnabled) {
                    settingsViewModel.saveAutoSuspendTboxAppSetting(false)
                    showAlertDialog(
                        warningTitle,
                        warningSuspendStop,
                        context
                    )
                }
            },
            stringResource(R.string.settings_auto_stop_app_title),
            stringResource(R.string.settings_auto_stop_app_desc),
            !noTboxConnect
        )

        SettingSwitch(
            isAutoSuspendTboxMdcEnabled,
            { enabled ->
                settingsViewModel.saveAutoSuspendTboxMdcSetting(enabled)
                if (enabled && isAutoStopTboxMdcEnabled) {
                    settingsViewModel.saveAutoStopTboxMdcSetting(false)
                    showAlertDialog(
                        warningTitle,
                        warningSuspendStop,
                        context
                    )
                }
            },
            stringResource(R.string.settings_auto_suspend_mdc_title),
            stringResource(R.string.settings_auto_suspend_mdc_desc),
            !noTboxConnect
        )
        SettingSwitch(
            isAutoStopTboxMdcEnabled,
            { enabled ->
                settingsViewModel.saveAutoStopTboxMdcSetting(enabled)
                if (enabled && isAutoSuspendTboxMdcEnabled) {
                    settingsViewModel.saveAutoSuspendTboxMdcSetting(false)
                    showAlertDialog(
                        warningTitle,
                        warningSuspendStop,
                        context
                    )
                }
            },
            stringResource(R.string.settings_auto_stop_mdc_title),
            stringResource(R.string.settings_auto_stop_mdc_desc),
            !noTboxConnect
        )

        SettingSwitch(
            isAutoSuspendTboxSwdEnabled,
            { enabled ->
                settingsViewModel.saveAutoSuspendTboxSwdSetting(enabled)
            },
            stringResource(R.string.settings_auto_suspend_swd_title),
            "",
            !noTboxConnect
        )

        SettingSwitch(
            isAutoPreventTboxRestartEnabled,
            { enabled ->
                settingsViewModel.saveAutoPreventTboxRestartSetting(enabled)
            },
            stringResource(R.string.settings_auto_prevent_restart_swd_title),
            stringResource(R.string.settings_auto_prevent_restart_swd_desc),
            !noTboxConnect
        )
        }
                }

                SettingsSection.INTERFACE -> {
        SettingsTitle(stringResource(R.string.settings_overlay_widgets_title))
        SettingSwitch(
            isWidgetShowIndicatorEnabled,
            { enabled ->
                settingsViewModel.saveWidgetShowIndicatorSetting(enabled)
            },
            stringResource(R.string.settings_widget_connection_indicator_title),
            stringResource(R.string.settings_widget_connection_indicator_desc),
            true
        )
        SettingSwitch(
            isWidgetShowLocIndicatorEnabled,
            { enabled ->
                settingsViewModel.saveWidgetShowLocIndicatorSetting(enabled)
            },
            stringResource(R.string.settings_widget_location_indicator_title),
            stringResource(R.string.settings_widget_location_indicator_desc),
            true
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_dashboard_screen_title))
        SettingSwitch(
            dashboardChart,
            { enabled ->
                settingsViewModel.saveDashboardChart(enabled)
            },
            stringResource(R.string.settings_dashboard_chart_title),
            "",
            true
        )
        SettingDropdownGeneric(
            dashboardRows,
            { rows ->
                settingsViewModel.saveDashboardRows(rows)
            },
            stringResource(R.string.settings_dashboard_rows_title),
            "",
            true,
            SettingsManager.MAIN_TAB_DASHBOARD_GRID_OPTIONS
        )
        SettingDropdownGeneric(
            dashboardCols,
            { cols ->
                settingsViewModel.saveDashboardCols(cols)
            },
            stringResource(R.string.settings_dashboard_cols_title),
            "",
            true,
            SettingsManager.MAIN_TAB_DASHBOARD_GRID_OPTIONS
        )
        SettingSliderInt(
            value = dashboardGridSpacingDp,
            onValueChange = { settingsViewModel.saveDashboardGridSpacingDp(it) },
            text = stringResource(
                R.string.settings_dashboard_grid_spacing_title,
                dashboardGridSpacingDp,
            ),
            description = stringResource(R.string.settings_dashboard_grid_spacing_desc),
            minValue = MIN_PANEL_GRID_SPACING_DP,
            maxValue = MAX_PANEL_GRID_SPACING_DP,
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_left_menu_title))
        Button(
            onClick = rememberWrappedOnClick { showLeftMenuConfigDialog = true },
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            Text(stringResource(R.string.settings_left_menu_edit), style = MaterialTheme.typography.tboxButton)
        }
        Button(
            onClick = rememberWrappedOnClick { showUiIconSettingsDialog = true },
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            Text(
                stringResource(R.string.settings_ui_icons_open),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        SettingSliderInt(
            value = leftMenuWidthDp,
            onValueChange = { settingsViewModel.saveLeftMenuWidthDp(it) },
            text = stringResource(R.string.settings_left_menu_width_title, leftMenuWidthDp),
            description = stringResource(R.string.settings_left_menu_width_desc),
            minValue = MIN_LEFT_MENU_WIDTH_DP,
            maxValue = MAX_LEFT_MENU_WIDTH_DP,
            step = LEFT_MENU_WIDTH_STEP_DP,
        )
        SettingAppFontFamily(
            selectedFontFamilyId = appFontFamilyId,
            onFontFamilyIdChange = { settingsViewModel.saveAppFontFamilyId(it) },
            text = stringResource(R.string.settings_app_font_family_title),
            description = stringResource(R.string.settings_app_font_family_desc),
            enabled = true,
            selectorWidth = 250.dp
        )
        SettingTextSizeScales(
            scales = appTextSizeScales,
            onScalesChange = { settingsViewModel.saveAppTextSizeScales(it) },
        )
        SettingSwitch(
            uiClickSoundsEnabled,
            { enabled -> settingsViewModel.saveUiClickSoundsEnabled(enabled) },
            stringResource(R.string.settings_ui_click_sounds_title),
            stringResource(R.string.settings_ui_click_sounds_desc),
            true
        )
        SettingSwitch(
            followSystemDayNight,
            { enabled -> settingsViewModel.saveFollowSystemDayNight(enabled) },
            stringResource(R.string.settings_follow_system_day_night_title),
            stringResource(R.string.settings_follow_system_day_night_desc),
            true
        )

                }

                SettingsSection.TRIPS -> {
        SettingsTitle(stringResource(R.string.settings_trips_fuel_title))
        CalibrationIntCommitField(
            title = stringResource(R.string.settings_fuel_tank_liters_title),
            description = stringResource(R.string.refuels_calibration_tank_hint),
            draft = miscTankLitersDraft,
            onDraftChange = { miscTankLitersDraft = it },
            savedValue = fuelTankLiters,
            minValue = 1,
            maxValue = 500,
            onCommit = { value ->
                appDataViewModel.applyFuelTankChangeWithCalibrationReset(value)
            },
        )
        CalibrationIntCommitField(
            title = stringResource(R.string.settings_split_trip_time_title),
            description = "",
            draft = splitTripTimeDraft,
            onDraftChange = { splitTripTimeDraft = it },
            savedValue = splitTripTimeMinutes,
            minValue = 1,
            maxValue = 100000,
            onCommit = { value -> settingsViewModel.saveSplitTripTimeMinutes(value) },
        )
        SettingSwitch(
            trackRefuels,
            { enabled -> settingsViewModel.saveTrackRefuels(enabled) },
            stringResource(R.string.settings_track_refuels_title),
            stringResource(R.string.settings_track_refuels_desc),
            true
        )
        SettingSwitch(
            wheelPressurePersistAcrossStops,
            { enabled -> settingsViewModel.saveWheelPressurePersistAcrossStops(enabled) },
            stringResource(R.string.settings_wheel_pressure_persist_title),
            stringResource(R.string.settings_wheel_pressure_persist_desc),
            true
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        WheelPulseCalibrationSection(settingsViewModel = settingsViewModel)
                }

                SettingsSection.SYSTEM -> {
        Button(
            onClick = rememberWrappedOnClick { settingsViewModel.openPermissionsDialog() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_permissions_button),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        Text(
            text = stringResource(R.string.settings_permissions_button_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        AppDexoptSettingsCard(
            autoCompile = appDexoptAuto,
            onAutoCompileChange = settingsViewModel::saveAppDexoptAuto,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        CamdKeepAvmSystemSwitch()
        SettingsTitle(stringResource(R.string.settings_expert_section_title))
        Button(
            onClick = rememberWrappedOnClick { showKeyPressDiagnosticsDialog = true },
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            Text(
                stringResource(R.string.key_press_diagnostics_open),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        SettingSwitch(
            isExpertModeEnabled,
            { enabled ->
                settingsViewModel.saveExpertModeSetting(enabled)
                if (enabled) {
                    showAlertDialog(
                        warningTitle,
                        expertModeWarning,
                        context
                    )
                }
            },
            stringResource(R.string.settings_expert_mode_title),
            "",
            true
        )
        SettingSwitch(
            huAdbState.tcpEnabled,
            { enabled ->
                settingsViewModel.setHuAdbTcpEnabled(enabled)
            },
            stringResource(R.string.settings_adb_tcp_title),
            stringResource(R.string.settings_adb_tcp_desc),
            !huAdbState.readFailed
        )

        if (isExpertModeEnabled) {
            SettingSwitch(
                isMbCanDiagnosticsEnabled,
                { enabled ->
                    setMbCanDiagnostics(context, enabled)
                },
                stringResource(R.string.settings_mbcan_diagnostics_title),
                stringResource(R.string.settings_mbcan_diagnostics_desc),
                true
            )
            SettingSwitch(
                isMbCanDeepDiagnosticsEnabled,
                { enabled -> setMbCanDeepDiagnostics(context, enabled) },
                stringResource(R.string.settings_mbcan_deep_diagnostics_title),
                stringResource(R.string.settings_mbcan_deep_diagnostics_desc),
                true
            )
            Button(
                onClick = rememberWrappedOnClick { showExpertRawGetSetDialog = true },
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.expert_raw_get_set_open),
                    style = MaterialTheme.typography.tboxButton,
                )
            }
            if (headUnitCanMode == HeadUnitCanMode.Android10Vhal) {
                Button(
                    onClick = rememberWrappedOnClick { showHuSpecialOptionsDialog = true },
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    Text(
                        stringResource(R.string.hu_special_options_open),
                        style = MaterialTheme.typography.tboxButton,
                    )
                }
            }
            SettingSwitch(
                huAdbState.usbEnabled,
                { enabled ->
                    settingsViewModel.setHuAdbUsbEnabled(context, enabled)
                },
                stringResource(R.string.settings_adb_usb_title),
                stringResource(R.string.settings_adb_usb_desc),
                !huAdbState.readFailed
            )
            CalibrationIntCommitField(
                title = stringResource(R.string.settings_can_frames_count_title),
                description = "",
                draft = canDataSaveCountDraft,
                onDraftChange = { canDataSaveCountDraft = it },
                savedValue = canDataSaveCount,
                minValue = 1,
                maxValue = 3600,
                onCommit = { value -> settingsViewModel.saveCanDataSaveCount(value) },
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_update_title))
        SettingSwitch(
            updateCheckEnabled,
            { enabled ->
                settingsViewModel.saveUpdateCheckEnabled(enabled)
            },
            stringResource(R.string.settings_update_check_enabled_title),
            stringResource(R.string.settings_update_check_enabled_desc),
            true,
        )
        val releaseChannelLabel = stringResource(R.string.update_channel_release)
        val developmentChannelLabel = stringResource(R.string.update_channel_development)
        val updateChannelOptions = remember(releaseChannelLabel, developmentChannelLabel) {
            listOf(
                UpdateChannelDropdownOption(UpdateChannel.RELEASE, releaseChannelLabel),
                UpdateChannelDropdownOption(UpdateChannel.DEVELOPMENT, developmentChannelLabel),
            )
        }
        val selectedUpdateChannelOption = remember(updateChannel, updateChannelOptions) {
            updateChannelOptions.first { it.channel == updateChannel }
        }
        SettingDropdownGeneric(
            selectedValue = selectedUpdateChannelOption,
            onValueChange = { option ->
                updateViewModel.saveUpdateChannel(option.channel)
            },
            text = stringResource(R.string.settings_update_channel_title),
            description = stringResource(R.string.settings_update_channel_desc),
            enabled = true,
            options = updateChannelOptions,
            selectorWidth = 250.dp,
        )
        Button(
            onClick = rememberWrappedOnClick { updateViewModel.checkForUpdate(force = true) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_update_check_button),
                style = MaterialTheme.typography.tboxButton,
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_backup_title))
        Text(
            text = stringResource(R.string.settings_backup_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = rememberWrappedOnClick { showExportBackupDialog = true },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_export),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
            Button(
                onClick = rememberWrappedOnClick { showImportBackupDialog = true },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_import),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
        }
        Button(
            onClick = rememberWrappedOnClick { showExportBackupNoTripsDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_backup_export_without_trips),
                style = MaterialTheme.typography.tboxButton,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Button(
            onClick = rememberWrappedOnClick {
                if (backgroundServiceRestartButtonEnabled) {
                    backgroundServiceRestartButtonEnabled = false
                    onServiceCommand(
                        BackgroundService.ACTION_RESTART,
                        "",
                        "",
                    )
                }
            },
            enabled = backgroundServiceRestartButtonEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.button_restart_background_service),
                style = MaterialTheme.typography.tboxButton,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = rememberWrappedOnClick {
                    if (restartButtonEnabled) {
                        restartButtonEnabled = false
                        onTboxRestartClick()
                    }
                },
                enabled = restartButtonEnabled && tboxConnected,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.button_reboot_tbox),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
            Button(
                onClick = rememberWrappedOnClick {
                    if (huRebootButtonEnabled) {
                        huRebootButtonEnabled = false
                        when (headUnitCanMode) {
                            HeadUnitCanMode.Android9MbCan -> sendSetMbCanProperty(
                                context,
                                MbCanKnownVehiclePropertyId.SYSTEM_REBOOT,
                                MbCanKnownVehiclePropertyId.SYSTEM_REBOOT_VALUE,
                            )
                            HeadUnitCanMode.Android10Vhal -> coroutineScope.launch {
                                val message = when (val result = HuRebootAdb.reboot(context)) {
                                    HuRebootResult.Sent -> null
                                    HuRebootResult.NoSu -> huRebootErrorNoSu
                                    is HuRebootResult.Failed -> huRebootErrorFailed.format(result.detail)
                                }
                                if (message != null) {
                                    huRebootButtonEnabled = true
                                    showAlertDialog(huRebootErrorTitle, message, context)
                                }
                            }
                        }
                    }
                },
                enabled = huRebootButtonEnabled && when (headUnitCanMode) {
                    HeadUnitCanMode.Android9MbCan -> mbCanAvailable
                    HeadUnitCanMode.Android10Vhal -> true
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.button_reboot_hu),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
        }
                }

                SettingsSection.API -> {
                    ExternalApiSettingsSection(settingsViewModel = settingsViewModel)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    PhoneDirectSettingsSection(settingsViewModel = settingsViewModel)
                }

                SettingsSection.HOTSPOT -> {
                    HuSoftApSettingsCard()
                }
            }
        }
    }

        if (showNoTboxConnectCanDialog) {
            AlertDialog(
                onDismissRequest = { showNoTboxConnectCanDialog = false },
                title = {
                    AppAlertDialogTitle(stringResource(R.string.settings_no_tbox_connect_can_dialog_title))
                },
                text = {
                    AppAlertDialogText(stringResource(R.string.settings_no_tbox_connect_can_dialog_message))
                },
                confirmButton = {
                    Button(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.saveNoTboxConnectSetting(
                                enabled = true,
                                enableUseMbCanVhalOnTiles = true,
                            )
                            showNoTboxConnectCanDialog = false
                        }
                    ) {
                        AppAlertDialogButtonLabel(
                            stringResource(R.string.settings_no_tbox_connect_can_dialog_yes),
                        )
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.saveNoTboxConnectSetting(
                                enabled = true,
                                enableUseMbCanVhalOnTiles = false,
                            )
                            showNoTboxConnectCanDialog = false
                        }
                    ) {
                        AppAlertDialogButtonLabel(
                            stringResource(R.string.settings_no_tbox_connect_can_dialog_no),
                        )
                    }
                }
            )
        }

        if (showExportBackupDialog) {
            AlertDialog(
                onDismissRequest = { showExportBackupDialog = false },
                title = { AppAlertDialogTitle(stringResource(R.string.dialog_file_saving_title)) },
                text = { AppAlertDialogText(stringResource(R.string.dialog_save_backup_downloads)) },
                confirmButton = {
                    Button(
                        onClick = rememberWrappedOnClick {
                            onExportSettingsBackup()
                            showExportBackupDialog = false
                        }
                    ) {
                        AppAlertDialogButtonLabel(stringResource(R.string.action_save))
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = rememberWrappedOnClick { showExportBackupDialog = false }) {
                        AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showExportBackupNoTripsDialog) {
            AlertDialog(
                onDismissRequest = { showExportBackupNoTripsDialog = false },
                title = { AppAlertDialogTitle(stringResource(R.string.dialog_file_saving_title)) },
                text = { AppAlertDialogText(stringResource(R.string.dialog_save_backup_downloads_no_trips)) },
                confirmButton = {
                    Button(
                        onClick = rememberWrappedOnClick {
                            onExportSettingsBackupWithoutTrips()
                            showExportBackupNoTripsDialog = false
                        }
                    ) {
                        AppAlertDialogButtonLabel(stringResource(R.string.action_save))
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = rememberWrappedOnClick { showExportBackupNoTripsDialog = false }) {
                        AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        if (showImportBackupDialog) {
            AlertDialog(
                onDismissRequest = { showImportBackupDialog = false },
                title = { AppAlertDialogTitle(stringResource(R.string.dialog_backup_import_title)) },
                text = { AppAlertDialogText(stringResource(R.string.dialog_backup_import_message)) },
                confirmButton = {
                    Button(
                        onClick = rememberWrappedOnClick {
                            onImportSettingsBackup()
                            showImportBackupDialog = false
                        }
                    ) {
                        AppAlertDialogButtonLabel(stringResource(R.string.settings_backup_import_choose_file))
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = rememberWrappedOnClick { showImportBackupDialog = false }) {
                        AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        LeftMenuConfigDialog(
            settingsViewModel = settingsViewModel,
            visible = showLeftMenuConfigDialog,
            onDismiss = { showLeftMenuConfigDialog = false },
        )
        UiIconSettingsDialog(
            settingsViewModel = settingsViewModel,
            visible = showUiIconSettingsDialog,
            onDismiss = { showUiIconSettingsDialog = false },
        )
        KeyPressDiagnosticsDialog(
            visible = showKeyPressDiagnosticsDialog,
            mode = headUnitCanMode,
            onDismiss = { showKeyPressDiagnosticsDialog = false },
        )
        ExpertRawGetSetDialog(
            visible = showExpertRawGetSetDialog && isExpertModeEnabled,
            mode = headUnitCanMode,
            onDismiss = { showExpertRawGetSetDialog = false },
        )
        HuSpecialOptionsDialog(
            visible = showHuSpecialOptionsDialog &&
                isExpertModeEnabled &&
                headUnitCanMode == HeadUnitCanMode.Android10Vhal,
            onDismiss = { showHuSpecialOptionsDialog = false },
            huCaCertsAutoInstall = huCaCertsAutoInstall,
            onHuCaCertsAutoInstallChange = { enabled ->
                settingsViewModel.saveHuCaCertsAutoInstall(enabled)
            },
            huAppNetworkAutoOpen = huAppNetworkAutoOpen,
            onHuAppNetworkAutoOpenChange = { enabled ->
                settingsViewModel.saveHuAppNetworkAutoOpen(enabled)
            },
            huDspMode = huDspMode,
            onHuDspModeChange = settingsViewModel::saveHuDspMode,
            huDspAutoApply = huDspAutoApply,
            onHuDspAutoApplyChange = settingsViewModel::saveHuDspAutoApply,
            huUsbAudioAutoApply = huUsbAudioAutoApply,
            onHuUsbAudioAutoApplyChange = settingsViewModel::saveHuUsbAudioAutoApply,
        )
    }

@Composable
fun FloatingPanelsSettingsTabContent(
    settingsViewModel: SettingsViewModel,
) {
    val isFloatingDashboardEnabled by settingsViewModel.isFloatingDashboardEnabled.collectAsStateWithLifecycle()
    val isFloatingDashboardClickAction by settingsViewModel.isFloatingDashboardClickAction.collectAsStateWithLifecycle()
    val isFloatingDashboardShowTboxDisconnectIndicator by
        settingsViewModel.isFloatingDashboardShowTboxDisconnectIndicator.collectAsStateWithLifecycle()
    val floatingDashboardsList by settingsViewModel.floatingDashboards.collectAsStateWithLifecycle()
    val hasFloatingPanels = floatingDashboardsList.isNotEmpty()
    val floatingDashboardRows by settingsViewModel.floatingDashboardRows.collectAsStateWithLifecycle()
    val floatingDashboardCols by settingsViewModel.floatingDashboardCols.collectAsStateWithLifecycle()
    val floatingDashboardGridSpacingDp by
        settingsViewModel.floatingDashboardGridSpacingDp.collectAsStateWithLifecycle()
    val floatingPanelsLayoutSnapDp by
        settingsViewModel.floatingPanelsLayoutSnapDp.collectAsStateWithLifecycle()
    val floatingPanelsAllowBeyondScreen by
        settingsViewModel.floatingPanelsAllowBeyondScreen.collectAsStateWithLifecycle()
    val floatingPanelsLiveEditEnabled by
        settingsViewModel.floatingPanelsLiveEditEnabled.collectAsStateWithLifecycle()
    val floatingPanelsAboveSystemBars by
        settingsViewModel.floatingPanelsAboveSystemBars.collectAsStateWithLifecycle()
    val overlayAccessibilityWindowManager by
        OverlayAccessibilityService.windowManager.collectAsStateWithLifecycle()
    val overlayAccessibilityConnected = overlayAccessibilityWindowManager != null
    var floatingPanelsAboveSystemBarsBusy by remember { mutableStateOf(false) }
    val floatingPanelsScope = rememberCoroutineScope()
    val floatingPanelsShowOnServiceStartDelaySeconds by
        settingsViewModel.floatingPanelsShowOnServiceStartDelaySeconds.collectAsStateWithLifecycle()
    val activeFloatingDashboardId by settingsViewModel.activeFloatingDashboardId.collectAsStateWithLifecycle()
    val floatingPanelDeleteInProgressId by settingsViewModel.floatingPanelDeleteInProgressId.collectAsStateWithLifecycle()
    val widgetColorPresetSlots by settingsViewModel.widgetColorPresetSlots.collectAsStateWithLifecycle()

    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val newFloatingPanelDefaultName = stringResource(R.string.floating_dashboard_new_panel_default)

    var showUsageStatsHideFloatingDialog by remember { mutableStateOf(false) }
    var showFloatingPanelOrderDialog by remember { mutableStateOf(false) }

    val sections = FloatingPanelsSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.FLOATING_PANELS_SETTINGS.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_floating_panels_settings),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        FloatingPanelsSection.PANELS -> R.string.settings_tab_panels
                        FloatingPanelsSection.COMMON -> R.string.settings_tab_common
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState),
        ) {
            when (selectedSection) {
                FloatingPanelsSection.PANELS -> {
        if (hasFloatingPanels) {
            FloatingDashboardPanelEditor(
                panels = floatingDashboardsList,
                selectedPanelId = activeFloatingDashboardId,
                onSelectPanelId = { panelId ->
                    settingsViewModel.saveSelectedFloatingDashboardId(panelId)
                },
                onRenamePanel = { panelId, name ->
                    settingsViewModel.saveFloatingDashboardName(panelId, name)
                },
                onAddPanel = {
                    settingsViewModel.addFloatingDashboard(newFloatingPanelDefaultName)
                },
                onDeletePanel = { panelId ->
                    settingsViewModel.deleteFloatingDashboard(panelId)
                },
                deleteInProgressPanelId = floatingPanelDeleteInProgressId,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick { showFloatingPanelOrderDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_panels_order_button),
                    style = MaterialTheme.typography.tboxButton,
                )
            }
        } else {
            Button(
                onClick = rememberWrappedOnClick {
                    settingsViewModel.addFloatingDashboard(newFloatingPanelDefaultName)
                },
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Text(stringResource(R.string.action_add), style = MaterialTheme.typography.tboxButton)
            }
        }
        SettingSwitch(
            isFloatingDashboardEnabled,
            { enabled ->
                if (enabled) {
                    if (Settings.canDrawOverlays(context)) {
                        settingsViewModel.saveFloatingDashboardSetting(true)
                    } else {
                        showOverlayRequirementsDialog(context)
                    }
                } else {
                    settingsViewModel.saveFloatingDashboardSetting(false)
                }
            },
            stringResource(R.string.settings_show_floating_panel_title),
            "",
            hasFloatingPanels,
        )
        SettingSwitch(
            isFloatingDashboardClickAction,
            { enabled ->
                settingsViewModel.saveFloatingDashboardClickAction(enabled)
            },
            stringResource(R.string.settings_open_app_on_panel_click_title),
            "",
            hasFloatingPanels,
        )
        SettingSwitch(
            isFloatingDashboardShowTboxDisconnectIndicator,
            { enabled ->
                settingsViewModel.saveFloatingDashboardShowTboxDisconnectIndicator(enabled)
            },
            stringResource(R.string.settings_floating_tbox_disconnect_indicator_title),
            "",
            hasFloatingPanels,
        )
        SettingDropdownGeneric(
            floatingDashboardRows,
            { rows ->
                settingsViewModel.saveFloatingDashboardRows(rows)
            },
            stringResource(R.string.settings_floating_rows_title),
            "",
            hasFloatingPanels,
            SettingsManager.DASHBOARD_PANEL_GRID_OPTIONS,
        )
        SettingDropdownGeneric(
            floatingDashboardCols,
            { cols ->
                settingsViewModel.saveFloatingDashboardCols(cols)
            },
            stringResource(R.string.settings_floating_cols_title),
            "",
            hasFloatingPanels,
            SettingsManager.DASHBOARD_PANEL_GRID_OPTIONS,
        )
        SettingSliderInt(
            value = floatingDashboardGridSpacingDp,
            onValueChange = { settingsViewModel.saveFloatingDashboardGridSpacingDp(it) },
            text = stringResource(
                R.string.settings_panel_grid_spacing_title,
                floatingDashboardGridSpacingDp,
            ),
            description = stringResource(R.string.settings_panel_grid_spacing_desc),
            minValue = MIN_PANEL_GRID_SPACING_DP,
            maxValue = MAX_PANEL_GRID_SPACING_DP,
            enabled = hasFloatingPanels,
        )
        val selectedFloatingPanel = remember(floatingDashboardsList, activeFloatingDashboardId) {
            floatingDashboardsList.firstOrNull { it.id == activeFloatingDashboardId }
                ?: floatingDashboardsList.firstOrNull()
        }
        if (selectedFloatingPanel != null) {
            key(selectedFloatingPanel.id) {
                var panelBgThemeSegment by remember { mutableIntStateOf(0) }
                PanelBackgroundAppearanceSettingsSection(
                    panelStorageId = selectedFloatingPanel.id,
                    enabled = hasFloatingPanels,
                    colorThemeSegment = panelBgThemeSegment,
                    onColorThemeSegmentChange = { panelBgThemeSegment = it },
                    backgroundColorLight = selectedFloatingPanel.panelBackgroundColorLight,
                    backgroundColorDark = selectedFloatingPanel.panelBackgroundColorDark,
                    onBackgroundColorLightChange = { color ->
                        settingsViewModel.saveFloatingDashboardBackgroundStyle(
                            backgroundColorLight = color,
                            backgroundColorDark = selectedFloatingPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedFloatingPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedFloatingPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedFloatingPanel.panelShape,
                            panelId = selectedFloatingPanel.id,
                        )
                    },
                    onBackgroundColorDarkChange = { color ->
                        settingsViewModel.saveFloatingDashboardBackgroundStyle(
                            backgroundColorLight = selectedFloatingPanel.panelBackgroundColorLight,
                            backgroundColorDark = color,
                            backgroundImageRelPathLight = selectedFloatingPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedFloatingPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedFloatingPanel.panelShape,
                            panelId = selectedFloatingPanel.id,
                        )
                    },
                    backgroundImageRelPathLight = selectedFloatingPanel.panelBackgroundImageRelPathLight,
                    backgroundImageRelPathDark = selectedFloatingPanel.panelBackgroundImageRelPathDark,
                    onBackgroundImageRelPathLightChange = { path ->
                        settingsViewModel.saveFloatingDashboardBackgroundStyle(
                            backgroundColorLight = selectedFloatingPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedFloatingPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = path,
                            backgroundImageRelPathDark = selectedFloatingPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedFloatingPanel.panelShape,
                            panelId = selectedFloatingPanel.id,
                        )
                    },
                    onBackgroundImageRelPathDarkChange = { path ->
                        settingsViewModel.saveFloatingDashboardBackgroundStyle(
                            backgroundColorLight = selectedFloatingPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedFloatingPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedFloatingPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = path,
                            panelShape = selectedFloatingPanel.panelShape,
                            panelId = selectedFloatingPanel.id,
                        )
                    },
                    panelShape = selectedFloatingPanel.panelShape,
                    onPanelShapeChange = { shape ->
                        settingsViewModel.saveFloatingDashboardBackgroundStyle(
                            backgroundColorLight = selectedFloatingPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedFloatingPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedFloatingPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedFloatingPanel.panelBackgroundImageRelPathDark,
                            panelShape = shape,
                            panelId = selectedFloatingPanel.id,
                        )
                    },
                    settingsViewModel = settingsViewModel,
                    presetSlots = widgetColorPresetSlots,
                )
            }
        }
        FloatingDashboardPositionSizeSettings(
            settingsViewModel,
            Modifier,
            enabled = hasFloatingPanels,
        )
                }

                FloatingPanelsSection.COMMON -> {
        SettingSwitch(
            floatingPanelsLiveEditEnabled,
            { enabled -> settingsViewModel.saveFloatingPanelsLiveEditEnabled(enabled) },
            stringResource(R.string.settings_panels_live_edit_title),
            stringResource(R.string.settings_panels_live_edit_desc),
            true,
        )
        SettingSliderInt(
            value = floatingPanelsLayoutSnapDp,
            onValueChange = { settingsViewModel.saveFloatingPanelsLayoutSnapDp(it) },
            text = stringResource(
                R.string.settings_panel_layout_snap_title,
                floatingPanelsLayoutSnapDp,
            ),
            description = stringResource(R.string.settings_panel_layout_snap_desc),
            minValue = MIN_PANEL_LAYOUT_SNAP_DP,
            maxValue = MAX_PANEL_LAYOUT_SNAP_DP,
        )
        SettingSwitch(
            floatingPanelsAllowBeyondScreen,
            { enabled -> settingsViewModel.saveFloatingPanelsAllowBeyondScreen(enabled) },
            stringResource(R.string.settings_floating_allow_beyond_screen_title),
            stringResource(R.string.settings_floating_allow_beyond_screen_desc),
            true,
        )
        val aboveSystemBarsFailedText =
            stringResource(R.string.settings_floating_above_system_bars_failed)
        SettingSwitch(
            floatingPanelsAboveSystemBars,
            { enabled ->
                floatingPanelsAboveSystemBarsBusy = true
                floatingPanelsScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        OverlayAccessibilityEnabler.apply(context, enabled)
                    }
                    if (ok || !enabled) {
                        settingsViewModel.saveFloatingPanelsAboveSystemBars(enabled)
                    }
                    if (!ok) {
                        Toast.makeText(context, aboveSystemBarsFailedText, Toast.LENGTH_LONG).show()
                    }
                    floatingPanelsAboveSystemBarsBusy = false
                }
            },
            stringResource(R.string.settings_floating_above_system_bars_title),
            stringResource(R.string.settings_floating_above_system_bars_desc),
            !floatingPanelsAboveSystemBarsBusy,
        )
        if (floatingPanelsAboveSystemBars) {
            Text(
                text = stringResource(
                    if (overlayAccessibilityConnected) {
                        R.string.settings_floating_above_system_bars_connected
                    } else {
                        R.string.settings_floating_above_system_bars_not_connected
                    },
                ),
                style = MaterialTheme.typography.tboxBody,
                color = if (overlayAccessibilityConnected) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        var floatingShowDelayDraft by remember {
            mutableStateOf(floatingPanelsShowOnServiceStartDelaySeconds.toString())
        }
        LaunchedEffect(floatingPanelsShowOnServiceStartDelaySeconds) {
            floatingShowDelayDraft = floatingPanelsShowOnServiceStartDelaySeconds.toString()
        }
        CalibrationIntCommitField(
            title = stringResource(R.string.settings_floating_show_on_service_start_delay_title),
            description = stringResource(R.string.settings_floating_show_on_service_start_delay_desc),
            draft = floatingShowDelayDraft,
            onDraftChange = { floatingShowDelayDraft = it },
            savedValue = floatingPanelsShowOnServiceStartDelaySeconds,
            minValue = SettingsManager.MIN_FLOATING_PANELS_SHOW_ON_SERVICE_START_DELAY_SECONDS,
            maxValue = SettingsManager.MAX_FLOATING_PANELS_SHOW_ON_SERVICE_START_DELAY_SECONDS,
            onCommit = { value ->
                settingsViewModel.saveFloatingPanelsShowOnServiceStartDelaySeconds(value)
            },
        )

        Text(
            text = stringResource(R.string.settings_floating_usage_stats_hide_title),
            modifier = Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_floating_usage_stats_hide_explanation),
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            style = MaterialTheme.typography.tboxBody.copy(
                lineHeight = MaterialTheme.typography.tboxBody.fontSize * 1.35f,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick { showUsageStatsHideFloatingDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_floating_usage_stats_hide_configure),
                style = MaterialTheme.typography.tboxButton,
            )
        }
                }
            }
        }
    }

    if (showUsageStatsHideFloatingDialog) {
        UsageStatsHideFloatingPanelsDialog(
            settingsViewModel = settingsViewModel,
            floatingPanels = floatingDashboardsList,
            onDismiss = { showUsageStatsHideFloatingDialog = false },
        )
    }
    if (showFloatingPanelOrderDialog) {
        PanelOrderConfigDialog(
            visible = true,
            title = stringResource(R.string.settings_floating_panels_order_dialog_title),
            hint = stringResource(R.string.settings_panels_order_dialog_hint),
            items = floatingDashboardsList.map { panel ->
                PanelOrderItem(
                    id = panel.id,
                    name = panel.name.ifBlank { panel.id },
                )
            },
            onDismiss = { showFloatingPanelOrderDialog = false },
            onSave = { orderedIds ->
                val byId = floatingDashboardsList.associateBy { it.id }
                val reordered = buildList {
                    orderedIds.forEach { panelId ->
                        byId[panelId]?.let { add(it) }
                    }
                    floatingDashboardsList.forEach { panel ->
                        if (orderedIds.none { it == panel.id }) add(panel)
                    }
                }
                settingsViewModel.saveFloatingDashboards(reordered)
            },
        )
    }
}

private fun setMbCanDiagnostics(context: Context, enabled: Boolean) {
    val intent = Intent(context, BackgroundService::class.java).apply {
        action = BackgroundService.ACTION_SET_MBCAN_DIAGNOSTICS
        putExtra(BackgroundService.EXTRA_MBCAN_DIAGNOSTICS_ENABLED, enabled)
    }
    context.startService(intent)
}

private fun setMbCanDeepDiagnostics(context: Context, enabled: Boolean) {
    val intent = Intent(context, BackgroundService::class.java).apply {
        action = BackgroundService.ACTION_SET_MBCAN_DEEP_DIAGNOSTICS
        putExtra(BackgroundService.EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED, enabled)
    }
    context.startService(intent)
}

private fun showAlertDialog(title: String, message: String, context: Context) {
    android.app.AlertDialog.Builder(context)
        .setTitle(title)
        .setMessage(message)
        .setNeutralButton(context.getString(R.string.action_close), null)
        .showSafely()
}

private fun showLocationRequirementsDialog(context: Context) {
    val status = MockLocationUtils.checkMockLocationCapabilities(context)

    val requirements = buildString {
        if (!status.hasLocationPermissions) {
            append(context.getString(R.string.dialog_mock_location_missing_permission))
        }
        if (!status.isMockLocationEnabled) {
            append(context.getString(R.string.dialog_mock_location_not_enabled))
        }
        if (!status.canAddTestProvider) {
            append(context.getString(R.string.dialog_mock_location_provider_missing))
        }
        append(context.getString(R.string.dialog_mock_location_select_app_hint))
    }

    android.app.AlertDialog.Builder(context)
        .setTitle(context.getString(R.string.dialog_mock_location_requirements_title))
        .setMessage(requirements)
        .setPositiveButton(context.getString(R.string.action_configure)) { _, _ ->
            context.startActivitySafely(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        .setNegativeButton(context.getString(R.string.action_cancel), null)
        .showSafely()
}

private fun showOverlayRequirementsDialog(context: Context) {
    android.app.AlertDialog.Builder(context)
        .setTitle(context.getString(R.string.dialog_overlay_permission_required_title))
        .setMessage(context.getString(R.string.dialog_overlay_permission_required_message))
        .setPositiveButton(context.getString(R.string.action_configure)) { _, _ ->
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri()
            )
            context.startActivitySafely(intent)
        }
        .setNegativeButton(context.getString(R.string.action_cancel), null)
        .showSafely()
}

private fun formatDrFloat(value: Float?): String =
    if (value == null || !value.isFinite()) {
        "—"
    } else {
        String.format(Locale.getDefault(), "%.1f", value)
    }

private fun formatDrAccel(x: Float?, y: Float?, z: Float?): String {
    if (x == null && y == null && z == null) return "—"
    return String.format(
        Locale.getDefault(),
        "%s / %s / %s",
        formatDrFloat(x),
        formatDrFloat(y),
        formatDrFloat(z),
    )
}

@Composable
private fun headingMotionStatusText(
    debug: HeadingMotionDebug,
    drStatus: String,
    phone: PhoneTelemetryRepository.PhoneTelemetryUiState,
    steerDeg: Float?,
    wheelsFresh: Boolean,
    wheelsDeltaDeg: Float,
): String {
    val lines = mutableListOf<String>()
    if (debug.fallbackReason != null || debug.effective != debug.selected) {
        lines += stringResource(
            R.string.settings_mock_heading_fallback_active,
            stringResource(debug.effective.labelResId()),
            debug.fallbackReason ?: "—",
        )
    }
    if (HeadingMotionDebugChannel.PHONE in debug.channels) {
        val nowEl = SystemClock.elapsedRealtime()
        fun fmtAge(at: Long): String =
            if (at <= 0L) "—" else "${((nowEl - at).coerceAtLeast(0L) / 1000L)}s"
        val activeLabel = phone.activePhoneName ?: phone.activePhoneIdHex ?: "—"
        lines += stringResource(
            R.string.location_phone_telemetry_status_line,
            activeLabel,
            fmtAge(phone.lastLocAtElapsedMs),
            fmtAge(phone.lastYawAtElapsedMs),
            fmtAge(phone.lastMagAtElapsedMs),
        )
        if (debug.selected.usesPhoneCompass || debug.effective.usesPhoneCompass) {
            val mountLabel = phone.mountYawOffsetDeg?.let {
                String.format(Locale.US, "%.1f°", it) +
                    if (phone.mountOffsetConfirmed) " (OK)" else " (~)"
            } ?: "—"
            lines += stringResource(
                R.string.location_phone_telemetry_compass_line,
                phone.lastMagAccuracy?.toString() ?: "—",
                phone.lastFieldStrengthUt?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                mountLabel,
            )
        }
        val reject = listOfNotNull(phone.lastYawRejectReason, phone.lastMagRejectReason)
            .distinct()
            .joinToString(", ")
        if (reject.isNotEmpty()) lines += reject
    }
    if (HeadingMotionDebugChannel.STEER in debug.channels) {
        lines += if (steerDeg != null && steerDeg.isFinite()) {
            stringResource(
                R.string.location_heading_debug_steer,
                String.format(Locale.getDefault(), "%.1f", steerDeg),
            )
        } else {
            stringResource(R.string.location_heading_debug_steer_missing)
        }
    }
    if (HeadingMotionDebugChannel.WHEELS in debug.channels) {
        lines += if (wheelsFresh) {
            stringResource(
                R.string.location_heading_debug_wheels_fresh,
                String.format(Locale.getDefault(), "%.2f", wheelsDeltaDeg),
            )
        } else {
            stringResource(R.string.location_heading_debug_wheels_stale)
        }
    }
    if (HeadingMotionDebugChannel.HU_IMU in debug.channels) {
        val hal = drStatus.trim()
        if (hal.isNotEmpty()) lines += hal
    }
    return lines.joinToString("\n").ifBlank { "—" }
}


private enum class SettingsSection {
    CAR,
    TRIPS,
    INTERFACE,
    SYSTEM,
    API,
    HOTSPOT,
}

private enum class FloatingPanelsSection {
    PANELS,
    COMMON,
}

enum class MainScreenSettingsSection {
    COMMON,
    PANELS,
    BUTTONS,
}

private enum class LocationSection {
    General,
    Mock,
    Cameras,
    DataDebug,
}

@Composable
fun LocationTabContent(
    viewModel: TboxViewModel,
    onServiceCommand: (String, String, String) -> Unit,
    settingsViewModel: SettingsViewModel,
    onMockLocationSettingChanged: (vad.dashing.tbox.location.MockPowerState) -> Unit,
) {
    val context = LocalContext.current
    val yesLabel = stringResource(R.string.value_yes)
    val noLabel = stringResource(R.string.value_no)
    val locValues by viewModel.locValues.collectAsStateWithLifecycle()
    val geoDisplay by GeoDisplayRepository.state.collectAsStateWithLifecycle()
    val locationUpdateTime by viewModel.locationUpdateTime.collectAsStateWithLifecycle()
    val tboxConnected by viewModel.tboxConnected.collectAsStateWithLifecycle()
    val locationSource by settingsViewModel.locationSource.collectAsStateWithLifecycle()
    val usbGnssDeviceId by settingsViewModel.usbGnssDeviceId.collectAsStateWithLifecycle()
    val usbGnssBaud by settingsViewModel.usbGnssBaud.collectAsStateWithLifecycle()
    val usbGnssConnected by UsbGnssRepository.connected.collectAsStateWithLifecycle()
    val usbGnssLastError by UsbGnssRepository.lastError.collectAsStateWithLifecycle()
    val usbGnssLastNmeaAtMs by UsbGnssRepository.lastNmeaAtMs.collectAsStateWithLifecycle()
    val usbGnssAutoBaudPhase by UsbGnssRepository.autoBaudPhase.collectAsStateWithLifecycle()
    val usbGnssAutoBaudTrying by UsbGnssRepository.autoBaudTryingBaud.collectAsStateWithLifecycle()
    val usbGnssAutoBaudFound by UsbGnssRepository.autoBaudFoundBaud.collectAsStateWithLifecycle()
    val usbGnssModuleByDevice by settingsViewModel.usbGnssModuleByDevice.collectAsStateWithLifecycle()
    val usbGnssModuleProbePhase by UsbGnssRepository.moduleProbePhase.collectAsStateWithLifecycle()
    val espLastGpsAtMs by EspCompanionRepository.lastGpsAtMs.collectAsStateWithLifecycle()
    var showUm980UsbSettings by remember { mutableStateOf(false) }
    var gnssRebootGuardUntilMs by remember { mutableLongStateOf(0L) }
    val isAutoSuspendTboxLocEnabled by settingsViewModel.isAutoSuspendTboxLocEnabled.collectAsStateWithLifecycle()
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()
    val isMockLocationEnabled by settingsViewModel.isMockLocationEnabled.collectAsStateWithLifecycle()
    val mockPowerState by settingsViewModel.mockPowerState.collectAsStateWithLifecycle()
    val mockPeriodMs by settingsViewModel.mockLocationPeriodMs.collectAsStateWithLifecycle()
    val mockRetentionAccuracyCeilingM by settingsViewModel.mockRetentionAccuracyCeilingM.collectAsStateWithLifecycle()
    val mockCanSpeedMode by settingsViewModel.mockCanSpeedMode.collectAsStateWithLifecycle()
    val mockRoadMatchEnabled by settingsViewModel.mockRoadMatchEnabled.collectAsStateWithLifecycle()
    val mockRoadMatchMode by settingsViewModel.mockRoadMatchMode.collectAsStateWithLifecycle()
    val effectiveMockCanSpeedMode = mockPowerState.effectiveCanSpeedMode(mockCanSpeedMode)
    val roadMatchToggleEnabled = vad.dashing.tbox.location.roadmatch.RoadMatchAvailability
        .isToggleEnabled(mockPowerState, mockCanSpeedMode)
    val mockHeadingSource by settingsViewModel.mockHeadingSource.collectAsStateWithLifecycle()
    val mockJunkFixFilter by settingsViewModel.mockJunkFixFilter.collectAsStateWithLifecycle()
    val constantAutoCalibEnabled by settingsViewModel.constantAutoCalibEnabled.collectAsStateWithLifecycle()
    val onlineYawCalibEnabled by settingsViewModel.onlineYawCalibEnabled.collectAsStateWithLifecycle()
    val idleYawBiasCalibEnabled by settingsViewModel.idleYawBiasCalibEnabled.collectAsStateWithLifecycle()
    val mockConsiderReverse by settingsViewModel.mockConsiderReverse.collectAsStateWithLifecycle()
    val drSensor by DrSensorRepository.snapshot.collectAsStateWithLifecycle()
    val headingFallback by HeadingFallbackStatusRepository.status.collectAsStateWithLifecycle()
    val reverseGearSwitch by UniversalCanRepository.reverseGearSwitchState.collectAsStateWithLifecycle()
    val huGearBoxMode by UniversalCanRepository.gearBoxModeState.collectAsStateWithLifecycle()
    val tboxGearBoxMode by CanDataRepository.gearBoxMode.collectAsStateWithLifecycle()
    val mockEnabledForSource = locationSource != LocationSource.ANDROID
    val canUseMockLocation = remember(context) { context.canUseMockLocation() }
    var mockAppSelected by remember { mutableStateOf(context.isAppSelectedAsMockProvider()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var usbDevices by remember { mutableStateOf(emptyList<UsbGnssDevice>()) }
    val refreshUsbDevices: () -> Unit = {
        runCatching {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
            usbDevices = UsbGnssDeviceScanner.listCandidates(usbManager)
        }.onFailure { e ->
            android.util.Log.w("LocationTab", "USB device list failed: ${e.message}")
        }
    }
    LaunchedEffect(Unit) {
        UniversalCanRepository.setSourceSignals(
            "geo-tab-reverse-gear",
            setOf(MbCanSignal.VehicleGear, MbCanSignal.ReverseGearSwitch),
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            UniversalCanRepository.enqueueClearSource("geo-tab-reverse-gear")
        }
    }
    DisposableEffect(lifecycleOwner) {
        refreshUsbDevices()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mockAppSelected = context.isAppSelectedAsMockProvider()
                refreshUsbDevices()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                refreshUsbDevices()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, usbFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(usbReceiver, usbFilter)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(usbReceiver) }
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val dateTime = locValues.utcTime?.formatDateTime() ?: ""

    val lastUpdate = remember(locValues.updateTime) {
        locValues.updateTime?.let { updateTime ->
            timeFormat.format(updateTime)
        } ?: ""
    }

    val lastRefresh = remember(locationUpdateTime) {
        locationUpdateTime?.let { locationUpdateTime ->
            timeFormat.format(locationUpdateTime)
        } ?: ""
    }

    var locCommandButtonsEnabled by remember { mutableStateOf(true) }
    var usbNmeaAgeTick by remember { mutableStateOf(0L) }
    var incomingBitRateTick by remember { mutableStateOf(0L) }
    var locationSourceBlockedDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    val espCompanionEnabled by settingsViewModel.espCompanionEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(locationSource) {
        if (locationSource != LocationSource.USB) return@LaunchedEffect
        while (isActive) {
            usbNmeaAgeTick = System.currentTimeMillis()
            delay(1_000)
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            incomingBitRateTick = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }

    LaunchedEffect(locCommandButtonsEnabled) {
        if (!locCommandButtonsEnabled) {
            delay(5000)
            locCommandButtonsEnabled = true
        }
    }

    locationSourceBlockedDialog?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { locationSourceBlockedDialog = null },
            title = { AppAlertDialogTitle(title) },
            text = { AppAlertDialogText(message) },
            confirmButton = {
                Button(onClick = rememberWrappedOnClick { locationSourceBlockedDialog = null }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.widget_external_bind_failed_ok))
                }
            },
        )
    }

    val sections = LocationSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.GEOPOSITION.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp)
    ) {
        Text(
            text = stringResource(R.string.tab_geoposition),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        LocationSection.General -> R.string.location_tab_general
                        LocationSection.Mock -> R.string.location_tab_mock
                        LocationSection.Cameras -> R.string.location_tab_cameras
                        LocationSection.DataDebug -> R.string.location_tab_data_debug
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )

        LazyColumn(modifier = Modifier.weight(1f)) {
            when (selectedSection) {
                LocationSection.General -> {
            item {
                val locationSourceOptions = buildList {
                    if (!noTboxConnect) {
                        add(
                            LocationSourceOption(
                                LocationSource.TBOX,
                                stringResource(R.string.settings_location_source_tbox),
                            ),
                        )
                    }
                    add(
                        LocationSourceOption(
                            LocationSource.ESP32,
                            stringResource(R.string.settings_location_source_esp32),
                        ),
                    )
                    add(
                        LocationSourceOption(
                            LocationSource.ANDROID,
                            stringResource(R.string.settings_location_source_android),
                        ),
                    )
                    add(
                        LocationSourceOption(
                            LocationSource.USB,
                            stringResource(R.string.settings_location_source_usb),
                        ),
                    )
                    add(
                        LocationSourceOption(
                            LocationSource.PHONE,
                            stringResource(R.string.settings_location_source_phone),
                        ),
                    )
                }
                val selectedLocationSourceOption = locationSourceOptions.firstOrNull { it.source == locationSource }
                    ?: locationSourceOptions.first()
                val espNeedUsbTitle = stringResource(R.string.settings_location_source_esp32_need_usb_title)
                val espNeedUsbMsg = stringResource(R.string.settings_location_source_esp32_need_usb)
                val espNeedEnabledMsg = stringResource(R.string.settings_location_source_esp32_need_enabled)
                val usbNeedTitle = stringResource(R.string.settings_location_source_usb_need_device_title)
                val usbNeedMsg = stringResource(R.string.settings_location_source_usb_need_device)
                SettingDropdownGeneric(
                    selectedValue = selectedLocationSourceOption,
                    onValueChange = { option ->
                        when (option.source) {
                            LocationSource.ESP32 -> {
                                val usbManager =
                                    context.getSystemService(Context.USB_SERVICE) as UsbManager
                                when {
                                    !UsbGnssDeviceScanner.isEspressifPresent(usbManager) -> {
                                        locationSourceBlockedDialog =
                                            espNeedUsbTitle to espNeedUsbMsg
                                    }
                                    !espCompanionEnabled -> {
                                        locationSourceBlockedDialog =
                                            espNeedUsbTitle to espNeedEnabledMsg
                                    }
                                    else -> settingsViewModel.saveLocationSourceSetting(option.source)
                                }
                            }
                            LocationSource.USB -> {
                                refreshUsbDevices()
                                val hasSelectedId = usbGnssDeviceId.isNotBlank()
                                val hasPresentSelected = hasSelectedId &&
                                    usbDevices.any { it.stableId == usbGnssDeviceId }
                                when {
                                    !hasSelectedId -> {
                                        locationSourceBlockedDialog = usbNeedTitle to usbNeedMsg
                                    }
                                    usbDevices.isEmpty() && !hasPresentSelected -> {
                                        locationSourceBlockedDialog = usbNeedTitle to usbNeedMsg
                                    }
                                    else -> settingsViewModel.saveLocationSourceSetting(option.source)
                                }
                            }
                            else -> settingsViewModel.saveLocationSourceSetting(option.source)
                        }
                    },
                    text = stringResource(R.string.settings_location_source_title),
                    description = stringResource(R.string.settings_location_source_desc),
                    enabled = true,
                    options = locationSourceOptions,
                    selectorWidth = 300.dp,
                )
                if (locationSource == LocationSource.PHONE) {
                    Text(
                        text = stringResource(R.string.location_phone_direct_only_hint),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                }
            }
            // Device list is always visible so the user can pick a receiver before
            // switching the location source to USB (otherwise the gate blocks USB
            // while the picker stays hidden).
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingsTitle(stringResource(R.string.location_section_usb_gnss))
            }
            item {
                val noneLabel = stringResource(R.string.settings_usb_gnss_device_none)
                val notSelectedLabel = stringResource(R.string.settings_usb_gnss_device_not_selected)
                val placeholder = UsbGnssDeviceOption(
                    device = null,
                    label = if (usbDevices.isEmpty() && usbGnssDeviceId.isBlank()) {
                        noneLabel
                    } else {
                        notSelectedLabel
                    },
                )
                val orphan = if (usbGnssDeviceId.isNotBlank() &&
                    usbDevices.none { it.stableId == usbGnssDeviceId }
                ) {
                    UsbGnssDevice(
                        stableId = usbGnssDeviceId,
                        label = usbGnssDeviceId,
                        vendorId = 0,
                        productId = 0,
                        deviceName = "",
                        serial = null,
                    )
                } else {
                    null
                }
                val deviceOptions = buildList {
                    add(placeholder)
                    orphan?.let { add(UsbGnssDeviceOption(it, it.label)) }
                    usbDevices.forEach { add(UsbGnssDeviceOption(it, it.label)) }
                }
                val selectedDevice = deviceOptions.firstOrNull {
                    it.device?.stableId == usbGnssDeviceId
                } ?: placeholder
                SettingDropdownGeneric(
                    selectedValue = selectedDevice,
                    onValueChange = { option ->
                        settingsViewModel.saveUsbGnssDeviceIdSetting(
                            option.device?.stableId.orEmpty(),
                        )
                    },
                    text = stringResource(R.string.settings_usb_gnss_device_title),
                    description = stringResource(R.string.settings_usb_gnss_device_desc),
                    enabled = true,
                    options = deviceOptions,
                    selectorWidth = 360.dp,
                )
            }
            if (locationSource == LocationSource.USB) {
                item {
                    val autoBaudRunning =
                        usbGnssAutoBaudPhase == UsbGnssRepository.AutoBaudPhase.RUNNING
                    val baudOptions = UsbGnssDeviceIds.BAUD_OPTIONS.map { baud ->
                        UsbGnssBaudOption(baud, baud.toString())
                    }
                    val selectedBaud = baudOptions.firstOrNull { it.baud == usbGnssBaud }
                        ?: baudOptions.first { it.baud == UsbGnssDeviceIds.DEFAULT_BAUD }
                    SettingDropdownGeneric(
                        selectedValue = selectedBaud,
                        onValueChange = { option ->
                            settingsViewModel.saveUsbGnssBaudSetting(option.baud)
                        },
                        text = stringResource(R.string.settings_usb_gnss_baud_title),
                        description = stringResource(R.string.settings_usb_gnss_baud_desc),
                        enabled = !autoBaudRunning,
                        options = baudOptions,
                        selectorWidth = 300.dp,
                    )
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.requestUsbGnssAutoBaudDetect()
                        },
                        enabled = usbGnssDeviceId.isNotBlank() && !autoBaudRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_usb_gnss_auto_baud_title),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_usb_gnss_auto_baud_desc),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.requestUsbGnssReconnect()
                        },
                        enabled = usbGnssDeviceId.isNotBlank() && !autoBaudRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_usb_gnss_reconnect_title),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_usb_gnss_reconnect_desc),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                    val autoBaudStatus = when (usbGnssAutoBaudPhase) {
                        UsbGnssRepository.AutoBaudPhase.RUNNING ->
                            stringResource(
                                R.string.settings_usb_gnss_auto_baud_running,
                                usbGnssAutoBaudTrying,
                            )
                        UsbGnssRepository.AutoBaudPhase.SUCCESS ->
                            stringResource(
                                R.string.settings_usb_gnss_auto_baud_success,
                                usbGnssAutoBaudFound,
                            )
                        UsbGnssRepository.AutoBaudPhase.FAILED ->
                            stringResource(R.string.settings_usb_gnss_auto_baud_failed)
                        UsbGnssRepository.AutoBaudPhase.IDLE -> null
                    }
                    if (autoBaudStatus != null) {
                        Text(
                            text = autoBaudStatus,
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }
                item {
                    val statusText = when {
                        usbGnssDeviceId.isBlank() ->
                            stringResource(R.string.settings_usb_gnss_status_waiting_device)
                        usbGnssConnected ->
                            stringResource(R.string.settings_usb_gnss_status_connected)
                        else ->
                            stringResource(R.string.settings_usb_gnss_status_disconnected)
                    }
                    val nmeaText = if (usbGnssLastNmeaAtMs <= 0L) {
                        stringResource(R.string.settings_usb_gnss_nmea_none)
                    } else {
                        val ageSec = ((usbNmeaAgeTick - usbGnssLastNmeaAtMs).coerceAtLeast(0L) / 1000L)
                        stringResource(
                            R.string.settings_usb_gnss_nmea_age,
                            timeFormat.format(java.util.Date(usbGnssLastNmeaAtMs)) +
                                " (${ageSec}s)",
                        )
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.tboxBody,
                        color = if (usbGnssConnected) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = nmeaText,
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    if (!usbGnssLastError.isNullOrBlank()) {
                        Text(
                            text = usbGnssLastError.orEmpty(),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                item {
                    val moduleIdentity = GnssModuleProbe.identityFor(
                        usbGnssDeviceId,
                        usbGnssModuleByDevice,
                    )
                    val moduleLabel = when {
                        usbGnssModuleProbePhase == UsbGnssRepository.ModuleProbePhase.RUNNING ->
                            stringResource(R.string.settings_gnss_module_probing)
                        moduleIdentity == null ->
                            stringResource(R.string.settings_gnss_module_unknown)
                        !moduleIdentity.isKnown ->
                            stringResource(R.string.settings_gnss_module_unknown)
                        else ->
                            stringResource(
                                R.string.settings_gnss_module_known,
                                moduleIdentity.displayLabel().ifBlank { moduleIdentity.family.name },
                            )
                    }
                    Text(
                        text = moduleLabel,
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                    val probeBusy =
                        usbGnssModuleProbePhase == UsbGnssRepository.ModuleProbePhase.RUNNING ||
                            usbGnssAutoBaudPhase == UsbGnssRepository.AutoBaudPhase.RUNNING
                    val canReboot = moduleIdentity != null && (
                        moduleIdentity.family == GnssModuleFamily.UBLOX ||
                            GnssModuleCommands.softRebootAscii(moduleIdentity.family) != null
                        )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = rememberWrappedOnClick {
                                settingsViewModel.requestUsbGnssModuleProbe()
                            },
                            enabled = usbGnssDeviceId.isNotBlank() && usbGnssConnected && !probeBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.settings_gnss_module_probe),
                                style = MaterialTheme.typography.tboxButton,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                        Button(
                            onClick = rememberWrappedOnClick {
                                val now = System.currentTimeMillis()
                                if (now >= gnssRebootGuardUntilMs) {
                                    gnssRebootGuardUntilMs = now + 3_000L
                                    context.startService(
                                        Intent(context, BackgroundService::class.java).apply {
                                            action = BackgroundService.ACTION_GNSS_MODULE_REBOOT
                                        },
                                    )
                                }
                            },
                            enabled = canReboot && usbGnssConnected && !probeBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.settings_gnss_module_reboot),
                                style = MaterialTheme.typography.tboxButton,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                    if (moduleIdentity?.isUm980 == true) {
                        OutlinedButton(
                            onClick = rememberWrappedOnClick { showUm980UsbSettings = true },
                            enabled = usbGnssConnected && !probeBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(R.string.esp_um980_open_settings),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                    }
                }
            }
            if (locationSource == LocationSource.ESP32) {
                item {
                    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(Unit) {
                        while (isActive) {
                            nowTick = System.currentTimeMillis()
                            delay(500)
                        }
                    }
                    val um980Online = espLastGpsAtMs > 0L &&
                        nowTick - espLastGpsAtMs <= EspCompanionProtocol.UM980_ONLINE_TIMEOUT_MS
                    Button(
                        onClick = rememberWrappedOnClick {
                            val now = System.currentTimeMillis()
                            if (now >= gnssRebootGuardUntilMs) {
                                gnssRebootGuardUntilMs = now + 3_000L
                                context.startService(
                                    Intent(context, BackgroundService::class.java).apply {
                                        action = BackgroundService.ACTION_GNSS_MODULE_REBOOT
                                    },
                                )
                            }
                        },
                        enabled = um980Online,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            stringResource(R.string.settings_gnss_um980_reboot),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_gnss_um980_reboot_desc),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
            item {
                SettingSwitch(
                    isChecked = mockJunkFixFilter,
                    onCheckedChange = { enabled ->
                        settingsViewModel.saveMockJunkFixFilterSetting(enabled)
                    },
                    text = stringResource(R.string.settings_mock_junk_fix_filter_title),
                    description = stringResource(R.string.settings_mock_junk_fix_filter_desc),
                    enabled = true,
                )
            }
            item {
                SettingSwitch(
                    isChecked = isAutoSuspendTboxLocEnabled,
                    onCheckedChange = { enabled ->
                        settingsViewModel.saveAutoSuspendTboxLocSetting(enabled)
                    },
                    text = stringResource(R.string.settings_auto_suspend_loc_title),
                    description = stringResource(R.string.settings_auto_suspend_loc_desc),
                    enabled = !noTboxConnect,
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = rememberWrappedOnClick {
                            if (locCommandButtonsEnabled) {
                                locCommandButtonsEnabled = false
                                onServiceCommand(
                                    BackgroundService.ACTION_TBOX_APP_RESUME,
                                    BackgroundService.EXTRA_APP_NAME,
                                    "LOC",
                                )
                            }
                        },
                        enabled = locCommandButtonsEnabled && tboxConnected,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.location_button_resume_loc),
                            style = MaterialTheme.typography.tboxButton,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick {
                            if (locCommandButtonsEnabled) {
                                locCommandButtonsEnabled = false
                                onServiceCommand(
                                    BackgroundService.ACTION_TBOX_APP_SUSPEND,
                                    BackgroundService.EXTRA_APP_NAME,
                                    "LOC",
                                )
                            }
                        },
                        enabled = locCommandButtonsEnabled && tboxConnected,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.location_button_suspend_loc),
                            style = MaterialTheme.typography.tboxButton,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
                } // General
                LocationSection.Mock -> {
            item {
                val powerEditable = mockEnabledForSource
                val powers = listOf(
                    vad.dashing.tbox.location.MockPowerState.OFF,
                    vad.dashing.tbox.location.MockPowerState.WHEN_NO_FIX,
                    vad.dashing.tbox.location.MockPowerState.ALWAYS_ON,
                )
                val powerLabels = listOf(
                    stringResource(R.string.settings_mock_power_off_short),
                    stringResource(R.string.settings_mock_power_when_no_fix_short),
                    stringResource(R.string.settings_mock_power_always_on_short),
                )
                Text(
                    text = stringResource(R.string.settings_mock_location_title),
                    style = MaterialTheme.typography.tboxTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
                LocationModeButtonRow(
                    labels = powerLabels,
                    selectedIndex = powers.indexOf(
                        if (mockEnabledForSource) mockPowerState
                        else vad.dashing.tbox.location.MockPowerState.OFF,
                    ).coerceAtLeast(0),
                    enabled = powerEditable,
                    onSelect = { index -> onMockLocationSettingChanged(powers[index]) },
                )
                val powerDesc = when {
                    !mockEnabledForSource ->
                        stringResource(R.string.settings_mock_location_android_disabled)
                    mockPowerState == vad.dashing.tbox.location.MockPowerState.OFF ->
                        stringResource(R.string.settings_mock_power_off_desc)
                    mockPowerState == vad.dashing.tbox.location.MockPowerState.WHEN_NO_FIX ->
                        stringResource(R.string.settings_mock_power_when_no_fix_desc)
                    else -> stringResource(R.string.settings_mock_power_always_on_desc)
                }
                Text(
                    text = powerDesc,
                    style = MaterialTheme.typography.tboxBody,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
                Text(
                    text = if (mockAppSelected) {
                        stringResource(R.string.location_mock_app_selected)
                    } else {
                        stringResource(R.string.location_mock_app_not_selected)
                    },
                    style = MaterialTheme.typography.tboxBody,
                    color = if (mockAppSelected) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
                Text(
                    text = stringResource(R.string.location_mock_app_open_settings),
                    style = MaterialTheme.typography.tboxBody,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickableWithSound {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                                )
                            }.onFailure {
                                showLocationRequirementsDialog(context)
                            }
                        }
                        .padding(bottom = 8.dp),
                )
            }
            item {
                val mockPeriodOptionsLocalized = listOf(
                    MockPeriodOption(500L, stringResource(R.string.settings_mock_location_period_0_5s)),
                    MockPeriodOption(1000L, stringResource(R.string.settings_mock_location_period_1s)),
                    MockPeriodOption(2000L, stringResource(R.string.settings_mock_location_period_2s)),
                    MockPeriodOption(5000L, stringResource(R.string.settings_mock_location_period_5s)),
                )
                val selectedMockPeriod = mockPeriodOptionsLocalized.firstOrNull { it.periodMs == mockPeriodMs }
                    ?: mockPeriodOptionsLocalized.first { it.periodMs == 1000L }
                SettingDropdownGeneric(
                    selectedValue = selectedMockPeriod,
                    onValueChange = { option ->
                        settingsViewModel.saveMockLocationPeriodMs(option.periodMs)
                    },
                    text = stringResource(R.string.settings_mock_location_period_title),
                    description = stringResource(R.string.settings_mock_location_period_desc),
                    enabled = mockEnabledForSource && isMockLocationEnabled,
                    options = mockPeriodOptionsLocalized,
                    selectorWidth = 300.dp,
                )
            }
            item {
                val mockRetentionSettingsVisible =
                    mockEnabledForSource &&
                        mockPowerState != vad.dashing.tbox.location.MockPowerState.OFF
                if (mockRetentionSettingsVisible) {
                    SettingSliderInt(
                        value = mockRetentionAccuracyCeilingM.roundToInt(),
                        onValueChange = { settingsViewModel.saveMockRetentionAccuracyCeilingM(it) },
                        text = stringResource(
                            R.string.settings_mock_retention_accuracy_ceiling_title,
                            mockRetentionAccuracyCeilingM.roundToInt(),
                        ),
                        description = stringResource(
                            R.string.settings_mock_retention_accuracy_ceiling_desc,
                        ),
                        minValue = vad.dashing.tbox.location.MockRetentionAccuracy.MIN_CEILING_M.toInt(),
                        maxValue = vad.dashing.tbox.location.MockRetentionAccuracy.MAX_CEILING_M.toInt(),
                        enabled = mockEnabledForSource,
                    )
                }
            }
            item {
                val mockModeVisible =
                    mockEnabledForSource &&
                        mockPowerState == vad.dashing.tbox.location.MockPowerState.ALWAYS_ON
                val mockEnhanceControlsVisible =
                    mockEnabledForSource &&
                        mockPowerState != vad.dashing.tbox.location.MockPowerState.OFF
                val headingEnabled = mockEnhanceControlsVisible &&
                    effectiveMockCanSpeedMode.enhancesMock
                if (mockModeVisible) {
                    Text(
                        text = stringResource(R.string.settings_mock_fix_retention_note),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    )
                    val modes = listOf(
                        vad.dashing.tbox.location.MockCanSpeedMode.NONE,
                        vad.dashing.tbox.location.MockCanSpeedMode.WHEN_FIX_LOST,
                        vad.dashing.tbox.location.MockCanSpeedMode.ALWAYS,
                        vad.dashing.tbox.location.MockCanSpeedMode.CONSTANT,
                    )
                    val modeLabels = listOf(
                        stringResource(R.string.settings_mock_can_speed_direct_short),
                        stringResource(R.string.settings_mock_can_speed_when_fix_lost_short),
                        stringResource(R.string.settings_mock_can_speed_always_short),
                        stringResource(R.string.settings_mock_can_speed_constant_short),
                    )
                    Text(
                        text = stringResource(R.string.settings_mock_can_speed_mode_title),
                        style = MaterialTheme.typography.tboxTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                    LocationModeButtonRow(
                        labels = modeLabels,
                        selectedIndex = modes.indexOf(mockCanSpeedMode).coerceAtLeast(0),
                        enabled = true,
                        onSelect = { index ->
                            settingsViewModel.saveMockCanSpeedModeSetting(modes[index])
                        },
                    )
                    val modeDesc = when (mockCanSpeedMode) {
                        vad.dashing.tbox.location.MockCanSpeedMode.NONE ->
                            stringResource(R.string.settings_mock_can_speed_direct_desc)
                        vad.dashing.tbox.location.MockCanSpeedMode.ALWAYS ->
                            stringResource(R.string.settings_mock_can_speed_always_desc)
                        vad.dashing.tbox.location.MockCanSpeedMode.WHEN_FIX_LOST ->
                            stringResource(R.string.settings_mock_can_speed_when_fix_lost_desc)
                        vad.dashing.tbox.location.MockCanSpeedMode.CONSTANT ->
                            stringResource(R.string.settings_mock_can_speed_constant_desc)
                    }
                    Text(
                        text = modeDesc,
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                }
                data class HeadingSourceOption(
                    val source: vad.dashing.tbox.location.MockHeadingSource,
                    val label: String,
                ) {
                    override fun toString(): String = label
                }
                val huCanMode by UniversalCanRepository.mode.collectAsStateWithLifecycle()
                val huGyroOk = DrSensorRepository.isHuGyroAvailable(huCanMode, drSensor)
                val unavailHalSuffix = if (!huGyroOk) {
                    " (${stringResource(R.string.settings_mock_heading_source_unavailable_hal)})"
                } else {
                    ""
                }
                val headingOptions = listOf(
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.GYRO,
                        stringResource(R.string.settings_mock_heading_source_gyro) + unavailHalSuffix,
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.STEER,
                        stringResource(R.string.settings_mock_heading_source_steer),
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.GYRO_STEER,
                        stringResource(R.string.settings_mock_heading_source_gyro_steer) + unavailHalSuffix,
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.WHEELS,
                        stringResource(R.string.settings_mock_heading_source_wheels),
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.WHEELS_STEER,
                        stringResource(R.string.settings_mock_heading_source_wheels_steer),
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.PHONE_GYRO,
                        stringResource(R.string.settings_mock_heading_source_phone_gyro),
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.PHONE_COMPASS,
                        stringResource(R.string.settings_mock_heading_source_phone_compass),
                    ),
                    HeadingSourceOption(
                        vad.dashing.tbox.location.MockHeadingSource.PHONE_GYRO_COMPASS,
                        stringResource(R.string.settings_mock_heading_source_phone_gyro_compass),
                    ),
                )
                val selectedHeading = headingOptions.firstOrNull { it.source == mockHeadingSource }
                    ?: headingOptions.first()
                val steerLive by UniversalCanRepository.steerAngleState.collectAsStateWithLifecycle()
                val fallbackStatus by vad.dashing.tbox.location.HeadingFallbackStatusRepository.status.collectAsStateWithLifecycle()
                val phoneTelemetryUi by vad.dashing.tbox.location.PhoneTelemetryRepository.uiState.collectAsStateWithLifecycle()
                val pairedPhones by vad.dashing.tbox.phoneble.PhoneDirectRepository.phones.collectAsStateWithLifecycle()
                if (mockEnhanceControlsVisible) {
                    SettingDropdownGeneric(
                        selectedValue = selectedHeading,
                        onValueChange = { opt ->
                            settingsViewModel.saveMockHeadingSourceSetting(opt.source)
                        },
                        text = stringResource(R.string.settings_mock_heading_source_title),
                        description = stringResource(R.string.settings_mock_heading_source_desc),
                        enabled = headingEnabled,
                        options = headingOptions,
                        selectorWidth = 300.dp,
                    )
                    if (fallbackStatus.fallbackReason != null && headingEnabled) {
                        Text(
                            text = stringResource(
                                R.string.settings_mock_heading_fallback_active,
                                fallbackStatus.effectiveSource.name,
                                fallbackStatus.fallbackReason.orEmpty(),
                            ),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                        )
                    }
                    // With the phone as location source the same hint is already under the source selector.
                    if (locationSource != LocationSource.PHONE && mockHeadingSource.usesPhone && headingEnabled) {
                        Text(
                            text = stringResource(R.string.location_phone_direct_only_hint),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                        )
                        data class PhonePickOption(val idHex: String?, val label: String) {
                            override fun toString(): String = label
                        }
                        val autoLabel = stringResource(R.string.location_phone_telemetry_auto_first)
                        val phonePickOptions = buildList {
                            add(PhonePickOption(null, autoLabel))
                            pairedPhones.forEach { p ->
                                add(PhonePickOption(p.id, "${p.name} (${p.id})"))
                            }
                        }
                        val selectedPhonePick = phonePickOptions.firstOrNull {
                            it.idHex == phoneTelemetryUi.preferredPhoneIdHex
                        } ?: phonePickOptions.first()
                        SettingDropdownGeneric(
                            selectedValue = selectedPhonePick,
                            onValueChange = { opt ->
                                settingsViewModel.savePreferredPhoneTelemetryId(opt.idHex)
                            },
                            text = stringResource(R.string.location_phone_telemetry_active_phone),
                            description = stringResource(R.string.location_phone_telemetry_section_title),
                            enabled = true,
                            options = phonePickOptions,
                            selectorWidth = 300.dp,
                        )
                        val nowEl = android.os.SystemClock.elapsedRealtime()
                        fun fmtAge(at: Long): String =
                            if (at <= 0L) "—" else "${((nowEl - at).coerceAtLeast(0L) / 1000L)}s"
                        val activeLabel = phoneTelemetryUi.activePhoneName
                            ?: phoneTelemetryUi.activePhoneIdHex
                            ?: "—"
                        Text(
                            text = stringResource(
                                R.string.location_phone_telemetry_status_line,
                                activeLabel,
                                fmtAge(phoneTelemetryUi.lastLocAtElapsedMs),
                                fmtAge(phoneTelemetryUi.lastYawAtElapsedMs),
                                fmtAge(phoneTelemetryUi.lastMagAtElapsedMs),
                            ),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                        )
                        val mountLabel = phoneTelemetryUi.mountYawOffsetDeg?.let {
                            String.format(java.util.Locale.US, "%.1f°", it) +
                                if (phoneTelemetryUi.mountOffsetConfirmed) " (OK)" else " (~)"
                        } ?: "—"
                        Text(
                            text = stringResource(
                                R.string.location_phone_telemetry_compass_line,
                                phoneTelemetryUi.lastMagAccuracy?.toString() ?: "—",
                                phoneTelemetryUi.lastFieldStrengthUt?.let {
                                    String.format(java.util.Locale.US, "%.1f", it)
                                } ?: "—",
                                mountLabel,
                            ),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    if (mockHeadingSource == vad.dashing.tbox.location.MockHeadingSource.STEER &&
                        headingEnabled &&
                        steerLive == null
                    ) {
                        Text(
                            text = stringResource(R.string.settings_mock_heading_source_steer_unavailable),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                        )
                    }
                    if (mockHeadingSource == vad.dashing.tbox.location.MockHeadingSource.GYRO_STEER &&
                        headingEnabled &&
                        steerLive == null
                    ) {
                        Text(
                            text = stringResource(R.string.settings_mock_heading_source_gyro_steer_no_steer),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                        )
                    }
                    SettingSwitch(
                        isChecked = mockConsiderReverse,
                        onCheckedChange = { enabled ->
                            settingsViewModel.saveMockConsiderReverseSetting(enabled)
                        },
                        text = stringResource(R.string.settings_mock_consider_reverse_title),
                        description = stringResource(R.string.settings_mock_consider_reverse_desc),
                        enabled = headingEnabled,
                    )
                    SettingSwitch(
                        isChecked = constantAutoCalibEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.saveConstantAutoCalibEnabledSetting(enabled)
                        },
                        text = stringResource(R.string.settings_mock_constant_auto_calib_title),
                        description = stringResource(R.string.settings_mock_constant_auto_calib_desc),
                        enabled = effectiveMockCanSpeedMode.isConstantCalc,
                    )
                    SettingSwitch(
                        isChecked = idleYawBiasCalibEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.saveIdleYawBiasCalibEnabledSetting(enabled)
                        },
                        text = stringResource(R.string.settings_mock_idle_yaw_bias_calib_title),
                        description = stringResource(R.string.settings_mock_idle_yaw_bias_calib_desc),
                        enabled = effectiveMockCanSpeedMode.isConstantCalc,
                    )
                    SettingSwitch(
                        isChecked = onlineYawCalibEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.saveOnlineYawCalibEnabledSetting(enabled)
                        },
                        text = stringResource(R.string.settings_mock_online_yaw_calib_title),
                        description = stringResource(R.string.settings_mock_online_yaw_calib_desc),
                        enabled = headingEnabled,
                    )
                    SettingSwitch(
                        isChecked = mockRoadMatchEnabled && roadMatchToggleEnabled,
                        onCheckedChange = { enabled ->
                            if (roadMatchToggleEnabled) {
                                settingsViewModel.saveMockRoadMatchEnabledSetting(enabled)
                            }
                        },
                        text = stringResource(R.string.settings_mock_road_match_title),
                        description = stringResource(R.string.settings_mock_road_match_desc),
                        enabled = roadMatchToggleEnabled,
                    )
                    if (mockRoadMatchEnabled && roadMatchToggleEnabled) {
                        Text(
                            text = stringResource(R.string.settings_mock_road_match_mode_title),
                            style = MaterialTheme.typography.tboxTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                        val roadMatchModes = listOf(
                            vad.dashing.tbox.location.roadmatch.RoadMatchMode.ORDINARY,
                            vad.dashing.tbox.location.roadmatch.RoadMatchMode.RAILS,
                            vad.dashing.tbox.location.roadmatch.RoadMatchMode.FREE_TURNS,
                        )
                        val roadMatchModeLabels = listOf(
                            stringResource(R.string.settings_mock_road_match_mode_ordinary),
                            stringResource(R.string.settings_mock_road_match_mode_rails),
                            stringResource(R.string.settings_mock_road_match_mode_free_turns),
                        )
                        LocationModeButtonRow(
                            labels = roadMatchModeLabels,
                            selectedIndex = roadMatchModes.indexOf(mockRoadMatchMode).coerceAtLeast(0),
                            enabled = true,
                            onSelect = { index ->
                                settingsViewModel.saveMockRoadMatchModeSetting(roadMatchModes[index])
                            },
                        )
                        Text(
                            text = when (mockRoadMatchMode) {
                                vad.dashing.tbox.location.roadmatch.RoadMatchMode.RAILS ->
                                    stringResource(R.string.settings_mock_road_match_mode_rails_desc)
                                vad.dashing.tbox.location.roadmatch.RoadMatchMode.FREE_TURNS ->
                                    stringResource(R.string.settings_mock_road_match_mode_free_turns_desc)
                                else ->
                                    stringResource(R.string.settings_mock_road_match_mode_ordinary_desc)
                            },
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                        )
                        RoadMatchTuningEntryButton(
                            settingsViewModel = settingsViewModel,
                            enabled = true,
                        )
                    }
                }
            }
            item {
                LocationCalibrationEntryButtons(settingsViewModel = settingsViewModel)
            }
                } // Mock
                LocationSection.Cameras -> {
            item {
                RoadMapsEntryButton(
                    settingsViewModel = settingsViewModel,
                    enabled = true,
                )
            }
            item {
                SpeedCamCamerasSection(settingsViewModel = settingsViewModel)
            }
                } // Cameras
                LocationSection.DataDebug -> {
            val headingDebug = headingMotionDebug(mockHeadingSource, headingFallback)
            item {
                StatusRow(
                    stringResource(R.string.location_last_update),
                    lastRefresh,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_last_change),
                    lastUpdate,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                // Live receiver fix. geoDisplay.locateStatus stays true while retention
                // holds the last point, which made this row say «да» after GNSS went silent.
                val gnssFix = remember(locValues.locateStatus, locationUpdateTime, incomingBitRateTick) {
                    GnssFreshness.hasLiveFix(
                        locValues.locateStatus,
                        locationUpdateTime?.time,
                        System.currentTimeMillis(),
                    )
                }
                StatusRow(
                    stringResource(R.string.location_fixation),
                    if (gnssFix) yesLabel else noLabel,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_truth),
                    if (geoDisplay.isTruthful) yesLabel else noLabel,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_retention),
                    if (geoDisplay.retaining) yesLabel else noLabel,
                    labelColumnWidthPercent = 25,
                )
            }
            if (effectiveMockCanSpeedMode.isConstantCalc && isMockLocationEnabled) {
                item {
                    val dist = remember(incomingBitRateTick, geoDisplay) {
                        vad.dashing.tbox.location.ConstantDrRuntimeDebug.snapshot.shadowDistM
                    }
                    val distText = if (dist != null && dist.isFinite()) {
                        String.format(Locale.getDefault(), "%.1f", dist)
                    } else {
                        "—"
                    }
                    StatusRow(
                        stringResource(R.string.location_shadow_dist),
                        distText,
                        labelColumnWidthPercent = 25,
                    )
                }
            }
            item {
                // Debug: HU ReverseGearSwitch, HU PRND, TBox PRND (comma-separated).
                val switchText = when (reverseGearSwitch) {
                    true -> yesLabel
                    false -> noLabel
                    null -> "—"
                }
                val huPrnd = huGearBoxMode?.trim()?.takeIf { it.isNotEmpty() } ?: "—"
                val tboxPrnd = tboxGearBoxMode.trim().takeIf { it.isNotEmpty() } ?: "—"
                StatusRow(
                    stringResource(R.string.location_reverse_gear),
                    "$switchText, $huPrnd, $tboxPrnd",
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_utc),
                    dateTime,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                val bitRateText = remember(locationSource, incomingBitRateTick) {
                    LocationIncomingBitRate.formatBitsPerSec(
                        LocationIncomingBitRate.bitsPerSec(locationSource),
                    )
                }
                StatusRow(
                    stringResource(R.string.location_incoming_bitrate),
                    bitRateText,
                    labelColumnWidthPercent = 25,
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_raw_data),
                    locValues.rawValue.ifBlank { "—" },
                    labelColumnWidthPercent = 25,
                    valueMaxLines = Int.MAX_VALUE,
                )
            }
            item {
                val showMockCol = mockEnabledForSource && isMockLocationEnabled
                val mockBearing = geoDisplay.bearingDeg
                    ?.takeIf { it != 0f && it.isFinite() }
                    ?.let { String.format(Locale.getDefault(), "%.1f", it) }
                    ?: "—"
                GeoSourceCompareTable(
                    showMockColumn = showMockCol,
                    labelColumnWidthPercent = 25,
                    rows = listOf(
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_longitude),
                            gnssValue = String.format(Locale.getDefault(), "%.6f", locValues.longitude),
                            mockValue = String.format(Locale.getDefault(), "%.6f", geoDisplay.longitude),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_latitude),
                            gnssValue = String.format(Locale.getDefault(), "%.6f", locValues.latitude),
                            mockValue = String.format(Locale.getDefault(), "%.6f", geoDisplay.latitude),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_altitude),
                            gnssValue = String.format(Locale.getDefault(), "%.1f", locValues.altitude),
                            mockValue = String.format(Locale.getDefault(), "%.1f", geoDisplay.altitude),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_visible_satellites),
                            gnssValue = locValues.visibleSatellites.toString(),
                            mockValue = geoDisplay.visibleSatellites.toString(),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_used_satellites),
                            gnssValue = locValues.usingSatellites.toString(),
                            mockValue = geoDisplay.usingSatellites.toString(),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_speed),
                            gnssValue = String.format(Locale.getDefault(), "%.1f", locValues.speed),
                            mockValue = String.format(Locale.getDefault(), "%.1f", geoDisplay.speedKmh),
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_true_direction),
                            gnssValue = String.format(
                                Locale.getDefault(),
                                "%.1f",
                                locValues.trueDirection,
                            ),
                            mockValue = mockBearing,
                        ),
                        GeoSourceCompareRow(
                            label = stringResource(R.string.location_magnetic_direction),
                            gnssValue = String.format(
                                Locale.getDefault(),
                                "%.1f",
                                locValues.magneticDirection,
                            ),
                            mockValue = "—",
                        ),
                    ),
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_dr_source),
                    stringResource(headingDebug.selected.labelResId()),
                )
            }
            item {
                val phoneTelemetryUi by PhoneTelemetryRepository.uiState.collectAsStateWithLifecycle()
                val steerLive by UniversalCanRepository.steerAngleState.collectAsStateWithLifecycle()
                val wheelsDebug = remember(incomingBitRateTick) { WheelHeadingIntegrator.peekDebugSnapshot() }
                val wheelsFresh = WheelHeadingIntegrator.isFresh(incomingBitRateTick)
                StatusRow(
                    stringResource(R.string.location_dr_status),
                    headingMotionStatusText(
                        debug = headingDebug,
                        drStatus = drSensor.statusText,
                        phone = phoneTelemetryUi,
                        steerDeg = steerLive,
                        wheelsFresh = wheelsFresh,
                        wheelsDeltaDeg = wheelsDebug.lastDeltaDeg,
                    ),
                    valueMaxLines = 6,
                )
            }
            if (HeadingMotionDebugChannel.HU_IMU in headingDebug.channels) {
            item {
                StatusRow(
                    stringResource(R.string.location_dr_gyro_yaw),
                    formatDrFloat(
                        vad.dashing.tbox.location.GyroBiasStore.applyYaw(drSensor.gyroYaw),
                    ),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_dr_gyro_pitch),
                    formatDrFloat(
                        vad.dashing.tbox.location.GyroBiasStore.applyPitch(drSensor.gyroPitch),
                    ),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_dr_gyro_roll),
                    formatDrFloat(
                        vad.dashing.tbox.location.GyroBiasStore.applyRoll(drSensor.gyroRoll),
                    ),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_dr_gyro_temp),
                    formatDrFloat(drSensor.gyroTemp),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.location_dr_accel),
                    formatDrAccel(
                        vad.dashing.tbox.location.GyroBiasStore.applyAccelX(drSensor.accelX),
                        vad.dashing.tbox.location.GyroBiasStore.applyAccelY(drSensor.accelY),
                        vad.dashing.tbox.location.GyroBiasStore.applyAccelZ(drSensor.accelZ),
                    ),
                )
            }
            }

            item {
                val simulatedSourceLoss by
                    vad.dashing.tbox.location.SimulatedLocationSourceLoss.enabled
                        .collectAsStateWithLifecycle()
                SettingSwitch(
                    isChecked = simulatedSourceLoss,
                    onCheckedChange = { enabled ->
                        context.startService(
                            Intent(context, BackgroundService::class.java).apply {
                                action =
                                    BackgroundService.ACTION_SET_SIMULATED_LOCATION_SOURCE_LOSS
                                putExtra(
                                    BackgroundService.EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED,
                                    enabled,
                                )
                            },
                        )
                    },
                    text = stringResource(R.string.location_simulated_source_loss_title),
                    description = stringResource(R.string.location_simulated_source_loss_desc),
                    enabled = true,
                )
            }
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingsTitle(stringResource(R.string.location_geo_debug_log_title))
            }
            item {
                val geoDebug by vad.dashing.tbox.location.GeoDebugLogRecorder.uiState
                    .collectAsStateWithLifecycle()
                Text(
                    text = stringResource(R.string.location_geo_debug_log_desc),
                    style = MaterialTheme.typography.tboxBody,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Text(
                    text = if (geoDebug.recording) {
                        stringResource(R.string.location_geo_debug_log_recording, geoDebug.ticks)
                    } else {
                        stringResource(R.string.location_geo_debug_log_idle)
                    },
                    style = MaterialTheme.typography.tboxBody,
                    color = if (geoDebug.recording) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = rememberWrappedOnClick {
                            context.startService(
                                Intent(context, BackgroundService::class.java).apply {
                                    action = BackgroundService.ACTION_GEO_DEBUG_LOG_START
                                },
                            )
                        },
                        enabled = !geoDebug.recording,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(R.string.location_geo_debug_log_start),
                            style = MaterialTheme.typography.tboxButton,
                            textAlign = TextAlign.Center,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            context.startService(
                                Intent(context, BackgroundService::class.java).apply {
                                    action = BackgroundService.ACTION_GEO_DEBUG_LOG_STOP
                                },
                            )
                        },
                        enabled = geoDebug.recording,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(R.string.location_geo_debug_log_stop),
                            style = MaterialTheme.typography.tboxButton,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
                } // DataDebug
            }
        }
    }

    if (showUm980UsbSettings) {
        Um980SettingsDialog(
            transport = Um980SettingsTransport.USB,
            controlsEnabled = usbGnssConnected,
            settingsViewModel = settingsViewModel,
            onDismiss = { showUm980UsbSettings = false },
        )
    }
}


@Composable
private fun LocationModeButtonRow(
    labels: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            ModeButton(
                text = label,
                isSelected = selectedIndex == index,
                onClick = { onSelect(index) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun InfoTabContent(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onServiceCommand: (String, String, String) -> Unit
) {
    val yesLabel = stringResource(R.string.value_yes)
    val noLabel = stringResource(R.string.value_no)
    val tboxConnected by viewModel.tboxConnected.collectAsStateWithLifecycle()
    val noTboxConnect by settingsViewModel.noTboxConnect.collectAsStateWithLifecycle()
    val tboxConnectionTime by viewModel.tboxConnectionTime.collectAsStateWithLifecycle()
    val connectionTimeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val connectionTime = remember(tboxConnectionTime) {
        connectionTimeFormat.format(tboxConnectionTime)
    }
    val preventRestartSend by viewModel.preventRestartSend.collectAsStateWithLifecycle()
    val tboxAppSuspended by viewModel.tboxAppSuspended.collectAsStateWithLifecycle()
    val tboxMdcSuspended by viewModel.tboxMdcSuspended.collectAsStateWithLifecycle()
    val tboxSwdSuspended by viewModel.tboxSwdSuspended.collectAsStateWithLifecycle()
    val tboxLocSuspended by viewModel.tboxLocSuspended.collectAsStateWithLifecycle()
    val tboxAppStoped by viewModel.tboxAppStoped.collectAsStateWithLifecycle()
    val tboxMdcStoped by viewModel.tboxMdcStoped.collectAsStateWithLifecycle()
    val appVersion by settingsViewModel.appVersion.collectAsStateWithLifecycle()
    val mdcVersion by settingsViewModel.mdcVersion.collectAsStateWithLifecycle()
    val swdVersion by settingsViewModel.swdVersion.collectAsStateWithLifecycle()
    val udaVersion by settingsViewModel.udaVersion.collectAsStateWithLifecycle()
    val crtVersion by settingsViewModel.crtVersion.collectAsStateWithLifecycle()
    val locVersion by settingsViewModel.locVersion.collectAsStateWithLifecycle()
    val swVersion by settingsViewModel.swVersion.collectAsStateWithLifecycle()
    val hwVersion by settingsViewModel.hwVersion.collectAsStateWithLifecycle()
    val vinCode by settingsViewModel.vinCode.collectAsStateWithLifecycle()
    val isExpertModeEnabled by settingsViewModel.isExpertModeEnabled.collectAsStateWithLifecycle()
    val headUnitCanMode by settingsViewModel.headUnitCanMode.collectAsStateWithLifecycle()
    var updateVersionButtonEnabled by remember { mutableStateOf(true) }
    var udaDtcDialogVisible by remember { mutableStateOf(false) }

    LaunchedEffect(updateVersionButtonEnabled) {
        if (!updateVersionButtonEnabled) {
            delay(30000)
            updateVersionButtonEnabled = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            item { SettingsTitle(stringResource(R.string.info_device_section)) }
            item { HuTemperaturesSection(headUnitCanMode = headUnitCanMode) }
            item { HuSystemLoadSection() }
            item { RootSvcSettingsCard(headUnitCanMode = headUnitCanMode) }
            item { HuSystemNetworksSection() }
            item { HuUsbDevicesSection() }
            item { MqttStatusInfoSection() }
            item { CamdStatusInfoSection() }
            if (!noTboxConnect) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingsTitle(stringResource(R.string.info_tbox_section))
            }
            item {
                StatusRow(
                    label = stringResource(R.string.info_tbox_connection),
                    value = stringResource(
                        if (tboxConnected) {
                            R.string.info_tbox_connected_since
                        } else {
                            R.string.info_tbox_disconnected_since
                        },
                        connectionTime,
                    ),
                    color = if (tboxConnected) Color(0xFF4CAF50) else Color(0xFFFF0000),
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_suspend_app),
                    if (tboxAppSuspended) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_suspend_mdc),
                    if (tboxMdcSuspended) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_suspend_swd),
                    if (tboxSwdSuspended) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_suspend_loc),
                    if (tboxLocSuspended) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_stop_app),
                    if (tboxAppStoped) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_stop_mdc),
                    if (tboxMdcStoped) yesLabel else noLabel
                )
            }
            item {
                StatusRow(
                    stringResource(R.string.info_confirm_prevent_restart_swd),
                    if (preventRestartSend) yesLabel else noLabel
                )
            }
            item { StatusRow(stringResource(R.string.info_app_version_app), appVersion) }
            item { StatusRow(stringResource(R.string.info_app_version_crt), crtVersion) }
            item { StatusRow(stringResource(R.string.info_app_version_loc), locVersion) }
            item { StatusRow(stringResource(R.string.info_app_version_mdc), mdcVersion) }
            item { StatusRow(stringResource(R.string.info_app_version_swd), swdVersion) }
            item { StatusRow(stringResource(R.string.info_app_version_uda), udaVersion) }
            item { StatusRow(stringResource(R.string.info_sw_version), swVersion) }
            item { StatusRow(stringResource(R.string.info_hw_version), hwVersion) }
            item { StatusRow(stringResource(R.string.info_vin), vinCode) }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = rememberWrappedOnClick {
                            if (updateVersionButtonEnabled) {
                                updateVersionButtonEnabled = false
                                onServiceCommand(
                                    BackgroundService.ACTION_GET_INFO,
                                    "",
                                    ""
                                )
                            }
                        },
                        enabled = updateVersionButtonEnabled && tboxConnected
                    ) {
                        Text(
                            text = stringResource(R.string.button_request_tbox_info),
                            style = MaterialTheme.typography.tboxButton,
                            maxLines = 2,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (isExpertModeEnabled) {
                item {
                    Button(
                        onClick = rememberWrappedOnClick { udaDtcDialogVisible = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.button_uda_dtc),
                            style = MaterialTheme.typography.tboxButton,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            }
        }
        if (isExpertModeEnabled && !noTboxConnect) {
            UdaDtcDialog(
                visible = udaDtcDialogVisible,
                tboxConnected = tboxConnected,
                onServiceCommand = onServiceCommand,
                onDismiss = { udaDtcDialogVisible = false },
            )
        }
    }
}

private data class UpdateChannelDropdownOption(
    val channel: UpdateChannel,
    val label: String,
) {
    override fun toString(): String = label
}

private data class MockPeriodOption(
    val periodMs: Long,
    val label: String,
) {
    override fun toString(): String = label
}


private data class ModemSourceOption(
    val source: ModemSource,
    val label: String,
) {
    override fun toString(): String = label
}

private data class WifiModemModelOption(
    val model: WifiModemModel,
    val label: String,
) {
    override fun toString(): String = label
}

private data class WifiModemPollIntervalOption(
    val seconds: Int,
    val label: String,
) {
    override fun toString(): String = label
}

private data class HuInternetProbeIntervalOption(
    val seconds: Int,
    val label: String,
) {
    override fun toString(): String = label
}

private data class LocationSourceOption(
    val source: LocationSource,
    val label: String,
) {
    override fun toString(): String = label
}

private data class UsbGnssDeviceOption(
    val device: UsbGnssDevice?,
    val label: String,
) {
    override fun toString(): String = label
}

private data class UsbGnssBaudOption(
    val baud: Int,
    val label: String,
) {
    override fun toString(): String = label
}
