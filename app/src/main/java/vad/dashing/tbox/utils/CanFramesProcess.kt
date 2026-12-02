package vad.dashing.tbox.utils

import android.os.SystemClock
import vad.dashing.tbox.AppLogFileRecorder
import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.TripTelemetryRepository
import vad.dashing.tbox.Wheels
import vad.dashing.tbox.mbcan.MbCanDiagnostics
object CanFramesProcess {

    private val GEAR_BOX_7_DRIVE_MODES = setOf(0x1B, 0x2B, 0x3B, 0x4B, 0x5B, 0x6B, 0x7B)
        .map { it.toByte() }
        .toSet()

    private val GEAR_BOX_7_PREPARED_DRIVE_MODES = setOf(0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x70)
        .map { it.toByte() }
        .toSet()

    private val canIdStringCache = mutableMapOf<Int, String>()

    private var carType: String = "1.5_6MT"

    private const val FRAME_SIZE = 17
    private const val CAN_ID_OFFSET = 4
    private const val PAYLOAD_OFFSET = 9

    private const val CAN_ID_STEER = 0x000000C4
    private const val CAN_ID_ENGINE_PARAMS = 0x000000FA
    private const val CAN_ID_PARAM_3 = 0x00000200
    private const val CAN_ID_PARAM_4 = 0x00000278
    private const val CAN_ID_DISTANCE_TO_MAINTENANCE = 0x00000287
    private const val CAN_ID_BREAKING_FORCE = 0x000002E9
    private const val CAN_ID_GEARBOX = 0x00000300
    private const val CAN_ID_CRUISE = 0x00000305
    private const val CAN_ID_WHEEL_SPEED = 0x00000310
    private const val CAN_ID_SPEED_VOLTAGE_FUEL = 0x00000430
    private const val CAN_ID_FUEL_CONSUMPTION = 0x000004E0
    private const val CAN_ID_ENGINE_TEMP = 0x00000501
    private const val CAN_ID_SPEED_ACCURATE = 0x00000502
    private const val CAN_ID_WHEELS_TPMS = 0x0000051B
    private const val CAN_ID_CLIMATE_SET = 0x0000052F
    private const val CAN_ID_DISTANCE_TO_FUEL_EMPTY = 0x00000530
    private const val CAN_ID_IN_OUT_TEMP = 0x00000535
    private const val CAN_ID_AIR_QUALITY = 0x0000053A
    private const val CAN_ID_SEAT_MODES = 0x000005C4
    private const val CAN_ID_WINDOWS_BLOCKED = 0x000005FF
    private const val CAN_ID_TURN_STATUS = 0x00000392
    private const val CAN_ID_ICM_ALARM = 0x00000393
    private const val CAN_ID_BCM_DOOR = 0x00000391
    private const val CAN_ID_STEER_ECHO = 0x00000394
    private const val CAN_ID_EPB_ACTUATOR = 0x000004F0
    private const val CAN_ID_AMBIENT_LIGHT = 0x00000490
    private const val CAN_ID_FRONT_WHEEL_ESP = 0x00000313
    private const val CAN_ID_REAR_WHEEL_ESP = 0x00000316

    /** ESP wheel-speed scale vs `0x310` `/16` (journal 2026-12-01, pearson 1.00). */
    private const val ESP_WHEEL_SPEED_SCALE = 117.9f

    internal const val TBOX_JOURNAL_TAG = "CANDIAG_TBOX"

    fun process(data: ByteArray, maxFrames: Int, pressureNullDebounce: Long = 2000L) {
        TboxRepository.updateCanFrameTime()
        val rawValue = data.copyOfRange(4, data.size)
        for (i in 0 until rawValue.size step FRAME_SIZE) {
            try {
                if (i + FRAME_SIZE > rawValue.size) {
                    break
                }

                val canId = readCanId(rawValue, i + CAN_ID_OFFSET)
                if (canId == 0) {
                    continue
                }

                val payloadStart = i + PAYLOAD_OFFSET
                val singleData = rawValue.copyOfRange(payloadStart, payloadStart + 8)
                CanDataRepository.addCanFrameStructured(
                    canIdToHexString(canId),
                    singleData,
                    maxFrames
                )

                if (AppLogFileRecorder.isRecording() && MbCanDiagnostics.deepEnabled.value) {
                    TboxRepository.addFileOnlyLog(
                        "DEBUG",
                        TBOX_JOURNAL_TAG,
                        tboxFrameLogLine(canId, singleData, System.currentTimeMillis()),
                    )
                }

                val b0 = rawValue[payloadStart]
                val b1 = rawValue[payloadStart + 1]
                val b2 = rawValue[payloadStart + 2]
                val b3 = rawValue[payloadStart + 3]
                val b4 = rawValue[payloadStart + 4]
                val b5 = rawValue[payloadStart + 5]
                val b6 = rawValue[payloadStart + 6]
                val b7 = rawValue[payloadStart + 7]

                if (canId == CAN_ID_STEER) {
                    val angleRaw = readUInt16BigEndian(rawValue, payloadStart).toFloat()
                    val angle = if (angleRaw == 65535f) {
                        null
                    } else {
                        (angleRaw - 32767f) / 16f
                    }
                    val speed = b2.toInt()
                    CanDataRepository.updateSteerAngle(angle)
                    CanDataRepository.updateSteerSpeed(speed)
                } else if (canId == CAN_ID_ENGINE_PARAMS) {
                    val rpm = readUInt16BigEndian(rawValue, payloadStart).toFloat() / 4f
                    // Hypotheses (journals/09): b3 = accelerator pedal %; u16@4 = engine torque Nm
                    val param1 = unsignedByte(b3).toFloat() / 2.55f
                    val param2 = (readUInt16BigEndian(rawValue, payloadStart + 4).toFloat() - 2000f) / 2f
                    CanDataRepository.updateEngineRPM(rpm)
                    TripTelemetryRepository.applyTboxRpm(rpm)
                    CanDataRepository.updateParam1(param1)
                    CanDataRepository.updateParam2(param2)
                } else if (canId == CAN_ID_PARAM_3) {
                    // Hypothesis: wheel-based vehicle speed (km/h), same scale family as 0x310
                    val param3 = readUInt16BigEndian(rawValue, payloadStart + 4).toFloat() / 100f
                    CanDataRepository.updateParam3(param3)
                } else if (canId == CAN_ID_PARAM_4) {
                    val engineTemperature = unsignedByte(b0).toFloat() * 0.75f - 48f
                    // Hypothesis: throttle position % (255 = wide open)
                    val param4 = unsignedByte(b5).toFloat() / 2.55f
                    CanDataRepository.updateParam4(param4)
                } else if (canId == CAN_ID_DISTANCE_TO_MAINTENANCE) {
                    val distanceToNextMaintenance =
                        readUInt16BigEndian(rawValue, payloadStart + 4).toUInt()
                    CanDataRepository.updateDistanceToNextMaintenance(distanceToNextMaintenance)
                } else if (canId == CAN_ID_BREAKING_FORCE) {
                    val breakingForce = unsignedByte(b2).toUInt()
                    CanDataRepository.updateBreakingForce(breakingForce)
                } else if (canId == CAN_ID_GEARBOX) {
                    if (carType != "1.6") {
                        carType = "1.5_6DCT"
                    }
                    val gearBoxMode: String
                    val gearBoxCurrentGear: Int
                    val gearBoxPreparedGear: Int

                    if (b0 in GEAR_BOX_7_DRIVE_MODES) {
                        gearBoxMode = "D"
                        gearBoxCurrentGear = b0.getLeftNibble()
                    } else if (b0 == 0xBE.toByte()) {
                        gearBoxMode = "P"
                        gearBoxCurrentGear = 0
                    } else if (b0 == 0xAC.toByte()) {
                        gearBoxMode = "N"
                        gearBoxCurrentGear = 0
                    } else if (b0 == 0xAD.toByte()) {
                        gearBoxMode = "R"
                        gearBoxCurrentGear = 0
                    } else {
                        gearBoxMode = "N/A"
                        gearBoxCurrentGear = 0
                    }

                    val gearBoxChangeGear = b1.extractBitsToUInt(6, 1) == 1u

                    val gearBoxDriveModeByte = b1.getRightNibble()
                    val gearBoxDriveMode = when (gearBoxDriveModeByte) {
                        0 -> {
                            "ECO"
                        }

                        1 -> {
                            "NOR"
                        }

                        2 -> {
                            "SPT"
                        }

                        else -> {
                            "N/A"
                        }
                    }

                    val gearBoxOilTemperature = unsignedByte(b2) - 40

                    if (b3 in GEAR_BOX_7_PREPARED_DRIVE_MODES) {
                        gearBoxPreparedGear = (b3.toInt() and 0xF0) ushr 4
                    } else {
                        gearBoxPreparedGear = 0
                    }

                    val gearBoxWork = if (b5 == 0x00.toByte()) {
                        "0"
                    } else if (b5 == 0xA1.toByte()) {
                        "1"
                    } else if (b5 == 0x5E.toByte()) {
                        "2"
                    } else if (b5 == 0x42.toByte()) {
                        "3"
                    } else if (b5 == 0x30.toByte()) {
                        "4"
                    } else if (b5 == 0x26.toByte()) {
                        "5"
                    } else if (b5 == 0x1F.toByte()) {
                        "6"
                    } else if (b5 == 0x1B.toByte()) {
                        "7"
                    } else {
                        hexByte(b5)
                    }

                    CanDataRepository.updateGearBoxMode(gearBoxMode)
                    CanDataRepository.updateGearBoxCurrentGear(gearBoxCurrentGear)
                    CanDataRepository.updateGearBoxPreparedGear(gearBoxPreparedGear)
                    CanDataRepository.updateGearBoxChangeGear(gearBoxChangeGear)
                    TripTelemetryRepository.noteTboxGearboxOilTemp()
                    CanDataRepository.updateGearBoxOilTemperature(gearBoxOilTemperature)
                    CanDataRepository.updateGearBoxDriveMode(gearBoxDriveMode)
                    CanDataRepository.updateGearBoxWork(gearBoxWork)
                } else if (canId == CAN_ID_CRUISE) {
                    carType = "1.6"
                    val cruiseSpeed = unsignedByte(b0).toUInt()
                    CanDataRepository.updateCruiseSetSpeed(cruiseSpeed)
                } else if (canId == CAN_ID_WHEEL_SPEED) {
                    val speed1 = readUInt16BigEndian(rawValue, payloadStart).toFloat() / 16f
                    val speed2 = readUInt16BigEndian(rawValue, payloadStart + 2).toFloat() / 16f
                    val speed3 = readUInt16BigEndian(rawValue, payloadStart + 4).toFloat() / 16f
                    val speed4 = readUInt16BigEndian(rawValue, payloadStart + 6).toFloat() / 16f
                    CanDataRepository.updateWheelsSpeed(Wheels(speed1, speed2, speed3, speed4))
                } else if (canId == CAN_ID_SPEED_VOLTAGE_FUEL) {
                    val speed = readUInt16BigEndian(rawValue, payloadStart).toFloat() / 16f
                    val voltage = unsignedByte(b2).toFloat() / 10f
                    val fuelLevelPercentage = unsignedByte(b4).toUInt()
                    val odometer = readUInt20FromNibbleBigEndian(rawValue, payloadStart + 5)
                    CanDataRepository.updateCarSpeed(speed)
                    TripTelemetryRepository.applyTboxSpeed(speed)
                    CanDataRepository.updateOdometer(odometer)
                    TripTelemetryRepository.applyTboxOdometer(odometer)
                    CanDataRepository.updateVoltage(voltage)
                    CanDataRepository.updateFuelLevelPercentage(fuelLevelPercentage)
                    TripTelemetryRepository.applyTboxFuelPercent(fuelLevelPercentage)
                } else if (canId == CAN_ID_FUEL_CONSUMPTION) {
                    val currentFuelConsumption = if (b2 != 0xFF.toByte() && b3 != 0xFF.toByte()) {
                            readUInt16BigEndian(rawValue, payloadStart + 2).toFloat() / 160f
                    } else {
                        null
                    }
                    CanDataRepository.updateCurrentFuelConsumption(currentFuelConsumption)
                } else if (canId == CAN_ID_ENGINE_TEMP) {
                    val engineTemperature = unsignedByte(b2).toFloat() * 0.75f - 48f
                    CanDataRepository.updateEngineTemperature(engineTemperature)
                    TripTelemetryRepository.applyTboxEngineTemperature(engineTemperature)

                    // Hypothesis: coarse RPM copy (gateway/TCU), step 32 rpm
                    val param5 = unsignedByte(b4).toFloat() * 32f
                    CanDataRepository.updateParam5(param5)

                } else if (canId == CAN_ID_SPEED_ACCURATE) {
                    val speed = if (b2 != 0x00.toByte()) {
                        readUInt12FromNibbleBigEndian(rawValue, payloadStart + 1).toFloat() / 16f
                    } else {
                        0f
                    }
                    CanDataRepository.updateCarSpeedAccurate(speed)
                    TripTelemetryRepository.applyTboxSpeed(speed)
                } else if (canId == CAN_ID_WHEELS_TPMS) {
                    val temperature = if (b3 != 0xFF.toByte()) {
                        unsignedByte(b3).toFloat() - 60f
                    } else {
                        null
                    }

                    val wheelsTemperature = CanDataRepository.wheelsTemperature.value
                    val wheelIndex = b2.toInt()

                    val newWheelsTemperature = when (wheelIndex) {
                        0 -> wheelsTemperature.copy(wheel1 = temperature)
                        1 -> wheelsTemperature.copy(wheel2 = temperature)
                        2 -> wheelsTemperature.copy(wheel3 = temperature)
                        3 -> wheelsTemperature.copy(wheel4 = temperature)
                        else -> null
                    }

                    newWheelsTemperature?.let {
                        CanDataRepository.updateWheelsTemperature(it)
                    }

                    val cur = CanDataRepository.wheelsPressure.value
                    val curTime = SystemClock.elapsedRealtime()

                    val pressure1 = if (b4 != 0xFF.toByte()) {
                        unsignedByte(b4).toFloat() / 36f
                    } else {
                        if (curTime - (cur.wheel1LastTimeNotNull ?: 0L) > pressureNullDebounce) {
                            null
                        } else {
                            cur.wheel1
                        }
                    }
                    val wheel1LastTimeNotNull = if (b4 != 0xFF.toByte()) {
                        curTime
                    } else {
                        cur.wheel1LastTimeNotNull
                    }

                    val pressure2 = if (b5 != 0xFF.toByte()) {
                        unsignedByte(b5).toFloat() / 36f
                    } else {
                        if (curTime - (cur.wheel2LastTimeNotNull ?: 0L) > pressureNullDebounce) {
                            null
                        } else {
                            cur.wheel2
                        }
                    }
                    val wheel2LastTimeNotNull = if (b5 != 0xFF.toByte()) {
                        curTime
                    } else {
                        cur.wheel2LastTimeNotNull
                    }

                    val pressure3 = if (b6 != 0xFF.toByte()) {
                        unsignedByte(b6).toFloat() / 36f
                    } else {
                        if (curTime - (cur.wheel3LastTimeNotNull ?: 0L) > pressureNullDebounce) {
                            null
                        } else {
                            cur.wheel3
                        }
                    }
                    val wheel3LastTimeNotNull = if (b6 != 0xFF.toByte()) {
                        curTime
                    } else {
                        cur.wheel3LastTimeNotNull
                    }

                    val pressure4 = if (b7 != 0xFF.toByte()) {
                        unsignedByte(b7).toFloat() / 36f
                    } else {
                        if (curTime - (cur.wheel4LastTimeNotNull ?: 0L) > pressureNullDebounce) {
                            null
                        } else {
                            cur.wheel4
                        }
                    }
                    val wheel4LastTimeNotNull = if (b7 != 0xFF.toByte()) {
                        curTime
                    } else {
                        cur.wheel4LastTimeNotNull
                    }

                    CanDataRepository.updateWheelsPressure(
                        Wheels(
                            pressure1,
                            pressure2,
                            pressure3,
                            pressure4,
                            wheel1LastTimeNotNull,
                            wheel2LastTimeNotNull,
                            wheel3LastTimeNotNull,
                            wheel4LastTimeNotNull,
                        )
                    )
                } else if (canId == CAN_ID_CLIMATE_SET) {
                    val setTemperature = unsignedByte(b5).toFloat() / 4f
                    if (setTemperature != 0f) {
                        CanDataRepository.updateClimateSetTemperature1(setTemperature)
                    }
                    // b6: right-zone setpoint or sync echo (journal 2026-12-01).
                    // CFG 111 right-zone edits show B0/B4/B8 → 22.0/22.5/23.0 as raw/8.
                    // Values 1/2 co-move with CFG 94 sync (tentative polarity: 2 on / 1 off).
                    // Sync bytes are not temperatures; temperature bytes do not rewrite sync.
                    val rightByte = unsignedByte(b6)
                    when (rightByte) {
                        1, 2 -> {
                            // hold climateSetTemperature2; update sync only
                        }
                        else -> {
                            if (rightByte != 0) {
                                CanDataRepository.updateClimateSetTemperature2(rightByte.toFloat() / 8f)
                            }
                        }
                    }
                    // b0 high nibble: fan request (journal 2026-12-01).
                    // 0..7 is the manual level (47/57/67/77/17 → 4/5/6/7/1, matching CFG 38).
                    // 0xF is auto-on: this byte has no blower speed, so the previous manual
                    // level is cleared rather than held. CFG keeps reporting the real speed.
                    // Low nibble is blow direction (stayed 7 across those steps).
                    // b1 HVAC flags: 0x01 recirc on (0x02 off), 0x20 A/C on (0x10 off), 0x80 rear heat on (0x40 off).
                    val fanNibble = b0.getLeftNibble()
                    val hvacFlags = unsignedByte(b1)
                    CanDataRepository.updateTboxBodyStatus {
                        val syncOn = when (rightByte) {
                            1 -> false
                            2 -> true
                            else -> it.hvacSyncOn
                        }
                        it.copy(
                            hvacBlowDirection = b0.getRightNibble(),
                            hvacFanSpeed = fanNibble.takeIf { level -> level in 0..7 },
                            hvacFanAuto = fanNibble == 0x0F,
                            hvacRecircOn = (hvacFlags and 0x03) == 0x01,
                            hvacAcOn = (hvacFlags and 0x30) == 0x20,
                            hvacRearHeatOn = (hvacFlags and 0xC0) == 0x80,
                            hvacSyncOn = syncOn,
                        )
                    }
                } else if (canId == CAN_ID_DISTANCE_TO_FUEL_EMPTY) {
                    val distanceToFuelEmpty =
                        readUInt16BigEndian(rawValue, payloadStart + 2).toUInt()
                    CanDataRepository.updateDistanceToFuelEmpty(distanceToFuelEmpty)
                } else if (canId == CAN_ID_IN_OUT_TEMP) {
                    val curTime = SystemClock.elapsedRealtime()
                    val insideTemperature = unsignedByte(b5).toFloat() * 0.5f - 40f
                    val outsideTemperature = unsignedByte(b6).toFloat() * 0.5f - 40f
                    CanDataRepository.applyInsideTemperatureFromCan(insideTemperature, curTime)
                    CanDataRepository.applyOutsideTemperatureFromCan(outsideTemperature, curTime)
                    TripTelemetryRepository.applyTboxOutsideTemperature(outsideTemperature, curTime)
                } else if (canId == CAN_ID_AIR_QUALITY) {
                    val insideAirQuality = readUInt16BigEndian(rawValue, payloadStart).toUInt()
                    val outsideAirQuality = readUInt16BigEndian(rawValue, payloadStart + 2).toUInt()
                    if (insideAirQuality > 0u && insideAirQuality < 65535u) {
                        CanDataRepository.updateInsideAirQuality(insideAirQuality)
                    } else {
                        CanDataRepository.updateInsideAirQuality(null)
                    }
                    if (outsideAirQuality > 0u && outsideAirQuality < 65535u) {
                        CanDataRepository.updateOutsideAirQuality(outsideAirQuality)
                    } else {
                        CanDataRepository.updateOutsideAirQuality(null)
                    }
                    // b1 is the low byte of the inside AQI word above (journal 2026-12-01:
                    // only 0x03/0x04/0x05, and those do not follow CFG 38). Not a fan level.
                    // b3 is a rising counter (it passes 7) and is not a fan level either.
                } else if (canId == CAN_ID_AMBIENT_LIGHT) {
                    // 00 b1 b2 00 40 00 02 F5 (journal 2026-12-01, co-moving with CFG 26/27/28):
                    // b1 mode 0 off / 1 on / 2 forced.
                    // b2 & 0x0F = brightness (CFG 27 - 1, kept 0..4). Bit 4 is colour, so & 0x1F
                    // drops brightness on 0x51 (low nibble is still 1).
                    // b2 >> 4 = colour nibble 0..7 (CFG 28 - 1). Journal: 0x21 → 2 (green CFG 3),
                    // 0x51 → 5 (red CFG 6), 0x41 → 4 (orange CFG 5). >> 5 collapses red and orange.
                    val mode = unsignedByte(b1)
                    val packed = unsignedByte(b2)
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(
                            atmoLightMode = mode.takeIf { v -> v in 0..2 },
                            atmoLightBrightness = (packed and 0x0F).takeIf { v -> v in 0..4 },
                            atmoLightColor = (packed shr 4).takeIf { v -> v in 0..7 },
                        )
                    }
                } else if (canId == CAN_ID_TURN_STATUS) {
                    // b2 nTurnSts 0 off / 1 left / 2 right / 3 hazard; b1 blinks 0x48<->0x4B with hazard.
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(turnStatus = unsignedByte(b2).takeIf { v -> v in 0..3 })
                    }
                } else if (canId == CAN_ID_ICM_ALARM) {
                    // b0 is a cluster tell-tale bitmap, not the mbcan nICM_7_InfoDisplay value
                    // (journal 2026-12-01: mbcan 40 while tbox shows 11 in the same second).
                    // 0x10 = EPB applied level: held for the whole time the brake is on (178 frames
                    // 22:26:35-22:29:32, 14 frames 22:40:07-20, 245 frames 22:40:33-end). 0x20 is a
                    // one-frame release flag (0x22 @22:29:33 / 22:40:21) sent as 0x10 drops. 0x80 /
                    // 0xC2 (22:40:04-06) precede the apply and are not EPB. 0x11 / 0x00 idle.
                    // 0x22 lacks 0x10, so "else -> keep" alone would already latch; 0x20 is explicit.
                    val alarmMask = unsignedByte(b0)
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(
                            icmInfoDisplay = alarmMask,
                            epbApplied = when {
                                (alarmMask and 0x10) != 0 -> true
                                (alarmMask and 0x20) != 0 -> false
                                else -> it.epbApplied
                            },
                        )
                    }
                } else if (canId == CAN_ID_FRONT_WHEEL_ESP) {
                    // u16@0 / u16@2 ≈ front wheel speeds (pearson 1.00 vs 0x310 w0/w1).
                    // b4 brake pedal pressed (co-moves with 0x316 b5).
                    val frontLeft = readUInt16BigEndian(rawValue, payloadStart).toFloat() /
                        ESP_WHEEL_SPEED_SCALE
                    val frontRight = readUInt16BigEndian(rawValue, payloadStart + 2).toFloat() /
                        ESP_WHEEL_SPEED_SCALE
                    CanDataRepository.updateEspFrontWheelSpeeds(frontLeft, frontRight)
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(brakePedalPressed = (unsignedByte(b4) and 0x01) == 0x01)
                    }
                } else if (canId == CAN_ID_REAR_WHEEL_ESP) {
                    // u16@0 / u16@2 ≈ rear wheel speeds (pearson 1.00 vs 0x310 w2/w3).
                    // b5 brake pedal pressed (co-moves with 0x313 b4).
                    val rearLeft = readUInt16BigEndian(rawValue, payloadStart).toFloat() /
                        ESP_WHEEL_SPEED_SCALE
                    val rearRight = readUInt16BigEndian(rawValue, payloadStart + 2).toFloat() /
                        ESP_WHEEL_SPEED_SCALE
                    CanDataRepository.updateEspRearWheelSpeeds(rearLeft, rearRight)
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(brakePedalPressed = (unsignedByte(b5) and 0x01) == 0x01)
                    }
                } else if (canId == CAN_ID_BCM_DOOR) {
                    // b2 0xC8 = door open (MARK «разблок»). Turn/hazard flash on b0 is not
                    // decoded here — use 0x392. Other b2 bit maps stay needs_probe.
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(doorOpen = unsignedByte(b2) == 0xC8)
                    }
                } else if (canId == CAN_ID_STEER_ECHO) {
                    // Gateway copy of steer angle (mean |error| ≈ 0.29° vs 0xC4). Same formula.
                    val angleRaw = readUInt16BigEndian(rawValue, payloadStart + 2).toFloat()
                    val angle = if (angleRaw == 65535f) {
                        null
                    } else {
                        (angleRaw - 32767f) / 16f
                    }
                    CanDataRepository.updateSteerAngleEcho(angle)
                } else if (canId == CAN_ID_EPB_ACTUATOR) {
                    // Actuator process pulse, not applied level (level is 0x393 bit 0x10).
                    // 0x28 apply in progress, 0x27 release in progress; then 0 while still applied.
                    val processRaw = unsignedByte(b0)
                    val process = when (processRaw) {
                        0x28, 0x27 -> processRaw
                        else -> 0
                    }
                    CanDataRepository.updateTboxBodyStatus {
                        it.copy(epbActuatorProcess = process)
                    }
                } else if (canId == CAN_ID_SEAT_MODES) {
                    val frontRightSeatMode = b4.extractBitsToUInt(3, 3)
                    val frontLeftSeatMode = b4.extractBitsToUInt(0, 3)
                    CanDataRepository.updateFrontLeftSeatMode(frontLeftSeatMode)
                    CanDataRepository.updateFrontRightSeatMode(frontRightSeatMode)
                } else if (canId == CAN_ID_WINDOWS_BLOCKED) {
                    val isWindowsBlocked = b4.extractBitsToUInt(0, 1) == 1u
                    CanDataRepository.updateIsWindowsBlocked(isWindowsBlocked)
                }
                // 0x3A6 / 0x3A8 (seat heat/vent status) remain journaled raw only — medium confidence.
            } catch (e: Exception) {
                TboxRepository.addLog(
                    "ERROR", "CRT response",
                    "Error get CAN Frame $i: $e"
                )
            }
        }
        TboxRepository.addLog(
            "DEBUG", "CRT response",
            "Get CAN Frame ${rawValue.size} bytes"
        )
    }

    private fun readCanId(data: ByteArray, offset: Int): Int {
        return (unsignedByte(data[offset]) shl 24) or
            (unsignedByte(data[offset + 1]) shl 16) or
            (unsignedByte(data[offset + 2]) shl 8) or
            unsignedByte(data[offset + 3])
    }

    private fun readUInt12FromNibbleBigEndian(data: ByteArray, offset: Int): UInt {
        return (((unsignedByte(data[offset]) and 0x0F) shl 8) or
                unsignedByte(data[offset + 1])).toUInt()
    }

    private fun readUInt16BigEndian(data: ByteArray, offset: Int): Int {
        return (unsignedByte(data[offset]) shl 8) or unsignedByte(data[offset + 1])
    }

    private fun readUInt20FromNibbleBigEndian(data: ByteArray, offset: Int): UInt {
        return (((unsignedByte(data[offset]) and 0x0F) shl 16) or
            (unsignedByte(data[offset + 1]) shl 8) or
            unsignedByte(data[offset + 2])).toUInt()
    }

    private fun canIdToHexString(canId: Int): String {
        return canIdStringCache.getOrPut(canId) {
            val b1 = (canId ushr 24) and 0xFF
            val b2 = (canId ushr 16) and 0xFF
            val b3 = (canId ushr 8) and 0xFF
            val b4 = canId and 0xFF
            "%02X %02X %02X %02X".format(b1, b2, b3, b4)
        }
    }

    internal fun tboxFrameLogLine(canId: Int, payload: ByteArray, wallMs: Long): String {
        return "id=0x%03X ms=%03d data=%s".format(
            canId,
            (wallMs % 1000L).toInt(),
            payload.joinToString(" ") { hexByte(it) },
        )
    }

    private fun unsignedByte(value: Byte): Int = value.toInt() and 0xFF

    private fun hexByte(value: Byte): String = "%02X".format(unsignedByte(value))

    fun Byte.toUInt(): UInt {
        return this.toUByte().toUInt()
    }

    fun Byte.extractBitsToUInt(startPos: Int, length: Int): UInt {
        require(startPos in 0..7) { "startPos must be between 0 and 7" }
        require(length in 1..8) { "length must be between 1 and 8" }
        require(startPos + length <= 8) { "startPos + length must not exceed 8" }

        val value = this.toUInt() and 0xFFu
        // Создаем маску для нужного количества битов
        val bitMask = (1u shl length) - 1u
        // Сдвигаем маску в нужную позицию и применяем
        return (value shr startPos) and bitMask
    }

    fun Byte.getLeftNibble(): Int = (this.toInt() shr 4) and 0x0F
    fun Byte.getRightNibble(): Int = this.toInt() and 0x0F

    fun ByteArray.toUInt20FromNibbleBigEndian(): UInt {
        require(this.size >= 3) { "ByteArray must have at least 3 bytes" }
        val byte1 = (this[0].toUInt() and 0x0FU) shl 16
        val byte2 = (this[1].toUInt() and 0xFFU) shl 8
        val byte3 = this[2].toUInt() and 0xFFU
        return byte1 or byte2 or byte3
    }

    fun ByteArray.toUInt16BigEndian(): UInt {
        require(this.size >= 2) { "ByteArray must have at least 2 bytes" }
        val byte1 = (this[0].toUInt() and 0xFFU) shl 8
        val byte2 = this[1].toUInt() and 0xFFU
        return byte1 or byte2
    }

    fun ByteArray.toDouble(format: String = "UINT16_BE"): Double {
        return when (format) {
            "UINT16_BE" -> {
                require(this.size >= 2) { "ByteArray must have at least 2 bytes for UINT16_BE" }
                val intValue = ((this[0].toInt() and 0xFF) shl 8) or
                        (this[1].toInt() and 0xFF)
                intValue.toDouble()
            }
            "UINT16_LE" -> {
                require(this.size >= 2) { "ByteArray must have at least 2 bytes for UINT16_LE" }
                val intValue = ((this[1].toInt() and 0xFF) shl 8) or
                        (this[0].toInt() and 0xFF)
                intValue.toDouble()
            }
            "UINT24_BE" -> {
                require(this.size >= 3) { "ByteArray must have at least 3 bytes for UINT24_BE" }
                val intValue = ((this[0].toInt() and 0xFF) shl 16) or
                        ((this[1].toInt() and 0xFF) shl 8) or
                        (this[2].toInt() and 0xFF)
                intValue.toDouble()
            }
            "UINT24_LE" -> {
                require(this.size >= 3) { "ByteArray must have at least 3 bytes for UINT24_LE" }
                val intValue = ((this[2].toInt() and 0xFF) shl 16) or
                        ((this[1].toInt() and 0xFF) shl 8) or
                        (this[0].toInt() and 0xFF)
                intValue.toDouble()
            }
            else -> throw IllegalArgumentException("Unknown format: $format. Supported: UINT16_BE, UINT16_LE, UINT24_BE, UINT24_LE")
        }
    }

    fun ByteArray.toFloat(format: String = "UINT16_BE"): Float {
        return when (format) {
            "UINT16_BE" -> {
                require(this.size >= 2) { "ByteArray must have at least 2 bytes for UINT16_BE" }
                val intValue = ((this[0].toInt() and 0xFF) shl 8) or
                        (this[1].toInt() and 0xFF)
                intValue.toFloat()
            }
            "UINT16_LE" -> {
                require(this.size >= 2) { "ByteArray must have at least 2 bytes for UINT16_LE" }
                val intValue = ((this[1].toInt() and 0xFF) shl 8) or
                        (this[0].toInt() and 0xFF)
                intValue.toFloat()
            }
            "UINT24_BE" -> {
                require(this.size >= 3) { "ByteArray must have at least 3 bytes for UINT24_BE" }
                val intValue = ((this[0].toInt() and 0xFF) shl 16) or
                        ((this[1].toInt() and 0xFF) shl 8) or
                        (this[2].toInt() and 0xFF)
                intValue.toFloat()
            }
            "UINT24_LE" -> {
                require(this.size >= 3) { "ByteArray must have at least 3 bytes for UINT24_LE" }
                val intValue = ((this[2].toInt() and 0xFF) shl 16) or
                        ((this[1].toInt() and 0xFF) shl 8) or
                        (this[0].toInt() and 0xFF)
                intValue.toFloat()
            }
            "UINT32_BE" -> {
                require(this.size >= 4) { "ByteArray must have at least 4 bytes for UINT32_BE" }
                val longValue = ((this[0].toLong() and 0xFF) shl 24) or
                        ((this[1].toLong() and 0xFF) shl 16) or
                        ((this[2].toLong() and 0xFF) shl 8) or
                        (this[3].toLong() and 0xFF)
                longValue.toFloat()
            }
            "UINT32_LE" -> {
                require(this.size >= 4) { "ByteArray must have at least 4 bytes for UINT32_LE" }
                val longValue = ((this[3].toLong() and 0xFF) shl 24) or
                        ((this[2].toLong() and 0xFF) shl 16) or
                        ((this[1].toLong() and 0xFF) shl 8) or
                        (this[0].toLong() and 0xFF)
                longValue.toFloat()
            }
            else -> throw IllegalArgumentException("Unknown format: $format. Supported: UINT16_BE, UINT16_LE, UINT24_BE, UINT24_LE, UINT32_BE, UINT32_LE")
        }
    }
}