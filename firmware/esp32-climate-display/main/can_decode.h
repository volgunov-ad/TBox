#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "climate_model.h"

/* True when this standard id has a decoder. Unknown ids are only counted. */
bool can_decode_known(uint32_t id);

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
 * Climate: sticky IHU_5 TX (0x52F) and vehicle status 0x51A (empirical HVAC map;
 * MCU DWARF labels 0x51A as CGW_FRM_3). Idle/absent fields leave the model.
 * Vehicle: TBox CanFramesProcess IDs/formulas. dlc too short → skip field.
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
    IHU5_DELTA_FRONT_OFF,
    IHU5_DELTA_TEMP_KNOB,
} ihu5_delta_field_t;

/* Build a sparse IHU_5 request like the stock HU: zeros everywhere except the
 * field being changed. Idle ModeAdjust=7 / BlowSpeed=0xF when that nibble is
 * not the subject of the pulse. */
void can_decode_pack_ihu5_delta(uint8_t frame[8], ihu5_delta_field_t field,
                                const climate_state_t *state);

/* IHU_15 (0x57F) front seat heat/vent. left=true → FL, false → FR. level 1..7.
 * Background MirrorCtrl idle E0/38 as in HU fingerprints. */
void can_decode_pack_ihu15_seat(uint8_t frame[8], bool left, uint8_t level);

typedef enum {
    RBCM_DELTA_SEAT_REAR_L = 0,
    RBCM_DELTA_SEAT_REAR_R,
    RBCM_DELTA_WS_HEAT,
} rbcm_delta_field_t;

/* Sparse IHU_RBCM (0x52A): rear seats 1..4 or windscreen heat 1=off/2=on. */
void can_decode_pack_rbcm_delta(uint8_t frame[8], rbcm_delta_field_t field,
                                const climate_state_t *state);

/* TempknobRollingCounterReq wire from setpoint °C×10 (16.0→1 … 30.0→29). */
uint8_t can_decode_temp_to_knob(int16_t temp_c10);
