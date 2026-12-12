package vad.dashing.tbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.location.CompanionCompassCalibrationStore
import vad.dashing.tbox.location.CompanionCompassHeading
import vad.dashing.tbox.location.CompanionCompassMath
import vad.dashing.tbox.location.DriveCalibrationMath
import vad.dashing.tbox.location.DriveCalibrationRepository
import vad.dashing.tbox.location.DriveCalibrationSession
import vad.dashing.tbox.location.DriveCalibrationStore
import vad.dashing.tbox.location.GeoCalibrationState
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton

/**
 * Compact Geolocation-tab entry: two buttons open hub dialogs with start/process
 * UI and all saved calibration values (keeps the tab uncluttered).
 */
@Composable
fun LocationCalibrationEntryButtons(
    settingsViewModel: SettingsViewModel,
) {
    var showGyroHub by remember { mutableStateOf(false) }
    var showSteerHub by remember { mutableStateOf(false) }
    var showWheelsHub by remember { mutableStateOf(false) }
    var showPhoneHub by remember { mutableStateOf(false) }
    var showCompanionCompassHub by remember { mutableStateOf(false) }
    val mockPowerState by settingsViewModel.mockPowerState.collectAsStateWithLifecycle()
    val mockCanSpeedMode by settingsViewModel.mockCanSpeedMode.collectAsStateWithLifecycle()
    val constantAutoCalibEnabled by settingsViewModel.constantAutoCalibEnabled.collectAsStateWithLifecycle()
    val geoCalibNeeds by GeoCalibrationState.needsCalibration.collectAsStateWithLifecycle()
    val geoCalibLastAtMs by GeoCalibrationState.lastCalibratedAtEpochMs.collectAsStateWithLifecycle()
    val effectiveMockCanSpeedMode = mockPowerState.effectiveCanSpeedMode(mockCanSpeedMode)
    val hasEverDriveCalibrated =
        geoCalibLastAtMs > 0L ||
            DriveCalibrationStore.offsets.calibratedAtEpochMs > 0L
    val showGeoCalibBanner = effectiveMockCanSpeedMode.isConstantCalc && (
        (constantAutoCalibEnabled && geoCalibNeeds) ||
            !hasEverDriveCalibrated
        )

    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
        SettingsTitle(stringResource(R.string.location_calib_entry_title))
        Text(
            text = stringResource(R.string.location_calib_entry_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (showGeoCalibBanner) {
            Text(
                text = if (constantAutoCalibEnabled && geoCalibNeeds) {
                    stringResource(R.string.settings_mock_geo_calib_needs)
                } else {
                    stringResource(R.string.settings_mock_geo_calib_never)
                },
                style = MaterialTheme.typography.tboxBody,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { showGyroHub = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_gyro_calib_section_title),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { showSteerHub = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_steer_calib_title),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { showWheelsHub = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_wheels_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { showPhoneHub = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_phone_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick { showCompanionCompassHub = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_companion_compass_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }

    if (showGyroHub) {
        GyroCalibrationHubDialog(
            settingsViewModel = settingsViewModel,
            onDismiss = { showGyroHub = false },
        )
    }
    if (showSteerHub) {
        SteerCalibrationHubDialog(
            settingsViewModel = settingsViewModel,
            onDismiss = { showSteerHub = false },
        )
    }
    if (showWheelsHub) {
        WheelsCalibrationHubDialog(
            settingsViewModel = settingsViewModel,
            onDismiss = { showWheelsHub = false },
        )
    }
    if (showPhoneHub) {
        PhoneCalibrationHubDialog(
            settingsViewModel = settingsViewModel,
            onDismiss = { showPhoneHub = false },
        )
    }
    if (showCompanionCompassHub) {
        CompanionCompassCalibrationHubDialog(
            settingsViewModel = settingsViewModel,
            onDismiss = { showCompanionCompassHub = false },
        )
    }
}

@Composable
private fun WheelsCalibrationHubDialog(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val wheelCalib by vad.dashing.tbox.location.WheelHeadingCalibrationStore.calibration
        .collectAsStateWithLifecycle()
    CalibrationHubDialog(
        title = stringResource(R.string.location_calib_wheels_btn),
        onDismiss = onDismiss,
    ) {
        Text(
            text = stringResource(
                R.string.location_calib_wheels_track_label,
                String.format(java.util.Locale.US, "%.3f", wheelCalib.trackWidthM),
                wheelCalib.arcCount,
            ),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick { settingsViewModel.resetWheelHeadingCalibration() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_wheels_reset_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
}

@Composable
private fun PhoneCalibrationHubDialog(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val phoneGyroCalib by vad.dashing.tbox.location.PhoneGyroCalibrationStore.calibration
        .collectAsStateWithLifecycle()
    val phoneCompassCalib by vad.dashing.tbox.location.PhoneCompassCalibrationStore.calibration
        .collectAsStateWithLifecycle()
    val phoneUi by vad.dashing.tbox.location.PhoneTelemetryRepository.uiState
        .collectAsStateWithLifecycle()
    CalibrationHubDialog(
        title = stringResource(R.string.location_calib_phone_btn),
        onDismiss = onDismiss,
    ) {
        Text(
            text = stringResource(
                R.string.location_calib_phone_gyro_label,
                String.format(java.util.Locale.US, "%.2f", phoneGyroCalib.biasDegPerSec),
                String.format(java.util.Locale.US, "%.2f", phoneGyroCalib.scaleLeft),
                String.format(java.util.Locale.US, "%.2f", phoneGyroCalib.scaleRight),
            ),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick { settingsViewModel.resetPhoneGyroCalibration() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_phone_gyro_reset_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        val mountStr = phoneUi.mountYawOffsetDeg?.let {
            String.format(java.util.Locale.US, "%.1f°", it) +
                if (phoneUi.mountOffsetConfirmed) " (OK)" else " (~)"
        } ?: stringResource(R.string.location_calib_not_set)
        val sectorsStr = phoneCompassCalib.sectorOffsetsDeg.joinToString("/") {
            String.format(java.util.Locale.US, "%.1f", it)
        }
        Text(
            text = stringResource(
                R.string.location_calib_phone_compass_label,
                mountStr,
                sectorsStr,
            ),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick { settingsViewModel.resetPhoneCompassCalibration() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_phone_compass_reset_btn),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
}

@Composable
private fun CompanionCompassCalibrationHubDialog(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val calib by CompanionCompassCalibrationStore.calibration.collectAsStateWithLifecycle()
    val lastMag by EspCompanionRepository.lastMag.collectAsStateWithLifecycle()
    var collecting by remember { mutableStateOf(false) }
    var samples by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }
    var noseDeg by remember { mutableIntStateOf(0) }
    val live = TboxRepository.locValues.collectAsStateWithLifecycle().value

    LaunchedEffect(collecting) {
        if (!collecting) return@LaunchedEffect
        samples = emptyList()
        while (collecting) {
            val sample = EspCompanionRepository.lastMag.value
            val at = EspCompanionRepository.lastMagAtMs.value
            if (sample.ok && at > 0L) {
                samples = samples + (sample.hx to sample.hy)
            }
            delay(100)
        }
    }

    CalibrationHubDialog(
        title = stringResource(R.string.location_calib_companion_compass_btn),
        onDismiss = onDismiss,
    ) {
        Text(
            text = stringResource(R.string.location_calib_companion_compass_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val hardIronLabel = if (calib.hardIronReady) {
            String.format(
                java.util.Locale.US,
                "%.1f / %.1f µT",
                calib.hardIronCxUt,
                calib.hardIronCyUt,
            )
        } else {
            stringResource(R.string.location_calib_not_set)
        }
        Text(
            text = stringResource(R.string.location_calib_companion_hard_iron, hardIronLabel),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick {
                if (collecting) {
                    CompanionCompassMath.fitHardIron(samples)?.let { fit ->
                        settingsViewModel.saveCompanionCompassCalibration(
                            calib.copy(
                                hardIronCxUt = fit.cxUt,
                                hardIronCyUt = fit.cyUt,
                                fieldRefUt = fit.fieldRefUt,
                                hardIronReady = true,
                                calibratedAtEpochMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    collecting = false
                } else {
                    collecting = true
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = if (collecting) {
                    stringResource(R.string.location_calib_companion_collecting) + " (${samples.size})"
                } else {
                    stringResource(R.string.location_calib_companion_collect)
                },
                style = MaterialTheme.typography.tboxButton,
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        OutlinedButton(
            onClick = rememberWrappedOnClick {
                if (!calib.hardIronReady || !lastMag.ok) return@rememberWrappedOnClick
                val course = live.trueDirection
                if (!live.locateStatus || course == 0f || !course.isFinite()) return@rememberWrappedOnClick
                val mag = CompanionCompassMath.magneticHeadingDeg(
                    lastMag.hx,
                    lastMag.hy,
                    calib.copy(yawOffsetDeg = 0f, yawOffsetReady = false),
                )
                val offset = DriveCalibrationMath.wrapDeltaDeg(mag, course)
                settingsViewModel.saveCompanionCompassCalibration(
                    calib.copy(
                        yawOffsetDeg = offset,
                        yawOffsetReady = true,
                        calibratedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                CompanionCompassHeading.resetFilter()
            },
            enabled = calib.hardIronReady && lastMag.ok && live.locateStatus,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_companion_yaw_gps),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        Text(
            text = stringResource(R.string.location_calib_companion_yaw_manual, noseDeg),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        Slider(
            value = noseDeg.toFloat(),
            onValueChange = { noseDeg = it.toInt() },
            valueRange = 0f..359f,
            steps = 358,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = rememberWrappedOnClick {
                if (!calib.hardIronReady || !lastMag.ok) return@rememberWrappedOnClick
                val mag = CompanionCompassMath.magneticHeadingDeg(
                    lastMag.hx,
                    lastMag.hy,
                    calib.copy(yawOffsetDeg = 0f, yawOffsetReady = false),
                )
                val offset = DriveCalibrationMath.wrapDeltaDeg(mag, noseDeg.toFloat())
                settingsViewModel.saveCompanionCompassCalibration(
                    calib.copy(
                        yawOffsetDeg = offset,
                        yawOffsetReady = true,
                        calibratedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                CompanionCompassHeading.resetFilter()
            },
            enabled = calib.hardIronReady && lastMag.ok,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_companion_yaw_manual, noseDeg),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        val headingStr = CompanionCompassHeading.calibratedHeadingDeg()?.let {
            String.format(java.util.Locale.US, "%.1f°", it)
        } ?: "—"
        val yawStr = if (calib.yawOffsetReady) {
            String.format(java.util.Locale.US, "%.1f°", calib.yawOffsetDeg)
        } else {
            stringResource(R.string.location_calib_not_set)
        }
        Text(
            text = stringResource(R.string.location_calib_companion_status, headingStr, yawStr),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (!lastMag.ok) {
            Text(
                text = stringResource(R.string.location_calib_companion_need_mag),
                style = MaterialTheme.typography.tboxBody,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick {
                collecting = false
                settingsViewModel.resetCompanionCompassCalibration()
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.location_calib_companion_reset),
                style = MaterialTheme.typography.tboxButton,
            )
        }
    }
}

@Composable
private fun GyroCalibrationHubDialog(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    DisposableEffect(Unit) {
        onDispose {
            val phase = DriveCalibrationRepository.uiState.value.phase
            if (phase != DriveCalibrationSession.Phase.IDLE) {
                DriveCalibrationRepository.cancelSession()
            }
        }
    }

    CalibrationHubDialog(
        title = stringResource(R.string.location_gyro_calib_section_title),
        onDismiss = onDismiss,
    ) {
        Text(
            text = stringResource(R.string.location_gyro_calib_section_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        GyroCalibrationButtons(settingsViewModel = settingsViewModel)
        DriveCalibrationSection(settingsViewModel = settingsViewModel)
    }
}

@Composable
private fun SteerCalibrationHubDialog(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    CalibrationHubDialog(
        title = stringResource(R.string.location_steer_calib_title),
        onDismiss = onDismiss,
    ) {
        SteerCalibrationSection(settingsViewModel = settingsViewModel)
    }
}

@Composable
private fun CalibrationHubDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.tboxDialogSurface(),
        title = { AppAlertDialogTitle(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = tboxDialogScrollBodyMaxHeight())
                    .verticalScroll(rememberScrollState()),
            ) {
                content()
            }
        },
        confirmButton = {
            TextButton(onClick = rememberWrappedOnClick(onDismiss)) {
                AppAlertDialogButtonLabel(stringResource(R.string.action_close))
            }
        },
    )
}
