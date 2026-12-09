#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "can_decode.h"
#include "climate_model.h"

void can_map_apply(uint32_t id, bool ext, const uint8_t *data, uint8_t dlc);

/* Pack one HU-style sparse IHU_5 pulse for `field` and send it three times at
 * 100 ms (same cadence as the stock head unit). Cancels any in-flight pulse. */
bool can_map_send_control(ihu5_delta_field_t field, const climate_state_t *state);

size_t can_map_seen_count(void);

const uint32_t *can_map_seen_ids(void);
