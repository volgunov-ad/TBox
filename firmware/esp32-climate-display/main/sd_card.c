#include "sd_card.h"

#include "board_bsp.h"
#include "board_pins.h"

#include "driver/sdspi_host.h"
#include "driver/spi_common.h"
#include "esp_check.h"
#include "esp_log.h"
#include "esp_vfs_fat.h"
#include "sdmmc_cmd.h"

/* statvfs is not available in ESP-IDF/newlib; esp_vfs_fat_info provides free space. */

static const char *TAG = "sd_card";

static sdmmc_card_t *s_card = NULL;
static bool s_bus_ready = false;
static spi_host_device_t s_spi_host = SPI2_HOST;

esp_err_t sd_card_mount(void)
{
    if (s_card != NULL) {
        return ESP_OK;
    }

    ESP_RETURN_ON_ERROR(board_bsp_sd_select(true), TAG, "SD_CS");

    sdmmc_host_t host = SDSPI_HOST_DEFAULT();
    s_spi_host = host.slot;
    spi_bus_config_t bus_cfg = {
        .mosi_io_num = BOARD_SD_MOSI,
        .miso_io_num = BOARD_SD_MISO,
        .sclk_io_num = BOARD_SD_SCK,
        .quadwp_io_num = -1,
        .quadhd_io_num = -1,
        .max_transfer_sz = 4000,
    };

    esp_err_t err = spi_bus_initialize(host.slot, &bus_cfg, SDSPI_DEFAULT_DMA);
    if (err == ESP_ERR_INVALID_STATE) {
        /* Bus already up from a previous mount attempt. */
        err = ESP_OK;
    }
    if (err != ESP_OK) {
        board_bsp_sd_select(false);
        ESP_RETURN_ON_ERROR(err, TAG, "SPI bus");
    }
    s_bus_ready = true;

    sdspi_device_config_t slot_cfg = SDSPI_DEVICE_CONFIG_DEFAULT();
    /* CS is CH422G EXIO4, already driven low by board_bsp_sd_select. */
    slot_cfg.gpio_cs = GPIO_NUM_NC;
    slot_cfg.host_id = host.slot;

    const esp_vfs_fat_sdmmc_mount_config_t mount_cfg = {
        .format_if_mount_failed = false,
        .max_files = 8,
        .allocation_unit_size = 16 * 1024,
    };

    err = esp_vfs_fat_sdspi_mount(SD_CARD_MOUNT_POINT, &host, &slot_cfg, &mount_cfg, &s_card);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "mount failed: %s", esp_err_to_name(err));
        board_bsp_sd_select(false);
        if (s_bus_ready) {
            spi_bus_free(s_spi_host);
            s_bus_ready = false;
        }
        s_card = NULL;
        return err;
    }

    ESP_LOGI(TAG, "mounted at %s", SD_CARD_MOUNT_POINT);
    return ESP_OK;
}

esp_err_t sd_card_unmount(void)
{
    if (s_card == NULL) {
        board_bsp_sd_select(false);
        return ESP_OK;
    }

    esp_err_t err = esp_vfs_fat_sdcard_unmount(SD_CARD_MOUNT_POINT, s_card);
    s_card = NULL;
    if (s_bus_ready) {
        spi_bus_free(s_spi_host);
        s_bus_ready = false;
    }
    board_bsp_sd_select(false);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "unmount failed: %s", esp_err_to_name(err));
    }
    return err;
}

bool sd_card_mounted(void)
{
    return s_card != NULL;
}

esp_err_t sd_card_free_bytes(uint64_t *out_free, uint64_t *out_total)
{
    if (!sd_card_mounted()) {
        return ESP_ERR_INVALID_STATE;
    }
    uint64_t total = 0;
    uint64_t free_b = 0;
    esp_err_t info_err = esp_vfs_fat_info(SD_CARD_MOUNT_POINT, &total, &free_b);
    if (info_err != ESP_OK) {
        return info_err;
    }
    if (out_total != NULL) {
        *out_total = total;
    }
    if (out_free != NULL) {
        *out_free = free_b;
    }
    return ESP_OK;
}
