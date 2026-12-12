#pragma once

#include <stdbool.h>
#include <stddef.h>

#include "esp_err.h"
#include "esp_lcd_panel_ops.h"
#include "esp_lcd_touch.h"

esp_err_t board_bsp_init(esp_lcd_panel_handle_t *out_panel, esp_lcd_touch_handle_t *out_touch);

/* RGB scanout stays off until both framebuffers hold a finished frame. */
esp_err_t board_bsp_panel_start(esp_lcd_panel_handle_t panel);

/* Write one framebuffer, both panel framebuffers, or an arbitrary span from cache back to PSRAM. */
esp_err_t board_bsp_sync_framebuffer(void *fb);
esp_err_t board_bsp_sync_framebuffers(esp_lcd_panel_handle_t panel);
esp_err_t board_bsp_sync_memory(void *addr, size_t bytes);

/* Copy fb0 → fb1 so both RGB buffers hold the same finished frame (offline warm
 * draw with flush_ready_only never swaps, so only buf1/fb0 is painted). */
esp_err_t board_bsp_mirror_framebuffers(esp_lcd_panel_handle_t panel);

esp_err_t board_bsp_mux_set_can(bool can_mode);

/* EXIO2 backlight (high = on). Off until RGB FBs are ready hides boot flicker. */
esp_err_t board_bsp_set_backlight(bool on);

/* EXIO4 SD_CS: active low. Keeps backlight and USB/CAN mux unchanged. */
esp_err_t board_bsp_sd_select(bool select);
