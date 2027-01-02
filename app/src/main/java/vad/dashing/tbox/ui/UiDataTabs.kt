package vad.dashing.tbox.ui

import vad.dashing.tbox.backgroundServiceIntent
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxTabLabel
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.TboxTextStyles
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.AppLogFileRecorder
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.CycleDataViewModel
import vad.dashing.tbox.R
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.WidgetsRepository
import vad.dashing.tbox.seatModeToString
import vad.dashing.tbox.valueToString
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
private fun CarDataStatusRow(
    context: Context,
    dataKey: String,
    value: String,
) {
    StatusRow(
        label = WidgetsRepository.getTitleForDataKey(context, dataKey),
        value = value,
        unit = WidgetsRepository.getUnitForDataKey(context, dataKey),
    )
}

@Composable
fun CarDataTabContent(
    canViewModel: CanDataViewModel,
    cycleViewModel: CycleDataViewModel,
    appDataViewModel: AppDataViewModel,
    settingsViewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val isGetCycleSignalEnabled by settingsViewModel.isGetCycleSignalEnabled.collectAsStateWithLifecycle()

    val odometer by canViewModel.odometer.collectAsStateWithLifecycle()
    val distanceToNextMaintenance by canViewModel.distanceToNextMaintenance.collectAsStateWithLifecycle()
    val distanceToFuelEmpty by canViewModel.distanceToFuelEmpty.collectAsStateWithLifecycle()
    val breakingForce by canViewModel.breakingForce.collectAsStateWithLifecycle()
    val engineRPM by canViewModel.engineRPM.collectAsStateWithLifecycle()
    val param5 by canViewModel.param5.collectAsStateWithLifecycle()
    val param1 by canViewModel.param1.collectAsStateWithLifecycle()
    val param2 by canViewModel.param2.collectAsStateWithLifecycle()
    val param3 by canViewModel.param3.collectAsStateWithLifecycle()
    val param4 by canViewModel.param4.collectAsStateWithLifecycle()
    val voltage by canViewModel.voltage.collectAsStateWithLifecycle()
    val fuelLevelPercentage by canViewModel.fuelLevelPercentage.collectAsStateWithLifecycle()
    val fuelLevelPercentageFiltered by canViewModel.fuelLevelPercentageFiltered.collectAsStateWithLifecycle()
    val currentFuelConsumption by canViewModel.currentFuelConsumption.collectAsStateWithLifecycle()
    val carSpeed by canViewModel.carSpeed.collectAsStateWithLifecycle()
    val carSpeedAccurate by canViewModel.carSpeedAccurate.collectAsStateWithLifecycle()
    val wheelsSpeed by canViewModel.wheelsSpeed.collectAsStateWithLifecycle()
    val wheelsPressure by canViewModel.wheelsPressure.collectAsStateWithLifecycle()
    val wheelsTemperature by canViewModel.wheelsTemperature.collectAsStateWithLifecycle()
    val cruiseSetSpeed by canViewModel.cruiseSetSpeed.collectAsStateWithLifecycle()
    val steerAngle by canViewModel.steerAngle.collectAsStateWithLifecycle()
    val steerSpeed by canViewModel.steerSpeed.collectAsStateWithLifecycle()
    val engineTemperature by canViewModel.engineTemperature.collectAsStateWithLifecycle()
    val gearBoxMode by canViewModel.gearBoxMode.collectAsStateWithLifecycle()
    val gearBoxCurrentGear by canViewModel.gearBoxCurrentGear.collectAsStateWithLifecycle()
    val gearBoxPreparedGear by canViewModel.gearBoxPreparedGear.collectAsStateWithLifecycle()
    val gearBoxChangeGear by canViewModel.gearBoxChangeGear.collectAsStateWithLifecycle()
    val gearBoxOilTemperature by canViewModel.gearBoxOilTemperature.collectAsStateWithLifecycle()
    val gearBoxDriveMode by canViewModel.gearBoxDriveMode.collectAsStateWithLifecycle()
    val gearBoxWork by canViewModel.gearBoxWork.collectAsStateWithLifecycle()
    val frontRightSeatMode by canViewModel.frontRightSeatMode.collectAsStateWithLifecycle()
    val frontLeftSeatMode by canViewModel.frontLeftSeatMode.collectAsStateWithLifecycle()
    val outsideTemperature by canViewModel.outsideTemperature.collectAsStateWithLifecycle()
    val insideTemperature by canViewModel.insideTemperature.collectAsStateWithLifecycle()
    val outsideAirQuality by canViewModel.outsideAirQuality.collectAsStateWithLifecycle()
    val insideAirQuality by canViewModel.insideAirQuality.collectAsStateWithLifecycle()
    val isWindowsBlocked by canViewModel.isWindowsBlocked.collectAsStateWithLifecycle()
    val activeTrip by appDataViewModel.activeTrip.collectAsStateWithLifecycle()
    val motorHoursTripHours = activeTrip?.takeIf { it.isCurrentActive }?.engineRunningTimeHours() ?: 0f

    val voltageC by cycleViewModel.voltage.collectAsStateWithLifecycle()
    val carSpeedC by cycleViewModel.carSpeed.collectAsStateWithLifecycle()
    val lateralAccelerationC by cycleViewModel.lateralAcceleration.collectAsStateWithLifecycle()
    val longitudinalAccelerationC by cycleViewModel.longitudinalAcceleration.collectAsStateWithLifecycle()
    val pressure1C by cycleViewModel.pressure1.collectAsStateWithLifecycle()
    val pressure2C by cycleViewModel.pressure2.collectAsStateWithLifecycle()
    val pressure3C by cycleViewModel.pressure3.collectAsStateWithLifecycle()
    val pressure4C by cycleViewModel.pressure4.collectAsStateWithLifecycle()
    val temperature1C by cycleViewModel.temperature1.collectAsStateWithLifecycle()
    val temperature2C by cycleViewModel.temperature2.collectAsStateWithLifecycle()
    val temperature3C by cycleViewModel.temperature3.collectAsStateWithLifecycle()
    val temperature4C by cycleViewModel.temperature4.collectAsStateWithLifecycle()
    val engineRPMC by cycleViewModel.engineRPM.collectAsStateWithLifecycle()

    val motorHours by appDataViewModel.motorHours.collectAsStateWithLifecycle()
    val fuelTankLiters by settingsViewModel.fuelTankLiters.collectAsStateWithLifecycle()
    val fuelLevelCalibratedLiters by canViewModel.fuelLevelCalibratedLiters.collectAsStateWithLifecycle()
    val fuelLevelCalibratedLitersActual by canViewModel.fuelLevelCalibratedLitersActual.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        val switchingLabel = stringResource(R.string.value_switching)
        val noLabel = stringResource(R.string.value_no)
        val blockedLabel = stringResource(R.string.value_blocked)
        val unblockedLabel = stringResource(R.string.value_unblocked)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item { CarDataStatusRow(context, "voltage", valueToString(voltage, 1)) }
            item { CarDataStatusRow(context, "steerAngle", valueToString(steerAngle, 1)) }
            item { CarDataStatusRow(context, "steerSpeed", valueToString(steerSpeed)) }
            item { CarDataStatusRow(context, "engineRPM", valueToString(engineRPM, 1)) }

            item { CarDataStatusRow(context, "param1", valueToString(param1, 1)) }
            item { CarDataStatusRow(context, "param2", valueToString(param2, 1)) }
            item { CarDataStatusRow(context, "param3", valueToString(param3, 1)) }
            item { CarDataStatusRow(context, "param4", valueToString(param4, 1)) }
            item { CarDataStatusRow(context, "param5", valueToString(param5, 1)) }

            item { CarDataStatusRow(context, "carSpeed", valueToString(carSpeed, 1)) }
            item { CarDataStatusRow(context, "carSpeedAccurate", valueToString(carSpeedAccurate, 1)) }

            item { CarDataStatusRow(context, "wheel1Speed", valueToString(wheelsSpeed.wheel1, 1)) }
            item { CarDataStatusRow(context, "wheel2Speed", valueToString(wheelsSpeed.wheel2, 1)) }
            item { CarDataStatusRow(context, "wheel3Speed", valueToString(wheelsSpeed.wheel3, 1)) }
            item { CarDataStatusRow(context, "wheel4Speed", valueToString(wheelsSpeed.wheel4, 1)) }
            item { CarDataStatusRow(context, "wheel1Pressure", valueToString(wheelsPressure.wheel1, 2)) }
            item { CarDataStatusRow(context, "wheel2Pressure", valueToString(wheelsPressure.wheel2, 2)) }
            item { CarDataStatusRow(context, "wheel3Pressure", valueToString(wheelsPressure.wheel3, 2)) }
            item { CarDataStatusRow(context, "wheel4Pressure", valueToString(wheelsPressure.wheel4, 2)) }
            item { CarDataStatusRow(context, "wheel1Temperature", valueToString(wheelsTemperature.wheel1, 0)) }
            item { CarDataStatusRow(context, "wheel2Temperature", valueToString(wheelsTemperature.wheel2, 0)) }
            item { CarDataStatusRow(context, "wheel3Temperature", valueToString(wheelsTemperature.wheel3, 0)) }
            item { CarDataStatusRow(context, "wheel4Temperature", valueToString(wheelsTemperature.wheel4, 0)) }

            item { CarDataStatusRow(context, "cruiseSetSpeed", valueToString(cruiseSetSpeed)) }

            item { CarDataStatusRow(context, "odometer", valueToString(odometer)) }
            item { CarDataStatusRow(context, "distanceToNextMaintenance", valueToString(distanceToNextMaintenance)) }

            item { CarDataStatusRow(context, "distanceToFuelEmpty", valueToString(distanceToFuelEmpty)) }
            item { CarDataStatusRow(context, "fuelLevelPercentage", valueToString(fuelLevelPercentage)) }
            item { CarDataStatusRow(context, "fuelLevelPercentageFiltered", valueToString(fuelLevelPercentageFiltered)) }
            item {
                CarDataStatusRow(
                    context,
                    "fuelLevelLiters",
                    valueToString(fuelLevelCalibratedLiters, 2)
                )
            }
            item {
                CarDataStatusRow(
                    context,
                    "fuelLevelLitersActual",
                    valueToString(fuelLevelCalibratedLitersActual, 2)
                )
            }
            item { CarDataStatusRow(context, "currentFuelConsumption", valueToString(currentFuelConsumption, 1)) }

            item { CarDataStatusRow(context, "breakingForce", valueToString(breakingForce)) }

            item { CarDataStatusRow(context, "engineTemperature", valueToString(engineTemperature, 1)) }

            item { CarDataStatusRow(context, "gearBoxOilTemperature", valueToString(gearBoxOilTemperature)) }
            item { CarDataStatusRow(context, "gearBoxMode", gearBoxMode) }
            item { CarDataStatusRow(context, "gearBoxDriveMode", gearBoxDriveMode) }
            item { CarDataStatusRow(context, "gearBoxWork", gearBoxWork) }
            item { CarDataStatusRow(context, "gearBoxCurrentGear", valueToString(gearBoxCurrentGear)) }
            item { CarDataStatusRow(context, "gearBoxPreparedGear", valueToString(gearBoxPreparedGear)) }
            item {
                CarDataStatusRow(
                    context,
                    "gearBoxChangeGear",
                    valueToString(gearBoxChangeGear, booleanTrue = switchingLabel, booleanFalse = noLabel)
                )
            }

            item { CarDataStatusRow(context, "frontLeftSeatMode", seatModeToString(context, frontLeftSeatMode)) }
            item { CarDataStatusRow(context, "frontRightSeatMode", seatModeToString(context, frontRightSeatMode)) }

            item { CarDataStatusRow(context, "outsideTemperature", valueToString(outsideTemperature, 1)) }
            item { CarDataStatusRow(context, "insideTemperature", valueToString(insideTemperature, 1)) }
            item { CarDataStatusRow(context, "outsideAirQuality", valueToString(outsideAirQuality)) }
            item { CarDataStatusRow(context, "insideAirQuality", valueToString(insideAirQuality)) }

            item {
                CarDataStatusRow(
                    context,
                    "isWindowsBlocked",
                    valueToString(isWindowsBlocked, booleanTrue = blockedLabel, booleanFalse = unblockedLabel)
                )
            }

            item { CarDataStatusRow(context, "motorHours", valueToString(motorHours, 1)) }
            item { CarDataStatusRow(context, "motorHoursTrip", valueToString(motorHoursTripHours, 1)) }

            if (isGetCycleSignalEnabled) {
                item { StatusRow(stringResource(R.string.cycle_voltage), valueToString(voltageC, 1)) }
                item { StatusRow(stringResource(R.string.cycle_speed), valueToString(carSpeedC, 1)) }
                item { StatusRow(stringResource(R.string.cycle_engine_rpm), valueToString(engineRPMC, 1)) }
                //item { StatusRow("Cycle угловая скорость рысканья, °/с", valueToString(yawRateC, 2)) }
                item {
                    StatusRow(
                        stringResource(R.string.cycle_lateral_acceleration),
                        valueToString(lateralAccelerationC, 2)
                    )
                }
                item {
                    StatusRow(
                        stringResource(R.string.cycle_longitudinal_acceleration),
                        valueToString(longitudinalAccelerationC, 2)
                    )
                }
                item { StatusRow(stringResource(R.string.cycle_pressure_fl), valueToString(pressure1C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_pressure_fr), valueToString(pressure2C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_pressure_rl), valueToString(pressure3C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_pressure_rr), valueToString(pressure4C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_temperature_fl), valueToString(temperature1C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_temperature_fr), valueToString(temperature2C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_temperature_rr), valueToString(temperature3C, 1)) }
                item { StatusRow(stringResource(R.string.cycle_temperature_rl), valueToString(temperature4C, 1)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsTabContent(
    viewModel: TboxViewModel,
    settingsViewModel: SettingsViewModel,
    onSaveToFile: (String, List<String>) -> Unit
) {
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val logLevel by settingsViewModel.logLevel.collectAsStateWithLifecycle()
    val searchText by LogsSessionState.messageFilter.collectAsStateWithLifecycle()
    val continuousLog by AppLogFileRecorder.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val logLevels = listOf("DEBUG", "INFO", "WARN", "ERROR")

    var showSaveDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchText,
                textStyle = MaterialTheme.typography.tboxBody,
                onValueChange = { newText ->
                    LogsSessionState.setMessageFilter(newText)
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                label = {
                    Text(
                        text = stringResource(R.string.logs_filter_label),
                        style = MaterialTheme.typography.tboxBody
                    )
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.logs_filter_placeholder),
                        style = MaterialTheme.typography.tboxCaption
                    )
                },
                singleLine = true,
                trailingIcon = {
                    if (searchText.isNotEmpty()) {
                        IconButton(
                            onClick = rememberWrappedOnClick { LogsSessionState.setMessageFilter("") }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.action_clear)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions.Default.copy(
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                    }
                )
            )

            GenericDropdownSelector(
                selectedValue = logLevel,
                options = logLevels,
                onValueChange = { settingsViewModel.saveLogLevel(it) },
                width = 200.dp,
                valueStyle = MaterialTheme.typography.tboxBody,
                itemStyle = MaterialTheme.typography.tboxBody,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = rememberWrappedOnClick { showSaveDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.button_save_to_file),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }

            if (showSaveDialog) {
                AlertDialog(
                    onDismissRequest = { showSaveDialog = false },
                    title = { AppAlertDialogTitle(stringResource(R.string.dialog_file_saving_title)) },
                    text = {
                        AppAlertDialogText(stringResource(R.string.dialog_save_logs_downloads))
                    },
                    confirmButton = {
                        Button(
                            onClick = rememberWrappedOnClick {
                                val csvLogEntries = mutableListOf<String>()
                                logs.forEach { logEntry ->
                                    csvLogEntries.add(logEntry)
                                }
                                onSaveToFile("log", csvLogEntries)
                                showSaveDialog = false
                            }
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.action_save))
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = rememberWrappedOnClick { showSaveDialog = false }
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }

        var markText by remember { mutableStateOf("") }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = markText,
                onValueChange = { markText = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text(stringResource(R.string.logs_mark_label), style = MaterialTheme.typography.tboxBody) },
                textStyle = MaterialTheme.typography.tboxBody,
            )
            Button(
                onClick = rememberWrappedOnClick {
                    TboxRepository.addJournalMark(markText)
                    markText = ""
                },
            ) {
                Text(stringResource(R.string.logs_mark_button), style = MaterialTheme.typography.tboxButton)
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.logs_continuous_record_title))
        Text(
            text = stringResource(R.string.logs_continuous_record_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            text = if (continuousLog.recording) {
                stringResource(R.string.logs_continuous_record_recording, continuousLog.lines)
            } else {
                stringResource(R.string.logs_continuous_record_idle)
            },
            style = MaterialTheme.typography.tboxBody,
            color = if (continuousLog.recording) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = rememberWrappedOnClick {
                    context.startService(
                        backgroundServiceIntent(context).apply {
                            action = BackgroundServiceContract.ACTION_APP_LOG_START
                        },
                    )
                },
                enabled = !continuousLog.recording,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.logs_continuous_record_start),
                    style = MaterialTheme.typography.tboxButton,
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    context.startService(
                        backgroundServiceIntent(context).apply {
                            action = BackgroundServiceContract.ACTION_APP_LOG_STOP
                        },
                    )
                },
                enabled = continuousLog.recording,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.logs_continuous_record_stop),
                    style = MaterialTheme.typography.tboxButton,
                    textAlign = TextAlign.Center,
                )
            }
        }

        LogsCard(
            logs = logs,
            logLevel = logLevel,
            searchText = searchText
        )
    }
}

@Composable
fun CanTabContent(
    viewModel: TboxViewModel,
    canViewModel: CanDataViewModel,
    onSaveToFile: (String, List<String>) -> Unit
) {
    val canFramesStructured by canViewModel.canFramesStructured.collectAsStateWithLifecycle()
    val canFrameTime by viewModel.canFrameTime.collectAsStateWithLifecycle()

    var showSaveDialog by remember { mutableStateOf(false) }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateTimeFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    val noDataLabel = stringResource(R.string.value_no_data)
    val formattedTime = remember(canFrameTime, noDataLabel) {
        canFrameTime?.let { timeFormat.format(it) } ?: noDataLabel
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        val sortedCanEntries = remember(canFramesStructured) {
            canFramesStructured.entries.sortedBy { it.key }
        }

        Text(
            text = stringResource(R.string.can_id_last_data, sortedCanEntries.size, formattedTime),
            modifier = Modifier.padding(6.dp),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = rememberWrappedOnClick { showSaveDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.button_save_can_to_file),
                    style = MaterialTheme.typography.tboxButton,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }

            if (showSaveDialog) {
                AlertDialog(
                    onDismissRequest = { showSaveDialog = false },
                    title = { AppAlertDialogTitle(stringResource(R.string.dialog_file_saving_title)) },
                    text = {
                        AppAlertDialogText(stringResource(R.string.dialog_save_can_downloads, sortedCanEntries.size))
                    },
                    confirmButton = {
                        Button(
                            onClick = rememberWrappedOnClick {
                                val csvCanEntries = mutableListOf<String>()
                                sortedCanEntries.forEach { (canId, frames) ->
                                    frames.forEach { frame ->
                                        val timestamp = dateTimeFormat.format(frame.date)
                                        val rawValueHex = frame.rawValue.joinToString(" ") {
                                            "%02X".format(it)
                                        }
                                        val rawValueDec = frame.rawValue.joinToString(";") {
                                            (it.toInt() and 0xFF).toString()
                                        }
                                        csvCanEntries.add("$timestamp;$canId;$rawValueHex; ;$rawValueDec")
                                    }
                                }
                                onSaveToFile("can", csvCanEntries)
                                showSaveDialog = false
                            }
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.action_save))
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = rememberWrappedOnClick { showSaveDialog = false }
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            elevation = CardDefaults.cardElevation(4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(
                        items = sortedCanEntries,
                        key = { it.key }
                    ) { (canId, frames) ->
                        val lastFrame = frames.lastOrNull()
                        CanIdEntry(
                            canId = canId,
                            lastFrame = lastFrame
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ATcmdTabContent(
    viewModel: TboxViewModel,
    onServiceCommand: (String, String, String) -> Unit
) {
    val atLogs by viewModel.atLogs.collectAsStateWithLifecycle()

    var atCmdText by remember { mutableStateOf("") }

    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = atCmdText,
                textStyle = MaterialTheme.typography.tboxBody,
                onValueChange = { newText ->
                    atCmdText = newText
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                label = {
                    Text(
                        text = stringResource(R.string.at_command_label),
                        style = MaterialTheme.typography.tboxBody
                    )
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.at_command_placeholder),
                        style = MaterialTheme.typography.tboxCaption
                    )
                },
                singleLine = true,
                trailingIcon = {
                    if (atCmdText.isNotEmpty()) {
                        IconButton(
                            onClick = rememberWrappedOnClick { atCmdText = "" }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.action_clear)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions.Default.copy(
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (atCmdText.isNotEmpty()) {
                            onServiceCommand(
                                BackgroundServiceContract.ACTION_SEND_AT,
                                BackgroundServiceContract.EXTRA_AT_CMD,
                                atCmdText
                            )
                            //atCmdText = ""
                        }
                        focusManager.clearFocus()
                    }
                )
            )
            Box(modifier = Modifier.wrapContentSize()) {
                Button(
                    onClick = rememberWrappedOnClick {
                        if (atCmdText != "") {
                            onServiceCommand(
                                BackgroundServiceContract.ACTION_SEND_AT,
                                BackgroundServiceContract.EXTRA_AT_CMD,
                                atCmdText
                            )
                            //atCmdText = ""
                        }
                    },
                    modifier = Modifier.width(200.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_send),
                        style = MaterialTheme.typography.tboxButton,
                        maxLines = 2,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Box(modifier = Modifier.wrapContentSize()) {
                Button(
                    onClick = rememberWrappedOnClick {
                        onServiceCommand(
                            BackgroundServiceContract.ACTION_READ_ALL_SMS,
                            "",
                            ""
                        )
                    },
                    modifier = Modifier.width(200.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_get_all_sms),
                        style = MaterialTheme.typography.tboxButton,
                        maxLines = 2,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        ATLogsCard(
            logs = atLogs
        )
    }
}
