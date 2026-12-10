#include "climate_view.h"

#include <stdarg.h>
#include <stdio.h>
#include <string.h>

#include "can_decode.h"
#include "can_map.h"
#include "companion_link.h"
#include "ui/actions.h"
#include "ui/fonts.h"
#include "ui/ui.h"

#if defined(ESP_PLATFORM)
#include "can_log.h"
#include "esp_timer.h"
#endif

#define CAR_COUNT 24

enum {
    CAR_SPD = 0,
    CAR_ACC,
    CAR_RPM,
    CAR_COOL,
    CAR_FUEL,
    CAR_RANGE,
    CAR_ODO,
    CAR_CONS,
    CAR_GEAR,
    CAR_DRV,
    CAR_PREP,
    CAR_CRUISE,
    CAR_STEER,
    CAR_TIRE,
    CAR_BAR_F,
    CAR_BAR_R,
    CAR_TURN,
    CAR_DOOR,
    CAR_ACT,
    CAR_PEDAL,
    CAR_ATMO,
    CAR_SEAT,
    CAR_BUS,
    CAR_IDS,
};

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
static lv_obj_t *s_recirc_button = NULL;
static lv_obj_t *s_rear_button = NULL;
static lv_obj_t *s_source_button = NULL;
static lv_obj_t *s_source_label = NULL;
static lv_obj_t *s_can_log_button = NULL;
static lv_obj_t *s_can_log_status = NULL;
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

void action_temp_left_minus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(true, -CLIMATE_TEMP_STEP_C10);
    push_control(IHU5_DELTA_TEMP_LEFT);
}

void action_temp_left_plus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(true, CLIMATE_TEMP_STEP_C10);
    push_control(IHU5_DELTA_TEMP_LEFT);
}

void action_temp_right_minus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(false, -CLIMATE_TEMP_STEP_C10);
    push_control(IHU5_DELTA_TEMP_RIGHT);
}

void action_temp_right_plus(lv_event_t *e)
{
    (void)e;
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
    climate_model_toggle_sync();
    push_control(IHU5_DELTA_SYNC);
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
    s_recirc_button = objects.recirc_btn;
    s_rear_button = objects.rear_btn;

    for (int i = 0; i <= CLIMATE_FAN_MAX; i++) {
        style_toggle(s_fan_buttons[i]);
    }
    style_toggle(s_auto_button);
    style_toggle(s_ac_button);
    style_toggle(s_sync_button);
    style_toggle(s_recirc_button);
    style_toggle(s_rear_button);
    wrap_button_label(s_mode_label != NULL ? lv_obj_get_parent(s_mode_label) : NULL);
    wrap_button_label(s_recirc_button);
    wrap_button_label(s_rear_button);

    s_car[CAR_SPD] = objects.car_spd;
    s_car[CAR_ACC] = objects.car_acc;
    s_car[CAR_RPM] = objects.car_rpm;
    s_car[CAR_COOL] = objects.car_cool;
    s_car[CAR_FUEL] = objects.car_fuel;
    s_car[CAR_RANGE] = objects.car_range;
    s_car[CAR_ODO] = objects.car_odo;
    s_car[CAR_CONS] = objects.car_cons;
    s_car[CAR_GEAR] = objects.car_gear;
    s_car[CAR_DRV] = objects.car_drv;
    s_car[CAR_PREP] = objects.car_prep;
    s_car[CAR_CRUISE] = objects.car_cruise;
    s_car[CAR_STEER] = objects.car_steer;
    s_car[CAR_TIRE] = objects.car_tire;
    s_car[CAR_BAR_F] = objects.car_bar_f;
    s_car[CAR_BAR_R] = objects.car_bar_r;
    s_car[CAR_TURN] = objects.car_turn;
    s_car[CAR_DOOR] = objects.car_door;
    s_car[CAR_ACT] = objects.car_act;
    s_car[CAR_PEDAL] = objects.car_pedal;
    s_car[CAR_ATMO] = objects.car_atmo;
    s_car[CAR_SEAT] = objects.car_seat;
    s_car[CAR_BUS] = objects.car_bus;
    s_car[CAR_IDS] = objects.car_ids;

    s_can_log_button = objects.btn_can_log;
    s_can_log_status = objects.can_log_status;
    style_toggle(s_can_log_button);
    wrap_button_label(s_can_log_button);
}

static void on_source(lv_event_t *e)
{
    (void)e;
    can_decode_read_setpoint(!can_decode_reading_setpoint());
}

static void add_source_button(void)
{
    if (objects.climate == NULL) {
        return;
    }
    lv_obj_t *btn = lv_button_create(objects.climate);
    s_source_button = btn;
    lv_obj_set_pos(btn, 470, 6);
    lv_obj_set_size(btn, 160, 40);
    lv_obj_add_event_cb(btn, on_source, LV_EVENT_CLICKED, NULL);
    style_toggle(btn);
    lv_obj_t *label = lv_label_create(btn);
    s_source_label = label;
    lv_obj_set_style_align(label, LV_ALIGN_CENTER, LV_PART_MAIN);
    lv_obj_set_style_text_font(label, &lv_font_montserrat_16, LV_PART_MAIN);
    lv_label_set_text(label, "статус");
    set_checked(btn, true);
}

void climate_view_create(lv_obj_t *parent)
{
    (void)parent;
    ui_init();
    bind_objects();
    add_source_button();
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

static void refresh_car(const climate_state_t *state, const climate_link_info_t *link)
{
    char a[16];

    /* Vehicle page: MCU raw / named units only (no TBox scales). */
    c10_text(a, sizeof(a), state->speed_c10, state->speed_known);
    line(CAR_SPD, "скор %s", a);
    if (state->speed_acc_known) {
        line(CAR_ACC, "VSO %d", (int)state->speed_acc_c10);
    } else {
        line(CAR_ACC, "VSO --");
    }
    if (state->rpm_known) {
        line(CAR_RPM, "об raw %ld", (long)state->rpm);
    } else {
        line(CAR_RPM, "об raw --");
    }
    if (state->cool_known) {
        line(CAR_COOL, "охл raw %d", (int)state->cool_c10);
    } else {
        line(CAR_COOL, "охл raw --");
    }
    if (state->fuel_known) {
        line(CAR_FUEL, "топливо raw %u", state->fuel_pct);
    } else {
        line(CAR_FUEL, "топливо --");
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
    if (state->cons_known) {
        line(CAR_CONS, "расход raw %d", (int)state->cons_c10);
    } else {
        line(CAR_CONS, "расход --");
    }

    if (!state->gear_known) {
        line(CAR_GEAR, "кпп --");
        line(CAR_DRV, "режим --");
        line(CAR_PREP, "цель --");
    } else {
        line(CAR_GEAR, "кпп raw %s", state->gear_mode);
        line(CAR_DRV, "режим raw %s", state->gear_drive);
        line(CAR_PREP, "цель raw %u", state->gear_prep);
    }

    if (state->cruise_known) {
        line(CAR_CRUISE, "круиз sts %u", state->cruise_kmh);
    } else {
        line(CAR_CRUISE, "круиз --");
    }
    if (state->steer_known) {
        if (state->steer_spd_known) {
            line(CAR_STEER, "руль raw %d %d", (int)state->steer_c10, (int)state->steer_spd);
        } else {
            line(CAR_STEER, "руль raw %d", (int)state->steer_c10);
        }
    } else {
        line(CAR_STEER, "руль --");
    }

    if (state->tire_t_known) {
        line(CAR_TIRE, "шина raw %d", state->tire_c);
    } else {
        line(CAR_TIRE, "шина --");
    }
    if (state->tire_p_known[0] || state->tire_p_known[1]) {
        line(CAR_BAR_F, "пл raw %d пп raw %d",
             state->tire_p_known[0] ? (int)state->tire_p_c100[0] : -1,
             state->tire_p_known[1] ? (int)state->tire_p_c100[1] : -1);
    } else {
        line(CAR_BAR_F, "пл -- пп --");
    }
    if (state->tire_p_known[2] || state->tire_p_known[3]) {
        line(CAR_BAR_R, "зл raw %d зп raw %d",
             state->tire_p_known[2] ? (int)state->tire_p_c100[2] : -1,
             state->tire_p_known[3] ? (int)state->tire_p_c100[3] : -1);
    } else {
        line(CAR_BAR_R, "зл -- зп --");
    }

    line(CAR_TURN, "поворот %s", state->turn_known ? turn_name(state->turn) : "--");
    if (!state->door_known) {
        line(CAR_DOOR, "дверь --");
    } else {
        line(CAR_DOOR, "дверь %s", state->door_open ? "откр" : "закр");
    }
    if (!state->epb_act_known) {
        line(CAR_ACT, "EPB lamp --");
    } else {
        line(CAR_ACT, "EPB lamp %u", state->epb_act);
    }
    if (!state->pedal_known) {
        line(CAR_PEDAL, "педаль --");
    } else {
        line(CAR_PEDAL, "педаль %s", state->pedal_pressed ? "наж" : "нет");
    }

    {
        char mode[16];
        char bri[8];
        char color[8];
        if (state->atmo_mode_known) {
            snprintf(mode, sizeof(mode), "%u", (unsigned)state->atmo_mode);
        } else {
            snprintf(mode, sizeof(mode), "--");
        }
        if (state->atmo_bri_known) {
            snprintf(bri, sizeof(bri), "%u", (unsigned)state->atmo_bri);
        } else {
            snprintf(bri, sizeof(bri), "--");
        }
        if (state->atmo_color_known) {
            snprintf(color, sizeof(color), "%u", (unsigned)state->atmo_color);
        } else {
            snprintf(color, sizeof(color), "--");
        }
        line(CAR_ATMO, "свет raw %s %s/%s", mode, bri, color);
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
}

void climate_view_refresh(const climate_state_t *state, const climate_link_info_t *link)
{
    if (state == NULL || s_temp_left_label == NULL) {
        return;
    }
    char left[16];
    char right[16];
    char outside[16];
    char info[192];
    c10_text(left, sizeof(left), state->temp_left_c10, state->temp_left_known);
    c10_text(right, sizeof(right), state->temp_right_c10, state->temp_right_known);
    set_label(s_temp_left_label, left);
    set_label(s_temp_right_label, right);

    /* Outside: CEM_IPM_3_ExternalTemperatureRaw. No cabin ambient in MCU RX. */
    if (state->outside_known) {
        snprintf(outside, sizeof(outside), "raw %d", (int)state->outside_c10);
    } else {
        snprintf(outside, sizeof(outside), "--");
    }
    {
        char blow[32];
        char aqi[24];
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
        snprintf(info, sizeof(info), "улица %s   PM %s   обдув %s", outside, aqi, blow);
        set_label(s_info_label, info);
    }

    for (int i = 0; i <= CLIMATE_FAN_MAX; i++) {
        set_checked(s_fan_buttons[i], state->fan_known && state->fan_speed == i);
    }
    set_checked(s_auto_button, state->fan_auto);
    set_checked(s_ac_button, state->ac_on);
    set_checked(s_sync_button, state->sync_on);
    set_checked(s_recirc_button, state->recirc_on);
    set_checked(s_rear_button, state->rear_defrost);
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
    set_label(s_source_label, can_decode_reading_setpoint() ? "кадр 52F" : "статус");
    set_checked(s_source_button, !can_decode_reading_setpoint());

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
