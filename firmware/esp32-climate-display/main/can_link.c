#include "can_link.h"
#include "board_pins.h"
#include "can_decode.h"
#include "can_log.h"

#include "driver/twai.h"
#include "esp_check.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "freertos/task.h"

static const char *TAG = "can_link";

#define CAN_LINK_ONLINE_WINDOW_US (2 * 1000 * 1000)

static QueueHandle_t s_rx_queue = NULL;
static volatile uint32_t s_frames = 0;
static volatile uint32_t s_dropped = 0;
static volatile uint32_t s_errors = 0;
static volatile int64_t s_last_rx_us = 0;
static int64_t s_last_log_us = 0;
static uint32_t s_last_log_frames = 0;
static int64_t s_online_hold_until_us = 0;

static const twai_timing_config_t s_timing_250k = TWAI_TIMING_CONFIG_250KBITS();
static const twai_timing_config_t s_timing_500k = TWAI_TIMING_CONFIG_500KBITS();
static const twai_timing_config_t s_timing_800k = TWAI_TIMING_CONFIG_800KBITS();
static const twai_timing_config_t s_timing_1m = TWAI_TIMING_CONFIG_1MBITS();

static const twai_timing_config_t *timing_by_baud(uint32_t baud)
{
    switch (baud) {
    case 250000:
        return &s_timing_250k;
    case 800000:
        return &s_timing_800k;
    case 1000000:
        return &s_timing_1m;
    case 500000:
    default:
        return &s_timing_500k;
    }
}

static void can_link_service_alerts(void);

static void can_rx_task(void *arg)
{
    (void)arg;
    twai_message_t msg;
    for (;;) {
        esp_err_t err = twai_receive(&msg, pdMS_TO_TICKS(200));
        if (err == ESP_OK) {
            s_frames++;
            s_last_rx_us = esp_timer_get_time();
            can_log_on_frame(&msg);
            /* ACCEPT_ALL hits the whole vehicle bus. Only enqueue IDs the
             * UI knows: otherwise canproc + LVGL redraw flood the bounce
             * buffer DMA and the RGB picture shifts under load. */
            if (!msg.extd && can_decode_known(msg.identifier)) {
                if (s_rx_queue != NULL && xQueueSend(s_rx_queue, &msg, 0) != pdTRUE) {
                    s_dropped++;
                }
            }
            if (s_last_rx_us - s_last_log_us >= 5 * 1000 * 1000 && s_frames != s_last_log_frames) {
                s_last_log_us = s_last_rx_us;
                s_last_log_frames = s_frames;
                ESP_LOGI(TAG, "CAN data RX %lu drop %lu err %lu",
                         (unsigned long)s_frames, (unsigned long)s_dropped, (unsigned long)s_errors);
            }
        } else if (err != ESP_ERR_TIMEOUT && err != ESP_ERR_INVALID_STATE) {
            s_errors++;
        }
        can_link_service_alerts();
    }
}

static void can_link_service_alerts(void)
{
    uint32_t alerts = 0;
    if (twai_read_alerts(&alerts, 0) != ESP_OK || alerts == 0) {
        return;
    }
    if ((alerts & TWAI_ALERT_BUS_OFF) != 0) {
        s_errors++;
        ESP_LOGW(TAG, "TWAI bus-off, recovery");
        twai_initiate_recovery();
    }
    if ((alerts & TWAI_ALERT_BUS_RECOVERED) != 0) {
        ESP_LOGI(TAG, "TWAI bus recovered");
        twai_start();
    }
}

esp_err_t can_link_start(void)
{
    if (s_rx_queue != NULL) {
        return ESP_OK;
    }
    twai_general_config_t general_cfg = TWAI_GENERAL_CONFIG_DEFAULT(BOARD_CAN_TX, BOARD_CAN_RX, TWAI_MODE_NORMAL);
    general_cfg.rx_queue_len = 64;
    const twai_timing_config_t *timing_cfg = timing_by_baud(CONFIG_CLIMATE_CAN_BAUD);
    const twai_filter_config_t filter_cfg = TWAI_FILTER_CONFIG_ACCEPT_ALL();
    ESP_RETURN_ON_ERROR(twai_driver_install(&general_cfg, timing_cfg, &filter_cfg), TAG, "TWAI install failed");
    ESP_RETURN_ON_ERROR(twai_start(), TAG, "TWAI start failed");
    ESP_RETURN_ON_ERROR(
        twai_reconfigure_alerts(TWAI_ALERT_BUS_OFF | TWAI_ALERT_BUS_RECOVERED, NULL),
        TAG, "TWAI alerts failed");
    ESP_LOGI(TAG, "TWAI TX GPIO%d RX GPIO%d %lu bit/s",
             (int)BOARD_CAN_TX, (int)BOARD_CAN_RX, (unsigned long)CONFIG_CLIMATE_CAN_BAUD);
    s_rx_queue = xQueueCreate(64, sizeof(twai_message_t));
    if (s_rx_queue == NULL) {
        return ESP_ERR_NO_MEM;
    }
    /* Below esp_lvgl_port (prio 4) so first-bus RX cannot starve bounce flush. */
    if (xTaskCreate(can_rx_task, "canrx", 4096, NULL, 2, NULL) != pdPASS) {
        return ESP_ERR_NO_MEM;
    }
    return ESP_OK;
}

esp_err_t can_link_send(uint32_t id, const uint8_t *data, uint8_t dlc)
{
    if (s_rx_queue == NULL || data == NULL || dlc == 0 || dlc > 8) {
        return ESP_ERR_INVALID_STATE;
    }
    twai_message_t msg = {0};
    msg.identifier = id;
    msg.data_length_code = dlc;
    /* One try only. A button frame shares 0x52F with the simulator; hardware
     * retries of two different payloads turn one overlap into a bus-off. */
    msg.ss = 1;
    for (uint8_t i = 0; i < dlc; i++) {
        msg.data[i] = data[i];
    }
    esp_err_t err = twai_transmit(&msg, pdMS_TO_TICKS(20));
    if (err != ESP_OK) {
        twai_status_info_t status;
        if (twai_get_status_info(&status) == ESP_OK && status.state == TWAI_STATE_BUS_OFF) {
            twai_initiate_recovery();
        }
        ESP_LOGW(TAG, "TX 0x%03lX failed", (unsigned long)id);
        return err;
    }
    /* Own TX is not looped back in NORMAL mode; record it so canlog sees
     * button pulses (0x52F) the same way as foreign frames on the wire. */
    can_log_on_frame(&msg);
    ESP_LOGI(TAG, "TX 0x%03lX", (unsigned long)id);
    return ESP_OK;
}

bool can_link_pop(twai_message_t *msg, uint32_t timeout_ms)
{
    if (s_rx_queue == NULL) {
        return false;
    }
    return xQueueReceive(s_rx_queue, msg, pdMS_TO_TICKS(timeout_ms)) == pdTRUE;
}

void can_link_hold_online(uint32_t hold_ms)
{
    s_online_hold_until_us = esp_timer_get_time() + ((int64_t)hold_ms * 1000);
}

void can_link_get_stats(can_link_stats_t *out_stats)
{
    if (out_stats == NULL) {
        return;
    }
    int64_t now = esp_timer_get_time();
    out_stats->frames = s_frames;
    out_stats->dropped = s_dropped;
    out_stats->errors = s_errors;
    out_stats->online = now >= s_online_hold_until_us && s_frames > 0 &&
                        (now - s_last_rx_us) < CAN_LINK_ONLINE_WINDOW_US;
}
