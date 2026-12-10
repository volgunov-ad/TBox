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

typedef struct {
    uint8_t hour;
    uint8_t minute;
    uint8_t second;
    uint8_t day;
    uint8_t month;
    uint16_t year;
} can_ihu7_clock_t;

/* Parse IHU_7 (0x453) CurrentTime* without touching climate_state. */
bool can_decode_ihu7_clock(const uint8_t *data, uint8_t dlc, can_ihu7_clock_t *out);

/* Merge one CAN payload into st.
 * Climate: 0x52F IHU_5 / 0x470 CGW_CEM_IPM (MCU IlPutTx / DWARF).
 * Vehicle: MCU CanRx IDs only; DWARF bitfields in LE 16-bit containers (S32K144).
 * No TBox CanFramesProcess map. dlc too short → skip field.
 * Returns true when IHU_7 (0x453) wall-clock fields were accepted (stamp RX). */
bool can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc);

/* Patch frame[8] in place as IHU_5 (0x52F) from full state. Preserves unrelated
 * bits (windows, anion, UVC, FrontOFF, counters) from the input template.
 * Kept for decode round-trip tests; live TX uses the HU-style delta packer. */
void can_decode_pack_ihu5(uint8_t frame[8], const climate_state_t *state);

/* One field the head-unit MCU changes per 0x52F pulse (bench logs 2026-12-09). */
typedef enum {
    IHU5_DELTA_MODE = 0,
    IHU5_DELTA_FAN,
    IHU5_DELTA_FAN_AUTO,
    IHU5_DELTA_AC,
    IHU5_DELTA_SYNC,
    IHU5_DELTA_RECIRC,
    IHU5_DELTA_REAR,
    IHU5_DELTA_TEMP_LEFT,
    IHU5_DELTA_TEMP_RIGHT,
} ihu5_delta_field_t;

/* Build a sparse IHU_5 request like the stock HU: zeros everywhere except the
 * field being changed. Idle ModeAdjust=7 / BlowSpeed=0xF when that nibble is
 * not the subject of the pulse. */
void can_decode_pack_ihu5_delta(uint8_t frame[8], ihu5_delta_field_t field,
                                const climate_state_t *state);
