#include "can_map.h"

#include <string.h>

#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/portmacro.h"

#include "can_decode.h"
#include "can_link.h"
#include "climate_model.h"

#define CAN_MAP_SEEN_MAX 64
#define CAN_MAP_ID_CLIMATE 0x52Fu

static const char *TAG = "can_map";

static uint32_t s_seen_ids[CAN_MAP_SEEN_MAX];
static size_t s_seen_count = 0;
static portMUX_TYPE s_raw_mux = portMUX_INITIALIZER_UNLOCKED;
/* 22.0 °C, fan 4, blow nibble 7, A/C on, recirc and rear heat off.
 * Replaced by the first real 0x52F. Lets a button transmit before that frame. */
static uint8_t s_climate_raw[8] = {0x47, 0x62, 0x00, 0x00, 0x00, 0x58, 0xB0, 0x00};
static bool s_climate_raw_valid = true;
static int s_sync_sent = -1;

typedef struct {
    uint32_t id;
    const uint8_t *data;
    uint8_t dlc;
} can_map_frame_t;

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
    can_decode_apply(state, frame->id, frame->data, frame->dlc);
}

void can_map_apply(uint32_t id, bool ext, const uint8_t *data, uint8_t dlc)
{
    if (ext || data == NULL) {
        return;
    }
    mark_seen(id);
    if (id == CAN_MAP_ID_CLIMATE && dlc >= 8) {
        portENTER_CRITICAL(&s_raw_mux);
        memcpy(s_climate_raw, data, 8);
        s_climate_raw_valid = true;
        portEXIT_CRITICAL(&s_raw_mux);
    }
    if (!can_decode_known(id) || dlc == 0) {
        return;
    }
    can_map_frame_t frame = {
        .id = id,
        .data = data,
        .dlc = dlc,
    };
    climate_model_edit(edit_frame, &frame);
}

bool can_map_send_controls(const climate_state_t *state)
{
    uint8_t frame[8];
    if (state == NULL) {
        return false;
    }
    portENTER_CRITICAL(&s_raw_mux);
    if (!s_climate_raw_valid) {
        portEXIT_CRITICAL(&s_raw_mux);
        ESP_LOGW(TAG, "TX skipped, waiting for a real 0x52F");
        return false;
    }
    memcpy(frame, s_climate_raw, 8);
    portEXIT_CRITICAL(&s_raw_mux);

    uint8_t fan_nibble = (uint8_t)(frame[0] >> 4);
    if (state->fan_auto) {
        fan_nibble = 0x0F;
    } else if (state->fan_known) {
        fan_nibble = (uint8_t)(state->fan_speed & 0x0F);
    }
    uint8_t blow = state->blow_known ? state->blow_direction : (uint8_t)(frame[0] & 0x0F);
    frame[0] = (uint8_t)((fan_nibble << 4) | (blow & 0x0F));

    uint8_t flags = frame[1];
    flags = (uint8_t)((flags & (uint8_t)~0x03) | (state->recirc_on ? 0x01 : 0x02));
    flags = (uint8_t)((flags & (uint8_t)~0x30) | (state->ac_on ? 0x20 : 0x10));
    flags = (uint8_t)((flags & (uint8_t)~0xC0) | (state->rear_defrost ? 0x80 : 0x40));
    frame[1] = flags;

    int left = (int)state->temp_left_c10 * 4 / 10;
    if (left < 1) {
        left = 1;
    }
    if (left > 255) {
        left = 255;
    }
    frame[5] = (uint8_t)left;

    if (state->sync_on) {
        frame[6] = 2;
        s_sync_sent = 1;
    } else if (s_sync_sent == 1) {
        frame[6] = 1;
        s_sync_sent = 0;
    } else {
        int right = (int)state->temp_right_c10 * 8 / 10;
        if (right < 3) {
            right = 3;
        }
        if (right > 255) {
            right = 255;
        }
        frame[6] = (uint8_t)right;
        s_sync_sent = 0;
    }

    return can_link_send(CAN_MAP_ID_CLIMATE, frame, 8) == ESP_OK;
}

size_t can_map_seen_count(void)
{
    return s_seen_count;
}

const uint32_t *can_map_seen_ids(void)
{
    return s_seen_ids;
}
