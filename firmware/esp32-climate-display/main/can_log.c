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
#define CAN_LOG_TABLE_CAP 128
#define CAN_LOG_TX_QUEUE_LEN 32
#define CAN_LOG_SNAP_US (1000000LL)

typedef struct {
    uint32_t id;
    uint8_t dlc;
    uint8_t valid;
    uint8_t data[8];
} can_log_slot_t;

typedef struct {
    int64_t ts_us;
    uint32_t id;
    uint8_t dlc;
    uint8_t clock_valid;
    uint8_t data[8];
    can_map_clock_t clock;
} can_log_line_t;

static QueueHandle_t s_tx_queue = NULL;
static SemaphoreHandle_t s_lock = NULL;
static SemaphoreHandle_t s_table_lock = NULL;
static TaskHandle_t s_task = NULL;

static can_log_slot_t s_table[CAN_LOG_TABLE_CAP];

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

static int cmp_slots_id(const void *a, const void *b)
{
    const can_log_slot_t *sa = a;
    const can_log_slot_t *sb = b;
    if (sa->id < sb->id) {
        return -1;
    }
    if (sa->id > sb->id) {
        return 1;
    }
    return 0;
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

static void table_clear(void)
{
    if (s_table_lock == NULL) {
        memset(s_table, 0, sizeof(s_table));
        return;
    }
    xSemaphoreTake(s_table_lock, portMAX_DELAY);
    memset(s_table, 0, sizeof(s_table));
    xSemaphoreGive(s_table_lock);
}

static bool table_upsert(uint32_t id, const uint8_t *data, uint8_t dlc)
{
    if (s_table_lock == NULL || data == NULL) {
        return false;
    }
    if (dlc > 8) {
        dlc = 8;
    }
    if (xSemaphoreTake(s_table_lock, 0) != pdTRUE) {
        /* Rare contention with snap copy — count as drop rather than block RX. */
        s_dropped++;
        return false;
    }
    int free_i = -1;
    for (int i = 0; i < CAN_LOG_TABLE_CAP; i++) {
        if (s_table[i].valid && s_table[i].id == id) {
            s_table[i].dlc = dlc;
            memcpy(s_table[i].data, data, dlc);
            if (dlc < 8) {
                memset(s_table[i].data + dlc, 0, (size_t)(8 - dlc));
            }
            xSemaphoreGive(s_table_lock);
            return true;
        }
        if (!s_table[i].valid && free_i < 0) {
            free_i = i;
        }
    }
    if (free_i < 0) {
        xSemaphoreGive(s_table_lock);
        s_dropped++;
        return false;
    }
    s_table[free_i].id = id;
    s_table[free_i].dlc = dlc;
    s_table[free_i].valid = 1;
    memcpy(s_table[free_i].data, data, dlc);
    if (dlc < 8) {
        memset(s_table[free_i].data + dlc, 0, (size_t)(8 - dlc));
    }
    xSemaphoreGive(s_table_lock);
    return true;
}

static size_t table_copy_sorted(can_log_slot_t *out, size_t cap)
{
    size_t n = 0;
    if (s_table_lock == NULL || out == NULL || cap == 0) {
        return 0;
    }
    xSemaphoreTake(s_table_lock, portMAX_DELAY);
    for (int i = 0; i < CAN_LOG_TABLE_CAP && n < cap; i++) {
        if (s_table[i].valid) {
            out[n++] = s_table[i];
        }
    }
    xSemaphoreGive(s_table_lock);
    if (n > 1) {
        qsort(out, n, sizeof(can_log_slot_t), cmp_slots_id);
    }
    return n;
}

static void close_file(void)
{
    if (s_file != NULL) {
        fflush(s_file);
        fclose(s_file);
        s_file = NULL;
    }
    s_file_bytes = 0;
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
    table_clear();
    if (s_tx_queue != NULL) {
        xQueueReset(s_tx_queue);
    }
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
    table_clear();
    if (s_tx_queue != NULL) {
        xQueueReset(s_tx_queue);
    }
    s_enabled = true;
    if (!open_next_file()) {
        stop_recording(s_state, s_detail);
        return false;
    }
    return true;
}

static void fill_clock(can_log_line_t *line, uint32_t id, const uint8_t *data, uint8_t dlc)
{
    line->clock_valid = 0;
    if (id == 0x453u && data != NULL) {
        can_ihu7_clock_t decoded;
        if (can_decode_ihu7_clock(data, dlc, &decoded)) {
            line->clock_valid = 1;
            line->clock.hour = decoded.hour;
            line->clock.minute = decoded.minute;
            line->clock.second = decoded.second;
            line->clock.day = decoded.day;
            line->clock.month = decoded.month;
            line->clock.year = decoded.year;
            can_map_clock_note(&line->clock);
            return;
        }
    }
    can_map_clock_t clk;
    if (can_map_clock_get(&clk)) {
        line->clock_valid = 1;
        line->clock = clk;
    }
}

static void write_line(const can_log_line_t *fr)
{
    if (s_file == NULL || fr == NULL) {
        return;
    }
    if (s_file_bytes >= CAN_LOG_MAX_FILE_BYTES) {
        if (!open_next_file()) {
            stop_recording(s_state, s_detail);
            return;
        }
    }

    /* ms wallclock id dlc data… — same tokens as before; snap shares one ms. */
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
}

static void write_snapshot(int64_t ts_us)
{
    if (s_file == NULL) {
        return;
    }
    if (!refresh_free() || s_free_bytes < CAN_LOG_MIN_FREE_BYTES) {
        stop_recording(CAN_LOG_STATE_LOW_SPACE, "мало места");
        return;
    }

    can_log_slot_t snap[CAN_LOG_TABLE_CAP];
    size_t n = table_copy_sorted(snap, CAN_LOG_TABLE_CAP);
    if (n == 0) {
        return;
    }

    can_log_line_t line = {
        .ts_us = ts_us,
    };
    fill_clock(&line, 0, NULL, 0);
    /* fill_clock with id 0 only pulls can_map clock — good for the whole snap. */
    for (size_t i = 0; i < n; i++) {
        if (!s_enabled || s_file == NULL) {
            return;
        }
        line.id = snap[i].id;
        line.dlc = snap[i].dlc;
        memcpy(line.data, snap[i].data, 8);
        if (snap[i].id == 0x453u) {
            fill_clock(&line, 0x453u, snap[i].data, snap[i].dlc);
        }
        write_line(&line);
    }
    if (s_file != NULL) {
        fflush(s_file);
    }
}

static void can_log_task(void *arg)
{
    (void)arg;
    can_log_line_t fr;
    int64_t next_snap_us = esp_timer_get_time() + CAN_LOG_SNAP_US;
    for (;;) {
        int64_t now = esp_timer_get_time();
        int64_t wait_us = next_snap_us - now;
        TickType_t wait_ticks = pdMS_TO_TICKS(50);
        if (wait_us > 0 && wait_us < 200000) {
            wait_ticks = pdMS_TO_TICKS((uint32_t)(wait_us / 1000) + 1u);
        }

        if (s_tx_queue != NULL &&
            xQueueReceive(s_tx_queue, &fr, wait_ticks) == pdTRUE) {
            if (s_lock != NULL) {
                xSemaphoreTake(s_lock, portMAX_DELAY);
                if (s_enabled && s_file != NULL) {
                    write_line(&fr);
                    fflush(s_file);
                }
                xSemaphoreGive(s_lock);
            }
        }

        now = esp_timer_get_time();
        if (now >= next_snap_us) {
            if (s_lock != NULL) {
                xSemaphoreTake(s_lock, portMAX_DELAY);
                if (s_enabled && s_file != NULL) {
                    write_snapshot(now);
                }
                xSemaphoreGive(s_lock);
            }
            next_snap_us = now + CAN_LOG_SNAP_US;
        }
    }
}

static void note_ihu7_from_frame(uint32_t id, const uint8_t *data, uint8_t dlc)
{
    if (id != 0x453u || data == NULL) {
        return;
    }
    can_ihu7_clock_t decoded;
    if (can_decode_ihu7_clock(data, dlc, &decoded)) {
        can_map_clock_t clk = {
            .hour = decoded.hour,
            .minute = decoded.minute,
            .second = decoded.second,
            .day = decoded.day,
            .month = decoded.month,
            .year = decoded.year,
        };
        can_map_clock_note(&clk);
    }
}

esp_err_t can_log_init(void)
{
    if (s_tx_queue != NULL) {
        return ESP_OK;
    }
    s_lock = xSemaphoreCreateMutex();
    if (s_lock == NULL) {
        return ESP_ERR_NO_MEM;
    }
    s_table_lock = xSemaphoreCreateMutex();
    if (s_table_lock == NULL) {
        return ESP_ERR_NO_MEM;
    }
    s_tx_queue = xQueueCreate(CAN_LOG_TX_QUEUE_LEN, sizeof(can_log_line_t));
    if (s_tx_queue == NULL) {
        return ESP_ERR_NO_MEM;
    }
    memset(s_table, 0, sizeof(s_table));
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
    if (!s_enabled || msg == NULL || msg->extd) {
        return;
    }
    uint8_t dlc = msg->data_length_code > 8 ? 8 : msg->data_length_code;
    note_ihu7_from_frame(msg->identifier, msg->data, dlc);
    table_upsert(msg->identifier, msg->data, dlc);
}

void can_log_on_tx(const twai_message_t *msg)
{
    if (!s_enabled || msg == NULL || s_tx_queue == NULL || msg->extd) {
        return;
    }
    uint8_t dlc = msg->data_length_code > 8 ? 8 : msg->data_length_code;
    /* Keep last TX in the 1 Hz table too; also write immediately so sparse
     * 0x52F button pulses are not lost between snapshots. */
    table_upsert(msg->identifier, msg->data, dlc);

    can_log_line_t fr = {
        .ts_us = esp_timer_get_time(),
        .id = msg->identifier,
        .dlc = dlc,
    };
    memcpy(fr.data, msg->data, dlc);
    fill_clock(&fr, msg->identifier, msg->data, dlc);
    if (xQueueSend(s_tx_queue, &fr, 0) != pdTRUE) {
        s_dropped++;
    }
}
