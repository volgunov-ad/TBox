package vad.dashing.tbox.externalapi

object ExternalApiConstants {
    const val API_VERSION = 1
    /**
     * 25 — builtin `set_floating_screen_visibility` (stringValue = screen id, intValue = operation).
     * 24 — Bluetooth signals `bluetooth_enabled` / `bluetooth_connected` / `bluetooth_device`
     * and builtins `bluetooth_set_enabled` / `bluetooth_connect` / `bluetooth_disconnect`
     * plus `contacts_sync` (A9 in-process `wt.bluetooth`, A10 localhost ADB, stock Bluetooth store).
     * 23 — ambient-effect builtins `ambient_effect_start` / `ambient_effect_stop`
     * (touch-through fullscreen overlay).
     * 22 — screensaver builtins `screensaver_show` / `screensaver_hide` (a11y overlay).
     * 21 — ELM327 metric signal / OBD widget catalog bump.
     * 20 — DCL UI snapshot packages / overlay: `dcl_overlay_open` (on/off),
     * `dcl_left_package` / `dcl_right_package` / `dcl_foreground_package` (package state),
     * source `app` from `DclLauncherApiRepository.uiState`.
     * 19 — previous background-service start: `minutes_since_previous_background_service_start`
     * (same-boot elapsedRealtime minutes, else wall-clock) and
     * `previous_background_service_start_epoch_s` (Unix epoch seconds), source `app`, polled every 5 s.
     * 18 — uptime signals `background_service_uptime_s` / `android_uptime_s` (whole seconds,
     * source `app`, polled every 1 s).
     * 17 — ambient-light write actions (`atmo_light_*` can_command) and signal scale
     * aligned with HU CFG 26/27/28 (mode 0 backlight / 1 off / 2 forced; brightness 1…8;
     * colour 1…8).
     * 16 — dual-source (TBox vs mbCAN/VHAL) for brake / hazard / turns / EPB / HVAC
     * power·recirc·sync·rear defrost·fan direction·temps·fan speed, plus new
     * `door_open` and ambient-light `atmo_light_*` signals.
     * 15 — per-window camd open signals `camd_window_8` / `9` / `4` / `5` / `0` / `1` / `3`
     * (`on` when that id is in STATUS `windows=`).
     * 14 — HU load (`cpu_usage_percent`, `free_ram_percent`, `data_fill_percent`),
     * nav builtins `nav_home` / `nav_back`, and camd status
     * (`camd_service_listening`, `camd_keep_avm_enabled`, `camd_avm_state`, `camd_open_windows`).
     * 13 — HU SoC/CPU/GPU temperatures.
     */
    const val CATALOG_VERSION = 25

    const val DEFAULT_PORT = 8765
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535

    const val PAIRING_TIMEOUT_MS = 120_000L

    /** Approved/denied pair results stay pollable this long after the pairing window. */
    const val PAIR_RESULT_TTL_MS = 10L * 60L * 1000L
    const val MAX_PENDING_PAIR_REQUESTS = 10

    /** Idle tokens older than this many calendar months are removed after the API starts. */
    const val TOKEN_IDLE_MONTHS = 6

    /** Sweep runs once the server has been up long enough for an early request to refresh usage. */
    const val TOKEN_EXPIRY_CHECK_DELAY_MS = 60_000L

    /** Successful calls update memory immediately; disk is rewritten at this interval. */
    const val TOKEN_USAGE_PERSIST_INTERVAL_MS = 60L * 60L * 1000L

    const val PATH_HEALTH = "/v1/health"
    const val PATH_PAIR_REQUEST = "/v1/pair/request"
    const val PATH_PAIR_STATUS = "/v1/pair/status"
    const val PATH_CATALOG = "/v1/catalog"
    const val PATH_SIGNALS = "/v1/signals"
    const val PATH_ACTIONS_INVOKE = "/v1/actions/invoke"
    const val PATH_AUTOMATIONS = "/v1/automations"
    const val PATH_AUTOMATIONS_RUN_PREFIX = "/v1/automations/"
    const val PATH_WEB_PANEL = "/"
    const val PATH_WEB_PANEL_ALIAS = "/panel"
    const val PATH_PHONE_CONTACTS = "/v1/phone/contacts"
    const val PATH_PHONE_CALLS = "/v1/phone/calls"
    const val PATH_PHONE_CONTACTS_LOOKUP = "/v1/phone/contacts/lookup"

    const val PHONE_CONTACTS_MAX_LIMIT = 5000
    const val PHONE_CALLS_MAX_LIMIT = 500

    const val MAX_ACTIONS_PER_REQUEST = 20
    const val MAX_SIGNAL_IDS_PER_REQUEST = 50

    const val MAX_REQUEST_LINE_BYTES = 8 * 1024
    const val MAX_HEADER_BYTES = 32 * 1024
    const val MAX_HEADER_COUNT = 100
    const val MAX_BODY_BYTES = 256 * 1024
    const val MAX_CONCURRENT_CLIENTS = 8
}
