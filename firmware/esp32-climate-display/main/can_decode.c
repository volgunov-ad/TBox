#include "can_decode.h"

#include <stddef.h>
#include <stdio.h>
#include <string.h>

/* Climate (unchanged): IHU_5 TX / CEM_IPM RX — same as HU MCU. */
#define CAN_ID_CLIMATE_SET        0x52Fu
#define CAN_ID_CLIMATE_STATUS     0x470u

/* Vehicle RX — TBox CanFramesProcess IDs/formulas (CRT/TBox stream). */
#define CAN_ID_STEER              0x0C4u
#define CAN_ID_ENGINE_PARAMS      0x0FAu
#define CAN_ID_PARAM_3            0x200u
#define CAN_ID_PARAM_4            0x278u
#define CAN_ID_SERVICE            0x287u
#define CAN_ID_BRAKE_FORCE        0x2E9u
#define CAN_ID_GEARBOX            0x300u
#define CAN_ID_CRUISE             0x305u
#define CAN_ID_WHEEL_SPEED        0x310u
#define CAN_ID_FRONT_ESP          0x313u
#define CAN_ID_REAR_ESP           0x316u
#define CAN_ID_BCM_DOOR           0x391u
#define CAN_ID_TURN               0x392u
#define CAN_ID_ICM_ALARM          0x393u
#define CAN_ID_STEER_ECHO         0x394u
#define CAN_ID_SPEED_VOLT_FUEL    0x430u
#define CAN_ID_IHU_7              0x453u  /* IHU_7 — HU wall clock (TX) */
#define CAN_ID_AMBIENT            0x490u
#define CAN_ID_FUEL_CONS          0x4E0u
#define CAN_ID_EPB_ACT            0x4F0u
#define CAN_ID_ENGINE_TEMP        0x501u
#define CAN_ID_SPEED_ACCURATE     0x502u
#define CAN_ID_TPMS               0x51Bu
#define CAN_ID_RANGE              0x530u
#define CAN_ID_IN_OUT_TEMP        0x535u
#define CAN_ID_AIR_QUALITY        0x53Au
#define CAN_ID_SEATS              0x5C4u
#define CAN_ID_WINDOWS            0x5FFu

/* ESP wheel km/h ≈ raw / 117.9 → c10 = raw * 100 / 1179. */
#define ESP_WHEEL_SCALE_X10       1179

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
    case CAN_ID_CLIMATE_SET:
    case CAN_ID_CLIMATE_STATUS:
    case CAN_ID_STEER:
    case CAN_ID_ENGINE_PARAMS:
    case CAN_ID_PARAM_3:
    case CAN_ID_PARAM_4:
    case CAN_ID_SERVICE:
    case CAN_ID_BRAKE_FORCE:
    case CAN_ID_GEARBOX:
    case CAN_ID_CRUISE:
    case CAN_ID_WHEEL_SPEED:
    case CAN_ID_FRONT_ESP:
    case CAN_ID_REAR_ESP:
    case CAN_ID_BCM_DOOR:
    case CAN_ID_TURN:
    case CAN_ID_ICM_ALARM:
    case CAN_ID_STEER_ECHO:
    case CAN_ID_SPEED_VOLT_FUEL:
    case CAN_ID_IHU_7:
    case CAN_ID_AMBIENT:
    case CAN_ID_FUEL_CONS:
    case CAN_ID_EPB_ACT:
    case CAN_ID_ENGINE_TEMP:
    case CAN_ID_SPEED_ACCURATE:
    case CAN_ID_TPMS:
    case CAN_ID_RANGE:
    case CAN_ID_IN_OUT_TEMP:
    case CAN_ID_AIR_QUALITY:
    case CAN_ID_SEATS:
    case CAN_ID_WINDOWS:
        return true;
    default:
        return false;
    }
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

static uint16_t u16be(const uint8_t *d, unsigned o)
{
    return (uint16_t)(((uint16_t)d[o] << 8) | d[o + 1]);
}

static uint32_t u20_nibble_be(const uint8_t *d, unsigned o)
{
    return ((uint32_t)(d[o] & 0x0Fu) << 16) | ((uint32_t)d[o + 1] << 8) | d[o + 2];
}

static uint16_t u12_nibble_be(const uint8_t *d, unsigned o)
{
    return (uint16_t)(((uint16_t)(d[o] & 0x0Fu) << 8) | d[o + 1]);
}

/* km/h×10 from raw/16. */
static int16_t speed_c10_from_u16_div16(uint16_t raw)
{
    return (int16_t)((raw * 5u) / 8u);
}

/* %×10 from raw/2.55. */
static int16_t pct_c10_from_u8_div255(uint8_t raw)
{
    return (int16_t)(((uint32_t)raw * 1000u) / 255u);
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
 *   b7[0:2]/[3:5] seat heat/vent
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

/* Stock HU TX: ModeAdjust=7 and BlowSpeed=0xF mean "leave this nibble alone". */
#define IHU5_MODE_IDLE   7u
#define IHU5_BLOW_IDLE   0x0Fu

static void ihu5_delta_idle_b0(uint8_t frame[8])
{
    set_bits(&frame[0], 0, 3, IHU5_MODE_IDLE);
    set_bits(&frame[0], 4, 4, IHU5_BLOW_IDLE);
}

void can_decode_pack_ihu5_delta(uint8_t frame[8], ihu5_delta_field_t field,
                                const climate_state_t *state)
{
    if (frame == NULL || state == NULL) {
        return;
    }
    memset(frame, 0, 8);

    switch (field) {
    case IHU5_DELTA_MODE: {
        uint8_t mode = mode_to_wire(state->mode);
        if (state->blow_known && state->blow_direction <= 4) {
            mode = state->blow_direction;
        }
        set_bits(&frame[0], 0, 3, mode);
        set_bits(&frame[0], 4, 4, IHU5_BLOW_IDLE);
        break;
    }
    case IHU5_DELTA_FAN:
        set_bits(&frame[0], 0, 3, IHU5_MODE_IDLE);
        set_bits(&frame[0], 4, 4, (uint8_t)(state->fan_speed & 0x0F));
        break;
    case IHU5_DELTA_FAN_AUTO:
        ihu5_delta_idle_b0(frame);
        set_bits(&frame[4], 3, 2, state->fan_auto ? 2u : 1u);
        break;
    case IHU5_DELTA_AC:
        ihu5_delta_idle_b0(frame);
        set_bits(&frame[1], 4, 2, state->ac_on ? 2u : 1u);
        break;
    case IHU5_DELTA_SYNC:
        ihu5_delta_idle_b0(frame);
        set_bits(&frame[6], 0, 2, state->sync_on ? 2u : 1u);
        break;
    case IHU5_DELTA_RECIRC:
        ihu5_delta_idle_b0(frame);
        set_bits(&frame[1], 0, 2, state->recirc_on ? 1u : 2u);
        break;
    case IHU5_DELTA_REAR:
        ihu5_delta_idle_b0(frame);
        set_bits(&frame[1], 6, 2, state->rear_defrost ? 2u : 1u);
        break;
    case IHU5_DELTA_TEMP_LEFT: {
        ihu5_delta_idle_b0(frame);
        uint8_t left = 44;
        if (state->temp_left_known) {
            left = temp_c10_to_raw2(state->temp_left_c10);
        }
        set_bits(&frame[5], 1, 7, left);
        break;
    }
    case IHU5_DELTA_TEMP_RIGHT: {
        ihu5_delta_idle_b0(frame);
        uint8_t right = 44;
        if (state->temp_right_known) {
            right = temp_c10_to_raw2(state->temp_right_c10);
        } else if (state->temp_left_known) {
            right = temp_c10_to_raw2(state->temp_left_c10);
        }
        set_bits(&frame[5], 0, 1, (uint8_t)((right >> 6) & 1u));
        set_bits(&frame[6], 2, 6, (uint8_t)(right & 0x3Fu));
        break;
    }
    default:
        break;
    }
}

static bool gear_drive_mode_byte(uint8_t b0)
{
    switch (b0) {
    case 0x1B:
    case 0x2B:
    case 0x3B:
    case 0x4B:
    case 0x5B:
    case 0x6B:
    case 0x7B:
        return true;
    default:
        return false;
    }
}

static bool gear_prep_mode_byte(uint8_t b3)
{
    switch (b3) {
    case 0x10:
    case 0x20:
    case 0x30:
    case 0x40:
    case 0x50:
    case 0x60:
    case 0x70:
        return true;
    default:
        return false;
    }
}

/* 0xC4 — steer angle ° and steer speed °/s. */
static void apply_steer(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    uint16_t raw = u16be(d, 0);
    if (raw == 0xFFFFu) {
        st->steer_known = false;
    } else {
        /* °×10 = (raw − 32767) * 10 / 16 */
        st->steer_c10 = (int16_t)((((int32_t)raw - 32767) * 10) / 16);
        st->steer_known = true;
    }
    st->steer_spd = (int8_t)d[2];
    st->steer_spd_known = true;
}

/* 0xFA — RPM / accelerator % / torque Nm. */
static void apply_engine_params(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    st->rpm = (int32_t)(u16be(d, 0) / 4u);
    st->rpm_known = true;
    st->gas_pct_c10 = pct_c10_from_u8_div255(d[3]);
    st->gas_known = true;
    st->torque_nm = (int16_t)(((int32_t)u16be(d, 4) - 2000) / 2);
    st->torque_known = true;
}

/* 0x200 — wheel-based speed hypothesis. */
static void apply_param3(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    /* km/h×10 = raw/100 * 10 = raw/10 */
    st->param3_c10 = (int16_t)(u16be(d, 4) / 10u);
    st->param3_known = true;
}

/* 0x278 — throttle % (coolant from this ID is not published by TBM). */
static void apply_param4(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    st->throttle_pct_c10 = pct_c10_from_u8_div255(d[5]);
    st->throttle_known = true;
}

/* 0x287 — distance to next service, km. */
static void apply_service(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    st->service_km = u16be(d, 4);
    st->service_known = true;
}

/* 0x2E9 — brake force raw. */
static void apply_brake_force(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    st->brake_force = d[2];
    st->brake_force_known = true;
}

/* 0x300 — gearbox mode / gears / oil / drive / work. */
static void apply_gearbox(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    uint8_t b0 = d[0];
    uint8_t b1 = d[1];
    uint8_t b3 = d[3];
    uint8_t b5 = d[5];

    if (gear_drive_mode_byte(b0)) {
        snprintf(st->gear_mode, sizeof(st->gear_mode), "D");
        st->gear_current = (uint8_t)((b0 >> 4) & 0x0Fu);
    } else if (b0 == 0xBE) {
        snprintf(st->gear_mode, sizeof(st->gear_mode), "P");
        st->gear_current = 0;
    } else if (b0 == 0xAC) {
        snprintf(st->gear_mode, sizeof(st->gear_mode), "N");
        st->gear_current = 0;
    } else if (b0 == 0xAD) {
        snprintf(st->gear_mode, sizeof(st->gear_mode), "R");
        st->gear_current = 0;
    } else {
        snprintf(st->gear_mode, sizeof(st->gear_mode), "N/A");
        st->gear_current = 0;
    }

    st->gear_change = field_bits(b1, 6, 1) != 0;
    switch (b1 & 0x0Fu) {
    case 0:
        snprintf(st->gear_drive, sizeof(st->gear_drive), "ECO");
        break;
    case 1:
        snprintf(st->gear_drive, sizeof(st->gear_drive), "NOR");
        break;
    case 2:
        snprintf(st->gear_drive, sizeof(st->gear_drive), "SPT");
        break;
    default:
        snprintf(st->gear_drive, sizeof(st->gear_drive), "N/A");
        break;
    }

    st->oil_c = (int16_t)((int)d[2] - 40);
    st->gear_prep = gear_prep_mode_byte(b3) ? (uint8_t)((b3 >> 4) & 0x0Fu) : 0;

    if (b5 == 0x00) {
        snprintf(st->gear_work, sizeof(st->gear_work), "0");
    } else if (b5 == 0xA1) {
        snprintf(st->gear_work, sizeof(st->gear_work), "1");
    } else if (b5 == 0x5E) {
        snprintf(st->gear_work, sizeof(st->gear_work), "2");
    } else if (b5 == 0x42) {
        snprintf(st->gear_work, sizeof(st->gear_work), "3");
    } else if (b5 == 0x30) {
        snprintf(st->gear_work, sizeof(st->gear_work), "4");
    } else if (b5 == 0x26) {
        snprintf(st->gear_work, sizeof(st->gear_work), "5");
    } else if (b5 == 0x1F) {
        snprintf(st->gear_work, sizeof(st->gear_work), "6");
    } else if (b5 == 0x1B) {
        snprintf(st->gear_work, sizeof(st->gear_work), "7");
    } else {
        snprintf(st->gear_work, sizeof(st->gear_work), "%02X", b5);
    }
    st->gear_known = true;
}

/* 0x305 — cruise setpoint km/h. */
static void apply_cruise(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 1) {
        return;
    }
    st->cruise_kmh = d[0];
    st->cruise_known = true;
}

/* 0x310 — four wheel speeds km/h. */
static void apply_wheel_speed(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    for (int i = 0; i < 4; i++) {
        st->wheel_c10[i] = speed_c10_from_u16_div16(u16be(d, (unsigned)(i * 2)));
    }
    st->wheel_known = true;
}

static int16_t esp_c10_from_u16(uint16_t raw)
{
    return (int16_t)(((uint32_t)raw * 100u) / (uint32_t)ESP_WHEEL_SCALE_X10);
}

/* 0x313 — front ESP wheel speeds + brake pedal. */
static void apply_front_esp(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 5) {
        return;
    }
    st->esp_c10[0] = esp_c10_from_u16(u16be(d, 0));
    st->esp_c10[1] = esp_c10_from_u16(u16be(d, 2));
    st->esp_known[0] = true;
    st->esp_known[1] = true;
    st->pedal_pressed = (d[4] & 0x01u) != 0;
    st->pedal_known = true;
}

/* 0x316 — rear ESP wheel speeds + brake pedal. */
static void apply_rear_esp(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    st->esp_c10[2] = esp_c10_from_u16(u16be(d, 0));
    st->esp_c10[3] = esp_c10_from_u16(u16be(d, 2));
    st->esp_known[2] = true;
    st->esp_known[3] = true;
    st->pedal_pressed = (d[5] & 0x01u) != 0;
    st->pedal_known = true;
}

/* 0x391 — door open when b2 == 0xC8. */
static void apply_bcm_door(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    st->door_open = d[2] == 0xC8;
    st->door_known = true;
}

/* 0x392 — turn / hazard. */
static void apply_turn(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    if (d[2] <= 3) {
        st->turn = d[2];
        st->turn_known = true;
    }
}

/* 0x393 — EPB applied level (cluster tell-tale bitmap). */
static void apply_icm_alarm(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 1) {
        return;
    }
    uint8_t mask = d[0];
    if ((mask & 0x10u) != 0) {
        st->epb_applied = true;
        st->epb_known = true;
    } else if ((mask & 0x20u) != 0) {
        st->epb_applied = false;
        st->epb_known = true;
    }
}

/* 0x394 — steer angle echo. */
static void apply_steer_echo(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint16_t raw = u16be(d, 2);
    if (raw == 0xFFFFu) {
        st->steer_echo_known = false;
    } else {
        st->steer_echo_c10 = (int16_t)((((int32_t)raw - 32767) * 10) / 16);
        st->steer_echo_known = true;
    }
}

/* 0x430 — speed / voltage / fuel / odometer. */
static void apply_speed_volt_fuel(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    st->speed_c10 = speed_c10_from_u16_div16(u16be(d, 0));
    st->speed_known = true;
    st->volt_c10 = d[2]; /* already ×0.1 V */
    st->volt_known = true;
    st->fuel_pct = d[4];
    st->fuel_known = true;
    st->odo_km = u20_nibble_be(d, 5);
    st->odo_known = true;
}

/* 0x490 — ambient light mode / brightness / colour. */
static void apply_ambient(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    uint8_t mode = d[1];
    uint8_t packed = d[2];
    uint8_t bri = (uint8_t)(packed & 0x0Fu);
    uint8_t color = (uint8_t)(packed >> 4);
    if (mode <= 2) {
        st->atmo_mode = mode;
        st->atmo_mode_known = true;
    }
    if (bri <= 4) {
        st->atmo_bri = bri;
        st->atmo_bri_known = true;
    }
    if (color <= 7) {
        st->atmo_color = color;
        st->atmo_color_known = true;
    }
}

/* 0x4E0 — instant fuel consumption L/100km. */
static void apply_fuel_cons(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    if (d[2] == 0xFF && d[3] == 0xFF) {
        st->cons_known = false;
        return;
    }
    /* L/100km×10 = raw/160 * 10 = raw/16 */
    st->cons_c10 = (int16_t)(u16be(d, 2) / 16u);
    st->cons_known = true;
}

/* 0x4F0 — EPB actuator process pulse. */
static void apply_epb_act(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 1) {
        return;
    }
    uint8_t process = d[0];
    st->epb_act = (process == 0x28 || process == 0x27) ? process : 0;
    st->epb_act_known = true;
}

/* 0x501 — coolant °C. */
static void apply_engine_temp(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    /* °C×10 = raw*7.5 − 480 = (raw*15)/2 − 480 */
    st->cool_c10 = (int16_t)((((int32_t)d[2] * 15) / 2) - 480);
    st->cool_known = true;
}

/* 0x502 — accurate speed. */
static void apply_speed_accurate(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 3) {
        return;
    }
    if (d[2] == 0) {
        st->speed_acc_c10 = 0;
    } else {
        st->speed_acc_c10 = speed_c10_from_u16_div16(u12_nibble_be(d, 1));
    }
    st->speed_acc_known = true;
}

/* 0x51B — TPMS temperatures + pressures. */
static void apply_tpms(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    if (d[3] != 0xFF) {
        st->tire_c = (int16_t)((int)d[3] - 60);
        st->tire_t_known = true;
    }
    for (int i = 0; i < 4; i++) {
        uint8_t raw = d[4 + i];
        if (raw == 0xFF) {
            st->tire_p_known[i] = false;
        } else {
            /* bar×100 = raw*100/36 */
            st->tire_p_c100[i] = (int16_t)(((uint32_t)raw * 100u) / 36u);
            st->tire_p_known[i] = true;
        }
    }
}

/* 0x530 — range km. */
static void apply_range(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    st->range_km = u16be(d, 2);
    st->range_known = true;
}

/* 0x535 — cabin / outside temperature. */
static void apply_in_out_temp(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 7) {
        return;
    }
    /* °C×10 = raw*5 − 400 */
    st->inside_c10 = (int16_t)((int)d[5] * 5 - 400);
    st->inside_known = true;
    st->outside_c10 = (int16_t)((int)d[6] * 5 - 400);
    st->outside_known = true;
}

/* 0x53A — air quality inside / outside. */
static void apply_air_quality(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint16_t in_v = u16be(d, 0);
    uint16_t out_v = u16be(d, 2);
    if (in_v > 0 && in_v < 0xFFFFu) {
        st->aqi_in = in_v;
        st->aqi_in_known = true;
    } else {
        st->aqi_in_known = false;
    }
    if (out_v > 0 && out_v < 0xFFFFu) {
        st->aqi_out = out_v;
        st->aqi_out_known = true;
    } else {
        st->aqi_out_known = false;
    }
}

/* 0x5C4 — front seat heat/vent modes. */
static void apply_seats(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 5) {
        return;
    }
    st->seat_left = field_bits(d[4], 0, 3);
    st->seat_right = field_bits(d[4], 3, 3);
    st->seat_known = true;
}

/* 0x5FF — window lock. */
static void apply_windows(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 5) {
        return;
    }
    st->win_locked = field_bits(d[4], 0, 1) != 0;
    st->win_known = true;
}

/* IHU_7 @ 0x453 — CurrentTime* from the head unit.
 * Split _1/_0: _1 is the high part (field logs 2026-12: month 12, year 2026). */
bool can_decode_ihu7_clock(const uint8_t *data, uint8_t dlc, can_ihu7_clock_t *out)
{
    if (data == NULL || out == NULL || dlc < 8) {
        return false;
    }
    uint8_t hour = data[0];
    uint8_t minute = data[1];
    uint8_t sec1 = field_bits(data[2], 0, 2);
    uint8_t sec0 = field_bits(data[3], 4, 4);
    uint8_t second = (uint8_t)((sec1 << 4) | sec0);
    uint8_t month1 = field_bits(data[5], 0, 1);
    uint8_t day = field_bits(data[5], 1, 5);
    uint8_t year1 = field_bits(data[6], 0, 5);
    uint8_t month0 = field_bits(data[6], 5, 3);
    uint8_t year0 = field_bits(data[7], 6, 2);
    uint8_t month = (uint8_t)((month1 << 3) | month0);
    uint16_t year = (uint16_t)(2000u + (uint16_t)((year1 << 2) | year0));

    if (hour > 23 || minute > 59 || second > 59 || month < 1 || month > 12 ||
        day < 1 || day > 31 || year < 2000 || year > 2099) {
        return false;
    }
    out->hour = hour;
    out->minute = minute;
    out->second = second;
    out->day = day;
    out->month = month;
    out->year = year;
    return true;
}

static bool apply_ihu_7(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    can_ihu7_clock_t clock;
    if (!can_decode_ihu7_clock(d, dlc, &clock)) {
        return false;
    }
    st->clock_hour = clock.hour;
    st->clock_minute = clock.minute;
    st->clock_second = clock.second;
    st->clock_day = clock.day;
    st->clock_month = clock.month;
    st->clock_year = clock.year;
    st->clock_known = true;
    return true;
}

bool can_decode_apply(climate_state_t *st, uint32_t id, const uint8_t *data, uint8_t dlc)
{
    if (st == NULL || data == NULL || dlc == 0) {
        return false;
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
    case CAN_ID_STEER:
        apply_steer(st, data, dlc);
        break;
    case CAN_ID_ENGINE_PARAMS:
        apply_engine_params(st, data, dlc);
        break;
    case CAN_ID_PARAM_3:
        apply_param3(st, data, dlc);
        break;
    case CAN_ID_PARAM_4:
        apply_param4(st, data, dlc);
        break;
    case CAN_ID_SERVICE:
        apply_service(st, data, dlc);
        break;
    case CAN_ID_BRAKE_FORCE:
        apply_brake_force(st, data, dlc);
        break;
    case CAN_ID_GEARBOX:
        apply_gearbox(st, data, dlc);
        break;
    case CAN_ID_CRUISE:
        apply_cruise(st, data, dlc);
        break;
    case CAN_ID_WHEEL_SPEED:
        apply_wheel_speed(st, data, dlc);
        break;
    case CAN_ID_FRONT_ESP:
        apply_front_esp(st, data, dlc);
        break;
    case CAN_ID_REAR_ESP:
        apply_rear_esp(st, data, dlc);
        break;
    case CAN_ID_BCM_DOOR:
        apply_bcm_door(st, data, dlc);
        break;
    case CAN_ID_TURN:
        apply_turn(st, data, dlc);
        break;
    case CAN_ID_ICM_ALARM:
        apply_icm_alarm(st, data, dlc);
        break;
    case CAN_ID_STEER_ECHO:
        apply_steer_echo(st, data, dlc);
        break;
    case CAN_ID_SPEED_VOLT_FUEL:
        apply_speed_volt_fuel(st, data, dlc);
        break;
    case CAN_ID_AMBIENT:
        apply_ambient(st, data, dlc);
        break;
    case CAN_ID_FUEL_CONS:
        apply_fuel_cons(st, data, dlc);
        break;
    case CAN_ID_EPB_ACT:
        apply_epb_act(st, data, dlc);
        break;
    case CAN_ID_ENGINE_TEMP:
        apply_engine_temp(st, data, dlc);
        break;
    case CAN_ID_SPEED_ACCURATE:
        apply_speed_accurate(st, data, dlc);
        break;
    case CAN_ID_TPMS:
        apply_tpms(st, data, dlc);
        break;
    case CAN_ID_RANGE:
        apply_range(st, data, dlc);
        break;
    case CAN_ID_IN_OUT_TEMP:
        apply_in_out_temp(st, data, dlc);
        break;
    case CAN_ID_AIR_QUALITY:
        apply_air_quality(st, data, dlc);
        break;
    case CAN_ID_SEATS:
        apply_seats(st, data, dlc);
        break;
    case CAN_ID_WINDOWS:
        apply_windows(st, data, dlc);
        break;
    case CAN_ID_IHU_7:
        return apply_ihu_7(st, data, dlc);
    default:
        break;
    }
    return false;
}
