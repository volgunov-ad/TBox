#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "can_decode.h"
#include "climate_model.h"

void can_map_apply(uint32_t id, bool ext, const uint8_t *data, uint8_t dlc);

/* Suppress climate→LVGL wakes for `hold_ms` (model still updates). Used right
 * after TWAI start so the first RX burst cannot force a full redraw while the
 * RGB bounce stream is still fragile (0.2.15 field: ghosting at CAN приём). */
void can_map_hold_ui_wakes(uint32_t hold_ms);

/* True while an IHU_7 (0x453) clock frame was decoded within max_age_ms. */
bool can_map_clock_fresh(uint32_t max_age_ms);

typedef struct {
    uint8_t hour;
    uint8_t minute;
    uint8_t second;
    uint8_t day;
    uint8_t month;
    uint16_t year;
} can_map_clock_t;

/* Copy last accepted IHU_7 wall clock if still fresh (60 s). */
bool can_map_clock_get(can_map_clock_t *out);

/* Push a freshly decoded IHU_7 clock (e.g. from canlog RX path before canproc). */
void can_map_clock_note(const can_map_clock_t *clock);

/* Pack one HU-style sparse IHU_5 pulse for `field` and send it three times at
 * 100 ms (same cadence as the stock head unit). Cancels any in-flight pulse. */
bool can_map_send_control(ihu5_delta_field_t field, const climate_state_t *state);

/* Front seat heat/vent on IHU_15 (0x57F), 3×100 ms. */
bool can_map_send_ihu15_seat(bool left, uint8_t level);

/* Rear seat or windscreen heat on IHU_RBCM (0x52A), 3×100 ms. */
bool can_map_send_rbcm(rbcm_delta_field_t field, const climate_state_t *state);

size_t can_map_seen_count(void);

const uint32_t *can_map_seen_ids(void);
