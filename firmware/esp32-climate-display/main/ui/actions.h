#ifndef EEZ_LVGL_UI_ACTIONS_H
#define EEZ_LVGL_UI_ACTIONS_H

#include "lvgl.h"

#ifdef __cplusplus
extern "C" {
#endif

extern void action_show_vehicle(lv_event_t *e);
extern void action_show_climate(lv_event_t *e);
extern void action_temp_left_minus(lv_event_t *e);
extern void action_temp_left_plus(lv_event_t *e);
extern void action_temp_right_minus(lv_event_t *e);
extern void action_temp_right_plus(lv_event_t *e);
extern void action_fan(lv_event_t *e);
extern void action_auto(lv_event_t *e);
extern void action_ac(lv_event_t *e);
extern void action_sync(lv_event_t *e);
extern void action_mode(lv_event_t *e);
extern void action_recirc(lv_event_t *e);
extern void action_rear(lv_event_t *e);
extern void action_can_log_toggle(lv_event_t *e);

#ifdef __cplusplus
}
#endif

#endif /*EEZ_LVGL_UI_ACTIONS_H*/
