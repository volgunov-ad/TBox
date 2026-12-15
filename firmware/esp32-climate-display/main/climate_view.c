#include "climate_view.h"

#include <stdarg.h>
#include <stdio.h>
#include <string.h>

#include "can_map.h"
#include "climate_settings.h"
#include "companion_link.h"
#include "ui/actions.h"
#include "ui/fonts.h"
#include "ui/ui.h"

#if defined(ESP_PLATFORM)
#include "can_log.h"
#include "esp_timer.h"
#endif

#define CAR_COUNT 42
#define CAR_ROW_H 22
#define CAR_COL_W 370

enum {
    CAR_SPD = 0,
    CAR_ACC,
    CAR_PARAM3,
    CAR_RPM,
    CAR_GAS,
    CAR_TORQUE,
    CAR_THROTTLE,
    CAR_COOL,
    CAR_FUEL,
    CAR_VOLT,
    CAR_RANGE,
    CAR_ODO,
    CAR_CONS,
    CAR_GEAR,
    CAR_DRV,
    CAR_PREP,
    CAR_WORK,
    CAR_OIL,
    CAR_CRUISE,
    CAR_SERVICE,
    CAR_BRAKE_F,
    CAR_STEER,
    CAR_STEER_E,
    CAR_TIRE,
    CAR_BAR_F,
    CAR_BAR_R,
    CAR_WHEEL_F,
    CAR_WHEEL_R,
    CAR_ESP_F,
    CAR_ESP_R,
    CAR_TURN,
    CAR_DOOR,
    CAR_EPB,
    CAR_ACT,
    CAR_PEDAL,
    CAR_IN_OUT,
    CAR_AQI,
    CAR_ATMO,
    CAR_SEAT,
    CAR_WIN,
    CAR_BUS,
    CAR_IDS,
};

/* CAR_COUNT must stay in sync with the enum (last = CAR_IDS). */
_Static_assert(CAR_IDS + 1 == CAR_COUNT, "CAR_COUNT vs enum");

static const char *s_mode_names[] = {
    "",
    "лицо",
    "лицо/ноги",
    "ноги",
    "ноги/стекло",
    "стекло",
};

static lv_obj_t *s_badge = NULL;
static lv_obj_t *s_hu_clock = NULL;
static lv_obj_t *s_hu_clock_v = NULL;
static lv_obj_t *s_temp_left_label = NULL;
static lv_obj_t *s_temp_right_label = NULL;
static lv_obj_t *s_info_label = NULL;
static lv_obj_t *s_mode_label = NULL;
static lv_obj_t *s_fan_buttons[CLIMATE_FAN_MAX + 1];
static lv_obj_t *s_auto_button = NULL;
static lv_obj_t *s_ac_button = NULL;
static lv_obj_t *s_sync_button = NULL;
static lv_obj_t *s_front_button = NULL;
static lv_obj_t *s_recirc_button = NULL;
static lv_obj_t *s_rear_button = NULL;
static lv_obj_t *s_ws_button = NULL;
static lv_obj_t *s_seat_fl = NULL;
static lv_obj_t *s_seat_fr = NULL;
static lv_obj_t *s_seat_rl = NULL;
static lv_obj_t *s_seat_rr = NULL;
static lv_obj_t *s_lbl_passenger = NULL;
static lv_obj_t *s_can_log_button = NULL;
static lv_obj_t *s_can_log_status = NULL;
static lv_obj_t *s_hvac_ordinary = NULL;
static lv_obj_t *s_hvac_single = NULL;
static lv_obj_t *s_hvac_dual = NULL;
static lv_obj_t *s_car[CAR_COUNT];

static void c10_text(char *buf, size_t n, int16_t c10, bool known)
{
    if (!known) {
        snprintf(buf, n, "--");
        return;
    }
    int v = c10 < 0 ? -c10 : c10;
    snprintf(buf, n, "%s%d.%d", c10 < 0 ? "-" : "", v / 10, v % 10);
}

static void style_toggle(lv_obj_t *btn)
{
    if (btn == NULL) {
        return;
    }
    lv_obj_set_style_bg_color(btn, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
    lv_obj_set_style_bg_opa(btn, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
}

static void wrap_button_label(lv_obj_t *btn)
{
    if (btn == NULL) {
        return;
    }
    lv_obj_t *label = lv_obj_get_child(btn, 0);
    if (label == NULL) {
        return;
    }
    lv_obj_set_width(label, lv_pct(100));
    lv_label_set_long_mode(label, LV_LABEL_LONG_WRAP);
    lv_obj_set_style_text_align(label, LV_TEXT_ALIGN_CENTER, LV_PART_MAIN);
}

static void set_label(lv_obj_t *label, const char *text)
{
    if (label == NULL || text == NULL) {
        return;
    }
    const char *cur = lv_label_get_text(label);
    if (cur != NULL && strcmp(cur, text) == 0) {
        return;
    }
    lv_label_set_text(label, text);
}

static void set_hidden(lv_obj_t *obj, bool hidden)
{
    if (obj == NULL) {
        return;
    }
    bool now = lv_obj_has_flag(obj, LV_OBJ_FLAG_HIDDEN);
    if (now == hidden) {
        return;
    }
    if (hidden) {
        lv_obj_add_flag(obj, LV_OBJ_FLAG_HIDDEN);
    } else {
        lv_obj_remove_flag(obj, LV_OBJ_FLAG_HIDDEN);
    }
}

#define HU_CLOCK_STALE_MS 60000u

static void refresh_hu_clock(const climate_state_t *state)
{
    bool fresh = false;
#if defined(ESP_PLATFORM)
    fresh = state->clock_known && can_map_clock_fresh(HU_CLOCK_STALE_MS);
#else
    fresh = state->clock_known;
#endif
    if (!fresh) {
        set_hidden(s_hu_clock, true);
        set_hidden(s_hu_clock_v, true);
        return;
    }
    char line[32];
    snprintf(line, sizeof(line), "%02u.%02u.%04u  %02u:%02u:%02u",
             (unsigned)state->clock_day,
             (unsigned)state->clock_month,
             (unsigned)state->clock_year,
             (unsigned)state->clock_hour,
             (unsigned)state->clock_minute,
             (unsigned)state->clock_second);
    set_label(s_hu_clock, line);
    set_label(s_hu_clock_v, line);
    set_hidden(s_hu_clock, false);
    set_hidden(s_hu_clock_v, false);
}

static void set_checked(lv_obj_t *btn, bool checked)
{
    if (btn == NULL) {
        return;
    }
    if (lv_obj_has_state(btn, LV_STATE_CHECKED) == checked) {
        return;
    }
    if (checked) {
        lv_obj_add_state(btn, LV_STATE_CHECKED);
    } else {
        lv_obj_remove_state(btn, LV_STATE_CHECKED);
    }
    lv_obj_t *label = lv_obj_get_child(btn, 0);
    if (label != NULL) {
        lv_obj_set_style_text_color(label,
                                    lv_color_hex(checked ? 0x0E1116 : 0xE8EEF5),
                                    LV_PART_MAIN);
    }
}

static void push_control(ihu5_delta_field_t field)
{
#if defined(ESP_PLATFORM)
    climate_state_t state;
    climate_model_get(&state);
    can_map_send_control(field, &state);
#else
    (void)field;
#endif
}

static void push_temp_left(void)
{
    if (climate_settings_uses_temp_knob()) {
        push_control(IHU5_DELTA_TEMP_KNOB);
    } else {
        push_control(IHU5_DELTA_TEMP_LEFT);
    }
}

void action_show_vehicle(lv_event_t *e)
{
    (void)e;
    loadScreen(SCREEN_ID_VEHICLE);
}

void action_show_climate(lv_event_t *e)
{
    (void)e;
    loadScreen(SCREEN_ID_CLIMATE);
}

void action_show_settings(lv_event_t *e)
{
    (void)e;
    loadScreen(SCREEN_ID_SETTINGS);
}

void action_temp_left_minus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(true, -CLIMATE_TEMP_STEP_C10);
    push_temp_left();
}

void action_temp_left_plus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(true, CLIMATE_TEMP_STEP_C10);
    push_temp_left();
}

void action_temp_right_minus(lv_event_t *e)
{
    (void)e;
    if (!climate_settings_is_dual()) {
        return;
    }
    climate_model_adjust_temp(false, -CLIMATE_TEMP_STEP_C10);
    push_control(IHU5_DELTA_TEMP_RIGHT);
}

void action_temp_right_plus(lv_event_t *e)
{
    (void)e;
    if (!climate_settings_is_dual()) {
        return;
    }
    climate_model_adjust_temp(false, CLIMATE_TEMP_STEP_C10);
    push_control(IHU5_DELTA_TEMP_RIGHT);
}

void action_fan(lv_event_t *e)
{
    lv_obj_t *btn = lv_event_get_target(e);
    for (uint8_t i = 0; i <= CLIMATE_FAN_MAX; i++) {
        if (btn == s_fan_buttons[i]) {
            climate_model_set_fan(i);
            push_control(IHU5_DELTA_FAN);
            return;
        }
    }
}

void action_auto(lv_event_t *e)
{
    (void)e;
    if (climate_settings_is_ordinary()) {
        return;
    }
    climate_model_toggle_fan_auto();
    push_control(IHU5_DELTA_FAN_AUTO);
}

void action_ac(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_ac();
    push_control(IHU5_DELTA_AC);
}

void action_sync(lv_event_t *e)
{
    (void)e;
    if (!climate_settings_is_dual()) {
        return;
    }
    climate_model_toggle_sync();
    push_control(IHU5_DELTA_SYNC);
}

void action_front(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_climate_on();
    push_control(IHU5_DELTA_FRONT_OFF);
}

void action_recirc(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_recirc();
    push_control(IHU5_DELTA_RECIRC);
}

void action_mode(lv_event_t *e)
{
    (void)e;
    climate_model_cycle_mode();
    push_control(IHU5_DELTA_MODE);
}

void action_rear(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_defrost(false);
    push_control(IHU5_DELTA_REAR);
}

void action_ws_heat(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_ws_heat();
#if defined(ESP_PLATFORM)
    climate_state_t state;
    climate_model_get(&state);
    can_map_send_rbcm(RBCM_DELTA_WS_HEAT, &state);
#endif
}

static void push_seat(uint8_t seat)
{
    climate_model_cycle_seat(seat);
#if defined(ESP_PLATFORM)
    climate_state_t state;
    climate_model_get(&state);
    if (seat <= 1) {
        uint8_t level = seat == 0 ? state.seat_left : state.seat_right;
        can_map_send_ihu15_seat(seat == 0, level);
    } else {
        can_map_send_rbcm(seat == 2 ? RBCM_DELTA_SEAT_REAR_L : RBCM_DELTA_SEAT_REAR_R,
                          &state);
    }
#endif
}

void action_seat_fl(lv_event_t *e)
{
    (void)e;
    push_seat(0);
}

void action_seat_fr(lv_event_t *e)
{
    (void)e;
    push_seat(1);
}

void action_seat_rl(lv_event_t *e)
{
    (void)e;
    push_seat(2);
}

void action_seat_rr(lv_event_t *e)
{
    (void)e;
    push_seat(3);
}

void action_can_log_toggle(lv_event_t *e)
{
    (void)e;
#if defined(ESP_PLATFORM)
    bool next = !can_log_is_enabled();
    can_log_set_enabled(next);
#else
    /* PC simulator: no TF slot. */
#endif
}

static void apply_hvac_type(climate_hvac_type_t type)
{
    climate_settings_set_hvac_type(type);
    climate_model_notify_ui();
}

void action_hvac_ordinary(lv_event_t *e)
{
    (void)e;
    apply_hvac_type(CLIMATE_HVAC_ORDINARY);
}

void action_hvac_single(lv_event_t *e)
{
    (void)e;
    apply_hvac_type(CLIMATE_HVAC_SINGLE);
}

void action_hvac_dual(lv_event_t *e)
{
    (void)e;
    apply_hvac_type(CLIMATE_HVAC_DUAL);
}

static void bind_objects(void)
{
    s_badge = objects.badge;
    s_hu_clock = objects.hu_clock;
    s_hu_clock_v = objects.hu_clock_v;
    set_label(objects.fw_version, CLIMATE_FW_VERSION);
    set_label(objects.fw_version_v, CLIMATE_FW_VERSION);
    s_temp_left_label = objects.temp_left;
    s_temp_right_label = objects.temp_right;
    s_info_label = objects.info;
    s_mode_label = objects.mode_label;
    s_fan_buttons[0] = objects.fan_0;
    s_fan_buttons[1] = objects.fan_1;
    s_fan_buttons[2] = objects.fan_2;
    s_fan_buttons[3] = objects.fan_3;
    s_fan_buttons[4] = objects.fan_4;
    s_fan_buttons[5] = objects.fan_5;
    s_fan_buttons[6] = objects.fan_6;
    s_fan_buttons[7] = objects.fan_7;
    s_auto_button = objects.auto_btn;
    s_ac_button = objects.ac_btn;
    s_sync_button = objects.sync_btn;
    s_front_button = objects.front_btn;
    s_recirc_button = objects.recirc_btn;
    s_rear_button = objects.rear_btn;
    s_ws_button = objects.ws_btn;
    s_seat_fl = objects.seat_fl_btn;
    s_seat_fr = objects.seat_fr_btn;
    s_seat_rl = objects.seat_rl_btn;
    s_seat_rr = objects.seat_rr_btn;
    s_lbl_passenger = objects.lbl_passenger;

    for (int i = 0; i <= CLIMATE_FAN_MAX; i++) {
        style_toggle(s_fan_buttons[i]);
    }
    style_toggle(s_auto_button);
    style_toggle(s_ac_button);
    style_toggle(s_sync_button);
    style_toggle(s_front_button);
    style_toggle(s_recirc_button);
    style_toggle(s_rear_button);
    style_toggle(s_ws_button);
    wrap_button_label(s_mode_label != NULL ? lv_obj_get_parent(s_mode_label) : NULL);
    wrap_button_label(s_front_button);
    wrap_button_label(s_recirc_button);
    wrap_button_label(s_rear_button);
    wrap_button_label(s_ws_button);
    wrap_button_label(s_seat_fl);
    wrap_button_label(s_seat_fr);
    wrap_button_label(s_seat_rl);
    wrap_button_label(s_seat_rr);

    /* Hide EEZ placeholders; rebuild a scrollable two-column list that can
     * hold every TBM CanFramesProcess field without editing screens.c. */
    lv_obj_t *eez_car[] = {
        objects.car_spd, objects.car_acc, objects.car_rpm, objects.car_cool,
        objects.car_fuel, objects.car_range, objects.car_odo, objects.car_cons,
        objects.car_gear, objects.car_drv, objects.car_prep, objects.car_cruise,
        objects.car_steer, objects.car_tire, objects.car_bar_f, objects.car_bar_r,
        objects.car_turn, objects.car_door, objects.car_act, objects.car_pedal,
        objects.car_atmo, objects.car_seat, objects.car_bus, objects.car_ids,
    };
    for (unsigned i = 0; i < sizeof(eez_car) / sizeof(eez_car[0]); i++) {
        if (eez_car[i] != NULL) {
            lv_obj_add_flag(eez_car[i], LV_OBJ_FLAG_HIDDEN);
        }
    }
    if (objects.vehicle != NULL) {
        lv_obj_t *scroll = lv_obj_create(objects.vehicle);
        lv_obj_set_pos(scroll, 0, 52);
        lv_obj_set_size(scroll, 800, 320);
        lv_obj_set_scroll_dir(scroll, LV_DIR_VER);
        lv_obj_set_scrollbar_mode(scroll, LV_SCROLLBAR_MODE_AUTO);
        lv_obj_set_style_bg_opa(scroll, LV_OPA_TRANSP, LV_PART_MAIN);
        lv_obj_set_style_border_width(scroll, 0, LV_PART_MAIN);
        lv_obj_set_style_pad_all(scroll, 0, LV_PART_MAIN);
        lv_obj_clear_flag(scroll, LV_OBJ_FLAG_SCROLL_ELASTIC);
        const int rows = (CAR_COUNT + 1) / 2;
        for (int i = 0; i < CAR_COUNT; i++) {
            int col = i / rows;
            int row = i % rows;
            lv_obj_t *lab = lv_label_create(scroll);
            lv_obj_set_pos(lab, 16 + col * (CAR_COL_W + 22), row * CAR_ROW_H);
            lv_obj_set_size(lab, CAR_COL_W, LV_SIZE_CONTENT);
            lv_label_set_text(lab, "--");
            lv_obj_set_style_text_font(lab, &lv_font_montserrat_16, LV_PART_MAIN);
            lv_obj_set_style_text_color(lab, lv_color_hex(0xffe8eef5), LV_PART_MAIN);
            s_car[i] = lab;
        }
    }

    s_can_log_button = objects.btn_can_log;
    s_can_log_status = objects.can_log_status;
    style_toggle(s_can_log_button);
    wrap_button_label(s_can_log_button);
    s_hvac_ordinary = objects.hvac_ordinary_btn;
    s_hvac_single = objects.hvac_single_btn;
    s_hvac_dual = objects.hvac_dual_btn;
    style_toggle(s_hvac_ordinary);
    style_toggle(s_hvac_single);
    style_toggle(s_hvac_dual);
    wrap_button_label(s_hvac_ordinary);
    wrap_button_label(s_hvac_single);
    wrap_button_label(s_hvac_dual);
    if (objects.fw_version_s != NULL) {
        set_label(objects.fw_version_s, CLIMATE_FW_VERSION);
    }
}

void climate_view_create(lv_obj_t *parent)
{
    (void)parent;
    ui_init();
    bind_objects();
}

void climate_view_warm_screens(lv_display_t *disp)
{
    /* Panel is not scanning yet; flush_ready_only never swaps buffers, so
     * every refr hits the same FB. Draw Vehicle once (glyph/layout warm),
     * then Climate — caller mirrors fb0→fb1 and re-paints after stream start. */
    loadScreen(SCREEN_ID_VEHICLE);
    lv_obj_invalidate(objects.vehicle);
    lv_refr_now(disp);
    loadScreen(SCREEN_ID_CLIMATE);
    lv_obj_invalidate(objects.climate);
    lv_refr_now(disp);
}

static void line(int id, const char *fmt, ...)
{
    char buf[80];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    set_label(s_car[id], buf);
}

static const char *seat_name(uint8_t mode)
{
    switch (mode) {
    case 1:
        return "выкл";
    case 2:
        return "Н1";
    case 3:
        return "Н2";
    case 4:
        return "Н3";
    case 5:
        return "В1";
    case 6:
        return "В2";
    case 7:
        return "В3";
    default:
        return NULL;
    }
}

static const char *turn_name(uint8_t turn)
{
    switch (turn) {
    case 0:
        return "выкл";
    case 1:
        return "лево";
    case 2:
        return "право";
    case 3:
        return "авар";
    default:
        return "--";
    }
}

static void bar_text(char *buf, size_t n, int16_t c100, bool known)
{
    if (!known) {
        snprintf(buf, n, "--");
        return;
    }
    snprintf(buf, n, "%d.%02d", (int)(c100 / 100), (int)(c100 < 0 ? -c100 % 100 : c100 % 100));
}

static void refresh_car(const climate_state_t *state, const climate_link_info_t *link)
{
    char a[16];
    char b[16];
    char c[16];
    char d[16];

    /* Vehicle page: TBox CanFramesProcess scales/units. */
    c10_text(a, sizeof(a), state->speed_c10, state->speed_known);
    line(CAR_SPD, "скор %s км/ч", a);
    c10_text(a, sizeof(a), state->speed_acc_c10, state->speed_acc_known);
    line(CAR_ACC, "скор точн %s", a);
    c10_text(a, sizeof(a), state->param3_c10, state->param3_known);
    line(CAR_PARAM3, "скор кол %s", a);
    if (state->rpm_known) {
        line(CAR_RPM, "об %ld", (long)state->rpm);
    } else {
        line(CAR_RPM, "об --");
    }
    c10_text(a, sizeof(a), state->gas_pct_c10, state->gas_known);
    line(CAR_GAS, "газ %s %%", a);
    if (state->torque_known) {
        line(CAR_TORQUE, "момент %d Нм", (int)state->torque_nm);
    } else {
        line(CAR_TORQUE, "момент --");
    }
    c10_text(a, sizeof(a), state->throttle_pct_c10, state->throttle_known);
    line(CAR_THROTTLE, "дроссель %s %%", a);
    c10_text(a, sizeof(a), state->cool_c10, state->cool_known);
    line(CAR_COOL, "охл %s C", a);
    if (state->fuel_known) {
        line(CAR_FUEL, "топливо %u %%", state->fuel_pct);
    } else {
        line(CAR_FUEL, "топливо --");
    }
    if (state->volt_known) {
        line(CAR_VOLT, "борд %u.%u В", state->volt_c10 / 10u, state->volt_c10 % 10u);
    } else {
        line(CAR_VOLT, "борд --");
    }
    if (state->range_known) {
        line(CAR_RANGE, "запас %u км", state->range_km);
    } else {
        line(CAR_RANGE, "запас --");
    }
    if (state->odo_known) {
        line(CAR_ODO, "пробег %lu км", (unsigned long)state->odo_km);
    } else {
        line(CAR_ODO, "пробег --");
    }
    c10_text(a, sizeof(a), state->cons_c10, state->cons_known);
    line(CAR_CONS, "расход %s л/100", a);

    if (!state->gear_known) {
        line(CAR_GEAR, "кпп --");
        line(CAR_DRV, "режим --");
        line(CAR_PREP, "цель --");
        line(CAR_WORK, "работа --");
        line(CAR_OIL, "масло кпп --");
    } else {
        if (state->gear_current > 0) {
            line(CAR_GEAR, "кпп %s%d%s", state->gear_mode, state->gear_current,
                 state->gear_change ? "*" : "");
        } else {
            line(CAR_GEAR, "кпп %s%s", state->gear_mode, state->gear_change ? "*" : "");
        }
        line(CAR_DRV, "режим %s", state->gear_drive);
        line(CAR_PREP, "цель %u", state->gear_prep);
        line(CAR_WORK, "работа %s", state->gear_work[0] ? state->gear_work : "--");
        line(CAR_OIL, "масло кпп %d C", (int)state->oil_c);
    }

    if (state->cruise_known) {
        line(CAR_CRUISE, "круиз %u км/ч", state->cruise_kmh);
    } else {
        line(CAR_CRUISE, "круиз --");
    }
    if (state->service_known) {
        line(CAR_SERVICE, "ТО %u км", state->service_km);
    } else {
        line(CAR_SERVICE, "ТО --");
    }
    if (state->brake_force_known) {
        line(CAR_BRAKE_F, "тормоз сила %u", state->brake_force);
    } else {
        line(CAR_BRAKE_F, "тормоз сила --");
    }

    c10_text(a, sizeof(a), state->steer_c10, state->steer_known);
    if (state->steer_spd_known) {
        line(CAR_STEER, "руль %s deg %d d/s", a, (int)state->steer_spd);
    } else {
        line(CAR_STEER, "руль %s deg", a);
    }
    c10_text(a, sizeof(a), state->steer_echo_c10, state->steer_echo_known);
    line(CAR_STEER_E, "руль эхо %s deg", a);

    if (state->tire_t_known) {
        line(CAR_TIRE, "шина %d C", (int)state->tire_c);
    } else {
        line(CAR_TIRE, "шина --");
    }
    bar_text(a, sizeof(a), state->tire_p_c100[0], state->tire_p_known[0]);
    bar_text(b, sizeof(b), state->tire_p_c100[1], state->tire_p_known[1]);
    line(CAR_BAR_F, "давл пл %s пп %s", a, b);
    bar_text(a, sizeof(a), state->tire_p_c100[2], state->tire_p_known[2]);
    bar_text(b, sizeof(b), state->tire_p_c100[3], state->tire_p_known[3]);
    line(CAR_BAR_R, "давл зл %s зп %s", a, b);

    if (state->wheel_known) {
        c10_text(a, sizeof(a), state->wheel_c10[0], true);
        c10_text(b, sizeof(b), state->wheel_c10[1], true);
        line(CAR_WHEEL_F, "кол пл %s пп %s", a, b);
        c10_text(a, sizeof(a), state->wheel_c10[2], true);
        c10_text(b, sizeof(b), state->wheel_c10[3], true);
        line(CAR_WHEEL_R, "кол зл %s зп %s", a, b);
    } else {
        line(CAR_WHEEL_F, "кол пл -- пп --");
        line(CAR_WHEEL_R, "кол зл -- зп --");
    }
    c10_text(a, sizeof(a), state->esp_c10[0], state->esp_known[0]);
    c10_text(b, sizeof(b), state->esp_c10[1], state->esp_known[1]);
    line(CAR_ESP_F, "ESP пл %s пп %s", a, b);
    c10_text(a, sizeof(a), state->esp_c10[2], state->esp_known[2]);
    c10_text(b, sizeof(b), state->esp_c10[3], state->esp_known[3]);
    line(CAR_ESP_R, "ESP зл %s зп %s", a, b);

    line(CAR_TURN, "поворот %s", state->turn_known ? turn_name(state->turn) : "--");
    if (!state->door_known) {
        line(CAR_DOOR, "дверь --");
    } else {
        line(CAR_DOOR, "дверь %s", state->door_open ? "откр" : "закр");
    }
    if (!state->epb_known) {
        line(CAR_EPB, "ручник --");
    } else {
        line(CAR_EPB, "ручник %s", state->epb_applied ? "затяж" : "снят");
    }
    if (!state->epb_act_known) {
        line(CAR_ACT, "EPB акт --");
    } else if (state->epb_act == 0) {
        line(CAR_ACT, "EPB акт idle");
    } else {
        line(CAR_ACT, "EPB акт 0x%02X", state->epb_act);
    }
    if (!state->pedal_known) {
        line(CAR_PEDAL, "тормоз --");
    } else {
        line(CAR_PEDAL, "тормоз %s", state->pedal_pressed ? "наж" : "нет");
    }

    c10_text(a, sizeof(a), state->inside_c10, state->inside_known);
    c10_text(b, sizeof(b), state->outside_c10, state->outside_known);
    line(CAR_IN_OUT, "салон %s / улица %s", a, b);
    if (state->aqi_in_known) {
        snprintf(a, sizeof(a), "%u", state->aqi_in);
    } else {
        snprintf(a, sizeof(a), "--");
    }
    if (state->aqi_out_known) {
        snprintf(b, sizeof(b), "%u", state->aqi_out);
    } else {
        snprintf(b, sizeof(b), "--");
    }
    line(CAR_AQI, "AQI в %s / ул %s", a, b);

    {
        const char *mode = "--";
        if (state->atmo_mode_known) {
            switch (state->atmo_mode) {
            case 0:
                mode = "выкл";
                break;
            case 1:
                mode = "подсв";
                break;
            case 2:
                mode = "принуд";
                break;
            default:
                mode = "?";
                break;
            }
        }
        if (state->atmo_bri_known) {
            snprintf(c, sizeof(c), "%u", (unsigned)(state->atmo_bri + 1u));
        } else {
            snprintf(c, sizeof(c), "--");
        }
        if (state->atmo_color_known) {
            snprintf(d, sizeof(d), "%u", (unsigned)(state->atmo_color + 1u));
        } else {
            snprintf(d, sizeof(d), "--");
        }
        line(CAR_ATMO, "свет %s яр %s цв %s", mode, c, d);
    }

    if (!state->seat_known) {
        line(CAR_SEAT, "сиденья --");
    } else {
        char left_buf[4];
        char right_buf[4];
        const char *left = seat_name(state->seat_left);
        const char *right = seat_name(state->seat_right);
        if (left == NULL) {
            snprintf(left_buf, sizeof(left_buf), "%u", state->seat_left);
            left = left_buf;
        }
        if (right == NULL) {
            snprintf(right_buf, sizeof(right_buf), "%u", state->seat_right);
            right = right_buf;
        }
        line(CAR_SEAT, "сиденья %s %s", left, right);
    }
    if (!state->win_known) {
        line(CAR_WIN, "стёкла --");
    } else {
        line(CAR_WIN, "стёкла %s", state->win_locked ? "блок" : "своб");
    }

    if (link == NULL) {
        line(CAR_BUS, "кадр --");
        line(CAR_IDS, "ид --");
    } else {
        /* Throttle the rising frame counter so a 1 Hz bus does not redraw
         * the Vehicle page (and msync PSRAM) on every received frame. */
        static uint32_t bus_frames_shown = 0;
        static uint32_t bus_dropped_shown = 0;
        static uint32_t bus_errors_shown = 0;
        static uint32_t bus_seen_shown = 0;
        static int64_t bus_shown_us = 0;
        int64_t now_us = 0;
#if defined(ESP_PLATFORM)
        now_us = esp_timer_get_time();
#else
        now_us = (int64_t)link->frames * 1000000LL;
#endif
        bool bus_due = bus_shown_us == 0 || (now_us - bus_shown_us) >= 2000000;
        bool bus_changed = link->dropped != bus_dropped_shown
            || link->errors != bus_errors_shown
            || link->seen != bus_seen_shown;
        if (bus_due || bus_changed) {
            bus_frames_shown = link->frames;
            bus_dropped_shown = link->dropped;
            bus_errors_shown = link->errors;
            bus_seen_shown = link->seen;
            bus_shown_us = now_us;
        }
        line(CAR_BUS, "кадр %lu пот %lu ош %lu",
             (unsigned long)bus_frames_shown,
             (unsigned long)bus_dropped_shown,
             (unsigned long)bus_errors_shown);
        line(CAR_IDS, "ид %u", (unsigned)bus_seen_shown);
    }

#if defined(ESP_PLATFORM)
    {
        can_log_status_t logst;
        can_log_get_status(&logst);
        set_checked(s_can_log_button, logst.enabled);
        char log_line[96];
        if (logst.enabled) {
            unsigned free_mb = (unsigned)(logst.free_bytes / (1024ull * 1024ull));
            snprintf(log_line, sizeof(log_line), "лог %s  %lu кБ  своб %u МБ  пот %lu",
                     logst.file_name[0] ? logst.file_name : logst.detail,
                     (unsigned long)(logst.file_bytes / 1024u),
                     free_mb,
                     (unsigned long)logst.dropped);
        } else if (logst.detail[0] != '\0') {
            snprintf(log_line, sizeof(log_line), "лог %s", logst.detail);
        } else {
            snprintf(log_line, sizeof(log_line), "лог выкл");
        }
        set_label(s_can_log_status, log_line);
    }
#else
    set_checked(s_can_log_button, false);
    set_label(s_can_log_status, "лог SIM");
#endif

    climate_hvac_type_t hvac = climate_settings_hvac_type();
    set_checked(s_hvac_ordinary, hvac == CLIMATE_HVAC_ORDINARY);
    set_checked(s_hvac_single, hvac == CLIMATE_HVAC_SINGLE);
    set_checked(s_hvac_dual, hvac == CLIMATE_HVAC_DUAL);
}

static void set_seat_btn(lv_obj_t *btn, const char *prefix, uint8_t mode, bool known, bool rear)
{
    if (btn == NULL) {
        return;
    }
    char text[24];
    const char *name = known ? seat_name(mode) : NULL;
    if (!known || name == NULL) {
        if (rear && mode > 4) {
            snprintf(text, sizeof(text), "%s --", prefix);
        } else {
            snprintf(text, sizeof(text), "%s --", prefix);
        }
    } else {
        snprintf(text, sizeof(text), "%s %s", prefix, name);
    }
    lv_obj_t *label = lv_obj_get_child(btn, 0);
    set_label(label, text);
}

void climate_view_refresh(const climate_state_t *state, const climate_link_info_t *link)
{
    if (state == NULL || s_temp_left_label == NULL) {
        return;
    }
    bool dual = climate_settings_is_dual();
    bool ordinary = climate_settings_is_ordinary();
    char left[16];
    char right[16];
    char info[192];
    c10_text(left, sizeof(left), state->temp_left_c10, state->temp_left_known);
    c10_text(right, sizeof(right), state->temp_right_c10, state->temp_right_known);
    set_label(s_temp_left_label, left);
    set_label(s_temp_right_label, right);
    set_hidden(s_lbl_passenger, !dual);
    set_hidden(s_temp_right_label, !dual);
    set_hidden(objects.btn_temp_right_minus, !dual);
    set_hidden(objects.btn_temp_right_plus, !dual);
    set_hidden(s_sync_button, !dual);
    set_hidden(s_auto_button, ordinary);

    /* Cabin / outside / AQ / seats: TBM 0x535 / 0x53A / 0x5C4. */
    {
        char inside[16];
        char outside[16];
        char blow[32];
        char aqi[24];
        char seats[24];
        c10_text(inside, sizeof(inside), state->inside_c10, state->inside_known);
        c10_text(outside, sizeof(outside), state->outside_c10, state->outside_known);
        if (state->blow_known) {
            snprintf(blow, sizeof(blow), "%u", state->blow_direction);
        } else if (state->mode >= CLIMATE_MODE_FACE && state->mode <= CLIMATE_MODE_DEFROST) {
            snprintf(blow, sizeof(blow), "%s", s_mode_names[state->mode]);
        } else {
            snprintf(blow, sizeof(blow), "--");
        }
        if (state->aqi_in_known || state->aqi_out_known) {
            char in_txt[8];
            char out_txt[8];
            if (state->aqi_in_known) {
                snprintf(in_txt, sizeof(in_txt), "%u", state->aqi_in);
            } else {
                snprintf(in_txt, sizeof(in_txt), "--");
            }
            if (state->aqi_out_known) {
                snprintf(out_txt, sizeof(out_txt), "%u", state->aqi_out);
            } else {
                snprintf(out_txt, sizeof(out_txt), "--");
            }
            snprintf(aqi, sizeof(aqi), "%s/%s", in_txt, out_txt);
        } else {
            snprintf(aqi, sizeof(aqi), "--");
        }
        if (!state->seat_known) {
            snprintf(seats, sizeof(seats), "--");
        } else {
            char lb[4];
            char rb[4];
            const char *ls = seat_name(state->seat_left);
            const char *rs = seat_name(state->seat_right);
            if (ls == NULL) {
                snprintf(lb, sizeof(lb), "%u", state->seat_left);
                ls = lb;
            }
            if (rs == NULL) {
                snprintf(rb, sizeof(rb), "%u", state->seat_right);
                rs = rb;
            }
            snprintf(seats, sizeof(seats), "%s/%s", ls, rs);
        }
        snprintf(info, sizeof(info), "салон %s / улица %s   AQ %s   сид %s   обдув %s",
                 inside, outside, aqi, seats, blow);
        set_label(s_info_label, info);
    }

    for (int i = 0; i <= CLIMATE_FAN_MAX; i++) {
        set_checked(s_fan_buttons[i], state->fan_known && state->fan_speed == i);
    }
    set_checked(s_auto_button, state->fan_auto);
    set_checked(s_ac_button, state->ac_on);
    set_checked(s_sync_button, state->sync_on);
    set_checked(s_front_button, state->climate_on_known && state->climate_on);
    set_checked(s_recirc_button, state->recirc_on);
    set_checked(s_rear_button, state->rear_defrost);
    set_checked(s_ws_button, state->ws_heat_known && state->ws_heat_on);
    set_seat_btn(s_seat_fl, "ВЛ", state->seat_left, state->seat_known, false);
    set_seat_btn(s_seat_fr, "ВП", state->seat_right, state->seat_known, false);
    set_seat_btn(s_seat_rl, "ЗЛ", state->seat_rear_left, state->seat_rear_known, true);
    set_seat_btn(s_seat_rr, "ЗП", state->seat_rear_right, state->seat_rear_known, true);
    if (state->blow_known) {
        char blow_btn[24];
        snprintf(blow_btn, sizeof(blow_btn), "обдув %u", state->blow_direction);
        set_label(s_mode_label, blow_btn);
    } else if (state->mode >= CLIMATE_MODE_FACE && state->mode <= CLIMATE_MODE_DEFROST) {
        set_label(s_mode_label, s_mode_names[state->mode]);
    } else {
        set_label(s_mode_label, "обдув");
    }

    bool online = link != NULL && link->online;
    char badge[48];
    /* No frame counter here: it changes on every RX and forces an LVGL
     * invalidate → cache msync → RGB bounce underrun (picture shifts),
     * even when climate values are unchanged and the bus is only 1 Hz. */
    if (link == NULL || !link->can_mode) {
        snprintf(badge, sizeof(badge), "CAN выкл");
    } else if (online) {
        snprintf(badge, sizeof(badge), "CAN приём");
    } else if (link->frames > 0) {
        snprintf(badge, sizeof(badge), "CAN пауза");
    } else {
        snprintf(badge, sizeof(badge), "CAN ждёт");
    }
    set_label(s_badge, badge);
    static bool badge_online_valid = false;
    static bool badge_online = false;
    if (!badge_online_valid || badge_online != online) {
        lv_obj_set_style_text_color(s_badge, online ? lv_color_hex(0x3DDC97) : lv_color_hex(0xE8EEF5), 0);
        badge_online = online;
        badge_online_valid = true;
    }
    refresh_hu_clock(state);
    refresh_car(state, link);
}
