package vad.dashing.tbox.ui

import vad.dashing.tbox.LeftMenuTabField
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.obd.Elm327BluetoothPower
import vad.dashing.tbox.obd.Elm327Protocol
import vad.dashing.tbox.obd.ObdDtc
import vad.dashing.tbox.obd.ObdDtcCatalog
import vad.dashing.tbox.obd.ObdDtcExport
import vad.dashing.tbox.obd.ObdInterestAggregator
import vad.dashing.tbox.obd.ObdMonitorItem
import vad.dashing.tbox.obd.ObdMonitorStatus
import vad.dashing.tbox.obd.ObdPid
import vad.dashing.tbox.obd.ObdRepository
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.valueToString
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


private enum class Elm327Section {
    Connection,
    Diagnostics,
    Pid,
    Terminal,
}

private val ELM327_NRC_CONDITIONS = Regex("""(?i)7F\s*[0-9A-F]{2}\s*22""")

@Composable
fun elm327ErrorText(code: String): String {
    val trimmed = code.trim()
    if (ELM327_NRC_CONDITIONS.containsMatchIn(trimmed)) {
        return stringResource(R.string.elm327_err_conditions)
    }
    if (trimmed.startsWith("Bluetooth connect timeout", ignoreCase = true)) {
        return stringResource(R.string.elm327_err_bt_connect_timeout)
    }
    val res = when (trimmed) {
        "no_device" -> R.string.elm327_err_no_device
        "not_connected" -> R.string.elm327_err_not_connected
        "not_elm327" -> R.string.elm327_err_not_elm327
        "Bluetooth disabled" -> R.string.elm327_err_bt_disabled
        "bt_off" -> R.string.elm327_status_bt_off
        "no_permission" -> R.string.elm327_bt_permission_needed
        "fc_setup_failed" -> R.string.elm327_err_fc_setup_failed
        "session_open_failed" -> R.string.elm327_err_session_open_failed
        "read_failed" -> R.string.elm327_err_read_failed
        "unexpected_response" -> R.string.elm327_err_unexpected_response
        "truncated_response" -> R.string.elm327_err_truncated_response
        "no_bitfield" -> R.string.elm327_err_no_bitfield
        "short_bitfield" -> R.string.elm327_err_short_bitfield
        "no_monitor_data" -> R.string.elm327_err_no_monitor_data
        "short_monitor" -> R.string.elm327_err_short_monitor
        "empty" -> R.string.elm327_err_empty
        "no hex" -> R.string.elm327_err_no_hex
        "no_vin_payload" -> R.string.elm327_err_no_vin_payload
        "dtc_failed" -> R.string.elm327_err_dtc_failed
        "clear_failed" -> R.string.elm327_err_clear_failed
        else -> null
    }
    return if (res != null) stringResource(res) else trimmed
}

@Composable
private fun Elm327SectionBanner(enabled: Boolean, connected: Boolean) {
    val text = when {
        !enabled -> stringResource(R.string.elm327_section_disabled)
        !connected -> stringResource(R.string.elm327_section_not_connected)
        else -> return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.error,
    )
}

/** Subsection header inside an ELM327 horizontal section (same as ESP Companion). */
@Composable
private fun Elm327SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    showTopDivider: Boolean = true,
) {
    if (showTopDivider) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    }
    Text(
        text = text,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

private fun cancelElmDiscovery(context: Context) {
    val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    try {
        adapter.cancelDiscovery()
    } catch (_: SecurityException) {
    }
}

@Composable
fun Elm327Tab(
    settingsViewModel: SettingsViewModel,
) {
    Elm327TabContent(settingsViewModel = settingsViewModel)
}

@Composable
fun Elm327TabContent(
    settingsViewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val toastSavedTo = stringResource(R.string.toast_saved_to)
    val toastExportError = stringResource(R.string.elm327_dtc_export_error)
    val scope = rememberCoroutineScope()
    val enabled by settingsViewModel.elm327Enabled.collectAsStateWithLifecycle()
    val selectedAddress by settingsViewModel.elm327DeviceAddress.collectAsStateWithLifecycle()
    val savedPin by settingsViewModel.elm327PairingPin.collectAsStateWithLifecycle()
    val supportedPidsRaw by settingsViewModel.elm327SupportedPids.collectAsStateWithLifecycle()
    val discoveryAtMs by settingsViewModel.elm327DiscoveryAtMs.collectAsStateWithLifecycle()
    val connected by ObdRepository.connected.collectAsStateWithLifecycle()
    val status by ObdRepository.statusText.collectAsStateWithLifecycle()
    val lastError by ObdRepository.lastError.collectAsStateWithLifecycle()
    val adapterVoltage by ObdRepository.adapterVoltage.collectAsStateWithLifecycle()
    val adapterVersion by ObdRepository.adapterVersion.collectAsStateWithLifecycle()
    val protocolDescription by ObdRepository.protocolDescription.collectAsStateWithLifecycle()
    val protocolNumber by ObdRepository.protocolNumber.collectAsStateWithLifecycle()
    val lastResponseMs by ObdRepository.lastResponseMs.collectAsStateWithLifecycle()
    val busErrors by ObdRepository.busErrors.collectAsStateWithLifecycle()
    val dtcCodes by ObdRepository.dtcCodes.collectAsStateWithLifecycle()
    val pendingDtcCodes by ObdRepository.pendingDtcCodes.collectAsStateWithLifecycle()
    val permanentDtcCodes by ObdRepository.permanentDtcCodes.collectAsStateWithLifecycle()
    val dtcReading by ObdRepository.dtcReading.collectAsStateWithLifecycle()
    val dtcClearing by ObdRepository.dtcClearing.collectAsStateWithLifecycle()
    val dtcLastReadAtMs by ObdRepository.dtcLastReadAtMs.collectAsStateWithLifecycle()
    val pendingDtcLastReadAtMs by ObdRepository.pendingDtcLastReadAtMs.collectAsStateWithLifecycle()
    val permanentDtcLastReadAtMs by ObdRepository.permanentDtcLastReadAtMs.collectAsStateWithLifecycle()
    val dtcError by ObdRepository.dtcError.collectAsStateWithLifecycle()
    val dtcReadEverSucceeded by ObdRepository.dtcReadEverSucceeded.collectAsStateWithLifecycle()
    val pendingDtcReadEverSucceeded by ObdRepository.pendingDtcReadEverSucceeded.collectAsStateWithLifecycle()
    val permanentDtcReadEverSucceeded by ObdRepository.permanentDtcReadEverSucceeded.collectAsStateWithLifecycle()
    val vin by ObdRepository.vin.collectAsStateWithLifecycle()
    val vinLastReadAtMs by ObdRepository.vinLastReadAtMs.collectAsStateWithLifecycle()
    val vinReadEverSucceeded by ObdRepository.vinReadEverSucceeded.collectAsStateWithLifecycle()
    val vinError by ObdRepository.vinError.collectAsStateWithLifecycle()
    val vinReading by ObdRepository.vinReading.collectAsStateWithLifecycle()
    val diagPackRunning by ObdRepository.diagPackRunning.collectAsStateWithLifecycle()
    val diagPackError by ObdRepository.diagPackError.collectAsStateWithLifecycle()
    val diagPackLastCompletedAtMs by ObdRepository.diagPackLastCompletedAtMs.collectAsStateWithLifecycle()
    val discoveryRunning by ObdRepository.discoveryRunning.collectAsStateWithLifecycle()
    val discoveryError by ObdRepository.discoveryError.collectAsStateWithLifecycle()
    val freezeFrameReading by ObdRepository.freezeFrameReading.collectAsStateWithLifecycle()
    val freezeFrameError by ObdRepository.freezeFrameError.collectAsStateWithLifecycle()
    val freezeFrameDtc by ObdRepository.freezeFrameDtc.collectAsStateWithLifecycle()
    val freezeFrameValues by ObdRepository.freezeFrameValues.collectAsStateWithLifecycle()
    val freezeFrameLastReadAtMs by ObdRepository.freezeFrameLastReadAtMs.collectAsStateWithLifecycle()
    val freezeFrameReadEverSucceeded by ObdRepository.freezeFrameReadEverSucceeded.collectAsStateWithLifecycle()
    val monitorReading by ObdRepository.monitorReading.collectAsStateWithLifecycle()
    val monitorError by ObdRepository.monitorError.collectAsStateWithLifecycle()
    val monitorSinceCleared by ObdRepository.monitorSinceCleared.collectAsStateWithLifecycle()
    val monitorThisCycle by ObdRepository.monitorThisCycle.collectAsStateWithLifecycle()
    val monitorLastReadAtMs by ObdRepository.monitorLastReadAtMs.collectAsStateWithLifecycle()
    val monitorReadEverSucceeded by ObdRepository.monitorReadEverSucceeded.collectAsStateWithLifecycle()

    val supportedMode01Pids = remember(supportedPidsRaw) {
        Elm327Protocol.decodeSupportedPids(supportedPidsRaw)
    }
    val discoveryDone = discoveryAtMs > 0L
    var showClearDtcConfirm by remember { mutableStateOf(false) }
    var bondedRefreshToken by remember { mutableIntStateOf(0) }
    val bondedDevices = remember(bondedRefreshToken) {
        loadBondedBluetoothDevices(context)
    }
    val foundDevices = remember { mutableStateListOf<BtDeviceEntry>() }
    var scanning by remember { mutableStateOf(false) }
    var manualMac by remember { mutableStateOf("") }
    var pinInput by remember(savedPin) { mutableStateOf(savedPin) }
    var dtcCatalogReady by remember { mutableStateOf(ObdDtcCatalog.isLoaded()) }
    var exportAfterDiagPack by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { ObdDtcCatalog.ensureLoaded(context) }
        }
        dtcCatalogReady = ObdDtcCatalog.isLoaded()
    }

    LaunchedEffect(diagPackRunning, diagPackLastCompletedAtMs) {
        if (!exportAfterDiagPack) return@LaunchedEffect
        if (diagPackRunning) return@LaunchedEffect
        if (diagPackLastCompletedAtMs <= 0L) return@LaunchedEffect
        exportAfterDiagPack = false
        val result = withContext(Dispatchers.IO) {
            runCatching { ObdDtcExport.writeToDownloads(context) }
        }
        if (result.isSuccess) {
            Toast.makeText(
                context,
                toastSavedTo.format(result.getOrNull()?.absolutePath.orEmpty()),
                Toast.LENGTH_LONG,
            ).show()
        } else {
            Toast.makeText(
                context,
                toastExportError.format(result.exceptionOrNull()?.message.orEmpty()),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val discoveryReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> scanning = true
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = intent.getBluetoothDeviceExtra() ?: return
                        val address = device.address.orEmpty()
                        if (address.isBlank()) return
                        val name = if (canReadBluetoothDeviceName(context)) {
                            bluetoothDeviceNameOrEmpty(device)
                        } else {
                            ""
                        }
                        if (foundDevices.none { it.address.equals(address, ignoreCase = true) }) {
                            foundDevices += BtDeviceEntry(name = name, address = address)
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
        }
        ContextCompat.registerReceiver(
            context,
            discoveryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            context.unregisterReceiver(discoveryReceiver)
            cancelElmDiscovery(context)
        }
    }

    DisposableEffect(Unit) {
        ObdInterestAggregator.setSourcePids("elm327_tab", setOf(ObdPid.ADAPTER_VOLTAGE.id))
        onDispose { ObdInterestAggregator.clearSource("elm327_tab") }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        bondedRefreshToken++
    }

    fun missingPermissions(permissions: Array<String>): Array<String> =
        permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

    fun ensureBtPermissionAndRefresh() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val missing = missingPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing)
                return
            }
        }
        bondedRefreshToken++
    }

    fun startDiscovery() {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
        if (!adapter.isEnabled) return
        foundDevices.clear()
        scanning = adapter.startDiscovery()
    }

    fun ensureScanPermissionsAndScan() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        val missing = missingPermissions(needed)
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing)
            return
        }
        startDiscovery()
    }

    val bluetoothScope = rememberCoroutineScope()
    LaunchedEffect(context) { vad.dashing.tbox.bluetooth.BluetoothController.start(context) }
    val bluetoothSnapshot by vad.dashing.tbox.bluetooth.BluetoothController.snapshot.collectAsStateWithLifecycle()
    val bluetoothEnabled = bluetoothSnapshot.enabled
    val canToggleBluetooth = remember {
        Elm327BluetoothPower.canToggleBluetooth(context)
    }

    val statusLabel = when {
        !enabled -> stringResource(R.string.elm327_status_stopped)
        selectedAddress.isBlank() -> stringResource(R.string.elm327_status_no_device)
        status == "no_permission" -> stringResource(R.string.elm327_bt_permission_needed)
        status == "bt_off" || (!bluetoothEnabled && status != "enabling_bt") ->
            stringResource(R.string.elm327_status_bt_off)
        status == "enabling_bt" -> stringResource(R.string.elm327_status_enabling_bt)
        connected -> stringResource(R.string.elm327_status_connected)
        status == "pairing" -> stringResource(R.string.elm327_status_pairing)
        status == "starting" -> stringResource(R.string.elm327_status_starting)
        status == "connecting" -> stringResource(R.string.elm327_status_connecting)
        status == "reconnecting" -> stringResource(R.string.elm327_status_reconnecting)
        else -> stringResource(R.string.elm327_status_disconnected)
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val sections = Elm327Section.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.ELM327.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_elm327),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        Elm327Section.Connection -> R.string.elm327_tab_connection
                        Elm327Section.Diagnostics -> R.string.elm327_tab_diagnostics
                        Elm327Section.Pid -> R.string.elm327_tab_pid
                        Elm327Section.Terminal -> R.string.elm327_tab_terminal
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
                Elm327Section.Connection -> {
                    SettingSwitch(
                        isChecked = enabled,
                        onCheckedChange = { settingsViewModel.saveElm327EnabledSetting(it) },
                        text = stringResource(R.string.elm327_enabled_title),
                        description = stringResource(R.string.elm327_enabled_desc),
                        enabled = true,
                    )
                    SettingSwitch(
                        isChecked = bluetoothEnabled,
                        onCheckedChange = { on ->
                            bluetoothScope.launch {
                                val result = vad.dashing.tbox.bluetooth.BluetoothController.setEnabled(context, on)
                                if (!result.success) {
                                    Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        text = stringResource(R.string.elm327_bluetooth_title),
                        description = stringResource(R.string.elm327_bluetooth_desc),
                        enabled = canToggleBluetooth,
                    )

                    Elm327SectionHeader(stringResource(R.string.elm327_status_title))
                    StatusRow(stringResource(R.string.elm327_link_status), statusLabel)
                    StatusRow(
                        stringResource(R.string.elm327_bluetooth_title),
                        if (bluetoothEnabled) {
                            stringResource(R.string.elm327_bluetooth_on)
                        } else {
                            stringResource(R.string.elm327_bluetooth_off)
                        },
                    )
                    StatusRow(
                        stringResource(R.string.elm327_adapter_voltage),
                        adapterVoltage?.let { "${valueToString(it, accuracy = 1)} V" } ?: "—",
                    )
                    if (!adapterVersion.isNullOrBlank()) {
                        StatusRow(stringResource(R.string.elm327_adapter_version), adapterVersion!!)
                    }
                    StatusRow(
                        stringResource(R.string.elm327_protocol_desc),
                        protocolDescription?.ifBlank { "—" } ?: "—",
                    )
                    StatusRow(
                        stringResource(R.string.elm327_protocol_num),
                        protocolNumber?.ifBlank { "—" } ?: "—",
                    )
                    StatusRow(
                        stringResource(R.string.elm327_last_response_ms),
                        lastResponseMs?.let { stringResource(R.string.elm327_ms_fmt, it) } ?: "—",
                    )
                    StatusRow(
                        stringResource(R.string.elm327_bus_errors),
                        busErrors.toString(),
                    )
                    StatusRow(
                        stringResource(R.string.elm327_last_error),
                        lastError?.takeIf { it.isNotBlank() }?.let { elm327ErrorText(it) } ?: "—",
                    )

                    Elm327SectionHeader(stringResource(R.string.elm327_device_title))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = rememberWrappedOnClick { ensureBtPermissionAndRefresh() },
                        ) {
                            Text(
                                stringResource(R.string.elm327_device_refresh),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                        OutlinedButton(
                            onClick = rememberWrappedOnClick { ensureScanPermissionsAndScan() },
                            enabled = !scanning,
                        ) {
                            Text(
                                stringResource(
                                    if (scanning) {
                                        R.string.elm327_device_scanning
                                    } else {
                                        R.string.elm327_device_scan
                                    },
                                ),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                    }
                    val knownDevices = (bondedDevices + foundDevices)
                        .distinctBy { it.address.uppercase(Locale.US) }
                        .sortedBy { it.name.ifBlank { it.address }.lowercase(Locale.US) }
                    if (knownDevices.isEmpty()) {
                        Text(
                            text = stringResource(R.string.elm327_device_list_empty),
                            style = MaterialTheme.typography.tboxBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!bluetoothEnabled) {
                            Text(
                                text = stringResource(R.string.elm327_status_bt_off),
                                style = MaterialTheme.typography.tboxCaption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val btConnectMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.BLUETOOTH_CONNECT,
                            ) != PackageManager.PERMISSION_GRANTED
                        if (btConnectMissing) {
                            Text(
                                text = stringResource(R.string.elm327_bt_permission_needed),
                                style = MaterialTheme.typography.tboxCaption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        knownDevices.forEach { device ->
                            val selected = device.address.equals(selectedAddress, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickableWithSound(role = Role.RadioButton) {
                                        settingsViewModel.saveElm327DeviceAddressSetting(device.address)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null,
                                )
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(
                                        text = device.name.ifBlank { device.address },
                                        style = MaterialTheme.typography.tboxBody,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = device.address,
                                        style = MaterialTheme.typography.tboxCaption,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    val macRegex = remember { Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$") }
                    val manualMacValid = macRegex.matches(manualMac)
                    OutlinedTextField(
                        value = manualMac,
                        onValueChange = { value ->
                            manualMac = value.filter { it.isLetterOrDigit() || it == ':' }.take(17)
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.elm327_device_manual_mac)) },
                        textStyle = MaterialTheme.typography.tboxBody.copy(fontFamily = FontFamily.Monospace),
                        isError = manualMac.isNotEmpty() && !manualMacValid,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (manualMac.isNotEmpty() && !manualMacValid) {
                        Text(
                            text = stringResource(R.string.elm327_device_manual_hint),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.saveElm327DeviceAddressSetting(manualMac.uppercase(Locale.US))
                        },
                        enabled = manualMacValid,
                    ) {
                        Text(
                            stringResource(R.string.elm327_device_use),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value -> pinInput = value.filter { it.isDigit() }.take(16) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.elm327_pairing_pin_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.elm327_pairing_pin_hint),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = rememberWrappedOnClick {
                            settingsViewModel.saveElm327PairingPinSetting(pinInput)
                        },
                        enabled = pinInput.trim() != savedPin,
                    ) {
                        Text(
                            stringResource(R.string.elm327_pairing_pin_save),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }

                }
                Elm327Section.Diagnostics -> {
                    Elm327SectionBanner(enabled = enabled, connected = connected)
                    Elm327SectionHeader(
                        stringResource(R.string.elm327_monitor_section_title),
                        showTopDivider = false,
                    )
                    Text(
                        text = stringResource(R.string.elm327_monitor_section_desc),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val dtcBusy =
                        dtcReading || dtcClearing || discoveryRunning || freezeFrameReading ||
                            monitorReading || diagPackRunning || vinReading
                    Button(
                        onClick = rememberWrappedOnClick {
                            exportAfterDiagPack = true
                            ObdInterestAggregator.requestDiagPack()
                        },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (diagPackRunning) {
                                stringResource(R.string.elm327_diag_pack_running)
                            } else {
                                stringResource(R.string.elm327_diag_pack_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Text(
                        text = stringResource(R.string.elm327_diag_pack_desc),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (diagPackError != null) {
                        Text(
                            text = stringResource(R.string.elm327_diag_pack_error, elm327ErrorText(diagPackError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestMonitorStatus() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (monitorReading) {
                                stringResource(R.string.elm327_monitor_reading)
                            } else {
                                stringResource(R.string.elm327_monitor_read_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    if (monitorError != null) {
                        Text(
                            text = stringResource(R.string.elm327_monitor_error, elm327ErrorText(monitorError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (monitorLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(monitorLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        monitorReading -> {
                            Text(
                                text = stringResource(R.string.elm327_monitor_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !monitorReadEverSucceeded -> {
                            Text(
                                text = stringResource(R.string.elm327_monitor_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        else -> {
                            MonitorStatusBlock(
                                title = stringResource(R.string.elm327_monitor_since_cleared_title),
                                status = monitorSinceCleared,
                            )
                            MonitorStatusBlock(
                                title = stringResource(R.string.elm327_monitor_this_cycle_title),
                                status = monitorThisCycle,
                            )
                        }
                    }

                    Elm327SectionHeader(stringResource(R.string.elm327_dtc_section_title))
                    Text(
                        text = stringResource(R.string.elm327_dtc_desc_note),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestStoredDtcs() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (dtcReading) {
                                stringResource(R.string.elm327_dtc_reading)
                            } else {
                                stringResource(R.string.elm327_dtc_read_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestPendingDtcs() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.elm327_dtc_read_pending_button),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestPermanentDtcs() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.elm327_dtc_read_permanent_button),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestVin() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (vinReading) {
                                stringResource(R.string.elm327_vin_reading)
                            } else {
                                stringResource(R.string.elm327_vin_read_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    Button(
                        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestFreezeFrame() },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (freezeFrameReading) {
                                stringResource(R.string.elm327_ff_reading)
                            } else {
                                stringResource(R.string.elm327_ff_read_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    OutlinedButton(
                        onClick = rememberWrappedOnClick { showClearDtcConfirm = true },
                        enabled = enabled && connected && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (dtcClearing) {
                                stringResource(R.string.elm327_dtc_clearing)
                            } else {
                                stringResource(R.string.elm327_dtc_clear_button)
                            },
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    val canExportDtc =
                        dtcReadEverSucceeded ||
                            pendingDtcReadEverSucceeded ||
                            permanentDtcReadEverSucceeded ||
                            freezeFrameReadEverSucceeded ||
                            monitorReadEverSucceeded ||
                            vinReadEverSucceeded
                    OutlinedButton(
                        onClick = rememberWrappedOnClick {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { ObdDtcExport.writeToDownloads(context) }
                                }
                                if (result.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        toastSavedTo.format(result.getOrNull()?.absolutePath.orEmpty()),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        toastExportError.format(result.exceptionOrNull()?.message.orEmpty()),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        },
                        enabled = canExportDtc && !dtcBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.elm327_dtc_export_button),
                            style = MaterialTheme.typography.tboxButton,
                        )
                    }
                    if (dtcError != null) {
                        Text(
                            text = stringResource(R.string.elm327_dtc_error, elm327ErrorText(dtcError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Elm327SectionHeader(
                        stringResource(R.string.elm327_dtc_stored_title),
                        showTopDivider = false,
                    )
                    if (dtcLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(dtcLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        dtcReading -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !dtcReadEverSucceeded && dtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        dtcReadEverSucceeded && dtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_none),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        else -> {
                            dtcCodes.forEach { dtc ->
                                DtcCodeRow(dtc = dtc, catalogReady = dtcCatalogReady)
                            }
                        }
                    }
                    Elm327SectionHeader(
                        stringResource(R.string.elm327_dtc_pending_title),
                        showTopDivider = false,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (pendingDtcLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(pendingDtcLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        dtcReading -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !pendingDtcReadEverSucceeded && pendingDtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_pending_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        pendingDtcReadEverSucceeded && pendingDtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_pending_none),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        else -> {
                            pendingDtcCodes.forEach { dtc ->
                                DtcCodeRow(dtc = dtc, catalogReady = dtcCatalogReady)
                            }
                        }
                    }

                    Elm327SectionHeader(
                        stringResource(R.string.elm327_dtc_permanent_title),
                        showTopDivider = false,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (permanentDtcLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(permanentDtcLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        dtcReading -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !permanentDtcReadEverSucceeded && permanentDtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_permanent_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        permanentDtcReadEverSucceeded && permanentDtcCodes.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_dtc_permanent_none),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        else -> {
                            permanentDtcCodes.forEach { dtc ->
                                DtcCodeRow(dtc = dtc, catalogReady = dtcCatalogReady)
                            }
                        }
                    }

                    Elm327SectionHeader(
                        stringResource(R.string.elm327_vin_section_title),
                        showTopDivider = false,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (vinError != null) {
                        Text(
                            text = stringResource(R.string.elm327_vin_error, elm327ErrorText(vinError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (vinLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(vinLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        vinReading -> {
                            Text(
                                text = stringResource(R.string.elm327_vin_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !vinReadEverSucceeded -> {
                            Text(
                                text = stringResource(R.string.elm327_vin_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        vin.isNullOrBlank() -> {
                            Text(
                                text = stringResource(R.string.elm327_vin_none),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        else -> {
                            Text(
                                text = vin!!,
                                style = MaterialTheme.typography.tboxTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Elm327SectionHeader(
                        stringResource(R.string.elm327_ff_section_title),
                        showTopDivider = false,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.elm327_ff_section_desc),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (freezeFrameError != null) {
                        Text(
                            text = stringResource(R.string.elm327_ff_error, elm327ErrorText(freezeFrameError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (freezeFrameLastReadAtMs > 0L) {
                        Text(
                            text = stringResource(
                                R.string.elm327_dtc_last_read,
                                timeFormat.format(Date(freezeFrameLastReadAtMs)),
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        freezeFrameReading -> {
                            Text(
                                text = stringResource(R.string.elm327_ff_reading),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        !freezeFrameReadEverSucceeded -> {
                            Text(
                                text = stringResource(R.string.elm327_ff_not_read_yet),
                                style = MaterialTheme.typography.tboxBody,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        freezeFrameDtc == null && freezeFrameValues.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.elm327_ff_empty),
                                style = MaterialTheme.typography.tboxBody,
                            )
                        }
                        else -> {
                            StatusRow(
                                stringResource(R.string.elm327_ff_dtc_label),
                                freezeFrameDtc?.code ?: "—",
                            )
                            freezeFrameDtc?.let { dtc ->
                                val desc = if (dtcCatalogReady) ObdDtcCatalog.description(dtc.code) else null
                                Text(
                                    text = desc ?: stringResource(R.string.elm327_dtc_desc_missing),
                                    style = MaterialTheme.typography.tboxCaption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            ObdPid.entries.forEach { pid ->
                                val raw = freezeFrameValues[pid.id] ?: return@forEach
                                val unit = pid.unitRes?.let { " " + stringResource(it) }.orEmpty()
                                StatusRow(
                                    stringResource(pid.labelRes),
                                    valueToString(raw, accuracy = pid.defaultAccuracy) + unit,
                                )
                            }
                        }
                    }

                }
                Elm327Section.Pid -> {
                    Elm327SectionBanner(enabled = enabled, connected = connected)
                    Elm327SectionHeader(
                        stringResource(R.string.elm327_discovery_section_title),
                        showTopDivider = false,
                    )
                    Text(
                        text = stringResource(R.string.elm327_discovery_section_desc),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = rememberWrappedOnClick { ObdInterestAggregator.requestPidDiscovery() },
                            enabled = enabled && connected && !discoveryRunning && !dtcReading && !dtcClearing && !freezeFrameReading && !monitorReading && !diagPackRunning && !vinReading,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (discoveryRunning) {
                                    stringResource(R.string.elm327_discovery_running)
                                } else {
                                    stringResource(R.string.elm327_discovery_button)
                                },
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                        OutlinedButton(
                            onClick = rememberWrappedOnClick {
                                ObdRepository.setDiscoveryError(null)
                                settingsViewModel.clearElm327PidDiscoveryResult()
                            },
                            enabled = discoveryDone || supportedMode01Pids.isNotEmpty() || discoveryError != null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(R.string.elm327_discovery_reset),
                                style = MaterialTheme.typography.tboxButton,
                            )
                        }
                    }
                    if (discoveryError != null) {
                        Text(
                            text = stringResource(R.string.elm327_discovery_error, elm327ErrorText(discoveryError!!)),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (discoveryDone) {
                        Text(
                            text = stringResource(
                                R.string.elm327_discovery_last,
                                timeFormat.format(Date(discoveryAtMs)),
                                supportedMode01Pids.size,
                            ),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.elm327_discovery_not_run),
                            style = MaterialTheme.typography.tboxCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ObdPid.entries.forEach { pid ->
                        val modePid = pid.mode01Pid
                        val statusText = when {
                            modePid == null -> stringResource(R.string.elm327_discovery_status_adapter)
                            !discoveryDone -> stringResource(R.string.elm327_discovery_status_unknown)
                            modePid in supportedMode01Pids ->
                                stringResource(R.string.elm327_discovery_status_supported)
                            else -> stringResource(R.string.elm327_discovery_status_unsupported)
                        }
                        val label = stringResource(pid.labelRes)
                        val pidHex = modePid?.let { "%02X".format(it) } ?: "ATRV"
                        StatusRow("$label ($pidHex)", statusText)
                    }

                }
                Elm327Section.Terminal -> {
                    RawTerminalSection(
                        enabled = enabled,
                        connected = connected,
                        timeFormat = timeFormat,
                    )
                }
            }
        }
    }

    if (showClearDtcConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDtcConfirm = false },
            title = { AppAlertDialogTitle(stringResource(R.string.elm327_dtc_clear_confirm_title)) },
            text = { AppAlertDialogText(stringResource(R.string.elm327_dtc_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        showClearDtcConfirm = false
                        ObdInterestAggregator.requestClearDtcs()
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.elm327_dtc_clear_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = rememberWrappedOnClick { showClearDtcConfirm = false }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun RawTerminalSection(
    enabled: Boolean,
    connected: Boolean,
    timeFormat: SimpleDateFormat,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rawLog by ObdRepository.rawLog.collectAsStateWithLifecycle()
    val rawBusy by ObdRepository.rawBusy.collectAsStateWithLifecycle()
    var commandInput by rememberSaveable { mutableStateOf("") }
    var setupSent by rememberSaveable { mutableStateOf(false) }
    var pendingDangerous by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(connected) {
        if (!connected) setupSent = false
    }

    fun sendCommand(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty() || rawBusy) return
        if (Elm327Protocol.isDangerousTerminalCommand(trimmed)) {
            pendingDangerous = trimmed
            return
        }
        ObdInterestAggregator.enqueueRawCommand(trimmed)
        commandInput = ""
    }

    suspend fun sendSetupSequence() {
        for (cmd in SETUP_COMMANDS) {
            ObdInterestAggregator.enqueueRawCommand(cmd)
            kotlinx.coroutines.delay(250)
        }
    }

    Elm327SectionBanner(enabled = enabled, connected = connected)
    Elm327SectionHeader(
        stringResource(R.string.elm327_terminal_section_title),
        showTopDivider = false,
    )
    Text(
        text = stringResource(R.string.elm327_terminal_section_desc),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = rememberWrappedOnClick {
                setupSent = true
                scope.launch { sendSetupSequence() }
            },
            enabled = enabled && connected && !rawBusy,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                stringResource(R.string.elm327_terminal_setup_button),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { ObdRepository.clearRawLog() },
            enabled = rawLog.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                stringResource(R.string.elm327_terminal_clear),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
    Text(
        text = stringResource(
            R.string.elm327_terminal_setup_desc,
            if (setupSent) {
                stringResource(R.string.elm327_terminal_setup_done)
            } else {
                stringResource(R.string.elm327_terminal_setup_not_done)
            },
        ),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (setupSent) {
        Text(
            text = stringResource(R.string.elm327_terminal_setup_reset_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    OutlinedButton(
        onClick = rememberWrappedOnClick {
            setupSent = false
            ObdInterestAggregator.requestAdapterReset()
        },
        enabled = enabled && connected && !rawBusy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.elm327_terminal_reset_button),
            style = MaterialTheme.typography.tboxButton,
        )
    }

    McuConfigBlock(enabled = enabled, connected = connected, rawBusy = rawBusy, timeFormat = timeFormat)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(rawLog.size) { index ->
            val line = rawLog[index]
            val isCommand = line.startsWith("> ")
            Text(
                text = line,
                style = MaterialTheme.typography.tboxCaption,
                fontFamily = FontFamily.Monospace,
                color = when {
                    isCommand -> MaterialTheme.colorScheme.primary
                    line.startsWith("!!") -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }

    LaunchedEffect(rawLog.size) {
        if (rawLog.isNotEmpty()) {
            listState.animateScrollToItem(rawLog.size - 1)
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = commandInput,
            onValueChange = { commandInput = it.uppercase(Locale.US) },
            label = { Text(stringResource(R.string.elm327_terminal_input_label)) },
            singleLine = true,
            enabled = enabled && connected && !rawBusy,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = rememberWrappedOnClick { sendCommand(commandInput) },
            enabled = enabled && connected && !rawBusy && commandInput.isNotBlank(),
        ) {
            Text(
                stringResource(R.string.elm327_terminal_send),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
    if (rawBusy) {
        Text(
            text = stringResource(R.string.elm327_terminal_busy),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Elm327SectionHeader(stringResource(R.string.elm327_terminal_quick_title))
    quickCommands().forEach { cmd ->
        OutlinedButton(
            onClick = rememberWrappedOnClick { sendCommand(cmd.command) },
            enabled = enabled && connected && !rawBusy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = cmd.command,
                    style = MaterialTheme.typography.tboxButton,
                )
                Text(
                    text = cmd.hint,
                    style = MaterialTheme.typography.tboxCaption,
                    color = LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
        }
    }
    pendingDangerous?.let { command ->
        AlertDialog(
            onDismissRequest = { pendingDangerous = null },
            title = { AppAlertDialogTitle(stringResource(R.string.elm327_terminal_danger_title)) },
            text = { AppAlertDialogText(stringResource(R.string.elm327_terminal_danger_body, command)) },
            confirmButton = {
                TextButton(
                    onClick = rememberWrappedOnClick {
                        pendingDangerous = null
                        ObdInterestAggregator.enqueueRawCommand(command)
                        commandInput = ""
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.elm327_terminal_danger_send))
                }
            },
            dismissButton = {
                TextButton(onClick = rememberWrappedOnClick { pendingDangerous = null }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private data class QuickCommand(val command: String, val hint: String)

@Composable
private fun McuConfigBlock(
    enabled: Boolean,
    connected: Boolean,
    rawBusy: Boolean,
    timeFormat: SimpleDateFormat,
) {
    val mcuConfigBytes by ObdRepository.mcuConfigBytes.collectAsStateWithLifecycle()
    val mcuConfigReading by ObdRepository.mcuConfigReading.collectAsStateWithLifecycle()
    val mcuConfigError by ObdRepository.mcuConfigError.collectAsStateWithLifecycle()
    val mcuConfigLastReadAtMs by ObdRepository.mcuConfigLastReadAtMs.collectAsStateWithLifecycle()

    Elm327SectionHeader(stringResource(R.string.elm327_mcu_config_title))
    Text(
        text = stringResource(R.string.elm327_mcu_config_desc),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = rememberWrappedOnClick { ObdInterestAggregator.requestMcuConfig() },
        enabled = enabled && connected && !rawBusy && !mcuConfigReading,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(R.string.elm327_mcu_config_read_button),
            style = MaterialTheme.typography.tboxButton,
        )
    }
    if (mcuConfigReading) {
        Text(
            text = stringResource(R.string.elm327_mcu_config_reading),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    mcuConfigError?.let { err ->
        Text(
            text = stringResource(R.string.elm327_mcu_config_error, elm327ErrorText(err)),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.error,
        )
    }
    val bytes = mcuConfigBytes
    if (bytes != null && bytes.isNotEmpty()) {
        val lastRead = mcuConfigLastReadAtMs
        if (lastRead > 0L) {
            Text(
                text = stringResource(R.string.elm327_mcu_config_read_at, timeFormat.format(java.util.Date(lastRead))),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val hexGroups = bytes.toHexStringGroups()
        val asciiLine = bytes.toAsciiLine()
        Text(
            text = stringResource(
                R.string.elm327_mcu_config_size,
                bytes.size,
            ),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurface,
        )
        hexGroups.forEach { row ->
            Text(
                text = row,
                style = MaterialTheme.typography.tboxCaption,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = asciiLine,
            style = MaterialTheme.typography.tboxCaption,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 16 bytes per row, hex pairs space-separated, offset prefix `0000:`. */
private fun ByteArray.toHexStringGroups(): List<String> =
    this.toList().chunked(16).mapIndexed { index, chunk ->
        val offset = "%04X".format(index * 16)
        val hex = chunk.joinToString(" ") { "%02X".format(it) }
        "$offset: $hex"
    }

/** Printable-ASCII view of the bytes (`.` for non-printable). */
private fun ByteArray.toAsciiLine(): String =
    this.joinToString("") { b ->
        val v = b.toInt() and 0xFF
        if (v in 0x20..0x7E) v.toChar().toString() else "·"
    }

private val SETUP_COMMANDS = listOf(
    "ATE0",
    "ATL0",
    "ATS0",
    "ATSP6",
    "ATSH 74A",
    "ATCRA 75A",
    "10 03",
)

@Composable
private fun quickCommands(): List<QuickCommand> = listOf(
    QuickCommand("ATDP", stringResource(R.string.elm327_quick_atdp)),
    QuickCommand("ATSH 74A", stringResource(R.string.elm327_quick_atsh_74a)),
    QuickCommand("ATSH 7DF", stringResource(R.string.elm327_quick_atsh_7df)),
    QuickCommand("10 03", stringResource(R.string.elm327_quick_1003)),
    QuickCommand("10 01", stringResource(R.string.elm327_quick_1001)),
    QuickCommand("22 D0 09", stringResource(R.string.elm327_quick_22d009)),
    QuickCommand("22 DE AD", stringResource(R.string.elm327_quick_22dead)),
    QuickCommand("27 03", stringResource(R.string.elm327_quick_2703)),
    QuickCommand("27 01", stringResource(R.string.elm327_quick_2701)),
)

@Composable
private fun DtcCodeRow(dtc: ObdDtc, catalogReady: Boolean) {
    val desc = if (catalogReady) ObdDtcCatalog.description(dtc.code) else null
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = dtc.code,
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = desc ?: stringResource(R.string.elm327_dtc_desc_missing),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MonitorStatusBlock(title: String, status: ObdMonitorStatus?) {
    Elm327SectionHeader(
        title,
        showTopDivider = false,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (status == null) {
        Text(
            text = stringResource(R.string.elm327_monitor_state_na),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    StatusRow(
        stringResource(R.string.elm327_monitor_mil),
        if (status.milOn) {
            stringResource(R.string.elm327_monitor_mil_on)
        } else {
            stringResource(R.string.elm327_monitor_mil_off)
        },
    )
    StatusRow(
        stringResource(R.string.elm327_monitor_dtc_count),
        status.confirmedDtcCount.toString(),
    )
    StatusRow(
        stringResource(R.string.elm327_monitor_ignition),
        if (status.sparkIgnition) {
            stringResource(R.string.elm327_monitor_ignition_spark)
        } else {
            stringResource(R.string.elm327_monitor_ignition_compression)
        },
    )
    status.monitors.forEach { item ->
        StatusRow(monitorLabel(item), monitorStateLabel(item))
    }
}

@Composable
private fun monitorLabel(item: ObdMonitorItem): String {
    val res = when (item.id) {
        ObdMonitorStatus.SPARK_MISFIRE -> R.string.elm327_monitor_misfire
        ObdMonitorStatus.SPARK_FUEL -> R.string.elm327_monitor_fuel_system
        ObdMonitorStatus.SPARK_COMPONENTS -> R.string.elm327_monitor_components
        ObdMonitorStatus.SPARK_CATALYST -> R.string.elm327_monitor_catalyst
        ObdMonitorStatus.SPARK_HEATED_CATALYST -> R.string.elm327_monitor_heated_catalyst
        ObdMonitorStatus.SPARK_EVAP -> R.string.elm327_monitor_evap
        ObdMonitorStatus.SPARK_SECONDARY_AIR -> R.string.elm327_monitor_secondary_air
        ObdMonitorStatus.SPARK_AC_REFRIGERANT -> R.string.elm327_monitor_ac_refrigerant
        ObdMonitorStatus.SPARK_O2 -> R.string.elm327_monitor_oxygen_sensor
        ObdMonitorStatus.SPARK_O2_HEATER -> R.string.elm327_monitor_oxygen_sensor_heater
        ObdMonitorStatus.SPARK_EGR -> R.string.elm327_monitor_egr
        ObdMonitorStatus.COMP_NMHC -> R.string.elm327_monitor_nmhc_catalyst
        ObdMonitorStatus.COMP_NOX -> R.string.elm327_monitor_nox_scr
        ObdMonitorStatus.COMP_BOOST -> R.string.elm327_monitor_boost_pressure
        ObdMonitorStatus.COMP_EXHAUST_SENSOR -> R.string.elm327_monitor_exhaust_gas_sensor
        ObdMonitorStatus.COMP_PM_FILTER -> R.string.elm327_monitor_pm_filter
        ObdMonitorStatus.COMP_EGR_VVT -> R.string.elm327_monitor_egr_vvt
        else -> null
    }
    return if (res != null) stringResource(res) else item.id
}

@Composable
private fun monitorStateLabel(item: ObdMonitorItem): String = when {
    !item.available -> stringResource(R.string.elm327_monitor_state_na)
    item.complete -> stringResource(R.string.elm327_monitor_state_complete)
    else -> stringResource(R.string.elm327_monitor_state_incomplete)
}

private data class BtDeviceEntry(
    val name: String,
    val address: String,
)

@Suppress("DEPRECATION")
private fun Intent.getBluetoothDeviceExtra(): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }

private fun canReadBluetoothDeviceName(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.BLUETOOTH_CONNECT,
    ) == PackageManager.PERMISSION_GRANTED
}

@SuppressLint("MissingPermission")
private fun bluetoothDeviceNameOrEmpty(device: BluetoothDevice): String =
    runCatching { device.name }.getOrNull().orEmpty()

@SuppressLint("MissingPermission")
private fun loadBondedBluetoothDevices(context: Context): List<BtDeviceEntry> {
    if (!canReadBluetoothDeviceName(context)) return emptyList()
    val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
    val bonded: Set<BluetoothDevice> = runCatching { adapter.bondedDevices }.getOrNull()
        ?: return emptyList()
    return bonded
        .map { device ->
            BtDeviceEntry(
                name = bluetoothDeviceNameOrEmpty(device),
                address = device.address.orEmpty(),
            )
        }
        .filter { it.address.isNotBlank() }
        .sortedBy { it.name.ifBlank { it.address }.lowercase(Locale.US) }
}
