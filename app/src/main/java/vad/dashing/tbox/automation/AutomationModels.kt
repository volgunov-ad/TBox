package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn

import java.util.UUID
import vad.dashing.tbox.AppLauncherLaunchMode
import vad.dashing.tbox.AUTOMATION_TRIGGER_WIDGET_TOGGLE_INT
import vad.dashing.tbox.DEFAULT_HTTP_REQUEST_WIDGET_YAML
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.freeform.FreeformLaunchBounds
import vad.dashing.tbox.freeform.FreeformLaunchSide

const val AUTOMATION_FORMAT_VERSION = 1
const val AUTOMATION_DEFAULT_HOLD_MS = 0L
const val AUTOMATION_MAX_HOLD_MS = 24L * 60L * 60L * 1_000L
const val AUTOMATION_DEFAULT_CONDITION_WAIT_MS = 0L
const val AUTOMATION_MAX_CONDITION_WAIT_MS = AUTOMATION_MAX_HOLD_MS
const val AUTOMATION_MAX_DELAY_MS = 24L * 60L * 60L * 1_000L
const val AUTOMATION_MIN_INTERVAL_MS = AUTOMATION_MIN_LAUNCH_INTERVAL_MS
const val AUTOMATION_DEFAULT_INTERVAL_MS = 60_000L
const val AUTOMATION_MAX_INTERVAL_MS = AUTOMATION_MAX_HOLD_MS
const val AUTOMATION_MAX_CONDITION_DEPTH = 6
const val AUTOMATION_MAX_ACTION_DEPTH = 6
const val AUTOMATION_MAX_ACTION_COUNT = 200
const val AUTOMATION_MAX_USER_MESSAGE_CHARS = 1_000
const val AUTOMATION_GEOFENCE_RADIUS_GAP_M = 10.0
const val AUTOMATION_GEOFENCE_DEFAULT_ZONE_RADIUS_M = 50.0
const val AUTOMATION_GEOFENCE_MAX_RADIUS_M = 1_000_000.0
const val AUTOMATION_SOLAR_MAX_OFFSET_MINUTES = 180
const val AUTOMATION_HARD_KEY_MIN_CODE = 0
const val AUTOMATION_HARD_KEY_MAX_CODE = 1023
const val AUTOMATION_HARD_KEY_DEBOUNCE_MS = 120L
/** Hold pressed this long (without release) → synthesized [AutomationHardKeyStatus.LONG]. */
const val AUTOMATION_HARD_KEY_LONG_PRESS_MS = 500L
/**
 * After a short release, wait this long for a second press before emitting
 * [AutomationHardKeyStatus.SINGLE]; a second press+release within the window emits
 * [AutomationHardKeyStatus.DOUBLE] instead.
 */
const val AUTOMATION_HARD_KEY_DOUBLE_TAP_MS = 400L

/**
 * Double-tap window for automation trigger tiles.
 * Same source as Compose [androidx.compose.foundation.combinedClickable] used by
 * other dashboard widgets: [android.view.ViewConfiguration.getDoubleTapTimeout].
 */
fun automationWidgetDoubleTapTimeoutMillis(): Long =
    android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

enum class AutomationSignalSource(val storageKey: String) {
    TBOX("tbox"),
    HEAD_UNIT("head_unit"),
    APP("app");

    companion object {
        fun fromStorageKey(raw: String?): AutomationSignalSource? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationSignalValueType {
    NUMBER,
    STATE,
    POSITION,
}

/**
 * Stable, non-localized identifiers available to triggers and conditions.
 *
 * Source support and user-facing labels live in [AutomationSignalCatalog]; keeping the IDs here
 * makes persisted rules independent from UI wording.
 */
enum class AutomationSignalId(
    val storageKey: String,
    val valueType: AutomationSignalValueType = AutomationSignalValueType.NUMBER,
) {
    ENGINE_RPM("engine_rpm"),
    CAR_SPEED("car_speed"),
    ENGINE_TEMPERATURE("engine_temperature"),
    OUTSIDE_TEMPERATURE("outside_temperature"),
    INSIDE_TEMPERATURE("inside_temperature"),
    FUEL_LEVEL_PERCENT("fuel_level_percent"),
    ODOMETER_KM("odometer_km"),
    CURRENT_FUEL_CONSUMPTION("current_fuel_consumption"),
    DISTANCE_TO_EMPTY_KM("distance_to_empty_km"),
    DISTANCE_TO_MAINTENANCE_KM("distance_to_maintenance_km"),
    VOLTAGE("voltage"),
    STEERING_ANGLE("steering_angle"),
    STEERING_SPEED("steering_speed"),
    CRUISE_SET_SPEED("cruise_set_speed"),
    GEAR_MODE("gear_mode", AutomationSignalValueType.STATE),
    ACC_STATUS("acc_status", AutomationSignalValueType.STATE),
    /** CEM key position: off / acc / on / crank. A9 getIgnSts, A10 CEM_2_KeySts. */
    IGNITION_KEY("ignition_key", AutomationSignalValueType.STATE),
    /** A9 HU power mode. 15 min is the post-key-off hold, not remote start. No A10 analog. */
    HU_SYSTEM_MODE("hu_system_mode", AutomationSignalValueType.STATE),
    ACC_CRUISE_STATE("acc_cruise_state", AutomationSignalValueType.STATE),
    CCS_CRUISE_STATE("ccs_cruise_state", AutomationSignalValueType.STATE),
    GAS_PEDAL("gas_pedal"),
    BRAKE_PEDAL("brake_pedal", AutomationSignalValueType.STATE),
    CURRENT_GEAR("current_gear"),
    TARGET_GEAR("target_gear"),
    FRONT_LEFT_WHEEL_PRESSURE("front_left_wheel_pressure"),
    FRONT_RIGHT_WHEEL_PRESSURE("front_right_wheel_pressure"),
    REAR_LEFT_WHEEL_PRESSURE("rear_left_wheel_pressure"),
    REAR_RIGHT_WHEEL_PRESSURE("rear_right_wheel_pressure"),
    FRONT_LEFT_WHEEL_TEMPERATURE("front_left_wheel_temperature"),
    FRONT_RIGHT_WHEEL_TEMPERATURE("front_right_wheel_temperature"),
    REAR_LEFT_WHEEL_TEMPERATURE("rear_left_wheel_temperature"),
    REAR_RIGHT_WHEEL_TEMPERATURE("rear_right_wheel_temperature"),
    INSIDE_AIR_QUALITY("inside_air_quality"),
    OUTSIDE_AIR_QUALITY("outside_air_quality"),
    STEERING_WHEEL_HEAT("steering_wheel_heat", AutomationSignalValueType.STATE),
    WIPER_MAINTENANCE("wiper_maintenance", AutomationSignalValueType.STATE),
    WIPER_STS("wiper_sts", AutomationSignalValueType.STATE),
    RAIN_DETECTED("rain_detected", AutomationSignalValueType.STATE),
    HIGH_BEAM("high_beam", AutomationSignalValueType.STATE),
    HAZARD("hazard", AutomationSignalValueType.STATE),
    TURN_SIGNAL_LEFT("turn_signal_left", AutomationSignalValueType.STATE),
    TURN_SIGNAL_RIGHT("turn_signal_right", AutomationSignalValueType.STATE),
    /**
     * Legacy either-side latch (`on` if left **or** right is latched). Kept so existing
     * automations with `"signal":"turn_stabilized"` keep decoding after the L/R split.
     * Hidden from new trigger/condition pickers; prefer [TURN_SIGNAL_LEFT] / [TURN_SIGNAL_RIGHT].
     */
    TURN_STABILIZED("turn_stabilized", AutomationSignalValueType.STATE),
    DRL("drl", AutomationSignalValueType.STATE),
    EPB_PARK_LAMP("epb_park_lamp", AutomationSignalValueType.STATE),
    ENGINE_OIL_PRESSURE("engine_oil_pressure", AutomationSignalValueType.STATE),
    BRAKE_FLUID("brake_fluid", AutomationSignalValueType.STATE),
    FRM_DX_TAR_OBJ("frm_dx_tar_obj"),
    SUNSHADE("sunshade", AutomationSignalValueType.STATE),
    SUNROOF("sunroof", AutomationSignalValueType.STATE),
    WINDOW_FRONT_LEFT("window_front_left", AutomationSignalValueType.STATE),
    WINDOW_FRONT_RIGHT("window_front_right", AutomationSignalValueType.STATE),
    WINDOW_REAR_LEFT("window_rear_left", AutomationSignalValueType.STATE),
    WINDOW_REAR_RIGHT("window_rear_right", AutomationSignalValueType.STATE),
    PARKING_RADAR("parking_radar", AutomationSignalValueType.STATE),
    REAR_FOG("rear_fog", AutomationSignalValueType.STATE),
    AVH("avh", AutomationSignalValueType.STATE),
    HDC("hdc", AutomationSignalValueType.STATE),
    ESP_OFF("esp_off", AutomationSignalValueType.STATE),
    TJA_ICA("tja_ica", AutomationSignalValueType.STATE),
    HMA("hma", AutomationSignalValueType.STATE),
    HVAC_AC_MAX("hvac_ac_max", AutomationSignalValueType.STATE),
    HVAC_POWER("hvac_power", AutomationSignalValueType.STATE),
    HVAC_AUTO("hvac_auto", AutomationSignalValueType.STATE),
    HVAC_RECIRCULATION("hvac_recirculation", AutomationSignalValueType.STATE),
    HVAC_SYNC("hvac_sync", AutomationSignalValueType.STATE),
    DRIVE_MODE("drive_mode", AutomationSignalValueType.STATE),
    HEADLIGHT_MODE("headlight_mode", AutomationSignalValueType.STATE),
    DOOR_AUTO_LOCK("door_auto_lock", AutomationSignalValueType.STATE),
    DOOR_IGNOFF_UNLOCK("door_ignoff_unlock", AutomationSignalValueType.STATE),
    HEADLIGHTS_FOLLOW_ME_HOME("headlights_follow_me_home", AutomationSignalValueType.STATE),
    DRIVER_UNLOCK_MODE("driver_unlock_mode", AutomationSignalValueType.STATE),
    REMOTE_LOCK_FEEDBACK("remote_lock_feedback", AutomationSignalValueType.STATE),
    WIPER_SENSITIVITY("wiper_sensitivity"),
    REAR_WIPER("rear_wiper", AutomationSignalValueType.STATE),
    MIRROR_AUTO_FOLD("mirror_auto_fold", AutomationSignalValueType.STATE),
    LOW_BEAM_HEIGHT("low_beam_height"),
    TURN_FLASH_COUNT("turn_flash_count"),
    LAS_MODE("las_mode", AutomationSignalValueType.STATE),
    BLIND_SPOT_DETECTION("blind_spot_detection", AutomationSignalValueType.STATE),
    DOOR_OPEN_WARNING("door_open_warning", AutomationSignalValueType.STATE),
    FCW("fcw", AutomationSignalValueType.STATE),
    FCW_SENSITIVITY("fcw_sensitivity", AutomationSignalValueType.STATE),
    ACC_TIME_GAP("acc_time_gap", AutomationSignalValueType.STATE),
    LDW_SENSITIVITY("ldw_sensitivity", AutomationSignalValueType.STATE),
    HVAC_CUSTOM_MODE("hvac_custom_mode", AutomationSignalValueType.STATE),
    FRONT_WINDSCREEN_HEAT("front_windscreen_heat", AutomationSignalValueType.STATE),
    HVAC_REAR_DEFROSTER("hvac_rear_defroster", AutomationSignalValueType.STATE),
    HVAC_AC_CLEAN_WHEN_LOCKED("hvac_ac_clean_when_locked", AutomationSignalValueType.STATE),
    HVAC_ANION_PURIFY("hvac_anion_purify", AutomationSignalValueType.STATE),
    FRAGRANCE("fragrance", AutomationSignalValueType.STATE),
    FRAGRANCE_SMELL("fragrance_smell", AutomationSignalValueType.STATE),
    FRAGRANCE_CONCENTRATION("fragrance_concentration", AutomationSignalValueType.STATE),
    HVAC_FIRST_BLOWING("hvac_first_blowing", AutomationSignalValueType.STATE),
    BT_REDUCE_FAN("bt_reduce_fan", AutomationSignalValueType.STATE),
    HVAC_AUTO_VENTILATION("hvac_auto_ventilation", AutomationSignalValueType.STATE),
    HVAC_FAN_DIRECTION("hvac_fan_direction", AutomationSignalValueType.STATE),
    HVAC_TEMPERATURE_LEFT("hvac_temperature_left"),
    HVAC_TEMPERATURE_RIGHT("hvac_temperature_right"),
    HVAC_FAN_SPEED("hvac_fan_speed"),
    HVAC_FRONT_OFF("hvac_front_off", AutomationSignalValueType.STATE),
    HUD("hud", AutomationSignalValueType.STATE),
    HUD_HEIGHT("hud_height"),
    HUD_BRIGHTNESS("hud_brightness"),
    HUD_DISPLAY_MODE("hud_display_mode", AutomationSignalValueType.STATE),
    HUD_AUTO_BRIGHTNESS("hud_auto_brightness", AutomationSignalValueType.STATE),
    ICM_BRIGHTNESS_MODE("icm_brightness_mode", AutomationSignalValueType.STATE),
    ICM_BRIGHTNESS("icm_brightness"),
    OVERSPEED_ALARM("overspeed_alarm"),
    STEERING_MODE("steering_mode", AutomationSignalValueType.STATE),
    EPS_MODE("eps_mode", AutomationSignalValueType.STATE),
    DRIVE_MODE_6DCT("drive_mode_6dct", AutomationSignalValueType.STATE),
    TSR_SWITCH("tsr_switch", AutomationSignalValueType.STATE),
    TRUNK_DOOR("trunk_door", AutomationSignalValueType.STATE),
    /** Cabin door ajar FL (A9 BCM 1/2, A10 CEM2 0/1). Not trunk — use [TRUNK_DOOR]. */
    DOOR_FRONT_LEFT("door_front_left", AutomationSignalValueType.STATE),
    DOOR_FRONT_RIGHT("door_front_right", AutomationSignalValueType.STATE),
    DOOR_REAR_LEFT("door_rear_left", AutomationSignalValueType.STATE),
    DOOR_REAR_RIGHT("door_rear_right", AutomationSignalValueType.STATE),
    /**
     * Any cabin door ajar. TBox: `0x391` b2=`0xC8` (no per-door split). HU: OR of FL/FR/RL/RR.
     * Prefer per-door ids when the HU path can name the door.
     */
    DOOR_OPEN("door_open", AutomationSignalValueType.STATE),
    /** Ambient light mode: HU CFG 26 (0 backlight / 1 off / 2 forced); TBox `0x490` b1 uses a different 0/1/2 table. */
    ATMO_LIGHT_MODE("atmo_light_mode", AutomationSignalValueType.STATE),
    /** Ambient brightness screen level 1…8 (HU CFG 27); TBox `0x490` low nibble only reaches 1…5. */
    ATMO_LIGHT_BRIGHTNESS("atmo_light_brightness"),
    /** Ambient colour CFG 28 values 1…8; TBox `0x490` high nibble is CFG − 1. */
    ATMO_LIGHT_COLOR("atmo_light_color"),
    AUDIO_VOLUME_SPEED_MODE("audio_volume_speed_mode", AutomationSignalValueType.STATE),
    AUDIO_KEY_TONE_VOLUME("audio_key_tone_volume"),
    AUDIO_RADAR_ALARM_VOLUME("audio_radar_alarm_volume", AutomationSignalValueType.STATE),
    AUDIO_EQ_MODE("audio_eq_mode", AutomationSignalValueType.STATE),
    AUDIO_EQ_BASS("audio_eq_bass"),
    AUDIO_EQ_MIDDLE("audio_eq_middle"),
    AUDIO_EQ_TREBLE("audio_eq_treble"),
    AUDIO_BALANCE("audio_balance"),
    AUDIO_FADER("audio_fader"),
    REVERSE_GEAR("reverse_gear", AutomationSignalValueType.STATE),
    FRONT_LEFT_SEAT_MODE("front_left_seat_mode", AutomationSignalValueType.STATE),
    FRONT_RIGHT_SEAT_MODE("front_right_seat_mode", AutomationSignalValueType.STATE),
    REAR_LEFT_SEAT_MODE("rear_left_seat_mode", AutomationSignalValueType.STATE),
    REAR_RIGHT_SEAT_MODE("rear_right_seat_mode", AutomationSignalValueType.STATE),
    GEO_POSITION("geo_position", AutomationSignalValueType.POSITION),
    /** Altitude m from [GeoDisplayRepository] when LIVE/RETAINING. */
    GEO_ALTITUDE_M("geo_altitude_m"),
    /** Display speed km/h from GeoDisplay (GNSS/CAN/retention blend). */
    GEO_SPEED_KMH("geo_speed_kmh"),
    /** Speed source key: `gnss` / `can` / `retention` / `none`. */
    GEO_SPEED_SOURCE("geo_speed_source", AutomationSignalValueType.STATE),
    /** Course / bearing degrees when known. */
    GEO_BEARING_DEG("geo_bearing_deg"),
    /** Satellites in view. */
    GEO_SATELLITES_VISIBLE("geo_satellites_visible"),
    /** Satellites used in fix. */
    GEO_SATELLITES_USED("geo_satellites_used"),
    /** GNSS receiver trust ([GeoDisplayState.gnssTruthful]), on/off. */
    GEO_FIX_VALID("geo_fix_valid", AutomationSignalValueType.STATE),
    /** Active location source setting: `tbox` / `companion` / `android` / `usb`. */
    GEO_SOURCE("geo_source", AutomationSignalValueType.STATE),
    ESP_GPIO_IN_0("esp_gpio_in_0", AutomationSignalValueType.STATE),
    ESP_GPIO_IN_1("esp_gpio_in_1", AutomationSignalValueType.STATE),
    ESP_GPIO_IN_2("esp_gpio_in_2", AutomationSignalValueType.STATE),
    ESP_GPIO_IN_3("esp_gpio_in_3", AutomationSignalValueType.STATE),
    ESP_RELAY_0("esp_relay_0", AutomationSignalValueType.STATE),
    ESP_RELAY_1("esp_relay_1", AutomationSignalValueType.STATE),
    ESP_BLE_RELAY_0("esp_ble_relay_0", AutomationSignalValueType.STATE),
    ESP_BLE_RELAY_1("esp_ble_relay_1", AutomationSignalValueType.STATE),
    ESP_BLE_BOUND("esp_ble_bound", AutomationSignalValueType.STATE),
    ESP_BLE_BATTERY("esp_ble_battery"),
    WIFI_ENABLED("wifi_enabled", AutomationSignalValueType.STATE),
    WIFI_ASSOCIATED("wifi_associated", AutomationSignalValueType.STATE),
    WIFI_SSID("wifi_ssid", AutomationSignalValueType.STATE),
    BLUETOOTH_ENABLED("bluetooth_enabled", AutomationSignalValueType.STATE),
    BLUETOOTH_CONNECTED("bluetooth_connected", AutomationSignalValueType.STATE),
    BLUETOOTH_DEVICE("bluetooth_device", AutomationSignalValueType.STATE),
    HU_INTERNET_STATUS("hu_internet_status", AutomationSignalValueType.STATE),
    /** HTTP link to Wi‑Fi modem admin when source is WIFI_HTTP; [idle] for TBox / poller off. */
    WIFI_MODEM_LINK_STATUS("wifi_modem_link_status", AutomationSignalValueType.STATE),
    /** Mobile data / PPP from [TboxRepository.apnStatus] (TBox or Wi‑Fi modem sink). */
    MODEM_MOBILE_DATA("modem_mobile_data", AutomationSignalValueType.STATE),
    /** Cellular RAT from [TboxRepository.netState] (`2g`/`3g`/`4g`/`none`). */
    MODEM_NET_TYPE("modem_net_type", AutomationSignalValueType.STATE),
    /** SIM readiness from [TboxRepository.netState.simStatus]. */
    MODEM_SIM_STATUS("modem_sim_status", AutomationSignalValueType.STATE),
    FOREGROUND_APP("foreground_app", AutomationSignalValueType.STATE),
    /** DCL ADAS side panel visible (`on`/`off`); Unavailable until DCL UI state arrives. */
    DCL_ADAS_PANEL_VISIBLE("dcl_adas_panel_visible", AutomationSignalValueType.STATE),
    /** DCL top chrome bar visible. */
    DCL_TOP_BAR_VISIBLE("dcl_top_bar_visible", AutomationSignalValueType.STATE),
    /** DCL bottom chrome bar visible. */
    DCL_BOTTOM_BAR_VISIBLE("dcl_bottom_bar_visible", AutomationSignalValueType.STATE),
    /** DCL notification / control-center shade expanded (`on`/`off`). */
    DCL_NOTIFICATION_SHADE_EXPANDED("dcl_notification_shade_expanded", AutomationSignalValueType.STATE),
    /**
     * DCL settings / Vehicle Settings overlay open (`on`/`off`).
     * Distinguishes chrome hidden by overlay from fullscreen layout.
     * Missing `overlayOpen` on older DCL (or no snapshot) → Unavailable, not off.
     */
    DCL_OVERLAY_OPEN("dcl_overlay_open", AutomationSignalValueType.STATE),
    /** DCL screen mode: `home` / `single` / `full_width` / `fullscreen` / `split`. */
    DCL_SCREEN_MODE("dcl_screen_mode", AutomationSignalValueType.STATE),
    /**
     * Package in the left split pane from DCL UI state (not UsageStats).
     * Empty / no snapshot → Unavailable.
     */
    DCL_LEFT_PACKAGE("dcl_left_package", AutomationSignalValueType.STATE),
    /**
     * Package in the right split pane from DCL UI state (not UsageStats).
     * Empty / no snapshot → Unavailable.
     */
    DCL_RIGHT_PACKAGE("dcl_right_package", AutomationSignalValueType.STATE),
    /**
     * Foreground package from DCL UI state (`foregroundPackage`).
     * Prefer this when the DCL source is required; otherwise [FOREGROUND_APP] (UsageStats).
     */
    DCL_FOREGROUND_PACKAGE("dcl_foreground_package", AutomationSignalValueType.STATE),
    /** DCL Smart ACC active (`on`/`off`); not CAN `acc_cruise_state`. */
    DCL_SMART_ACC_ACTIVE("dcl_smart_acc_active", AutomationSignalValueType.STATE),
    /** DCL launcher option «Скорость АСС по ограничению» (`on`/`off`). */
    DCL_SMART_ACC_CONFIG_ENABLED("dcl_smart_acc_config_enabled", AutomationSignalValueType.STATE),
    /** DCL Smart ACC cruise: `Off` / `Standby` / `Active` / `Override` / `Fault`. */
    DCL_SMART_ACC_CRUISE_STATE("dcl_smart_acc_cruise_state", AutomationSignalValueType.STATE),
    /** Effective speed limit from DCL Smart ACC (km/h). */
    DCL_EFFECTIVE_SPEED_LIMIT("dcl_effective_speed_limit"),
    /** ADAS ACC speed offset from DCL Smart ACC (km/h). */
    DCL_SMART_ACC_SPEED_OFFSET("dcl_smart_acc_speed_offset"),
    /** Target cruise speed from DCL Smart ACC (limit + offset), km/h. */
    DCL_SMART_ACC_TARGET_SPEED("dcl_smart_acc_target_speed"),
    /**
     * Camd dashcam master switch (`REC ON` / prefs). `on`/`off` from STATUS `rec_enabled=`.
     * Unavailable until camd answers STATUS with that field.
     */
    CAMD_RECORDER_ENABLED("camd_recorder_enabled", AutomationSignalValueType.STATE),
    /**
     * Camd dashcam segments actually being written (`rec_active=`). Not the same as
     * [CAMD_RECORDER_ENABLED]: enabled may be on while waiting for media.
     */
    CAMD_RECORDING_ACTIVE("camd_recording_active", AutomationSignalValueType.STATE),
    /**
     * «Камеры ГУ» answered STATUS (`on`) or the shared poll got nothing (`off`).
     * `off` covers a closed port, a missing package, and the moment before the first poll.
     * The poll does not start the service.
     */
    CAMD_SERVICE_LISTENING("camd_service_listening", AutomationSignalValueType.STATE),
    /**
     * STATUS `keep_avm=`: `on` holds stock AVM stopped. Unavailable until camd answers.
     * Not the `camd_keep_avm` action.
     */
    CAMD_KEEP_AVM_ENABLED("camd_keep_avm_enabled", AutomationSignalValueType.STATE),
    /**
     * STATUS `avm=`: `running` / `stopped` (other tokens pass through).
     * Unavailable until camd answers.
     */
    CAMD_AVM_STATE("camd_avm_state", AutomationSignalValueType.STATE),
    /**
     * Open camera windows from STATUS `windows=`: `none`, or comma-separated ids (`4,8`).
     * A condition/trigger matches when every expected id is open (`4` matches `4,8`).
     * Unavailable until camd answers.
     */
    CAMD_OPEN_WINDOWS("camd_open_windows", AutomationSignalValueType.STATE),
    /**
     * Camera window 8 (front) from STATUS `windows=`.
     * `on` when 8 is open, `off` when STATUS is present and 8 is not, Unavailable until camd answers.
     */
    CAMD_WINDOW_8("camd_window_8", AutomationSignalValueType.STATE),
    /** Camera window 9 (rear). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_9("camd_window_9", AutomationSignalValueType.STATE),
    /** Camera window 4 (left). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_4("camd_window_4", AutomationSignalValueType.STATE),
    /** Camera window 5 (right). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_5("camd_window_5", AutomationSignalValueType.STATE),
    /** Camera window 0 (cabin). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_0("camd_window_0", AutomationSignalValueType.STATE),
    /** Camera window 1 (OMS). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_1("camd_window_1", AutomationSignalValueType.STATE),
    /** Camera window 3 (DMS). Same states as [CAMD_WINDOW_8]. */
    CAMD_WINDOW_3("camd_window_3", AutomationSignalValueType.STATE),
    APP_THEME_MODE("app_theme_mode", AutomationSignalValueType.STATE),
    APP_THEME("app_theme", AutomationSignalValueType.STATE),
    /** Head-unit screen backlight UI level 1…10 (not HUD / ICM). */
    HU_SCREEN_BRIGHTNESS("hu_screen_brightness"),
    /** Head-unit screen auto-brightness on/off. */
    HU_SCREEN_AUTO_BRIGHTNESS("hu_screen_auto_brightness", AutomationSignalValueType.STATE),
    /** Platform mixer volumes (Car Settings → Аудио), not mbCAN EQ. */
    HU_MEDIA_VOLUME("hu_media_volume"),
    HU_PHONE_VOLUME("hu_phone_volume"),
    HU_NAVI_VOLUME("hu_navi_volume"),
    HU_VOICE_VOLUME("hu_voice_volume"),
    /** Headrest speaker: `only` / `assist` / `off`. */
    HU_HEADREST_SPEAKER("hu_headrest_speaker", AutomationSignalValueType.STATE),
    /**
     * Head-unit SoC temperature °C. Same thermal zones as the widgets and Info tab:
     * A9 `aoss-usr`, A10 `cls0`.
     */
    HU_SOC_TEMPERATURE("hu_soc_temperature"),
    /**
     * Hottest head-unit CPU-cluster temperature °C (A9 `cpuss-*` / `cpu-1-*`).
     * Unavailable on Android 10, where those zones are absent.
     */
    HU_CPU_TEMPERATURE("hu_cpu_temperature"),
    /**
     * Head-unit GPU temperature °C (A9 `gpu-usr`).
     * Unavailable on Android 10, where the zone is absent.
     */
    HU_GPU_TEMPERATURE("hu_gpu_temperature"),
    /**
     * Aggregate CPU busy share, 0…100, between two `/proc/stat` samples taken inside one read
     * ([vad.dashing.tbox.utils.SystemMetricsReader.cpuUsagePercent], same as the `cpuUsage` tile).
     * The pair gap is short enough for a one-shot `GET /v1/signals`. Unavailable when
     * `/proc/stat` cannot be read or the counters do not move.
     */
    CPU_USAGE_PERCENT("cpu_usage_percent"),
    /**
     * Free RAM as a percent of total (`availMem` / `totalMem`),
     * same formula as the `freeRamPercent` tile. Unavailable when memory info cannot be read.
     */
    FREE_RAM_PERCENT("free_ram_percent"),
    /**
     * How full `/data` is, 0…100 ([vad.dashing.tbox.utils.SystemMetricsReader.readDiskUsage]
     * used percent, same as Info «Заполнение» for `/data`). Unavailable when the volume cannot be read.
     */
    DATA_FILL_PERCENT("data_fill_percent"),
    /**
     * Seconds since the background service finished its startup pipeline and became Running
     * ([AutomationEngine] ServiceReady / [AutomationUiSnapshot] ready anchor). Unavailable while
     * the service is not running. Whole seconds; polled every 1 s.
     */
    BACKGROUND_SERVICE_UPTIME_S("background_service_uptime_s"),
    /**
     * Seconds since Android boot ([android.os.SystemClock.elapsedRealtime] / 1000).
     * Always available while the process can read the clock. Whole seconds; polled every 1 s.
     */
    ANDROID_UPTIME_S("android_uptime_s"),
    /**
     * Whole minutes since the **previous** successful background-service start
     * (Running / pipeline ready). Prefers [android.os.SystemClock.elapsedRealtime] on the same
     * boot ([Settings.Global.BOOT_COUNT], else kernel `boot_id`, else wall-minus-elapsed);
     * after reboot (or legacy epoch-only prefs) falls back to wall-clock delta.
     * Unavailable until at least one prior successful start was persisted. Polled every 5 s.
     * See [BackgroundServiceStartHistory].
     */
    MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START(
        "minutes_since_previous_background_service_start",
    ),
    /**
     * Wall-clock Unix epoch **seconds** of the previous successful background-service start.
     * Unavailable until a prior start exists. Polled every 5 s.
     * See [BackgroundServiceStartHistory].
     */
    PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S(
        "previous_background_service_start_epoch_s",
    ),
    /** HFP Client connected to a bonded phone (`on` / `off`). */
    PHONE_HFP_CONNECTED("phone_hfp_connected", AutomationSignalValueType.STATE),
    /**
     * Normalized call state: idle / dialing / active / incoming / held / unknown.
     * Observed best-effort via BluetoothHeadsetClient from the app process.
     */
    PHONE_CALL_STATE("phone_call_state", AutomationSignalValueType.STATE),
    /** Call direction: none / outgoing / incoming. */
    PHONE_CALL_DIRECTION("phone_call_direction", AutomationSignalValueType.STATE),
    /** Current or last observed call number (string; may be blank). */
    PHONE_CALL_NUMBER("phone_call_number", AutomationSignalValueType.STATE),

    // --- External API / voice gaps G1–G7 (also usable in automations) ---
    /** TBox UDP link up/down; must be `app` (not `tbox`) so offline still yields `off`. */
    TBOX_CONNECTED("tbox_connected", AutomationSignalValueType.STATE),
    /** Cellular bars / CSQ-derived level from [TboxRepository.netState.signalLevel]. */
    MODEM_SIGNAL_LEVEL("modem_signal_level"),
    /**
     * RSSI dBm: [NetState.signalDbm] when set (Wi‑Fi HTTP), else AT+CSQ→dBm for CSQ 0…31.
     * Unavailable when neither is known (CSQ 99 / empty).
     */
    MODEM_RSSI_DBM("modem_rssi_dbm"),
    /** Home/roaming registration from [NetState.regStatus] (on/off). */
    MODEM_REGISTERED("modem_registered", AutomationSignalValueType.STATE),
    /** Operator name from [NetValues.operator] (free-form string). */
    MODEM_OPERATOR("modem_operator", AutomationSignalValueType.STATE),
    /** Active modem source setting: `tbox` / `wifi_http`. */
    MODEM_SOURCE("modem_source", AutomationSignalValueType.STATE),
    /** Downlink throughput kbps from Wi‑Fi modem HTTP ([NetState.downloadSpeedBps]). */
    MODEM_THROUGHPUT_DOWN_KBPS("modem_throughput_down_kbps"),
    /** Uplink throughput kbps from Wi‑Fi modem HTTP ([NetState.uploadSpeedBps]). */
    MODEM_THROUGHPUT_UP_KBPS("modem_throughput_up_kbps"),
    /** Active geo source has a fix ([GeoDisplayRepository.state.locateStatus]). */
    LOCATE_STATUS("locate_status", AutomationSignalValueType.STATE),
    /** Trip-dwell filtered fuel % ([TripTelemetryRepository.fuelLevelPercentageFiltered]). */
    FUEL_LEVEL_PERCENT_FILTERED("fuel_level_percent_filtered"),
    /** Calibrated tank liters at +15 °C ([TripTelemetryRepository.fuelLevelCalibratedLiters]). */
    FUEL_LEVEL_LITERS("fuel_level_liters"),
    /** Gearbox oil temperature °C from TBox CAN. */
    GEAR_BOX_OIL_TEMPERATURE("gear_box_oil_temperature"),
    /** Open current trip distance km ([TripRepository.activeTrip]). */
    ACTIVE_TRIP_DISTANCE_KM("active_trip_distance_km"),
    /** Open current trip average L/100 km. */
    ACTIVE_TRIP_AVG_FUEL_L100KM("active_trip_avg_fuel_l100km"),
    /** Open current trip duration seconds (moving+idle+parking). */
    ACTIVE_TRIP_DURATION_S("active_trip_duration_s"),
    /** Open current trip engine-on hours (moving+idle). */
    ACTIVE_TRIP_MOTOR_HOURS("active_trip_motor_hours"),
    /** Cumulative motor hours ([CarDataRepository.motorHours]). */
    MOTOR_HOURS("motor_hours"),
    /** Now-playing title from notification media sessions. */
    MEDIA_TITLE("media_title", AutomationSignalValueType.STATE),
    /** Now-playing artist from notification media sessions. */
    MEDIA_ARTIST("media_artist", AutomationSignalValueType.STATE),
    /** Whether the selected media session is playing. */
    MEDIA_PLAYING("media_playing", AutomationSignalValueType.STATE),
    /** Predicted playback position in milliseconds at the moment the signal is read. */
    MEDIA_POSITION_MS("media_position_ms"),
    /** Media session duration in milliseconds. Zero when the session does not report one. */
    MEDIA_DURATION_MS("media_duration_ms"),
    /**
     * OSM highway class of the matched road edge ([vad.dashing.tbox.location.roadmatch.RoadMatchAnchorState.highwayClass]).
     * APP-only; Unavailable without a match. Raises road-match demand without pose correction.
     */
    ROAD_HIGHWAY_CLASS("road_highway_class", AutomationSignalValueType.STATE),
    /**
     * Posted OSM maxspeed (km/h) on the matched edge ([RoadMatchAnchorState.currentLimitKmh]).
     * APP-only OSM match — not SpeedCam radar fallback and not SLA CAN. Unavailable without match/limit.
     */
    ROAD_SPEED_LIMIT_KMH("road_speed_limit_kmh"),
    /**
     * Whether the matched road edge is an OSM tunnel ([RoadMatchAnchorState.tunnel]).
     * APP-only; Unavailable without a match. STATE `on` = inside tunnel, `off` = outside.
     * Raises road-match demand without pose correction; does not start SpeedCam.
     */
    ROAD_TUNNEL("road_tunnel", AutomationSignalValueType.STATE),
    /**
     * Whether the matched road edge is inside a settlement / RU:urban zone
     * ([RoadMatchAnchorState.settlement]). APP-only; Unavailable without a match.
     * STATE `on` = inside settlement, `off` = outside. Enter/leave = on/off edge,
     * same as [ROAD_TUNNEL]. Raises road-match demand without pose correction.
     */
    ROAD_SETTLEMENT("road_settlement", AutomationSignalValueType.STATE),
    /**
     * ELM327 metric (Mode 01 / ATRV / Jetour UDS). Pid id in [AutomationTrigger.NumericThreshold.elmPidId]
     * / condition field — same ids as OBD widget `obdPidId` (`rpm`, `uds:7E0:220108`, …).
     */
    ELM327_METRIC("elm327_metric");

    companion object {
        fun fromStorageKey(raw: String?): AutomationSignalId? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationSystemEvent(val storageKey: String) {
    BACKGROUND_SERVICE_STARTED("background_service_started"),
    MAIN_SCREEN_OPENED("main_screen_opened"),
    MENU_OPENED("menu_opened");

    companion object {
        fun fromStorageKey(raw: String?): AutomationSystemEvent? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

/**
 * Hardkey trigger edge or synthesized gesture.
 *
 * OEM A9 mbCAN delivers only [PRESSED] (raw 0) and [RELEASED] (raw 1).
 * [SINGLE], [DOUBLE], and [LONG] are derived in-process from press/release timing
 * ([AUTOMATION_HARD_KEY_DOUBLE_TAP_MS], [AUTOMATION_HARD_KEY_LONG_PRESS_MS]).
 */
enum class AutomationHardKeyStatus(val storageKey: String, val rawValue: Int?) {
    PRESSED("pressed", 0),
    RELEASED("released", 1),
    SINGLE("single", null),
    DOUBLE("double", null),
    LONG("long", null);

    companion object {
        fun fromStorageKey(raw: String?): AutomationHardKeyStatus? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }

        fun fromRawValue(raw: Int): AutomationHardKeyStatus? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Gesture kind for [AutomationTrigger.WidgetPressed].
 * Exclusive recognition: a second tap within the dashboard double-tap window emits
 * [DOUBLE] and suppresses [SINGLE]; otherwise [SINGLE] fires after the window.
 */
enum class AutomationWidgetPressKind(val storageKey: String) {
    SINGLE("single"),
    DOUBLE("double");

    companion object {
        fun fromStorageKey(raw: String?): AutomationWidgetPressKind? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

/** Shelly Blu / BTHome button action from companion `bleBtn.act`. */
enum class AutomationEspBleBtnAction(val storageKey: String) {
    PRESS("press"),
    DOUBLE("double"),
    TRIPLE("triple"),
    LONG("long"),
    HOLD("hold");

    companion object {
        fun fromStorageKey(raw: String?): AutomationEspBleBtnAction? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

const val AUTOMATION_ESP_BLE_BTN_MIN = 1
const val AUTOMATION_ESP_BLE_BTN_MAX = 4

enum class AutomationGeofenceDirection(val storageKey: String) {
    ENTER("enter"),
    EXIT("exit");

    companion object {
        fun fromStorageKey(raw: String?): AutomationGeofenceDirection? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationGeofencePresence(val storageKey: String) {
    INSIDE("inside"),
    OUTSIDE("outside");

    companion object {
        fun fromStorageKey(raw: String?): AutomationGeofencePresence? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationUiState(val storageKey: String) {
    SERVICE_RUNNING("service_running"),
    MAIN_SCREEN_OPEN("main_screen_open"),
    MENU_OPEN("menu_open");

    companion object {
        fun fromStorageKey(raw: String?): AutomationUiState? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationThresholdDirection(val storageKey: String) {
    ABOVE("above"),
    BELOW("below");

    companion object {
        fun fromStorageKey(raw: String?): AutomationThresholdDirection? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationComparison(val storageKey: String) {
    ABOVE("above"),
    BELOW("below"),
    AT_LEAST("at_least"),
    AT_MOST("at_most"),
    EQUAL("equal"),
    NOT_EQUAL("not_equal");

    companion object {
        fun fromStorageKey(raw: String?): AutomationComparison? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationSolarEvent(val storageKey: String) {
    SUNRISE("sunrise"),
    SUNSET("sunset");

    companion object {
        fun fromStorageKey(raw: String?): AutomationSolarEvent? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

enum class AutomationSolarOffsetDirection(val storageKey: String) {
    BEFORE("before"),
    AFTER("after");

    companion object {
        fun fromStorageKey(raw: String?): AutomationSolarOffsetDirection? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

data class AutomationSolarInstant(
    val event: AutomationSolarEvent = AutomationSolarEvent.SUNSET,
    val offsetMinutes: Int = 0,
    val offsetDirection: AutomationSolarOffsetDirection = AutomationSolarOffsetDirection.AFTER,
) {
    fun signedOffsetMinutes(): Int = when (offsetDirection) {
        AutomationSolarOffsetDirection.BEFORE -> -offsetMinutes
        AutomationSolarOffsetDirection.AFTER -> offsetMinutes
    }

    fun isValid(): Boolean = offsetMinutes in 0..AUTOMATION_SOLAR_MAX_OFFSET_MINUTES
}

enum class AutomationStartupBehavior(val storageKey: String) {
    INITIALIZE_ONLY("initialize_only"),
    FIRE_IF_MATCHING("fire_if_matching");

    companion object {
        fun fromStorageKey(raw: String?): AutomationStartupBehavior =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: INITIALIZE_ONLY
    }
}

enum class AutomationRunMode(val storageKey: String) {
    SINGLE("single"),
    RESTART("restart"),
    QUEUED("queued"),
    PARALLEL("parallel");

    companion object {
        fun fromStorageKey(raw: String?): AutomationRunMode =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: SINGLE
    }
}

sealed interface AutomationTrigger {
    val id: String

    data class SystemEvent(
        override val id: String = "1",
        val event: AutomationSystemEvent,
        /**
         * Continuous hold after the edge: corresponding UI/service presence must stay true
         * for this long (`0` — fire immediately on the edge), same as [StateEquals.holdMillis].
         */
        val holdMillis: Long = AUTOMATION_DEFAULT_HOLD_MS,
    ) : AutomationTrigger

    /**
     * Fired when the user taps an automation trigger widget tile whose trigger id equals
     * [triggerId]. Fires regardless of the tile active/inactive state.
     *
     * [pressKind] selects exclusive single vs double tap (same system double-tap window as
     * other dashboard widgets). Missing [pressKind] in stored JSON defaults to [SINGLE]
     * so pre-existing rules keep working.
     */
    data class WidgetPressed(
        override val id: String = "1",
        val triggerId: String,
        val pressKind: AutomationWidgetPressKind = AutomationWidgetPressKind.SINGLE,
    ) : AutomationTrigger

    /**
     * Fired by steering-wheel and door buttons. Android 9 sends mbCAN key codes.
     * Android 10 sends `InputKey` for the wheel and the same door numbers (210/211/212)
     * from the door-panel VHAL properties. Verified values are in
     * docs/MBCAN_VHAL_PARAMETERS_RU.md.
     *
     * [keyStatus] may be the raw OEM edge ([PRESSED]/[RELEASED]) or a synthesized
     * gesture ([SINGLE]/[DOUBLE]/[LONG]) derived from press/release timing.
     */
    data class HardKey(
        override val id: String = "1",
        val keyCode: Int,
        val keyStatus: AutomationHardKeyStatus = AutomationHardKeyStatus.PRESSED,
    ) : AutomationTrigger

    /**
     * Fired by ESP companion `bleBtn` (Shelly Blu Button 1 / RC Button 4 / BTHome).
     * [btn] is 1…4 (Button 1 uses only 1); [act] is press / double / triple / long / hold.
     * [mac] is required (normalized lowercase); forgotten/unbound MAC stays stored and simply
     * does not match until the remote is learned again.
     */
    data class EspBleBtn(
        override val id: String = "1",
        val mac: String = "",
        val btn: Int = 1,
        val act: AutomationEspBleBtnAction = AutomationEspBleBtnAction.PRESS,
    ) : AutomationTrigger

    /**
     * Fired by ESP companion GPIO inputs 0…3.
     * Raw edges use [AutomationHardKeyStatus.PRESSED]/[RELEASED] (logical 1 = pressed).
     * [SINGLE], [DOUBLE], and [LONG] are synthesized like hard keys
     * ([AUTOMATION_HARD_KEY_DOUBLE_TAP_MS], [AUTOMATION_HARD_KEY_LONG_PRESS_MS]).
     */
    data class EspGpioBtn(
        override val id: String = "1",
        val channel: Int = 0,
        val status: AutomationHardKeyStatus = AutomationHardKeyStatus.SINGLE,
    ) : AutomationTrigger

    data class Interval(
        override val id: String = "1",
        val intervalMillis: Long = AUTOMATION_DEFAULT_INTERVAL_MS,
    ) : AutomationTrigger

    data class NumericThreshold(
        override val id: String = "1",
        val signal: AutomationSignalId,
        val source: AutomationSignalSource,
        val direction: AutomationThresholdDirection,
        val threshold: Double,
        /**
         * Value that re-arms an already fired trigger. Null means [threshold].
         * ABOVE triggers re-arm at `value <= resetThreshold`; BELOW at `value >= resetThreshold`.
         * Ignored when [rearmEnabled] is false.
         */
        val resetThreshold: Double? = null,
        /** When false, fire on each new numeric value while still matching (no hysteresis). */
        val rearmEnabled: Boolean = true,
        val holdMillis: Long = AUTOMATION_DEFAULT_HOLD_MS,
        val startupBehavior: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        /**
         * Bound Shelly Blu MAC when [signal] is [AutomationSignalId.ESP_BLE_BATTERY]
         * (required for that signal). Ignored for other signals.
         */
        val mac: String = "",
        /**
         * [AutomationSignalId.ELM327_METRIC] pid id (Mode 01 / Jetour UDS). Ignored otherwise.
         */
        val elmPidId: String = "",
    ) : AutomationTrigger

    data class StateEquals(
        override val id: String = "1",
        val signal: AutomationSignalId,
        val source: AutomationSignalSource,
        val expectedState: String,
        val holdMillis: Long = AUTOMATION_DEFAULT_HOLD_MS,
        val startupBehavior: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        /** When true, the trigger matches any state other than [expectedState]. */
        val negate: Boolean = false,
        /**
         * Paired BLE relay id when [signal] is [AutomationSignalId.ESP_BLE_RELAY_0]
         * or [AutomationSignalId.ESP_BLE_RELAY_1]. Blank is an old slot-only rule;
         * it is not read as “whatever board is at that index now”.
         */
        val relayId: String = "",
        /** 0-based mask bit. 0 is the X1 coil (shown as channel 1). */
        val relayChannel: Int = 0,
    ) : AutomationTrigger

    data class Geofence(
        override val id: String = "1",
        val queryText: String = "",
        val latitude: Double = Double.NaN,
        val longitude: Double = Double.NaN,
        val direction: AutomationGeofenceDirection = AutomationGeofenceDirection.ENTER,
        val zoneRadiusMeters: Double = AUTOMATION_GEOFENCE_DEFAULT_ZONE_RADIUS_M,
        val rearmRadiusMeters: Double = AUTOMATION_GEOFENCE_DEFAULT_ZONE_RADIUS_M +
            AUTOMATION_GEOFENCE_RADIUS_GAP_M,
        val holdMillis: Long = AUTOMATION_DEFAULT_HOLD_MS,
        val startupBehavior: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
    ) : AutomationTrigger

    data class Time(
        override val id: String = "1",
        val at: AutomationTimeOfDay = AutomationTimeOfDay.DEFAULT,
        val weekdays: Set<AutomationWeekday> = emptySet(),
        val startupBehavior: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
    ) : AutomationTrigger

    data class Solar(
        override val id: String = "1",
        val event: AutomationSolarEvent = AutomationSolarEvent.SUNSET,
        val offsetMinutes: Int = 0,
        val offsetDirection: AutomationSolarOffsetDirection = AutomationSolarOffsetDirection.AFTER,
        val weekdays: Set<AutomationWeekday> = emptySet(),
        val startupBehavior: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
    ) : AutomationTrigger
}

sealed interface AutomationCondition {
    data object Always : AutomationCondition

    data class Numeric(
        val signal: AutomationSignalId,
        val source: AutomationSignalSource,
        val comparison: AutomationComparison,
        val expectedValue: Double,
        /**
         * Bound Shelly Blu MAC when [signal] is [AutomationSignalId.ESP_BLE_BATTERY]
         * (required for that signal). Ignored for other signals.
         */
        val mac: String = "",
        /** [AutomationSignalId.ELM327_METRIC] pid id. Ignored otherwise. */
        val elmPidId: String = "",
    ) : AutomationCondition

    data class State(
        val signal: AutomationSignalId,
        val source: AutomationSignalSource,
        val expectedState: String,
        /** When true, the condition matches any state other than [expectedState]. */
        val negate: Boolean = false,
        /** Paired BLE relay id for [AutomationSignalId.ESP_BLE_RELAY_0]/[AutomationSignalId.ESP_BLE_RELAY_1]. */
        val relayId: String = "",
        /** 0-based mask bit. 0 is the X1 coil (shown as channel 1). */
        val relayChannel: Int = 0,
    ) : AutomationCondition

    data class TriggeredBy(
        val triggerIds: Set<String>,
    ) : AutomationCondition

    data class All(
        val conditions: List<AutomationCondition>,
    ) : AutomationCondition

    data class Any(
        val conditions: List<AutomationCondition>,
    ) : AutomationCondition

    data class Not(
        val condition: AutomationCondition,
    ) : AutomationCondition

    data class Time(
        val after: AutomationTimeOfDay? = null,
        val before: AutomationTimeOfDay? = null,
        val weekdays: Set<AutomationWeekday> = emptySet(),
    ) : AutomationCondition

    data class Solar(
        val after: AutomationSolarInstant? = null,
        val before: AutomationSolarInstant? = null,
        val weekdays: Set<AutomationWeekday> = emptySet(),
    ) : AutomationCondition

    data class Geofence(
        val queryText: String = "",
        val latitude: Double = Double.NaN,
        val longitude: Double = Double.NaN,
        val presence: AutomationGeofencePresence = AutomationGeofencePresence.INSIDE,
        val zoneRadiusMeters: Double = AUTOMATION_GEOFENCE_DEFAULT_ZONE_RADIUS_M,
    ) : AutomationCondition

    data class UiState(
        val state: AutomationUiState,
    ) : AutomationCondition

    data class TriggerWidget(
        val triggerId: String,
        val active: Boolean = true,
    ) : AutomationCondition

    /**
     * Whether another (or this) automation rule is enabled.
     * [automationId] is the persisted definition id. Unknown ids are treated as disabled
     * (same pattern as [TriggerWidget] for missing trigger ids).
     */
    data class AutomationEnabled(
        val automationId: String,
        val enabled: Boolean = true,
    ) : AutomationCondition

    /**
     * Whether head-unit ADB TCP (:5555) is **actually listening**, not merely the
     * in-app/settings toggle or `persist.adb.tcp.port` props.
     * Evaluated only when a rule is already being checked — no dedicated poller.
     */
    data class AdbTcp(
        val listening: Boolean = true,
    ) : AutomationCondition
}

enum class AutomationCanBus(val storageKey: String) {
    VEHICLE("vehicle"),
    AUDIO("audio");

    companion object {
        fun fromStorageKey(raw: String?): AutomationCanBus =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: VEHICLE
    }
}

enum class AutomationCanOperation(val storageKey: String) {
    SET("set"),
    TOGGLE("toggle"),
    TRUNK_PULSE("trunk_pulse");

    companion object {
        fun fromStorageKey(raw: String?): AutomationCanOperation =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: SET
    }
}

enum class AutomationMainScreenTarget(val storageKey: String) {
    FULLSCREEN("fullscreen"),
    CURRENT_WINDOW("current_window");

    companion object {
        fun fromStorageKey(raw: String?): AutomationMainScreenTarget =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: FULLSCREEN
    }
}

enum class AutomationBuiltinActionType(val storageKey: String) {
    OPEN_MENU("open_menu"),
    FINISH_AND_START_TRIP("finish_and_start_trip"),
    RESET_MOTOR_HOURS("reset_motor_hours"),
    RESTART_TBOX("restart_tbox"),
    TOGGLE_APP_DAY_NIGHT_THEME("toggle_app_day_night_theme"),
    ENABLE_HEAD_UNIT_AUTO_THEME("enable_head_unit_auto_theme"),
    /** Explicit day/night like Car Settings: stringValue `light` / `dark` / `auto`. */
    SET_HU_DAY_NIGHT_THEME("set_hu_day_night_theme"),
    TOGGLE_MIRROR_ADJUST_MODE("toggle_mirror_adjust_mode"),
    TOGGLE_HIDE_FLOATING_PANELS("toggle_hide_floating_panels"),
    TOGGLE_FLOATING_PANELS_ENABLED("toggle_floating_panels_enabled"),
    /** `stringValue` = floating screen id; `intValue` = 0 toggle, 1 show, 2 hide. */
    SET_FLOATING_SCREEN_VISIBILITY("set_floating_screen_visibility"),
    ESP_RELAY_SET("esp_relay_set"),
    ESP_RELAY_TOGGLE("esp_relay_toggle"),
    ESP_RELAY_PULSE("esp_relay_pulse"),
    ESP_BLE_RELAY_SET("esp_ble_relay_set"),
    ESP_BLE_RELAY_TOGGLE("esp_ble_relay_toggle"),
    ESP_BLE_RELAY_PULSE("esp_ble_relay_pulse"),
    MEDIA_PREVIOUS("media_previous"),
    MEDIA_PLAY_PAUSE("media_play_pause"),
    MEDIA_PLAY("media_play"),
    MEDIA_NEXT("media_next"),
    MEDIA_TOGGLE_LIKE("media_toggle_like"),
    SET_MEDIA_VOLUME("set_media_volume"),
    SET_PHONE_VOLUME("set_phone_volume"),
    SET_NAVI_VOLUME("set_navi_volume"),
    SET_VOICE_VOLUME("set_voice_volume"),
    /** stringValue: `only` / `assist` / `off` (shared UI 1/2/3). */
    SET_HEADREST_SPEAKER("set_headrest_speaker"),
    CYCLE_MOCK_LOCATION_MODE("cycle_mock_location_mode"),
    GNSS_MODULE_REBOOT("gnss_module_reboot"),
    SET_SIMULATED_LOCATION_SOURCE_LOSS("set_simulated_location_source_loss"),
    SET_GEO_DEBUG_LOG("set_geo_debug_log"),
    WIFI_SET_ENABLED("wifi_set_enabled"),
    WIFI_CONNECT("wifi_connect"),
    WIFI_DISCONNECT("wifi_disconnect"),
    BLUETOOTH_SET_ENABLED("bluetooth_set_enabled"),
    BLUETOOTH_CONNECT("bluetooth_connect"),
    BLUETOOTH_DISCONNECT("bluetooth_disconnect"),
    WIFI_MODEM_SET_DATA("wifi_modem_set_data"),
    WIFI_MODEM_REBOOT("wifi_modem_reboot"),
    /** Enable/disable head-unit ADB TCP (:5555) via [vad.dashing.tbox.adb.HuAdbControl]. */
    ADB_SET_TCP("adb_set_tcp"),
    /**
     * Run a shell command over localhost ADB. Enables TCP if needed, then restores
     * previous TCP only when this session turned it on ([vad.dashing.tbox.adb.LocalhostAdbSession]).
     */
    ADB_SHELL("adb_shell"),
    /**
     * Force-stop an application via localhost ADB (`am force-stop <package>`).
     * [AutomationAction.Builtin.stringValue] is the package name.
     * Same TCP restore semantics as [ADB_SHELL].
     */
    ADB_FORCE_STOP("adb_force_stop"),
    /**
     * Synchronize phone contacts into the stock Bluetooth store via localhost ADB.
     * Same TCP restore semantics as [ADB_SHELL]. Contacts stay in the HU Bluetooth
     * store, not Android ContactsContract.
     */
    CONTACTS_SYNC("contacts_sync"),
    SET_HU_SCREEN_BRIGHTNESS("set_hu_screen_brightness"),
    SET_HU_SCREEN_AUTO_BRIGHTNESS("set_hu_screen_auto_brightness"),
    SHOW_TOAST("show_toast"),
    SHOW_ALERT("show_alert"),
    SET_AUTOMATION_TRIGGER_WIDGET("set_automation_trigger_widget"),
    /**
     * Enable or disable a target automation by id ([AutomationAction.Builtin.stringValue]).
     * [AutomationAction.Builtin.boolValue]: `true` = enable, `false` = disable.
     * No toggle — already-in-target-state is a no-op success.
     * A rule may disable itself (current run is cancelled on definition reload).
     */
    SET_AUTOMATION_ENABLED("set_automation_enabled"),
    /**
     * Engage ACC/CCS and converge to target (setpoint widget tap).
     * [AutomationAction.Builtin.stringValue]: `acc` / `ccs`, optional `:increaseMs:decreaseMs`;
     * [AutomationAction.Builtin.intValue]: target km/h 30…150 (0 → widget default 90).
     * Long-running: executor awaits converge completion.
     */
    CRUISE_ENGAGE_TO_TARGET("cruise_engage_to_target"),
    /** Pause Active cruise (MFS Cancel 212). stringValue: `acc` / `ccs`. */
    CRUISE_PAUSE("cruise_pause"),
    /** Full off (MFS 210). stringValue: `acc` / `ccs`. */
    CRUISE_FULL_OFF("cruise_full_off"),
    /** Resume prior setpoint from Standby (RES+). stringValue: `acc` / `ccs`. */
    CRUISE_RESUME("cruise_resume"),
    /**
     * Activate at current speed via SET− (status swipe-down / AccCruiseController.activateAtCurrentSpeed).
     * stringValue: `acc` / `ccs`. Standby/Off → SET− (Off enables first); else no-op.
     */
    CRUISE_ACTIVATE_AT_CURRENT_SPEED("cruise_activate_at_current_speed"),
    /**
     * Nudge Active setpoint ±1 km/h (RES+ / SET−).
     * stringValue: `acc` / `ccs`; intValue: `+1` or `-1`.
     */
    CRUISE_NUDGE("cruise_nudge"),
    /**
     * Start VAD Voice listening session (exported Intent LISTEN).
     * No parameters. Safe — opens [vad.dashing.voice] if installed.
     */
    START_VAD_VOICE("start_vad_voice"),
    /**
     * Outgoing HFP call via Telecom `ACTION_CALL`.
     * [AutomationAction.Builtin.stringValue] = phone number.
     */
    PLACE_CALL("place_call"),
    /**
     * Answer an incoming HFP call (best-effort; may fail without privileges).
     * No parameters. Gated by [vad.dashing.tbox.phone.PhoneCallStateRepository] capabilities.
     */
    ANSWER_CALL("answer_call"),
    /**
     * Hang up / reject the current HFP call (best-effort; may fail without privileges).
     * No parameters. Gated by [vad.dashing.tbox.phone.PhoneCallStateRepository] capabilities.
     */
    HANGUP_CALL("hangup_call"),
    /**
     * Open or close a «Камеры ГУ» window.
     * [AutomationAction.Builtin.intValue] is the camera id (4/5/8/9/0/1/3).
     * [AutomationAction.Builtin.stringValue] is `open <x> <y> <w> <h>` (screen percent),
     * `close`, or `close_all`. If the service is not listening, the command asks it to start
     * and retries. A status poll does not start it.
     */
    CAMD_WINDOW("camd_window"),
    /**
     * «Держать штатный AVM отключенным».
     * [AutomationAction.Builtin.boolValue] `true` sends `AVM ON` (keep stopped).
     * `false` sends `AVM OFF`: raw windows close and stock AVMapp starts.
     */
    CAMD_KEEP_AVM("camd_keep_avm"),
    /**
     * Dashcam master switch («Камеры ГУ» регистратор).
     * [AutomationAction.Builtin.boolValue] `true` → `REC ON`, `false` → `REC OFF`.
     * Not the same as recording-active (see signals `camd_recorder_enabled` /
     * `camd_recording_active`). Folder and cameras must already be set in camd.
     */
    CAMD_RECORDER("camd_recorder"),
    /**
     * Dashcam emergency save (camd 0.8.6+), one-shot `REC SOS` (alias `REC SAVE`).
     * No parameters. Replies: `OK state=rec_sos started|busy`; errors
     * `error=rec_off` / `error=no_sos_folder`. The dashcam must be on.
     */
    CAMD_RECORDER_SOS("camd_recorder_sos"),
    /**
     * DCL Smart ACC on/off via `setSmartAcc`.
     * [AutomationAction.Builtin.boolValue] = enabled.
     * [AutomationAction.Builtin.intValue] > 0 → optional `targetSpeed` km/h; `0` = omit.
     * [AutomationAction.Builtin.stringValue]: empty = omit `configEnabled`;
     * `true` / `false` = set launcher option «Скорость АСС по ограничению».
     */
    DCL_SET_SMART_ACC("dcl_set_smart_acc"),
    /** DCL Smart ACC toggle via `toggleSmartAcc`. No parameters. */
    DCL_TOGGLE_SMART_ACC("dcl_toggle_smart_acc"),
    /**
     * Android soft-nav Home (`GLOBAL_ACTION_HOME`).
     * Same accessibility path as the `androidNavHomeWidget` tile. No parameters.
     */
    NAV_HOME("nav_home"),
    /**
     * Android soft-nav Back (`GLOBAL_ACTION_BACK`).
     * Same accessibility path as the `androidNavBackWidget` tile. No parameters.
     */
    NAV_BACK("nav_back"),
    /**
     * Show the screensaver overlay (`TYPE_ACCESSIBILITY_OVERLAY`).
     * Mirrors the `screensaverWidget` tile / [vad.dashing.tbox.ScreensaverActions.showAwait];
     * no-op if already shown. No parameters.
     */
    SCREENSAVER_SHOW("screensaver_show"),
    /**
     * Hide the screensaver overlay if it is shown.
     * Mirrors [vad.dashing.tbox.ScreensaverActions.hideAwait]. No parameters.
     */
    SCREENSAVER_HIDE("screensaver_hide"),
    /**
     * Show the fullscreen ambient-effect overlay (`TYPE_APPLICATION_OVERLAY`, touch-through).
     * [AutomationAction.Builtin.stringValue]: `kind=…;opacity=…;density=…;fps=…;speed=…;size=…`
     * (same Behavior fields as the tile). Blank uses the first ambient-effect tile
     * settings, or defaults.
     */
    AMBIENT_EFFECT_START("ambient_effect_start"),
    /**
     * Hide the ambient-effect overlay if it is shown. No parameters.
     */
    AMBIENT_EFFECT_STOP("ambient_effect_stop"),
    ;

    companion object {
        fun fromStorageKey(raw: String?): AutomationBuiltinActionType? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

sealed interface AutomationAction {
    data class Delay(
        val durationMillis: Long,
    ) : AutomationAction

    data class IfThenElse(
        val condition: AutomationCondition,
        val thenActions: List<AutomationAction>,
        val elseActions: List<AutomationAction> = emptyList(),
    ) : AutomationAction

    /**
     * The persisted property id is accepted only when [AutomationCanCatalog] exposes it.
     * Users never enter arbitrary ids; codec validation blocks hand-edited unsafe values.
     *
     * [value] is the legacy / A9-canonical raw int. Optional [valueKey] (`on`/`off`,
     * `close`/`open`/`vent`, …) makes binary and window actions portable across A9/A10;
     * see [AutomationCanValueCodec].
     */
    data class CanCommand(
        val bus: AutomationCanBus = AutomationCanBus.VEHICLE,
        val propertyId: Int,
        val operation: AutomationCanOperation,
        val value: Int = 0,
        val valueKey: String? = null,
    ) : AutomationAction

    data class LaunchApplication(
        val packageName: String,
        val launchMode: AppLauncherLaunchMode = AppLauncherLaunchMode.DEFAULT,
        val freeformSide: FreeformLaunchSide = FreeformLaunchSide.DEFAULT,
        val freeformPercent: Int = FreeformLaunchBounds.DEFAULT_PERCENT,
        val freeformOverlayPage: Int? = null,
        val freeformOverlayCrop: Boolean = false,
        /** Target display for [AppLauncherLaunchMode.VIRTUAL_DISPLAY]; ignored otherwise. */
        val virtualDisplayId: Int? = null,
        /** Stored resolution for remapping [virtualDisplayId] after launcher recreates VDs. */
        val virtualDisplayWidthPx: Int? = null,
        val virtualDisplayHeightPx: Int? = null,
    ) : AutomationAction

    data class OpenMainScreen(
        val page: Int,
        val target: AutomationMainScreenTarget = AutomationMainScreenTarget.FULLSCREEN,
    ) : AutomationAction

    data class HttpRequest(
        val yaml: String = DEFAULT_HTTP_REQUEST_WIDGET_YAML,
        val openBrowser: Boolean = false,
    ) : AutomationAction

    /**
     * Parameters are interpreted by [type]. They keep the persisted schema stable while allowing
     * the complete existing user-action catalog to share one executor.
     */
    data class Builtin(
        val type: AutomationBuiltinActionType,
        val intValue: Int = 0,
        val stringValue: String = "",
        val boolValue: Boolean = false,
    ) : AutomationAction
}

/**
 * Execution mode of the [AutomationBuiltinActionType.SET_AUTOMATION_TRIGGER_WIDGET] action.
 * Persisted through the generic builtin slots: `intValue == AUTOMATION_TRIGGER_WIDGET_TOGGLE_INT`
 * means [TOGGLE]; any other `intValue` falls back to [AutomationAction.Builtin.boolValue].
 */
enum class AutomationTriggerWidgetCommand {
    ACTIVATE,
    DEACTIVATE,
    TOGGLE,
}

fun builtinActionTriggerWidgetCommand(action: AutomationAction.Builtin): AutomationTriggerWidgetCommand =
    when {
        action.intValue == AUTOMATION_TRIGGER_WIDGET_TOGGLE_INT -> AutomationTriggerWidgetCommand.TOGGLE
        action.boolValue -> AutomationTriggerWidgetCommand.ACTIVATE
        else -> AutomationTriggerWidgetCommand.DEACTIVATE
    }

data class AutomationDefinition(
    val id: String = newAutomationNodeId(),
    val name: String,
    val description: String = "",
    val enabled: Boolean = false,
    val triggers: List<AutomationTrigger>,
    /** Top-level conditions are combined with AND. */
    val conditions: List<AutomationCondition> = emptyList(),
    val actions: List<AutomationAction>,
    val runMode: AutomationRunMode = AutomationRunMode.SINGLE,
    val maxRuns: Int = 1,
    /**
     * One timeout for the whole top-level AND group of [conditions].
     * `0` — if conditions are false at trigger time, skip immediately.
     * `> 0` — wait until trigger still matches **and** all conditions are true, or until timeout.
     */
    val conditionWaitMillis: Long = AUTOMATION_DEFAULT_CONDITION_WAIT_MS,
) {
    companion object {
        fun newDraft(): AutomationDefinition =
            AutomationDefinition(
                name = "",
                triggers = listOf(
                    AutomationTrigger.SystemEvent(
                        id = "1",
                        event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                    ),
                ),
                actions = emptyList(),
            )
    }

    fun duplicated(): AutomationDefinition = copy(
        id = newAutomationNodeId(),
        name = duplicatedAutomationName(name),
        enabled = false,
    )
}

internal fun duplicatedAutomationName(name: String): String {
    val base = name.trim().ifEmpty { ruEn("Автоматизация", "Automation") }
    return ruEn("$base (копия)", "$base (copy)")
}

data class AutomationDocument(
    val formatVersion: Int = AUTOMATION_FORMAT_VERSION,
    val automations: List<AutomationDefinition> = emptyList(),
)

data class AutomationSignalKey(
    val signal: AutomationSignalId,
    val source: AutomationSignalSource,
    /**
     * Bound BLE MAC for [AutomationSignalId.ESP_BLE_BATTERY]; null for other signals.
     * Compared case-insensitively via normalized lowercase form from the codec/UI.
     */
    val mac: String? = null,
    /**
     * Paired BLE relay id for [AutomationSignalId.ESP_BLE_RELAY_0]/[AutomationSignalId.ESP_BLE_RELAY_1].
     * Null is not an index lookup.
     */
    val relayId: String? = null,
    /** 0-based mask bit for that board. Ignored for every other signal. */
    val relayChannel: Int = 0,
    /** [AutomationSignalId.ELM327_METRIC] pid id; null for other signals. */
    val elmPidId: String? = null,
)

fun automationElmPidIdOrNull(signal: AutomationSignalId, elmPidId: String): String? {
    if (signal != AutomationSignalId.ELM327_METRIC) return null
    val key = elmPidId.trim()
    if (key.isEmpty()) return null
    vad.dashing.tbox.obd.ElmMetricCatalog.fromId(key)?.let { return it.id }
    // Keep Jetour UDS ids before catalog asset load; unknown Mode 01 stays null.
    if (vad.dashing.tbox.obd.JetourUdsPid.isUdsId(key) &&
        vad.dashing.tbox.obd.ElmMetricCatalog.jetourPids().isEmpty()
    ) {
        return vad.dashing.tbox.obd.ElmMetricCatalog.normalizeId(key)
    }
    return null
}

fun elmMetricSignalKey(
    signal: AutomationSignalId,
    source: AutomationSignalSource,
    elmPidId: String,
): AutomationSignalKey {
    if (signal != AutomationSignalId.ELM327_METRIC) {
        return AutomationSignalKey(signal, source)
    }
    return AutomationSignalKey(
        signal = signal,
        source = source,
        elmPidId = automationElmPidIdOrNull(signal, elmPidId),
    )
}

internal fun bleRelaySignalKey(
    signal: AutomationSignalId,
    source: AutomationSignalSource,
    relayId: String,
    relayChannel: Int,
): AutomationSignalKey {
    if (!isBleRelaySignal(signal)) {
        return AutomationSignalKey(signal, source)
    }
    return AutomationSignalKey(
        signal = signal,
        source = source,
        relayId = EspBleRelayIds.normalize(relayId).ifBlank { null },
        relayChannel = relayChannel,
    )
}

/** Non-blank MAC only for [AutomationSignalId.ESP_BLE_BATTERY]; otherwise null. */
fun automationSignalMacOrNull(signal: AutomationSignalId, mac: String): String? {
    if (signal != AutomationSignalId.ESP_BLE_BATTERY) return null
    val normalized = mac.trim().lowercase()
    return normalized.takeIf { it.isNotEmpty() }
}

sealed interface AutomationSignalValue {
    data class Number(val value: Double) : AutomationSignalValue
    data class State(val value: String) : AutomationSignalValue
    data class Position(val latitude: Double, val longitude: Double) : AutomationSignalValue
    data object Unavailable : AutomationSignalValue
}

internal val AUTOMATION_GEO_DISPLAY_KEY = AutomationSignalKey(
    signal = AutomationSignalId.GEO_POSITION,
    source = AutomationSignalSource.APP,
)

fun automationGeofenceRearmRadius(
    direction: AutomationGeofenceDirection,
    zoneRadiusMeters: Double,
    currentRearmRadiusMeters: Double,
): Double {
    if (!zoneRadiusMeters.isFinite() || zoneRadiusMeters < 0.0) return currentRearmRadiusMeters
    val rearm = currentRearmRadiusMeters
    return when (direction) {
        AutomationGeofenceDirection.ENTER ->
            if (rearm.isFinite() && rearm > zoneRadiusMeters) {
                rearm
            } else {
                zoneRadiusMeters + AUTOMATION_GEOFENCE_RADIUS_GAP_M
            }

        AutomationGeofenceDirection.EXIT ->
            if (rearm.isFinite() && rearm >= 0.0 && rearm < zoneRadiusMeters) {
                rearm
            } else {
                (zoneRadiusMeters - AUTOMATION_GEOFENCE_RADIUS_GAP_M).coerceAtLeast(0.0)
            }
    }
}

data class AutomationSignalSample(
    val key: AutomationSignalKey,
    val value: AutomationSignalValue,
    val observedAtElapsedMillis: Long,
)

data class AutomationTriggerContext(
    val automationId: String,
    val triggerId: String,
    val firedAtEpochMillis: Long,
    val oldValue: AutomationSignalValue? = null,
    val newValue: AutomationSignalValue? = null,
)

internal fun newAutomationNodeId(): String = UUID.randomUUID().toString()

internal fun nextAutomationTriggerId(existingIds: Collection<String>): String {
    val used = existingIds.mapNotNull { raw ->
        raw.trim().toIntOrNull()?.takeIf { it > 0 }
    }.toSet()
    var candidate = 1
    while (candidate in used) {
        candidate++
    }
    return candidate.toString()
}
