package vad.dashing.tbox.ui

import vad.dashing.tbox.backgroundServiceIntent
import vad.dashing.tbox.LeftMenuTabField
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.esp.BLE_RELAY_ONLINE_MS
import vad.dashing.tbox.esp.CompanionProtocolLogRecorder
import vad.dashing.tbox.esp.EspCompanionProtocol
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.esp.EspRelayDevice
import vad.dashing.tbox.esp.LocationSource
import vad.dashing.tbox.esp.Um980Commands
import vad.dashing.tbox.location.LocationIncomingBitRate
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxTitle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class EspCompanionSection {
    Settings,
    Data,
    Ble,
    Hotspot,
}

/** Subsection header inside a Companion horizontal section (same as ELM327 / Modem). */
@Composable
private fun CompanionSectionHeader(
    text: String,
    showTopDivider: Boolean = true,
) {
    if (showTopDivider) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    }
    Text(
        text = text,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun CompanionHelperText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One paired BLE relay board: online dot, id, toggle and 300 ms pulse. */
@Composable
private fun EspBleRelayRow(
    relay: EspRelayDevice,
    mask: Int?,
    online: Boolean,
    enabled: Boolean,
    onForget: () -> Unit,
) {
    val context = LocalContext.current
    val known = mask != null
    val closed = known && (mask and 1) != 0
    val controls = enabled && online && known
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (online) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    shape = CircleShape,
                ),
        )
        Column(modifier = Modifier.weight(1f)) {
            if (relay.name.isNotBlank()) {
                Text(
                    text = relay.name,
                    style = MaterialTheme.typography.tboxBody,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = relay.id,
                style = MaterialTheme.typography.tboxCaption,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        TextButton(
            onClick = rememberWrappedOnClick {
                context.startService(
                    backgroundServiceIntent(context).apply {
                        action = BackgroundServiceContract.ACTION_ESP_BLE_RELAY_PULSE
                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_ID, relay.id)
                        putExtra(BackgroundServiceContract.EXTRA_ESP_RELAY_DURATION_MS, 300L)
                    },
                )
            },
            enabled = controls,
        ) {
            Text(
                text = stringResource(R.string.esp_ble_relay_pulse),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        TextButton(
            onClick = rememberWrappedOnClick {
                context.startService(
                    backgroundServiceIntent(context).apply {
                        action = BackgroundServiceContract.ACTION_ESP_BLE_RELAY_SET
                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_RELAY_ID, relay.id)
                        // EXTRA_ESP_RELAY_MASK doubles as the boolean state extra.
                        putExtra(BackgroundServiceContract.EXTRA_ESP_RELAY_MASK, if (closed) 0 else 1)
                    },
                )
            },
            enabled = controls,
        ) {
            Text(
                text = stringResource(
                    when {
                        !known -> R.string.esp_ble_relay_unknown
                        closed -> R.string.esp_ble_relay_open
                        else -> R.string.esp_ble_relay_close
                    },
                ),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        TextButton(
            onClick = rememberWrappedOnClick { onForget() },
            enabled = enabled,
        ) {
            Text(
                text = stringResource(R.string.esp_ble_forget),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
}

@Composable
fun EspCompanionTabContent(
    settingsViewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val yesLabel = stringResource(R.string.value_yes)
    val noLabel = stringResource(R.string.value_no)
    val toastOtaOk = stringResource(R.string.esp_ota_ok)
    val companionEnabled by settingsViewModel.espCompanionEnabled.collectAsStateWithLifecycle()
    val connected by EspCompanionRepository.connected.collectAsStateWithLifecycle()
    val info by EspCompanionRepository.deviceInfo.collectAsStateWithLifecycle()
    val lastError by EspCompanionRepository.lastError.collectAsStateWithLifecycle()
    val lastMsgAt by EspCompanionRepository.lastMessageAtMs.collectAsStateWithLifecycle()
    val lastGps by EspCompanionRepository.lastGpsAtMs.collectAsStateWithLifecycle()
    val gpioMask by EspCompanionRepository.gpioMask.collectAsStateWithLifecycle()
    val relayMask by EspCompanionRepository.relayMask.collectAsStateWithLifecycle()
    val loc by EspCompanionRepository.locValues.collectAsStateWithLifecycle()
    val lastMag by EspCompanionRepository.lastMag.collectAsStateWithLifecycle()
    val lastMagAt by EspCompanionRepository.lastMagAtMs.collectAsStateWithLifecycle()
    val snapshot by EspCompanionRepository.um980ConfigSnapshot.collectAsStateWithLifecycle()
    val otaBusy by EspCompanionRepository.otaBusy.collectAsStateWithLifecycle()
    val otaProgress by EspCompanionRepository.otaProgress.collectAsStateWithLifecycle()
    val otaError by EspCompanionRepository.otaError.collectAsStateWithLifecycle()
    val otaSuccessEpoch by EspCompanionRepository.otaSuccessEpoch.collectAsStateWithLifecycle()
    val um980ConfigBusy by EspCompanionRepository.um980ConfigBusy.collectAsStateWithLifecycle()
    val bleOn by EspCompanionRepository.bleOn.collectAsStateWithLifecycle()
    val bleLearn by EspCompanionRepository.bleLearnActive.collectAsStateWithLifecycle()
    val bleMacs by EspCompanionRepository.bleMacs.collectAsStateWithLifecycle()
    val bleKeyed by EspCompanionRepository.bleKeyedMacs.collectAsStateWithLifecycle()
    var bleLearnKey by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(bleLearn) {
        if (!bleLearn) bleLearnKey = ""
    }
    val phones by EspCompanionRepository.phones.collectAsStateWithLifecycle()
    val bleRelays by EspCompanionRepository.bleRelays.collectAsStateWithLifecycle()
    val bleRelayMasks by EspCompanionRepository.bleRelayMasks.collectAsStateWithLifecycle()
    val bleRelayOnline by EspCompanionRepository.bleRelayOnline.collectAsStateWithLifecycle()
    val phoneLearn by EspCompanionRepository.phoneLearnActive.collectAsStateWithLifecycle()
    val pendingPhone by EspCompanionRepository.pendingPhone.collectAsStateWithLifecycle()
    val bleDevices by EspCompanionRepository.bleDevices.collectAsStateWithLifecycle()
    val bleDeviceNames by settingsViewModel.espBleDeviceNames.collectAsStateWithLifecycle()
    val companionLog by CompanionProtocolLogRecorder.uiState.collectAsStateWithLifecycle()

    val sections = EspCompanionSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.ESP_COMPANION.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            nowMs = System.currentTimeMillis()
        }
    }
    val um980Online = lastGps > 0L && nowMs - lastGps <= EspCompanionProtocol.UM980_ONLINE_TIMEOUT_MS
    val controlsEnabled = companionEnabled && connected && !otaBusy && !um980ConfigBusy

    // One CONFIG/MODE/MASK/VERSION read per visit while UM980 is online.
    var autoSnapshotRefreshDone by remember { mutableStateOf(false) }
    LaunchedEffect(companionEnabled, connected, um980Online, otaBusy, um980ConfigBusy, info.um980) {
        if (autoSnapshotRefreshDone) return@LaunchedEffect
        if (!companionEnabled || !connected || !info.um980 || !um980Online || otaBusy || um980ConfigBusy) {
            return@LaunchedEffect
        }
        autoSnapshotRefreshDone = true
        context.sendUm980Cmds(Um980Commands.refreshSnapshotCommands())
    }

    var showUm980Settings by remember { mutableStateOf(false) }
    var showCanConsole by remember { mutableStateOf(false) }
    var showRebootConfirm by remember { mutableStateOf(false) }
    var forgetRelay by remember { mutableStateOf<EspRelayDevice?>(null) }
    var pendingOtaFile by remember { mutableStateOf<File?>(null) }
    var pendingOtaDisplayName by remember { mutableStateOf("") }

    val otaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                prepareOtaCacheFile(context, uri)
            }
            prepared.fold(
                onSuccess = { (file, name) ->
                    pendingOtaFile = file
                    pendingOtaDisplayName = name
                },
                onFailure = { e ->
                    Toast.makeText(
                        context,
                        otaErrorMessage(context, e.message),
                        Toast.LENGTH_LONG,
                    ).show()
                },
            )
        }
    }

    LaunchedEffect(otaSuccessEpoch) {
        if (!EspCompanionRepository.consumeOtaSuccess(otaSuccessEpoch)) return@LaunchedEffect
        Toast.makeText(context, toastOtaOk, Toast.LENGTH_LONG).show()
        try {
            delay(1_500L)
        } finally {
            EspCompanionRepository.clearOtaUiState()
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val utcText = loc.utcTime?.formatDateTime().orEmpty()
    val gpioBits = (if (info.gpioInCount > 0) info.gpioInCount else 4).coerceIn(1, 16)
    val relayBits = (if (info.relayCount > 0) info.relayCount else 2).coerceIn(1, 8)
    val companionIncomingBps = remember(nowMs) {
        LocationIncomingBitRate.formatBitsPerSec(
            LocationIncomingBitRate.bitsPerSec(LocationSource.ESP32),
        )
    }
    val magFresh = lastMagAt > 0L && nowMs - lastMagAt <= 1_500L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_esp_companion),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        EspCompanionSection.Settings -> R.string.esp_tab_settings
                        EspCompanionSection.Data -> R.string.esp_tab_data
                        EspCompanionSection.Ble -> R.string.esp_tab_ble
                        EspCompanionSection.Hotspot -> R.string.esp_tab_hotspot
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (selectedSection) {
                EspCompanionSection.Settings -> {
                    SettingSwitch(
                        isChecked = companionEnabled,
                        onCheckedChange = { enabled ->
                            settingsViewModel.saveEspCompanionEnabledSetting(enabled)
                        },
                        text = stringResource(R.string.esp_connect_enabled_title),
                        description = stringResource(R.string.esp_connect_enabled_desc),
                        enabled = true,
                    )
                    CompanionSectionHeader(stringResource(R.string.esp_status_title))
                    StatusRow(
                        stringResource(R.string.esp_usb_status),
                        if (connected) {
                            stringResource(R.string.esp_connected)
                        } else {
                            stringResource(R.string.esp_disconnected)
                        },
                    )
                    StatusRow(stringResource(R.string.esp_firmware), info.firmwareVersion.ifBlank { "—" })
                    StatusRow(
                        stringResource(R.string.esp_um980_version),
                        snapshot.um980Version?.ifBlank { "—" } ?: "—",
                    )
                    StatusRow(stringResource(R.string.esp_last_error), lastError?.ifBlank { "—" } ?: "—")
                    StatusRow(
                        stringResource(R.string.esp_last_message_at),
                        if (lastMsgAt > 0L) timeFormat.format(Date(lastMsgAt)) else "—",
                    )
                    StatusRow(
                        stringResource(R.string.location_incoming_bitrate),
                        companionIncomingBps,
                    )
                    StatusRow(
                        stringResource(R.string.esp_can_status),
                        if (info.can) yesLabel else noLabel,
                    )
                    if (info.can) {
                        StatusRow(
                            stringResource(R.string.esp_can_backend),
                            info.canBackend.ifBlank { "mcp2515" },
                        )
                    }
                    StatusRow(
                        stringResource(R.string.esp_gnss_status),
                        if (info.gnss) yesLabel else noLabel,
                    )
                    StatusRow(
                        stringResource(R.string.esp_gnss_chip),
                        info.gnssChip.ifBlank { "—" },
                    )
                    StatusRow(
                        stringResource(R.string.esp_gnss_model),
                        info.gnssModel.ifBlank { "—" },
                    )
                    StatusRow(
                        stringResource(R.string.esp_gnss_baud),
                        if (info.um980Baud > 0) info.um980Baud.toString() else "—",
                    )
                    StatusRow(
                        stringResource(R.string.esp_mag_status),
                        if (!info.magSupported) {
                            stringResource(R.string.esp_mag_chip_need_fw_short)
                        } else if (info.mag) {
                            yesLabel
                        } else {
                            noLabel
                        },
                    )
                    StatusRow(
                        stringResource(R.string.esp_mag_chip_status),
                        info.magChip.ifBlank { "—" },
                    )
                    if (info.um980) {
                        val baudOptions = EspCompanionProtocol.UM980_BAUD_OPTIONS.map {
                            BaudOption(it, it.toString())
                        }
                        val selectedBaud = baudOptions.firstOrNull { it.baud == info.um980Baud }
                            ?: baudOptions.first { it.baud == 115200 }
                        SettingDropdownGeneric(
                            selectedValue = selectedBaud,
                            onValueChange = { opt ->
                                context.startService(
                                    backgroundServiceIntent(context).apply {
                                        action = BackgroundServiceContract.ACTION_ESP_UM980_BAUD
                                        putExtra(BackgroundServiceContract.EXTRA_ESP_UM980_BAUD, opt.baud)
                                    },
                                )
                            },
                            text = stringResource(R.string.esp_um980_baud),
                            description = stringResource(R.string.esp_um980_baud_desc),
                            enabled = controlsEnabled,
                            options = baudOptions,
                            selectorWidth = 300.dp,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick { showRebootConfirm = true },
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Text(stringResource(R.string.esp_reboot), style = MaterialTheme.typography.tboxButton)
                    }
                    Button(
                        onClick = rememberWrappedOnClick {
                            otaPicker.launch(arrayOf("application/octet-stream", "*/*"))
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                    ) {
                        Text(stringResource(R.string.esp_ota_update), style = MaterialTheme.typography.tboxButton)
                    }
                    if (otaBusy || (otaProgress > 0 && otaError.isNullOrBlank())) {
                        Text(
                            text = if (otaProgress <= 0) {
                                stringResource(R.string.esp_ota_erasing)
                            } else {
                                stringResource(R.string.esp_ota_progress, otaProgress)
                            },
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        LinearProgressIndicator(
                            progress = { otaProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                        )
                    }
                    if (!otaBusy && !otaError.isNullOrBlank()) {
                        Text(
                            text = otaErrorMessage(context, otaError),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    if (info.can) {
                        CompanionSectionHeader(stringResource(R.string.esp_can_open))
                        Button(
                            onClick = rememberWrappedOnClick { showCanConsole = true },
                            enabled = controlsEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(R.string.esp_can_open),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                        CompanionHelperText(stringResource(R.string.esp_can_open_desc))
                    }
                    if (info.um980) {
                        CompanionSectionHeader(stringResource(R.string.esp_um980_settings_title))
                        Button(
                            onClick = rememberWrappedOnClick { showUm980Settings = true },
                            enabled = controlsEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(R.string.esp_um980_open_settings),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                        CompanionHelperText(stringResource(R.string.esp_um980_open_settings_desc))
                    }
                }

                EspCompanionSection.Data -> {
                    CompanionSectionHeader(
                        stringResource(R.string.esp_gpio_inputs),
                        showTopDivider = false,
                    )
                    StatusRow(
                        stringResource(R.string.esp_gpio_inputs),
                        Integer.toBinaryString(gpioMask).padStart(gpioBits, '0'),
                    )
                    StatusRow(
                        stringResource(R.string.esp_relays),
                        Integer.toBinaryString(relayMask).padStart(relayBits, '0'),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (ch in 0 until relayBits) {
                            val on = (relayMask and (1 shl ch)) != 0
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    context.startService(
                                        backgroundServiceIntent(context).apply {
                                            action = BackgroundServiceContract.ACTION_ESP_RELAY_TOGGLE
                                            putExtra(BackgroundServiceContract.EXTRA_ESP_RELAY_CHANNEL, ch)
                                        },
                                    )
                                },
                                enabled = controlsEnabled,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = stringResource(R.string.esp_relay_n, ch) + if (on) " ●" else " ○",
                                    style = MaterialTheme.typography.tboxButton,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    CompanionSectionHeader(stringResource(R.string.esp_gnss_status))
                    StatusRow(
                        stringResource(R.string.esp_gnss_online),
                        if (um980Online) yesLabel else noLabel,
                    )
                    StatusRow(stringResource(R.string.location_fixation), if (loc.locateStatus) yesLabel else noLabel)
                    StatusRow(stringResource(R.string.location_latitude), loc.latitude.toString())
                    StatusRow(stringResource(R.string.location_longitude), loc.longitude.toString())
                    StatusRow(stringResource(R.string.location_used_satellites), loc.usingSatellites.toString())
                    StatusRow(stringResource(R.string.location_visible_satellites), loc.visibleSatellites.toString())
                    StatusRow(
                        stringResource(R.string.location_speed),
                        String.format(Locale.getDefault(), "%.1f", loc.speed),
                    )
                    StatusRow(stringResource(R.string.location_utc), utcText)
                    StatusRow(
                        stringResource(R.string.location_last_change),
                        loc.updateTime?.let { timeFormat.format(it) }.orEmpty(),
                    )
                    CompanionSectionHeader(stringResource(R.string.esp_mag_status))
                    StatusRow(
                        stringResource(R.string.esp_mag_seen),
                        if (info.magSeen.isEmpty()) "—" else info.magSeen.joinToString(", "),
                    )
                    StatusRow(
                        stringResource(R.string.esp_mag_heading),
                        if (magFresh && lastMag.ok) {
                            String.format(Locale.getDefault(), "%.1f°", lastMag.headingDeg)
                        } else {
                            "—"
                        },
                    )
                    StatusRow(
                        stringResource(R.string.esp_mag_fs),
                        if (magFresh && lastMag.ok) {
                            String.format(Locale.getDefault(), "%.1f µT", lastMag.fs)
                        } else {
                            "—"
                        },
                    )
                    CompanionSectionHeader(stringResource(R.string.esp_companion_log_title))
                    CompanionHelperText(stringResource(R.string.esp_companion_log_desc))
                    Text(
                        text = if (companionLog.recording) {
                            stringResource(R.string.esp_companion_log_recording, companionLog.events)
                        } else {
                            stringResource(R.string.esp_companion_log_idle)
                        },
                        style = MaterialTheme.typography.tboxBody,
                        color = if (companionLog.recording) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    SettingSwitch(
                        isChecked = companionLog.huMarksEnabled,
                        onCheckedChange = { enabled ->
                            if (!enabled && CompanionProtocolLogRecorder.isRecording() &&
                                CompanionProtocolLogRecorder.isHuMarksEnabled()
                            ) {
                                CompanionProtocolLogRecorder.appendMark("META", "huMarks=off")
                            }
                            CompanionProtocolLogRecorder.setHuMarksEnabled(enabled)
                            if (enabled && CompanionProtocolLogRecorder.isRecording()) {
                                CompanionProtocolLogRecorder.appendMark("META", "huMarks=on")
                            }
                        },
                        text = stringResource(R.string.esp_companion_log_hu_marks_title),
                        description = stringResource(R.string.esp_companion_log_hu_marks_desc),
                        enabled = companionEnabled,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = rememberWrappedOnClick {
                                context.startService(
                                    backgroundServiceIntent(context).apply {
                                        action = BackgroundServiceContract.ACTION_COMPANION_LOG_START
                                    },
                                )
                            },
                            enabled = companionEnabled && !companionLog.recording,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.esp_companion_log_start),
                                style = MaterialTheme.typography.tboxButton,
                                textAlign = TextAlign.Center,
                            )
                        }
                        OutlinedButton(
                            onClick = rememberWrappedOnClick {
                                context.startService(
                                    backgroundServiceIntent(context).apply {
                                        action = BackgroundServiceContract.ACTION_COMPANION_LOG_STOP
                                    },
                                )
                            },
                            enabled = companionLog.recording,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.esp_companion_log_stop),
                                style = MaterialTheme.typography.tboxButton,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                EspCompanionSection.Ble -> {
                    CompanionSectionHeader(
                        stringResource(R.string.esp_ble_title),
                        showTopDivider = false,
                    )
                    if (!info.ble) {
                        CompanionHelperText(stringResource(R.string.esp_ble_need_fw))
                    } else {
                        SettingSwitch(
                            isChecked = bleOn,
                            onCheckedChange = { enabled ->
                                context.startService(
                                    backgroundServiceIntent(context).apply {
                                        action = BackgroundServiceContract.ACTION_ESP_BLE_SET
                                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_ON, enabled)
                                    },
                                )
                            },
                            text = stringResource(R.string.esp_ble_scan),
                            description = stringResource(R.string.esp_ble_scan_desc),
                            enabled = controlsEnabled,
                        )
                        if (info.bleRelay && bleRelays.isNotEmpty()) {
                            for (relay in bleRelays) {
                                val seen = bleRelayOnline[relay.id] ?: 0L
                                EspBleRelayRow(
                                    relay = relay,
                                    mask = bleRelayMasks[relay.id],
                                    online = seen > 0L && nowMs - seen <= BLE_RELAY_ONLINE_MS,
                                    enabled = controlsEnabled,
                                    onForget = { forgetRelay = relay },
                                )
                            }
                        }
                        if (info.phone) {
                            CompanionHelperText(
                                stringResource(
                                    R.string.esp_phone_slots,
                                    bleMacs.size + phones.size + bleRelays.size,
                                ),
                            )
                        }
                        if (bleLearn) {
                            Text(
                                text = stringResource(R.string.esp_ble_learning),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            CompanionHelperText(stringResource(R.string.esp_ble_learn_hint))
                        }
                        if (info.bleKey) {
                            EspBleLearnKeyField(
                                value = bleLearnKey,
                                onValueChange = { bleLearnKey = it },
                                enabled = controlsEnabled && !bleLearn,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    context.startService(
                                        backgroundServiceIntent(context).apply {
                                            if (bleLearn) {
                                                action = BackgroundServiceContract.ACTION_ESP_BLE_LEARN_END
                                            } else {
                                                action = BackgroundServiceContract.ACTION_ESP_BLE_LEARN_BEGIN
                                                if (info.bleKey) {
                                                    putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_KEY, bleLearnKey)
                                                }
                                            }
                                        },
                                    )
                                },
                                enabled = controlsEnabled && (
                                    bleLearn || !info.bleKey ||
                                        EspCompanionProtocol.normalizeBleKey(bleLearnKey) != null
                                    ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (bleLearn) R.string.esp_ble_learn_cancel else R.string.esp_ble_learn,
                                    ),
                                    style = MaterialTheme.typography.tboxButton,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            if (bleMacs.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = rememberWrappedOnClick {
                                        settingsViewModel.clearEspBleDeviceNames(bleMacs)
                                        context.startService(
                                            backgroundServiceIntent(context).apply {
                                                action = BackgroundServiceContract.ACTION_ESP_BLE_FORGET
                                                putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_FORGET_ALL, true)
                                            },
                                        )
                                    },
                                    enabled = controlsEnabled,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = stringResource(R.string.esp_ble_forget_all),
                                        style = MaterialTheme.typography.tboxButton,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        if (bleMacs.isEmpty()) {
                            CompanionHelperText(stringResource(R.string.esp_ble_no_devices))
                        } else {
                            CompanionSectionHeader(stringResource(R.string.esp_ble_devices))
                            for (mac in bleMacs) {
                                val runtime = bleDevices[mac]
                                var nameDraft by remember(mac, bleDeviceNames[mac]) {
                                    mutableStateOf(bleDeviceNames[mac].orEmpty())
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutlinedTextField(
                                        value = nameDraft,
                                        onValueChange = { nameDraft = it },
                                        label = {
                                            Text(stringResource(R.string.esp_ble_device_name))
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = mac,
                                            style = MaterialTheme.typography.tboxCaption,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = rememberWrappedOnClick {
                                                settingsViewModel.saveEspBleDeviceName(mac, nameDraft)
                                            },
                                        ) {
                                            Text(
                                                stringResource(R.string.esp_ble_save_name),
                                                style = MaterialTheme.typography.tboxButton,
                                            )
                                        }
                                        TextButton(
                                            onClick = rememberWrappedOnClick {
                                                settingsViewModel.removeEspBleDeviceName(mac)
                                                context.startService(
                                                    backgroundServiceIntent(context).apply {
                                                        action = BackgroundServiceContract.ACTION_ESP_BLE_FORGET
                                                        putExtra(BackgroundServiceContract.EXTRA_ESP_BLE_MAC, mac)
                                                    },
                                                )
                                            },
                                            enabled = controlsEnabled,
                                        ) {
                                            Text(
                                                stringResource(R.string.esp_ble_forget),
                                                style = MaterialTheme.typography.tboxButton,
                                            )
                                        }
                                    }
                                    StatusRow(
                                        stringResource(R.string.esp_ble_battery),
                                        runtime?.batteryPercent?.let { "$it%" } ?: "—",
                                        showDivider = false,
                                    )
                                    StatusRow(
                                        stringResource(R.string.esp_ble_last_event),
                                        runtime?.lastEventLabel() ?: "—",
                                        showDivider = false,
                                    )
                                    if (info.bleKey) {
                                        EspBleRemoteKeyEditor(
                                            mac = mac,
                                            keyed = mac in bleKeyed,
                                            enabled = controlsEnabled,
                                        )
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(top = 4.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    )
                                }
                            }
                        }
                        CompanionSectionHeader(stringResource(R.string.esp_phone_devices))
                        if (!info.phone) {
                            CompanionHelperText(stringResource(R.string.esp_phone_need_fw))
                        } else {
                            if (phoneLearn) {
                                Text(
                                    text = stringResource(R.string.esp_phone_pairing),
                                    style = MaterialTheme.typography.tboxBody,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                CompanionHelperText(stringResource(R.string.esp_phone_pair_hint))
                            }
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    context.startService(
                                        backgroundServiceIntent(context).apply {
                                            action = if (phoneLearn) {
                                                BackgroundServiceContract.ACTION_ESP_PHONE_LEARN_END
                                            } else {
                                                BackgroundServiceContract.ACTION_ESP_PHONE_LEARN_BEGIN
                                            }
                                        },
                                    )
                                },
                                enabled = controlsEnabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (phoneLearn) {
                                            R.string.esp_phone_pair_cancel
                                        } else {
                                            R.string.esp_phone_pair
                                        },
                                    ),
                                    style = MaterialTheme.typography.tboxButton,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            if (phones.isEmpty()) {
                                CompanionHelperText(stringResource(R.string.esp_phone_empty))
                            } else {
                                for (phone in phones) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (phone.name.isNotBlank()) {
                                                Text(
                                                    text = phone.name,
                                                    style = MaterialTheme.typography.tboxBody,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                            Text(
                                                text = phone.id,
                                                style = MaterialTheme.typography.tboxCaption,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        TextButton(
                                            onClick = rememberWrappedOnClick {
                                                context.startService(
                                                    backgroundServiceIntent(context).apply {
                                                        action = BackgroundServiceContract.ACTION_ESP_PHONE_FORGET
                                                        putExtra(BackgroundServiceContract.EXTRA_ESP_PHONE_ID, phone.id)
                                                    },
                                                )
                                            },
                                            enabled = controlsEnabled,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.esp_ble_forget),
                                                style = MaterialTheme.typography.tboxButton,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                EspCompanionSection.Hotspot -> {
                    EspCompanionHotspotSection(
                        settingsViewModel = settingsViewModel,
                        companionEnabled = companionEnabled,
                        companionConnected = connected,
                        firmwareSupportsAp = info.ap,
                    )
                }
            }
        }
    }

    if (showUm980Settings) {
        Um980SettingsDialog(
            transport = Um980SettingsTransport.COMPANION,
            controlsEnabled = controlsEnabled,
            settingsViewModel = settingsViewModel,
            onDismiss = { showUm980Settings = false },
        )
    }

    if (showCanConsole) {
        CanCompanionDialog(
            controlsEnabled = controlsEnabled,
            onDismiss = { showCanConsole = false },
        )
    }

    pendingPhone?.let { pending ->
        AlertDialog(
            onDismissRequest = {
                EspCompanionRepository.clearPendingPhone()
                context.startService(
                    backgroundServiceIntent(context).apply {
                        action = BackgroundServiceContract.ACTION_ESP_PHONE_DENY
                        putExtra(BackgroundServiceContract.EXTRA_ESP_PHONE_ID, pending.id)
                    },
                )
            },
            title = { AppAlertDialogTitle(stringResource(R.string.esp_phone_allow_title, pending.name)) },
            text = {
                val kind = stringResource(
                    if (pending.kind == "relay") {
                        R.string.esp_phone_kind_relay
                    } else {
                        R.string.esp_phone_kind_phone
                    },
                )
                AppAlertDialogText(
                    stringResource(R.string.esp_phone_allow_detail, kind, pending.id),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        EspCompanionRepository.clearPendingPhone()
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_ESP_PHONE_ALLOW
                                putExtra(BackgroundServiceContract.EXTRA_ESP_PHONE_ID, pending.id)
                            },
                        )
                    },
                ) {
                    Text(stringResource(R.string.esp_phone_allow_yes))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        EspCompanionRepository.clearPendingPhone()
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_ESP_PHONE_DENY
                                putExtra(BackgroundServiceContract.EXTRA_ESP_PHONE_ID, pending.id)
                            },
                        )
                    },
                ) {
                    Text(stringResource(R.string.esp_phone_allow_no))
                }
            },
        )
    }

    forgetRelay?.let { relay ->
        AlertDialog(
            onDismissRequest = { forgetRelay = null },
            title = { AppAlertDialogTitle(stringResource(R.string.esp_ble_relay_forget_title)) },
            text = {
                val seen = bleRelayOnline[relay.id] ?: 0L
                val online = seen > 0L && nowMs - seen <= BLE_RELAY_ONLINE_MS
                AppAlertDialogText(
                    stringResource(
                        if (online) {
                            R.string.esp_ble_relay_forget_message
                        } else {
                            R.string.esp_ble_relay_forget_offline
                        },
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        forgetRelay = null
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_ESP_PHONE_FORGET
                                putExtra(BackgroundServiceContract.EXTRA_ESP_PHONE_ID, relay.id)
                            },
                        )
                    },
                ) {
                    Text(stringResource(R.string.esp_ble_forget))
                }
            },
            dismissButton = {
                TextButton(onClick = { forgetRelay = null }) {
                    Text(stringResource(R.string.esp_phone_allow_no))
                }
            },
        )
    }

    if (showRebootConfirm) {
        AlertDialog(
            onDismissRequest = { showRebootConfirm = false },
            title = { AppAlertDialogTitle(stringResource(R.string.esp_reboot_confirm_title)) },
            text = {
                AppAlertDialogText(stringResource(R.string.esp_reboot_confirm_message))
            },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        showRebootConfirm = false
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_ESP_REBOOT
                            },
                        )
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.esp_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = rememberWrappedOnClick { showRebootConfirm = false }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    pendingOtaFile?.let { file ->
        val sizeLabel = formatByteSize(file.length())
        AlertDialog(
            onDismissRequest = {
                file.delete()
                pendingOtaFile = null
            },
            title = { AppAlertDialogTitle(stringResource(R.string.esp_ota_confirm_title)) },
            text = {
                AppAlertDialogText(
                    stringResource(
                        R.string.esp_ota_confirm_message,
                        pendingOtaDisplayName.ifBlank { file.name },
                        sizeLabel,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        pendingOtaFile = null
                        context.startService(
                            backgroundServiceIntent(context).apply {
                                action = BackgroundServiceContract.ACTION_ESP_OTA
                                putExtra(BackgroundServiceContract.EXTRA_ESP_OTA_PATH, file.absolutePath)
                            },
                        )
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.esp_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        file.delete()
                        pendingOtaFile = null
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun CanCompanionDialog(
    controlsEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val info by EspCompanionRepository.deviceInfo.collectAsStateWithLifecycle()
    val frames by EspCompanionRepository.canRecentFrames.collectAsStateWithLifecycle()
    val baudOptions = remember {
        EspCompanionProtocol.CAN_BAUD_OPTIONS.map { BaudOption(it, it.toString()) }
    }
    val selectedBaud = baudOptions.firstOrNull { it.baud == info.canBaud }
        ?: baudOptions.first { it.baud == 500_000 }
    var filterId by remember { mutableStateOf("") }
    var filterMask by remember { mutableStateOf("7FF") }
    var filterExt by remember { mutableStateOf(false) }
    var sendId by remember { mutableStateOf("") }
    var sendData by remember { mutableStateOf("") }
    var sendExt by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }

    DisposableEffect(Unit) {
        context.startService(
            backgroundServiceIntent(context).apply {
                action = BackgroundServiceContract.ACTION_ESP_CAN_CONSOLE_OPEN
            },
        )
        onDispose {
            context.startService(
                backgroundServiceIntent(context).apply {
                    action = BackgroundServiceContract.ACTION_ESP_CAN_CONSOLE_CLOSE
                },
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            // Tall CAN console: claim height so Close stays pinned (AppList pattern).
            modifier = Modifier.tboxDialogSurfaceFill(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            ) {
                AppAlertDialogTitle(stringResource(R.string.esp_can_dialog_title))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    SettingDropdownGeneric(
                        selectedValue = selectedBaud,
                        onValueChange = { opt ->
                            context.startService(
                                backgroundServiceIntent(context).apply {
                                    action = BackgroundServiceContract.ACTION_ESP_CAN_BAUD
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_BAUD, opt.baud)
                                },
                            )
                        },
                        text = stringResource(R.string.esp_can_baud),
                        description = stringResource(R.string.esp_can_baud_desc),
                        enabled = controlsEnabled,
                        options = baudOptions,
                        selectorWidth = 220.dp,
                    )
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            context.startService(
                                backgroundServiceIntent(context).apply {
                                    action = BackgroundServiceContract.ACTION_ESP_CAN_FILTER
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_ACCEPT_ALL, true)
                                },
                            )
                        },
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            stringResource(R.string.esp_can_accept_all),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    OutlinedTextField(
                        value = filterId,
                        onValueChange = { filterId = it },
                        label = { Text(stringResource(R.string.esp_can_filter_id)) },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                    OutlinedTextField(
                        value = filterMask,
                        onValueChange = { filterMask = it },
                        label = { Text(stringResource(R.string.esp_can_filter_mask)) },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = filterExt,
                            onCheckedChange = { filterExt = it },
                            enabled = controlsEnabled,
                        )
                        Text(
                            stringResource(R.string.esp_can_filter_ext),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick {
                            context.startService(
                                backgroundServiceIntent(context).apply {
                                    action = BackgroundServiceContract.ACTION_ESP_CAN_FILTER
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_ID, filterId)
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_MASK, filterMask)
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_FILTER_EXT, filterExt)
                                },
                            )
                        },
                        enabled = controlsEnabled && filterId.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    ) {
                        Text(
                            stringResource(R.string.esp_can_filter_apply),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedTextField(
                        value = sendId,
                        onValueChange = { sendId = it },
                        label = { Text(stringResource(R.string.esp_can_send_id)) },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = sendData,
                        onValueChange = { sendData = it },
                        label = { Text(stringResource(R.string.esp_can_send_data)) },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = sendExt,
                            onCheckedChange = { sendExt = it },
                            enabled = controlsEnabled,
                        )
                        Text(
                            stringResource(R.string.esp_can_send_ext),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick {
                            context.startService(
                                backgroundServiceIntent(context).apply {
                                    action = BackgroundServiceContract.ACTION_ESP_CAN_TX
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_TX_ID, sendId)
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_TX_DATA, sendData)
                                    putExtra(BackgroundServiceContract.EXTRA_ESP_CAN_TX_EXT, sendExt)
                                },
                            )
                        },
                        enabled = controlsEnabled && sendId.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    ) {
                        Text(
                            stringResource(R.string.esp_can_send),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = stringResource(R.string.esp_can_recent_title),
                        style = MaterialTheme.typography.tboxTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    val newestFirst = remember(frames) { frames.asReversed().take(80) }
                    if (newestFirst.isEmpty()) {
                        Text(
                            text = stringResource(R.string.esp_can_recent_empty),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        for (entry in newestFirst) {
                            Text(
                                text = timeFormat.format(Date(entry.atMs)) + " " +
                                    EspCompanionProtocol.formatCanFrame(entry.frame),
                                style = MaterialTheme.typography.tboxCaption,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
                TextButton(
                    onClick = rememberWrappedOnClick(onDismiss),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_close))
                }
            }
        }
    }
}

private fun prepareOtaCacheFile(context: Context, uri: Uri): Result<Pair<File, String>> {
    return runCatching {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "esp32_companion.bin"
        val out = File(context.cacheDir, "esp_ota_${System.currentTimeMillis()}.bin")
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        } ?: error("bad_file")
        if (!out.isFile || out.length() <= 0L) {
            out.delete()
            error("empty")
        }
        val first = out.inputStream().use { it.read() }
        EspCompanionProtocol.validateFirmwareImage(out.length(), first)?.let { code ->
            out.delete()
            error(code)
        }
        out to name
    }
}

private fun otaErrorMessage(context: Context, code: String?): String {
    val timeout = context.getString(R.string.esp_ota_error_timeout)
    if (code == "timeout") return timeout
    if (code != null && code.startsWith("timeout:")) {
        val detail = code.removePrefix("timeout:")
        return if (detail.isEmpty()) timeout else "$timeout ($detail)"
    }
    return when (code) {
        "no_usb" -> context.getString(R.string.esp_ota_error_no_usb)
        "bad_file" -> context.getString(R.string.esp_ota_error_bad_file)
        "empty" -> context.getString(R.string.esp_ota_error_empty)
        "too_large" -> context.getString(R.string.esp_ota_error_too_large)
        "bad_magic" -> context.getString(R.string.esp_ota_error_bad_magic)
        null, "" -> context.getString(R.string.esp_ota_error_bad_file)
        else -> context.getString(R.string.esp_ota_error_generic, code)
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}

private fun Context.sendUm980Cmd(cmd: String) {
    startService(
        backgroundServiceIntent(this).apply {
            action = BackgroundServiceContract.ACTION_ESP_UM980_CMD
            putExtra(BackgroundServiceContract.EXTRA_ESP_UM980_CMD, cmd)
        },
    )
}

private fun Context.sendUm980Cmds(cmds: List<String>, refreshAfter: Boolean = false) {
    startService(
        backgroundServiceIntent(this).apply {
            action = BackgroundServiceContract.ACTION_ESP_UM980_CMD
            putStringArrayListExtra(
                BackgroundServiceContract.EXTRA_ESP_UM980_CMDS,
                ArrayList(cmds),
            )
            putExtra(BackgroundServiceContract.EXTRA_ESP_UM980_REFRESH_AFTER, refreshAfter)
        },
    )
}

private data class BaudOption(val baud: Int, val label: String) {
    override fun toString(): String = label
}

