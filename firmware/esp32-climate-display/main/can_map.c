#include "can_map.h"

#include <string.h>

#include "esp_log.h"
#include "esp_timer.h"

#include "can_decode.h"
#include "can_link.h"
#include "climate_model.h"

#define CAN_MAP_SEEN_MAX 64
#define CAN_MAP_ID_CLIMATE_SET 0x52Fu
#define CAN_MAP_ID_CLIMATE_STATUS 0x51Au
#define CAN_MAP_ID_IHU15 0x57Fu
#define CAN_MAP_ID_RBCM 0x52Au
#define CAN_MAP_TX_REPEAT 3
#define CAN_MAP_TX_PERIOD_US 100000

static const char *TAG = "can_map";

static uint32_t s_seen_ids[CAN_MAP_SEEN_MAX];
static size_t s_seen_count = 0;
static int64_t s_ui_wake_hold_until_us = 0;
static int64_t s_clock_rx_us = 0;
static bool s_clock_rx_valid = false;
static can_map_clock_t s_clock = {0};

#define CAN_MAP_CLOCK_STALE_MS 60000u

static uint32_t s_tx_id = CAN_MAP_ID_CLIMATE_SET;
static uint8_t s_tx_frame[8];
static int s_tx_remaining;
static esp_timer_handle_t s_tx_timer;

typedef struct {
    uint32_t id;
    const uint8_t *data;
    uint8_t dlc;
} can_map_frame_t;

static bool s_clock_stamp_pending = false;

static bool seen_has(uint32_t id)
{
    for (size_t i = 0; i < s_seen_count; i++) {
        if (s_seen_ids[i] == id) {
            return true;
        }
    }
    return false;
}

static void mark_seen(uint32_t id)
{
    if (seen_has(id) || s_seen_count >= CAN_MAP_SEEN_MAX) {
        return;
    }
    s_seen_ids[s_seen_count++] = id;
    ESP_LOGI(TAG, "new CAN id 0x%03lX", (unsigned long)id);
}

static void edit_frame(climate_state_t *state, void *user)
{
    const can_map_frame_t *frame = user;
    if (can_decode_apply(state, frame->id, frame->data, frame->dlc)) {
        s_clock_stamp_pending = true;
        s_clock.hour = state->clock_hour;
        s_clock.minute = state->clock_minute;
        s_clock.second = state->clock_second;
        s_clock.day = state->clock_day;
        s_clock.month = state->clock_month;
        s_clock.year = state->clock_year;
    }
}

static esp_err_t tx_once(uint32_t id, const uint8_t frame[8])
{
    return can_link_send(id, frame, 8);
}

static void tx_timer_cb(void *arg)
{
    (void)arg;
    if (s_tx_remaining <= 0) {
        return;
    }
    if (tx_once(s_tx_id, s_tx_frame) != ESP_OK) {
        ESP_LOGW(TAG, "TX repeat failed, remaining=%d", s_tx_remaining);
    }
    s_tx_remaining--;
    if (s_tx_remaining > 0) {
        esp_timer_start_once(s_tx_timer, CAN_MAP_TX_PERIOD_US);
    }
}

static void ensure_tx_timer(void)
{
    if (s_tx_timer != NULL) {
        return;
    }
    const esp_timer_create_args_t args = {
        .callback = &tx_timer_cb,
        .name = "can_tx",
    };
    esp_err_t err = esp_timer_create(&args, &s_tx_timer);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_timer_create failed: %s", esp_err_to_name(err));
        s_tx_timer = NULL;
    }
}

static bool send_pulse(uint32_t id, const uint8_t frame[8])
{
    ensure_tx_timer();
    if (s_tx_timer != NULL) {
        esp_timer_stop(s_tx_timer);
    }

    s_tx_id = id;
    memcpy(s_tx_frame, frame, 8);
    if (tx_once(id, frame) != ESP_OK) {
        s_tx_remaining = 0;
        return false;
    }
    s_tx_remaining = CAN_MAP_TX_REPEAT - 1;
    if (s_tx_remaining > 0 && s_tx_timer != NULL) {
        esp_timer_start_once(s_tx_timer, CAN_MAP_TX_PERIOD_US);
    }
    return true;
}

void can_map_apply(uint32_t id, bool ext, const uint8_t *data, uint8_t dlc)
{
    if (ext || data == NULL) {
        return;
    }
    mark_seen(id);
    if (!can_decode_known(id) || dlc == 0) {
        return;
    }
    can_map_frame_t frame = {
        .id = id,
        .data = data,
        .dlc = dlc,
    };
    /* Climate TX (0x52F) / status (0x51A): apply always, wake UI only when
     * climate-panel fields actually change (and outside the boot hold).
     * Vehicle telemetry is quiet — ui_task slow poll picks it up. */
    bool climate_id = (id == CAN_MAP_ID_CLIMATE_SET || id == CAN_MAP_ID_CLIMATE_STATUS ||
                       id == CAN_MAP_ID_RBCM || id == 0x5C4u || id == 0x4E0u);
    bool allow_wake = climate_id && esp_timer_get_time() >= s_ui_wake_hold_until_us;
    climate_state_t before = {0};
    if (allow_wake) {
        climate_model_get(&before);
    }
    s_clock_stamp_pending = false;
    climate_model_edit(edit_frame, &frame, false);
    if (s_clock_stamp_pending) {
        s_clock_rx_us = esp_timer_get_time();
        s_clock_rx_valid = true;
    }
    if (allow_wake) {
        climate_state_t after = {0};
        climate_model_get(&after);
        if (climate_model_climate_ui_changed(&before, &after)) {
            climate_model_notify_ui();
        }
    }
}

void can_map_hold_ui_wakes(uint32_t hold_ms)
{
    s_ui_wake_hold_until_us = esp_timer_get_time() + ((int64_t)hold_ms * 1000);
}

bool can_map_clock_fresh(uint32_t max_age_ms)
{
    if (!s_clock_rx_valid || max_age_ms == 0) {
        return false;
    }
    int64_t age_us = esp_timer_get_time() - s_clock_rx_us;
    return age_us >= 0 && age_us <= ((int64_t)max_age_ms * 1000);
}

bool can_map_clock_get(can_map_clock_t *out)
{
    if (out == NULL || !can_map_clock_fresh(CAN_MAP_CLOCK_STALE_MS)) {
        return false;
    }
    *out = s_clock;
    return true;
}

void can_map_clock_note(const can_map_clock_t *clock)
{
    if (clock == NULL) {
        return;
    }
    s_clock = *clock;
    s_clock_rx_us = esp_timer_get_time();
    s_clock_rx_valid = true;
}

bool can_map_send_control(ihu5_delta_field_t field, const climate_state_t *state)
{
    if (state == NULL) {
        return false;
    }

    uint8_t frame[8];
    can_decode_pack_ihu5_delta(frame, field, state);
    return send_pulse(CAN_MAP_ID_CLIMATE_SET, frame);
}

bool can_map_send_ihu15_seat(bool left, uint8_t level)
{
    uint8_t frame[8];
    can_decode_pack_ihu15_seat(frame, left, level);
    return send_pulse(CAN_MAP_ID_IHU15, frame);
}

bool can_map_send_rbcm(rbcm_delta_field_t field, const climate_state_t *state)
{
    if (state == NULL) {
        return false;
    }
    uint8_t frame[8];
    can_decode_pack_rbcm_delta(frame, field, state);
    return send_pulse(CAN_MAP_ID_RBCM, frame);
}

size_t can_map_seen_count(void)
{
    return s_seen_count;
}

const uint32_t *can_map_seen_ids(void)
{
    return s_seen_ids;
}
