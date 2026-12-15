#pragma once

#include <stdbool.h>
#include <stdint.h>

#define CLIMATE_TEMP_MIN_C10    (160)
#define CLIMATE_TEMP_MAX_C10    (300)
#define CLIMATE_TEMP_STEP_C10   (5)
#define CLIMATE_FAN_MIN         (0)
#define CLIMATE_FAN_MAX         (7)

typedef enum {
    CLIMATE_MODE_FACE = 1,
    CLIMATE_MODE_FACE_FEET,
    CLIMATE_MODE_FEET,
    CLIMATE_MODE_FEET_DEFROST,
    CLIMATE_MODE_DEFROST,
} climate_mode_t;

/* Snapshot of climate + vehicle fields the firmware shows.
 * Climate temps are 0.1 °C (c10) from sticky IHU_5 TX (0x52F) and status
 * 0x51A (°C×2). Vehicle telemetry follows TBox CanFramesProcess scales.
 * Fields stay unchanged until their frame arrives. front_defrost has no bit
 * in the decoded climate frames. */
typedef struct {
    int16_t temp_left_c10;
    bool temp_left_known;
    int16_t temp_right_c10;
    bool temp_right_known;
    uint8_t fan_speed;
    bool fan_known;
    bool fan_auto;
    bool ac_on;
    bool sync_on;
    /* Front zone power: true = climate on (FrontOFF_Req=2 / FrontOFFSts=0). */
    bool climate_on;
    bool climate_on_known;
    bool front_defrost;
    bool rear_defrost;
    /* Electrical front windscreen heat (0x52A), not blow Mode=4. */
    bool ws_heat_on;
    bool ws_heat_known;
    bool recirc_on;
    climate_mode_t mode;
    uint8_t blow_direction;
    bool blow_known;

    bool inside_known;
    int16_t inside_c10;
    bool outside_known;
    int16_t outside_c10;
    bool aqi_in_known;
    uint16_t aqi_in;
    bool aqi_out_known;
    uint16_t aqi_out;

    bool speed_known;
    int16_t speed_c10;
    bool speed_acc_known;
    int16_t speed_acc_c10;
    bool rpm_known;
    int32_t rpm;
    bool cool_known;
    int16_t cool_c10;
    bool gas_known;
    int16_t gas_pct_c10;
    bool torque_known;
    int16_t torque_nm;
    bool throttle_known;
    int16_t throttle_pct_c10;
    bool param3_known;
    int16_t param3_c10; /* 0x200 wheel-based speed hypothesis, km/h×10 */
    bool fuel_known;
    uint8_t fuel_pct;
    bool range_known;
    uint16_t range_km;
    bool volt_known;
    uint16_t volt_c10;
    bool odo_known;
    uint32_t odo_km;
    bool cons_known;
    int16_t cons_c10;

    bool gear_known;
    char gear_mode[4];
    uint8_t gear_current;
    uint8_t gear_prep;
    bool gear_change;
    char gear_drive[4];
    char gear_work[4];
    int16_t oil_c;

    bool cruise_known;
    uint8_t cruise_kmh;
    bool service_known;
    uint16_t service_km;
    bool brake_force_known;
    uint8_t brake_force;

    bool steer_known;
    int16_t steer_c10;
    bool steer_spd_known;
    int8_t steer_spd;
    bool steer_echo_known;
    int16_t steer_echo_c10;

    bool tire_t_known;
    int16_t tire_c;
    bool tire_p_known[4];
    int16_t tire_p_c100[4];
    bool wheel_known;
    int16_t wheel_c10[4];
    bool esp_known[4];
    int16_t esp_c10[4];

    bool turn_known;
    uint8_t turn;
    bool door_known;
    bool door_open;
    bool epb_known;
    bool epb_applied;
    bool epb_act_known;
    uint8_t epb_act;
    bool pedal_known;
    bool pedal_pressed;

    bool atmo_mode_known;
    uint8_t atmo_mode;
    bool atmo_bri_known;
    uint8_t atmo_bri;
    bool atmo_color_known;
    uint8_t atmo_color;

    bool seat_known;
    uint8_t seat_left;  /* FL heat/vent 1..7 */
    uint8_t seat_right; /* FR heat/vent 1..7 */
    bool seat_rear_known;
    uint8_t seat_rear_left;  /* RL heat 1..4 */
    uint8_t seat_rear_right; /* RR heat 1..4 */
    bool win_known;
    bool win_locked;

    /* IHU_7 (0x453) wall clock from the head unit. Freshness is tracked
     * outside the snapshot (can_map); UI hides the label when stale. */
    bool clock_known;
    uint8_t clock_hour;
    uint8_t clock_minute;
    uint8_t clock_second;
    uint8_t clock_day;
    uint8_t clock_month;
    uint16_t clock_year;
} climate_state_t;

typedef void (*climate_change_cb_t)(const climate_state_t *state);
typedef void (*climate_edit_fn)(climate_state_t *state, void *user);

void climate_model_init(void);

void climate_model_get(climate_state_t *out_state);

void climate_model_set(const climate_state_t *state);

/* Apply a partial update under the model lock. fn must not call back into the model.
 * notify=false updates the snapshot without waking the UI (vehicle telemetry). */
void climate_model_edit(climate_edit_fn fn, void *user, bool notify);

/* Climate-panel fields only (temps / fan / mode / flags). Ignores vehicle
 * telemetry so a climate RX does not wake LVGL when only SPD/odo/… flipped. */
bool climate_model_climate_ui_changed(const climate_state_t *before,
                                      const climate_state_t *after);

/* Wake the UI change callback without mutating state (after a quiet edit). */
void climate_model_notify_ui(void);

void climate_model_set_change_cb(climate_change_cb_t cb);

/* Adjust only the pressed side (left=true / false=right). SYNC does not
 * mirror the other zone here — TX is a single-side IHU_5 delta. */
void climate_model_adjust_temp(bool left, int delta_c10);

void climate_model_set_fan(uint8_t speed);

void climate_model_cycle_fan(int delta);

void climate_model_toggle_fan_auto(void);

void climate_model_toggle_ac(void);

void climate_model_toggle_sync(void);

void climate_model_toggle_climate_on(void);

void climate_model_toggle_recirc(void);

void climate_model_toggle_defrost(bool front);

void climate_model_toggle_ws_heat(void);

void climate_model_cycle_mode(void);

/* seat: 0=FL 1=FR (1..7), 2=RL 3=RR (1..4). Cycles off→heat→(vent)→off. */
void climate_model_cycle_seat(uint8_t seat);
