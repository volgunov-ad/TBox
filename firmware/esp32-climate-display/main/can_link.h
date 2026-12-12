#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "driver/twai.h"
#include "freertos/FreeRTOS.h"

typedef struct {
    uint32_t frames;
    uint32_t dropped;
    uint32_t errors;
    bool online;
} can_link_stats_t;

esp_err_t can_link_start(void);

/* Until this deadline, get_stats().online stays false so the badge does not
 * flip to «CAN приём» (and force an LVGL style redraw) on the first RX burst. */
void can_link_hold_online(uint32_t hold_ms);

esp_err_t can_link_send(uint32_t id, const uint8_t *data, uint8_t dlc);

bool can_link_pop(twai_message_t *msg, uint32_t timeout_ms);

void can_link_get_stats(can_link_stats_t *out_stats);
