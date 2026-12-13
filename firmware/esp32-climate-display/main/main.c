#include <stdbool.h>

#include "esp_err.h"
#include "esp_log.h"

#include "driver/twai.h"
#include "esp_lvgl_port.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "lvgl.h"

#include "board_bsp.h"
#include "board_pins.h"
#include "can_link.h"
#include "can_log.h"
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

/* After the RGB stream is running, restore the stock esp_lvgl_port flush.
 * Do NOT wrap it with esp_cache_msync: bounce refill copies FB→DRAM through
 * DCache, so CPU-dirty pixels are already visible, and a flush-time C2M
 * fights the bounce EOF ISR on the 40 MHz PSRAM bus (screen shift). */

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
        /* Climate model notify wakes us; cap redraws at 4 Hz. A 1 s idle poll
         * picks up quiet vehicle telemetry and online/offline — not every CAN RX. */
        ulTaskNotifyTake(pdTRUE, pdMS_TO_TICKS(1000));
        while (ulTaskNotifyTake(pdTRUE, 0) > 0) {
        }
        TickType_t now = xTaskGetTickCount();
        if (last != 0 && (TickType_t)(now - last) < pdMS_TO_TICKS(250)) {
            vTaskDelay(pdMS_TO_TICKS(250) - (now - last));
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

void app_main(void)
{
    climate_model_init();

    esp_lcd_panel_handle_t panel = NULL;
    esp_lcd_touch_handle_t touch = NULL;
    ESP_ERROR_CHECK(board_bsp_init(&panel, &touch));

    bool can_mode = CONFIG_CLIMATE_CAN_MODE;
    /* Switch EXIO5 to CAN pins early, but do NOT start TWAI yet — RX task +
     * bus traffic during RGB warm/settle races bounce DMA (field: OK without
     * CAN, blink/shift with CAN). TWAI starts after backlight is on. */
    ESP_ERROR_CHECK(board_bsp_mux_set_can(can_mode));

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
            /* Panel uses bounce buffers — wait on bounce-frame-finish, not VSYNC. */
            .bb_mode = true,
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
        if (s_panel_flush != NULL) {
            lv_display_set_flush_cb(disp, s_panel_flush);
        }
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

    /* Unlike 0.2.6 (TWAI mid-settle + heavy redraw → stuck shift / dead touch),
     * start the bus only after FBs are warm, stream settled, and BL is on.
     * 0.2.15 still ghosted when the first CAN RX + LVGL wake hit ~1 s later —
     * give bounce more quiet time, then mute climate UI wakes for the burst. */
    if (can_mode) {
        vTaskDelay(pdMS_TO_TICKS(800));
        can_map_hold_ui_wakes(1500);
        can_link_hold_online(1500);
        ESP_ERROR_CHECK(can_link_start());
        ESP_ERROR_CHECK(can_log_init());
        if (xTaskCreate(can_proc_task, "canproc", 4096, NULL, 3, NULL) != pdPASS) {
            ESP_LOGE(TAG, "canproc task create failed");
        }
    }

    companion_link_start(can_mode, CONFIG_CLIMATE_CAN_BAUD);
}

static void start_stream_on_finished_frames(void)
{
    /* Backlight is forced off in board_bsp_init. Offline warm + mirror fills
     * both RGB FBs before scanout. One live flush stays in the dark so any
     * bounce underrun/recovery finishes before EXIO2 turns on (0.2.12 video:
     * blank blue early, then UI blink/shift at first light). */
    climate_view_warm_screens(s_disp);
    ESP_ERROR_CHECK(board_bsp_mirror_framebuffers(s_panel));
    ESP_ERROR_CHECK(board_bsp_panel_start(s_panel));
    if (s_panel_flush != NULL) {
        lv_display_set_flush_cb(s_disp, s_panel_flush);
    }
    /* Quiet bounce frames, then one tear-avoid flush still with BL off. */
    lvgl_port_unlock();
    vTaskDelay(pdMS_TO_TICKS(150));
    lvgl_port_lock(0);
    lv_obj_t *scr = lv_screen_active();
    if (scr != NULL) {
        lv_obj_invalidate(scr);
    }
    lv_refr_now(s_disp);
    lvgl_port_unlock();
    /* Let EOF recovery from that flush settle before the panel is visible. */
    vTaskDelay(pdMS_TO_TICKS(200));
    ESP_ERROR_CHECK(board_bsp_set_backlight(true));
    lvgl_port_lock(0);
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
