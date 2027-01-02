#include "climate_settings.h"

#if defined(ESP_PLATFORM)
#include "esp_log.h"
#include "nvs.h"
#include "nvs_flash.h"
static const char *TAG = "clim_set";
#define NVS_NS "climate"
#define NVS_KEY_HVAC "hvac"
#endif

static climate_hvac_type_t s_hvac = CLIMATE_HVAC_DUAL;
static bool s_ready = false;

static bool type_ok(climate_hvac_type_t type)
{
    return type == CLIMATE_HVAC_ORDINARY ||
           type == CLIMATE_HVAC_SINGLE ||
           type == CLIMATE_HVAC_DUAL;
}

void climate_settings_init(void)
{
    if (s_ready) {
        return;
    }
#if defined(ESP_PLATFORM)
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "nvs_flash_init: %s", esp_err_to_name(err));
        s_hvac = CLIMATE_HVAC_DUAL;
        s_ready = true;
        return;
    }

    nvs_handle_t h;
    if (nvs_open(NVS_NS, NVS_READONLY, &h) != ESP_OK) {
        s_hvac = CLIMATE_HVAC_DUAL;
        s_ready = true;
        ESP_LOGI(TAG, "hvac default dual (no nvs)");
        return;
    }
    uint8_t raw = (uint8_t)CLIMATE_HVAC_DUAL;
    err = nvs_get_u8(h, NVS_KEY_HVAC, &raw);
    nvs_close(h);
    if (err == ESP_OK && type_ok((climate_hvac_type_t)raw)) {
        s_hvac = (climate_hvac_type_t)raw;
    } else {
        s_hvac = CLIMATE_HVAC_DUAL;
    }
    ESP_LOGI(TAG, "hvac type=%u", (unsigned)s_hvac);
#endif
    s_ready = true;
}

climate_hvac_type_t climate_settings_hvac_type(void)
{
    return s_hvac;
}

bool climate_settings_set_hvac_type(climate_hvac_type_t type)
{
    if (!type_ok(type)) {
        return false;
    }
    s_hvac = type;
#if defined(ESP_PLATFORM)
    nvs_handle_t h;
    if (nvs_open(NVS_NS, NVS_READWRITE, &h) != ESP_OK) {
        ESP_LOGW(TAG, "nvs open failed; RAM only");
        return false;
    }
    esp_err_t err = nvs_set_u8(h, NVS_KEY_HVAC, (uint8_t)type);
    if (err == ESP_OK) {
        err = nvs_commit(h);
    }
    nvs_close(h);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "nvs save failed: %s", esp_err_to_name(err));
        return false;
    }
#endif
    return true;
}

bool climate_settings_is_dual(void)
{
    return s_hvac == CLIMATE_HVAC_DUAL;
}

bool climate_settings_is_ordinary(void)
{
    return s_hvac == CLIMATE_HVAC_ORDINARY;
}

bool climate_settings_uses_temp_knob(void)
{
    return s_hvac == CLIMATE_HVAC_ORDINARY || s_hvac == CLIMATE_HVAC_SINGLE;
}
