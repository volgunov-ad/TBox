/* EEZ Studio build output for eez/climate-display.eez-project.
 * Build in Studio overwrites this file. Button logic stays in climate_view.c.
 * 0.2.22+: settings screen + seats/FrontOFF/ws heat — keep EEZ in sync manually. */
#include "screens.h"
#include "images.h"
#include "fonts.h"
#include "actions.h"
#include "vars.h"
#include "styles.h"
#include "ui.h"

objects_t objects;

static void event_handler_cb_btn_show_vehicle(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_show_vehicle(e);
    }
}

static void event_handler_cb_btn_show_settings(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_show_settings(e);
    }
}

static void event_handler_cb_btn_temp_left_minus(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_temp_left_minus(e);
    }
}

static void event_handler_cb_btn_temp_left_plus(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_temp_left_plus(e);
    }
}

static void event_handler_cb_btn_temp_right_minus(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_temp_right_minus(e);
    }
}

static void event_handler_cb_btn_temp_right_plus(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_temp_right_plus(e);
    }
}

static void event_handler_cb_fan_0(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_1(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_2(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_3(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_4(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_5(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_6(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_fan_7(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_fan(e);
    }
}

static void event_handler_cb_auto_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_auto(e);
    }
}

static void event_handler_cb_sync_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_sync(e);
    }
}

static void event_handler_cb_ac_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_ac(e);
    }
}

static void event_handler_cb_front_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_front(e);
    }
}

static void event_handler_cb_mode_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_mode(e);
    }
}

static void event_handler_cb_recirc_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_recirc(e);
    }
}

static void event_handler_cb_rear_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_rear(e);
    }
}

static void event_handler_cb_ws_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_ws_heat(e);
    }
}

static void event_handler_cb_seat_fl_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_seat_fl(e);
    }
}

static void event_handler_cb_seat_fr_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_seat_fr(e);
    }
}

static void event_handler_cb_seat_rl_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_seat_rl(e);
    }
}

static void event_handler_cb_seat_rr_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_seat_rr(e);
    }
}

static void event_handler_cb_btn_show_climate(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_show_climate(e);
    }
}

static void event_handler_cb_btn_show_climate_from_settings(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_show_climate(e);
    }
}

static void event_handler_cb_btn_can_log(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_can_log_toggle(e);
    }
}

static void event_handler_cb_hvac_ordinary_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_hvac_ordinary(e);
    }
}

static void event_handler_cb_hvac_single_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_hvac_single(e);
    }
}

static void event_handler_cb_hvac_dual_btn(lv_event_t *e) {
    if (lv_event_get_code(e) == LV_EVENT_CLICKED) {
        action_hvac_dual(e);
    }
}


void create_screen_climate(void) {
    lv_obj_t *obj = lv_obj_create(0);
    objects.climate = obj;
    lv_obj_set_pos(obj, 0, 0);
    lv_obj_set_size(obj, 800, 480);
    lv_obj_set_scrollable(obj, false);
    lv_obj_set_style_bg_color(obj, lv_color_hex(0xff0e1116), LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_border_width(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_pad_all(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    {
        lv_obj_t *parent_obj = obj;

        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 12, 10);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Климат");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_24, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.badge = obj;
            lv_obj_set_pos(obj, 140, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "CAN ждёт");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.fw_version = obj;
            lv_obj_set_pos(obj, 250, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "0.2.22");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.hu_clock = obj;
            lv_obj_set_pos(obj, 330, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "");
            lv_obj_add_flag(obj, LV_OBJ_FLAG_HIDDEN);
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_show_settings = obj;
            lv_obj_set_pos(obj, 500, 6);
            lv_obj_set_size(obj, 130, 40);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_show_settings, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Настройки");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_show_vehicle = obj;
            lv_obj_set_pos(obj, 648, 6);
            lv_obj_set_size(obj, 140, 40);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_show_vehicle, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Машина");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.lbl_driver = obj;
            lv_obj_set_pos(obj, 12, 56);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Водитель");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.temp_left = obj;
            lv_obj_set_pos(obj, 108, 92);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "22.0");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_48, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_temp_left_minus = obj;
            lv_obj_set_pos(obj, 12, 84);
            lv_obj_set_size(obj, 76, 70);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_temp_left_minus, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "-");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_32, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_temp_left_plus = obj;
            lv_obj_set_pos(obj, 252, 84);
            lv_obj_set_size(obj, 76, 70);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_temp_left_plus, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "+");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_32, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.lbl_passenger = obj;
            lv_obj_set_pos(obj, 420, 56);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Пассажир");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.temp_right = obj;
            lv_obj_set_pos(obj, 516, 92);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "22.0");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_48, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_temp_right_minus = obj;
            lv_obj_set_pos(obj, 420, 84);
            lv_obj_set_size(obj, 76, 70);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_temp_right_minus, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "-");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_32, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_temp_right_plus = obj;
            lv_obj_set_pos(obj, 700, 84);
            lv_obj_set_size(obj, 76, 70);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_temp_right_plus, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "+");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_32, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.info = obj;
            lv_obj_set_pos(obj, 12, 168);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "салон --   улица --   воздух --   обдув --");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 12, 200);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "вентилятор");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_0 = obj;
            lv_obj_set_pos(obj, 16, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_0, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "0");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_1 = obj;
            lv_obj_set_pos(obj, 74, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_1, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "1");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_2 = obj;
            lv_obj_set_pos(obj, 132, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_2, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "2");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_3 = obj;
            lv_obj_set_pos(obj, 190, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_3, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "3");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_4 = obj;
            lv_obj_set_pos(obj, 248, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_4, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "4");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_5 = obj;
            lv_obj_set_pos(obj, 306, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_5, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "5");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_6 = obj;
            lv_obj_set_pos(obj, 364, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_6, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "6");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.fan_7 = obj;
            lv_obj_set_pos(obj, 422, 228);
            lv_obj_set_size(obj, 52, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_fan_7, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "7");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.auto_btn = obj;
            lv_obj_set_pos(obj, 486, 228);
            lv_obj_set_size(obj, 100, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_auto_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "авто");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.sync_btn = obj;
            lv_obj_set_pos(obj, 598, 228);
            lv_obj_set_size(obj, 100, 56);
            lv_obj_add_event_cb(obj, event_handler_cb_sync_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "SYNC");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.seat_fl_btn = obj;
            lv_obj_set_pos(obj, 16, 300);
            lv_obj_set_size(obj, 180, 52);
            lv_obj_add_event_cb(obj, event_handler_cb_seat_fl_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "сид ВЛ");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.seat_fr_btn = obj;
            lv_obj_set_pos(obj, 210, 300);
            lv_obj_set_size(obj, 180, 52);
            lv_obj_add_event_cb(obj, event_handler_cb_seat_fr_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "сид ВП");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.seat_rl_btn = obj;
            lv_obj_set_pos(obj, 404, 300);
            lv_obj_set_size(obj, 180, 52);
            lv_obj_add_event_cb(obj, event_handler_cb_seat_rl_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "сид ЗЛ");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.seat_rr_btn = obj;
            lv_obj_set_pos(obj, 598, 300);
            lv_obj_set_size(obj, 180, 52);
            lv_obj_add_event_cb(obj, event_handler_cb_seat_rr_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "сид ЗП");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.ac_btn = obj;
            lv_obj_set_pos(obj, 16, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_ac_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "А/С");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.front_btn = obj;
            lv_obj_set_pos(obj, 148, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_front_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "климат");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.mode_btn = obj;
            lv_obj_set_pos(obj, 280, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_mode_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    objects.mode_label = obj;
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "лицо/ноги");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.recirc_btn = obj;
            lv_obj_set_pos(obj, 412, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_recirc_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "рецирк");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.rear_btn = obj;
            lv_obj_set_pos(obj, 544, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_rear_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "заднее");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.ws_btn = obj;
            lv_obj_set_pos(obj, 676, 368);
            lv_obj_set_size(obj, 120, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_ws_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "лобовое");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
    }
}


void create_screen_vehicle(void) {
    lv_obj_t *obj = lv_obj_create(0);
    objects.vehicle = obj;
    lv_obj_set_pos(obj, 0, 0);
    lv_obj_set_size(obj, 800, 480);
    lv_obj_set_scrollable(obj, false);
    lv_obj_set_style_bg_color(obj, lv_color_hex(0xff0e1116), LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_border_width(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_pad_all(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    {
        lv_obj_t *parent_obj = obj;

        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 12, 10);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Машина");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_24, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.fw_version_v = obj;
            lv_obj_set_pos(obj, 160, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "0.2.22");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.hu_clock_v = obj;
            lv_obj_set_pos(obj, 250, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "");
            lv_obj_add_flag(obj, LV_OBJ_FLAG_HIDDEN);
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_show_climate = obj;
            lv_obj_set_pos(obj, 648, 6);
            lv_obj_set_size(obj, 140, 40);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_show_climate, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Климат");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_spd = obj;
            lv_obj_set_pos(obj, 16, 52);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_acc = obj;
            lv_obj_set_pos(obj, 16, 75);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_rpm = obj;
            lv_obj_set_pos(obj, 16, 98);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_cool = obj;
            lv_obj_set_pos(obj, 16, 121);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_fuel = obj;
            lv_obj_set_pos(obj, 16, 144);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_range = obj;
            lv_obj_set_pos(obj, 16, 167);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_odo = obj;
            lv_obj_set_pos(obj, 16, 190);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_cons = obj;
            lv_obj_set_pos(obj, 16, 213);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_gear = obj;
            lv_obj_set_pos(obj, 16, 236);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_drv = obj;
            lv_obj_set_pos(obj, 16, 259);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_prep = obj;
            lv_obj_set_pos(obj, 16, 282);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_cruise = obj;
            lv_obj_set_pos(obj, 16, 305);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_steer = obj;
            lv_obj_set_pos(obj, 16, 328);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_tire = obj;
            lv_obj_set_pos(obj, 408, 52);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_bar_f = obj;
            lv_obj_set_pos(obj, 408, 75);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_bar_r = obj;
            lv_obj_set_pos(obj, 408, 98);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_turn = obj;
            lv_obj_set_pos(obj, 408, 121);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_door = obj;
            lv_obj_set_pos(obj, 408, 144);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_act = obj;
            lv_obj_set_pos(obj, 408, 167);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_pedal = obj;
            lv_obj_set_pos(obj, 408, 190);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_atmo = obj;
            lv_obj_set_pos(obj, 408, 213);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_seat = obj;
            lv_obj_set_pos(obj, 408, 236);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_bus = obj;
            lv_obj_set_pos(obj, 408, 259);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.car_ids = obj;
            lv_obj_set_pos(obj, 408, 282);
            lv_obj_set_size(obj, 370, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "--");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
    }
}


void create_screen_settings(void) {
    lv_obj_t *obj = lv_obj_create(0);
    objects.settings = obj;
    lv_obj_set_pos(obj, 0, 0);
    lv_obj_set_size(obj, 800, 480);
    lv_obj_set_scrollable(obj, false);
    lv_obj_set_style_bg_color(obj, lv_color_hex(0xff0e1116), LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_border_width(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    lv_obj_set_style_pad_all(obj, 0, LV_PART_MAIN | LV_STATE_DEFAULT);
    {
        lv_obj_t *parent_obj = obj;

        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 12, 10);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Настройки");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_24, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.fw_version_s = obj;
            lv_obj_set_pos(obj, 200, 16);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "0.2.22");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_show_climate_from_settings = obj;
            lv_obj_set_pos(obj, 648, 6);
            lv_obj_set_size(obj, 140, 40);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_show_climate_from_settings, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Климат");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 16, 70);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Запись CAN");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.btn_can_log = obj;
            lv_obj_set_pos(obj, 16, 110);
            lv_obj_set_size(obj, 260, 64);
            lv_obj_add_event_cb(obj, event_handler_cb_btn_can_log, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Запись CAN");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            objects.can_log_status = obj;
            lv_obj_set_pos(obj, 296, 128);
            lv_obj_set_size(obj, 480, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "лог выкл");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 16, 200);
            lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Тип климата");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_20, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xffe8eef5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.hvac_ordinary_btn = obj;
            lv_obj_set_pos(obj, 16, 250);
            lv_obj_set_size(obj, 240, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_hvac_ordinary_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "Обычный АС");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.hvac_single_btn = obj;
            lv_obj_set_pos(obj, 280, 250);
            lv_obj_set_size(obj, 240, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_hvac_single_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "1-зона КК");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_button_create(parent_obj);
            objects.hvac_dual_btn = obj;
            lv_obj_set_pos(obj, 544, 250);
            lv_obj_set_size(obj, 240, 72);
            lv_obj_add_event_cb(obj, event_handler_cb_hvac_dual_btn, LV_EVENT_CLICKED, NULL);
            lv_obj_set_style_bg_color(obj, lv_color_hex(0x3DDC97), LV_PART_MAIN | LV_STATE_CHECKED);
            lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, LV_PART_MAIN | LV_STATE_CHECKED);
            {
                lv_obj_t *parent_obj = obj;
                {
                    lv_obj_t *obj = lv_label_create(parent_obj);
                    lv_obj_set_size(obj, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
                    lv_obj_set_style_align(obj, LV_ALIGN_CENTER, LV_PART_MAIN | LV_STATE_DEFAULT);
                    lv_label_set_text(obj, "2-зона КК");
                    lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
                }
            }
        }
        {
            lv_obj_t *obj = lv_label_create(parent_obj);
            lv_obj_set_pos(obj, 16, 350);
            lv_obj_set_size(obj, 760, LV_SIZE_CONTENT);
            lv_label_set_text(obj, "Дефолт: двухзонный КК. Сохраняется в NVS.");
            lv_obj_set_style_text_font(obj, &lv_font_montserrat_16, LV_PART_MAIN | LV_STATE_DEFAULT);
            lv_obj_set_style_text_color(obj, lv_color_hex(0xff8b95a5), LV_PART_MAIN | LV_STATE_DEFAULT);
        }
    }
}


void tick_screen_climate(void) {}
void tick_screen_vehicle(void) {}
void tick_screen_settings(void) {}

void tick_screen(int screen_index) {
    switch (screen_index) {
    case 0:
        tick_screen_climate();
        break;
    case 1:
        tick_screen_vehicle();
        break;
    case 2:
        tick_screen_settings();
        break;
    default:
        break;
    }
}

void create_screens(void) {
    create_screen_climate();
    create_screen_vehicle();
    create_screen_settings();
}
