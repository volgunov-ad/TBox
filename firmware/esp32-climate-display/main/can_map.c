#include "can_map.h"

#include <string.h>

#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/portmacro.h"

#include "can_decode.h"
#include "can_link.h"
#include "climate_model.h"

#define CAN_MAP_SEEN_MAX 64
#define CAN_MAP_ID_CLIMATE_SET 0x52Fu
#define CAN_MAP_ID_CLIMATE_STATUS 0x470u
#define CAN_MAP_ID_CLIMATE CAN_MAP_ID_CLIMATE_SET

static const char *TAG = "can_map";

static uint32_t s_seen_ids[CAN_MAP_SEEN_MAX];
static size_t s_seen_count = 0;
static portMUX_TYPE s_raw_mux = portMUX_INITIALIZER_UNLOCKED;
/* MCU IHU_5IlTxDefaultInitValue-shaped seed: fan 4, face, A/C on, recirc/rear off,
 * AutoState off, L/R 22.0 °C (°C×2 in IHU_5 bitfields). Replaced by the first
 * live 0x52F so unrelated window/UVC bits are preserved. */
static uint8_t s_climate_raw[8] = {0x40, 0x62, 0x00, 0x00, 0x08, 0x58, 0xB1, 0x00};
static bool s_climate_raw_valid = true;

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
    /* Climate status/setpoint wake the UI. Vehicle telemetry is applied
     * quietly — the ui task picks it up on its slow poll. Waking LVGL on
     * every 0x301/0x560/… frame (even at 1 Hz) does esp_cache_msync while
     * RGB bounce DMA reads PSRAM and the picture shifts. */
    bool wake_ui = (id == CAN_MAP_ID_CLIMATE_SET || id == CAN_MAP_ID_CLIMATE_STATUS);
    climate_model_edit(edit_frame, &frame, wake_ui);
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

    can_decode_pack_ihu5(frame, state);

    portENTER_CRITICAL(&s_raw_mux);
    memcpy(s_climate_raw, frame, 8);
    portEXIT_CRITICAL(&s_raw_mux);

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
