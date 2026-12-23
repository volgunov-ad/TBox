package vad.dashing.tbox.mbcan

import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runtime loader for Android 10 vehicle JSON tables from firmware.
 *
 * Important: `send.json` / `receive.json` contain numeric IDs only.
 * We deliberately avoid heuristic semantic inference (no guessing).
 * Mapping uses:
 * 1) explicit overrides (empty by default),
 * 2) direct identity when requested id exists in firmware tables.
 */
object FirmwareVehicleJsonMapper {
    private const val TAG = "FirmwareVehicleMapper"
    private const val SEND_JSON_PATH = "/system/etc/adayo/vehicle/send.json"
    private const val RECEIVE_JSON_PATH = "/system/etc/adayo/vehicle/receive.json"

    // Direct VHAL telemetry property ids used by Android10VhalRepository.
    const val VHAL_ENGINE_RPM_PROPERTY_ID = 289_414_951 // R_0900_EMS_1_EngineSpd
    const val VHAL_ENGINE_TEMPERATURE_PROPERTY_ID = 289_414_949 // R_0900_EMS1G_EngineCoolantTemperture
    /**
     * A10 vehicle speed: stock SystemSettings `AdayoCanManager` source.
     * INT32 km/h as-is (not CAN raw/16).
     */
    const val VHAL_CAR_SPEED_PROPERTY_ID = 557_845_547 // MCU_REPLY_SPEED
    /** @deprecated Alias of [VHAL_CAR_SPEED_PROPERTY_ID]. */
    const val VHAL_MCU_REPLY_SPEED_PROPERTY_ID = VHAL_CAR_SPEED_PROPERTY_ID
    /**
     * A10 AccStatus: Dual MCU path (same family as [VHAL_CAR_SPEED_PROPERTY_ID]).
     * Scale is 0…3, not A9 AccStatus 4/5 — see [AccStatusDomain.decodeMcuReply].
     */
    const val VHAL_MCU_REPLY_ACC_STATUS_PROPERTY_ID = 557_845_540 // MCU_REPLY_ACC_STATUS
    /** CEM key position: 0 off / 1 ACC / 2 ON / 3 crank. Same scale as A9 getIgnSts(). */
    const val VHAL_CEM_KEY_STS = 289_412_126 // R_0400_CEM_2_KeySts
    /**
     * A10 steering wheel angle: MCU path (same family as [VHAL_CAR_SPEED_PROPERTY_ID]).
     * INT32 degrees as-is; rate (°/s) not provided by this property.
     */
    const val VHAL_STEERING_WHEEL_ANGLE_PROPERTY_ID = 557_845_548 // MCU_REPLY_STEERING_WHEEL_ANGLE
    /** AAOS gear selection (stock `CarSensorManager.SENSOR_TYPE_GEAR`). */
    const val VHAL_GEAR_SELECTION_PROPERTY_ID = 289_408_000 // GEAR_SELECTION
    /** AAOS current gear (alternate; same PRND bitmask). */
    const val VHAL_CURRENT_GEAR_PROPERTY_ID = 289_408_001 // CURRENT_GEAR
    /** CEM reverse gear switch. */
    const val VHAL_REVERSE_GEAR_SWITCH_PROPERTY_ID = 289_412_135 // R_0400_CEM_2_ReverseGearSwitch
    /** CEM hazard warning light switch status. */
    const val VHAL_HAZARD_LIGHT_SW_PROPERTY_ID = 289_412_154 // R_0400_CEM_1_HazardLightSW
    /** Left turn lamp status (blinks with load). */
    const val VHAL_LH_TURN_LIGHT_STS_PROPERTY_ID = 289_412_254 // R_0404_CEM_2_LHTurnlightSts
    /** Right turn lamp status (blinks with load). */
    const val VHAL_RH_TURN_LIGHT_STS_PROPERTY_ID = 289_412_255 // R_0404_CEM_2_RHTurnlightSts
    /** Left direction indicator (stable while stalk engaged; preferred for DR). */
    const val VHAL_DIRECTION_IND_LEFT_PROPERTY_ID = 289_412_258 // R_0404_CEM_2_DirectionIndLeft
    /** Right direction indicator (stable while stalk engaged; preferred for DR). */
    const val VHAL_DIRECTION_IND_RIGHT_PROPERTY_ID = 289_412_259 // R_0404_CEM_2_DirectionIndRight
    const val VHAL_FUEL_LEVEL_PROPERTY_ID = 289_414_929 // R_0900_ICM_1_FuelLevel
    const val VHAL_TOTAL_ODOMETER_KM_PROPERTY_ID = 289_414_930 // R_0900_ICM_1_TotalOdometer_Km
    const val VHAL_LHF_PULSE_COUNTER_PROPERTY_ID = 289_412_182 // R_0400_ESP_5_LHFPulseCounter
    const val VHAL_RHF_PULSE_COUNTER_PROPERTY_ID = 289_412_179 // R_0400_ESP_5_RHFPulseCounter
    const val VHAL_LHR_PULSE_COUNTER_PROPERTY_ID = 289_412_175 // R_0400_ESP_5_LHRPulseCounter
    const val VHAL_RHR_PULSE_COUNTER_PROPERTY_ID = 289_412_177 // R_0400_ESP_5_RHRPulseCounter
    /** Lateral acceleration (`R_0900_YAS_1_LateraAccaleleration`). */
    const val VHAL_YAS_LATERAL_ACCELERATION_PROPERTY_ID = 289_414_960
    /** Instant fuel L/100km counter; UI = raw / 10. */
    const val VHAL_FUEL_ROLLING_COUNTER_PROPERTY_ID = 289_414_918 // R_0900_ICM_6_FuelRollingCounter
    /** Cluster average fuel L/100km; UI = raw / 10. */
    const val VHAL_AVERAGE_FUEL_CONSUME_PROPERTY_ID = 289_414_933 // R_0900_ICM_4_AverageFuelConsume
    /** Distance to next maintenance, km as-is. */
    const val VHAL_MAINTENANCE_TIPS_PROPERTY_ID = 289_414_920 // R_0900_ICM_6_Maintenance_tips
    /** Distance to empty, km as-is. */
    const val VHAL_DISTANCE_TO_EMPTY_KM_PROPERTY_ID = 289_414_938 // R_0900_ICM_4_DistenceToEmpty_Km
    /** Cabin PM2.5 density (inside). */
    const val VHAL_PM25_INDENSITY_PROPERTY_ID = 289_412_224 // R_0400_PM2_5_Indensity
    /** Outside PM2.5 density. */
    const val VHAL_PM25_OUTDENSITY_PROPERTY_ID = 289_412_226 // R_0400_PM2_5_Outdensity
    const val VHAL_EXTERNAL_TEMPERATURE_RAW_PROPERTY_ID = 289_412_223 // R_0400_CEM_IPM_3_ExternalTemperatureRaw
    const val VHAL_LF_TYRE_PRESSURE = 289_411_849 // R_0300_CEM_5_LFTyrePressure
    const val VHAL_RF_TYRE_PRESSURE = 289_411_850 // R_0300_CEM_5_RFTyrePressure
    const val VHAL_LR_TYRE_PRESSURE = 289_411_851 // R_0300_CEM_5_LRTyrePressure
    const val VHAL_RR_TYRE_PRESSURE = 289_411_852 // R_0300_CEM_5_RRTyrePressure
    const val VHAL_LF_TYRE_TEMPERATURE = 289_411_853 // R_0300_CEM_5_LFTyreTemperature
    const val VHAL_RF_TYRE_TEMPERATURE = 289_411_854 // R_0300_CEM_5_RFTyreTemperature
    const val VHAL_LR_TYRE_TEMPERATURE = 289_411_855 // R_0300_CEM_5_LRTyreTemperature
    const val VHAL_RR_TYRE_TEMPERATURE = 289_411_856 // R_0300_CEM_5_RRTyreTemperature
    const val VHAL_SLA_SPEED_LIMIT_RAW = 289_415_711 // R_0B00_FCM_2_SLASpdlimit
    const val VHAL_SLA_ON_OFF_STATUS = 289_415_709 // R_0B00_FCM_2_SLAOnOffsts
    const val VHAL_SLA_STATE = 289_415_708 // R_0B00_FCM_2_SLAState
    const val VHAL_SLA_ON_OFF_REQ = 289_415_947 // T_0B01_IHU_8_SLAOnOffReq
    const val VHAL_FRM_ACC_MODE = 289_415_689 // R_0B00_FRM_3_ACCMode
    const val VHAL_FRM_V_SET_DIS = 289_415_680 // R_0B00_FRM_3_VSetDis
    const val VHAL_FRM_DX_TAR_OBJ = 289_415_681 // R_0B00_FRM_3_DxTarObj
    const val VHAL_FRM_OBJ_VALID = 289_415_683 // R_0B00_FRM_3_ObjValid
    /** Conventional CCS status (2-bit); A9 Gasped [nCruiseControlStatus] analog. */
    const val VHAL_EMS_CRUISE_CONTROL_STATUS = 289_414_945 // R_0900_EMS_1_CruiseControlStatus
    /**
     * EMS accelerator pedal position — **raw 0…255** (not percent).
     * Decode: `% = raw × 100 / 255` via [PedalDomain.decodeVhalGasPedalPercent].
     */
    const val VHAL_EMS_GAS_PEDAL_POSITION = 289_414_943 // R_0900_EMS_1_GasPedalPosition
    /** EMS accelerator invalid flag; 0 = valid. */
    const val VHAL_EMS_GAS_PEDAL_POSITION_INVALID = 289_414_944 // R_0900_EMS_1_GasPedalPositionInvalidData
    /** CEM brake pedal 1-bit status. */
    const val VHAL_CEM_BRAKE_PEDAL_STS = 289_412_311 // R_0400_CEM_2_BrakePedalSts
    /** CEM front wiper operating mode (TTG 0 Off / 1 INT / 2 Low / 3 High). */
    const val VHAL_CEM_WIPER_STS = 289_412_138 // R_0400_CEM_2_WiperSts
    /** CEM rain detected (electrical S_RAIN 0x1 = TRUE). */
    const val VHAL_CEM_RAIN_DETECTED = 289_412_139 // R_0400_CEM_2_RainDetected
    /** CEM high beam status 1-bit (1 on / 0 off). */
    const val VHAL_CEM_HIGH_BEAM_STS = 289_412_252 // R_0404_CEM_2_HighBeamSts
    /**
     * CEM DRL status. A10 scale is assumed CEM 1-bit (1 on / 0 off), same family as
     * [VHAL_CEM_HIGH_BEAM_STS]. Not confirmed on this car: DRL journals are A9 (2 on / 1 off).
     */
    const val VHAL_CEM_DRL_STS = 289_412_249 // R_0404_CEM_2_DRLSts
    /**
     * ICM EPB warning lamp status — best-effort A10 proxy for A9 BCM EPB park lamp.
     * Scale assumed CEM 1-bit (1 on / 0 off); confirm on car.
     */
    const val VHAL_ICM_EPB_WARNING_LAMP_STS = 289_414_965 // R_0900_ICM_7_EPBWarningLampSts
    /**
     * ICM engine oil pressure warning lamp.
     * Scale assumed CEM 1-bit (1 warning / 0 ok); confirm on car.
     */
    const val VHAL_ICM_ENGINE_OIL_PRESSURE = 289_414_935 // R_0900_ICM_4_Engine_Oil_Pressure
    /**
     * ICM brake fluid level warning lamp (OEM typo Fuel=Fluid).
     * Scale assumed CEM 1-bit (1 warning / 0 ok); confirm on car.
     */
    const val VHAL_ICM_BRAKE_FLUID_LEVEL = 289_414_936 // R_0900_ICM_4_Brake_Fuel_Level
    /** GSM current gear shift position (numeric gear). */
    const val VHAL_GSM_GEAR_SHIFT_POS = 289_414_947 // R_0900_GSM_GearShiftPos (verify name on HU)
    /** EMS target / prepared gear position. */
    const val VHAL_EMS_TARGET_GEAR_POSITION = 289_414_953 // R_0900_EMS_TargetGearPosition
    const val VHAL_SUNSHADE_CMD_STS = 289_412_302 // R_0402_CEM_Abat_VentCMDSts
    const val VHAL_SUNROOF_CMD_STS = 289_412_303 // R_0402_CEM_PSRFCMDSts
    const val VHAL_FL_WIN_POSITION = 289_412_305 // R_0402_CEM_4_FL_WIN_Position
    const val VHAL_FR_WIN_POSITION = 289_412_308 // R_0402_CEM_4_FR_WIN_Position
    const val VHAL_RL_WIN_POSITION = 289_412_307 // R_0402_CEM_4_RL_WIN_Position
    const val VHAL_RR_WIN_POSITION = 289_412_306 // R_0402_CEM_4_RR_WIN_Position
    /** CEM_2 door ajar (preferred production family near PLG trunk). */
    const val VHAL_CEM2_DRIVER_DOOR_STS = 289_412_271 // R_0402_CEM_2_DriverDoorSts
    const val VHAL_CEM2_PSNGR_DOOR_STS = 289_412_270 // R_0402_CEM_2_PsngrDoorSts
    const val VHAL_CEM2_LHR_DOOR_STS = 289_412_266 // R_0402_CEM_2_LHRdoorSts
    const val VHAL_CEM2_RHR_DOOR_STS = 289_412_267 // R_0402_CEM_2_RHRDoorSts
    const val VHAL_CEM2_HOOD_STS = 289_412_269 // R_0402_CEM_2_HoodSts
    /** ICM_1 seat-belt warning (driver / passenger). Scale TBD on car. */
    const val VHAL_ICM1_DRIVER_SEAT_BELT_WARNING = 289_414_928 // R_0900_ICM_1_DriverSeatBeltWarningSts
    const val VHAL_ICM1_PASSENGER_SEAT_BELT_WARNING = 289_414_927 // R_0900_ICM_1_PassengerSeatBeltWarningSt
    const val VHAL_MFS_CRUISE_CONTROL = 289_415_956 // T_0B01_MFS_Cruise_Control
    const val VHAL_MFS_CANCEL = 289_415_954 // T_0B01_MFS_Cancel
    const val VHAL_MFS_RES_PLUS = 289_415_953 // T_0B01_MFS_RESPlus
    const val VHAL_MFS_SET_MINUS = 289_415_960 // T_0B01_MFS_SETMinus
    /** A10 main volume (`AUDIO_CURRENT_MAIN_VOLUME`), read and write. */
    const val VHAL_AUDIO_MAIN_VOLUME_ID = 557_849_090
    /** A10 volume-vs-speed mode request (`AUDIO_VOL_VSC_MOD_REQ`), read and write. */
    const val VHAL_AUDIO_VOL_VSC_MOD_REQ_ID = 557_849_227

    private data class Tables(
        val sendIds: Set<Int>,
        val receiveIds: Set<Int>,
    )

    @Volatile
    private var cached: Tables? = null

    /**
     * Explicit verified translations between legacy mbCAN ids and firmware ids.
     *
     * Evidence source:
     * - D:\Dashing\AirConditioning\sources\android\car\VehiclePropertyIds.java
     * - D:\Dashing\CarSettings\sources\android\car\VehiclePropertyIds.java
     * - usage in AirConditioning / CarSettings app sources (setIntProperty/getIntProperty).
     */
    private val explicitWriteIdMap: Map<Int, Int> = mapOf(
        // MBVehicleProperty.eVEHICLE_SET_MFS_HEAT_SWITCH
        MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH to 289412679, // T_0401_SET_MFS_Heat
        // MBVehicleProperty.eVEHICLE_SET_WIPER_MAINTENANCE_SWITCH
        MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH to 289412682, // T_0401_SET_Wiper_Maintenance
        // MBVehicleProperty.eVEHICLE_SET_PAS_SWITCH
        MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH to 289415942, // T_0B01_SET_PAS_Switch
        // MBVehicleProperty.eVEHICLE_AVH_SWITCH
        MbCanKnownVehiclePropertyId.AVH_SWITCH to 289415945, // T_0B01_AVH_ON_OFF
        // MBVehicleProperty.eVEHICLE_HDC_SWITCH
        MbCanKnownVehiclePropertyId.HDC_SWITCH to 289415944, // T_0B01_HDC_ON_OFF
        // MBVehicleProperty.eVEHICLE_ESCOFF_SWITCH
        MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH to 289415943, // T_0B01_ESCOFF_ON_OFF
        // MBVehicleProperty.eVEHICLE_LIGHTCONTROL — stock mode StateFlow uses write-echo lightSts
        MbCanKnownVehiclePropertyId.LIGHTCONTROL to 289412613, // T_0405_SET_Lightcontrol
        // MBVehicleProperty.eVEHICLE_REARFOGLIGHT
        MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT to 289412612, // T_0405_SET_Rearfoglight
        MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK to 289412661,
        MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK to 289412660,
        MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY to 289412656,
        MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE to 289412608,
        MbCanKnownVehiclePropertyId.DEFENCES_PROMPT to 289412668,
        MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY to 289412688,
        MbCanKnownVehiclePropertyId.REAR_WIPER to 289412681,
        MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST to 289412610,
        MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT to 289412665,
        // MBVehicleProperty.eVEHICLE_PROPERTY_LAS_MODE_SELECTION
        MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION to 289415946, // T_0B01_IHU_8_LDWLKA_LaneAssit_TypeReq
        // MBVehicleProperty.eVEHICLE_PROPERTY_TJA_ICA
        MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH to 289415939, // T_0B01_IHU_8_TJA_ICA_ON_OFF
        // MBVehicleProperty.eDVD_LDWSWITCH
        MbCanKnownVehiclePropertyId.LDW_SWITCH to 289415056, // T_0901_IHU_3_LDWSwitch
        // MBVehicleProperty.eTIMEGAPSET1REQ
        MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET to 289415938, // T_0B01_IHU_8_TimeGapSet1Req
        MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION to 289415055, // T_0901_IHU_3_BSDSwitch
        MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING to 289415065,
        MbCanKnownVehiclePropertyId.FCW_SWITCH to 289415937,
        MbCanKnownVehiclePropertyId.ACC_AUTOBRAKE_SWITCH to 289415941,
        MbCanKnownVehiclePropertyId.SAFE_DISTANCE_WARNING to 289415940,
        MbCanKnownVehiclePropertyId.FCW_SENSITIVITY to 289415936,
        MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL to 289415949,
        // MBVehicleProperty.eVEHICLE_PROPERTY_ID_HEADLIGHTS_SWITCH (HMA, 19)
        MbCanKnownVehiclePropertyId.HMA_SWITCH to 289415948, // T_0B01_IHU_8_HMAOnOffReq
        // MBVehicleProperty.eHVAC_CUSTOM
        MbCanKnownVehiclePropertyId.HVAC_CUSTOM to 289415317, // T_0201_SET_IPMCustom_Air_Conditioning
        // MBVehicleProperty.eVEHICLE_SET_RRM_ACMAX_REQ
        MbCanKnownVehiclePropertyId.HVAC_AC_MAX to 289412714, // T_0401_SET_IHU_ACMAXReq
        // MBVehicleProperty.eVHEICEL_FRONTWINDSCREEN_HEAT
        MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH to 289415309, // T_0201_SET_FrontWindscreenHeatiReq
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_FAN_DIRECTION
        MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION to 289415298, // T_0201_IHU_5_ModeAdjust_Req
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_DEFROSTER (rear window + mirrors)
        MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH to 289415299, // T_0201_IHU_5_RearDefrostSwitch_Req
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_AIR_RECIRCULATION
        MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION to 289415302, // T_0201_IHU_5_CirculationMode_Req
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_POWER
        MbCanKnownVehiclePropertyId.HVAC_POWER to 289415300, // T_0201_IHU_5_ACRequestCommand
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_BLOWER_DELAY — AC clean when locked
        MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY to 289412666, // T_0401_IHU_1_DVD_SET_IPM_Blower_Delay
        // MBVehicleProperty.eHVAC_AUTO_STATE
        MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE to 289415311, // T_0201_IHU_5_AutoState
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_AQS
        MbCanKnownVehiclePropertyId.HVAC_AQS to 289415310, // T_0201_IHU_5_AnionPurify_Req
        MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH to 289412677,
        MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED to 289412667,
        MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH to 289412704,
        MbCanKnownVehiclePropertyId.HUD_SWITCH to 289412716,
        MbCanKnownVehiclePropertyId.HUD_HEIGHT to 289412717,
        MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS to 289412719,
        MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE to 289412718,
        MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS to 289412723,
        MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE to 289415088, // T_0901_IHU_SET_ICMBrightnessMode
        MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL to 289415087, // T_0901_IHU_ICMBrightnessManualAdj
        MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET to 289415091, // T_0901_IHU_21_OverspeedAlarm_Set
        MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT to 289415313, // T_0201_IHU_5_L_Set_Temperature
        MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT to 289415314, // T_0201_IHU_5_R_Set_Temperature
        MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED to 289415296, // T_0201_IHU_5_BlowSpeedLevel_Req
        MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF to 289415301, // T_0201_IHU_5_FrontOFF_Req
        MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH to 289415308, // T_0201_IHU_5_SyncSwtich_Req
        MbCanKnownVehiclePropertyId.TRUNK_PLG_CONTROL to 289412638, // T_0403_SET_PLG_Control
        MbCanKnownVehiclePropertyId.MIRROR_FOLD_SWITCH to 289412705, // T_0401_SET_Mirror_Fold_Switch
        MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW to 289412657, // T_0401_IHU_1_DVD_SET_Mirror_Fold
        MbCanOemVehiclePropertyId.STATIC_EFFECT to 289_412_623, // T_0407_IHU_6_SET_StaticEffect
        MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT to 289_412_624, // T_0407_IHU_6_SET_ControlSwitch
        MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR to 289_412_625, // T_0407_IHU_6_SET_Static_Colour
        MbCanOemVehiclePropertyId.BRIGHTNESS to 289_412_626, // T_0407_IHU_6_SET_Apiluminance
        MbCanOemVehiclePropertyId.SET_64COLOUR to 289_412_627, // T_0407_IHU_6_SET_64Colour
        MbCanKnownVehiclePropertyId.SUNSHADE_POS to 289412652, // T_0403_SET_Abat_VentCMD
        MbCanKnownVehiclePropertyId.SUNROOF_CONTROL to 289412653, // T_0403_SET_PSRFCMD
        MbCanKnownVehiclePropertyId.WINDOW_FL_POS to 289415306, // T_0201_IHU_5_FLWindowCon_Req
        MbCanKnownVehiclePropertyId.WINDOW_FR_POS to 289415307, // T_0201_IHU_5_FRWindowCon_Req
        MbCanKnownVehiclePropertyId.WINDOW_RL_POS to 289415305, // T_0201_IHU_5_LRWindowCon_Req
        MbCanKnownVehiclePropertyId.WINDOW_RR_POS to 289415312, // T_0201_IHU_5_RRWindowCon_Req
        MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH to 289415316, // T_0201_SET_FLSeatHeatVentSwReq
        MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH to 289415315, // T_0201_SET_FRSeatHeatVentSwReq
        MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH to 289415345, // T_0203_SET_LRSeatHeatVentSwReq
        MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH to 289415344, // T_0203_SET_RRSeatHeatVentSwReq
        // Car settings (drive/eps)
        MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE to 289412662, // T_0401_IHU_1_DVD_SET_EPSmode
        MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE to 289412695, // T_0401_IHU_9_DriveMode
        MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET to 289412692, // T_0401_IHU_9_DriveMode_6DCT_Wet
        MbCanKnownVehiclePropertyId.VEHICLE_TSR_SWITCH to VHAL_SLA_ON_OFF_REQ,
        MbCanKnownVehiclePropertyId.MFS_CRUISE_CONTROL to VHAL_MFS_CRUISE_CONTROL,
        MbCanKnownVehiclePropertyId.MFS_CANCEL to VHAL_MFS_CANCEL,
        MbCanKnownVehiclePropertyId.MFS_RES_PLUS to VHAL_MFS_RES_PLUS,
        MbCanKnownVehiclePropertyId.MFS_SET_MINUS to VHAL_MFS_SET_MINUS,
        // Ambient light — stock A10 CarAmbientLightFragment / MainServer.intProperty(T_0407_IHU_6_SET_*)
        MbCanOemVehiclePropertyId.WELCOME_LAMP to 289_412_618, // T_0407_IHU_6_SET_WelcomeWaterLamp
        MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE to 289_412_619, // T_0407_IHU_6_SET_AssociatedDriverMode
        MbCanOemVehiclePropertyId.MUSICAL_RHYTHM to 289_412_620, // T_0407_IHU_6_SET_Music
    )

    /**
     * Audio translations live in their own map: `MBAudioProperty` ordinals collide with
     * `MBVehicleProperty` ones (VOLUME **2** = DOOR_IGNOFF_UNLOCK, VOLUME_SPEED **13** =
     * DOOR_OPEN_WARNING), and a shared `Map<Int, Int>` let the later audio entry win.
     */
    private val explicitAudioWriteIdMap: Map<Int, Int> = mapOf(
        MbCanKnownAudioPropertyId.VOLUME to VHAL_AUDIO_MAIN_VOLUME_ID, // AUDIO_CURRENT_MAIN_VOLUME
        MbCanKnownAudioPropertyId.VOLUME_SPEED to VHAL_AUDIO_VOL_VSC_MOD_REQ_ID, // AUDIO_VOL_VSC_MOD_REQ
    )

    private val explicitAudioReadIdMap: Map<Int, Int> = mapOf(
        MbCanKnownAudioPropertyId.VOLUME to VHAL_AUDIO_MAIN_VOLUME_ID, // AUDIO_CURRENT_MAIN_VOLUME
        MbCanKnownAudioPropertyId.VOLUME_SPEED to VHAL_AUDIO_VOL_VSC_MOD_REQ_ID, // AUDIO_VOL_VSC_MOD_REQ
    )

    private val explicitReadIdMap: Map<Int, Int> = mapOf(
        // MBVehicleProperty.eVEHICLE_SET_MFS_HEAT_SWITCH
        MbCanKnownVehiclePropertyId.STEERING_WHEEL_HEAT_SWITCH to 289412111, // R_0400_RBCM_MFS_HeatSts
        // MBVehicleProperty.eVEHICLE_SET_WIPER_MAINTENANCE_SWITCH
        MbCanKnownVehiclePropertyId.WIPER_MAINTENANCE_SWITCH to 289412194, // R_0400_CEM_Wiper_MaintenanceSts
        // MBVehicleProperty.eVEHICLE_SET_PAS_SWITCH
        MbCanKnownVehiclePropertyId.PARKING_RADAR_SWITCH to 289412233, // R_0400_CEM_RAD1_Pas_Switch
        // MBVehicleProperty.eVEHICLE_AVH_SWITCH
        MbCanKnownVehiclePropertyId.AVH_SWITCH to 289412184, // R_0400_ESP_3_AVHSts
        // MBVehicleProperty.eVEHICLE_HDC_SWITCH
        MbCanKnownVehiclePropertyId.HDC_SWITCH to 289412117, // R_0400_ESP_1_HDCCtrlSts
        // MBVehicleProperty.eVEHICLE_ESCOFF_SWITCH
        MbCanKnownVehiclePropertyId.ESP_OFF_SWITCH to 289412118, // R_0400_ESP_1_VDCControlSts
        // MBVehicleProperty.eVEHICLE_LIGHTCONTROL — stock CarSettings lightSts listens to SET echo
        // (R_0404_CEM_2_LowBeamSts 289412250 is binary low-beam status, not the 1..4 mode).
        MbCanKnownVehiclePropertyId.LIGHTCONTROL to 289412613, // T_0405_SET_Lightcontrol
        // MBVehicleProperty.eVEHICLE_REARFOGLIGHT
        MbCanKnownVehiclePropertyId.REAR_FOG_LIGHT to 289412136, // R_0400_CEM_2_RearFogLightSts
        MbCanKnownVehiclePropertyId.DOOR_AUTO_LOCK to 289412149,
        MbCanKnownVehiclePropertyId.DOOR_IGNOFF_UNLOCK to 289412143,
        MbCanKnownVehiclePropertyId.HEADLIGHTS_HOMELIGHT_DELAY to 289412130,
        MbCanKnownVehiclePropertyId.DRIVER_UNLOCK_MODE to 289412214,
        MbCanKnownVehiclePropertyId.DEFENCES_PROMPT to 289412144,
        MbCanKnownVehiclePropertyId.WIPER_SENSITIVITY to 289412140,
        MbCanKnownVehiclePropertyId.REAR_WIPER to 289412193,
        MbCanKnownVehiclePropertyId.HIGHBEAM_ADJUST to 289412261,
        MbCanKnownVehiclePropertyId.TURN_FLASH_COUNT to 289412257,
        // MBVehicleProperty.eVEHICLE_PROPERTY_LAS_MODE_SELECTION
        MbCanKnownVehiclePropertyId.LAS_MODE_SELECTION to 289415706, // R_0B00_FCM_2_LDWLKA_LaneAssitfeedback
        // MBVehicleProperty.eVEHICLE_PROPERTY_TJA_ICA
        MbCanKnownVehiclePropertyId.TJA_ICA_SWITCH to 289415716, // R_0B00_FCM_2_TJA_ICA_ON_OFF_Sts
        // MBVehicleProperty.eDVD_LDWSWITCH
        MbCanKnownVehiclePropertyId.LDW_SWITCH to 289415717, // R_0B00_FCM_2_LDWOnOffSts
        // Live ACC gap is the cluster status, same 0/1/2 table as stock launcher.
        // DVD echo R_0B00_FRM_3_TimeGapSet_DVD (289415688) is the sibling 2-bit signal.
        MbCanKnownVehiclePropertyId.ACC_TIME_GAP_SET to 289415687, // R_0B00_FRM_3_TimeGapSet_ICM
        MbCanKnownVehiclePropertyId.BLIND_AREA_DETECTION to 289415723, // R_0B00_SRR_1_BSDState
        MbCanKnownVehiclePropertyId.DOOR_OPEN_WARNING to 289415729,
        MbCanKnownVehiclePropertyId.FCW_SWITCH to 289415696,
        MbCanKnownVehiclePropertyId.ACC_AUTOBRAKE_SWITCH to 289415698,
        MbCanKnownVehiclePropertyId.SAFE_DISTANCE_WARNING to 289415699,
        MbCanKnownVehiclePropertyId.FCW_SENSITIVITY to 289415697,
        MbCanKnownVehiclePropertyId.LAS_SENSITIVITY_LEVEL to 289415707,
        // MBVehicleProperty.eVEHICLE_PROPERTY_ID_HEADLIGHTS_SWITCH (HMA, 19)
        MbCanKnownVehiclePropertyId.HMA_SWITCH to 289415702, // R_0B00_FCM_2_HMAOnOffsts
        // MBVehicleProperty.eHVAC_CUSTOM
        MbCanKnownVehiclePropertyId.HVAC_CUSTOM to 289415186, // R_0200_CEM_IPM_Custom_Air_Conditioning
        // MBVehicleProperty.eVEHICLE_SET_RRM_ACMAX_REQ
        MbCanKnownVehiclePropertyId.HVAC_AC_MAX to 289412209, // R_0400_CEM_IPM_3_ACMAXReq_Sts
        // MBVehicleProperty.eVHEICEL_FRONTWINDSCREEN_HEAT
        MbCanKnownVehiclePropertyId.FRONT_WINDSCREEN_HEAT_SWITCH to 289412114, // R_0400_RBCM_FGHeat_Request_CommandFeedb
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_FAN_DIRECTION
        MbCanKnownVehiclePropertyId.HVAC_FAN_DIRECTION to 289415174, // R_0200_CEM_IPM_FrontBlowModeSts
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_DEFROSTER (rear window + mirrors)
        MbCanKnownVehiclePropertyId.HVAC_DEFROSTER_SWITCH to 289415177, // R_0200_CEM_IPM_RearDefrosts
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_AIR_RECIRCULATION
        MbCanKnownVehiclePropertyId.HVAC_AIR_RECIRCULATION to 289415172, // R_0200_CEM_IPM_RecyMode
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_POWER
        MbCanKnownVehiclePropertyId.HVAC_POWER to 289415180, // R_0200_CEM_IPM_AC_DisplaySts
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_BLOWER_DELAY — AC clean when locked
        MbCanKnownVehiclePropertyId.HVAC_BLOWER_DELAY to 289415189, // R_0200_CEM_IPM_Blower_DelaySts
        // MBVehicleProperty.eHVAC_AUTO_STATE
        MbCanKnownVehiclePropertyId.HVAC_AUTO_STATE to 289415182, // R_0200_CEM_IPM_FrontAutoACSts
        // MBVehicleProperty.eVEHICLE_PROPERTY_HVAC_AQS
        MbCanKnownVehiclePropertyId.HVAC_AQS to 289415191, // R_0200_CEM_IPM_AnionPurify
        MbCanKnownVehiclePropertyId.POWER_FIRST_BREATH to 289415188,
        MbCanKnownVehiclePropertyId.BT_REDUCED_WIND_SPEED to 289415190,
        MbCanKnownVehiclePropertyId.HVAC_VENTILATION_AUTO_SWITCH to 289415187,
        MbCanKnownVehiclePropertyId.HUD_SWITCH to 289412235,
        MbCanKnownVehiclePropertyId.HUD_HEIGHT to 289412236,
        MbCanKnownVehiclePropertyId.HUD_BRIGHTNESS to 289412238,
        MbCanKnownVehiclePropertyId.HUD_DISPLAY_MODE to 289412239,
        MbCanKnownVehiclePropertyId.HUD_AUTO_BRIGHTNESS to 289412243,
        MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MODE to 289415088, // T_0901_IHU_SET_ICMBrightnessMode
        // Stock SystemSettings MeterLightFragment reads/writes the T_0901 echo itself.
        MbCanKnownVehiclePropertyId.ICM_BRIGHTNESS_MANUAL to 289415087, // T_0901_IHU_ICMBrightnessManualAdj
        MbCanKnownVehiclePropertyId.OVERSPEED_ALARM_SET to 289415091, // write echo / stock read
        MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_LEFT to 289415169, // R_0200_CEM_IPM_FLTempsts
        MbCanKnownVehiclePropertyId.HVAC_TEMPERATURE_RIGHT to 289415168, // R_0200_CEM_IPM_FRTempsts
        MbCanKnownVehiclePropertyId.HVAC_FAN_SPEED to 289415171, // R_0200_CEM_IPM_FrontBlowSpdCtrlsts
        MbCanKnownVehiclePropertyId.HVAC_FRONT_OFF to 289415175, // R_0200_CEM_IPM_FrontOFFSts
        MbCanKnownVehiclePropertyId.HVAC_SYNC_SWITCH to 289415181, // R_0200_CEM_IPM_SyncSts
        MbCanKnownVehiclePropertyId.TRUNK_REAR_DOOR_MOVE_DIR to 289412272, // R_0402_PLG_1_RearDoorMoveDir
        MbCanKnownVehiclePropertyId.TRUNK_STATUS to 289412273, // R_0402_PLG_1_RearDoorStatus
        MbCanKnownVehiclePropertyId.MIRROR_AUTOFOLD_SW to 289412131, // R_0400_CEM_2_Mirror_Fold_Sts
        // Ambient light status (stock CarAmbientLightFragment LiveData sources)
        MbCanOemVehiclePropertyId.SET_64COLOUR to 289_412_156, // R_0400_CEM_ALM_1_STAT_64Colour
        MbCanOemVehiclePropertyId.WELCOME_LAMP to 289_412_166, // R_0400_CEM_ALM_1_STAT_WelcomeWaterLamp
        MbCanOemVehiclePropertyId.MUSICAL_RHYTHM to 289_412_168, // R_0400_CEM_ALM_1_STAT_Music
        MbCanOemVehiclePropertyId.ATMO_LIGHT_ASSOCIATE_DRIVING_MODE to 289_412_167, // R_0400_CEM_ALM_1_STAT_AssociatedWithDriverMode
        MbCanOemVehiclePropertyId.STATIC_EFFECT to 289_412_158, // R_0400_CEM_ALM_1_STAT_StaticEffect
        MbCanOemVehiclePropertyId.ATMO_LIGHT_BRIGHT to 289_412_159, // R_0400_CEM_ALM_1_STAT_ControlSwitch
        MbCanOemVehiclePropertyId.ATMO_LIGHT_COLOR to 289_412_160, // R_0400_CEM_ALM_1_STAT_Static_Colour
        MbCanOemVehiclePropertyId.BRIGHTNESS to 289_412_161, // R_0400_CEM_ALM_1_STAT_Apiluminance
        MbCanKnownVehiclePropertyId.SUNSHADE_POS to 289412302, // R_0402_CEM_Abat_VentCMDSts
        MbCanKnownVehiclePropertyId.SUNROOF_CONTROL to 289412303, // R_0402_CEM_PSRFCMDSts
        MbCanKnownVehiclePropertyId.WINDOW_FL_POS to 289412305, // R_0402_CEM_4_FL_WIN_Position
        MbCanKnownVehiclePropertyId.WINDOW_FR_POS to 289412308, // R_0402_CEM_4_FR_WIN_Position
        MbCanKnownVehiclePropertyId.WINDOW_RL_POS to 289412307, // R_0402_CEM_4_RL_WIN_Position
        MbCanKnownVehiclePropertyId.WINDOW_RR_POS to 289412306, // R_0402_CEM_4_RR_WIN_Position
        // Seat states
        MbCanKnownVehiclePropertyId.FRONT_LEFT_SEAT_HEAT_VENT_SWITCH to 289415193, // R_0200_CEM_IPM_FLSeatHeatVentSwSts
        MbCanKnownVehiclePropertyId.FRONT_RIGHT_SEAT_HEAT_VENT_SWITCH to 289415192, // R_0200_CEM_IPM_FRSeatHeatVentSwSts
        MbCanKnownVehiclePropertyId.REAR_LEFT_SEAT_HEAT_SWITCH to 289415203, // R_0202_RBCM_2_LRSeatHeatVentSwSts
        MbCanKnownVehiclePropertyId.REAR_RIGHT_SEAT_HEAT_SWITCH to 289415202, // R_0202_RBCM_2__RRSeatHeatVentSwSts
        // Car settings (drive/eps)
        MbCanKnownVehiclePropertyId.VEHICLE_PROPERTY_EPS_MODE to 289412124, // R_0400_EPS_1_EPSModeSts
        MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE to 289412123, // R_0400_TCU_G_DriverMode_7
        MbCanKnownVehiclePropertyId.VEHICLE_DRIVEMODE_6DCT_WET to 289412692, // T_0401_IHU_9_DriveMode_6DCT_Wet
        MbCanKnownVehiclePropertyId.VEHICLE_TSR_SWITCH to VHAL_SLA_ON_OFF_STATUS,
    )

    fun resolveWritePropertyId(requestedPropertyId: Int): Int? {
        explicitWriteIdMap[requestedPropertyId]?.let { return it }
        val tables = loadTables() ?: return null
        return requestedPropertyId.takeIf { tables.sendIds.contains(it) }
    }

    /** Audio-bus translation: [MBAudioProperty] ordinal → VHAL id (see [explicitAudioWriteIdMap]). */
    fun resolveAudioWritePropertyId(requestedPropertyId: Int): Int? =
        explicitAudioWriteIdMap[requestedPropertyId]

    /** Audio-bus translation: [MBAudioProperty] ordinal → VHAL id (see [explicitAudioReadIdMap]). */
    fun resolveAudioReadPropertyId(requestedPropertyId: Int): Int? =
        explicitAudioReadIdMap[requestedPropertyId]

    /** True only for write mappings verified from stock HU apps, without firmware identity fallback. */
    fun hasExplicitWritePropertyId(requestedPropertyId: Int): Boolean =
        explicitWriteIdMap.containsKey(requestedPropertyId) ||
            resolveWindowWritePropertyIds(requestedPropertyId) != null

    /**
     * A10 window writes: one VHAL id per pane, or all four for [MbCanKnownVehiclePropertyId.WINDOW_POS].
     * A9 does not use these ids — it calls [MbCanEngineFacade.canSetWindowStatus].
     */
    fun resolveWindowWritePropertyIds(logicalId: Int): List<Int>? {
        if (logicalId == MbCanKnownVehiclePropertyId.WINDOW_POS) {
            return listOf(
                explicitWriteIdMap.getValue(MbCanKnownVehiclePropertyId.WINDOW_FL_POS),
                explicitWriteIdMap.getValue(MbCanKnownVehiclePropertyId.WINDOW_FR_POS),
                explicitWriteIdMap.getValue(MbCanKnownVehiclePropertyId.WINDOW_RL_POS),
                explicitWriteIdMap.getValue(MbCanKnownVehiclePropertyId.WINDOW_RR_POS),
            )
        }
        if (logicalId in BodyComfortWrite.WINDOW_PANE_IDS) {
            return listOf(explicitWriteIdMap.getValue(logicalId))
        }
        return null
    }

    /** Deep diagnostics: logical mbCAN id → verified A10 VHAL read id pairs (vehicle + audio). */
    fun explicitReadEntries(): List<Pair<Int, Int>> =
        explicitReadIdMap.map { it.key to it.value } + explicitAudioReadIdMap.map { it.key to it.value }

    /** Logical mbCAN id → verified A10 VHAL write id pairs (vehicle + audio). */
    fun explicitWriteEntries(): List<Pair<Int, Int>> =
        explicitWriteIdMap.map { it.key to it.value } + explicitAudioWriteIdMap.map { it.key to it.value }

    /** Explicit-map-only peek (no firmware send/receive.json probe); vehicle bus by default. */
    fun peekExplicitReadPropertyId(requestedPropertyId: Int, audio: Boolean = false): Int? =
        if (audio) explicitAudioReadIdMap[requestedPropertyId] else explicitReadIdMap[requestedPropertyId]

    /** Explicit-map-only peek (no firmware send/receive.json probe); vehicle bus by default. */
    fun peekExplicitWritePropertyId(requestedPropertyId: Int, audio: Boolean = false): Int? =
        if (audio) explicitAudioWriteIdMap[requestedPropertyId] else explicitWriteIdMap[requestedPropertyId]

    fun resolveReadPropertyId(requestedPropertyId: Int): Int? {
        explicitReadIdMap[requestedPropertyId]?.let { return it }
        val tables = loadTables() ?: return null
        return requestedPropertyId.takeIf { tables.receiveIds.contains(it) }
    }

    private fun loadTables(): Tables? {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val sendFile = File(SEND_JSON_PATH)
            val receiveFile = File(RECEIVE_JSON_PATH)
            if (!sendFile.isFile || !receiveFile.isFile) {
                Log.w(TAG, "Vehicle json files not found: $SEND_JSON_PATH / $RECEIVE_JSON_PATH")
                return null
            }
            val sendIds = runCatching { parseSendIds(sendFile.readText()) }.getOrElse {
                Log.e(TAG, "Failed to parse send.json: ${it.message}")
                emptySet()
            }
            val receiveIds = runCatching { parseReceiveIds(receiveFile.readText()) }.getOrElse {
                Log.e(TAG, "Failed to parse receive.json: ${it.message}")
                emptySet()
            }
            val tables = Tables(sendIds = sendIds, receiveIds = receiveIds)
            cached = tables
            return tables
        }
    }

    private fun parseSendIds(raw: String): Set<Int> {
        val root = JSONObject(raw)
        val send = root.optJSONArray("SendJSON") ?: JSONArray()
        val ids = linkedSetOf<Int>()
        for (i in 0 until send.length()) {
            val funcObj = send.optJSONObject(i) ?: continue
            val cmdMap = funcObj.optJSONArray("CmdMap") ?: continue
            for (j in 0 until cmdMap.length()) {
                val cmdObj = cmdMap.optJSONObject(j) ?: continue
                val cmdData = cmdObj.optJSONArray("cmdData") ?: continue
                for (k in 0 until cmdData.length()) {
                    val cd = cmdData.optJSONObject(k) ?: continue
                    val sendData = cd.optJSONArray("sendData") ?: continue
                    for (z in 0 until sendData.length()) {
                        val item = sendData.optJSONObject(z) ?: continue
                        item.takeIf { it.has("ID") }?.optInt("ID")?.let { ids.add(it) }
                    }
                }
            }
        }
        return ids
    }

    private fun parseReceiveIds(raw: String): Set<Int> {
        val root = JSONObject(raw)
        val receive = root.optJSONArray("ReceiveJSON") ?: JSONArray()
        val ids = linkedSetOf<Int>()
        for (i in 0 until receive.length()) {
            val funcObj = receive.optJSONObject(i) ?: continue
            val cmdMap = funcObj.optJSONArray("CmdMap") ?: continue
            for (j in 0 until cmdMap.length()) {
                val cmdObj = cmdMap.optJSONObject(j) ?: continue
                val rcvMap = cmdObj.optJSONArray("RcvMap") ?: continue
                for (k in 0 until rcvMap.length()) {
                    val item = rcvMap.optJSONObject(k) ?: continue
                    item.takeIf { it.has("ID") }?.optInt("ID")?.let { ids.add(it) }
                }
            }
        }
        return ids
    }
}
