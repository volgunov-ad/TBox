#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "climate_model.h"

/* True when this standard id has a decoder. Unknown ids are only counted. */
bool can_decode_known(uint32_t id);

/* Merge one CAN payload into st. Same rules as CanFramesProcess.kt.
 * dlc shorter than the field is ignored for that field. */
void can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc);
