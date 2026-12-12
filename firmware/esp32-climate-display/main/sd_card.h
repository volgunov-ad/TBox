#pragma once

#include <stdbool.h>
#include <stdint.h>

#include "esp_err.h"

#define SD_CARD_MOUNT_POINT "/sdcard"

esp_err_t sd_card_mount(void);
esp_err_t sd_card_unmount(void);
bool sd_card_mounted(void);
esp_err_t sd_card_free_bytes(uint64_t *out_free, uint64_t *out_total);
