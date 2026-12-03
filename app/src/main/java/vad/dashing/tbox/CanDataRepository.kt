package vad.dashing.tbox

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import vad.dashing.tbox.utils.InOutTemperatureNullDebounce


data class Wheels(
    val wheel1: Float? = null,
    val wheel2: Float? = null,
    val wheel3: Float? = null,
    val wheel4: Float? = null,
    val wheel1LastTimeNotNull: Long? = null,
    val wheel2LastTimeNotNull: Long? = null,
    val wheel3LastTimeNotNull: Long? = null,
    val wheel4LastTimeNotNull: Long? = null,
)

data class CanFrame(
    val date: Date,
    val rawValue: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as CanFrame

        if (date != other.date) return false
        if (!rawValue.contentEquals(other.rawValue)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = date.hashCode()
        result = 31 * result + rawValue.contentHashCode()
        return result
    }
}

/**
 * Body / comfort status decoded from the TBox CRT stream (journal 2026-12-01, `CANDIAG_TBOX`).
 * Each field is owned by one CAN id; `null` until that id has been seen.
 *
 * - `0x490`: ambient light mode (0 off / 1 on / 2 forced), brightness 0..4 (= CFG 27 − 1, low nibble),
 *   colour 0..7 (= CFG 28 − 1, high nibble). Journal 2026-12-01: `0x21` green, `0x51` red, `0x41` orange.
 * - `0x392` b2: turn status 0 off / 1 left / 2 right / 3 hazard.
 * - `0x393` b0: ICM alarm lamp bitmask (not the mbcan `nICM_7_InfoDisplay` value): `0x10` = EPB applied
 *   (level, held while the brake is on), `0x20` = one-frame release flag; [epbApplied] keeps the last
 *   decoded state on frames that carry neither bit.
 * - `0x4F0` b0: EPB **actuator process** (not level): `0x28` applying, `0x27` releasing, else idle.
 *   Level stays on [epbApplied] from `0x393`.
 * - `0x52F` b0: high nibble is the fan request. Journal 2026-12-01: `0x47/57/67/77/17` →
 *   manual levels 4/5/6/7/1 (same as CFG 38). `0xF` is auto-on: the byte carries no blower
 *   speed, so [hvacFanSpeed] is cleared and [hvacFanAuto] is set; the previous manual level
 *   is not held. Low nibble is blow direction (stayed 7 across those steps).
 *   b1: HVAC flags (0x01 recirc on, 0x20 A/C on, 0x80 rear heat on).
 *   b6: right-zone setpoint (`raw/8`) or sync echo (`1`/`2`, co-moving with CFG 94).
 * - `0x53A` b0–b1: inside air-quality word. b1 is that word's low byte (`0x03/04/05` in the
 *   same journal) and is not a fan level.
 * - `0x313` b4 / `0x316` b5: brake pedal pressed.
 * - `0x391` b2: `0xC8` = door open (MARK «разблок»); other values clear the flag. Turn/hazard
 *   flash on b0 is not decoded here (use `0x392`).
 */
data class TboxBodyStatus(
    val atmoLightMode: Int? = null,
    val atmoLightBrightness: Int? = null,
    val atmoLightColor: Int? = null,
    val turnStatus: Int? = null,
    val icmInfoDisplay: Int? = null,
    val epbApplied: Boolean? = null,
    /**
     * EPB actuator process from `0x4F0` b0 (not the applied level).
     * `0x28` applying, `0x27` releasing, `0` idle after the pulse; other idle-ish values
     * (e.g. `0x20`) also map to `0`.
     */
    val epbActuatorProcess: Int? = null,
    val hvacBlowDirection: Int? = null,
    val hvacRecircOn: Boolean? = null,
    val hvacAcOn: Boolean? = null,
    val hvacRearHeatOn: Boolean? = null,
    /** Manual fan request 0..7 from `0x52F` b0 high nibble. Null when the nibble is auto (`0xF`) or 8..E. */
    val hvacFanSpeed: Int? = null,
    /** True when `0x52F` b0 high nibble is `0xF`. False after any other nibble on that frame. */
    val hvacFanAuto: Boolean? = null,
    /**
     * Sync echo from `0x52F` b6 when the byte is `1` or `2` (CFG 94). Tentative polarity:
     * `2` → on, `1` → off. Temperature values on b6 do not update this field.
     */
    val hvacSyncOn: Boolean? = null,
    val brakePedalPressed: Boolean? = null,
    /** True while `0x391` b2 is `0xC8` (door open). Cleared on any other b2 value. */
    val doorOpen: Boolean? = null,
)

object CanDataRepository {
    private val _cruiseSetSpeed = MutableStateFlow<UInt?>(null)
    val cruiseSetSpeed: StateFlow<UInt?> = _cruiseSetSpeed.asStateFlow()

    private val _tboxBodyStatus = MutableStateFlow(TboxBodyStatus())
    val tboxBodyStatus: StateFlow<TboxBodyStatus> = _tboxBodyStatus.asStateFlow()

    private val _wheelsSpeed = MutableStateFlow(Wheels())
    val wheelsSpeed: StateFlow<Wheels> = _wheelsSpeed.asStateFlow()

    /**
     * ESP wheel speeds from `0x313` (front → wheel1/2) and `0x316` (rear → wheel3/4),
     * scale `raw / 117.9` (pearson 1.00 vs `0x310` /16). Separate from [wheelsSpeed].
     */
    private val _espWheelsSpeed = MutableStateFlow(Wheels())
    val espWheelsSpeed: StateFlow<Wheels> = _espWheelsSpeed.asStateFlow()

    private val _wheelsPressure = MutableStateFlow(Wheels())
    val wheelsPressure: StateFlow<Wheels> = _wheelsPressure.asStateFlow()

    private val _wheelsTemperature = MutableStateFlow(Wheels())
    val wheelsTemperature: StateFlow<Wheels> = _wheelsTemperature.asStateFlow()

    private val _climateSetTemperature1 = MutableStateFlow<Float?>(null)
    val climateSetTemperature1: StateFlow<Float?> = _climateSetTemperature1.asStateFlow()

    /** Right-zone HVAC setpoint from `0x52F` b6 as `raw/8` (not used when b6 is sync echo 1/2). */
    private val _climateSetTemperature2 = MutableStateFlow<Float?>(null)
    val climateSetTemperature2: StateFlow<Float?> = _climateSetTemperature2.asStateFlow()

    private val _engineRPM = MutableStateFlow<Float?>(null)
    val engineRPM: StateFlow<Float?> = _engineRPM.asStateFlow()

    private val _param5 = MutableStateFlow<Float?>(null)
    val param5: StateFlow<Float?> = _param5.asStateFlow()

    private val _param1 = MutableStateFlow<Float?>(null)
    val param1: StateFlow<Float?> = _param1.asStateFlow()

    private val _param2 = MutableStateFlow<Float?>(null)
    val param2: StateFlow<Float?> = _param2.asStateFlow()

    private val _param3 = MutableStateFlow<Float?>(null)
    val param3: StateFlow<Float?> = _param3.asStateFlow()

    private val _param4 = MutableStateFlow<Float?>(null)
    val param4: StateFlow<Float?> = _param4.asStateFlow()

    private val _steerAngle = MutableStateFlow<Float?>(null)
    val steerAngle: StateFlow<Float?> = _steerAngle.asStateFlow()

    /** Steer-angle echo from `0x394` b2–b3 (`(raw−32767)/16`); does not overwrite [steerAngle] from `0xC4`. */
    private val _steerAngleEcho = MutableStateFlow<Float?>(null)
    val steerAngleEcho: StateFlow<Float?> = _steerAngleEcho.asStateFlow()

    private val _steerSpeed = MutableStateFlow<Int?>(null)
    val steerSpeed: StateFlow<Int?> = _steerSpeed.asStateFlow()

    private val _engineTemperature = MutableStateFlow<Float?>(null)
    val engineTemperature: StateFlow<Float?> = _engineTemperature.asStateFlow()

    private val _odometer = MutableStateFlow<UInt?>(null)
    val odometer: StateFlow<UInt?> = _odometer.asStateFlow()

    private val _distanceToNextMaintenance = MutableStateFlow<UInt?>(null)
    val distanceToNextMaintenance: StateFlow<UInt?> = _distanceToNextMaintenance.asStateFlow()

    private val _distanceToFuelEmpty = MutableStateFlow<UInt?>(null)
    val distanceToFuelEmpty: StateFlow<UInt?> = _distanceToFuelEmpty.asStateFlow()

    private val _breakingForce = MutableStateFlow<UInt?>(null)
    val breakingForce: StateFlow<UInt?> = _breakingForce.asStateFlow()

    private val _carSpeed = MutableStateFlow<Float?>(null)
    val carSpeed: StateFlow<Float?> = _carSpeed.asStateFlow()

    private val _carSpeedAccurate = MutableStateFlow<Float?>(null)
    val carSpeedAccurate: StateFlow<Float?> = _carSpeedAccurate.asStateFlow()

    private val _voltage = MutableStateFlow<Float?>(null)
    val voltage: StateFlow<Float?> = _voltage.asStateFlow()

    private val _fuelLevelPercentage = MutableStateFlow<UInt?>(null)
    val fuelLevelPercentage: StateFlow<UInt?> = _fuelLevelPercentage.asStateFlow()

    private val _currentFuelConsumption = MutableStateFlow<Float?>(null)
    val currentFuelConsumption: StateFlow<Float?> = _currentFuelConsumption.asStateFlow()

    private val _gearBoxMode = MutableStateFlow("")
    val gearBoxMode: StateFlow<String> = _gearBoxMode.asStateFlow()

    private val _gearBoxCurrentGear = MutableStateFlow<Int?>(null)
    val gearBoxCurrentGear: StateFlow<Int?> = _gearBoxCurrentGear.asStateFlow()

    private val _gearBoxPreparedGear = MutableStateFlow<Int?>(null)
    val gearBoxPreparedGear: StateFlow<Int?> = _gearBoxPreparedGear.asStateFlow()

    private val _gearBoxChangeGear = MutableStateFlow<Boolean?>(null)
    val gearBoxChangeGear: StateFlow<Boolean?> = _gearBoxChangeGear.asStateFlow()

    private val _gearBoxOilTemperature = MutableStateFlow<Int?>(null)
    val gearBoxOilTemperature: StateFlow<Int?> = _gearBoxOilTemperature.asStateFlow()

    private val _gearBoxDriveMode = MutableStateFlow<String>("")
    val gearBoxDriveMode: StateFlow<String> = _gearBoxDriveMode.asStateFlow()

    private val _gearBoxWork = MutableStateFlow<String>("")
    val gearBoxWork: StateFlow<String> = _gearBoxWork.asStateFlow()

    private val _frontLeftSeatMode = MutableStateFlow<UInt?>(null)
    val frontLeftSeatMode: StateFlow<UInt?> = _frontLeftSeatMode.asStateFlow()

    private val _frontRightSeatMode = MutableStateFlow<UInt?>(null)
    val frontRightSeatMode: StateFlow<UInt?> = _frontRightSeatMode.asStateFlow()

    private val _outsideTemperature = MutableStateFlow<Float?>(null)
    val outsideTemperature: StateFlow<Float?> = _outsideTemperature.asStateFlow()
    private var outsideTemperatureLastTimeNotNull: Long? = null

    private val _insideTemperature = MutableStateFlow<Float?>(null)
    val insideTemperature: StateFlow<Float?> = _insideTemperature.asStateFlow()
    private var insideTemperatureLastTimeNotNull: Long? = null

    private val _outsideAirQuality = MutableStateFlow<UInt?>(null)
    val outsideAirQuality: StateFlow<UInt?> = _outsideAirQuality.asStateFlow()

    private val _insideAirQuality = MutableStateFlow<UInt?>(null)
    val insideAirQuality: StateFlow<UInt?> = _insideAirQuality.asStateFlow()

    private val _isWindowsBlocked = MutableStateFlow<Boolean?>(null)
    val isWindowsBlocked: StateFlow<Boolean?> = _isWindowsBlocked.asStateFlow()

    private val _canFramesStructured = MutableStateFlow<Map<String, List<CanFrame>>>(emptyMap())
    val canFramesStructured: StateFlow<Map<String, List<CanFrame>>> = _canFramesStructured.asStateFlow()

    private const val MAX_CAN_FRAMES = 5
    private const val MAX_CAN_IDS = 500
    private const val MAX_FRAMES_PER_ID = 10

    private val timeFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }

    private fun <T> MutableStateFlow<T>.setIfChanged(newValue: T) {
        if (value != newValue) {
            value = newValue
        }
    }

    /*fun addCanFrame(rawValue: String) {
        val timestamp = timeFormat.format(Date())
        val entry = "$timestamp;$rawValue"

        _canFramesList.update { currentData ->
            (currentData + entry).takeLast(MAX_CAN_FRAMES)
        }
        _canFrameTime.value = Date()
    }*/

    fun updateVoltage(newValue: Float) {
        _voltage.setIfChanged(newValue)
    }

    fun updateCarSpeed(newValue: Float) {
        _carSpeed.setIfChanged(newValue)
    }

    fun updateCarSpeedAccurate(newValue: Float) {
        _carSpeedAccurate.setIfChanged(newValue)
    }

    fun updateOdometer(newValue: UInt) {
        _odometer.setIfChanged(newValue)
    }

    fun updateDistanceToNextMaintenance(newValue: UInt) {
        _distanceToNextMaintenance.setIfChanged(newValue)
    }

    fun updateDistanceToFuelEmpty(newValue: UInt) {
        _distanceToFuelEmpty.setIfChanged(newValue)
    }

    fun updateBreakingForce(newValue: UInt) {
        _breakingForce.setIfChanged(newValue)
    }

    fun updateFuelLevelPercentage(newValue: UInt) {
        _fuelLevelPercentage.setIfChanged(newValue)
    }

    fun updateCurrentFuelConsumption(newValue: Float?) {
        _currentFuelConsumption.setIfChanged(newValue)
    }

    fun updateCruiseSetSpeed(newValue: UInt) {
        _cruiseSetSpeed.setIfChanged(newValue)
    }

    fun updateWheelsSpeed(newValue: Wheels) {
        _wheelsSpeed.setIfChanged(newValue)
    }

    fun updateEspFrontWheelSpeeds(leftKmH: Float, rightKmH: Float) {
        _espWheelsSpeed.update { current ->
            val next = current.copy(wheel1 = leftKmH, wheel2 = rightKmH)
            if (next == current) current else next
        }
    }

    fun updateEspRearWheelSpeeds(leftKmH: Float, rightKmH: Float) {
        _espWheelsSpeed.update { current ->
            val next = current.copy(wheel3 = leftKmH, wheel4 = rightKmH)
            if (next == current) current else next
        }
    }

    fun updateWheelsPressure(newValue: Wheels) {
        _wheelsPressure.setIfChanged(newValue)
    }

    fun updateWheelsTemperature(newValue: Wheels) {
        _wheelsTemperature.setIfChanged(newValue)
    }

    fun updateEngineRPM(newValue: Float) {
        _engineRPM.setIfChanged(newValue)
    }

    fun updateParam5(newValue: Float?) {
        _param5.setIfChanged(newValue)
    }

    fun updateParam1(newValue: Float) {
        _param1.setIfChanged(newValue)
    }

    fun updateParam2(newValue: Float) {
        _param2.setIfChanged(newValue)
    }

    fun updateParam3(newValue: Float) {
        _param3.setIfChanged(newValue)
    }

    fun updateParam4(newValue: Float) {
        _param4.setIfChanged(newValue)
    }

    fun updateSteerAngle(newValue: Float?) {
        _steerAngle.setIfChanged(newValue)
    }

    fun updateSteerAngleEcho(newValue: Float?) {
        _steerAngleEcho.setIfChanged(newValue)
    }

    fun updateSteerSpeed(newValue: Int) {
        _steerSpeed.setIfChanged(newValue)
    }

    fun updateClimateSetTemperature1(newValue: Float) {
        _climateSetTemperature1.setIfChanged(newValue)
    }

    fun updateClimateSetTemperature2(newValue: Float) {
        _climateSetTemperature2.setIfChanged(newValue)
    }

    fun updateEngineTemperature(newValue: Float) {
        _engineTemperature.setIfChanged(newValue)
    }

    fun updateGearBoxMode(newValue: String) {
        _gearBoxMode.setIfChanged(newValue)
    }

    fun updateGearBoxCurrentGear(newValue: Int) {
        _gearBoxCurrentGear.setIfChanged(newValue)
    }

    fun updateGearBoxChangeGear(newValue: Boolean) {
        _gearBoxChangeGear.setIfChanged(newValue)
    }

    fun updateGearBoxPreparedGear(newValue: Int) {
        _gearBoxPreparedGear.setIfChanged(newValue)
    }

    fun updateGearBoxOilTemperature(newValue: Int) {
        _gearBoxOilTemperature.setIfChanged(newValue)
    }

    fun updateGearBoxDriveMode(newValue: String) {
        _gearBoxDriveMode.setIfChanged(newValue)
    }

    fun updateGearBoxWork(newValue: String) {
        _gearBoxWork.setIfChanged(newValue)
    }

    fun updateFrontLeftSeatMode(newValue: UInt) {
        _frontLeftSeatMode.setIfChanged(newValue)
    }

    fun updateFrontRightSeatMode(newValue: UInt) {
        _frontRightSeatMode.setIfChanged(newValue)
    }

    fun updateOutsideTemperature(newValue: Float?) {
        _outsideTemperature.setIfChanged(newValue)
    }

    fun applyOutsideTemperatureFromCan(
        decodedCelsius: Float,
        now: Long,
        nullDebounceMs: Long = InOutTemperatureNullDebounce.DEFAULT_NULL_DEBOUNCE_MS,
    ) {
        val resolved = InOutTemperatureNullDebounce.resolveAfterProbe(
            current = _outsideTemperature.value,
            lastTimeNotNull = outsideTemperatureLastTimeNotNull,
            decodedCelsius = decodedCelsius,
            now = now,
            debounceMs = nullDebounceMs,
        )
        outsideTemperatureLastTimeNotNull = resolved.lastTimeNotNull
        _outsideTemperature.setIfChanged(resolved.value)
    }

    fun updateInsideTemperature(newValue: Float?) {
        _insideTemperature.setIfChanged(newValue)
    }

    fun applyInsideTemperatureFromCan(
        decodedCelsius: Float,
        now: Long,
        nullDebounceMs: Long = InOutTemperatureNullDebounce.DEFAULT_NULL_DEBOUNCE_MS,
    ) {
        val resolved = InOutTemperatureNullDebounce.resolveAfterProbe(
            current = _insideTemperature.value,
            lastTimeNotNull = insideTemperatureLastTimeNotNull,
            decodedCelsius = decodedCelsius,
            now = now,
            debounceMs = nullDebounceMs,
        )
        insideTemperatureLastTimeNotNull = resolved.lastTimeNotNull
        _insideTemperature.setIfChanged(resolved.value)
    }

    internal fun resetTboxBodyStatusForTest() {
        _tboxBodyStatus.value = TboxBodyStatus()
    }

    internal fun resetHighConfidenceDecodeStateForTest() {
        _tboxBodyStatus.value = TboxBodyStatus()
        _climateSetTemperature1.value = null
        _climateSetTemperature2.value = null
        _espWheelsSpeed.value = Wheels()
        _steerAngle.value = null
        _steerAngleEcho.value = null
    }

    internal fun resetInOutTemperatureStateForTest() {
        outsideTemperatureLastTimeNotNull = null
        insideTemperatureLastTimeNotNull = null
        _outsideTemperature.value = null
        _insideTemperature.value = null
    }

    fun updateOutsideAirQuality(newValue: UInt?) {
        _outsideAirQuality.setIfChanged(newValue)
    }

    fun updateInsideAirQuality(newValue: UInt?) {
        _insideAirQuality.setIfChanged(newValue)
    }

    fun updateIsWindowsBlocked(newValue: Boolean) {
        _isWindowsBlocked.setIfChanged(newValue)
    }

    fun updateTboxBodyStatus(transform: (TboxBodyStatus) -> TboxBodyStatus) {
        _tboxBodyStatus.update { current ->
            val next = transform(current)
            if (next == current) current else next
        }
    }

    fun addCanFrameStructured(canId: String, rawValue: ByteArray, maxFrames: Int = MAX_FRAMES_PER_ID) {
        val date = Date()
        val frame = CanFrame(date, rawValue)

        _canFramesStructured.update { currentMap ->
            // Use insertion-ordered map so we can evict the oldest CAN IDs.
            val limitedMap = LinkedHashMap(currentMap)
            val currentFrames = limitedMap.remove(canId) ?: emptyList()
            val updatedFrames = (currentFrames + frame).takeLast(maxFrames)
            limitedMap[canId] = updatedFrames

            while (limitedMap.size > MAX_CAN_IDS) {
                val oldestCanId = limitedMap.keys.firstOrNull() ?: break
                limitedMap.remove(oldestCanId)
            }
            limitedMap
        }
    }

    fun getFramesForId(canId: String): List<CanFrame> {
        return _canFramesStructured.value[canId] ?: emptyList()
    }

    // Получить последний фрейм для конкретного CAN ID
    fun getLastFrameForId(canId: String): CanFrame? {
        return _canFramesStructured.value[canId]?.lastOrNull()
    }

    // Получить все CAN ID
    fun getAllCanIds(): Set<String> {
        return _canFramesStructured.value.keys
    }

    // Очистить все фреймы для конкретного CAN ID
    fun clearFramesForId(canId: String) {
        _canFramesStructured.update { currentMap ->
            currentMap - canId
        }
    }

    // Очистить все фреймы
    fun clearAllFrames() {
        _canFramesStructured.value = emptyMap()
    }

    // Метод для сброса всех данных (при переподключении)
    fun resetConnectionData() {
    }
}
