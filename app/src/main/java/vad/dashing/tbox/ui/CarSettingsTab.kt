package vad.dashing.tbox.ui

import vad.dashing.tbox.LeftMenuTabField
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.HeadUnitBrightnessRepository
import vad.dashing.tbox.HeadUnitDayNightRepository
import vad.dashing.tbox.HeadlightMode
import vad.dashing.tbox.PlatformAudioDomain
import vad.dashing.tbox.PlatformAudioRepository
import vad.dashing.tbox.R
import vad.dashing.tbox.SPEED_LIMITER_UI_HIDDEN
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.VehicleFeatureSettings
import vad.dashing.tbox.uiCapabilities
import vad.dashing.tbox.mbcan.HvacClimateCanRepository
import vad.dashing.tbox.mbcan.HvacCustomMode
import vad.dashing.tbox.mbcan.CarSettingsHudDomain
import vad.dashing.tbox.mbcan.CarSettingsAdasDomain
import vad.dashing.tbox.mbcan.CarSettingsAudioDomain
import vad.dashing.tbox.mbcan.CarSettingsLocksLightsDomain
import vad.dashing.tbox.mbcan.AccTimeGap
import vad.dashing.tbox.mbcan.FcwSensitivity
import vad.dashing.tbox.mbcan.LdwSensitivity
import vad.dashing.tbox.mbcan.BodyComfortDomain
import vad.dashing.tbox.mbcan.BodyComfortWrite
import vad.dashing.tbox.mbcan.MbCanAvailability
import vad.dashing.tbox.mbcan.MbCanBinaryState
import vad.dashing.tbox.mbcan.MbCanCommand
import vad.dashing.tbox.mbcan.MbCanKnownAudioPropertyId
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId
import vad.dashing.tbox.mbcan.MbCanOemVehiclePropertyId
import vad.dashing.tbox.mbcan.AmbientLightDomain
import vad.dashing.tbox.mbcan.MbCanSignal
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxTitle

/** [UniversalCanRepository.setSourceSignals] / [UniversalCanRepository.enqueueClearSource] key for this tab. */
const val CAR_SETTINGS_MB_CAN_SOURCE_ID = "car-settings-tab"

private enum class CarSettingsSection {
    Audio,
    Chassis,
    DriverAssist,
    SpeedLimiter,
    Locks,
    Lights,
    AmbientLight,
    WipersMirrors,
    Windows,
    ClimateExtra,
    Hud,
}

private data class CarSettingsModeOption(
    val rawValue: Int,
    val label: String
) {
    override fun toString(): String = label
}

private val vehicleDriveModeOptions = listOf(
    CarSettingsModeOption(2, "ECO"),
    CarSettingsModeOption(0, "NOR"),
    CarSettingsModeOption(1, "SPT"),
    CarSettingsModeOption(3, "SNOW"),
    CarSettingsModeOption(4, "MUD"),
    CarSettingsModeOption(5, "SAND"),
)

private val gearboxModeOptions = listOf(
    CarSettingsModeOption(0, "SPT"),
    CarSettingsModeOption(1, "ECO"),
    CarSettingsModeOption(2, "NOR"),
)

private val lasModeOptions = listOf(
    CarSettingsModeOption(MbCanKnownVehiclePropertyId.LAS_MODE_LDW, "LDW"),
    CarSettingsModeOption(MbCanKnownVehiclePropertyId.LAS_MODE_LKA, "LKA"),
    CarSettingsModeOption(MbCanKnownVehiclePropertyId.LAS_MODE_OFF, "OFF"),
)

private val headlightModeOptions = HeadlightMode.settingsOrder.map {
    CarSettingsModeOption(it.rawValue, it.widgetLabel)
}

private val fourLevelOptions = (1..4).map { CarSettingsModeOption(it, it.toString()) }
private val hudLevelOptions = (1..10).map { CarSettingsModeOption(it, it.toString()) }

private val overspeedAlarmOptions = CarSettingsHudDomain.OVERSPEED_RAW_RANGE.mapNotNull { raw ->
    CarSettingsHudDomain.decodeOverspeedKmh(raw)?.let { CarSettingsModeOption(it, "$it") }
}

@Composable
private fun speedVolumeModeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(1, stringResource(R.string.car_settings_option_off)),
    CarSettingsModeOption(2, stringResource(R.string.car_settings_option_low)),
    CarSettingsModeOption(3, stringResource(R.string.car_settings_option_medium)),
    CarSettingsModeOption(4, stringResource(R.string.car_settings_option_high)),
)

@Composable
private fun eqModeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_POP, stringResource(R.string.car_settings_eq_pop)),
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_ROCK, stringResource(R.string.car_settings_eq_rock)),
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_JAZZ, stringResource(R.string.car_settings_eq_jazz)),
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_CLASSIC, stringResource(R.string.car_settings_eq_classic)),
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_VOICE, stringResource(R.string.car_settings_eq_voice)),
    CarSettingsModeOption(CarSettingsAudioDomain.EQ_MODE_CUSTOM, stringResource(R.string.car_settings_eq_custom)),
)

@Composable
private fun epsModeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(2, "ECO"),
    CarSettingsModeOption(1, "NOR"),
    CarSettingsModeOption(3, "SPT"),
)

@Composable
private fun hvacCustomModeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(
        MbCanKnownVehiclePropertyId.HVAC_CUSTOM_ECO,
        stringResource(R.string.car_settings_option_eco),
    ),
    CarSettingsModeOption(
        MbCanKnownVehiclePropertyId.HVAC_CUSTOM_COMFORT,
        stringResource(R.string.car_settings_option_comfort),
    ),
    CarSettingsModeOption(
        MbCanKnownVehiclePropertyId.HVAC_CUSTOM_STRONG,
        stringResource(R.string.car_settings_option_strong),
    ),
)

@Composable
private fun followMeHomeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(30, stringResource(R.string.car_settings_follow_me_home_30s)),
    CarSettingsModeOption(60, stringResource(R.string.car_settings_follow_me_home_60s)),
    CarSettingsModeOption(3, stringResource(R.string.car_settings_option_off)),
)

@Composable
private fun driverUnlockOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(1, stringResource(R.string.car_settings_driver_unlock_driver)),
    CarSettingsModeOption(2, stringResource(R.string.car_settings_driver_unlock_all)),
)

@Composable
private fun remoteFeedbackOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(
        CarSettingsLocksLightsDomain.REMOTE_LOCK_FEEDBACK_LIGHT,
        stringResource(R.string.car_settings_remote_lock_feedback_light),
    ),
    CarSettingsModeOption(
        CarSettingsLocksLightsDomain.REMOTE_LOCK_FEEDBACK_HORN,
        stringResource(R.string.car_settings_remote_lock_feedback_horn),
    ),
    CarSettingsModeOption(
        CarSettingsLocksLightsDomain.REMOTE_LOCK_FEEDBACK_LIGHT_HORN,
        stringResource(R.string.car_settings_remote_lock_feedback_light_horn),
    ),
)

@Composable
private fun accTimeGapOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeAccTimeGapRequest(AccTimeGap.Near),
        stringResource(R.string.car_settings_acc_time_gap_near),
    ),
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeAccTimeGapRequest(AccTimeGap.Medium),
        stringResource(R.string.car_settings_acc_time_gap_medium),
    ),
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeAccTimeGapRequest(AccTimeGap.Far),
        stringResource(R.string.car_settings_acc_time_gap_far),
    ),
)

@Composable
private fun fcwSensitivityOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeFcwSensitivityMbCan(FcwSensitivity.Far),
        stringResource(R.string.car_settings_fcw_sensitivity_far),
    ),
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeFcwSensitivityMbCan(FcwSensitivity.Standard),
        stringResource(R.string.car_settings_fcw_sensitivity_standard),
    ),
    CarSettingsModeOption(
        CarSettingsAdasDomain.encodeFcwSensitivityMbCan(FcwSensitivity.Near),
        stringResource(R.string.car_settings_fcw_sensitivity_near),
    ),
)

private val turnFlashCountOptions = listOf(1, 2, 3).mapNotNull { raw ->
    CarSettingsLocksLightsDomain.turnFlashCountBlinks(raw)?.let { blinks ->
        CarSettingsModeOption(raw, blinks.toString())
    }
}

@Composable
private fun ldwSensitivityOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(1, stringResource(R.string.car_settings_ldw_sensitivity_high)),
    CarSettingsModeOption(0, stringResource(R.string.car_settings_ldw_sensitivity_low)),
)

@Composable
private fun hudDisplayModeOptions(): List<CarSettingsModeOption> = listOf(
    CarSettingsModeOption(1, stringResource(R.string.car_settings_hud_display_mode_standard)),
    CarSettingsModeOption(2, stringResource(R.string.car_settings_hud_display_mode_snow)),
)

private fun signalsForSection(section: CarSettingsSection): Set<MbCanSignal> = when (section) {
    CarSettingsSection.Audio -> setOf(
        MbCanSignal.AudioVolumeSpeed,
        MbCanSignal.AudioKeyToneVolume, MbCanSignal.AudioRadarAlarmVolume,
        MbCanSignal.AudioEqMode, MbCanSignal.AudioEqBass, MbCanSignal.AudioEqMiddle,
        MbCanSignal.AudioEqTreble, MbCanSignal.AudioBalance, MbCanSignal.AudioFader,
    )
    CarSettingsSection.Chassis -> setOf(
        MbCanSignal.CarSettingsVehicleParams,
        MbCanSignal.AvhSwitch,
        MbCanSignal.HdcSwitch,
        MbCanSignal.EspOffSwitch,
    )
    CarSettingsSection.DriverAssist -> setOf(
        MbCanSignal.SlaSpeedLimit,
        MbCanSignal.LasModeSelection,
        MbCanSignal.TjaIca,
        MbCanSignal.AccTimeGap,
        MbCanSignal.HmaSwitch,
        MbCanSignal.Bsd,
        MbCanSignal.Dow,
        MbCanSignal.Fcw,
        MbCanSignal.FcwSensitivity,
        MbCanSignal.LdwSensitivity,
    )
    CarSettingsSection.SpeedLimiter -> setOf(MbCanSignal.SpeedLimiter)
    CarSettingsSection.Locks -> setOf(MbCanSignal.AutoLock, MbCanSignal.AutoUnlock, MbCanSignal.FollowMeHome, MbCanSignal.DriverUnlockMode, MbCanSignal.RemoteLockFeedback)
    CarSettingsSection.Lights -> setOf(
        MbCanSignal.LightControl,
        MbCanSignal.RearFogLight,
        MbCanSignal.LowBeamHeight,
        MbCanSignal.TurnFlashCount,
    )
    CarSettingsSection.AmbientLight -> setOf(MbCanSignal.AmbientLight)
    CarSettingsSection.WipersMirrors -> setOf(
        MbCanSignal.WiperMaintenance,
        MbCanSignal.ParkingRadar,
        MbCanSignal.WiperSensitivity,
        MbCanSignal.RearWiper,
        MbCanSignal.MirrorAutoFold,
    )
    CarSettingsSection.Windows -> setOf(MbCanSignal.BodyComfort)
    // Only signals read by CarSettingsClimateExtraSection (avoid unused seat/fan/temp poll load).
    CarSettingsSection.ClimateExtra -> setOf(
        MbCanSignal.HvacCustomMode,
        MbCanSignal.HvacAcMax,
        MbCanSignal.HvacAcPower,
        MbCanSignal.HvacAutoState,
        MbCanSignal.HvacAirRecirculation,
        MbCanSignal.HvacDefroster,
        MbCanSignal.HvacSync,
        MbCanSignal.HvacAnionPurify,
        MbCanSignal.FragranceSwitch,
        MbCanSignal.FragranceSmell,
        MbCanSignal.FragranceConcentration,
        MbCanSignal.FrontWindscreenHeat,
        MbCanSignal.SteeringWheelHeat,
        MbCanSignal.FirstBlowing,
        MbCanSignal.BtReduceFan,
        MbCanSignal.AutoVentilation,
    )
    CarSettingsSection.Hud -> setOf(
        MbCanSignal.HudSwitch,
        MbCanSignal.HudHeight,
        MbCanSignal.HudBrightness,
        MbCanSignal.HudDisplayMode,
        MbCanSignal.HudAutoBrightness,
        MbCanSignal.IcmBrightnessMode,
        MbCanSignal.IcmManualBrightness,
        MbCanSignal.OverspeedAlarm,
    )
}

/**
 * Union of every Car Settings section interest.
 *
 * Subscribe once for the whole tab (not per section): rapid Audio ↔ ADAS switching used to
 * oscillate `eMBCAN_CFG_AUDIO` / `eMBCAN_CFG_VEHICLE` subscribe+listener register and OEM cfg dumps,
 * which crashed the HU and blanked ModeButtons on transient `-1`/invalid reads.
 */
private fun carSettingsVisibleSections(): List<CarSettingsSection> =
    CarSettingsSection.entries.filter { section ->
        section != CarSettingsSection.SpeedLimiter || !SPEED_LIMITER_UI_HIDDEN
    }

internal fun carSettingsTabMbCanSignals(): Set<MbCanSignal> =
    carSettingsVisibleSections().flatMap { signalsForSection(it) }.toSet()

@Composable
fun CarSettingsTab(
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val availability by UniversalCanRepository.availability.collectAsStateWithLifecycle()
    val mbCanOk = availability is MbCanAvailability.Available
    val headUnitCanMode by UniversalCanRepository.mode.collectAsStateWithLifecycle()

    val sections = carSettingsVisibleSections()
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.CAR_SETTINGS.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    LaunchedEffect(Unit) {
        UniversalCanRepository.setSourceSignals(
            CAR_SETTINGS_MB_CAN_SOURCE_ID,
            carSettingsTabMbCanSignals(),
        )
    }
    LaunchedEffect(selectedSection) {
        UniversalCanRepository.refreshSignalsNow(signalsForSection(selectedSection))
    }
    DisposableEffect(Unit) {
        onDispose {
            UniversalCanRepository.enqueueClearSource(CAR_SETTINGS_MB_CAN_SOURCE_ID)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp)
    ) {
        Text(
            text = stringResource(R.string.car_settings_screen_title),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        HorizontalSectionTabRow(
            tabs = sections.map { stringResource(sectionTitleRes(it)) },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )

        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = 18.dp)
        ) {
            when (selectedSection) {
                CarSettingsSection.Audio -> CarSettingsAudioSection(
                    mbCanOk = mbCanOk,
                    audioConfigAvailable = mbCanOk && headUnitCanMode == HeadUnitCanMode.Android9MbCan,
                    onAudioVolumeSpeed = { raw ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(
                                MbCanCommand.SetAudioProperty(
                                    MbCanKnownAudioPropertyId.VOLUME_SPEED,
                                    raw
                                )
                            )
                        }
                    },
                    onAudioConfig = { propertyId, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetAudioProperty(propertyId, value))
                        }
                    },
                )
                CarSettingsSection.Chassis -> CarSettingsChassisSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                )
                CarSettingsSection.DriverAssist -> CarSettingsDriverAssistSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                    onSla = { enabled ->
                        coroutineScope.launch {
                            UniversalCanRepository.setSlaRecognitionEnabled(enabled)
                        }
                    },
                    onSetFcw = { enabled ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetFcwEnabled(enabled))
                        }
                    },
                )
                CarSettingsSection.SpeedLimiter -> CarSettingsSpeedLimiterSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                )
                CarSettingsSection.Locks -> CarSettingsLocksSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value -> coroutineScope.launch { UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value)) } },
                    onToggleProperty = { id -> coroutineScope.launch { UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id)) } },
                )
                CarSettingsSection.Lights -> CarSettingsLightsSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                )
                CarSettingsSection.AmbientLight -> CarSettingsAmbientLightSection(
                    mbCanOk = mbCanOk,
                    android10 = headUnitCanMode == HeadUnitCanMode.Android10Vhal,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                )
                CarSettingsSection.WipersMirrors -> CarSettingsWipersMirrorsSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value -> coroutineScope.launch { UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value)) } },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                )
                CarSettingsSection.Windows -> CarSettingsWindowsSection(
                    mbCanOk = mbCanOk,
                    android10 = headUnitCanMode == HeadUnitCanMode.Android10Vhal,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                )
                CarSettingsSection.ClimateExtra -> CarSettingsClimateExtraSection(
                    mbCanOk = mbCanOk,
                    fragranceAvailable = mbCanOk && headUnitCanMode == HeadUnitCanMode.Android9MbCan,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                )
                CarSettingsSection.Hud -> CarSettingsHudSection(
                    mbCanOk = mbCanOk,
                    onSetProperty = { id, value ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.SetProperty(id, value))
                        }
                    },
                    onToggleProperty = { id ->
                        coroutineScope.launch {
                            UniversalCanRepository.execute(MbCanCommand.ToggleProperty(id))
                        }
                    },
                )
            }
        }
    }
}

private fun sectionTitleRes(section: CarSettingsSection): Int = when (section) {
    CarSettingsSection.Audio -> R.string.car_settings_audio_section_title
    CarSettingsSection.Chassis -> R.string.car_settings_chassis_section_title
    CarSettingsSection.DriverAssist -> R.string.car_settings_driver_assist_section_title
    CarSettingsSection.SpeedLimiter -> R.string.car_settings_speed_limiter_section_title
    CarSettingsSection.Locks -> R.string.car_settings_locks_section_title
    CarSettingsSection.Lights -> R.string.car_settings_lights_section_title
    CarSettingsSection.AmbientLight -> R.string.car_settings_ambient_section_title
    CarSettingsSection.WipersMirrors -> R.string.car_settings_wipers_mirrors_section_title
    CarSettingsSection.Windows -> R.string.car_settings_windows_section_title
    CarSettingsSection.ClimateExtra -> R.string.car_settings_climate_section_title
    CarSettingsSection.Hud -> R.string.car_settings_hud_section_title
}

@Composable
private fun CarSettingsPlaceholderSection(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

@Composable
private fun CarSettingsAudioSection(
    mbCanOk: Boolean,
    audioConfigAvailable: Boolean,
    onAudioVolumeSpeed: (Int) -> Unit,
    onAudioConfig: (Int, Int) -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(context) {
        PlatformAudioRepository.startObserving(context)
        onDispose { PlatformAudioRepository.stopObserving() }
    }
    val mediaVolume by PlatformAudioRepository.mediaVolume.collectAsStateWithLifecycle()
    val phoneVolume by PlatformAudioRepository.phoneVolume.collectAsStateWithLifecycle()
    val naviVolume by PlatformAudioRepository.naviVolume.collectAsStateWithLifecycle()
    val voiceVolume by PlatformAudioRepository.voiceVolume.collectAsStateWithLifecycle()
    val headrestMode by PlatformAudioRepository.headrestMode.collectAsStateWithLifecycle()
    val speedVolumeMode by UniversalCanRepository.audioVolumeSpeedModeState.collectAsStateWithLifecycle()
    val keyToneVolume by UniversalCanRepository.audioKeyToneVolume.collectAsStateWithLifecycle()
    val radarAlarmVolume by UniversalCanRepository.audioRadarAlarmVolume.collectAsStateWithLifecycle()
    val eqMode by UniversalCanRepository.audioEqMode.collectAsStateWithLifecycle()
    val bass by UniversalCanRepository.audioEqBass.collectAsStateWithLifecycle()
    val middle by UniversalCanRepository.audioEqMiddle.collectAsStateWithLifecycle()
    val treble by UniversalCanRepository.audioEqTreble.collectAsStateWithLifecycle()
    val balance by UniversalCanRepository.audioBalance.collectAsStateWithLifecycle()
    val fader by UniversalCanRepository.audioFader.collectAsStateWithLifecycle()
    val keyToneOptions = listOf(
        CarSettingsModeOption(0, stringResource(R.string.car_settings_audio_mute)),
        CarSettingsModeOption(1, stringResource(R.string.car_settings_audio_low)),
        CarSettingsModeOption(2, stringResource(R.string.car_settings_audio_medium)),
        CarSettingsModeOption(3, stringResource(R.string.car_settings_audio_high)),
    )
    val radarAlarmOptions = keyToneOptions.drop(1)
    val headrestOptions = listOf(
        CarSettingsModeOption(
            PlatformAudioDomain.HEADREST_ONLY,
            stringResource(R.string.car_settings_audio_headrest_only),
        ),
        CarSettingsModeOption(
            PlatformAudioDomain.HEADREST_ASSIST,
            stringResource(R.string.car_settings_audio_headrest_assist),
        ),
        CarSettingsModeOption(
            PlatformAudioDomain.HEADREST_OFF,
            stringResource(R.string.car_settings_option_off),
        ),
    )
    CarSettingsVolumeRow(
        title = stringResource(R.string.widget_media_volume_title),
        volume = mediaVolume,
        range = PlatformAudioDomain.VolumeChannel.Media.uiRange,
        enabled = mediaVolume != null,
        onValueChange = { PlatformAudioRepository.setVolume(PlatformAudioDomain.VolumeChannel.Media, it) },
    )
    CarSettingsVolumeRow(
        title = stringResource(R.string.car_settings_audio_phone_volume_title),
        volume = phoneVolume,
        range = PlatformAudioDomain.VolumeChannel.Phone.uiRange,
        enabled = phoneVolume != null,
        onValueChange = { PlatformAudioRepository.setVolume(PlatformAudioDomain.VolumeChannel.Phone, it) },
    )
    CarSettingsVolumeRow(
        title = stringResource(R.string.car_settings_audio_navi_volume_title),
        volume = naviVolume,
        range = PlatformAudioDomain.VolumeChannel.Navi.uiRange,
        enabled = naviVolume != null,
        onValueChange = { PlatformAudioRepository.setVolume(PlatformAudioDomain.VolumeChannel.Navi, it) },
    )
    CarSettingsVolumeRow(
        title = stringResource(R.string.car_settings_audio_voice_volume_title),
        volume = voiceVolume,
        range = PlatformAudioDomain.VolumeChannel.Voice.uiRange,
        enabled = voiceVolume != null,
        onValueChange = { PlatformAudioRepository.setVolume(PlatformAudioDomain.VolumeChannel.Voice, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_audio_headrest_title),
        options = headrestOptions,
        selectedRawValue = headrestMode,
        enabled = headrestMode != null,
        onValueChange = { PlatformAudioRepository.setHeadrestMode(it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_audio_volume_speed_title),
        options = speedVolumeModeOptions(),
        selectedRawValue = speedVolumeMode,
        enabled = mbCanOk,
        onValueChange = onAudioVolumeSpeed,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_audio_key_tone_title),
        options = keyToneOptions,
        selectedRawValue = keyToneVolume,
        enabled = audioConfigAvailable,
        onValueChange = { onAudioConfig(MbCanKnownAudioPropertyId.VOLUME_KEY, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_audio_radar_alarm_title),
        options = radarAlarmOptions,
        selectedRawValue = radarAlarmVolume,
        enabled = audioConfigAvailable,
        onValueChange = { onAudioConfig(MbCanKnownAudioPropertyId.VOLUME_RADAR, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_audio_eq_mode_title),
        options = eqModeOptions(),
        selectedRawValue = eqMode,
        enabled = audioConfigAvailable,
        onValueChange = { onAudioConfig(MbCanKnownAudioPropertyId.EQ_MODE, it) },
    )
    CarSettingsAudioStepperRow(stringResource(R.string.car_settings_audio_treble_title), treble, audioConfigAvailable) {
        onAudioConfig(MbCanKnownAudioPropertyId.EQ_BAND_TREBLE, it)
    }
    CarSettingsAudioStepperRow(stringResource(R.string.car_settings_audio_mid_title), middle, audioConfigAvailable) {
        onAudioConfig(MbCanKnownAudioPropertyId.EQ_BAND_MIDDLE, it)
    }
    CarSettingsAudioStepperRow(stringResource(R.string.car_settings_audio_bass_title), bass, audioConfigAvailable) {
        onAudioConfig(MbCanKnownAudioPropertyId.EQ_BAND_BASS, it)
    }
    CarSettingsAudioStepperRow(stringResource(R.string.car_settings_audio_balance_title), balance, audioConfigAvailable) {
        onAudioConfig(MbCanKnownAudioPropertyId.BALANCE, it)
    }
    CarSettingsAudioStepperRow(stringResource(R.string.car_settings_audio_fader_title), fader, audioConfigAvailable) {
        onAudioConfig(MbCanKnownAudioPropertyId.FADER, it)
    }
}

@Composable
private fun CarSettingsAudioStepperRow(
    text: String,
    value: Int?,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    val current = value?.coerceIn(CarSettingsAudioDomain.eqBandUiRange)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(0.35f), style = MaterialTheme.typography.tboxTitle, color = MaterialTheme.colorScheme.onSurface)
        Row(
            modifier = Modifier.weight(0.65f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton("−", false, { current?.let { onValueChange(it - 1) } }, enabled = enabled && current != null && current > -7)
            Text(current?.toString() ?: "—", style = MaterialTheme.typography.tboxTitle, color = MaterialTheme.colorScheme.onSurface)
            ModeButton("+", false, { current?.let { onValueChange(it + 1) } }, enabled = enabled && current != null && current < 7)
        }
    }
}

@Composable
private fun CarSettingsVolumeRow(
    title: String,
    volume: Int?,
    range: IntRange,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    val current = volume?.coerceIn(range)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(0.35f),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.weight(0.65f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton(
                text = "−",
                isSelected = false,
                onClick = { current?.let { onValueChange(it - 1) } },
                enabled = enabled && current != null && current > range.first,
            )
            Text(
                text = current?.toString() ?: "—",
                style = MaterialTheme.typography.tboxTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ModeButton(
                text = "+",
                isSelected = false,
                onClick = { current?.let { onValueChange(it + 1) } },
                enabled = enabled && current != null && current < range.last,
            )
        }
    }
}

@Composable
private fun CarSettingsChassisSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
) {
    val epsMode by UniversalCanRepository.carSettingsEpsMode.collectAsStateWithLifecycle()
    val driveMode by UniversalCanRepository.carSettingsDriveMode.collectAsStateWithLifecycle()
    val driveMode6dctWet by UniversalCanRepository.carSettingsDriveMode6dctWet.collectAsStateWithLifecycle()
    val espOffState by UniversalCanRepository.espOffState.collectAsStateWithLifecycle()

    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_eps_mode_title),
        options = epsModeOptions(),
        selectedRawValue = epsMode,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_drive_mode_title),
        options = vehicleDriveModeOptions,
        selectedRawValue = driveMode,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_drive_mode_6dct_wet_title),
        options = gearboxModeOptions,
        selectedRawValue = driveMode6dctWet,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET, it) },
    )
    SettingSwitch(
        isChecked = espOffState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH) },
        text = stringResource(R.string.car_settings_esp_off_title),
        description = stringResource(R.string.car_settings_esp_off_desc),
        enabled = mbCanOk,
    )
}

@Composable
private fun CarSettingsDriverAssistSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
    onSla: (Boolean) -> Unit,
    onSetFcw: (Boolean) -> Unit,
) {
    val slaOnOffState by UniversalCanRepository.slaOnOffState.collectAsStateWithLifecycle()
    val lasModeRaw by UniversalCanRepository.lasModeRaw.collectAsStateWithLifecycle()
    val tjaIcaState by UniversalCanRepository.tjaIcaState.collectAsStateWithLifecycle()
    val accTimeGap by UniversalCanRepository.accTimeGap.collectAsStateWithLifecycle()
    val hmaState by UniversalCanRepository.hmaState.collectAsStateWithLifecycle()
    val bsdState by UniversalCanRepository.bsdState.collectAsStateWithLifecycle()
    val dowState by UniversalCanRepository.dowState.collectAsStateWithLifecycle()
    val fcwState by UniversalCanRepository.fcwState.collectAsStateWithLifecycle()
    val fcwSensitivity by UniversalCanRepository.fcwSensitivity.collectAsStateWithLifecycle()
    val ldwSensitivity by UniversalCanRepository.ldwSensitivity.collectAsStateWithLifecycle()
    val avhState by UniversalCanRepository.avhState.collectAsStateWithLifecycle()
    val hdcState by UniversalCanRepository.hdcState.collectAsStateWithLifecycle()

    SettingSwitch(
        isChecked = avhState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.AVH_SWITCH) },
        text = stringResource(R.string.car_settings_avh_title),
        description = stringResource(R.string.car_settings_avh_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = hdcState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HDC_SWITCH) },
        text = stringResource(R.string.car_settings_hdc_title),
        description = stringResource(R.string.car_settings_hdc_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = slaOnOffState is MbCanBinaryState.On,
        onCheckedChange = onSla,
        text = stringResource(R.string.car_settings_sla_recognition_title),
        description = stringResource(R.string.car_settings_sla_recognition_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_las_mode_title),
        options = lasModeOptions,
        selectedRawValue = lasModeRaw,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION, it) },
    )
    SettingSwitch(
        isChecked = tjaIcaState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH) },
        text = stringResource(R.string.car_settings_tja_ica_title),
        description = stringResource(R.string.car_settings_tja_ica_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_acc_time_gap_title),
        options = accTimeGapOptions(),
        selectedRawValue = accTimeGap?.let(CarSettingsAdasDomain::encodeAccTimeGapRequest),
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET, it) },
    )
    SettingSwitch(
        isChecked = hmaState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HMA_SWITCH) },
        text = stringResource(R.string.car_settings_hma_title),
        description = stringResource(R.string.car_settings_hma_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = bsdState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION) },
        text = stringResource(R.string.car_settings_bsd_title),
        description = stringResource(R.string.car_settings_bsd_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = dowState is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING) },
        text = stringResource(R.string.car_settings_dow_title),
        description = stringResource(R.string.car_settings_dow_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = fcwState is MbCanBinaryState.On,
        onCheckedChange = onSetFcw,
        text = stringResource(R.string.car_settings_fcw_title),
        description = stringResource(R.string.car_settings_fcw_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_fcw_sensitivity_title),
        options = fcwSensitivityOptions(),
        selectedRawValue = fcwSensitivity?.let(CarSettingsAdasDomain::encodeFcwSensitivityMbCan),
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.FCW_SENSITIVITY, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_ldw_sensitivity_title),
        options = ldwSensitivityOptions(),
        selectedRawValue = ldwSensitivity?.let { if (it == LdwSensitivity.High) 1 else 0 },
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL, it) },
    )
}

@Composable
private fun CarSettingsSpeedLimiterSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
) {
    val speedLimiterSwitchRaw by UniversalCanRepository.speedLimiterSwitchRaw.collectAsStateWithLifecycle()
    val speedLimiterValueSetRaw by UniversalCanRepository.speedLimiterValueSetRaw.collectAsStateWithLifecycle()

    CarSettingsRawPropertyRow(
        title = stringResource(R.string.car_settings_speed_limiter_switch_title),
        description = stringResource(R.string.car_settings_speed_limiter_switch_desc),
        currentRaw = speedLimiterSwitchRaw,
        enabled = mbCanOk,
        onSet = { onSetProperty(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_SWITCH, it) },
    )
    CarSettingsRawPropertyRow(
        title = stringResource(R.string.car_settings_speed_limiter_valueset_title),
        description = stringResource(R.string.car_settings_speed_limiter_valueset_desc),
        currentRaw = speedLimiterValueSetRaw,
        enabled = mbCanOk,
        onSet = { onSetProperty(MbCanKnownVehiclePropertyId.VEHICLE_SPEEDLIMIT_VALUESET, it) },
    )
}

@Composable
private fun CarSettingsRawPropertyRow(
    title: String,
    description: String,
    currentRaw: Int?,
    enabled: Boolean,
    onSet: (Int) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val currentText = currentRaw?.toString() ?: stringResource(R.string.value_no_data)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        StatusRow(
            label = stringResource(R.string.car_settings_raw_current_label),
            value = currentText,
            showDivider = false,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.filter { ch -> ch == '-' || ch.isDigit() } },
                enabled = enabled,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 120.dp),
                label = { Text(stringResource(R.string.car_settings_raw_input_label)) },
            )
            Button(
                onClick = {
                    val parsed = draft.trim().toIntOrNull() ?: return@Button
                    onSet(parsed)
                },
                enabled = enabled && draft.trim().toIntOrNull() != null,
            ) {
                Text(stringResource(R.string.car_settings_set_raw_value))
            }
        }
    }
}

@Composable
private fun CarSettingsLightsSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
) {
    val headlightModeRaw by UniversalCanRepository.headlightModeRaw.collectAsStateWithLifecycle()
    val rearFog by UniversalCanRepository.rearFogState.collectAsStateWithLifecycle()
    val lowBeamHeight by UniversalCanRepository.lowBeamHeight.collectAsStateWithLifecycle()
    val turnFlashCount by UniversalCanRepository.turnFlashCount.collectAsStateWithLifecycle()

    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_headlight_mode_title),
        options = headlightModeOptions,
        selectedRawValue = headlightModeRaw,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.LIGHTCONTROL, it) },
    )
    SettingSwitch(
        isChecked = rearFog is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT) },
        text = stringResource(R.string.car_settings_rear_fog_title),
        description = stringResource(R.string.car_settings_rear_fog_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(stringResource(R.string.car_settings_low_beam_height_title), fourLevelOptions, lowBeamHeight, mbCanOk) {
        onSetProperty(MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST, it)
    }
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_turn_flash_count_title),
        options = turnFlashCountOptions,
        selectedRawValue = turnFlashCount,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT, it) },
    )
}

@Composable
private fun atmoLightModeOptions() = listOf(
    CarSettingsModeOption(AmbientLightDomain.MODE_OFF, stringResource(R.string.car_settings_option_off)),
    CarSettingsModeOption(AmbientLightDomain.MODE_ON, stringResource(R.string.car_settings_atmo_mode_on)),
    CarSettingsModeOption(AmbientLightDomain.MODE_FORCE, stringResource(R.string.car_settings_atmo_mode_force)),
)

@Composable
private fun atmoLightColorOptions() = listOf(
    CarSettingsModeOption(1, stringResource(R.string.car_settings_atmo_color_blue)),
    CarSettingsModeOption(2, stringResource(R.string.car_settings_atmo_color_cyan)),
    CarSettingsModeOption(3, stringResource(R.string.car_settings_atmo_color_green)),
    CarSettingsModeOption(4, stringResource(R.string.car_settings_atmo_color_yellow)),
    CarSettingsModeOption(5, stringResource(R.string.car_settings_atmo_color_orange)),
    CarSettingsModeOption(6, stringResource(R.string.car_settings_atmo_color_red)),
    CarSettingsModeOption(7, stringResource(R.string.car_settings_atmo_color_pink)),
    CarSettingsModeOption(8, stringResource(R.string.car_settings_atmo_color_violet)),
)

@Composable
private fun atmoLightStaticEffectOptions() = listOf(
    CarSettingsModeOption(AmbientLightDomain.EFFECT_OFF, stringResource(R.string.car_settings_option_off)),
    CarSettingsModeOption(AmbientLightDomain.EFFECT_MONO_BREATHING, stringResource(R.string.car_settings_atmo_effect_mono)),
    CarSettingsModeOption(AmbientLightDomain.EFFECT_MULTI_BREATHING, stringResource(R.string.car_settings_atmo_effect_multi)),
)

/**
 * A9 `MBWTSwitch` writes 2 on / 1 off. A10 music (and the unconfirmed associate/welcome
 * writes we still expose) uses 1 on / 0 off.
 */
@Composable
private fun atmoSwitchOptions(android10: Boolean): List<CarSettingsModeOption> {
    val on = stringResource(R.string.car_settings_option_on)
    val off = stringResource(R.string.car_settings_option_off)
    return if (android10) {
        listOf(
            CarSettingsModeOption(AmbientLightDomain.SWITCH_A10_ON, on),
            CarSettingsModeOption(AmbientLightDomain.SWITCH_A10_OFF, off),
        )
    } else {
        listOf(
            CarSettingsModeOption(AmbientLightDomain.SWITCH_A9_ON, on),
            CarSettingsModeOption(AmbientLightDomain.SWITCH_A9_OFF, off),
        )
    }
}

/**
 * Ambient (atmosphere) light — the stock A9 `LightFragment` / A10 `CarAmbientLightFragment` set.
 * Values are the OEM enums on both HUs; A10 writes `T_0407_IHU_6_SET_*`, reads `R_0400_CEM_ALM_1_STAT_*`.
 */
@Composable
private fun CarSettingsAmbientLightSection(
    mbCanOk: Boolean,
    android10: Boolean,
    onSetProperty: (Int, Int) -> Unit,
) {
    val mode by UniversalCanRepository.atmoLightMode.collectAsStateWithLifecycle()
    val brightness by UniversalCanRepository.atmoLightBrightness.collectAsStateWithLifecycle()
    val color by UniversalCanRepository.atmoLightColor.collectAsStateWithLifecycle()
    val staticEffect by UniversalCanRepository.atmoLightStaticEffect.collectAsStateWithLifecycle()
    val colour64 by UniversalCanRepository.atmoLight64Colour.collectAsStateWithLifecycle()
    val musicRhythm by UniversalCanRepository.atmoLightMusicRhythm.collectAsStateWithLifecycle()
    val driveModeLink by UniversalCanRepository.atmoLightDriveModeLink.collectAsStateWithLifecycle()
    val welcomeLamp by UniversalCanRepository.atmoLightWelcomeLamp.collectAsStateWithLifecycle()
    val switchOptions = atmoSwitchOptions(android10)
    val lightOn = mode != AmbientLightDomain.MODE_OFF && mode != null
    val modeOptions = atmoLightModeOptions()
    val colorOptions = atmoLightColorOptions()
    val effectOptions = atmoLightStaticEffectOptions()
    val brightnessOptions = (AmbientLightDomain.BRIGHTNESS_LEVEL_MIN..AmbientLightDomain.BRIGHTNESS_LEVEL_MAX).mapNotNull { level ->
        AmbientLightDomain.brightnessRawForLevel(level, android10)?.let { raw ->
            CarSettingsModeOption(raw, level.toString())
        }
    }
    val colourRange = if (android10) AmbientLightDomain.COLOUR64_A10 else AmbientLightDomain.COLOUR64_A9
    // Status 0 on A9 is a real colour, and on A10 it means "8-colour palette". A read that
    // stays at 0 after a pick must not pull the slider back.
    var heldColour by remember(android10) { mutableStateOf<Int?>(null) }
    LaunchedEffect(colour64) {
        val held = heldColour ?: return@LaunchedEffect
        if (colour64 == held || (colour64 != null && colour64 != 0 && colour64 != held)) {
            heldColour = null
        }
    }
    val confirmedColour = heldColour ?: colour64?.takeIf { it in colourRange }
    val colourSliderValue = confirmedColour ?: colourRange.first
    val colourLabel = confirmedColour?.toString() ?: "—"

    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_mode_title),
        options = modeOptions,
        selectedRawValue = mode,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_brightness_title),
        options = brightnessOptions,
        selectedRawValue = brightness,
        enabled = mbCanOk && lightOn,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.BRIGHTNESS, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_color_title),
        options = colorOptions,
        selectedRawValue = color,
        enabled = mbCanOk && lightOn,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_effect_title),
        options = effectOptions,
        selectedRawValue = staticEffect,
        enabled = mbCanOk && lightOn,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.STATIC_EFFECT, it) },
    )
    CarSettingsValueSliderRow(
        text = stringResource(R.string.car_settings_atmo_64colour_title),
        value = colourSliderValue,
        valueText = colourLabel,
        minValue = colourRange.first,
        maxValue = colourRange.last,
        enabled = mbCanOk && lightOn,
        onValueChangeFinished = { picked ->
            heldColour = picked.takeUnless { it == colour64 }
            onSetProperty(MbCanOemVehiclePropertyId.SET_64COLOUR, picked)
        },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_music_title),
        options = switchOptions,
        selectedRawValue = musicRhythm,
        enabled = mbCanOk && lightOn,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.MUSICAL_RHYTHM, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_drive_mode_link_title),
        options = switchOptions,
        selectedRawValue = driveModeLink,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_atmo_welcome_lamp_title),
        options = switchOptions,
        selectedRawValue = welcomeLamp,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanOemVehiclePropertyId.WELCOME_LAMP, it) },
    )
}

@Composable
private fun CarSettingsLocksSection(mbCanOk: Boolean, onSetProperty: (Int, Int) -> Unit, onToggleProperty: (Int) -> Unit) {
    val autoLock by UniversalCanRepository.autoLockState.collectAsStateWithLifecycle()
    val autoUnlock by UniversalCanRepository.autoUnlockState.collectAsStateWithLifecycle()
    val followMeHome by UniversalCanRepository.followMeHomeMode.collectAsStateWithLifecycle()
    val unlockMode by UniversalCanRepository.driverUnlockMode.collectAsStateWithLifecycle()
    val feedback by UniversalCanRepository.remoteLockFeedback.collectAsStateWithLifecycle()
    SettingSwitch(
        isChecked = autoLock is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK) },
        text = stringResource(R.string.car_settings_auto_lock_title),
        description = stringResource(R.string.car_settings_auto_lock_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = autoUnlock is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK) },
        text = stringResource(R.string.car_settings_auto_unlock_title),
        description = stringResource(R.string.car_settings_auto_unlock_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_follow_me_home_title),
        options = followMeHomeOptions(),
        selectedRawValue = followMeHome?.mbCanWriteValue,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_driver_unlock_title),
        options = driverUnlockOptions(),
        selectedRawValue = unlockMode,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_remote_lock_feedback_title),
        options = remoteFeedbackOptions(),
        selectedRawValue = feedback,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.DEFENCES_PROMPT, it) },
    )
}

@Composable
private fun CarSettingsWipersMirrorsSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
) {
    val wiperMaintenance by UniversalCanRepository.wiperMaintenanceState.collectAsStateWithLifecycle()
    val parkingRadar by UniversalCanRepository.parkingRadarState.collectAsStateWithLifecycle()
    val sensitivity by UniversalCanRepository.wiperSensitivity.collectAsStateWithLifecycle()
    val rearWiper by UniversalCanRepository.rearWiperState.collectAsStateWithLifecycle()
    val mirrorAutoFold by UniversalCanRepository.mirrorAutoFoldState.collectAsStateWithLifecycle()

    SettingSwitch(
        isChecked = wiperMaintenance is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH) },
        text = stringResource(R.string.car_settings_wiper_maintenance_title),
        description = stringResource(R.string.car_settings_wiper_maintenance_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = parkingRadar is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH) },
        text = stringResource(R.string.car_settings_parking_radar_title),
        description = stringResource(R.string.car_settings_parking_radar_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(stringResource(R.string.car_settings_wiper_sensitivity_title), fourLevelOptions, sensitivity, mbCanOk) {
        onSetProperty(MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY, it)
    }
    SettingSwitch(
        isChecked = rearWiper is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.REAR_WIPER) },
        text = stringResource(R.string.car_settings_rear_wiper_title),
        description = stringResource(R.string.car_settings_rear_wiper_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = mirrorAutoFold is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW) },
        text = stringResource(R.string.car_settings_mirror_autofold_title),
        description = stringResource(R.string.car_settings_mirror_autofold_desc),
        enabled = mbCanOk,
    )
}

@Composable
private fun CarSettingsClimateExtraSection(
    mbCanOk: Boolean,
    fragranceAvailable: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
) {
    val climateType by VehicleFeatureSettings.climateControlTypeFlow.collectAsStateWithLifecycle()
    val climateCaps = climateType.uiCapabilities()
    val customMode by HvacClimateCanRepository.hvacCustomMode.collectAsStateWithLifecycle()
    val acMax by UniversalCanRepository.hvacAcMaxState.collectAsStateWithLifecycle()
    val acPower by UniversalCanRepository.hvacAcPowerState.collectAsStateWithLifecycle()
    val autoState by UniversalCanRepository.hvacAutoState.collectAsStateWithLifecycle()
    val anionPurify by UniversalCanRepository.hvacAnionPurifyState.collectAsStateWithLifecycle()
    val fragranceSwitch by UniversalCanRepository.fragranceSwitchState.collectAsStateWithLifecycle()
    val fragranceSmell by UniversalCanRepository.fragranceSmell.collectAsStateWithLifecycle()
    val fragranceConcentration by UniversalCanRepository.fragranceConcentration.collectAsStateWithLifecycle()
    val recirculation by UniversalCanRepository.hvacAirRecirculationState.collectAsStateWithLifecycle()
    val rearDefrost by UniversalCanRepository.hvacDefrosterState.collectAsStateWithLifecycle()
    val sync by HvacClimateCanRepository.hvacSyncState.collectAsStateWithLifecycle()
    val steeringHeat by UniversalCanRepository.steeringWheelHeatState.collectAsStateWithLifecycle()
    val frontWindscreenHeat by UniversalCanRepository.frontWindscreenHeatState.collectAsStateWithLifecycle()
    val firstBlowing by UniversalCanRepository.firstBlowingState.collectAsStateWithLifecycle()
    val btReduceFan by UniversalCanRepository.btReduceFanState.collectAsStateWithLifecycle()
    val autoVentilation by UniversalCanRepository.autoVentilationState.collectAsStateWithLifecycle()
    val fragranceSmellOptions = listOf(
        CarSettingsModeOption(1, stringResource(R.string.car_settings_fragrance_smell_meteor)),
        CarSettingsModeOption(2, stringResource(R.string.car_settings_fragrance_smell_boss)),
        CarSettingsModeOption(3, stringResource(R.string.car_settings_fragrance_smell_tea)),
    )
    val fragranceConcentrationOptions = listOf(
        CarSettingsModeOption(1, stringResource(R.string.car_settings_fragrance_concentration_low)),
        CarSettingsModeOption(2, stringResource(R.string.car_settings_fragrance_concentration_mid)),
        CarSettingsModeOption(3, stringResource(R.string.car_settings_fragrance_concentration_high)),
    )

    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_hvac_custom_title),
        options = hvacCustomModeOptions(),
        selectedRawValue = customMode?.mbCanValue,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.HVAC_CUSTOM, it) },
    )
    SettingSwitch(
        isChecked = acMax is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_AC_MAX) },
        text = stringResource(R.string.car_settings_hvac_ac_max_title),
        description = stringResource(R.string.car_settings_hvac_ac_max_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = acPower is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_POWER) },
        text = stringResource(R.string.car_settings_hvac_ac_title),
        description = stringResource(R.string.car_settings_hvac_ac_desc),
        enabled = mbCanOk,
    )
    if (climateCaps.showAuto) {
        SettingSwitch(
            isChecked = autoState is MbCanBinaryState.On,
            onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE) },
            text = stringResource(R.string.car_settings_hvac_auto_title),
            description = stringResource(R.string.car_settings_hvac_auto_desc),
            enabled = mbCanOk,
        )
    }
    SettingSwitch(
        isChecked = anionPurify is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_AQS) },
        text = stringResource(R.string.car_settings_anion_purify_title),
        description = stringResource(R.string.car_settings_anion_purify_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = fragranceSwitch is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.FRAGRANCE_SWITCH) },
        text = stringResource(R.string.car_settings_fragrance_switch_title),
        description = stringResource(R.string.car_settings_fragrance_switch_desc),
        enabled = fragranceAvailable,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_fragrance_smell_title),
        options = fragranceSmellOptions,
        selectedRawValue = fragranceSmell,
        enabled = fragranceAvailable && fragranceSwitch is MbCanBinaryState.On,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.FRAGRANCE_SMELL, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_fragrance_concentration_title),
        options = fragranceConcentrationOptions,
        selectedRawValue = fragranceConcentration,
        enabled = fragranceAvailable && fragranceSwitch is MbCanBinaryState.On,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.FRAGRANCE_CONCENTRATION, it) },
    )
    SettingSwitch(
        isChecked = recirculation is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION) },
        text = stringResource(R.string.car_settings_hvac_recirc_title),
        description = stringResource(R.string.car_settings_hvac_recirc_desc),
        enabled = mbCanOk,
    )
    if (climateCaps.showSync) {
        SettingSwitch(
            isChecked = sync is MbCanBinaryState.On,
            onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH) },
            text = stringResource(R.string.car_settings_hvac_sync_title),
            description = stringResource(R.string.car_settings_hvac_sync_desc),
            enabled = mbCanOk,
        )
    }
    SettingSwitch(
        isChecked = rearDefrost is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH) },
        text = stringResource(R.string.car_settings_hvac_rear_defrost_title),
        description = stringResource(R.string.car_settings_hvac_rear_defrost_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = frontWindscreenHeat is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH) },
        text = stringResource(R.string.car_settings_front_windscreen_heat_title),
        description = stringResource(R.string.car_settings_front_windscreen_heat_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = steeringHeat is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH) },
        text = stringResource(R.string.car_settings_steering_heat_title),
        description = stringResource(R.string.car_settings_steering_heat_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = firstBlowing is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH) },
        text = stringResource(R.string.car_settings_first_blowing_title),
        description = stringResource(R.string.car_settings_first_blowing_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = btReduceFan is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED) },
        text = stringResource(R.string.car_settings_bt_reduce_fan_title),
        description = stringResource(R.string.car_settings_bt_reduce_fan_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = autoVentilation is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH) },
        text = stringResource(R.string.car_settings_auto_ventilation_title),
        description = stringResource(R.string.car_settings_auto_ventilation_desc),
        enabled = mbCanOk,
    )
}

@Composable
private fun shadePositionOptions(): List<CarSettingsModeOption> {
    val closed = stringResource(R.string.car_settings_windows_closed_percent)
    val open = stringResource(R.string.car_settings_windows_open_percent)
    return BodyComfortWrite.SHADE_VALUES.map { raw ->
        val label = when (raw) {
            BodyComfortWrite.SHADE_VALUES.first -> closed
            BodyComfortWrite.SHADE_VALUES.last -> open
            else -> "${(raw - 1) * 10}%"
        }
        CarSettingsModeOption(raw, label)
    }
}

@Composable
private fun sunroofPositionOptions(): List<CarSettingsModeOption> =
    shadePositionOptions() + CarSettingsModeOption(
        MbCanKnownVehiclePropertyId.SUNROOF_TILT,
        stringResource(R.string.car_settings_windows_tilt),
    )

@Composable
private fun windowCommandOptions(android10: Boolean): List<CarSettingsModeOption> {
    if (android10) {
        return listOf(
            CarSettingsModeOption(
                MbCanKnownVehiclePropertyId.WINDOW_A10_CLOSE,
                stringResource(R.string.car_settings_windows_close),
            ),
            CarSettingsModeOption(
                MbCanKnownVehiclePropertyId.WINDOW_A10_OPEN,
                stringResource(R.string.car_settings_windows_open_cmd),
            ),
            CarSettingsModeOption(
                MbCanKnownVehiclePropertyId.WINDOW_A10_VENT,
                stringResource(R.string.car_settings_windows_vent),
            ),
        )
    }
    return listOf(
        CarSettingsModeOption(0, stringResource(R.string.car_settings_windows_closed_percent)),
        CarSettingsModeOption(
            BodyComfortDomain.WINDOW_A9_VENT_PERCENT,
            stringResource(R.string.car_settings_windows_vent_percent),
        ),
        CarSettingsModeOption(
            BodyComfortDomain.WINDOW_A9_COMFORT_OPEN_PERCENT,
            "80%",
        ),
        CarSettingsModeOption(100, stringResource(R.string.car_settings_windows_open_percent)),
    )
}

@Composable
private fun shadeRoofStatusText(raw: Int?): String =
    if (BodyComfortDomain.shadeRoofTilted(raw)) {
        stringResource(R.string.car_settings_windows_status_tilt)
    } else {
        raw?.takeIf { it in 0..100 }?.let { "$it%" }
            ?: stringResource(R.string.car_settings_windows_status_unknown)
    }

@Composable
private fun windowStatusText(raw: Int?, android10: Boolean): String = windowStatusText(
    raw,
    stringResource(R.string.car_settings_windows_status_unknown),
    stringResource(R.string.car_settings_windows_status_between),
    stringResource(R.string.car_settings_windows_status_closed),
    stringResource(R.string.car_settings_windows_status_open),
    android10,
)

private fun windowStatusText(
    raw: Int?,
    unknown: String,
    between: String,
    closedA10: String,
    openA10: String,
    android10: Boolean,
): String {
    if (android10) {
        return when {
            raw == 1 -> closedA10
            raw != null && raw in BodyComfortDomain.WINDOW_A10_STATUS_RANGE -> openA10
            else -> unknown
        }
    }
    return when {
        raw == BodyComfortDomain.WINDOW_RAW_BETWEEN_STOPS -> between
        raw != null && raw in 0..100 -> "$raw%"
        else -> unknown
    }
}

@Composable
private fun windowsRowTitle(title: String, status: String): String =
    stringResource(R.string.car_settings_windows_row_with_status, title, status)

@Composable
private fun CarSettingsWindowsSection(
    mbCanOk: Boolean,
    android10: Boolean,
    onSetProperty: (Int, Int) -> Unit,
) {
    val raw by UniversalCanRepository.bodyComfortRaw.collectAsStateWithLifecycle()

    var lastShade by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastRoof by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastAllWindows by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastFl by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastFr by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastRl by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastRr by rememberSaveable { mutableStateOf<Int?>(null) }

    val shadeOptions = shadePositionOptions()
    val roofOptions = sunroofPositionOptions()
    val windowOptions = windowCommandOptions(android10)
    val unknownStatus = stringResource(R.string.car_settings_windows_status_unknown)
    val betweenStatus = stringResource(R.string.car_settings_windows_status_between)
    val closedStatusA10 = stringResource(R.string.car_settings_windows_status_closed)
    val openStatusA10 = stringResource(R.string.car_settings_windows_status_open)

    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_sunshade_title),
            shadeRoofStatusText(raw.sunshade),
        ),
        options = shadeOptions,
        selectedRawValues = BodyComfortDomain.selectedShadeRoofWriteValues(
            raw.sunshade,
            lastShade,
            allowTilt = false,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastShade = value
            onSetProperty(MbCanKnownVehiclePropertyId.SUNSHADE_POS, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_sunroof_title),
            shadeRoofStatusText(raw.sunroof),
        ),
        options = roofOptions,
        selectedRawValues = BodyComfortDomain.selectedShadeRoofWriteValues(
            raw.sunroof,
            lastRoof,
            allowTilt = true,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastRoof = value
            onSetProperty(MbCanKnownVehiclePropertyId.SUNROOF_CONTROL, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_all_title),
            listOf(raw.windowFl, raw.windowFr, raw.windowRl, raw.windowRr)
                .joinToString(" / ") {
                    windowStatusText(it, unknownStatus, betweenStatus, closedStatusA10, openStatusA10, android10)
                },
        ),
        options = windowOptions,
        selectedRawValue = lastAllWindows,
        enabled = mbCanOk,
        onValueChange = { value ->
            lastAllWindows = value
            onSetProperty(MbCanKnownVehiclePropertyId.WINDOW_POS, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_fl_title),
            windowStatusText(raw.windowFl, android10),
        ),
        options = windowOptions,
        selectedRawValues = BodyComfortDomain.selectedWindowWriteValues(
            raw.windowFl,
            lastFl,
            android10,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastFl = value
            onSetProperty(MbCanKnownVehiclePropertyId.WINDOW_FL_POS, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_fr_title),
            windowStatusText(raw.windowFr, android10),
        ),
        options = windowOptions,
        selectedRawValues = BodyComfortDomain.selectedWindowWriteValues(
            raw.windowFr,
            lastFr,
            android10,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastFr = value
            onSetProperty(MbCanKnownVehiclePropertyId.WINDOW_FR_POS, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_rl_title),
            windowStatusText(raw.windowRl, android10),
        ),
        options = windowOptions,
        selectedRawValues = BodyComfortDomain.selectedWindowWriteValues(
            raw.windowRl,
            lastRl,
            android10,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastRl = value
            onSetProperty(MbCanKnownVehiclePropertyId.WINDOW_RL_POS, value)
        },
    )
    CarSettingsModeButtonsRow(
        text = windowsRowTitle(
            stringResource(R.string.car_settings_windows_rr_title),
            windowStatusText(raw.windowRr, android10),
        ),
        options = windowOptions,
        selectedRawValues = BodyComfortDomain.selectedWindowWriteValues(
            raw.windowRr,
            lastRr,
            android10,
        ),
        enabled = mbCanOk,
        onValueChange = { value ->
            lastRr = value
            onSetProperty(MbCanKnownVehiclePropertyId.WINDOW_RR_POS, value)
        },
    )
}

@Composable
private fun CarSettingsHudSection(
    mbCanOk: Boolean,
    onSetProperty: (Int, Int) -> Unit,
    onToggleProperty: (Int) -> Unit,
) {
    val context = LocalContext.current
    val huBrightness by HeadUnitBrightnessRepository.brightnessUiLevel.collectAsStateWithLifecycle()
    val huAutoBrightness by HeadUnitBrightnessRepository.autoBrightness.collectAsStateWithLifecycle()
    val huTheme by HeadUnitDayNightRepository.modeState.collectAsStateWithLifecycle()
    val canWriteSecure =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
    // Theme uses Settings.Global / Launcher — do not gate on Adayo brightness bind.
    val canWriteHuTheme = canWriteSecure
    // A9 brightness needs WRITE_SETTINGS (+ secure for auto); A10 needs Adayo settings service.
    val canWriteHuBrightness = HeadUnitBrightnessRepository.canWrite(context)
    DisposableEffect(context) {
        HeadUnitBrightnessRepository.startObserving(context)
        HeadUnitDayNightRepository.startObserving(context)
        onDispose {
            HeadUnitBrightnessRepository.stopObserving(context)
            HeadUnitDayNightRepository.stopObserving(context)
        }
    }
    val hudSwitch by UniversalCanRepository.hudSwitchState.collectAsStateWithLifecycle()
    val hudHeight by UniversalCanRepository.hudHeight.collectAsStateWithLifecycle()
    val hudBrightness by UniversalCanRepository.hudBrightness.collectAsStateWithLifecycle()
    val hudDisplayMode by UniversalCanRepository.hudDisplayMode.collectAsStateWithLifecycle()
    val autoBrightness by UniversalCanRepository.hudAutoBrightnessState.collectAsStateWithLifecycle()
    val icmBrightnessMode by UniversalCanRepository.icmBrightnessMode.collectAsStateWithLifecycle()
    val icmManualBrightness by UniversalCanRepository.icmManualBrightness.collectAsStateWithLifecycle()
    val overspeedKmh by UniversalCanRepository.overspeedAlarmKmh.collectAsStateWithLifecycle()

    SettingSwitch(
        isChecked = huAutoBrightness == true,
        onCheckedChange = { HeadUnitBrightnessRepository.writeAutoBrightness(context, it) },
        text = stringResource(R.string.car_settings_hu_screen_auto_brightness_title),
        description = stringResource(R.string.car_settings_hu_permission_desc),
        enabled = canWriteHuBrightness,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_hu_screen_brightness_title),
        options = hudLevelOptions,
        selectedRawValue = huBrightness,
        enabled = canWriteHuBrightness && huAutoBrightness != true,
        onValueChange = { HeadUnitBrightnessRepository.writeBrightnessUiLevel(context, it) },
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_hu_theme_title),
        options = listOf(
            CarSettingsModeOption(HeadUnitDayNightRepository.NIGHT_MODE_LIGHT_MANUAL, stringResource(R.string.car_settings_theme_light)),
            CarSettingsModeOption(HeadUnitDayNightRepository.NIGHT_MODE_DARK_MANUAL, stringResource(R.string.car_settings_theme_dark)),
            CarSettingsModeOption(HeadUnitDayNightRepository.NIGHT_MODE_AUTO, stringResource(R.string.car_settings_theme_auto)),
        ),
        selectedRawValue = when (huTheme) {
            HeadUnitDayNightRepository.Mode.LightManual -> HeadUnitDayNightRepository.NIGHT_MODE_LIGHT_MANUAL
            HeadUnitDayNightRepository.Mode.DarkManual -> HeadUnitDayNightRepository.NIGHT_MODE_DARK_MANUAL
            HeadUnitDayNightRepository.Mode.LightAuto,
            HeadUnitDayNightRepository.Mode.DarkAuto -> HeadUnitDayNightRepository.NIGHT_MODE_AUTO
            null -> null
        },
        enabled = canWriteHuTheme,
        onValueChange = { value ->
            if (value == HeadUnitDayNightRepository.NIGHT_MODE_AUTO) {
                HeadUnitDayNightRepository.enableAutoMode(context)
            } else {
                HeadUnitDayNightRepository.writeAutoMode(context, value)
            }
        },
    )
    SettingSwitch(
        isChecked = hudSwitch is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HUD_SWITCH) },
        text = stringResource(R.string.car_settings_hud_switch_title),
        description = stringResource(R.string.car_settings_hud_switch_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(stringResource(R.string.car_settings_hud_height_title), hudLevelOptions, hudHeight, mbCanOk) {
        onSetProperty(MbCanKnownVehiclePropertyId.HUD_HEIGHT, it)
    }
    CarSettingsModeButtonsRow(stringResource(R.string.car_settings_hud_brightness_title), hudLevelOptions, hudBrightness, mbCanOk) {
        onSetProperty(MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS, it)
    }
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_hud_display_mode_title),
        options = hudDisplayModeOptions(),
        selectedRawValue = hudDisplayMode,
        enabled = mbCanOk,
        onValueChange = { onSetProperty(MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE, it) },
    )
    SettingSwitch(
        isChecked = autoBrightness is MbCanBinaryState.On,
        onCheckedChange = { onToggleProperty(MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS) },
        text = stringResource(R.string.car_settings_hud_auto_brightness_title),
        description = stringResource(R.string.car_settings_hud_auto_brightness_desc),
        enabled = mbCanOk,
    )
    SettingSwitch(
        isChecked = icmBrightnessMode == 0,
        onCheckedChange = { automatic ->
            onSetProperty(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE, if (automatic) 0 else 1)
        },
        text = stringResource(R.string.car_settings_icm_auto_brightness_title),
        description = stringResource(R.string.car_settings_icm_auto_brightness_desc),
        enabled = mbCanOk,
    )
    CarSettingsModeButtonsRow(
        text = stringResource(R.string.car_settings_icm_manual_brightness_title),
        options = hudLevelOptions,
        selectedRawValue = icmManualBrightness,
        enabled = mbCanOk && icmBrightnessMode != 0,
    ) {
        onSetProperty(MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL, it)
    }
    CarSettingsModeButtonsRow(stringResource(R.string.car_settings_overspeed_alarm_title), overspeedAlarmOptions, overspeedKmh, mbCanOk) {
        CarSettingsHudDomain.encodeOverspeedKmh(it)?.let { raw ->
            onSetProperty(MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET, raw)
        }
    }
}

@Composable
private fun CarSettingsValueSliderRow(
    text: String,
    value: Int,
    valueText: String,
    minValue: Int,
    maxValue: Int,
    enabled: Boolean,
    onValueChangeFinished: (Int) -> Unit,
) {
    val safeMin = minOf(minValue, maxValue)
    val safeMax = maxOf(minValue, maxValue)
    val steps = (safeMax - safeMin - 1).coerceAtLeast(0)
    var dragging by remember { mutableStateOf<Int?>(null) }
    val shown = dragging ?: value.coerceIn(safeMin, safeMax)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(0.35f),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = if (dragging != null) dragging.toString() else valueText,
            modifier = Modifier.widthIn(min = 36.dp),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Slider(
            value = shown.toFloat(),
            onValueChange = { raw ->
                dragging = raw.roundToInt().coerceIn(safeMin, safeMax)
            },
            onValueChangeFinished = {
                val picked = dragging ?: return@Slider
                dragging = null
                onValueChangeFinished(picked)
            },
            valueRange = safeMin.toFloat()..safeMax.toFloat(),
            steps = steps,
            enabled = enabled,
            modifier = Modifier.weight(0.65f),
        )
    }
}

@Composable
private fun CarSettingsModeButtonsRow(
    text: String,
    options: List<CarSettingsModeOption>,
    selectedRawValue: Int?,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) = CarSettingsModeButtonsRow(
    text = text,
    options = options,
    selectedRawValues = setOfNotNull(selectedRawValue),
    enabled = enabled,
    onValueChange = onValueChange,
)

@Composable
private fun CarSettingsModeButtonsRow(
    text: String,
    options: List<CarSettingsModeOption>,
    selectedRawValues: Set<Int>,
    enabled: Boolean,
    onValueChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(0.35f),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .weight(0.65f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                ModeButton(
                    text = option.label,
                    isSelected = option.rawValue in selectedRawValues,
                    onClick = { onValueChange(option.rawValue) },
                    enabled = enabled,
                )
            }
        }
    }
}
