#ifndef EEZ_LVGL_UI_SCREENS_H
#define EEZ_LVGL_UI_SCREENS_H

#include "lvgl.h"

#ifdef __cplusplus
extern "C" {
#endif

enum ScreensEnum {
    _SCREEN_ID_FIRST = 1,
    SCREEN_ID_CLIMATE = 1,
    SCREEN_ID_VEHICLE = 2,
    _SCREEN_ID_LAST = 2
};

typedef struct _objects_t {
    lv_obj_t *climate;
    lv_obj_t *vehicle;
    lv_obj_t *badge;
    lv_obj_t *btn_show_vehicle;
    lv_obj_t *temp_left;
    lv_obj_t *btn_temp_left_minus;
    lv_obj_t *btn_temp_left_plus;
    lv_obj_t *temp_right;
    lv_obj_t *btn_temp_right_minus;
    lv_obj_t *btn_temp_right_plus;
    lv_obj_t *info;
    lv_obj_t *fan_0;
    lv_obj_t *fan_1;
    lv_obj_t *fan_2;
    lv_obj_t *fan_3;
    lv_obj_t *fan_4;
    lv_obj_t *fan_5;
    lv_obj_t *fan_6;
    lv_obj_t *fan_7;
    lv_obj_t *auto_btn;
    lv_obj_t *ac_btn;
    lv_obj_t *sync_btn;
    lv_obj_t *mode_btn;
    lv_obj_t *mode_label;
    lv_obj_t *recirc_btn;
    lv_obj_t *rear_btn;
    lv_obj_t *btn_show_climate;
    lv_obj_t *car_spd;
    lv_obj_t *car_acc;
    lv_obj_t *car_rpm;
    lv_obj_t *car_cool;
    lv_obj_t *car_fuel;
    lv_obj_t *car_range;
    lv_obj_t *car_volt;
    lv_obj_t *car_odo;
    lv_obj_t *car_cons;
    lv_obj_t *car_gear;
    lv_obj_t *car_drv;
    lv_obj_t *car_prep;
    lv_obj_t *car_oil;
    lv_obj_t *car_cruise;
    lv_obj_t *car_serv;
    lv_obj_t *car_force;
    lv_obj_t *car_steer;
    lv_obj_t *car_tire;
    lv_obj_t *car_bar_f;
    lv_obj_t *car_bar_r;
    lv_obj_t *car_wheel;
    lv_obj_t *car_esp;
    lv_obj_t *car_turn;
    lv_obj_t *car_door;
    lv_obj_t *car_epb;
    lv_obj_t *car_act;
    lv_obj_t *car_pedal;
    lv_obj_t *car_atmo;
    lv_obj_t *car_seat;
    lv_obj_t *car_win;
    lv_obj_t *car_echo;
    lv_obj_t *car_bus;
    lv_obj_t *car_ids;
} objects_t;

extern objects_t objects;

void create_screen_climate(void);
void tick_screen_climate(void);
void create_screen_vehicle(void);
void tick_screen_vehicle(void);

void tick_screen(int screen_index);
void create_screens(void);

#ifdef __cplusplus
}
#endif

#endif /*EEZ_LVGL_UI_SCREENS_H*/
