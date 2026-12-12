#include "can_decode.h"

#include <stddef.h>
#include <stdio.h>
#include <string.h>

/* Climate (unchanged): IHU_5 TX / CEM_IPM RX — same as HU MCU. */
#define CAN_ID_CLIMATE_SET        0x52Fu
#define CAN_ID_CLIMATE_STATUS     0x470u

/* Vehicle RX — CanRxDataPtr ↔ CanRxId0>>2 in MCU V097 ELF. Bitfields from
 * DWARF _c_CGW_*_msgTypeTag. No TBox CanFramesProcess IDs or invented scales. */
#define CAN_ID_ICM_1              0x301u  /* CGW_ICM_1 */
#define CAN_ID_EMS_1_G            0x42Bu  /* CGW_EMS_1_G */
#define CAN_ID_GSM_1              0x436u  /* GSM_1 */
#define CAN_ID_ALM_1              0x41Au  /* CGW_CEM_ALM_1 */
#define CAN_ID_ICM_7              0x457u  /* CGW_ICM_7 */
#define CAN_ID_BCM_5              0x475u  /* CGW_CEM_BCM_5 TPMS */
#define CAN_ID_IPM_3              0x49Fu  /* CGW_CEM_IPM_3 */
#define CAN_ID_ICM_4              0x497u  /* CGW_ICM_4 */
#define CAN_ID_ABS_ESP_1          0x4B2u  /* CGW_ABS_ESP_1 */
#define CAN_ID_PM25_1             0x4D9u  /* CGW_PM25_1 */
#define CAN_ID_TCU_G              0x4E5u  /* CGW_TCU_G */
#define CAN_ID_SAS_1_G            0x560u  /* CGW_SAS_1_G */
#define CAN_ID_BCM_1              0x5C4u  /* CGW_CEM_BCM_1 */
#define CAN_ID_BCM_2              0x5D4u  /* CGW_CEM_BCM_2 */
#define CAN_ID_IHU_7              0x453u  /* IHU_7 — HU wall clock (TX) */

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
    case CAN_ID_ICM_1:
    case CAN_ID_EMS_1_G:
    case CAN_ID_GSM_1:
    case CAN_ID_ALM_1:
    case CAN_ID_ICM_7:
    case CAN_ID_BCM_5:
    case CAN_ID_IPM_3:
    case CAN_ID_ICM_4:
    case CAN_ID_ABS_ESP_1:
    case CAN_ID_PM25_1:
    case CAN_ID_TCU_G:
    case CAN_ID_SAS_1_G:
    case CAN_ID_BCM_1:
    case CAN_ID_BCM_2:
    case CAN_ID_IHU_7:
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

/* DWARF2 bitfield in a 16-bit little-endian container at data_member_location
 * `loc` (ARM EABI / S32K144 MCU): word = d[loc] | (d[loc+1]<<8).
 * DW_AT_bit_offset is counted from the MSB of that 16-bit unit. Verified
 * against IlPutTxIHU_5_* (bfi on wire bytes) and CEM_IPM_3_Indication. */
static uint32_t dwarf16(const uint8_t *d, uint8_t loc, uint8_t bit_offset, uint8_t bit_size)
{
    uint16_t word = (uint16_t)(d[loc] | ((uint16_t)d[loc + 1] << 8));
    uint8_t shift = (uint8_t)(16u - bit_size - bit_offset);
    return (uint32_t)((word >> shift) & (uint16_t)((1u << bit_size) - 1u));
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

/* CGW_ICM_1 @ 0x301 — DisplayVehicleSpeed / FuelLevel / TotalOdometer_Km. */
static void apply_icm_1(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    uint32_t spd0 = dwarf16(d, 0, 0, 8);   /* _0 = high 8 (closer to MSB) */
    uint32_t spd1 = dwarf16(d, 0, 11, 5);  /* _1 = low 5 */
    uint32_t spd = (spd0 << 5) | spd1;
    st->speed_c10 = (int16_t)(spd * 10u); /* DisplayVehicleSpeed, factor 1 → km/h */
    st->speed_known = true;

    st->fuel_pct = (uint8_t)dwarf16(d, 4, 8, 8);
    st->fuel_known = true;

    uint32_t odo0 = dwarf16(d, 6, 0, 8);
    uint32_t odo1 = dwarf16(d, 6, 8, 8);
    uint32_t odo2 = dwarf16(d, 4, 4, 4);
    /* _0 = low byte on wire (LE low half of loc6), _2 = high nibble. */
    st->odo_km = odo0 | (odo1 << 8) | (odo2 << 16);
    st->odo_known = true;
}

/* CGW_ABS_ESP_1 @ 0x4B2 — ESP_1_VehicleSpeedVSOSig (raw 13-bit). */
static void apply_abs_esp_1(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 6) {
        return;
    }
    uint32_t v1 = dwarf16(d, 2, 3, 5);
    uint32_t v0 = dwarf16(d, 4, 8, 8);
    uint32_t vso = (v0 << 5) | v1;
    /* Raw VSO — no MCU scale in IL. Stored as integer in speed_acc_c10. */
    st->speed_acc_c10 = (int16_t)vso;
    st->speed_acc_known = true;
}

/* CGW_EMS_1_G @ 0x42B — engine speed / coolant / cruise sts / target gear. */
static void apply_ems_1_g(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    uint32_t rpm1 = dwarf16(d, 4, 8, 8);
    uint32_t rpm0 = dwarf16(d, 4, 0, 3);
    st->rpm = (int32_t)((rpm0 << 8) | rpm1);
    st->rpm_known = true;

    /* Coolant raw byte — no MCU °C scale. Kept in cool_c10 as raw. */
    st->cool_c10 = (int16_t)dwarf16(d, 2, 8, 8);
    st->cool_known = true;

    st->cruise_kmh = (uint8_t)dwarf16(d, 0, 6, 2);
    st->cruise_known = true;

    uint32_t tg1 = dwarf16(d, 6, 14, 2);
    uint32_t tg0 = dwarf16(d, 6, 0, 1);
    uint8_t target = (uint8_t)((tg0 << 2) | tg1);
    st->gear_prep = target;
}

/* CGW_SAS_1_G @ 0x560 — steering angle / speed (raw). */
static void apply_sas_1_g(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint32_t a0 = dwarf16(d, 0, 0, 8);
    uint32_t a1 = dwarf16(d, 0, 8, 8);
    uint32_t angle = (a0 << 8) | a1;
    uint32_t valid = dwarf16(d, 2, 6, 1);
    if (valid == 0) {
        st->steer_known = false;
    } else {
        st->steer_c10 = (int16_t)angle; /* raw */
        st->steer_known = true;
    }
    st->steer_spd = (int8_t)dwarf16(d, 2, 8, 8);
    st->steer_spd_known = true;
}

/* CGW_PM25_1 @ 0x4D9 — indoor/outdoor density (raw). */
static void apply_pm25(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint32_t in0 = dwarf16(d, 0, 0, 8);
    uint32_t in1 = dwarf16(d, 0, 8, 8);
    uint32_t out0 = dwarf16(d, 2, 0, 8);
    uint32_t out1 = dwarf16(d, 2, 8, 8);
    uint16_t in_v = (uint16_t)((in0 << 8) | in1);
    uint16_t out_v = (uint16_t)((out0 << 8) | out1);
    st->aqi_in_known = in_v != 0xFFFFu;
    if (st->aqi_in_known) {
        st->aqi_in = in_v;
    }
    st->aqi_out_known = out_v != 0xFFFFu;
    if (st->aqi_out_known) {
        st->aqi_out = out_v;
    }
}

/* CGW_ICM_4 @ 0x497 — DistenceToEmpty_Km / AverageFuelConsume (raw consume). */
static void apply_icm_4(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint32_t r0 = dwarf16(d, 2, 0, 8);
    uint32_t r1 = dwarf16(d, 2, 14, 2);
    st->range_km = (uint16_t)(r0 | (r1 << 8));
    st->range_known = true;

    uint32_t c0 = dwarf16(d, 0, 0, 8);
    uint32_t c1 = dwarf16(d, 0, 14, 2);
    st->cons_c10 = (int16_t)(c0 | (c1 << 8)); /* raw */
    st->cons_known = true;
}

/* CGW_CEM_IPM_3 @ 0x49F — ExternalTemperatureRaw (CanRx DLC 7; Indication reads byte 6).
 * DWARF loc=6 bo=8 bs=8 in LE container == d[6]; do not read d[7] (past DLC). */
static void apply_ipm_3(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 7) {
        return;
    }
    st->outside_c10 = (int16_t)d[6];
    st->outside_known = true;
}

/* CGW_CEM_BCM_5 @ 0x475 — tyre pressures + temperature (raw, DWARF LE). */
static void apply_bcm_5(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    st->tire_c = (int16_t)dwarf16(d, 2, 0, 8);
    st->tire_t_known = true;
    /* LF / RF / LR / RR → indices 0..3 */
    st->tire_p_c100[0] = (int16_t)dwarf16(d, 4, 8, 8);
    st->tire_p_c100[1] = (int16_t)dwarf16(d, 4, 0, 8);
    st->tire_p_c100[2] = (int16_t)dwarf16(d, 6, 8, 8);
    st->tire_p_c100[3] = (int16_t)dwarf16(d, 6, 0, 8);
    st->tire_p_known[0] = true;
    st->tire_p_known[1] = true;
    st->tire_p_known[2] = true;
    st->tire_p_known[3] = true;
}

/* CGW_CEM_ALM_1 @ 0x41A — ambient light status bits. */
static void apply_alm_1(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    st->atmo_mode = (uint8_t)dwarf16(d, 0, 3, 3);
    st->atmo_mode_known = true;
    st->atmo_bri = (uint8_t)dwarf16(d, 2, 12, 4);
    st->atmo_bri_known = true;
    st->atmo_color = (uint8_t)dwarf16(d, 2, 8, 4);
    st->atmo_color_known = true;
}

/* CGW_CEM_BCM_1 @ 0x5C4 — doors / turn lamps. */
static void apply_bcm_1(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint32_t lh = dwarf16(d, 0, 14, 1);
    uint32_t rh = dwarf16(d, 0, 15, 1);
    if (lh && rh) {
        st->turn = 3;
    } else if (lh) {
        st->turn = 1;
    } else if (rh) {
        st->turn = 2;
    } else {
        st->turn = 0;
    }
    st->turn_known = true;

    uint32_t driver = dwarf16(d, 2, 7, 1);
    uint32_t psngr = dwarf16(d, 2, 6, 1);
    uint32_t rhr = dwarf16(d, 2, 3, 1);
    uint32_t lhr = dwarf16(d, 2, 2, 1);
    uint32_t trunk = dwarf16(d, 2, 1, 1);
    uint32_t hood = dwarf16(d, 2, 5, 1);
    st->door_open = (driver | psngr | rhr | lhr | trunk | hood) != 0;
    st->door_known = true;
}

/* CGW_CEM_BCM_2 @ 0x5D4 — direction indicators / doors / brake pedal. */
static void apply_bcm_2(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint32_t left = dwarf16(d, 2, 14, 1);
    uint32_t right = dwarf16(d, 2, 15, 1);
    if (left && right) {
        st->turn = 3;
    } else if (left) {
        st->turn = 1;
    } else if (right) {
        st->turn = 2;
    } else {
        st->turn = 0;
    }
    st->turn_known = true;

    uint32_t driver = dwarf16(d, 2, 7, 1);
    uint32_t psngr = dwarf16(d, 2, 6, 1);
    uint32_t rhr = dwarf16(d, 2, 3, 1);
    uint32_t lhr = dwarf16(d, 2, 2, 1);
    uint32_t trunk = dwarf16(d, 2, 1, 1);
    uint32_t hood = dwarf16(d, 2, 5, 1);
    st->door_open = (driver | psngr | rhr | lhr | trunk | hood) != 0;
    st->door_known = true;

    st->pedal_pressed = dwarf16(d, 0, 5, 1) != 0;
    st->pedal_known = true;
}

/* CGW_TCU_G @ 0x4E5 — GB position / driver mode (raw enums). */
static void apply_tcu_g(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 2) {
        return;
    }
    uint8_t gb = (uint8_t)dwarf16(d, 0, 1, 5);
    uint8_t mode = (uint8_t)dwarf16(d, 0, 14, 2);
    st->gear_known = true;
    st->gear_current = gb;
    snprintf(st->gear_mode, sizeof(st->gear_mode), "%u", gb);
    snprintf(st->gear_drive, sizeof(st->gear_drive), "%u", mode);
    st->gear_work[0] = '\0';
    st->gear_change = false;
}

/* GSM_1 @ 0x436 — GearShiftPos raw (optional, overrides label text). */
static void apply_gsm_1(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 4) {
        return;
    }
    uint8_t pos = (uint8_t)dwarf16(d, 2, 12, 4);
    st->gear_known = true;
    snprintf(st->gear_mode, sizeof(st->gear_mode), "%u", pos);
    st->gear_current = pos;
}

/* CGW_ICM_7 @ 0x457 — EPBWarningLampSts raw 2-bit (only EPB signal in MCU RX). */
static void apply_icm_7(climate_state_t *st, const uint8_t *d, uint8_t dlc)
{
    if (dlc < 8) {
        return;
    }
    st->epb_act = (uint8_t)dwarf16(d, 6, 8, 2);
    st->epb_act_known = true;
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
    case CAN_ID_ICM_1:
        apply_icm_1(st, data, dlc);
        break;
    case CAN_ID_ABS_ESP_1:
        apply_abs_esp_1(st, data, dlc);
        break;
    case CAN_ID_EMS_1_G:
        apply_ems_1_g(st, data, dlc);
        break;
    case CAN_ID_SAS_1_G:
        apply_sas_1_g(st, data, dlc);
        break;
    case CAN_ID_PM25_1:
        apply_pm25(st, data, dlc);
        break;
    case CAN_ID_ICM_4:
        apply_icm_4(st, data, dlc);
        break;
    case CAN_ID_IPM_3:
        apply_ipm_3(st, data, dlc);
        break;
    case CAN_ID_BCM_5:
        apply_bcm_5(st, data, dlc);
        break;
    case CAN_ID_ALM_1:
        apply_alm_1(st, data, dlc);
        break;
    case CAN_ID_BCM_1:
        apply_bcm_1(st, data, dlc);
        break;
    case CAN_ID_BCM_2:
        apply_bcm_2(st, data, dlc);
        break;
    case CAN_ID_TCU_G:
        apply_tcu_g(st, data, dlc);
        break;
    case CAN_ID_GSM_1:
        apply_gsm_1(st, data, dlc);
        break;
    case CAN_ID_ICM_7:
        apply_icm_7(st, data, dlc);
        break;
    case CAN_ID_IHU_7:
        return apply_ihu_7(st, data, dlc);
    default:
        break;
    }
    return false;
}
