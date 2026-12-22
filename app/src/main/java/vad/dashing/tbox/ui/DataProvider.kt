package vad.dashing.tbox.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.RememberObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.AVERAGE_FUEL_CONSUMPTION_WIDGET_DATA_KEY
import vad.dashing.tbox.CPU_USAGE_WIDGET_DATA_KEY
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.FREE_RAM_PERCENT_WIDGET_DATA_KEY
import vad.dashing.tbox.HU_CPU_TEMPERATURE_WIDGET_DATA_KEY
import vad.dashing.tbox.HU_GPU_TEMPERATURE_WIDGET_DATA_KEY
import vad.dashing.tbox.HU_SOC_TEMPERATURE_WIDGET_DATA_KEY
import vad.dashing.tbox.FRM_DX_TAR_OBJ_WIDGET_DATA_KEY
import vad.dashing.tbox.FUEL_LITERS_DISPLAY_TO_FULL
import vad.dashing.tbox.GAS_BRAKE_WIDGET_DATA_KEY
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.wifimodem.netStatusLabel
import vad.dashing.tbox.wifimodem.regStatusLabel
import vad.dashing.tbox.wifimodem.simStatusLabel
import vad.dashing.tbox.createDateTimeWidgetDateFormat
import vad.dashing.tbox.fuelLitersForDisplay
import vad.dashing.tbox.esp.ESP_BLE_RELAY_UNSET_VALUE_KEY
import vad.dashing.tbox.esp.ESP_BLE_RELAY_WIDGET_DATA_KEY
import vad.dashing.tbox.esp.EspBleRelayChannel
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.mbcan.HuMcuBoardVoltage
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.trip.TripRepository
import vad.dashing.tbox.seatModeToString
import vad.dashing.tbox.utils.GEARBOX_MODE_CURRENT_GEAR_DATA_KEY
import vad.dashing.tbox.utils.SystemMetricsReader
import vad.dashing.tbox.utils.formatGearBoxModeWithCurrentGear
import vad.dashing.tbox.valueToString
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface DataProvider {
    fun getValueFlow(
        key: String,
        accuracy: Int? = null,
        dateTimeFormat: String = "",
    ): StateFlow<String>
}

/** Keys for composite tiles only — same CAN data as public keys, different default decimal places. */
object DashboardCompositeTileFlowKeys {
    const val ENGINE_TEMP_VOLTAGE_ENGINE = "engineTemperature_voltageEngineTile"
    const val ENGINE_TEMP_VOLTAGE_ENGINE_CAN = "engineTemperature_voltageEngineTile_can"
    const val GEARBOX_OIL_TEMP_GEAR_TILE = "gearBoxOilTemperature_gearBoxTile"
    const val WHEEL1_PRESSURE_WHEELS_TILE = "wheel1Pressure_wheelsTile"
    const val WHEEL2_PRESSURE_WHEELS_TILE = "wheel2Pressure_wheelsTile"
    const val WHEEL3_PRESSURE_WHEELS_TILE = "wheel3Pressure_wheelsTile"
    const val WHEEL4_PRESSURE_WHEELS_TILE = "wheel4Pressure_wheelsTile"
    const val WHEEL1_PRESSURE_WHEELS_TILE_CAN = "wheel1Pressure_wheelsTile_can"
    const val WHEEL2_PRESSURE_WHEELS_TILE_CAN = "wheel2Pressure_wheelsTile_can"
    const val WHEEL3_PRESSURE_WHEELS_TILE_CAN = "wheel3Pressure_wheelsTile_can"
    const val WHEEL4_PRESSURE_WHEELS_TILE_CAN = "wheel4Pressure_wheelsTile_can"
}

const val VOLTAGE_CAN_FLOW_KEY = "voltage_can"
const val ENGINE_RPM_CAN_FLOW_KEY = "engineRPM_can"
const val ENGINE_TEMPERATURE_CAN_FLOW_KEY = "engineTemperature_can"
const val CAR_SPEED_CAN_FLOW_KEY = "carSpeed_can"
const val GEAR_BOX_MODE_CAN_FLOW_KEY = "gearBoxMode_can"
const val GEAR_BOX_CURRENT_GEAR_CAN_FLOW_KEY = "gearBoxCurrentGear_can"
const val GEAR_BOX_PREPARED_GEAR_CAN_FLOW_KEY = "gearBoxPreparedGear_can"
const val ODOMETER_CAN_FLOW_KEY = "odometer_can"
const val FUEL_LEVEL_PERCENTAGE_CAN_FLOW_KEY = "fuelLevelPercentage_can"
const val OUTSIDE_TEMPERATURE_CAN_FLOW_KEY = "outsideTemperature_can"
const val CURRENT_FUEL_CONSUMPTION_CAN_FLOW_KEY = "currentFuelConsumption_can"
const val AVERAGE_FUEL_CONSUMPTION_CAN_FLOW_KEY = "averageFuelConsumption_can"
const val AVERAGE_FUEL_CONSUMPTION_CURRENT_TRIP_FLOW_KEY = "averageFuelConsumption_currentTrip"
const val AVERAGE_FUEL_CONSUMPTION_DAILY_TRIP_FLOW_KEY = "averageFuelConsumption_dailyTrip"
/** Calibrated liters to fill: [fuelLitersForDisplay] with [FUEL_LITERS_DISPLAY_TO_FULL]. */
const val FUEL_LEVEL_LITERS_TO_FULL_FLOW_KEY = "fuelLevelLiters_toFull"
/** Temperature-corrected liters to fill. */
const val FUEL_LEVEL_LITERS_ACTUAL_TO_FULL_FLOW_KEY = "fuelLevelLitersActual_toFull"
const val DISTANCE_TO_NEXT_MAINTENANCE_CAN_FLOW_KEY = "distanceToNextMaintenance_can"
const val DISTANCE_TO_FUEL_EMPTY_CAN_FLOW_KEY = "distanceToFuelEmpty_can"
const val INSIDE_AIR_QUALITY_CAN_FLOW_KEY = "insideAirQuality_can"
const val OUTSIDE_AIR_QUALITY_CAN_FLOW_KEY = "outsideAirQuality_can"
const val STEER_ANGLE_CAN_FLOW_KEY = "steerAngle_can"
const val STEER_SPEED_CAN_FLOW_KEY = "steerSpeed_can"
const val WHEEL1_PRESSURE_CAN_FLOW_KEY = "wheel1Pressure_can"
const val WHEEL2_PRESSURE_CAN_FLOW_KEY = "wheel2Pressure_can"
const val WHEEL3_PRESSURE_CAN_FLOW_KEY = "wheel3Pressure_can"
const val WHEEL4_PRESSURE_CAN_FLOW_KEY = "wheel4Pressure_can"
const val WHEEL1_TEMPERATURE_CAN_FLOW_KEY = "wheel1Temperature_can"
const val WHEEL2_TEMPERATURE_CAN_FLOW_KEY = "wheel2Temperature_can"
const val WHEEL3_TEMPERATURE_CAN_FLOW_KEY = "wheel3Temperature_can"
const val WHEEL4_TEMPERATURE_CAN_FLOW_KEY = "wheel4Temperature_can"

private data class ValueFlowCacheKey(
    val key: String,
    val accuracy: Int?,
    val dateTimeFormat: String,
)

class TboxDataProvider(
    private val viewModel: TboxViewModel,
    private val canViewModel: CanDataViewModel,
    private val appDataViewModel: AppDataViewModel,
    private val settingsViewModel: SettingsViewModel,
    private val context: Context,
) : DataProvider, RememberObserver {
    /**
     * Owns the `stateIn` sharing coroutines of this instance. They never complete on their own,
     * so in a ViewModel scope every disposed panel would stay in memory.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val flowCache = mutableMapOf<ValueFlowCacheKey, StateFlow<String>>()
    private val yesLabel = context.getString(R.string.value_yes)
    private val noLabel = context.getString(R.string.value_no)
    private val switchingLabel = context.getString(R.string.value_switching)
    private val blockedLabel = context.getString(R.string.value_blocked)
    private val unblockedLabel = context.getString(R.string.value_unblocked)
    private val restartFlow = MutableStateFlow(context.getString(R.string.tbox_short)).asStateFlow()
    private val emptyFlow = MutableStateFlow("").asStateFlow()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    /**
     * BLE relay tile text for one board id and channel bit.
     * A blank id asks the user to pick a board. A missing mask stays "—" until a relayDev report.
     */
    private fun bleRelayStateText(id: String, channel: Int): StateFlow<String> {
        val relayId = EspBleRelayIds.normalize(id)
        if (relayId.isEmpty() || !EspBleRelayChannel.inRange(channel)) {
            return MutableStateFlow(context.getString(R.string.widget_esp_ble_relay_choose)).asStateFlow()
        }
        return combine(
            EspCompanionRepository.bleRelayMasks,
            EspCompanionRepository.bleRelays,
        ) { masks, relays ->
            val paired = relays.any { EspBleRelayIds.normalize(it.id) == relayId }
            if (!paired) return@combine context.getString(R.string.esp_ble_relay_missing)
            val mask = masks[relayId] ?: return@combine "—"
            valueToString(
                EspBleRelayChannel.isClosed(mask, channel),
                booleanTrue = yesLabel,
                booleanFalse = noLabel,
            )
        }.distinctUntilChanged().stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "—",
        )
    }
    private val localTimeFlow = flow {
        val formatter = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())
        while (true) {
            emit(formatter.format(Date()))
            delay(1000)
        }
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date())
    )
    private val localDateFlow = flow {
        val formatter = DateFormat.getDateInstance(DateFormat.SHORT, Locale.getDefault())
        while (true) {
            emit(formatter.format(Date()))
            delay(1000)
        }
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DateFormat.getDateInstance(DateFormat.SHORT, Locale.getDefault()).format(Date())
    )

    override fun onRemembered() = Unit

    override fun onForgotten() {
        scope.cancel()
    }

    override fun onAbandoned() {
        scope.cancel()
    }

    override fun getValueFlow(
        key: String,
        accuracy: Int?,
        dateTimeFormat: String,
    ): StateFlow<String> {
        val cacheKey = ValueFlowCacheKey(key, accuracy, dateTimeFormat.trim())
        return flowCache.getOrPut(cacheKey) {
            createFlowForKey(key, accuracy, dateTimeFormat)
        }
    }

    private fun effectiveDecimalPlaces(defaultDigits: Int, accuracy: Int?): Int =
        if (accuracy != null && accuracy >= 0) accuracy else defaultDigits

    private fun createFlowForKey(key: String, accuracy: Int?, dateTimeFormat: String): StateFlow<String> {
        fun eff(defaultDigits: Int) = effectiveDecimalPlaces(defaultDigits, accuracy)
        if (key == ESP_BLE_RELAY_UNSET_VALUE_KEY) {
            return MutableStateFlow(context.getString(R.string.widget_esp_ble_relay_choose)).asStateFlow()
        }
        if (key.startsWith("espBleRelayId:")) {
            val parts = key.removePrefix("espBleRelayId:").split(':')
            val id = parts.getOrNull(0).orEmpty()
            val channel = parts.getOrNull(1)?.toIntOrNull() ?: return emptyFlow
            return bleRelayStateText(id, channel)
        }
        return when (key) {
            "voltage" -> combine(canViewModel.voltage, HuMcuBoardVoltage.state) { fromTbox, fromHeadUnit ->
                valueToString(fromTbox ?: fromHeadUnit, eff(1))
            }.mapState { it }
            VOLTAGE_CAN_FLOW_KEY -> HuMcuBoardVoltage.state.mapState { valueToString(it, eff(1)) }
            "steerAngle" -> canViewModel.steerAngle.mapState { valueToString(it, eff(1)) }
            STEER_ANGLE_CAN_FLOW_KEY ->
                UniversalCanRepository.steerAngleState.mapState { valueToString(it, eff(1)) }
            "steerSpeed" -> canViewModel.steerSpeed.mapState { valueToString(it, eff(1)) }
            STEER_SPEED_CAN_FLOW_KEY ->
                UniversalCanRepository.steerSpeedState.mapState { valueToString(it, eff(1)) }
            "engineRPM" -> canViewModel.engineRPM.mapState { valueToString(it, eff(1)) }
            ENGINE_RPM_CAN_FLOW_KEY -> UniversalCanRepository.engineRpmState.mapState { valueToString(it, eff(1)) }
            "param1" -> canViewModel.param1.mapState { valueToString(it, eff(1)) }
            "param2" -> canViewModel.param2.mapState { valueToString(it, eff(1)) }
            "param3" -> canViewModel.param3.mapState { valueToString(it, eff(1)) }
            "param4" -> canViewModel.param4.mapState { valueToString(it, eff(1)) }
            "param5" -> canViewModel.param5.mapState { valueToString(it, eff(1)) }
            "carSpeed" -> canViewModel.carSpeed.mapState { valueToString(it, eff(1)) }
            CAR_SPEED_CAN_FLOW_KEY -> UniversalCanRepository.carSpeedState.mapState { valueToString(it, eff(1)) }
            "carSpeedAccurate" -> canViewModel.carSpeedAccurate.mapState { valueToString(it, eff(1)) }
            GAS_BRAKE_WIDGET_DATA_KEY -> UniversalCanRepository.gasPedalPercentState.mapState {
                valueToString(it, eff(0), default = "-")
            }
            "wheel1Speed" -> canViewModel.wheelsSpeed.mapState { valueToString(it.wheel1, eff(1)) }
            "wheel2Speed" -> canViewModel.wheelsSpeed.mapState { valueToString(it.wheel2, eff(1)) }
            "wheel3Speed" -> canViewModel.wheelsSpeed.mapState { valueToString(it.wheel3, eff(1)) }
            "wheel4Speed" -> canViewModel.wheelsSpeed.mapState { valueToString(it.wheel4, eff(1)) }
            "wheel1Pressure" -> canViewModel.wheelsPressure.mapState { valueToString(it.wheel1, eff(2)) }
            "wheel2Pressure" -> canViewModel.wheelsPressure.mapState { valueToString(it.wheel2, eff(2)) }
            "wheel3Pressure" -> canViewModel.wheelsPressure.mapState { valueToString(it.wheel3, eff(2)) }
            "wheel4Pressure" -> canViewModel.wheelsPressure.mapState { valueToString(it.wheel4, eff(2)) }
            WHEEL1_PRESSURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel1, eff(2)) }
            WHEEL2_PRESSURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel2, eff(2)) }
            WHEEL3_PRESSURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel3, eff(2)) }
            WHEEL4_PRESSURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel4, eff(2)) }
            // Composite wheels tiles historically formatted pressure with 1 decimal (not 2 like solo keys).
            DashboardCompositeTileFlowKeys.WHEEL1_PRESSURE_WHEELS_TILE -> canViewModel.wheelsPressure.mapState {
                valueToString(it.wheel1, eff(1))
            }
            DashboardCompositeTileFlowKeys.WHEEL2_PRESSURE_WHEELS_TILE -> canViewModel.wheelsPressure.mapState {
                valueToString(it.wheel2, eff(1))
            }
            DashboardCompositeTileFlowKeys.WHEEL3_PRESSURE_WHEELS_TILE -> canViewModel.wheelsPressure.mapState {
                valueToString(it.wheel3, eff(1))
            }
            DashboardCompositeTileFlowKeys.WHEEL4_PRESSURE_WHEELS_TILE -> canViewModel.wheelsPressure.mapState {
                valueToString(it.wheel4, eff(1))
            }
            DashboardCompositeTileFlowKeys.WHEEL1_PRESSURE_WHEELS_TILE_CAN ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel1, eff(1)) }
            DashboardCompositeTileFlowKeys.WHEEL2_PRESSURE_WHEELS_TILE_CAN ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel2, eff(1)) }
            DashboardCompositeTileFlowKeys.WHEEL3_PRESSURE_WHEELS_TILE_CAN ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel3, eff(1)) }
            DashboardCompositeTileFlowKeys.WHEEL4_PRESSURE_WHEELS_TILE_CAN ->
                UniversalCanRepository.wheelsPressureState.mapState { valueToString(it.wheel4, eff(1)) }
            "wheel1Temperature" -> canViewModel.wheelsTemperature.mapState {
                valueToString(it.wheel1, eff(0))
            }
            "wheel2Temperature" -> canViewModel.wheelsTemperature.mapState {
                valueToString(it.wheel2, eff(0))
            }
            "wheel3Temperature" -> canViewModel.wheelsTemperature.mapState {
                valueToString(it.wheel3, eff(0))
            }
            "wheel4Temperature" -> canViewModel.wheelsTemperature.mapState {
                valueToString(it.wheel4, eff(0))
            }
            WHEEL1_TEMPERATURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsTemperatureState.mapState { valueToString(it.wheel1, eff(0)) }
            WHEEL2_TEMPERATURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsTemperatureState.mapState { valueToString(it.wheel2, eff(0)) }
            WHEEL3_TEMPERATURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsTemperatureState.mapState { valueToString(it.wheel3, eff(0)) }
            WHEEL4_TEMPERATURE_CAN_FLOW_KEY ->
                UniversalCanRepository.wheelsTemperatureState.mapState { valueToString(it.wheel4, eff(0)) }
            "cruiseSetSpeed" -> canViewModel.cruiseSetSpeed.mapState { valueToString(it, eff(1)) }
            "odometer" -> canViewModel.odometer.mapState { valueToString(it, eff(1)) }
            ODOMETER_CAN_FLOW_KEY -> UniversalCanRepository.odometerKmState.mapState { valueToString(it, eff(1)) }
            "distanceToNextMaintenance" -> canViewModel.distanceToNextMaintenance.mapState {
                valueToString(it, eff(1))
            }
            DISTANCE_TO_NEXT_MAINTENANCE_CAN_FLOW_KEY ->
                UniversalCanRepository.distanceToNextMaintenanceKmState.mapState {
                    valueToString(it, eff(1))
                }
            "distanceToFuelEmpty" -> canViewModel.distanceToFuelEmpty.mapState { valueToString(it, eff(1)) }
            DISTANCE_TO_FUEL_EMPTY_CAN_FLOW_KEY ->
                UniversalCanRepository.distanceToFuelEmptyKmState.mapState { valueToString(it, eff(1)) }
            "breakingForce" -> canViewModel.breakingForce.mapState { valueToString(it, eff(1)) }
            "fuelLevelPercentage" -> canViewModel.fuelLevelPercentage.mapState { valueToString(it, eff(1)) }
            FUEL_LEVEL_PERCENTAGE_CAN_FLOW_KEY ->
                UniversalCanRepository.fuelLevelPercentState.mapState { valueToString(it, eff(1)) }
            "fuelLevelPercentageFiltered" -> canViewModel.fuelLevelPercentageFiltered.mapState {
                valueToString(it, eff(1))
            }
            "fuelLevelLiters" -> canViewModel.fuelLevelCalibratedLiters.mapState { valueToString(it, eff(1)) }
            "fuelLevelLitersActual" -> canViewModel.fuelLevelCalibratedLitersActual.mapState {
                valueToString(it, eff(1))
            }
            FUEL_LEVEL_LITERS_TO_FULL_FLOW_KEY -> combine(
                canViewModel.fuelLevelCalibratedLiters,
                settingsViewModel.fuelTankLiters,
            ) { liters, tank ->
                valueToString(
                    fuelLitersForDisplay(liters, tank, FUEL_LITERS_DISPLAY_TO_FULL),
                    eff(1),
                )
            }.distinctUntilChanged().stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = "",
            )
            FUEL_LEVEL_LITERS_ACTUAL_TO_FULL_FLOW_KEY -> combine(
                canViewModel.fuelLevelCalibratedLitersActual,
                settingsViewModel.fuelTankLiters,
            ) { liters, tank ->
                valueToString(
                    fuelLitersForDisplay(liters, tank, FUEL_LITERS_DISPLAY_TO_FULL),
                    eff(1),
                )
            }.distinctUntilChanged().stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = "",
            )
            "currentFuelConsumption" -> canViewModel.currentFuelConsumption.mapState {
                valueToString(it, eff(1))
            }
            CURRENT_FUEL_CONSUMPTION_CAN_FLOW_KEY ->
                UniversalCanRepository.currentFuelConsumptionState.mapState {
                    valueToString(it, eff(1))
                }
            AVERAGE_FUEL_CONSUMPTION_WIDGET_DATA_KEY,
            AVERAGE_FUEL_CONSUMPTION_CAN_FLOW_KEY ->
                UniversalCanRepository.averageFuelConsumptionState.mapState {
                    valueToString(it, eff(1))
                }
            AVERAGE_FUEL_CONSUMPTION_CURRENT_TRIP_FLOW_KEY ->
                combine(appDataViewModel.activeTrip, appDataViewModel.trips) { active, trips ->
                    val trip = active ?: TripRepository.latestFinishedTrip(trips)
                    valueToString(
                        trip?.let { TripRepository.averageFuelConsumptionLitersPer100Km(it) },
                        eff(1),
                    )
                }.distinctUntilChanged().stateIn(
                    scope = scope,
                    started = SharingStarted.WhileSubscribed(5000),
                    initialValue = "",
                )
            AVERAGE_FUEL_CONSUMPTION_DAILY_TRIP_FLOW_KEY ->
                appDataViewModel.trips.mapState { trips ->
                    val trip = trips.firstOrNull { it.isPersistent }
                    valueToString(
                        trip?.let { TripRepository.averageFuelConsumptionLitersPer100Km(it) },
                        eff(1),
                    )
                }
            "engineTemperature" -> canViewModel.engineTemperature.mapState { valueToString(it, eff(1)) }
            ENGINE_TEMPERATURE_CAN_FLOW_KEY -> UniversalCanRepository.engineTemperatureState.mapState {
                valueToString(it, eff(1))
            }
            // Voltage+engine composite used integer °C for engine line when accuracy is default.
            DashboardCompositeTileFlowKeys.ENGINE_TEMP_VOLTAGE_ENGINE -> canViewModel.engineTemperature.mapState {
                valueToString(it, eff(0))
            }
            DashboardCompositeTileFlowKeys.ENGINE_TEMP_VOLTAGE_ENGINE_CAN ->
                UniversalCanRepository.engineTemperatureState.mapState { valueToString(it, eff(0)) }
            "gearBoxOilTemperature" -> canViewModel.gearBoxOilTemperature.mapState {
                valueToString(it, eff(1))
            }
            // Gearbox composite used integer °C for oil temperature when accuracy is default.
            DashboardCompositeTileFlowKeys.GEARBOX_OIL_TEMP_GEAR_TILE -> canViewModel.gearBoxOilTemperature.mapState {
                valueToString(it, eff(0))
            }
            "gearBoxCurrentGear" -> canViewModel.gearBoxCurrentGear.mapState { valueToString(it, eff(1)) }
            GEAR_BOX_CURRENT_GEAR_CAN_FLOW_KEY ->
                UniversalCanRepository.currentGearNumberState.mapState { valueToString(it, eff(1)) }
            "gearBoxPreparedGear" -> canViewModel.gearBoxPreparedGear.mapState { valueToString(it, eff(1)) }
            GEAR_BOX_PREPARED_GEAR_CAN_FLOW_KEY ->
                UniversalCanRepository.targetGearNumberState.mapState { valueToString(it, eff(1)) }
            FRM_DX_TAR_OBJ_WIDGET_DATA_KEY ->
                UniversalCanRepository.frmDxTarObjState.mapState { valueToString(it, eff(1)) }
            "gearBoxChangeGear" -> canViewModel.gearBoxChangeGear.mapState {
                valueToString(it, booleanTrue = switchingLabel, booleanFalse = noLabel)
            }
            "gearBoxMode" -> canViewModel.gearBoxMode
            GEAR_BOX_MODE_CAN_FLOW_KEY ->
                UniversalCanRepository.gearBoxModeState.mapState { it.orEmpty() }
            GEARBOX_MODE_CURRENT_GEAR_DATA_KEY -> combine(
                canViewModel.gearBoxMode,
                canViewModel.gearBoxCurrentGear,
            ) { mode, gear ->
                formatGearBoxModeWithCurrentGear(mode, gear)
            }.let { flow ->
                flow.distinctUntilChanged().stateIn(
                    scope = scope,
                    started = SharingStarted.WhileSubscribed(5000),
                    initialValue = "",
                )
            }
            "gearBoxDriveMode" -> canViewModel.gearBoxDriveMode
            "gearBoxWork" -> canViewModel.gearBoxWork
            "frontRightSeatMode" -> canViewModel.frontRightSeatMode.mapState { seatModeToString(context, it) }
            "frontLeftSeatMode" -> canViewModel.frontLeftSeatMode.mapState { seatModeToString(context, it) }
            "signalLevel" -> viewModel.netState.mapState { valueToString(it.signalLevel, eff(1)) }
            "netStatus" -> viewModel.netState.mapState { netStatusLabel(it.netStatus) }
            "regStatus" -> viewModel.netState.mapState { regStatusLabel(it.regStatus) }
            "simStatus" -> viewModel.netState.mapState { simStatusLabel(it.simStatus) }
            "locateStatus" -> viewModel.locValues.mapState {
                valueToString(it.locateStatus, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "isLocValuesTrue" -> viewModel.isLocValuesTrue.mapState {
                valueToString(it, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "gnssSpeed" -> viewModel.locValues.mapState { valueToString(it.speed, eff(1)) }
            "longitude" -> viewModel.locValues.mapState { valueToString(it.longitude, eff(6)) }
            "latitude" -> viewModel.locValues.mapState { valueToString(it.latitude, eff(6)) }
            "altitude" -> viewModel.locValues.mapState { valueToString(it.altitude, eff(2)) }
            "visibleSatellites" -> viewModel.locValues.mapState { valueToString(it.visibleSatellites, eff(1)) }
            "trueDirection" -> viewModel.locValues.mapState { valueToString(it.trueDirection, eff(1)) }
            "locationUpdateTime" -> viewModel.locValues.mapState {
                it.updateTime?.let { updateTime -> timeFormat.format(updateTime) } ?: ""
            }
            "locationRefreshTime" -> viewModel.locationUpdateTime.mapState {
                it?.let { locationUpdateTime -> timeFormat.format(locationUpdateTime) } ?: ""
            }
            "outsideTemperature" -> canViewModel.outsideTemperature.mapState { valueToString(it, eff(1)) }
            OUTSIDE_TEMPERATURE_CAN_FLOW_KEY ->
                UniversalCanRepository.outsideTemperatureState.mapState { valueToString(it, eff(1)) }
            "insideTemperature" -> canViewModel.insideTemperature.mapState { valueToString(it, eff(1)) }
            "outsideAirQuality" -> canViewModel.outsideAirQuality.mapState { valueToString(it, eff(1)) }
            OUTSIDE_AIR_QUALITY_CAN_FLOW_KEY ->
                UniversalCanRepository.outsideAirQualityState.mapState { valueToString(it, eff(1)) }
            "insideAirQuality" -> canViewModel.insideAirQuality.mapState { valueToString(it, eff(1)) }
            INSIDE_AIR_QUALITY_CAN_FLOW_KEY ->
                UniversalCanRepository.insideAirQualityState.mapState { valueToString(it, eff(1)) }
            "isWindowsBlocked" -> canViewModel.isWindowsBlocked.mapState {
                valueToString(it, booleanTrue = blockedLabel, booleanFalse = unblockedLabel)
            }
            "motorHours" -> appDataViewModel.motorHours.mapState { valueToString(it, eff(1)) }
            "motorHoursTrip" -> appDataViewModel.activeTrip.mapState { trip ->
                val hours = trip?.takeIf { it.isCurrentActive }?.engineRunningTimeHours() ?: 0f
                valueToString(hours, eff(1))
            }
            "timeWidget" -> if (dateTimeFormat.isBlank()) {
                localTimeFlow
            } else {
                createDateTimeFlow(key, dateTimeFormat)
            }
            "dateWidget" -> if (dateTimeFormat.isBlank()) {
                localDateFlow
            } else {
                createDateTimeFlow(key, dateTimeFormat)
            }
            CPU_USAGE_WIDGET_DATA_KEY -> createCpuUsageFlow(eff(0))
            FREE_RAM_PERCENT_WIDGET_DATA_KEY -> createFreeRamPercentFlow(eff(0))
            HU_SOC_TEMPERATURE_WIDGET_DATA_KEY -> createThermalTemperatureFlow(
                eff(1),
                SystemMetricsReader::readSocTemperature,
            )
            HU_CPU_TEMPERATURE_WIDGET_DATA_KEY -> createThermalTemperatureFlow(
                eff(1),
                SystemMetricsReader::readCpuTemperature,
            )
            HU_GPU_TEMPERATURE_WIDGET_DATA_KEY -> createThermalTemperatureFlow(
                eff(1),
                SystemMetricsReader::readGpuTemperature,
            )
            "restartTbox" -> restartFlow
            "espConnected" -> vad.dashing.tbox.esp.EspCompanionRepository.connected.mapState {
                valueToString(it, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espGpioIn0" -> vad.dashing.tbox.esp.EspCompanionRepository.gpioMask.mapState {
                valueToString((it and 1) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espGpioIn1" -> vad.dashing.tbox.esp.EspCompanionRepository.gpioMask.mapState {
                valueToString((it and 2) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espGpioIn2" -> vad.dashing.tbox.esp.EspCompanionRepository.gpioMask.mapState {
                valueToString((it and 4) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espGpioIn3" -> vad.dashing.tbox.esp.EspCompanionRepository.gpioMask.mapState {
                valueToString((it and 8) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espRelay0" -> vad.dashing.tbox.esp.EspCompanionRepository.relayMask.mapState {
                valueToString((it and 1) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            "espRelay1" -> vad.dashing.tbox.esp.EspCompanionRepository.relayMask.mapState {
                valueToString((it and 2) != 0, booleanTrue = yesLabel, booleanFalse = noLabel)
            }
            ESP_BLE_RELAY_WIDGET_DATA_KEY, "espBleRelay0", "espBleRelay1" ->
                MutableStateFlow(context.getString(R.string.widget_esp_ble_relay_choose)).asStateFlow()
            else -> emptyFlow
        }
    }

    private fun createDateTimeFlow(key: String, dateTimeFormat: String): StateFlow<String> {
        val formatter = createDateTimeWidgetDateFormat(key, dateTimeFormat, Locale.getDefault())
        return flow {
            while (true) {
                emit(formatter.format(Date()))
                delay(1000)
            }
        }.distinctUntilChanged().stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = formatter.format(Date()),
        )
    }

    private fun createCpuUsageFlow(decimalPlaces: Int): StateFlow<String> {
        return flow {
            var previous: SystemMetricsReader.CpuSnapshot? = null
            while (true) {
                val current = SystemMetricsReader.readCpuSnapshot()
                val usage = if (current != null && previous != null) {
                    SystemMetricsReader.cpuUsagePercent(previous, current)
                } else {
                    null
                }
                if (current != null) {
                    previous = current
                }
                emit(valueToString(usage, decimalPlaces))
                delay(SYSTEM_METRICS_SAMPLE_PERIOD_MS)
            }
        }.distinctUntilChanged().stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "",
        )
    }

    private fun createFreeRamPercentFlow(decimalPlaces: Int): StateFlow<String> {
        val activityManager =
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return flow {
            while (true) {
                val percent = activityManager?.let { SystemMetricsReader.freeRamPercent(it) }
                emit(valueToString(percent, decimalPlaces))
                delay(SYSTEM_METRICS_SAMPLE_PERIOD_MS)
            }
        }.distinctUntilChanged().stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "",
        )
    }

    private fun createThermalTemperatureFlow(
        decimalPlaces: Int,
        readTemperature: () -> Float?,
    ): StateFlow<String> {
        return flow {
            while (true) {
                emit(valueToString(readTemperature(), decimalPlaces))
                delay(SYSTEM_METRICS_SAMPLE_PERIOD_MS)
            }
        }.distinctUntilChanged().stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "",
        )
    }

    private fun <T> Flow<T>.mapState(transform: (T) -> String): StateFlow<String> {
        return this.map { transform(it) }
            .distinctUntilChanged()
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = ""
            )
    }

    private companion object {
        const val SYSTEM_METRICS_SAMPLE_PERIOD_MS = 1000L
    }
}
