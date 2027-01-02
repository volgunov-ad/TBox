package vad.dashing.tbox

import android.content.Context
import android.content.Intent

/** Intent actions and extras for [BackgroundService]. UI talks to the service through these constants. */
object BackgroundServiceContract {
    const val LOCATION_UPDATE_TIME = 1
    const val NOTIFICATION_ID = 50047
    const val CHANNEL_ID = "tbox_background_channel"
    const val ACTION_UPDATE_WIDGET = "vad.dashing.tbox.UPDATE_WIDGET"
    const val EXTRA_SIGNAL_LEVEL = "vad.dashing.tbox.SIGNAL_LEVEL"
    const val EXTRA_TBOX_STATUS = "vad.dashing.tbox.TBOX_STATUS"
    const val EXTRA_NET_TYPE = "vad.dashing.tbox.NET_TYPE"
    const val EXTRA_APN_STATUS = "vad.dashing.tbox.EXTRA_APN_STATUS"
    const val EXTRA_PIN = "vad.dashing.tbox.EXTRA_PIN"
    const val EXTRA_PUK = "vad.dashing.tbox.EXTRA_PUK"
    const val EXTRA_THEME = "vad.dashing.tbox.EXTRA_THEME"
    const val EXTRA_AT_CMD = "vad.dashing.tbox.EXTRA_AT_CMD"
    const val EXTRA_WIDGET_SHOW_INDICATOR = "vad.dashing.tbox.EXTRA_WIDGET_SHOW_INDICATOR"
    const val EXTRA_WIDGET_SHOW_LOC_INDICATOR = "vad.dashing.tbox.EXTRA_WIDGET_SHOW_LOC_INDICATOR"
    const val EXTRA_LOC_SET_POSITION = "vad.dashing.tbox.EXTRA_LOC_SET_POSITION"
    const val EXTRA_LOC_TRUE_POSITION = "vad.dashing.tbox.EXTRA_LOC_TRUE_POSITION"
    const val EXTRA_LOC_RETAINING = "vad.dashing.tbox.EXTRA_LOC_RETAINING"
    const val EXTRA_APP_NAME = "vad.dashing.tbox.EXTRA_APP_NAME"
    const val ACTION_START = "vad.dashing.tbox.START"
    /** Present when [ACTION_START] was triggered after [android.content.Intent.ACTION_BOOT_COMPLETED]. */
    const val EXTRA_START_FROM_BOOT = "vad.dashing.tbox.START_FROM_BOOT"
    /** Source broadcast action that initiated boot-time start (BOOT/LOCKED_BOOT/QUICKBOOT). */
    const val EXTRA_START_SOURCE_ACTION = "vad.dashing.tbox.START_SOURCE_ACTION"
    const val ACTION_STOP = "vad.dashing.tbox.STOP"
    const val ACTION_RESTART = "vad.dashing.tbox.RESTART"
    const val ACTION_SEND_AT = "vad.dashing.tbox.SEND_AT"
    const val ACTION_MODEM_CHECK = "vad.dashing.tbox.MODEM_CHECK"
    const val ACTION_MODEM_OFF = "vad.dashing.tbox.MODEM_OFF"
    const val ACTION_MODEM_ON = "vad.dashing.tbox.MODEM_ON"
    const val ACTION_MODEM_FLY = "vad.dashing.tbox.MODEM_FLY"
    const val ACTION_WIFI_MODEM_DATA_ON = "vad.dashing.tbox.WIFI_MODEM_DATA_ON"
    const val ACTION_WIFI_MODEM_DATA_OFF = "vad.dashing.tbox.WIFI_MODEM_DATA_OFF"
    const val ACTION_WIFI_MODEM_REBOOT = "vad.dashing.tbox.WIFI_MODEM_REBOOT"
    const val ACTION_TBOX_REBOOT = "vad.dashing.tbox.TBOX_REBOOT"
    const val ACTION_APN1_RESTART = "vad.dashing.tbox.APN1_RESTART"
    const val ACTION_APN1_FLY = "vad.dashing.tbox.APN1_FLY"
    const val ACTION_APN1_RECONNECT = "vad.dashing.tbox.APN1_RECONNECT"
    const val ACTION_APN2_RESTART = "vad.dashing.tbox.APN2_RESTART"
    const val ACTION_APN2_FLY = "vad.dashing.tbox.APN2_FLY"
    const val ACTION_APN2_RECONNECT = "vad.dashing.tbox.APN2_RECONNECT"
    const val ACTION_CLOSE = "vad.dashing.tbox.CLOSE"
    const val ACTION_OPEN = "vad.dashing.tbox.OPEN"
    const val ACTION_PIN = "vad.dashing.tbox.PIN"
    const val ACTION_PUK = "vad.dashing.tbox.PUK"
    const val ACTION_TBOX_APP_SUSPEND = "vad.dashing.tbox.TBOX_APP_SUSPEND"
    const val ACTION_TBOX_APP_RESUME = "vad.dashing.tbox.TBOX_APP_RESUME"
    const val ACTION_TBOX_APP_STOP = "vad.dashing.tbox.TBOX_APP_STOP"
    const val ACTION_GET_INFO = "vad.dashing.tbox.GET_INFO"
    /** Expert: UDA DiagReq ReadDtc for one CFG ecu id. Extra: [EXTRA_UDA_ECU_ID]. */
    const val ACTION_UDA_READ_DTC = "vad.dashing.tbox.UDA_READ_DTC"
    const val EXTRA_UDA_ECU_ID = "vad.dashing.tbox.EXTRA_UDA_ECU_ID"
    /**
     * Expert: trial UDA ReadDid for one Jetour catalog row.
     * Extra: [EXTRA_UDA_UDS_HDR] and [EXTRA_UDA_UDS_CMD] (`7E0`, `22010A`).
     */
    const val ACTION_UDA_UDS_PROBE = "vad.dashing.tbox.UDA_UDS_PROBE"
    /** `HDR:CMD`, for example `7E0:22010A`. */
    const val EXTRA_UDA_UDS_ID = "vad.dashing.tbox.EXTRA_UDA_UDS_ID"
    /** Expert: raw CRT vctrl frame (CMD 0x26, 45 bytes). Extra: hex payload or empty for lock-close. */
    const val ACTION_CRT_VCTRL = "vad.dashing.tbox.CRT_VCTRL"
    const val EXTRA_CRT_VCTRL_HEX = "vad.dashing.tbox.EXTRA_CRT_VCTRL_HEX"
    /**
     * Expert: any CRT command. Extra is hex: first byte is the command, the rest is the payload
     * (`01 00 00` version, `12 00 00 01 0F` GetDid VIN).
     */
    const val ACTION_CRT_CMD = "vad.dashing.tbox.CRT_CMD"
    const val EXTRA_CRT_CMD_HEX = "vad.dashing.tbox.EXTRA_CRT_CMD_HEX"
    const val ACTION_SUSPEND_OVERLAYS = "vad.dashing.tbox.SUSPEND_OVERLAYS"
    const val ACTION_RESUME_OVERLAYS = "vad.dashing.tbox.RESUME_OVERLAYS"
    const val ACTION_HIDE_FLOATING_SCREENS = "vad.dashing.tbox.HIDE_FLOATING_SCREENS"
    const val ACTION_READ_ALL_SMS = "vad.dashing.tbox.READ_ALL_SMS"
    /** End current active trip and start a new one (same as manual "finish" in UI). */
    const val ACTION_TRIP_FINISH_AND_START = "vad.dashing.tbox.TRIP_FINISH_AND_START"
    /** Run saved automation actions now (skip trigger and top-level conditions). */
    const val ACTION_AUTOMATION_RUN_NOW = "vad.dashing.tbox.AUTOMATION_RUN_NOW"
    const val EXTRA_AUTOMATION_ID = "vad.dashing.tbox.EXTRA_AUTOMATION_ID"
    /**
     * Reload trips from DataStore and reset in-RAM trip tracking buffers (odometer, fuel step,
     * persist snapshot). Used after settings backup import while the service is running.
     */
    const val ACTION_RELOAD_TRIPS_FROM_STORE = "vad.dashing.tbox.RELOAD_TRIPS_FROM_STORE"
    /** Обучение калибровки уровня топлива по одной записи заправки ([EXTRA_REFUEL_ID]). */
    const val ACTION_FUEL_CALIBRATION_TRAIN = "vad.dashing.tbox.FUEL_CALIBRATION_TRAIN"
    /** Manual Multigo price refresh for one refuel ([EXTRA_REFUEL_ID]). */
    const val ACTION_REFRESH_REFUEL_PRICES = "vad.dashing.tbox.REFRESH_REFUEL_PRICES"
    const val EXTRA_REFUEL_ID = "vad.dashing.tbox.EXTRA_REFUEL_ID"
    /**
     * Bring [MainActivity] to the foreground (singleTask). Optional delay via [EXTRA_OPEN_MAIN_DELAY_MS].
     * Repeated intents cancel the previous scheduled launch and start a new timer.
     * After the first launch, waits two seconds and, if [MainActivityForegroundTracker] still
     * reports [MainActivity] not in the foreground, retries once.
     */
    const val ACTION_OPEN_MAIN_ACTIVITY = "vad.dashing.tbox.OPEN_MAIN_ACTIVITY"
    const val EXTRA_OPEN_MAIN_DELAY_MS = "vad.dashing.tbox.EXTRA_OPEN_MAIN_DELAY_MS"
    /** Double-tap on «hide floating panels» tile: hide other overlays or restore them. */
    const val ACTION_TOGGLE_HIDE_OTHER_FLOATING_PANELS =
        "vad.dashing.tbox.TOGGLE_HIDE_OTHER_FLOATING_PANELS"
    const val EXTRA_FLOATING_PANEL_ORIGIN_ID = "vad.dashing.tbox.EXTRA_FLOATING_PANEL_ORIGIN_ID"
    /**
     * When true (default), [EXTRA_FLOATING_PANEL_ORIGIN_ID] is kept visible and the rest are hidden.
     * When false (embedded dashboard / MainScreen), all currently shown floating panels are hidden.
     */
    const val EXTRA_FLOATING_HIDE_EXCLUDE_ORIGIN =
        "vad.dashing.tbox.EXTRA_FLOATING_HIDE_EXCLUDE_ORIGIN"
    /** Flip `enabled` on other floating panels (or all when extra is true). */
    const val ACTION_TOGGLE_FLOATING_PANELS_ENABLED =
        "vad.dashing.tbox.TOGGLE_FLOATING_PANELS_ENABLED"
    const val EXTRA_TOGGLE_FLOATING_ENABLED_ALL =
        "vad.dashing.tbox.EXTRA_TOGGLE_FLOATING_ENABLED_ALL"
    const val ACTION_MBCAN_COMMAND = "vad.dashing.tbox.ACTION_MBCAN_COMMAND"
    const val ACTION_SET_MBCAN_DIAGNOSTICS = "vad.dashing.tbox.ACTION_SET_MBCAN_DIAGNOSTICS"
    const val ACTION_SET_MBCAN_DEEP_DIAGNOSTICS = "vad.dashing.tbox.ACTION_SET_MBCAN_DEEP_DIAGNOSTICS"
    const val ACTION_ESP_RELAY_SET = "vad.dashing.tbox.ESP_RELAY_SET"
    const val ACTION_ESP_RELAY_TOGGLE = "vad.dashing.tbox.ESP_RELAY_TOGGLE"
    const val ACTION_ESP_RELAY_PULSE = "vad.dashing.tbox.ESP_RELAY_PULSE"
    const val ACTION_ESP_BLE_RELAY_SET = "vad.dashing.tbox.ESP_BLE_RELAY_SET"
    const val ACTION_ESP_BLE_RELAY_TOGGLE = "vad.dashing.tbox.ESP_BLE_RELAY_TOGGLE"
    const val ACTION_ESP_BLE_RELAY_PULSE = "vad.dashing.tbox.ESP_BLE_RELAY_PULSE"
    const val EXTRA_ESP_RELAY_MASK = "esp_relay_mask"
    const val EXTRA_ESP_RELAY_CHANNEL = "esp_relay_channel"
    const val EXTRA_ESP_RELAY_DURATION_MS = "esp_relay_duration_ms"
    const val EXTRA_ESP_BLE_RELAY_INDEX = "esp_ble_relay_index"
    const val EXTRA_ESP_BLE_RELAY_ID = "esp_ble_relay_id"
    const val EXTRA_ESP_BLE_RELAY_CHANNEL = "esp_ble_relay_channel"
    const val ACTION_ESP_UM980_CMD = "vad.dashing.tbox.ESP_UM980_CMD"
    const val EXTRA_ESP_UM980_CMD = "esp_um980_cmd"
    const val EXTRA_ESP_UM980_CMDS = "esp_um980_cmds"
    const val EXTRA_ESP_UM980_REFRESH_AFTER = "esp_um980_refresh_after"
    /** If > 0, after the batch ensure this SIGNALGROUP (reboot + long pause). */
    const val EXTRA_ESP_UM980_ENSURE_SIGNALGROUP = "esp_um980_ensure_signalgroup"
    const val ACTION_ESP_UM980_BAUD = "vad.dashing.tbox.ESP_UM980_BAUD"
    const val EXTRA_ESP_UM980_BAUD = "esp_um980_baud"
    const val ACTION_ESP_MAG_CHIP = "vad.dashing.tbox.ESP_MAG_CHIP"
    const val EXTRA_ESP_MAG_CHIP = "esp_mag_chip"
    const val ACTION_ESP_SOFTAP_ROUTER = "vad.dashing.tbox.ESP_SOFTAP_ROUTER"
    const val EXTRA_ESP_SOFTAP_ROUTER = "esp_softap_router"
    const val ACTION_ESP_SOFTAP_IDENTITY = "vad.dashing.tbox.ESP_SOFTAP_IDENTITY"
    const val ACTION_ESP_BLE_SET = "vad.dashing.tbox.ESP_BLE_SET"
    const val EXTRA_ESP_BLE_ON = "esp_ble_on"
    const val ACTION_ESP_BLE_LEARN_BEGIN = "vad.dashing.tbox.ESP_BLE_LEARN_BEGIN"
    const val ACTION_ESP_BLE_LEARN_END = "vad.dashing.tbox.ESP_BLE_LEARN_END"
    const val EXTRA_ESP_BLE_LEARN_TIMEOUT_MS = "esp_ble_learn_timeout_ms"
    const val EXTRA_ESP_BLE_KEY = "esp_ble_key"
    const val ACTION_ESP_BLE_KEY_SET = "vad.dashing.tbox.ESP_BLE_KEY_SET"
    const val ACTION_ESP_BLE_FORGET = "vad.dashing.tbox.ESP_BLE_FORGET"
    const val EXTRA_ESP_BLE_MAC = "esp_ble_mac"
    const val EXTRA_ESP_BLE_FORGET_ALL = "esp_ble_forget_all"
    const val ACTION_ESP_PHONE_LEARN_BEGIN = "vad.dashing.tbox.ESP_PHONE_LEARN_BEGIN"
    const val ACTION_ESP_PHONE_LEARN_END = "vad.dashing.tbox.ESP_PHONE_LEARN_END"
    const val ACTION_ESP_PHONE_ALLOW = "vad.dashing.tbox.ESP_PHONE_ALLOW"
    const val ACTION_ESP_PHONE_DENY = "vad.dashing.tbox.ESP_PHONE_DENY"
    const val ACTION_ESP_PHONE_FORGET = "vad.dashing.tbox.ESP_PHONE_FORGET"
    const val EXTRA_ESP_PHONE_ID = "esp_phone_id"
    const val ACTION_ESP_REBOOT = "vad.dashing.tbox.ESP_REBOOT"
    const val ACTION_ESP_OTA = "vad.dashing.tbox.ESP_OTA"
    const val EXTRA_ESP_OTA_PATH = "esp_ota_path"
    /** UM980 `.pkg` firmware update (USB or Companion transport). */
    const val ACTION_UM980_FW = "vad.dashing.tbox.UM980_FW"
    const val EXTRA_UM980_FW_PATH = "um980_fw_path"
    const val EXTRA_UM980_FW_TRANSPORT = "um980_fw_transport" // "usb" | "companion"
    /** Soft-reboot GNSS module for current location source (USB or ESP32/UM980). */
    const val ACTION_GNSS_MODULE_REBOOT = "vad.dashing.tbox.GNSS_MODULE_REBOOT"
    const val ACTION_SET_SIMULATED_LOCATION_SOURCE_LOSS =
        "vad.dashing.tbox.SET_SIMULATED_LOCATION_SOURCE_LOSS"
    const val EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED =
        "vad.dashing.tbox.EXTRA_SIMULATED_LOCATION_SOURCE_LOSS_ENABLED"
    const val ACTION_GEO_DEBUG_LOG_START = "vad.dashing.tbox.GEO_DEBUG_LOG_START"
    const val ACTION_GEO_DEBUG_LOG_STOP = "vad.dashing.tbox.GEO_DEBUG_LOG_STOP"
    const val ACTION_COMPANION_LOG_START = "vad.dashing.tbox.COMPANION_LOG_START"
    const val ACTION_COMPANION_LOG_STOP = "vad.dashing.tbox.COMPANION_LOG_STOP"
    const val ACTION_APP_LOG_START = "vad.dashing.tbox.APP_LOG_START"
    const val ACTION_APP_LOG_STOP = "vad.dashing.tbox.APP_LOG_STOP"
    const val ACTION_ESP_CAN_TX = "vad.dashing.tbox.ESP_CAN_TX"
    const val ACTION_ESP_CAN_BAUD = "vad.dashing.tbox.ESP_CAN_BAUD"
    const val ACTION_ESP_CAN_FILTER = "vad.dashing.tbox.ESP_CAN_FILTER"
    const val ACTION_ESP_CAN_CONSOLE_OPEN = "vad.dashing.tbox.ESP_CAN_CONSOLE_OPEN"
    const val ACTION_ESP_CAN_CONSOLE_CLOSE = "vad.dashing.tbox.ESP_CAN_CONSOLE_CLOSE"
    const val EXTRA_ESP_CAN_TX_ID = "esp_can_tx_id"
    const val EXTRA_ESP_CAN_TX_EXT = "esp_can_tx_ext"
    const val EXTRA_ESP_CAN_TX_DATA = "esp_can_tx_data"
    const val EXTRA_ESP_CAN_TX_RTR = "esp_can_tx_rtr"
    const val EXTRA_ESP_CAN_BAUD = "esp_can_baud"
    const val EXTRA_ESP_CAN_FILTER_ACCEPT_ALL = "esp_can_filter_accept_all"
    const val EXTRA_ESP_CAN_FILTER_ID = "esp_can_filter_id"
    const val EXTRA_ESP_CAN_FILTER_MASK = "esp_can_filter_mask"
    const val EXTRA_ESP_CAN_FILTER_EXT = "esp_can_filter_ext"
    /** Direct USB Unicore ASCII command(s); optional snapshot refresh. */
    const val ACTION_USB_GNSS_UM980_CMD = "vad.dashing.tbox.USB_GNSS_UM980_CMD"
    const val EXTRA_USB_GNSS_UM980_CMD = "usb_gnss_um980_cmd"
    const val EXTRA_USB_GNSS_UM980_CMDS = "usb_gnss_um980_cmds"
    const val EXTRA_USB_GNSS_UM980_REFRESH_AFTER = "usb_gnss_um980_refresh_after"
    const val EXTRA_USB_GNSS_UM980_ENSURE_SIGNALGROUP = "usb_gnss_um980_ensure_signalgroup"
    const val EXTRA_MBCAN_COMMAND_TYPE = "vad.dashing.tbox.EXTRA_MBCAN_COMMAND_TYPE"
    const val EXTRA_MBCAN_PROPERTY_ID = "vad.dashing.tbox.EXTRA_MBCAN_PROPERTY_ID"
    const val EXTRA_MBCAN_VALUE = "vad.dashing.tbox.EXTRA_MBCAN_VALUE"
    const val EXTRA_MBCAN_DIAGNOSTICS_ENABLED = "vad.dashing.tbox.EXTRA_MBCAN_DIAGNOSTICS_ENABLED"
    const val EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED = "vad.dashing.tbox.EXTRA_MBCAN_DEEP_DIAGNOSTICS_ENABLED"
    const val MBCAN_COMMAND_TOGGLE_PROPERTY = "TOGGLE_PROPERTY"
    const val MBCAN_COMMAND_SET_PROPERTY = "SET_PROPERTY"
    /** Show MainScreen as a dedicated window-mode overlay (beside freeform companion). */
    const val ACTION_SHOW_MAIN_SCREEN_WINDOW = "vad.dashing.tbox.SHOW_MAIN_SCREEN_WINDOW"
    /** Hide the MainScreen window-mode overlay. */
    const val ACTION_HIDE_MAIN_SCREEN_WINDOW = "vad.dashing.tbox.HIDE_MAIN_SCREEN_WINDOW"
    /**
     * Exit window mode on the service main thread: immediate overlay teardown and finish
     * freeform anchor. Optionally restores [MainActivity] after a short settle when
     * [EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN] is true.
     */
    const val ACTION_EXIT_WINDOW_MODE = "vad.dashing.tbox.EXIT_WINDOW_MODE"
    const val EXTRA_MAIN_SCREEN_WINDOW_IMMEDIATE = "vad.dashing.tbox.EXTRA_MAIN_SCREEN_WINDOW_IMMEDIATE"
    /** When true with [ACTION_EXIT_WINDOW_MODE], bring [MainActivity] to front after teardown. */
    const val EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN =
        "vad.dashing.tbox.EXTRA_EXIT_WINDOW_MODE_RESTORE_MAIN"
}

/** Intent targeting [BackgroundService] without leaking the service class into UI callers. */
fun backgroundServiceIntent(context: Context): Intent =
    Intent(context, BackgroundService::class.java)
