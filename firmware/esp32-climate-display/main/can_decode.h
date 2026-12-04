#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "climate_model.h"

/* True when this standard id has a decoder. Unknown ids are only counted. */
bool can_decode_known(uint32_t id);

/* Climate picture source. false (boot default): status frame 0x470, same as the
 * head-unit MCU. true: the outgoing command 0x52F, the previous panel behavior.
 * Commands are always sent as 0x52F either way. */
void can_decode_read_setpoint(bool enabled);
bool can_decode_reading_setpoint(void);

/* Merge one CAN payload into st. 0x52F matches CanFramesProcess.kt.
 * 0x470 matches the HU status copy of CGW_CEM_IPM (VHAL R_0200_CEM_IPM_*).
 * dlc shorter than the field is ignored for that field. */
void can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc);
