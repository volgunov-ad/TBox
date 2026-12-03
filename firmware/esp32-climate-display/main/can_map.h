#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "climate_model.h"

void can_map_apply(uint32_t id, bool ext, const uint8_t *data, uint8_t dlc);

/* Patch the last real 0x52F and send it. Returns false until one frame was seen. */
bool can_map_send_controls(const climate_state_t *state);

size_t can_map_seen_count(void);

const uint32_t *can_map_seen_ids(void);
