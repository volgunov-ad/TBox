#include "can_decode.h"

#include <stddef.h>
#include <stdio.h>

#define CAN_ID_STEER                 0x0C4u
#define CAN_ID_ENGINE_PARAMS         0x0FAu
#define CAN_ID_DISTANCE_TO_MAINT     0x287u
#define CAN_ID_BRAKE_FORCE           0x2E9u
#define CAN_ID_GEARBOX               0x300u
#define CAN_ID_CRUISE                0x305u
#define CAN_ID_WHEEL_SPEED           0x310u
#define CAN_ID_FRONT_WHEEL_ESP       0x313u
#define CAN_ID_REAR_WHEEL_ESP        0x316u
#define CAN_ID_BCM_DOOR              0x391u
#define CAN_ID_TURN_STATUS           0x392u
#define CAN_ID_ICM_ALARM             0x393u
#define CAN_ID_STEER_ECHO            0x394u
#define CAN_ID_SPEED_VOLTAGE_FUEL    0x430u
#define CAN_ID_AMBIENT_LIGHT         0x490u
#define CAN_ID_FUEL_CONSUMPTION      0x4E0u
#define CAN_ID_EPB_ACTUATOR          0x4F0u
#define CAN_ID_ENGINE_TEMP           0x501u
#define CAN_ID_SPEED_ACCURATE        0x502u
#define CAN_ID_WHEELS_TPMS           0x51Bu
#define CAN_ID_CLIMATE_SET           0x52Fu
#define CAN_ID_CLIMATE_STATUS        0x470u
#define CAN_ID_DISTANCE_TO_EMPTY     0x530u
#define CAN_ID_IN_OUT_TEMP           0x535u
#define CAN_ID_AIR_QUALITY           0x53Au
#define CAN_ID_SEAT_MODES            0x5C4u
#define CAN_ID_WINDOWS_BLOCKED       0x5FFu

/* raw / 117.9 → 0.1 km/h, rounded. 1179 raw = 10.0 km/h. */
#define ESP_SPEED_NUM 100
#define ESP_SPEED_DEN 1179

/* Boot matches the head unit: draw climate from 0x470, not from our own 0x52F. */
static bool s_read_setpoint = false;

void can_decode_read_setpoint(bool enabled)
{
    s_read_setpoint = enabled;
}

bool can_decode_reading_setpoint(void)
{
    return s_read_setpoint;
}

bool can_decode_known(uint32_t id)
{
    switch (id) {
    case CAN_ID_STEER:
    case CAN_ID_ENGINE_PARAMS:
    case CAN_ID_DISTANCE_TO_MAINT:
    case CAN_ID_BRAKE_FORCE:
    case CAN_ID_GEARBOX:
    case CAN_ID_CRUISE:
    case CAN_ID_WHEEL_SPEED:
    case CAN_ID_FRONT_WHEEL_ESP:
    case CAN_ID_REAR_WHEEL_ESP:
    case CAN_ID_BCM_DOOR:
    case CAN_ID_TURN_STATUS:
    case CAN_ID_ICM_ALARM:
    case CAN_ID_STEER_ECHO:
    case CAN_ID_SPEED_VOLTAGE_FUEL:
    case CAN_ID_AMBIENT_LIGHT:
    case CAN_ID_FUEL_CONSUMPTION:
    case CAN_ID_EPB_ACTUATOR:
    case CAN_ID_ENGINE_TEMP:
    case CAN_ID_SPEED_ACCURATE:
    case CAN_ID_WHEELS_TPMS:
    case CAN_ID_CLIMATE_SET:
    case CAN_ID_CLIMATE_STATUS:
    case CAN_ID_DISTANCE_TO_EMPTY:
    case CAN_ID_IN_OUT_TEMP:
    case CAN_ID_AIR_QUALITY:
    case CAN_ID_SEAT_MODES:
    case CAN_ID_WINDOWS_BLOCKED:
        return true;
    default:
        return false;
    }
}

static uint16_t u16be(const uint8_t *d)
{
    return (uint16_t)(((uint16_t)d[0] << 8) | d[1]);
}

static int16_t steer_c10(uint16_t raw)
{
    return (int16_t)(((int32_t)raw - 32767) * 10 / 16);
}

static int16_t esp_c10(uint16_t raw)
{
    return (int16_t)(((int32_t)raw * ESP_SPEED_NUM + (ESP_SPEED_DEN / 2)) / ESP_SPEED_DEN);
}

static void copy_txt(char *dst, size_t n, const char *src)
{
    snprintf(dst, n, "%s", src);
}

static bool gear_drive_b0(uint8_t b0)
{
    return b0 == 0x1B || b0 == 0x2B || b0 == 0x3B || b0 == 0x4B || b0 == 0x5B || b0 == 0x6B || b0 == 0x7B;
}

static bool gear_prep_b3(uint8_t b3)
{
    return b3 == 0x10 || b3 == 0x20 || b3 == 0x30 || b3 == 0x40 || b3 == 0x50 || b3 == 0x60 || b3 == 0x70;
}

static uint8_t field_bits(uint8_t byte, uint8_t start, uint8_t len)
{
    return (uint8_t)((byte >> start) & (uint8_t)((1u << len) - 1u));
}

static void set_bits(uint8_t *byte, uint8_t start, uint8_t len, uint8_t val)
{
    uint8_t mask = (uint8_t)(((1u << len) - 1u) << start);
    *byte = (uint8_t)((*byte & (uint8_t)~mask) | ((val << start) & mask));
}

/* IHU_5 / CEM_IPM wire blow mode 0..4 (A10 VHAL / MCU ModeAdjust). */
static uint8_t mode_to_wire(climate_mode_t mode)
{
    if (mode >= CLIMATE_MODE_FACE && mode <= CLIMATE_MODE_DEFROST) {
        return (uint8_t)(mode - 1);
    }
    return 0;
}

static void apply_blow_wire(climate_state_t *st, uint8_t blow)
{
    switch (blow) {
    case 0:
        st->mode = CLIMATE_MODE_FACE;
        st->blow_known = false;
        break;
    case 1:
        st->mode = CLIMATE_MODE_FACE_FEET;
        st->blow_known = false;
        break;
    case 2:
        st->mode = CLIMATE_MODE_FEET;
        st->blow_known = false;
        break;
    case 3:
        st->mode = CLIMATE_MODE_FEET_DEFROST;
        st->blow_known = false;
        break;
    case 4:
        st->mode = CLIMATE_MODE_DEFROST;
        st->blow_known = false;
        break;
    default:
        st->blow_direction = blow;
        st->blow_known = true;
        break;
    }
}

static bool temp_raw2_ok(uint8_t raw2)
{
    return raw2 >= 32 && raw2 <= 60;
}

static int16_t temp_raw2_to_c10(uint8_t raw2)
{
    return (int16_t)(raw2 * 5);
}

static uint8_t temp_c10_to_raw2(int16_t c10)
{
    int raw = (int)((c10 + 2) / 5);
    if (raw < 32) {
        raw = 32;
    }
    if (raw > 60) {
        raw = 60;
    }
    return (uint8_t)raw;
}

/* IHU_5 (0x52F) — MCU IlPutTxIHU_5_* bitfields (V097/V101):
 *   b0[0:2] ModeAdjust 0..4, b0[4:7] BlowSpeedLevel (0..7; 0xF legacy auto)
 *   b1[0:1] Circulation 1 in/2 out, b1[4:5] AC 2 on/1 off, b1[6:7] rear 2 on/1 off
 *   b4[3:4] AutoState 2 on/1 off
 *   b5[1:7] L °C×2, b5[0]+b6[2:7] R °C×2, b6[0:1] Sync 2 on/1 off
 */
static void apply_climate(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 1) {
        return;
    }
    apply_blow_wire(st, field_bits(d[0], 0, 3));
    uint8_t fan = field_bits(d[0], 4, 4);
    if (fan <= 7) {
        st->fan_speed = fan;
        st->fan_known = true;
        st->fan_auto = false;
    } else if (fan == 0x0F) {
        st->fan_known = false;
        st->fan_auto = true;
    } else {
        st->fan_known = false;
        st->fan_auto = false;
    }
    if (dlc < 2) {
        return;
    }
    uint8_t recirc = field_bits(d[1], 0, 2);
    if (recirc == 1 || recirc == 2) {
        st->recirc_on = recirc == 1;
    }
    uint8_t ac = field_bits(d[1], 4, 2);
    if (ac == 1 || ac == 2) {
        st->ac_on = ac == 2;
    }
    uint8_t rear = field_bits(d[1], 6, 2);
    if (rear == 1 || rear == 2) {
        st->rear_defrost = rear == 2;
    }
    if (dlc >= 5) {
        uint8_t auto_st = field_bits(d[4], 3, 2);
        if (auto_st == 1 || auto_st == 2) {
            st->fan_auto = auto_st == 2;
        }
    }
    if (dlc >= 6) {
        uint8_t left = field_bits(d[5], 1, 7);
        if (temp_raw2_ok(left)) {
            st->temp_left_c10 = temp_raw2_to_c10(left);
            st->temp_left_known = true;
        }
    }
    if (dlc < 7) {
        return;
    }
    uint8_t sync = field_bits(d[6], 0, 2);
    if (sync == 1 || sync == 2) {
        st->sync_on = sync == 2;
    }
    uint8_t right = (uint8_t)(field_bits(d[6], 2, 6) | (field_bits(d[5], 0, 1) << 6));
    if (temp_raw2_ok(right)) {
        st->temp_right_c10 = temp_raw2_to_c10(right);
        st->temp_right_known = true;
    }
}

/* CGW_CEM_IPM (0x470) — MCU DWARF _c_CGW_CEM_IPM_msgTypeTag.
 * CEM_IPM_Indication copies these 8 bytes into the UART status at offset 3.
 *   b0[2:7] FRTemp °C×2, b0[1:0] FLTempsts_1, b1[7:4] FLTempsts_0, b1[3:0] fan
 *   left = (FLTempsts_0 << 2) | FLTempsts_1
 *   b2[6:7] RecyMode 1 in/2 out, b2[2:4] FrontBlowMode 0..4, b2[5] ACStatus
 *   b3[6] RearDefrosts
 *   b5[3] FrontAuto, b5[4] Sync, b5[5] AC_Display
 *   b7[0:2]/[3:5] seat heat/vent (also on 0x5C4)
 */
static void apply_climate_status(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    uint8_t right = field_bits(d[0], 2, 6);
    uint8_t left = (uint8_t)((field_bits(d[1], 4, 4) << 2) | field_bits(d[0], 0, 2));
    if (temp_raw2_ok(left)) {
        st->temp_left_c10 = temp_raw2_to_c10(left);
        st->temp_left_known = true;
    }
    if (temp_raw2_ok(right)) {
        st->temp_right_c10 = temp_raw2_to_c10(right);
        st->temp_right_known = true;
    }
    uint8_t fan = field_bits(d[1], 0, 4);
    if (fan <= 7) {
        st->fan_speed = fan;
        st->fan_known = true;
    } else {
        st->fan_known = false;
    }
    if (dlc < 3) {
        return;
    }
    uint8_t recirc = field_bits(d[2], 6, 2);
    if (recirc == 1 || recirc == 2) {
        st->recirc_on = recirc == 1;
    }
    apply_blow_wire(st, field_bits(d[2], 2, 3));
    /* Prefer AC_Display when present; ACStatus (compressor) is b2[5]. */
    if (dlc >= 6) {
        st->ac_on = field_bits(d[5], 5, 1) == 1;
        st->sync_on = field_bits(d[5], 4, 1) == 1;
        st->fan_auto = field_bits(d[5], 3, 1) == 1;
    } else if (field_bits(d[2], 5, 1) == 1) {
        st->ac_on = true;
    }
    if (dlc >= 4) {
        st->rear_defrost = field_bits(d[3], 6, 1) == 1;
    }
    if (dlc >= 8) {
        st->seat_left = field_bits(d[7], 0, 3);
        st->seat_right = field_bits(d[7], 3, 3);
        st->seat_known = true;
    }
}

void can_decode_pack_ihu5(uint8_t frame[8], const climate_state_t *state)
{
    if (frame == NULL || state == NULL) {
        return;
    }

    uint8_t mode = mode_to_wire(state->mode);
    if (state->blow_known && state->blow_direction <= 4) {
        mode = state->blow_direction;
    }
    set_bits(&frame[0], 0, 3, mode);

    uint8_t fan_nibble = field_bits(frame[0], 4, 4);
    if (state->fan_auto) {
        /* MCU AutoState carries auto; keep last manual level in the speed nibble. */
        if (state->fan_known) {
            fan_nibble = (uint8_t)(state->fan_speed & 0x0F);
        }
    } else if (state->fan_known) {
        fan_nibble = (uint8_t)(state->fan_speed & 0x0F);
    }
    set_bits(&frame[0], 4, 4, fan_nibble);

    set_bits(&frame[1], 0, 2, state->recirc_on ? 1u : 2u);
    set_bits(&frame[1], 4, 2, state->ac_on ? 2u : 1u);
    set_bits(&frame[1], 6, 2, state->rear_defrost ? 2u : 1u);

    set_bits(&frame[4], 3, 2, state->fan_auto ? 2u : 1u);

    uint8_t left = 44;
    if (state->temp_left_known) {
        left = temp_c10_to_raw2(state->temp_left_c10);
    }
    /* R_Set_Temperature and SyncSwtich share byte 6 but are independent MCU
     * fields: always write both. The model keeps right==left while sync is on. */
    uint8_t right = left;
    if (state->temp_right_known) {
        right = temp_c10_to_raw2(state->temp_right_c10);
    }

    set_bits(&frame[5], 1, 7, left);
    set_bits(&frame[5], 0, 1, (uint8_t)((right >> 6) & 1u));
    set_bits(&frame[6], 2, 6, (uint8_t)(right & 0x3Fu));
    set_bits(&frame[6], 0, 2, state->sync_on ? 2u : 1u);
}

static void apply_gear(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    st->gear_known = true;
    if (gear_drive_b0(d[0])) {
        copy_txt(st->gear_mode, sizeof(st->gear_mode), "D");
        st->gear_current = (uint8_t)(d[0] >> 4);
    } else if (d[0] == 0xBE) {
        copy_txt(st->gear_mode, sizeof(st->gear_mode), "P");
        st->gear_current = 0;
    } else if (d[0] == 0xAC) {
        copy_txt(st->gear_mode, sizeof(st->gear_mode), "N");
        st->gear_current = 0;
    } else if (d[0] == 0xAD) {
        copy_txt(st->gear_mode, sizeof(st->gear_mode), "R");
        st->gear_current = 0;
    } else {
        copy_txt(st->gear_mode, sizeof(st->gear_mode), "N/A");
        st->gear_current = 0;
    }
    st->gear_change = ((d[1] >> 6) & 0x01) == 1;
    switch (d[1] & 0x0F) {
    case 0:
        copy_txt(st->gear_drive, sizeof(st->gear_drive), "ECO");
        break;
    case 1:
        copy_txt(st->gear_drive, sizeof(st->gear_drive), "NOR");
        break;
    case 2:
        copy_txt(st->gear_drive, sizeof(st->gear_drive), "SPT");
        break;
    default:
        copy_txt(st->gear_drive, sizeof(st->gear_drive), "N/A");
        break;
    }
    st->oil_c = (int16_t)d[2] - 40;
    st->gear_prep = gear_prep_b3(d[3]) ? (uint8_t)(d[3] >> 4) : 0;
    switch (d[5]) {
    case 0x00:
        copy_txt(st->gear_work, sizeof(st->gear_work), "0");
        break;
    case 0xA1:
        copy_txt(st->gear_work, sizeof(st->gear_work), "1");
        break;
    case 0x5E:
        copy_txt(st->gear_work, sizeof(st->gear_work), "2");
        break;
    case 0x42:
        copy_txt(st->gear_work, sizeof(st->gear_work), "3");
        break;
    case 0x30:
        copy_txt(st->gear_work, sizeof(st->gear_work), "4");
        break;
    case 0x26:
        copy_txt(st->gear_work, sizeof(st->gear_work), "5");
        break;
    case 0x1F:
        copy_txt(st->gear_work, sizeof(st->gear_work), "6");
        break;
    case 0x1B:
        copy_txt(st->gear_work, sizeof(st->gear_work), "7");
        break;
    default:
        snprintf(st->gear_work, sizeof(st->gear_work), "%02X", d[5]);
        break;
    }
}

static void apply_tpms(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    /* 0xFF holds the last good sample. The phone app drops it after 2 s; there is no clock here. */
    if (d[3] != 0xFF) {
        st->tire_c = (int16_t)d[3] - 60;
        st->tire_t_known = true;
    }
    for (int i = 0; i < 4; i++) {
        if (d[4 + i] != 0xFF) {
            st->tire_p_c100[i] = (int16_t)((int)d[4 + i] * 100 / 36);
            st->tire_p_known[i] = true;
        }
    }
}

static void apply_wheels(climate_state_t *st, const uint8_t *d, uint8_t dlc, int base, int count)
{
    if (dlc < (uint8_t)((base + count) * 2)) {
        return;
    }
    for (int i = 0; i < count; i++) {
        uint16_t raw = u16be(d + (base + i) * 2);
        st->wheel_c10[base + i] = (int16_t)((int32_t)raw * 10 / 16);
    }
    st->wheel_known = true;
}

static void apply_esp(climate_state_t *st, const uint8_t *d, uint8_t dlc, int index_base, int pedal_index)
{
    if (dlc < 4 || dlc <= pedal_index) {
        return;
    }
    st->esp_c10[index_base] = esp_c10(u16be(d));
    st->esp_c10[index_base + 1] = esp_c10(u16be(d + 2));
    st->esp_known[index_base] = true;
    st->esp_known[index_base + 1] = true;
    st->pedal_pressed = (d[pedal_index] & 0x01) == 0x01;
    st->pedal_known = true;
}

void can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc)
{
    if (st == NULL || data == NULL || dlc == 0) {
        return;
    }
    switch (id) {
    case CAN_ID_CLIMATE_SET:
        if (s_read_setpoint) {
            apply_climate(st, data, dlc);
        }
        break;
    case CAN_ID_CLIMATE_STATUS:
        if (!s_read_setpoint) {
            apply_climate_status(st, data, dlc);
        }
        break;
    case CAN_ID_IN_OUT_TEMP:
        if (dlc >= 7) {
            st->inside_c10 = (int16_t)((int)data[5] * 5 - 400);
            st->outside_c10 = (int16_t)((int)data[6] * 5 - 400);
            st->inside_known = true;
            st->outside_known = true;
        }
        break;
    case CAN_ID_AIR_QUALITY:
        if (dlc >= 4) {
            uint16_t in_aqi = u16be(data);
            uint16_t out_aqi = u16be(data + 2);
            st->aqi_in_known = in_aqi > 0 && in_aqi < 65535;
            if (st->aqi_in_known) {
                st->aqi_in = in_aqi;
            }
            st->aqi_out_known = out_aqi > 0 && out_aqi < 65535;
            if (st->aqi_out_known) {
                st->aqi_out = out_aqi;
            }
        }
        break;
    case CAN_ID_SPEED_VOLTAGE_FUEL:
        if (dlc >= 8) {
            st->speed_c10 = (int16_t)((int32_t)u16be(data) * 10 / 16);
            st->speed_known = true;
            st->volt_c10 = data[2];
            st->volt_known = true;
            st->fuel_pct = data[4];
            st->fuel_known = true;
            st->odo_km = ((uint32_t)(data[5] & 0x0F) << 16) | ((uint32_t)data[6] << 8) | data[7];
            st->odo_known = true;
        }
        break;
    case CAN_ID_SPEED_ACCURATE:
        if (dlc >= 3) {
            if (data[2] == 0) {
                st->speed_acc_c10 = 0;
            } else {
                uint16_t raw = (uint16_t)(((uint16_t)(data[1] & 0x0F) << 8) | data[2]);
                st->speed_acc_c10 = (int16_t)((int32_t)raw * 10 / 16);
            }
            st->speed_acc_known = true;
        }
        break;
    case CAN_ID_ENGINE_PARAMS:
        if (dlc >= 2) {
            st->rpm = (int32_t)u16be(data) / 4;
            st->rpm_known = true;
        }
        break;
    case CAN_ID_ENGINE_TEMP:
        if (dlc >= 3) {
            st->cool_c10 = (int16_t)(((int)data[2] * 15) / 2 - 480);
            st->cool_known = true;
        }
        break;
    case CAN_ID_FUEL_CONSUMPTION:
        if (dlc >= 4) {
            if (data[2] == 0xFF || data[3] == 0xFF) {
                st->cons_known = false;
            } else {
                st->cons_c10 = (int16_t)((int32_t)u16be(data + 2) / 16);
                st->cons_known = true;
            }
        }
        break;
    case CAN_ID_DISTANCE_TO_EMPTY:
        if (dlc >= 4) {
            st->range_km = u16be(data + 2);
            st->range_known = true;
        }
        break;
    case CAN_ID_DISTANCE_TO_MAINT:
        if (dlc >= 6) {
            st->service_km = u16be(data + 4);
            st->service_known = true;
        }
        break;
    case CAN_ID_BRAKE_FORCE:
        if (dlc >= 3) {
            st->brake_force = data[2];
            st->brake_force_known = true;
        }
        break;
    case CAN_ID_GEARBOX:
        apply_gear(st, data, dlc);
        break;
    case CAN_ID_CRUISE:
        st->cruise_kmh = data[0];
        st->cruise_known = true;
        break;
    case CAN_ID_WHEEL_SPEED:
        apply_wheels(st, data, dlc, 0, 4);
        break;
    case CAN_ID_WHEELS_TPMS:
        apply_tpms(st, data, dlc);
        break;
    case CAN_ID_STEER:
        if (dlc >= 3) {
            uint16_t raw = u16be(data);
            if (raw == 65535) {
                st->steer_known = false;
            } else {
                st->steer_c10 = steer_c10(raw);
                st->steer_known = true;
            }
            st->steer_spd = (int8_t)data[2];
            st->steer_spd_known = true;
        }
        break;
    case CAN_ID_STEER_ECHO:
        if (dlc >= 4) {
            uint16_t raw = u16be(data + 2);
            if (raw == 65535) {
                st->steer_echo_known = false;
            } else {
                st->steer_echo_c10 = steer_c10(raw);
                st->steer_echo_known = true;
            }
        }
        break;
    case CAN_ID_FRONT_WHEEL_ESP:
        apply_esp(st, data, dlc, 0, 4);
        break;
    case CAN_ID_REAR_WHEEL_ESP:
        apply_esp(st, data, dlc, 2, 5);
        break;
    case CAN_ID_BCM_DOOR:
        if (dlc >= 3) {
            st->door_open = data[2] == 0xC8;
            st->door_known = true;
        }
        break;
    case CAN_ID_TURN_STATUS:
        if (dlc >= 3) {
            if (data[2] <= 3) {
                st->turn = data[2];
                st->turn_known = true;
            } else {
                st->turn_known = false;
            }
        }
        break;
    case CAN_ID_ICM_ALARM:
        if (dlc >= 1) {
            if ((data[0] & 0x10) != 0) {
                st->epb_applied = true;
                st->epb_known = true;
            } else if ((data[0] & 0x20) != 0) {
                st->epb_applied = false;
                st->epb_known = true;
            }
        }
        break;
    case CAN_ID_EPB_ACTUATOR:
        if (data[0] == 0x28 || data[0] == 0x27) {
            st->epb_act = data[0];
        } else {
            st->epb_act = 0;
        }
        st->epb_act_known = true;
        break;
    case CAN_ID_AMBIENT_LIGHT:
        if (dlc >= 3) {
            if (data[1] <= 2) {
                st->atmo_mode = data[1];
                st->atmo_mode_known = true;
            } else {
                st->atmo_mode_known = false;
            }
            if ((data[2] & 0x0F) <= 4) {
                st->atmo_bri = (uint8_t)(data[2] & 0x0F);
                st->atmo_bri_known = true;
            } else {
                st->atmo_bri_known = false;
            }
            st->atmo_color = (uint8_t)(data[2] >> 4);
            st->atmo_color_known = st->atmo_color <= 7;
        }
        break;
    case CAN_ID_SEAT_MODES:
        if (dlc >= 5) {
            st->seat_left = (uint8_t)(data[4] & 0x07);
            st->seat_right = (uint8_t)((data[4] >> 3) & 0x07);
            st->seat_known = true;
        }
        break;
    case CAN_ID_WINDOWS_BLOCKED:
        if (dlc >= 5) {
            st->win_locked = (data[4] & 0x01) == 0x01;
            st->win_known = true;
        }
        break;
    default:
        break;
    }
}
