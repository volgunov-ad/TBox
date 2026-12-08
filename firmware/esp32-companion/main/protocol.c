#include "protocol.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "ble_btn.h"
#include "ble_phone.h"
#include "bthome_crypt.h"
#include "wifi_router.h"
#include "esp_crc.h"
#include "esp_log.h"
#include "esp_ota_ops.h"
#include "esp_system.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "gnss_detect.h"
#include "gpio_io.h"
#include "ota_update.h"
#include "tinyusb.h"
#include "tusb_cdc_acm.h"
#include "um980_uart.h"

static const char *TAG = "esp_proto";

static bool ble_status_send_once(void);

static char s_line[512];
static size_t s_line_len;
static protocol_relay_set_cb_t s_relay_cb;
static protocol_um980_cmd_cb_t s_um980_cb;
static protocol_um980_baud_cb_t s_um980_baud_cb;
static protocol_reboot_cb_t s_reboot_cb;
static protocol_can_tx_cb_t s_can_tx_cb;
static protocol_can_baud_cb_t s_can_baud_cb;
static protocol_can_filter_cb_t s_can_filter_cb;
static protocol_can_light_cb_t s_can_light_cb;
static protocol_mag_chip_cb_t s_mag_chip_cb;
static int s_hello_baud = ESP_COMPANION_DEFAULT_UM980_BAUD;
static bool s_hello_can;
static uint32_t s_hello_can_baud;
static bool s_hello_mag;
static char s_hello_mag_chip[16] = "none";
static char s_hello_mag_seen[128];
static bool s_hello_gnss;
static char s_hello_gnss_chip[16] = "none";
static char s_hello_gnss_model[64];

/** After otaBegin ACK: parse binary frames until expected size written. */
static bool s_ota_bin_mode;
static uint8_t s_ota_frame[6 + OTA_FRAME_MAX_PAYLOAD + 4];
static size_t s_ota_frame_len;
static uint32_t s_ota_ack_every = 8;
static uint32_t s_ota_chunks_since_ack;
static volatile bool s_ota_restart_pending;
static bool s_bridge_bin_mode;
static uint8_t s_bridge_frame[6 + OTA_FRAME_MAX_PAYLOAD + 4];
static size_t s_bridge_frame_len;
static bool s_can_light_mode;
static uint8_t s_can_batch[OTA_FRAME_MAX_PAYLOAD];
static size_t s_can_batch_len;
/** JSON line continued across USB chunks while CAN-light or the bridge is on. */
static bool s_text_acc;
static uint32_t s_bin_rx_ms;
/** Last byte from the host while a binary session is open. */
static uint32_t s_host_rx_ms;
static bool s_ota_wait_end;
static uint32_t s_ota_wait_end_ms;
static volatile bool s_ota_erasing;
static bool s_dtr_high;
static bool s_app_marked_valid;
#define BIN_IDLE_MS 8000u
/** UM980 XMODEM is quiet for 10–20 s. Leave the bridge only after a long gap. */
#define BRIDGE_IDLE_MS 120000u
/** A '{' after this much host silence starts a new text line, not a half frame. */
#define HOST_FRAME_GAP_MS 1000u

/*
 * Senders run on several tasks (main loop, USB RX worker, UM980 / Wi-Fi workers, BLE).
 * TinyUSB's CDC FIFO is not thread-safe and messages must not interleave mid-line/frame.
 */
static SemaphoreHandle_t s_cdc_tx_mutex;

static void cdc_tx_lock(void)
{
    if (s_cdc_tx_mutex) {
        xSemaphoreTake(s_cdc_tx_mutex, portMAX_DELAY);
    }
}

static void cdc_tx_unlock(void)
{
    if (s_cdc_tx_mutex) {
        xSemaphoreGive(s_cdc_tx_mutex);
    }
}

/*
 * Host not draining the FIFO: stop waiting after this long per message; later messages
 * drop at once until it drains. Measured in real time: at CONFIG_FREERTOS_HZ=100,
 * pdMS_TO_TICKS(1) is 0 and a delay loop would give up after a few microseconds.
 */
#define CDC_TX_STALL_US (300 * 1000)
/* bleStatus can be several KB after hello; HU reboot often drains CDC slowly. */
#define CDC_TX_STALL_BLE_STATUS_US (2000 * 1000)
#define BLE_STATUS_RETRY_MAX 3
#define BLE_STATUS_RETRY_GAP_MS 200u

static bool s_cdc_tx_stalled;
/* The previous text line was cut mid-way; the host must see a '\n' before the next one. */
static bool s_cdc_tx_line_cut;
/* Deferred bleStatus resend when CDC cut the line after hello / a large status. */
static uint8_t s_ble_status_retries_left;
static uint32_t s_ble_status_retry_at_ms;

static size_t cdc_write_locked_budget(const uint8_t *data, size_t len, int64_t stall_us)
{
    size_t off = 0;
    const int64_t start_us = esp_timer_get_time();
    while (off < len) {
        uint32_t avail = tud_cdc_write_available();
        if (avail == 0) {
            tud_cdc_write_flush();
            /* A prior short-message stall must not zero-wait a long bleStatus retry. */
            if (esp_timer_get_time() - start_us >= stall_us) {
                s_cdc_tx_stalled = true;
                break;
            }
            if (s_cdc_tx_stalled && stall_us <= CDC_TX_STALL_US) {
                break;
            }
            s_cdc_tx_stalled = false;
            vTaskDelay(1);
            continue;
        }
        s_cdc_tx_stalled = false;
        size_t n = len - off;
        if (n > avail) {
            n = avail;
        }
        tud_cdc_write(data + off, n);
        off += n;
    }
    tud_cdc_write_flush();
    return off;
}

static size_t cdc_write_locked(const uint8_t *data, size_t len)
{
    return cdc_write_locked_budget(data, len, CDC_TX_STALL_US);
}

/** true when the whole NDJSON line (including '\\n') reached the CDC FIFO. */
static bool cdc_write_str_budget(const char *s, int64_t stall_us)
{
    // Prefer DTR-connected, but some Android USB hosts never assert DTR even
    // after a successful SET_CONTROL_LINE_STATE — still TX when USB is ready.
    if (!tud_ready() || !s) {
        return false;
    }
    bool complete = false;
    cdc_tx_lock();
    if (s_cdc_tx_line_cut) {
        /* Terminate the broken line so the host drops it instead of gluing it to this one. */
        if (cdc_write_locked_budget((const uint8_t *)"\n", 1, stall_us) == 1) {
            s_cdc_tx_line_cut = false;
        }
    }
    if (!s_cdc_tx_line_cut) {
        size_t len = strlen(s);
        size_t sent = cdc_write_locked_budget((const uint8_t *)s, len, stall_us);
        if (sent == len) {
            complete = true;
        } else if (sent > 0) {
            s_cdc_tx_line_cut = true;
        }
    }
    cdc_tx_unlock();
    return complete;
}

static void cdc_write_str(const char *s)
{
    (void)cdc_write_str_budget(s, CDC_TX_STALL_US);
}

static void json_escape_append(char *dst, size_t dst_sz, size_t *pos, const char *src)
{
    for (const char *p = src; *p && *pos + 2 < dst_sz; p++) {
        char c = *p;
        if (c == '"' || c == '\\') {
            if (*pos + 3 >= dst_sz) break;
            dst[(*pos)++] = '\\';
            dst[(*pos)++] = c;
        } else if ((unsigned char)c < 0x20) {
            continue;
        } else {
            dst[(*pos)++] = c;
        }
    }
}

void protocol_init(void)
{
    if (!s_cdc_tx_mutex) {
        s_cdc_tx_mutex = xSemaphoreCreateMutex();
        configASSERT(s_cdc_tx_mutex);
    }
    s_line_len = 0;
    s_relay_cb = NULL;
    s_um980_cb = NULL;
    s_um980_baud_cb = NULL;
    s_reboot_cb = NULL;
    s_can_tx_cb = NULL;
    s_can_baud_cb = NULL;
    s_can_filter_cb = NULL;
    s_can_light_cb = NULL;
    s_mag_chip_cb = NULL;
    s_hello_baud = ESP_COMPANION_DEFAULT_UM980_BAUD;
    s_hello_can = false;
    s_hello_can_baud = 0;
    s_hello_mag = false;
    strncpy(s_hello_mag_chip, "none", sizeof(s_hello_mag_chip) - 1);
    s_hello_mag_chip[sizeof(s_hello_mag_chip) - 1] = '\0';
    s_hello_mag_seen[0] = '\0';
    s_hello_gnss = false;
    strncpy(s_hello_gnss_chip, "none", sizeof(s_hello_gnss_chip) - 1);
    s_hello_gnss_chip[sizeof(s_hello_gnss_chip) - 1] = '\0';
    s_hello_gnss_model[0] = '\0';
    s_ota_bin_mode = false;
    s_ota_frame_len = 0;
    s_ota_chunks_since_ack = 0;
    s_ota_restart_pending = false;
    s_bridge_bin_mode = false;
    s_bridge_frame_len = 0;
    s_can_light_mode = false;
    s_can_batch_len = 0;
    s_text_acc = false;
    s_bin_rx_ms = 0;
    s_host_rx_ms = 0;
    s_ota_wait_end = false;
    s_ota_wait_end_ms = 0;
    s_ota_erasing = false;
    s_dtr_high = false;
}

bool protocol_ota_erasing(void)
{
    return s_ota_erasing;
}

static uint32_t mono_ms(void)
{
    return (uint32_t)(esp_timer_get_time() / 1000ULL);
}

static void mark_bin_rx(void)
{
    s_bin_rx_ms = mono_ms();
    if (s_bin_rx_ms == 0) s_bin_rx_ms = 1;
}

static void can_light_flush_batch(void);

static void leave_can_light(void)
{
    if (!s_can_light_mode) return;
    can_light_flush_batch();
    s_can_light_mode = false;
    s_can_batch_len = 0;
    if (s_can_light_cb) s_can_light_cb(false);
}

static void leave_bridge(void)
{
    if (!s_bridge_bin_mode) return;
    s_bridge_bin_mode = false;
    s_bridge_frame_len = 0;
    um980_uart_set_bridge_mode(false);
}

static void abort_binary_session(const char *why)
{
    bool ota = s_ota_bin_mode || ota_is_active();
    bool bridge = s_bridge_bin_mode;
    if (ota) {
        ota_abort();
        s_ota_bin_mode = false;
        s_ota_frame_len = 0;
        s_ota_wait_end = false;
        protocol_send_ota_done(false, why && why[0] ? why : "timeout");
    }
    if (bridge) {
        leave_bridge();
        protocol_send_um980_bridge_ack("end", false, why && why[0] ? why : "timeout");
    }
    leave_can_light();
    s_bridge_frame_len = 0;
    s_text_acc = false;
    s_line_len = 0;
    s_bin_rx_ms = 0;
    s_host_rx_ms = 0;
}

void protocol_poll(uint32_t now_ms)
{
    /* UM980 XMODEM waits 10–20 s between blocks, so this 8 s timer is only
     * for OTA. The bridge uses BRIDGE_IDLE_MS below. The erase itself also
     * exceeds BIN_IDLE_MS, so skip the check while it is running. */
    if (s_ota_bin_mode && !s_ota_erasing && s_bin_rx_ms != 0 &&
        (uint32_t)(now_ms - s_bin_rx_ms) > BIN_IDLE_MS) {
        abort_binary_session("timeout");
    }
    if (s_ota_wait_end && !s_ota_bin_mode && ota_is_active() &&
        (uint32_t)(now_ms - s_ota_wait_end_ms) > BIN_IDLE_MS) {
        s_ota_wait_end = false;
        ota_abort();
        protocol_send_ota_done(false, "timeout");
    }
    /* The head unit does not drop DTR. A dead updater otherwise stays in
     * the bridge until power cycle. Only host frames refresh s_bin_rx_ms,
     * so a streaming UM980 cannot hold the bridge open. */
    if (s_bridge_bin_mode && s_bin_rx_ms != 0 &&
        (uint32_t)(now_ms - s_bin_rx_ms) > BRIDGE_IDLE_MS) {
        leave_bridge();
        s_text_acc = false;
        s_line_len = 0;
        s_bin_rx_ms = 0;
        protocol_send_um980_bridge_ack("end", false, "timeout");
    }
    if (s_ble_status_retries_left > 0 &&
        !protocol_ota_active() &&
        (int32_t)(now_ms - s_ble_status_retry_at_ms) >= 0) {
        s_ble_status_retries_left--;
        if (ble_status_send_once()) {
            ESP_LOGI(TAG, "bleStatus retry ok");
            s_ble_status_retries_left = 0;
        } else if (s_ble_status_retries_left > 0) {
            ESP_LOGW(TAG, "bleStatus retry cut, %u left",
                     (unsigned)s_ble_status_retries_left);
            s_ble_status_retry_at_ms = now_ms + BLE_STATUS_RETRY_GAP_MS;
            if (s_ble_status_retry_at_ms == 0) {
                s_ble_status_retry_at_ms = 1;
            }
        } else {
            ESP_LOGW(TAG, "bleStatus retries exhausted");
        }
    }
}

void protocol_on_cdc_line(bool dtr)
{
    if (s_dtr_high && !dtr) {
        abort_binary_session("disconnect");
    }
    s_dtr_high = dtr;
}

static void mark_app_valid(void)
{
    if (s_app_marked_valid) return;
    esp_err_t err = esp_ota_mark_app_valid_cancel_rollback();
    if (err == ESP_OK || err == ESP_ERR_NOT_SUPPORTED) {
        s_app_marked_valid = true;
    }
}

bool protocol_ota_active(void)
{
    return ota_is_active() || s_ota_bin_mode || s_bridge_bin_mode;
}

bool protocol_can_light_active(void)
{
    return s_can_light_mode;
}

bool protocol_um980_bridge_active(void)
{
    return s_bridge_bin_mode;
}

bool protocol_ota_restart_pending(void)
{
    return s_ota_restart_pending;
}

void protocol_set_um980_baud_for_hello(int baud)
{
    s_hello_baud = baud;
}

void protocol_set_relay_callback(protocol_relay_set_cb_t cb)
{
    s_relay_cb = cb;
}

void protocol_set_um980_cmd_callback(protocol_um980_cmd_cb_t cb)
{
    s_um980_cb = cb;
}

void protocol_set_um980_baud_callback(protocol_um980_baud_cb_t cb)
{
    s_um980_baud_cb = cb;
}

void protocol_set_reboot_callback(protocol_reboot_cb_t cb)
{
    s_reboot_cb = cb;
}

void protocol_set_can_tx_callback(protocol_can_tx_cb_t cb)
{
    s_can_tx_cb = cb;
}

void protocol_set_can_baud_callback(protocol_can_baud_cb_t cb)
{
    s_can_baud_cb = cb;
}

void protocol_set_can_filter_callback(protocol_can_filter_cb_t cb)
{
    s_can_filter_cb = cb;
}

void protocol_set_can_light_callback(protocol_can_light_cb_t cb)
{
    s_can_light_cb = cb;
}

void protocol_set_mag_chip_callback(protocol_mag_chip_cb_t cb)
{
    s_mag_chip_cb = cb;
}

void protocol_set_can_for_hello(bool present, uint32_t baud)
{
    s_hello_can = present;
    s_hello_can_baud = baud;
}

void protocol_set_gnss_for_hello(bool present, const char *chip, const char *model, int baud)
{
    s_hello_gnss = present;
    if (chip && chip[0]) {
        strncpy(s_hello_gnss_chip, chip, sizeof(s_hello_gnss_chip) - 1);
        s_hello_gnss_chip[sizeof(s_hello_gnss_chip) - 1] = '\0';
    }
    if (model) {
        strncpy(s_hello_gnss_model, model, sizeof(s_hello_gnss_model) - 1);
        s_hello_gnss_model[sizeof(s_hello_gnss_model) - 1] = '\0';
    }
    s_hello_baud = baud > 0 ? baud : ESP_COMPANION_DEFAULT_UM980_BAUD;
}

void protocol_set_mag_for_hello(bool mag, const char *chip,
                                const char *const *seen, int seen_count)
{
    s_hello_mag = mag;
    if (chip && chip[0]) {
        strncpy(s_hello_mag_chip, chip, sizeof(s_hello_mag_chip) - 1);
        s_hello_mag_chip[sizeof(s_hello_mag_chip) - 1] = '\0';
    }
    size_t pos = 0;
    s_hello_mag_seen[pos++] = '[';
    for (int i = 0; i < seen_count && pos + 24 < sizeof(s_hello_mag_seen); i++) {
        if (!seen[i] || !seen[i][0]) continue;
        if (pos > 1) {
            s_hello_mag_seen[pos++] = ',';
        }
        s_hello_mag_seen[pos++] = '"';
        json_escape_append(s_hello_mag_seen, sizeof(s_hello_mag_seen), &pos, seen[i]);
        s_hello_mag_seen[pos++] = '"';
    }
    s_hello_mag_seen[pos++] = ']';
    s_hello_mag_seen[pos] = '\0';
}

static void mag_seen_json(char *dst, size_t n)
{
    if (n == 0) return;
    strncpy(dst, s_hello_mag_seen, n - 1);
    dst[n - 1] = '\0';
    if (dst[0] == '\0') {
        snprintf(dst, n, "[]");
    }
}

static void mac_list_json(char *dst, size_t cap, char macs[][18], int n)
{
    size_t mp = 0;
    dst[mp++] = '[';
    for (int i = 0; i < n && mp + 24 < cap; i++) {
        if (i > 0) dst[mp++] = ',';
        dst[mp++] = '"';
        json_escape_append(dst, cap, &mp, macs[i]);
        dst[mp++] = '"';
    }
    dst[mp++] = ']';
    dst[mp] = '\0';
}

void protocol_send_hello(void)
{
    char seen[128];
    mag_seen_json(seen, sizeof(seen));
    char model_esc[96];
    size_t mpos = 0;
    model_esc[0] = '\0';
    if (s_hello_gnss_model[0]) {
        json_escape_append(model_esc, sizeof(model_esc), &mpos, s_hello_gnss_model);
        model_esc[mpos] = '\0';
    }
    char macs_json[512];
    char macs[ESP_COMPANION_BLE_MAX_MACS][18];
    int mac_n = ble_btn_get_macs(macs, ESP_COMPANION_BLE_MAX_MACS);
    mac_list_json(macs_json, sizeof(macs_json), macs, mac_n);

    const bool um980_flag = gnss_is_um980();
    char *buf = malloc(1600);
    if (!buf) return;
    if (s_hello_can) {
        snprintf(buf, 1600,
                 "{\"v\":1,\"t\":\"hello\",\"fw\":\"%s\",\"gpioIn\":%d,\"relays\":%d,"
                 "\"gnss\":%s,\"gnssChip\":\"%s\",\"gnssModel\":\"%s\","
                 "\"um980\":%s,\"baud\":%d,\"can\":true,\"canBackend\":\"mcp2515\","
                 "\"canBaud\":%lu,\"canLight\":%s,\"mag\":%s,\"magChip\":\"%s\",\"magSeen\":%s,"
                  "\"ble\":true,\"bleOn\":%s,\"bleMacs\":%s,\"bleKey\":true,\"phone\":true,"
                  "\"bleRelay\":true,\"relayHello\":true,\"ap\":true}\n",
                  ESP_COMPANION_FW_VERSION,
                  ESP_COMPANION_GPIO_IN_COUNT,
                  ESP_COMPANION_RELAY_COUNT,
                  s_hello_gnss ? "true" : "false",
                  s_hello_gnss_chip,
                  model_esc,
                  um980_flag ? "true" : "false",
                  s_hello_baud,
                  (unsigned long)s_hello_can_baud,
                  s_can_light_mode ? "true" : "false",
                  s_hello_mag ? "true" : "false",
                  s_hello_mag_chip,
                  seen,
                  ble_btn_is_on() ? "true" : "false",
                  macs_json);
    } else {
        snprintf(buf, 1600,
                 "{\"v\":1,\"t\":\"hello\",\"fw\":\"%s\",\"gpioIn\":%d,\"relays\":%d,"
                 "\"gnss\":%s,\"gnssChip\":\"%s\",\"gnssModel\":\"%s\","
                 "\"um980\":%s,\"baud\":%d,\"mag\":%s,\"magChip\":\"%s\",\"magSeen\":%s,"
                  "\"ble\":true,\"bleOn\":%s,\"bleMacs\":%s,\"bleKey\":true,\"phone\":true,"
                  "\"bleRelay\":true,\"relayHello\":true,\"ap\":true}\n",
                  ESP_COMPANION_FW_VERSION,
                  ESP_COMPANION_GPIO_IN_COUNT,
                  ESP_COMPANION_RELAY_COUNT,
                  s_hello_gnss ? "true" : "false",
                  s_hello_gnss_chip,
                  model_esc,
                  um980_flag ? "true" : "false",
                  s_hello_baud,
                  s_hello_mag ? "true" : "false",
                  s_hello_mag_chip,
                  seen,
                  ble_btn_is_on() ? "true" : "false",
                  macs_json);
    }
    cdc_write_str(buf);
    free(buf);
}

void protocol_send_ble_btn(const char *mac, int btn, const char *act,
                           int bat, int rssi, uint32_t ms)
{
    if (protocol_ota_active()) return;
    char buf[192];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"bleBtn\",\"mac\":\"%s\",\"btn\":%d,\"act\":\"%s\","
             "\"bat\":%d,\"rssi\":%d,\"ms\":%lu}\n",
             mac && mac[0] ? mac : "",
             btn,
             act && act[0] ? act : "press",
             bat,
             rssi,
             (unsigned long)ms);
    cdc_write_str(buf);
}

/**
 * Build and send one bleStatus NDJSON line.
 * Returns true when the full line left the CDC FIFO (host can parse it).
 *
 * Large status is split into three complete lines so each fits a drained HU
 * CDC window after reboot: (1) on/learn/macs/keyed, (2) phones, (3) relays.
 * Monitor merges partial bleStatus by key presence (fw 0.14.2+ / TBM 10046+);
 * older apps that only see line (1) still get buttons; phones/relays follow.
 */
static bool ble_status_send_once(void)
{
    char macs[ESP_COMPANION_BLE_MAX_MACS][18];
    char macs_json[512];
    char keyed_json[512];
    int mac_n = ble_btn_get_macs(macs, ESP_COMPANION_BLE_MAX_MACS);
    mac_list_json(macs_json, sizeof(macs_json), macs, mac_n);
    mac_n = ble_btn_get_keyed(macs, ESP_COMPANION_BLE_MAX_MACS);
    mac_list_json(keyed_json, sizeof(keyed_json), macs, mac_n);
    char last_mac[18];
    ble_btn_last_mac(last_mac);
    /* 20 phones with escaped 26-byte names need ~1.7 KB. */
    char *phones_json = malloc(2048);
    /* Relay boards go in their own array; 20 entries with names fit ~2.1 KB. */
    char *relay_json = ble_phone_relay_count() > 0 ? malloc(2304) : NULL;
    /* Core line stays under ~1.5 KB; phones/relays each get their own line. */
    char *core = malloc(1600);
    char *phones_line = malloc(2200);
    char *relays_line = relay_json ? malloc(2500) : NULL;
    if (!phones_json || !core || !phones_line) {
        free(phones_json);
        free(relay_json);
        free(core);
        free(phones_line);
        free(relays_line);
        return false;
    }
    ble_phone_write_json(phones_json, 2048);
    if (relay_json) {
        ble_phone_relay_json(relay_json, 2304);
    }
    const char *relays = relay_json ? relay_json : "[]";

    if (last_mac[0]) {
        snprintf(core, 1600,
                 "{\"v\":1,\"t\":\"bleStatus\",\"on\":%s,\"learn\":%s,\"phoneLearn\":%s,\"macs\":%s,"
                 "\"keyed\":%s,\"lastBat\":%d,\"lastRssi\":%d,\"lastMac\":\"%s\"}\n",
                 ble_btn_is_on() ? "true" : "false",
                 ble_btn_is_learn() ? "true" : "false",
                 ble_phone_is_learn() ? "true" : "false",
                 macs_json,
                 keyed_json,
                 ble_btn_last_bat(),
                 ble_btn_last_rssi(),
                 last_mac);
    } else {
        snprintf(core, 1600,
                 "{\"v\":1,\"t\":\"bleStatus\",\"on\":%s,\"learn\":%s,\"phoneLearn\":%s,\"macs\":%s,"
                 "\"keyed\":%s,\"lastBat\":%d,\"lastRssi\":%d}\n",
                 ble_btn_is_on() ? "true" : "false",
                 ble_btn_is_learn() ? "true" : "false",
                 ble_phone_is_learn() ? "true" : "false",
                 macs_json,
                 keyed_json,
                 ble_btn_last_bat(),
                 ble_btn_last_rssi());
    }
    snprintf(phones_line, 2200,
             "{\"v\":1,\"t\":\"bleStatus\",\"phones\":%s}\n", phones_json);
    if (relays_line) {
        snprintf(relays_line, 2500,
                 "{\"v\":1,\"t\":\"bleStatus\",\"relays\":%s}\n", relays);
    }

    /* Give a previously stalled short write a chance to recover before the big lines. */
    s_cdc_tx_stalled = false;
    bool ok = cdc_write_str_budget(core, CDC_TX_STALL_BLE_STATUS_US);
    if (ok) {
        ok = cdc_write_str_budget(phones_line, CDC_TX_STALL_BLE_STATUS_US);
    }
    if (ok && relays_line) {
        ok = cdc_write_str_budget(relays_line, CDC_TX_STALL_BLE_STATUS_US);
    } else if (ok && !relays_line) {
        /* No relay boards: still publish an empty relays array so the host clears stale rows. */
        ok = cdc_write_str_budget("{\"v\":1,\"t\":\"bleStatus\",\"relays\":[]}\n",
                                  CDC_TX_STALL_BLE_STATUS_US);
    }

    free(phones_json);
    free(relay_json);
    free(core);
    free(phones_line);
    free(relays_line);
    return ok;
}

static void ble_status_schedule_retry(uint32_t now_ms)
{
    s_ble_status_retries_left = BLE_STATUS_RETRY_MAX;
    s_ble_status_retry_at_ms = now_ms + BLE_STATUS_RETRY_GAP_MS;
    if (s_ble_status_retry_at_ms == 0) {
        s_ble_status_retry_at_ms = 1;
    }
}

void protocol_send_ble_status(void)
{
    if (protocol_ota_active()) return;
    if (ble_status_send_once()) {
        s_ble_status_retries_left = 0;
        return;
    }
    ESP_LOGW(TAG, "bleStatus CDC cut — scheduling retry");
    ble_status_schedule_retry(mono_ms());
}

void protocol_send_ble_seen(const char *mac, int rssi, uint32_t ms)
{
    char buf[128];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"bleSeen\",\"mac\":\"%s\",\"rssi\":%d,\"ms\":%lu}\n",
             mac && mac[0] ? mac : "",
             rssi,
             (unsigned long)ms);
    cdc_write_str(buf);
}

void protocol_send_relay_dev(const char *id_hex, int mask, int flags, int uptime_s)
{
    if (protocol_ota_active()) return;
    char buf[160];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"relayDev\",\"id\":\"%s\",\"mask\":%d,\"flags\":%d,\"uptime\":%d}\n",
             id_hex && id_hex[0] ? id_hex : "",
             mask,
             flags,
             uptime_s);
    cdc_write_str(buf);
}

void protocol_send_phone_pair(const char *id_hex, const char *name, int kind, int rssi)
{
    char name_esc[80];
    size_t pos = 0;
    name_esc[0] = '\0';
    if (name && name[0]) {
        json_escape_append(name_esc, sizeof(name_esc), &pos, name);
        name_esc[pos] = '\0';
    }
    char buf[240];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"phonePair\",\"id\":\"%s\",\"name\":\"%s\","
             "\"kind\":\"%s\",\"rssi\":%d}\n",
             id_hex ? id_hex : "",
             name_esc,
             kind == 1 ? "relay" : "phone",
             rssi);
    cdc_write_str(buf);
}

void protocol_send_phone_cmd(const char *id_hex, int op, int seat, int arg)
{
    char buf[160];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"phoneCmd\",\"id\":\"%s\",\"op\":%d,\"seat\":%d,\"arg\":%d}\n",
             id_hex ? id_hex : "",
             op,
             seat,
             arg);
    cdc_write_str(buf);
}

void protocol_send_phone_snap_req(void)
{
    cdc_write_str("{\"v\":1,\"t\":\"phoneSnapReq\"}\n");
}

void protocol_send_ble_ack(const char *phase, bool ok, const char *err)
{
    protocol_send_ble_ack_req(phase, ok, err, -1);
}

void protocol_send_ble_ack_req(const char *phase, bool ok, const char *err, int req)
{
    char buf[192];
    const char *phase_s = phase ? phase : "";
    const char *ok_s = ok ? "true" : "false";
    if (req >= 0 && err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"bleAck\",\"phase\":\"%s\",\"ok\":%s,\"err\":\"%s\",\"req\":%d}\n",
                 phase_s, ok_s, err, req);
    } else if (req >= 0) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"bleAck\",\"phase\":\"%s\",\"ok\":%s,\"req\":%d}\n",
                 phase_s, ok_s, req);
    } else if (err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"bleAck\",\"phase\":\"%s\",\"ok\":%s,\"err\":\"%s\"}\n",
                 phase_s, ok_s, err);
    } else {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"bleAck\",\"phase\":\"%s\",\"ok\":%s}\n",
                 phase_s, ok_s);
    }
    cdc_write_str(buf);
}

void protocol_send_ap_status(bool on, bool sta, const char *ssid, const char *psk,
                             const char *ip, int freq_mhz, int channel,
                             const char *hu_ip, int panel_port)
{
    char buf[384];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"apStatus\",\"on\":%s,\"sta\":%s,\"ssid\":\"%s\",\"psk\":\"%s\","
             "\"ip\":\"%s\",\"freq\":%d,\"ch\":%d,\"huIp\":\"%s\",\"panel\":%d}\n",
             on ? "true" : "false",
             sta ? "true" : "false",
             ssid ? ssid : "",
             psk ? psk : "",
             ip ? ip : "",
             freq_mhz,
             channel,
             hu_ip ? hu_ip : "",
             panel_port);
    cdc_write_str(buf);
}

void protocol_send_mag(const char *chip, float hx, float hy, float hz,
                       float heading, float fs, bool ok)
{
    if (protocol_ota_active()) return;
    char buf[288];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"mag\",\"chip\":\"%s\",\"hx\":%.2f,\"hy\":%.2f,\"hz\":%.2f,"
             "\"heading\":%.2f,\"fs\":%.2f,\"ok\":%s}\n",
             chip && chip[0] ? chip : "rm3100",
             hx, hy, hz, heading, fs, ok ? "true" : "false");
    cdc_write_str(buf);
}

void protocol_send_mag_chip(const char *chip, bool ok, bool mag,
                            const char *const *seen, int seen_count)
{
    protocol_set_mag_for_hello(mag, chip, seen, seen_count);
    char seen_json[128];
    mag_seen_json(seen_json, sizeof(seen_json));
    char buf[256];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"magChip\",\"chip\":\"%s\",\"ok\":%s,\"mag\":%s,\"seen\":%s}\n",
             chip && chip[0] ? chip : s_hello_mag_chip,
             ok ? "true" : "false",
             mag ? "true" : "false",
             seen_json);
    cdc_write_str(buf);
}

void protocol_send_hb(uint32_t uptime_ms)
{
    char buf[96];
    snprintf(buf, sizeof(buf), "{\"v\":1,\"t\":\"hb\",\"uptimeMs\":%lu}\n", (unsigned long)uptime_ms);
    cdc_write_str(buf);
}

void protocol_send_gps(int fix, double lat, double lon, double alt,
                       float speed_kmh, float course,
                       int sats_used, int sats_vis, const char *utc_iso,
                       float hdop, float pdop, float vdop,
                       float hrms, float vrms, float diff_age)
{
    char buf[480];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"gps\",\"fix\":%d,\"lat\":%.7f,\"lon\":%.7f,\"alt\":%.2f,"
             "\"speedKmh\":%.2f,\"course\":%.2f,\"satsUsed\":%d,\"satsVis\":%d,\"utc\":\"%s\","
             "\"hdop\":%.2f,\"pdop\":%.2f,\"vdop\":%.2f,\"hrms\":%.3f,\"vrms\":%.3f,"
             "\"diffAge\":%.1f}\n",
             fix, lat, lon, alt, speed_kmh, course, sats_used, sats_vis,
             utc_iso ? utc_iso : "", hdop, pdop, vdop, hrms, vrms, diff_age);
    cdc_write_str(buf);
}

void protocol_send_gpio(uint16_t mask, uint32_t ms)
{
    char buf[96];
    snprintf(buf, sizeof(buf), "{\"v\":1,\"t\":\"gpio\",\"mask\":%u,\"ms\":%lu}\n",
             (unsigned)mask, (unsigned long)ms);
    cdc_write_str(buf);
}

void protocol_send_gpio_event(int ch, int level, uint32_t ms)
{
    char buf[112];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"gpioEvent\",\"ch\":%d,\"level\":%d,\"ms\":%lu}\n",
             ch, level ? 1 : 0, (unsigned long)ms);
    cdc_write_str(buf);
}

void protocol_send_relay(uint8_t mask, uint8_t latched, uint8_t pulse)
{
    char buf[128];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"relay\",\"mask\":%u,\"latched\":%u,\"pulse\":%u}\n",
             (unsigned)mask, (unsigned)latched, (unsigned)pulse);
    cdc_write_str(buf);
}

void protocol_send_reboot_ack(void)
{
    cdc_write_str("{\"v\":1,\"t\":\"rebootAck\"}\n");
}

void protocol_send_um980_baud(int baud, bool ok)
{
    char buf[96];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"um980Baud\",\"baud\":%d,\"ok\":%s}\n",
             baud, ok ? "true" : "false");
    cdc_write_str(buf);
}

void protocol_send_ota_ack(const char *phase, uint32_t offset, bool ok, const char *err)
{
    char buf[192];
    if (err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"otaAck\",\"phase\":\"%s\",\"offset\":%lu,\"ok\":%s,\"err\":\"%s\"}\n",
                 phase ? phase : "", (unsigned long)offset, ok ? "true" : "false", err);
    } else {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"otaAck\",\"phase\":\"%s\",\"offset\":%lu,\"ok\":%s}\n",
                 phase ? phase : "", (unsigned long)offset, ok ? "true" : "false");
    }
    cdc_write_str(buf);
}

void protocol_send_ota_done(bool ok, const char *err)
{
    char buf[160];
    if (err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"otaDone\",\"ok\":%s,\"err\":\"%s\"}\n",
                 ok ? "true" : "false", err);
    } else {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"otaDone\",\"ok\":%s}\n",
                 ok ? "true" : "false");
    }
    cdc_write_str(buf);
}

void protocol_send_um980_bridge_ack(const char *phase, bool ok, const char *err)
{
    char buf[192];
    if (err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"um980BridgeAck\",\"phase\":\"%s\",\"ok\":%s,\"err\":\"%s\"}\n",
                 phase ? phase : "", ok ? "true" : "false", err);
    } else {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"um980BridgeAck\",\"phase\":\"%s\",\"ok\":%s}\n",
                 phase ? phase : "", ok ? "true" : "false");
    }
    cdc_write_str(buf);
}

void protocol_send_can_ack(const char *phase, bool ok, const char *err)
{
    char buf[192];
    if (err && err[0]) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"canAck\",\"phase\":\"%s\",\"ok\":%s,\"err\":\"%s\"}\n",
                 phase ? phase : "", ok ? "true" : "false", err);
    } else {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"canAck\",\"phase\":\"%s\",\"ok\":%s}\n",
                 phase ? phase : "", ok ? "true" : "false");
    }
    cdc_write_str(buf);
}

void protocol_send_can_baud(uint32_t baud, bool ok)
{
    char buf[96];
    snprintf(buf, sizeof(buf),
             "{\"v\":1,\"t\":\"canBaud\",\"baud\":%lu,\"ok\":%s}\n",
             (unsigned long)baud, ok ? "true" : "false");
    cdc_write_str(buf);
}

void protocol_send_can_filter_ack(bool ok, const char *err)
{
    protocol_send_can_ack("filter", ok, err);
}

static void cdc_write_bin(const uint8_t *data, size_t len);
static void encode_bridge_frame(const uint8_t *payload, uint16_t plen, uint8_t *out, size_t *out_len);

static void can_light_flush_batch(void)
{
    if (!s_can_light_mode || s_can_batch_len == 0) {
        return;
    }
    uint8_t frame[6 + OTA_FRAME_MAX_PAYLOAD + 4];
    size_t flen = 0;
    encode_bridge_frame(s_can_batch, (uint16_t)s_can_batch_len, frame, &flen);
    cdc_write_bin(frame, flen);
    s_can_batch_len = 0;
}

void protocol_can_light_send_rx(uint32_t id, bool ext, bool rtr, uint8_t dlc, const uint8_t *data)
{
    if (!s_can_light_mode) {
        return;
    }
    if (dlc > 8) dlc = 8;
    if (s_can_batch_len + CAN_LIGHT_FRAME_LEN > OTA_FRAME_MAX_PAYLOAD) {
        can_light_flush_batch();
    }
    uint8_t *p = s_can_batch + s_can_batch_len;
    p[0] = (uint8_t)((ext ? CAN_LIGHT_FLAG_EXT : 0) | (rtr ? CAN_LIGHT_FLAG_RTR : 0));
    p[1] = (uint8_t)((id >> 24) & 0xFF);
    p[2] = (uint8_t)((id >> 16) & 0xFF);
    p[3] = (uint8_t)((id >> 8) & 0xFF);
    p[4] = (uint8_t)(id & 0xFF);
    p[5] = dlc;
    memset(p + 6, 0, 8);
    if (data && dlc > 0) {
        memcpy(p + 6, data, dlc);
    }
    s_can_batch_len += CAN_LIGHT_FRAME_LEN;
    /* Flush often enough for UI latency; batch for throughput. */
    if (s_can_batch_len >= CAN_LIGHT_FRAME_LEN * 8) {
        can_light_flush_batch();
    }
}

void protocol_can_light_poll_flush(void)
{
    can_light_flush_batch();
}

static void cdc_write_bin(const uint8_t *data, size_t len)
{
    if (!tud_ready() || !data || len == 0) {
        return;
    }
    cdc_tx_lock();
    cdc_write_locked(data, len);
    cdc_tx_unlock();
}

static void encode_bridge_frame(const uint8_t *payload, uint16_t plen, uint8_t *out, size_t *out_len)
{
    out[0] = OTA_FRAME_MAGIC0;
    out[1] = OTA_FRAME_MAGIC1;
    out[2] = (uint8_t)((plen >> 8) & 0xFF);
    out[3] = (uint8_t)(plen & 0xFF);
    memcpy(out + 4, payload, plen);
    uint32_t crc = esp_crc32_le(0, payload, plen);
    out[4 + plen] = (uint8_t)((crc >> 24) & 0xFF);
    out[5 + plen] = (uint8_t)((crc >> 16) & 0xFF);
    out[6 + plen] = (uint8_t)((crc >> 8) & 0xFF);
    out[7 + plen] = (uint8_t)(crc & 0xFF);
    *out_len = 4u + (size_t)plen + 4u;
}

void protocol_bridge_send_uart_bytes(const uint8_t *data, size_t len)
{
    if (!s_bridge_bin_mode || !data || len == 0) {
        return;
    }
    size_t off = 0;
    uint8_t frame[6 + OTA_FRAME_MAX_PAYLOAD + 4];
    while (off < len) {
        uint16_t n = (uint16_t)((len - off) > OTA_FRAME_MAX_PAYLOAD ? OTA_FRAME_MAX_PAYLOAD : (len - off));
        size_t flen = 0;
        encode_bridge_frame(data + off, n, frame, &flen);
        cdc_write_bin(frame, flen);
        off += n;
    }
}

void protocol_um980_bridge_poll(void)
{
    if (!s_bridge_bin_mode) {
        return;
    }
    uint8_t buf[256];
    int n = um980_uart_read_raw(buf, sizeof(buf));
    if (n > 0) {
        protocol_bridge_send_uart_bytes(buf, (size_t)n);
    }
}

void protocol_send_um980_rsp(const char *cmd, const char *const *lines, int line_count, bool ok)
{
    /* CONFIG dumps are large; keep room to always close a valid JSON object. */
    static char buf[4096];
    size_t pos = 0;
    const size_t close_room = 4; /* ]}\n\0 */
    int n = snprintf(buf, sizeof(buf), "{\"v\":1,\"t\":\"um980Rsp\",\"ok\":%s,\"cmd\":\"",
                     ok ? "true" : "false");
    if (n < 0) return;
    pos = (size_t)n;
    json_escape_append(buf, sizeof(buf) - 32, &pos, cmd ? cmd : "");
    if (pos + 16 >= sizeof(buf) - close_room) {
        snprintf(buf, sizeof(buf),
                 "{\"v\":1,\"t\":\"um980Rsp\",\"ok\":%s,\"cmd\":\"\",\"lines\":[]}\n",
                 ok ? "true" : "false");
        cdc_write_str(buf);
        return;
    }
    memcpy(buf + pos, "\",\"lines\":[", 11);
    pos += 11;
    for (int i = 0; i < line_count; i++) {
        size_t mark = pos;
        if (i > 0) {
            if (pos + 1 + close_room >= sizeof(buf)) break;
            buf[pos++] = ',';
        }
        if (pos + 2 + close_room >= sizeof(buf)) {
            pos = mark;
            break;
        }
        buf[pos++] = '"';
        json_escape_append(buf, sizeof(buf) - close_room - 1, &pos, lines[i] ? lines[i] : "");
        if (pos + 1 + close_room >= sizeof(buf)) {
            /* Revert incomplete element so JSON stays valid. */
            pos = mark;
            break;
        }
        buf[pos++] = '"';
    }
    buf[pos++] = ']';
    buf[pos++] = '}';
    buf[pos++] = '\n';
    buf[pos] = '\0';
    cdc_write_str(buf);
}

static bool extract_json_string(const char *line, const char *key, char *out, size_t out_sz)
{
    char pattern[48];
    snprintf(pattern, sizeof(pattern), "\"%s\"", key);
    const char *p = strstr(line, pattern);
    if (!p) return false;
    p = strchr(p + strlen(pattern), ':');
    if (!p) return false;
    p++;
    while (*p == ' ') p++;
    if (*p != '"') return false;
    p++;
    size_t i = 0;
    while (*p && *p != '"' && i + 1 < out_sz) {
        if (*p == '\\' && p[1]) {
            p++;
            out[i++] = *p++;
        } else {
            out[i++] = *p++;
        }
    }
    out[i] = '\0';
    return true;
}

/** Length of s cut to at most max bytes without splitting a UTF-8 sequence. */
static size_t utf8_fit(const char *s, size_t max)
{
    size_t len = strlen(s);
    if (len <= max) return len;
    len = max;
    while (len > 0 && ((uint8_t)s[len] & 0xC0) == 0x80) len--;
    return len;
}

static uint32_t extract_json_u32(const char *line, const char *key, bool *found)
{
    char pattern[48];
    snprintf(pattern, sizeof(pattern), "\"%s\"", key);
    const char *p = strstr(line, pattern);
    if (!p) {
        if (found) *found = false;
        return 0;
    }
    p = strchr(p + strlen(pattern), ':');
    if (!p) {
        if (found) *found = false;
        return 0;
    }
    if (found) *found = true;
    return (uint32_t)strtoul(p + 1, NULL, 0);
}

/**
 * Integer at "key": exactly. Short keys like "in" must not match a title or artist
 * value that happens to be the same word.
 */
static int extract_json_key_int(const char *line, const char *key, bool *found)
{
    char pattern[48];
    snprintf(pattern, sizeof(pattern), "\"%s\":", key);
    const char *p = strstr(line, pattern);
    *found = p != NULL;
    return p ? (int)strtol(p + strlen(pattern), NULL, 10) : 0;
}

static void handle_ota_begin(const char *line)
{
    bool found_size = false;
    bool found_crc = false;
    uint32_t size = extract_json_u32(line, "size", &found_size);
    uint32_t crc = extract_json_u32(line, "crc32", &found_crc);
    char err[64];
    if (!found_size || !found_crc) {
        protocol_send_ota_ack("begin", 0, false, "missing fields");
        return;
    }
    /* OTA bytes share a framing family with CAN-light. Leave those modes first
     * so a failed begin cannot put the image on the vehicle bus. */
    leave_can_light();
    leave_bridge();
    s_text_acc = false;
    s_line_len = 0;
    /* Stop heartbeats before the blocking erase. On 0.8 they filled the
     * CDC TX FIFO and the begin ack was dropped. */
    s_ota_erasing = true;
    s_ota_bin_mode = true;
    mark_bin_rx();
    if (!ota_begin(size, crc, err, sizeof(err))) {
        s_ota_erasing = false;
        s_ota_bin_mode = false;
        s_bin_rx_ms = 0;
        protocol_send_ota_ack("begin", 0, false, err[0] ? err : "begin failed");
        return;
    }
    s_ota_bin_mode = true;
    s_ota_frame_len = 0;
    s_ota_chunks_since_ack = 0;
    s_ota_wait_end = false;
    s_line_len = 0;
    mark_bin_rx();
    s_ota_erasing = false;
    protocol_send_ota_ack("begin", 0, true, NULL);
}

static void handle_ota_end(void)
{
    char err[64];
    s_ota_bin_mode = false;
    s_ota_frame_len = 0;
    s_ota_wait_end = false;
    s_bin_rx_ms = 0;
    if (!ota_finish(err, sizeof(err))) {
        protocol_send_ota_ack("end", ota_bytes_written(), false, err[0] ? err : "end failed");
        protocol_send_ota_done(false, err[0] ? err : "end failed");
        return;
    }
    protocol_send_ota_ack("end", ota_bytes_written(), true, NULL);
    protocol_send_ota_done(true, NULL);
    // Reboot from app_main — never block TinyUSB RX callback with vTaskDelay.
    s_ota_restart_pending = true;
}

static bool extract_json_bool(const char *line, const char *key, bool default_val)
{
    char pattern[48];
    snprintf(pattern, sizeof(pattern), "\"%s\"", key);
    const char *p = strstr(line, pattern);
    if (!p) return default_val;
    p = strchr(p + strlen(pattern), ':');
    if (!p) return default_val;
    p++;
    while (*p == ' ') p++;
    if (strncmp(p, "true", 4) == 0) return true;
    if (strncmp(p, "false", 5) == 0) return false;
    return default_val;
}

static int hex_nibble(char c)
{
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
}

static int parse_hex_bytes(const char *hex, uint8_t *out, int max_out)
{
    int n = 0;
    const char *p = hex;
    while (*p && n < max_out) {
        while (*p == ' ' || *p == ':' || *p == '-') p++;
        if (!*p) break;
        int hi = hex_nibble(*p++);
        if (hi < 0) break;
        while (*p == ' ') p++;
        int lo = hex_nibble(*p++);
        if (lo < 0) break;
        out[n++] = (uint8_t)((hi << 4) | lo);
    }
    return n;
}

static void handle_can_tx_json(const char *line)
{
    char id_s[24];
    char data_s[48];
    if (!extract_json_string(line, "id", id_s, sizeof(id_s))) {
        protocol_send_can_ack("tx", false, "missing id");
        return;
    }
    uint32_t id = (uint32_t)strtoul(id_s, NULL, 0);
    bool ext = extract_json_bool(line, "ext", false);
    bool rtr = extract_json_bool(line, "rtr", false);
    uint8_t data[8] = {0};
    int dlc = 0;
    if (extract_json_string(line, "data", data_s, sizeof(data_s))) {
        dlc = parse_hex_bytes(data_s, data, 8);
    }
    bool found = false;
    uint32_t dlc_u = extract_json_u32(line, "dlc", &found);
    if (found && dlc_u <= 8) {
        dlc = (int)dlc_u;
    }
    if (s_can_tx_cb) {
        s_can_tx_cb(id, ext, rtr, (uint8_t)dlc, data);
    } else {
        protocol_send_can_ack("tx", false, "no can");
    }
}

static void handle_can_filter_json(const char *line)
{
    if (extract_json_bool(line, "acceptAll", false)) {
        if (s_can_filter_cb) {
            s_can_filter_cb(true, NULL, NULL, NULL, 0);
        } else {
            protocol_send_can_filter_ack(false, "no can");
        }
        return;
    }
    /* filters:[{"id":"0x280","mask":"0x7FF","ext":false}, ...] — simple scan */
    const char *arr = strstr(line, "\"filters\"");
    if (!arr) {
        protocol_send_can_filter_ack(false, "missing filters");
        return;
    }
    arr = strchr(arr, '[');
    if (!arr) {
        protocol_send_can_filter_ack(false, "bad filters");
        return;
    }
    uint32_t ids[6] = {0};
    uint32_t masks[6] = {0};
    bool exts[6] = {false};
    int count = 0;
    const char *p = arr;
    while (count < 6 && (p = strstr(p, "\"id\"")) != NULL) {
        char id_s[24];
        char mask_s[24];
        if (!extract_json_string(p, "id", id_s, sizeof(id_s))) break;
        ids[count] = (uint32_t)strtoul(id_s, NULL, 0);
        if (extract_json_string(p, "mask", mask_s, sizeof(mask_s))) {
            masks[count] = (uint32_t)strtoul(mask_s, NULL, 0);
        } else {
            masks[count] = extract_json_bool(p, "ext", false) ? 0x1FFFFFFF : 0x7FF;
        }
        exts[count] = extract_json_bool(p, "ext", false);
        count++;
        p += 4;
    }
    if (s_can_filter_cb) {
        s_can_filter_cb(false, ids, masks, exts, count);
    } else {
        protocol_send_can_filter_ack(false, "no can");
    }
}

static void apply_can_light_host_frame(const uint8_t *payload, uint16_t plen)
{
    if (!s_can_tx_cb || plen < CAN_LIGHT_FRAME_LEN) {
        return;
    }
    for (uint16_t off = 0; off + CAN_LIGHT_FRAME_LEN <= plen; off += CAN_LIGHT_FRAME_LEN) {
        const uint8_t *p = payload + off;
        uint8_t flags = p[0];
        uint32_t id = ((uint32_t)p[1] << 24) | ((uint32_t)p[2] << 16) |
                      ((uint32_t)p[3] << 8) | (uint32_t)p[4];
        uint8_t dlc = p[5];
        if (dlc > 8) dlc = 8;
        s_can_tx_cb(id,
                    (flags & CAN_LIGHT_FLAG_EXT) != 0,
                    (flags & CAN_LIGHT_FLAG_RTR) != 0,
                    dlc,
                    p + 6);
    }
}

/** Top-level string value of key. Ignores the same text inside nested values. */
static bool json_top_string(const char *line, const char *key, char *out, size_t cap)
{
    if (!line || !key || !out || cap == 0) return false;
    size_t key_len = strlen(key);
    int depth = 0;
    bool in_str = false;
    bool escape = false;
    for (const char *p = line; *p; p++) {
        char c = *p;
        if (in_str) {
            if (escape) escape = false;
            else if (c == '\\') escape = true;
            else if (c == '"') in_str = false;
            continue;
        }
        if (c == '"') {
            if (depth == 1 && strncmp(p + 1, key, key_len) == 0 && p[1 + key_len] == '"') {
                /* The next non-space after the key must be ':'. A string
                 * value equal to the key is not a key. */
                const char *v = p + 2 + key_len;
                while (*v == ' ') v++;
                if (*v != ':') {
                    in_str = true;
                    continue;
                }
                v++;
                while (*v == ' ') v++;
                if (*v != '"') return false;
                v++;
                size_t n = 0;
                while (*v && *v != '"' && n + 1 < cap) {
                    if (*v == '\\' && v[1]) v++;
                    out[n++] = *v++;
                }
                out[n] = '\0';
                return n > 0 || *v == '"';
            }
            in_str = true;
            continue;
        }
        if (c == '{' || c == '[') depth++;
        else if (c == '}' || c == ']') depth--;
    }
    return false;
}

static bool line_is(const char *line, const char *type)
{
    char got[40];
    if (!json_top_string(line, "t", got, sizeof(got))) return false;
    return strcmp(got, type) == 0;
}

static void handle_line(const char *line)
{
    if (line_is(line, "hello")) {
        mark_app_valid();
        protocol_send_hello();
        /* Small wired snapshots first so the HU keeps link liveness even if the
         * large bleStatus burst is CDC-cut after reboot. */
        protocol_send_relay(gpio_io_get_relays(), gpio_io_latched(), gpio_io_pulse_mask());
        protocol_send_gpio(gpio_io_read_inputs(), mono_ms());
        /* hello has no phone list or pairing state; a restarted host needs both. */
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "otaBegin")) {
        handle_ota_begin(line);
        return;
    }
    if (line_is(line, "otaEnd")) {
        handle_ota_end();
        return;
    }
    if (line_is(line, "um980BridgeBegin")) {
        if (s_ota_bin_mode || ota_is_active() || s_can_light_mode) {
            protocol_send_um980_bridge_ack("begin", false, "busy");
            return;
        }
        s_bridge_bin_mode = true;
        s_bridge_frame_len = 0;
        s_text_acc = false;
        mark_bin_rx();
        um980_uart_set_bridge_mode(true);
        protocol_send_um980_bridge_ack("begin", true, NULL);
        return;
    }
    if (line_is(line, "um980BridgeEnd")) {
        s_bridge_bin_mode = false;
        s_bridge_frame_len = 0;
        um980_uart_set_bridge_mode(false);
        protocol_send_um980_bridge_ack("end", true, NULL);
        return;
    }
    if (line_is(line, "canLightBegin")) {
        if (s_ota_bin_mode || ota_is_active() || s_bridge_bin_mode) {
            protocol_send_can_ack("lightBegin", false, "busy");
            return;
        }
        s_can_light_mode = true;
        s_can_batch_len = 0;
        if (s_can_light_cb) s_can_light_cb(true);
        protocol_send_can_ack("lightBegin", true, NULL);
        return;
    }
    if (line_is(line, "canLightEnd")) {
        can_light_flush_batch();
        s_can_light_mode = false;
        s_can_batch_len = 0;
        if (s_can_light_cb) s_can_light_cb(false);
        protocol_send_can_ack("lightEnd", true, NULL);
        return;
    }
    if (line_is(line, "canTx")) {
        handle_can_tx_json(line);
        return;
    }
    if (line_is(line, "canBaud")) {
        bool found = false;
        uint32_t baud = extract_json_u32(line, "baud", &found);
        if (!found || !s_can_baud_cb) {
            protocol_send_can_baud(s_hello_can_baud, false);
            return;
        }
        s_can_baud_cb(baud);
        return;
    }
    if (line_is(line, "canFilter")) {
        handle_can_filter_json(line);
        return;
    }
    if (line_is(line, "magChipSet")) {
        char chip[16];
        const char *seen_ptrs[8] = {0};
        if (!extract_json_string(line, "chip", chip, sizeof(chip))) {
            protocol_send_mag_chip(s_hello_mag_chip, false, s_hello_mag, seen_ptrs, 0);
            return;
        }
        if (s_mag_chip_cb) {
            s_mag_chip_cb(chip);
        } else {
            protocol_send_mag_chip(s_hello_mag_chip, false, s_hello_mag, seen_ptrs, 0);
        }
        return;
    }
    if (line_is(line, "bleSet")) {
        bool on = extract_json_bool(line, "on", false);
        bool ok = ble_btn_set_on(on);
        protocol_send_ble_ack("set", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "bleLearnBegin")) {
        bool found = false;
        uint32_t timeout = extract_json_u32(line, "timeoutMs", &found);
        if (!found) timeout = BLE_BTN_LEARN_DEFAULT_MS;
        char key_hex[64];
        uint8_t key[BTHOME_KEY_LEN];
        bool keyed = extract_json_string(line, "key", key_hex, sizeof(key_hex)) && key_hex[0];
        if (keyed && !bthome_parse_key(key_hex, key)) {
            protocol_send_ble_ack("learnBegin", false, "bad key");
            protocol_send_ble_status();
            return;
        }
        bool ok = ble_btn_learn_begin(timeout, keyed ? key : NULL);
        protocol_send_ble_ack("learnBegin", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "bleLearnEnd")) {
        ble_btn_learn_end();
        protocol_send_ble_ack("learnEnd", true, NULL);
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "bleAllow")) {
        char mac[24];
        if (!extract_json_string(line, "mac", mac, sizeof(mac))) {
            protocol_send_ble_ack("allow", false, "missing mac");
            return;
        }
        bool ok = ble_btn_allow(mac);
        protocol_send_ble_ack("allow", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "bleKey")) {
        char mac[24];
        char key_hex[64];
        uint8_t key[BTHOME_KEY_LEN];
        if (!extract_json_string(line, "mac", mac, sizeof(mac))) {
            protocol_send_ble_ack("key", false, "missing mac");
            return;
        }
        if (!extract_json_string(line, "key", key_hex, sizeof(key_hex))) key_hex[0] = '\0';
        bool keyed = key_hex[0] != '\0';
        if (keyed && !bthome_parse_key(key_hex, key)) {
            protocol_send_ble_ack("key", false, "bad key");
            return;
        }
        bool ok = ble_btn_set_key(mac, keyed ? key : NULL);
        protocol_send_ble_ack("key", ok, ok ? NULL : "unknown mac");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "bleForget")) {
        if (extract_json_bool(line, "all", false)) {
            bool ok = ble_btn_forget_all();
            protocol_send_ble_ack("forget", ok, ok ? NULL : "fail");
            protocol_send_ble_status();
            return;
        }
        char mac[24];
        if (!extract_json_string(line, "mac", mac, sizeof(mac))) {
            protocol_send_ble_ack("forget", false, "missing mac");
            return;
        }
        bool ok = ble_btn_forget(mac);
        protocol_send_ble_ack("forget", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "phoneLearnBegin")) {
        bool found = false;
        uint32_t timeout = extract_json_u32(line, "timeoutMs", &found);
        if (!found) timeout = 90000u;
        bool ok = ble_phone_learn_begin(timeout);
        protocol_send_ble_ack("phoneLearnBegin", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "phoneLearnEnd")) {
        ble_phone_learn_end();
        protocol_send_ble_ack("phoneLearnEnd", true, NULL);
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "phoneAllow")) {
        char id[12];
        if (!extract_json_string(line, "id", id, sizeof(id))) {
            protocol_send_ble_ack("phoneAllow", false, "missing id");
            return;
        }
        bool ok = ble_phone_allow(id);
        protocol_send_ble_ack("phoneAllow", ok, ok ? NULL : (ble_phone_slots_full() ? "full" : "fail"));
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "phoneDeny")) {
        char id[12];
        if (extract_json_string(line, "id", id, sizeof(id))) {
            ble_phone_deny(id);
        }
        protocol_send_ble_ack("phoneDeny", true, NULL);
        return;
    }
    if (line_is(line, "phoneForget")) {
        char id[12];
        if (!extract_json_string(line, "id", id, sizeof(id))) {
            protocol_send_ble_ack("phoneForget", false, "missing id");
            return;
        }
        bool ok = ble_phone_forget(id);
        protocol_send_ble_ack("phoneForget", ok, ok ? NULL : "fail");
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "relayDevSet")) {
        char id[12];
        bool has_id = extract_json_string(line, "id", id, sizeof(id)) && id[0] != '\0';
        bool all = extract_json_bool(line, "all", false);
        bool found_req = false;
        uint32_t req = extract_json_u32(line, "req", &found_req);
        int ack_req = found_req ? (int)req : -1;
        if (!has_id && !all) {
            protocol_send_ble_ack_req("relayDevSet", false, "missing id", ack_req);
            return;
        }
        uint32_t mask = extract_json_u32(line, "mask", NULL);
        uint32_t pulse = extract_json_u32(line, "pulseMs", NULL);
        int n = ble_phone_relay_set(has_id ? id : NULL, (uint8_t)(mask & 0xFF),
                                    (uint16_t)(pulse & 0xFFFF));
        const char *err = NULL;
        bool ok = false;
        if (n == -1) err = "bad id";
        else if (n == 0) err = "no relay";
        else if (n < 0) err = "offline";
        else {
            ok = true;
            err = "queued";
        }
        protocol_send_ble_ack_req("relayDevSet", ok, err, ack_req);
        protocol_send_ble_status();
        return;
    }
    if (line_is(line, "phoneSnap")) {
        bool found = false;
        uint32_t gen = extract_json_u32(line, "gen", &found);
        if (!found) return;
        int vals[PHONE_SNAP_VALS];
        uint32_t mask = 0;
        const char *keys[PHONE_SNAP_VALS] = {
            "left", "right", "fan", "mode", "auto", "blow", "sync",
            "s0", "s1", "s2", "s3", "vol",
            "w0", "w1", "w2", "w3", "roof", "shade", "hu", "out", "in",
            "recirc", "front", "ac", "layout", "glass",
        };
        for (int i = 0; i < PHONE_SNAP_VALS; i++) {
            bool has = false;
            vals[i] = extract_json_key_int(line, keys[i], &has);
            if (has) mask |= (1u << i);
        }
        phone_media_t media;
        memset(&media, 0, sizeof(media));
        bool has = false;
        uint32_t play = extract_json_u32(line, "play", &has);
        media.playing = has ? (play ? 1 : 0) : -1;
        uint32_t pos = extract_json_u32(line, "pos", &has);
        media.pos_ms = has ? (int64_t)pos : -1;
        uint32_t dur = extract_json_u32(line, "dur", &has);
        media.dur_ms = has && dur > 0 ? (int64_t)dur : -1;
        char title[PHONE_TITLE_MAX * 2 + 1];
        char artist[PHONE_ARTIST_MAX * 2 + 1];
        title[0] = '\0';
        artist[0] = '\0';
        extract_json_string(line, "title", title, sizeof(title));
        extract_json_string(line, "artist", artist, sizeof(artist));
        size_t title_len = utf8_fit(title, PHONE_TITLE_MAX);
        size_t artist_len = utf8_fit(artist, PHONE_ARTIST_MAX);
        if (title_len > 0 || artist_len > 0) {
            memcpy(media.text, title, title_len);
            media.text[title_len] = 0;
            memcpy(media.text + title_len + 1, artist, artist_len);
            media.text_len = title_len + 1 + artist_len;
        }
        ble_phone_set_snapshot((int)gen, mask, vals, &media);
        return;
    }
    if (line_is(line, "apCfg")) {
        bool on = extract_json_bool(line, "on", false);
        char ssid[33];
        char psk[64];
        ssid[0] = '\0';
        psk[0] = '\0';
        extract_json_string(line, "huSsid", ssid, sizeof(ssid));
        extract_json_string(line, "huPsk", psk, sizeof(psk));
        char ap_ssid[33];
        char ap_psk[64];
        ap_ssid[0] = '\0';
        ap_psk[0] = '\0';
        extract_json_string(line, "apSsid", ap_ssid, sizeof(ap_ssid));
        extract_json_string(line, "apPsk", ap_psk, sizeof(ap_psk));
        int port = 8765;
        const char *port_field = strstr(line, "\"port\"");
        if (port_field) {
            port_field = strchr(port_field, ':');
            if (port_field) port = atoi(port_field + 1);
        }
        wifi_router_request(on, ssid, psk, port, ap_ssid, ap_psk);
        return;
    }
    if (line_is(line, "reboot")) {
        if (s_reboot_cb) {
            s_reboot_cb();
        }
        return;
    }
    if (line_is(line, "um980Cmd")) {
        if (!gnss_is_um980()) {
            protocol_send_um980_rsp("", NULL, 0, false);
            return;
        }
        char cmd[256];
        if (extract_json_string(line, "cmd", cmd, sizeof(cmd)) && s_um980_cb) {
            s_um980_cb(cmd);
        }
        return;
    }
    if (line_is(line, "um980Baud")) {
        const char *p = strstr(line, "\"baud\"");
        if (!p) {
            protocol_send_um980_baud(s_hello_baud, false);
            return;
        }
        p = strchr(p, ':');
        if (!p) {
            protocol_send_um980_baud(s_hello_baud, false);
            return;
        }
        int baud = atoi(p + 1);
        if (s_um980_baud_cb) {
            s_um980_baud_cb(baud);
        } else {
            protocol_send_um980_baud(baud, false);
        }
        return;
    }
    if (line_is(line, "relaySet")) {
        bool found_pulse = false;
        bool found_ch = false;
        uint32_t pulse = extract_json_u32(line, "pulseMs", &found_pulse);
        uint32_t ch = extract_json_u32(line, "ch", &found_ch);
        if (found_pulse && pulse > 0 && found_ch && ch < 8 && s_relay_cb) {
            s_relay_cb((uint8_t)(1u << ch), (uint16_t)(pulse & 0xFFFF));
            protocol_send_relay(gpio_io_get_relays(), gpio_io_latched(), gpio_io_pulse_mask());
            return;
        }
        const char *p = strstr(line, "\"mask\"");
        if (!p) {
            return;
        }
        p = strchr(p, ':');
        if (!p) {
            return;
        }
        int mask = atoi(p + 1);
        if (s_relay_cb) {
            s_relay_cb((uint8_t)(mask & 0xFF), 0);
        }
        protocol_send_relay(gpio_io_get_relays(), gpio_io_latched(), gpio_io_pulse_mask());
    }
}

static uint16_t be16(const uint8_t *p)
{
    return (uint16_t)((p[0] << 8) | p[1]);
}

static uint32_t be32(const uint8_t *p)
{
    return ((uint32_t)p[0] << 24) | ((uint32_t)p[1] << 16) |
           ((uint32_t)p[2] << 8) | (uint32_t)p[3];
}

static void process_ota_frame(const uint8_t *payload, uint16_t plen)
{
    char err[64];
    if (!ota_write(payload, plen, err, sizeof(err))) {
        protocol_send_ota_ack("chunk", ota_bytes_written(), false, err[0] ? err : "write failed");
        s_ota_bin_mode = false;
        s_ota_frame_len = 0;
        return;
    }
    s_ota_chunks_since_ack++;
    bool complete = ota_bytes_written() >= ota_expected_size();
    if (complete || s_ota_chunks_since_ack >= s_ota_ack_every) {
        protocol_send_ota_ack("chunk", ota_bytes_written(), true, NULL);
        s_ota_chunks_since_ack = 0;
    }
    if (complete) {
        // Host will send otaEnd as NDJSON; leave binary mode.
        s_ota_bin_mode = false;
        s_ota_frame_len = 0;
        s_ota_wait_end = true;
        s_ota_wait_end_ms = mono_ms();
        s_bin_rx_ms = 0;
    }
}

static void feed_ota_byte(uint8_t b)
{
    if (s_ota_frame_len == 0) {
        if (b != OTA_FRAME_MAGIC0) {
            return; // resync
        }
        s_ota_frame[s_ota_frame_len++] = b;
        return;
    }
    if (s_ota_frame_len == 1) {
        if (b != OTA_FRAME_MAGIC_OTA) {
            s_ota_frame_len = (b == OTA_FRAME_MAGIC0) ? 1 : 0;
            if (s_ota_frame_len) s_ota_frame[0] = b;
            return;
        }
        s_ota_frame[s_ota_frame_len++] = b;
        return;
    }
    s_ota_frame[s_ota_frame_len++] = b;
    if (s_ota_frame_len < 4) {
        return;
    }
    uint16_t plen = be16(&s_ota_frame[2]);
    if (plen == 0 || plen > OTA_FRAME_MAX_PAYLOAD) {
        protocol_send_ota_ack("chunk", ota_bytes_written(), false, "bad len");
        ota_abort();
        s_ota_bin_mode = false;
        s_ota_frame_len = 0;
        return;
    }
    size_t need = 4u + (size_t)plen + 4u;
    if (s_ota_frame_len < need) {
        return;
    }
    const uint8_t *payload = &s_ota_frame[4];
    uint32_t got_crc = be32(&s_ota_frame[4 + plen]);
    uint32_t expect_crc = esp_crc32_le(0, payload, plen);
    if (got_crc != expect_crc) {
        protocol_send_ota_ack("chunk", ota_bytes_written(), false, "chunk crc");
        ota_abort();
        s_ota_bin_mode = false;
        s_ota_frame_len = 0;
        return;
    }
    mark_bin_rx();
    process_ota_frame(payload, plen);
    s_ota_frame_len = 0;
}

static void process_bridge_frame(const uint8_t *payload, uint16_t plen)
{
    if (!um980_uart_write_raw(payload, plen)) {
        protocol_send_um980_bridge_ack("chunk", false, "uart_write");
    }
}

void protocol_on_rx_bytes(const uint8_t *data, size_t len)
{
    for (size_t i = 0; i < len; i++) {
        if (s_ota_bin_mode) {
            feed_ota_byte(data[i]);
            continue;
        }
        if (s_bridge_bin_mode || s_can_light_mode) {
            uint8_t b = data[i];
            uint8_t *frame = s_bridge_frame;
            size_t *flen = &s_bridge_frame_len;
            /* A JSON line may span USB packets. Keep it until '\n'. */
            if (b == '{' && *flen > 0 &&
                (s_host_rx_ms == 0 || (uint32_t)(mono_ms() - s_host_rx_ms) > HOST_FRAME_GAP_MS)) {
                *flen = 0;
            }
            s_host_rx_ms = mono_ms();
            if (s_host_rx_ms == 0) s_host_rx_ms = 1;
            if (s_text_acc || (*flen == 0 && b == '{')) {
                if (!s_text_acc) {
                    s_line_len = 0;
                    s_text_acc = true;
                }
                if (b == '\n' || b == '\r') {
                    if (s_line_len > 0) {
                        s_line[s_line_len] = '\0';
                        handle_line(s_line);
                        s_line_len = 0;
                    }
                    s_text_acc = false;
                    continue;
                }
                if (s_line_len + 1 < sizeof(s_line)) {
                    s_line[s_line_len++] = (char)b;
                } else {
                    s_line_len = 0;
                    s_text_acc = false;
                }
                continue;
            }
            if (*flen == 0) {
                if (b != OTA_FRAME_MAGIC0) {
                    continue;
                }
                frame[(*flen)++] = b;
                continue;
            }
            if (*flen == 1) {
                if (b != OTA_FRAME_MAGIC1) {
                    *flen = (b == OTA_FRAME_MAGIC0) ? 1 : 0;
                    if (*flen) frame[0] = b;
                    continue;
                }
                frame[(*flen)++] = b;
                continue;
            }
            frame[(*flen)++] = b;
            if (*flen < 4) {
                continue;
            }
            uint16_t plen = be16(&frame[2]);
            if (plen == 0 || plen > OTA_FRAME_MAX_PAYLOAD) {
                *flen = 0;
                continue;
            }
            size_t need = 4u + (size_t)plen + 4u;
            if (*flen < need) {
                continue;
            }
            const uint8_t *payload = &frame[4];
            uint32_t got_crc = be32(&frame[4 + plen]);
            uint32_t expect_crc = esp_crc32_le(0, payload, plen);
            if (got_crc == expect_crc) {
                if (s_bridge_bin_mode) {
                    mark_bin_rx();
                    process_bridge_frame(payload, plen);
                } else {
                    apply_can_light_host_frame(payload, plen);
                }
            }
            *flen = 0;
            continue;
        }
        char c = (char)data[i];
        if (c == '\n' || c == '\r') {
            if (s_line_len > 0) {
                s_line[s_line_len] = '\0';
                handle_line(s_line);
                s_line_len = 0;
            }
            continue;
        }
        if (s_line_len + 1 < sizeof(s_line)) {
            s_line[s_line_len++] = c;
        } else {
            s_line_len = 0;
        }
    }
}
