#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "climate_model.h"

/* True when this standard id has a decoder. Unknown ids are only counted. */
bool can_decode_known(uint32_t id);

/* Climate picture source. false (boot default): status frame 0x470 = CGW_CEM_IPM,
 * same as the head-unit MCU. true: outgoing command 0x52F = IHU_5.
 * Commands are always packed/sent as IHU_5 (0x52F) either way. */
void can_decode_read_setpoint(bool enabled);
bool can_decode_reading_setpoint(void);

/* Merge one CAN payload into st.
 * Climate: 0x52F IHU_5 / 0x470 CGW_CEM_IPM (MCU bitfields).
 * Vehicle: MCU CanRx IDs only (ICM_1 0x301, ABS_ESP_1 0x4B2, EMS_1_G 0x42B, …);
 * bitfields from DWARF. No TBox CanFramesProcess map. dlc too short → skip field. */
void can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc);

/* Patch frame[8] in place as IHU_5 (0x52F) from state. Preserves unrelated
 * bits (windows, anion, UVC, FrontOFF, counters) from the input template. */
void can_decode_pack_ihu5(uint8_t frame[8], const climate_state_t *state);
