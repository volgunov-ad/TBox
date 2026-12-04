#include <stdbool.h>

#include "esp_err.h"
#include "esp_log.h"
#include "esp_random.h"

#include "driver/twai.h"
#include "esp_lvgl_port.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "lvgl.h"

#include "board_bsp.h"
#include "board_pins.h"
#include "can_link.h"
#include "can_map.h"
#include "climate_model.h"
#include "climate_view.h"
#include "companion_link.h"

static const char *TAG = "main";

static TaskHandle_t s_ui_task_handle = NULL;
static TaskHandle_t s_boot_done = NULL;
static esp_lcd_panel_handle_t s_panel = NULL;
static lv_display_t *s_disp = NULL;
static lv_display_flush_cb_t s_panel_flush;

/* app_main's stack is 3584 bytes. A direct-mode refresh does not fit there, and
 * a stack-canary panic reboots before esp_lcd_panel_init, so the RGB clock
 * never starts. Draw on this stack instead, then start the stream once. */
#define BOOT_DRAW_STACK_BYTES 16384

static void boot_draw_task(void *arg);

/* Used only while the RGB stream is stopped, so a refresh cannot wait for VSYNC. */
static void flush_ready_only(lv_display_t *drv, const lv_area_t *area, uint8_t *px_map)
{
    (void)area;
    (void)px_map;
    lv_display_flush_ready(drv);
}

/* Direct mode draws into a PSRAM framebuffer. Write the dirty rows back
 * before scanout reads them. A full-buffer sync on every label would
 * fight the bounce-buffer copy. */
static void flush_writeback(lv_display_t *drv, const lv_area_t *area, uint8_t *px_map)
{
    if (px_map != NULL && area != NULL && area->y2 >= area->y1) {
        const size_t stride = (size_t)BOARD_LCD_H_RES * (BOARD_LCD_RGB_BITS_PER_PIXEL / 8);
        uint8_t *start = px_map + (size_t)area->y1 * stride;
        const size_t bytes = (size_t)(area->y2 - area->y1 + 1) * stride;
        (void)board_bsp_sync_memory(start, bytes);
    }
    if (s_panel_flush != NULL) {
        s_panel_flush(drv, area, px_map);
    } else {
        lv_display_flush_ready(drv);
    }
}

static void on_model_changed(const climate_state_t *state)
{
    (void)state;
    if (s_ui_task_handle != NULL) {
        xTaskNotifyGive(s_ui_task_handle);
    }
}

static void refresh_ui(void)
{
    climate_state_t state;
    climate_link_info_t info = {
        .can_mode = CONFIG_CLIMATE_CAN_MODE,
        .sim_enabled = CONFIG_CLIMATE_UI_SIM,
    };
    if (CONFIG_CLIMATE_CAN_MODE) {
        can_link_stats_t stats;
        can_link_get_stats(&stats);
        info.online = stats.online;
        info.frames = stats.frames;
        info.dropped = stats.dropped;
        info.errors = stats.errors;
    }
    info.seen = can_map_seen_count();
    climate_model_get(&state);
    climate_view_refresh(&state, &info);
}

static void ui_task(void *arg)
{
    (void)arg;
    TickType_t last = 0;
    for (;;) {
        ulTaskNotifyTake(pdTRUE, pdMS_TO_TICKS(400));
        while (ulTaskNotifyTake(pdTRUE, 0) > 0) {
        }
        TickType_t now = xTaskGetTickCount();
        if (last != 0 && (TickType_t)(now - last) < pdMS_TO_TICKS(80)) {
            vTaskDelay(pdMS_TO_TICKS(80) - (now - last));
        }
        last = xTaskGetTickCount();
        lvgl_port_lock(0);
        refresh_ui();
        lvgl_port_unlock();
    }
}

static void can_proc_task(void *arg)
{
    (void)arg;
    twai_message_t msg;
    for (;;) {
        if (can_link_pop(&msg, 500)) {
            can_map_apply(msg.identifier, msg.extd, msg.data, msg.data_length_code);
        }
    }
}

static void sim_task(void *arg)
{
    (void)arg;
    uint32_t tick = 0;
    for (;;) {
        vTaskDelay(pdMS_TO_TICKS(2000));
        can_link_stats_t stats;
        can_link_get_stats(&stats);
        if (stats.online) {
            ESP_LOGI(TAG, "CAN online, stopping sim");
            vTaskDelete(NULL);
        }
        tick++;
        if (tick % 5 == 0) {
            int delta = (esp_random() & 1) ? CLIMATE_TEMP_STEP_C10 : -CLIMATE_TEMP_STEP_C10;
            climate_model_adjust_temp((esp_random() & 1) != 0, delta);
        }
        if (tick % 7 == 0) {
            climate_model_cycle_fan(1);
        }
        if (tick % 11 == 0) {
            climate_model_toggle_ac();
        }
        if (tick % 17 == 0) {
            climate_model_cycle_mode();
        }
    }
}

void app_main(void)
{
    climate_model_init();

    esp_lcd_panel_handle_t panel = NULL;
    esp_lcd_touch_handle_t touch = NULL;
    ESP_ERROR_CHECK(board_bsp_init(&panel, &touch));

    bool can_mode = CONFIG_CLIMATE_CAN_MODE;
    ESP_ERROR_CHECK(board_bsp_mux_set_can(can_mode));
    if (can_mode) {
        ESP_ERROR_CHECK(can_link_start());
    }

    const lvgl_port_cfg_t lvgl_cfg = ESP_LVGL_PORT_INIT_CONFIG();
    ESP_ERROR_CHECK(lvgl_port_init(&lvgl_cfg));

    /* Hold the LVGL lock across display registration so the task cannot flush
     * (and wait for VSYNC) before the offline flush is installed. */
    lvgl_port_lock(0);

    const lvgl_port_display_cfg_t disp_cfg = {
        .panel_handle = panel,
        .buffer_size = BOARD_LCD_H_RES * BOARD_LCD_V_RES,
        .double_buffer = false,
        .hres = BOARD_LCD_H_RES,
        .vres = BOARD_LCD_V_RES,
        .color_format = LV_COLOR_FORMAT_RGB565,
        .flags = {
            .buff_dma = false,
            .buff_spiram = false,
            .direct_mode = true,
        },
    };
    const lvgl_port_display_rgb_cfg_t rgb_cfg = {
        .flags = {
            .bb_mode = false,
            .avoid_tearing = true,
        },
    };
    lv_display_t *disp = lvgl_port_add_disp_rgb(&disp_cfg, &rgb_cfg);
    if (disp == NULL) {
        lvgl_port_unlock();
        ESP_LOGE(TAG, "LVGL display registration failed");
        ESP_ERROR_CHECK(board_bsp_panel_start(panel));
        return;
    }
    s_panel_flush = lv_display_get_flush_cb(disp);
    /* Keep the lvgl_port flush (it blocks until VSYNC) out until the stream
     * is running. Direct mode still paints into the RGB framebuffers. */
    lv_display_set_flush_cb(disp, flush_ready_only);

    const lvgl_port_touch_cfg_t touch_cfg = {
        .disp = disp,
        .handle = touch,
    };
    lv_indev_t *indev = lvgl_port_add_touch(&touch_cfg);
    if (indev == NULL) {
        lvgl_port_unlock();
        ESP_LOGE(TAG, "LVGL touch registration failed");
        ESP_ERROR_CHECK(board_bsp_panel_start(panel));
        return;
    }

    climate_view_create(lv_screen_active());
    refresh_ui();
    s_panel = panel;
    s_disp = disp;
    s_boot_done = xTaskGetCurrentTaskHandle();
    if (xTaskCreate(boot_draw_task, "bootdraw", BOOT_DRAW_STACK_BYTES, NULL, 5, NULL) != pdPASS) {
        ESP_LOGE(TAG, "boot draw task create failed");
        ESP_ERROR_CHECK(board_bsp_panel_start(panel));
        lv_display_set_flush_cb(disp, flush_writeback);
        lvgl_port_unlock();
    } else {
        /* Release the lock only after bootdraw exists, so that task draws
         * and calls esp_lcd_panel_init once before any VSYNC flush can run. */
        lvgl_port_unlock();
        ulTaskNotifyTake(pdTRUE, portMAX_DELAY);
    }

    if (xTaskCreate(ui_task, "ui", 8192, NULL, 3, &s_ui_task_handle) != pdPASS) {
        ESP_LOGE(TAG, "ui task create failed");
        return;
    }
    climate_model_set_change_cb(on_model_changed);

    if (can_mode && xTaskCreate(can_proc_task, "canproc", 4096, NULL, 3, NULL) != pdPASS) {
        ESP_LOGE(TAG, "canproc task create failed");
    }
    if (CONFIG_CLIMATE_UI_SIM && xTaskCreate(sim_task, "sim", 4096, NULL, 2, NULL) != pdPASS) {
        ESP_LOGE(TAG, "sim task create failed");
    }

    companion_link_start(can_mode, CONFIG_CLIMATE_CAN_BAUD);
}

static void start_stream_on_finished_frames(void)
{
    /* flush_ready_only is still installed, so these refreshes write the
     * framebuffers and return. They must not call the lvgl_port flush: that
     * waits forever for VSYNC, and VSYNC does not exist until panel init. */
    climate_view_warm_screens(s_disp);
    ESP_ERROR_CHECK(board_bsp_sync_framebuffers(s_panel));
    ESP_ERROR_CHECK(board_bsp_panel_start(s_panel));
    lv_display_set_flush_cb(s_disp, flush_writeback);
}

static void boot_draw_task(void *arg)
{
    (void)arg;
    lvgl_port_lock(0);
    start_stream_on_finished_frames();
    lvgl_port_unlock();
    xTaskNotifyGive(s_boot_done);
    vTaskDelete(NULL);
}
