#include "climate_view.h"

#include <stdarg.h>
#include <stdio.h>
#include <string.h>

#include "can_decode.h"
#include "can_map.h"
#include "ui/actions.h"
#include "ui/fonts.h"
#include "ui/ui.h"

#define CAR_COUNT 33

enum {
    CAR_SPD = 0,
    CAR_ACC,
    CAR_RPM,
    CAR_COOL,
    CAR_FUEL,
    CAR_RANGE,
    CAR_VOLT,
    CAR_ODO,
    CAR_CONS,
    CAR_GEAR,
    CAR_DRV,
    CAR_PREP,
    CAR_OIL,
    CAR_CRUISE,
    CAR_SERV,
    CAR_FORCE,
    CAR_STEER,
    CAR_TIRE,
    CAR_BAR_F,
    CAR_BAR_R,
    CAR_WHEEL,
    CAR_ESP,
    CAR_TURN,
    CAR_DOOR,
    CAR_EPB,
    CAR_ACT,
    CAR_PEDAL,
    CAR_ATMO,
    CAR_SEAT,
    CAR_WIN,
    CAR_ECHO,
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

static void c100_text(char *buf, size_t n, int16_t c100, bool known)
{
    if (!known) {
        snprintf(buf, n, "--");
        return;
    }
    int v = c100 < 0 ? -c100 : c100;
    snprintf(buf, n, "%s%d.%02d", c100 < 0 ? "-" : "", v / 100, v % 100);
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

static void push_controls(void)
{
    climate_state_t state;
    climate_model_get(&state);
    can_map_send_controls(&state);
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
    push_controls();
}

void action_temp_left_plus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(true, CLIMATE_TEMP_STEP_C10);
    push_controls();
}

void action_temp_right_minus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(false, -CLIMATE_TEMP_STEP_C10);
    push_controls();
}

void action_temp_right_plus(lv_event_t *e)
{
    (void)e;
    climate_model_adjust_temp(false, CLIMATE_TEMP_STEP_C10);
    push_controls();
}

void action_fan(lv_event_t *e)
{
    lv_obj_t *btn = lv_event_get_target(e);
    for (uint8_t i = 0; i <= CLIMATE_FAN_MAX; i++) {
        if (btn == s_fan_buttons[i]) {
            climate_model_set_fan(i);
            push_controls();
            return;
        }
    }
}

void action_auto(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_fan_auto();
    push_controls();
}

void action_ac(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_ac();
    push_controls();
}

void action_sync(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_sync();
    push_controls();
}

void action_recirc(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_recirc();
    push_controls();
}

void action_mode(lv_event_t *e)
{
    (void)e;
    climate_model_cycle_mode();
    push_controls();
}

void action_rear(lv_event_t *e)
{
    (void)e;
    climate_model_toggle_defrost(false);
    push_controls();
}

static void bind_objects(void)
{
    s_badge = objects.badge;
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
    s_car[CAR_VOLT] = objects.car_volt;
    s_car[CAR_ODO] = objects.car_odo;
    s_car[CAR_CONS] = objects.car_cons;
    s_car[CAR_GEAR] = objects.car_gear;
    s_car[CAR_DRV] = objects.car_drv;
    s_car[CAR_PREP] = objects.car_prep;
    s_car[CAR_OIL] = objects.car_oil;
    s_car[CAR_CRUISE] = objects.car_cruise;
    s_car[CAR_SERV] = objects.car_serv;
    s_car[CAR_FORCE] = objects.car_force;
    s_car[CAR_STEER] = objects.car_steer;
    s_car[CAR_TIRE] = objects.car_tire;
    s_car[CAR_BAR_F] = objects.car_bar_f;
    s_car[CAR_BAR_R] = objects.car_bar_r;
    s_car[CAR_WHEEL] = objects.car_wheel;
    s_car[CAR_ESP] = objects.car_esp;
    s_car[CAR_TURN] = objects.car_turn;
    s_car[CAR_DOOR] = objects.car_door;
    s_car[CAR_EPB] = objects.car_epb;
    s_car[CAR_ACT] = objects.car_act;
    s_car[CAR_PEDAL] = objects.car_pedal;
    s_car[CAR_ATMO] = objects.car_atmo;
    s_car[CAR_SEAT] = objects.car_seat;
    s_car[CAR_WIN] = objects.car_win;
    s_car[CAR_ECHO] = objects.car_echo;
    s_car[CAR_BUS] = objects.car_bus;
    s_car[CAR_IDS] = objects.car_ids;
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
    /* The panel is not scanning yet. Draw Vehicle once so its glyphs and
     * layout exist, then draw Climate into both framebuffers. */
    loadScreen(SCREEN_ID_VEHICLE);
    lv_obj_invalidate(objects.vehicle);
    lv_refr_now(disp);
    loadScreen(SCREEN_ID_CLIMATE);
    lv_obj_invalidate(objects.climate);
    lv_refr_now(disp);
    lv_obj_invalidate(objects.climate);
    lv_refr_now(disp);
}

static const char *gear_label(const char *code)
{
    if (strcmp(code, "N/A") == 0) {
        return "--";
    }
    return code;
}

static const char *drive_label(const char *code)
{
    if (strcmp(code, "ECO") == 0) {
        return "ЭКО";
    }
    if (strcmp(code, "NOR") == 0) {
        return "НОР";
    }
    if (strcmp(code, "SPT") == 0) {
        return "СПТ";
    }
    if (strcmp(code, "N/A") == 0) {
        return "--";
    }
    return code;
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

static const char *atmo_mode_name(uint8_t mode)
{
    switch (mode) {
    case 0:
        return "выкл";
    case 1:
        return "вкл";
    case 2:
        return "принуд";
    default:
        return "--";
    }
}

static void quad_c10(char *buf, size_t n, const int16_t *values, const bool *known, bool known_all)
{
    size_t used = 0;
    buf[0] = '\0';
    for (int i = 0; i < 4; i++) {
        char part[8];
        bool ok = known != NULL ? known[i] : known_all;
        c10_text(part, sizeof(part), values[i], ok);
        int wrote = snprintf(buf + used, n - used, "%s%s", i == 0 ? "" : " ", part);
        if (wrote < 0 || (size_t)wrote >= n - used) {
            return;
        }
        used += (size_t)wrote;
    }
}

static void refresh_car(const climate_state_t *state, const climate_link_info_t *link)
{
    char a[16];
    char b[16];
    char quad[48];

    c10_text(a, sizeof(a), state->speed_c10, state->speed_known);
    line(CAR_SPD, "скор %s", a);
    c10_text(a, sizeof(a), state->speed_acc_c10, state->speed_acc_known);
    line(CAR_ACC, "скор+ %s", a);
    if (state->rpm_known) {
        line(CAR_RPM, "об/мин %ld", (long)state->rpm);
    } else {
        line(CAR_RPM, "об/мин --");
    }
    c10_text(a, sizeof(a), state->cool_c10, state->cool_known);
    line(CAR_COOL, "охл %s", a);
    if (state->fuel_known) {
        line(CAR_FUEL, "топливо %u%%", state->fuel_pct);
    } else {
        line(CAR_FUEL, "топливо --");
    }
    if (state->range_known) {
        line(CAR_RANGE, "запас %u км", state->range_km);
    } else {
        line(CAR_RANGE, "запас --");
    }
    c10_text(a, sizeof(a), state->volt_c10, state->volt_known);
    line(CAR_VOLT, "акб %s", a);
    if (state->odo_known) {
        line(CAR_ODO, "пробег %lu км", (unsigned long)state->odo_km);
    } else {
        line(CAR_ODO, "пробег --");
    }
    c10_text(a, sizeof(a), state->cons_c10, state->cons_known);
    line(CAR_CONS, "л/100 %s", a);

    if (!state->gear_known) {
        line(CAR_GEAR, "кпп --");
        line(CAR_DRV, "режим --");
        line(CAR_PREP, "подгот --");
        line(CAR_OIL, "масло --");
    } else if (state->gear_current > 0) {
        line(CAR_GEAR, "кпп %s%u", gear_label(state->gear_mode), state->gear_current);
        line(CAR_DRV, "режим %s %s", drive_label(state->gear_drive), state->gear_work);
        line(CAR_PREP, "подгот %u%s", state->gear_prep, state->gear_change ? " *" : "");
        line(CAR_OIL, "масло %d°C", state->oil_c);
    } else {
        line(CAR_GEAR, "кпп %s", gear_label(state->gear_mode));
        line(CAR_DRV, "режим %s %s", drive_label(state->gear_drive), state->gear_work);
        line(CAR_PREP, "подгот %u%s", state->gear_prep, state->gear_change ? " *" : "");
        line(CAR_OIL, "масло %d°C", state->oil_c);
    }

    if (state->cruise_known) {
        line(CAR_CRUISE, "круиз %u", state->cruise_kmh);
    } else {
        line(CAR_CRUISE, "круиз --");
    }
    if (state->service_known) {
        line(CAR_SERV, "то %u км", state->service_km);
    } else {
        line(CAR_SERV, "то --");
    }
    if (state->brake_force_known) {
        line(CAR_FORCE, "торм %u", state->brake_force);
    } else {
        line(CAR_FORCE, "торм --");
    }
    c10_text(a, sizeof(a), state->steer_c10, state->steer_known);
    if (state->steer_spd_known) {
        line(CAR_STEER, "руль %s %d", a, (int)state->steer_spd);
    } else {
        line(CAR_STEER, "руль %s", a);
    }

    if (state->tire_t_known) {
        line(CAR_TIRE, "шина %d°C", state->tire_c);
    } else {
        line(CAR_TIRE, "шина --");
    }
    c100_text(a, sizeof(a), state->tire_p_c100[0], state->tire_p_known[0]);
    c100_text(b, sizeof(b), state->tire_p_c100[1], state->tire_p_known[1]);
    line(CAR_BAR_F, "пл %s пп %s", a, b);
    c100_text(a, sizeof(a), state->tire_p_c100[2], state->tire_p_known[2]);
    c100_text(b, sizeof(b), state->tire_p_c100[3], state->tire_p_known[3]);
    line(CAR_BAR_R, "зл %s зп %s", a, b);

    quad_c10(quad, sizeof(quad), state->wheel_c10, NULL, state->wheel_known);
    line(CAR_WHEEL, "колёса %s", quad);
    quad_c10(quad, sizeof(quad), state->esp_c10, state->esp_known, false);
    line(CAR_ESP, "ESP %s", quad);

    line(CAR_TURN, "поворот %s", state->turn_known ? turn_name(state->turn) : "--");
    if (!state->door_known) {
        line(CAR_DOOR, "дверь --");
    } else {
        line(CAR_DOOR, "дверь %s", state->door_open ? "откр" : "закр");
    }
    if (!state->epb_known) {
        line(CAR_EPB, "ручник --");
    } else {
        line(CAR_EPB, "ручник %s", state->epb_applied ? "вкл" : "выкл");
    }
    if (!state->epb_act_known) {
        line(CAR_ACT, "команда --");
    } else if (state->epb_act == 0x28) {
        line(CAR_ACT, "команда затяг");
    } else if (state->epb_act == 0x27) {
        line(CAR_ACT, "команда снят");
    } else {
        line(CAR_ACT, "команда ждёт");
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
            snprintf(mode, sizeof(mode), "%s", atmo_mode_name(state->atmo_mode));
        } else {
            snprintf(mode, sizeof(mode), "--");
        }
        if (state->atmo_bri_known) {
            snprintf(bri, sizeof(bri), "%u", (unsigned)(state->atmo_bri + 1));
        } else {
            snprintf(bri, sizeof(bri), "--");
        }
        if (state->atmo_color_known) {
            snprintf(color, sizeof(color), "%u", (unsigned)(state->atmo_color + 1));
        } else {
            snprintf(color, sizeof(color), "--");
        }
        line(CAR_ATMO, "свет %s %s/%s", mode, bri, color);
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
        line(CAR_WIN, "окна --");
    } else {
        line(CAR_WIN, "окна %s", state->win_locked ? "блок" : "своб");
    }
    c10_text(a, sizeof(a), state->steer_echo_c10, state->steer_echo_known);
    line(CAR_ECHO, "эхо %s", a);

    if (link == NULL) {
        line(CAR_BUS, "кадр --");
        line(CAR_IDS, "ид --");
    } else {
        line(CAR_BUS, "кадр %lu пот %lu ош %lu",
             (unsigned long)link->frames, (unsigned long)link->dropped, (unsigned long)link->errors);
        line(CAR_IDS, "ид %u", (unsigned)link->seen);
    }
}

void climate_view_refresh(const climate_state_t *state, const climate_link_info_t *link)
{
    if (state == NULL || s_temp_left_label == NULL) {
        return;
    }
    char left[16];
    char right[16];
    char inside[16];
    char outside[16];
    char info[192];
    c10_text(left, sizeof(left), state->temp_left_c10, state->temp_left_known);
    c10_text(right, sizeof(right), state->temp_right_c10, state->temp_right_known);
    set_label(s_temp_left_label, left);
    set_label(s_temp_right_label, right);

    c10_text(inside, sizeof(inside), state->inside_c10, state->inside_known);
    c10_text(outside, sizeof(outside), state->outside_c10, state->outside_known);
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
        snprintf(info, sizeof(info), "салон %s   улица %s   воздух %s   обдув %s", inside, outside, aqi, blow);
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
    if (link == NULL || !link->can_mode) {
        snprintf(badge, sizeof(badge), "CAN выкл");
    } else if (online) {
        snprintf(badge, sizeof(badge), "CAN приём %lu", (unsigned long)link->frames);
    } else if (link->frames > 0) {
        snprintf(badge, sizeof(badge), "CAN пауза %lu", (unsigned long)link->frames);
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
    refresh_car(state, link);
}
