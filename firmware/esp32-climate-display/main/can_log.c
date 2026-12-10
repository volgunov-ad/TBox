#include "can_log.h"

#include "can_decode.h"
#include "can_map.h"
#include "sd_card.h"

#include "esp_check.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/semphr.h"
#include "freertos/task.h"

#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

static const char *TAG = "can_log";

#define CAN_LOG_DIR SD_CARD_MOUNT_POINT "/canlog"
#define CAN_LOG_QUEUE_LEN 256
#define CAN_LOG_FLUSH_EVERY 64

typedef struct {
    int64_t ts_us;
    uint32_t id;
    uint8_t dlc;
    uint8_t extd;
    uint8_t data[8];
    uint8_t clock_valid;
    can_map_clock_t clock;
} can_log_frame_t;

static QueueHandle_t s_queue = NULL;
static SemaphoreHandle_t s_lock = NULL;
static TaskHandle_t s_task = NULL;

static volatile bool s_enabled = false;
static volatile can_log_state_t s_state = CAN_LOG_STATE_OFF;
static volatile uint32_t s_written = 0;
static volatile uint32_t s_dropped = 0;
static uint32_t s_file_index = 0;
static uint32_t s_file_bytes = 0;
static uint64_t s_free_bytes = 0;
static char s_file_name[32];
static char s_detail[48];
static FILE *s_file = NULL;
static uint32_t s_since_flush = 0;

static void set_detail(const char *text)
{
    if (text == NULL) {
        s_detail[0] = '\0';
        return;
    }
    snprintf(s_detail, sizeof(s_detail), "%s", text);
}

static int cmp_names(const void *a, const void *b)
{
    return strcmp(*(const char *const *)a, *(const char *const *)b);
}

static esp_err_t ensure_dir(void)
{
    struct stat st;
    if (stat(CAN_LOG_DIR, &st) == 0) {
        if (S_ISDIR(st.st_mode)) {
            return ESP_OK;
        }
        return ESP_ERR_INVALID_STATE;
    }
    if (mkdir(CAN_LOG_DIR, 0775) != 0) {
        return ESP_FAIL;
    }
    return ESP_OK;
}

static void prune_old_files(void)
{
    DIR *dir = opendir(CAN_LOG_DIR);
    if (dir == NULL) {
        return;
    }

    char **names = NULL;
    size_t count = 0;
    size_t cap = 0;
    uint32_t max_idx = 0;

    struct dirent *ent;
    while ((ent = readdir(dir)) != NULL) {
        unsigned idx = 0;
        if (sscanf(ent->d_name, "can_%u.txt", &idx) != 1) {
            continue;
        }
        if (idx > max_idx) {
            max_idx = idx;
        }
        if (count == cap) {
            size_t ncap = cap == 0 ? 16 : cap * 2;
            char **nn = realloc(names, ncap * sizeof(char *));
            if (nn == NULL) {
                break;
            }
            names = nn;
            cap = ncap;
        }
        names[count] = strdup(ent->d_name);
        if (names[count] == NULL) {
            break;
        }
        count++;
    }
    closedir(dir);

    if (max_idx > s_file_index) {
        s_file_index = max_idx;
    }

    /* Leave room for the file we are about to open. */
    if (names != NULL && count >= CAN_LOG_MAX_FILES) {
        qsort(names, count, sizeof(char *), cmp_names);
        size_t keep = CAN_LOG_MAX_FILES > 0 ? (CAN_LOG_MAX_FILES - 1) : 0;
        size_t remove_n = count > keep ? count - keep : 0;
        for (size_t i = 0; i < remove_n; i++) {
            char path[96];
            snprintf(path, sizeof(path), "%s/%s", CAN_LOG_DIR, names[i]);
            unlink(path);
        }
    }

    if (names != NULL) {
        for (size_t i = 0; i < count; i++) {
            free(names[i]);
        }
        free(names);
    }
}

static void close_file(void)
{
    if (s_file != NULL) {
        fflush(s_file);
        fclose(s_file);
        s_file = NULL;
    }
    s_file_bytes = 0;
    s_since_flush = 0;
    s_file_name[0] = '\0';
}

static bool refresh_free(void)
{
    uint64_t free_b = 0;
    if (sd_card_free_bytes(&free_b, NULL) != ESP_OK) {
        s_free_bytes = 0;
        return false;
    }
    s_free_bytes = free_b;
    return true;
}

static bool open_next_file(void)
{
    close_file();
    if (!refresh_free() || s_free_bytes < CAN_LOG_MIN_FREE_BYTES) {
        s_state = CAN_LOG_STATE_LOW_SPACE;
        set_detail("мало места");
        return false;
    }

    prune_old_files();
    /* After prune, still at most 50; next index is one past highest seen. */
    s_file_index++;
    snprintf(s_file_name, sizeof(s_file_name), "can_%06lu.txt", (unsigned long)s_file_index);

    char path[96];
    snprintf(path, sizeof(path), "%s/%s", CAN_LOG_DIR, s_file_name);
    s_file = fopen(path, "wb");
    if (s_file == NULL) {
        s_state = CAN_LOG_STATE_ERROR;
        set_detail("ошибка файла");
        s_file_name[0] = '\0';
        return false;
    }

    s_file_bytes = 0;
    s_state = CAN_LOG_STATE_RECORDING;
    set_detail(s_file_name);
    ESP_LOGI(TAG, "recording %s", path);
    return true;
}

static void stop_recording(can_log_state_t state, const char *detail)
{
    close_file();
    s_enabled = false;
    s_state = state;
    set_detail(detail);
    sd_card_unmount();
}

static bool start_recording(void)
{
    esp_err_t err = sd_card_mount();
    if (err != ESP_OK) {
        s_enabled = false;
        s_state = CAN_LOG_STATE_NO_CARD;
        set_detail("нет карты");
        return false;
    }
    if (ensure_dir() != ESP_OK) {
        stop_recording(CAN_LOG_STATE_ERROR, "ошибка папки");
        return false;
    }
    if (!refresh_free() || s_free_bytes < CAN_LOG_MIN_FREE_BYTES) {
        stop_recording(CAN_LOG_STATE_LOW_SPACE, "мало места");
        return false;
    }
    prune_old_files();
    s_enabled = true;
    if (!open_next_file()) {
        stop_recording(s_state, s_detail);
        return false;
    }
    return true;
}

static void write_frame(const can_log_frame_t *fr)
{
    if (s_file == NULL) {
        return;
    }
    if (s_file_bytes >= CAN_LOG_MAX_FILE_BYTES) {
        if (!open_next_file()) {
            stop_recording(s_state, s_detail);
            return;
        }
    }
    /* Free-space probe is relatively expensive; do it every flush window. */
    if (s_since_flush == 0) {
        if (!refresh_free() || s_free_bytes < CAN_LOG_MIN_FREE_BYTES) {
            stop_recording(CAN_LOG_STATE_LOW_SPACE, "мало места");
            return;
        }
    }

    /* ms wallclock id dlc data… — wallclock is one token (ISO) or "-" if unknown. */
    char line[128];
    int n;
    if (fr->clock_valid) {
        n = snprintf(line, sizeof(line),
                     "%llu %04u-%02u-%02uT%02u:%02u:%02u %03lX %u",
                     (unsigned long long)(fr->ts_us / 1000),
                     (unsigned)fr->clock.year,
                     (unsigned)fr->clock.month,
                     (unsigned)fr->clock.day,
                     (unsigned)fr->clock.hour,
                     (unsigned)fr->clock.minute,
                     (unsigned)fr->clock.second,
                     (unsigned long)fr->id,
                     (unsigned)fr->dlc);
    } else {
        n = snprintf(line, sizeof(line), "%llu - %03lX %u",
                     (unsigned long long)(fr->ts_us / 1000),
                     (unsigned long)fr->id,
                     (unsigned)fr->dlc);
    }
    if (n < 0) {
        return;
    }
    for (uint8_t i = 0; i < fr->dlc && i < 8; i++) {
        int m = snprintf(line + n, sizeof(line) - (size_t)n, " %02X", fr->data[i]);
        if (m < 0) {
            return;
        }
        n += m;
    }
    if ((size_t)n + 2 >= sizeof(line)) {
        return;
    }
    line[n++] = '\n';
    line[n] = '\0';

    size_t wrote = fwrite(line, 1, (size_t)n, s_file);
    if (wrote != (size_t)n) {
        stop_recording(CAN_LOG_STATE_ERROR, "ошибка записи");
        return;
    }
    s_file_bytes += (uint32_t)wrote;
    s_written++;
    s_since_flush++;
    if (s_since_flush >= CAN_LOG_FLUSH_EVERY) {
        fflush(s_file);
        s_since_flush = 0;
    }
}

static void can_log_task(void *arg)
{
    (void)arg;
    can_log_frame_t fr;
    for (;;) {
        if (xQueueReceive(s_queue, &fr, pdMS_TO_TICKS(500)) != pdTRUE) {
            continue;
        }
        if (s_lock == NULL) {
            continue;
        }
        xSemaphoreTake(s_lock, portMAX_DELAY);
        if (s_enabled && s_file != NULL) {
            write_frame(&fr);
        }
        xSemaphoreGive(s_lock);
    }
}

esp_err_t can_log_init(void)
{
    if (s_queue != NULL) {
        return ESP_OK;
    }
    s_lock = xSemaphoreCreateMutex();
    if (s_lock == NULL) {
        return ESP_ERR_NO_MEM;
    }
    s_queue = xQueueCreate(CAN_LOG_QUEUE_LEN, sizeof(can_log_frame_t));
    if (s_queue == NULL) {
        return ESP_ERR_NO_MEM;
    }
    set_detail("выкл");
    if (xTaskCreate(can_log_task, "canlog", 6144, NULL, 2, &s_task) != pdPASS) {
        return ESP_ERR_NO_MEM;
    }
    return ESP_OK;
}

bool can_log_set_enabled(bool enabled)
{
    if (s_lock == NULL) {
        return false;
    }
    xSemaphoreTake(s_lock, portMAX_DELAY);
    bool result = false;
    if (!enabled) {
        if (s_enabled || s_file != NULL || sd_card_mounted()) {
            stop_recording(CAN_LOG_STATE_OFF, "выкл");
        } else {
            s_state = CAN_LOG_STATE_OFF;
            set_detail("выкл");
        }
        result = false;
    } else {
        result = start_recording();
    }
    xSemaphoreGive(s_lock);
    return result;
}

bool can_log_is_enabled(void)
{
    return s_enabled;
}

void can_log_get_status(can_log_status_t *out)
{
    if (out == NULL) {
        return;
    }
    out->state = s_state;
    out->enabled = s_enabled;
    out->written = s_written;
    out->dropped = s_dropped;
    out->file_index = s_file_index;
    out->file_bytes = s_file_bytes;
    out->free_bytes = s_free_bytes;
    snprintf(out->file_name, sizeof(out->file_name), "%s", s_file_name);
    snprintf(out->detail, sizeof(out->detail), "%s", s_detail);
}

void can_log_on_frame(const twai_message_t *msg)
{
    if (!s_enabled || msg == NULL || s_queue == NULL) {
        return;
    }
    can_log_frame_t fr = {
        .ts_us = esp_timer_get_time(),
        .id = msg->identifier,
        .dlc = msg->data_length_code > 8 ? 8 : msg->data_length_code,
        .extd = msg->extd ? 1 : 0,
        .clock_valid = 0,
    };
    memcpy(fr.data, msg->data, fr.dlc);
    /* RX logs before canproc applies the frame. Decode 0x453 from this
     * payload so the IHU_7 line itself carries the right wallclock, and note
     * it for following frames in the same burst. */
    if (!msg->extd && msg->identifier == 0x453u) {
        can_ihu7_clock_t decoded;
        if (can_decode_ihu7_clock(fr.data, fr.dlc, &decoded)) {
            fr.clock_valid = 1;
            fr.clock.hour = decoded.hour;
            fr.clock.minute = decoded.minute;
            fr.clock.second = decoded.second;
            fr.clock.day = decoded.day;
            fr.clock.month = decoded.month;
            fr.clock.year = decoded.year;
            can_map_clock_note(&fr.clock);
        }
    } else {
        can_map_clock_t clk;
        if (can_map_clock_get(&clk)) {
            fr.clock_valid = 1;
            fr.clock = clk;
        }
    }
    if (xQueueSend(s_queue, &fr, 0) != pdTRUE) {
        s_dropped++;
    }
}
