#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "driver/twai.h"
#include "esp_err.h"

#define CAN_LOG_MAX_FILE_BYTES (5u * 1024u * 1024u)
#define CAN_LOG_MAX_FILES 50
#define CAN_LOG_MIN_FREE_BYTES (1u * 1024u * 1024u)

typedef enum {
    CAN_LOG_STATE_OFF = 0,
    CAN_LOG_STATE_NO_CARD,
    CAN_LOG_STATE_LOW_SPACE,
    CAN_LOG_STATE_ERROR,
    CAN_LOG_STATE_RECORDING,
} can_log_state_t;

typedef struct {
    can_log_state_t state;
    bool enabled;
    uint32_t written;
    uint32_t dropped;
    uint32_t file_index;
    uint32_t file_bytes;
    uint64_t free_bytes;
    char file_name[32];
    char detail[48];
} can_log_status_t;

esp_err_t can_log_init(void);

/* Toggle recording. Returns the resulting enabled state. */
bool can_log_set_enabled(bool enabled);
bool can_log_is_enabled(void);

void can_log_get_status(can_log_status_t *out);

/* Non-blocking: update in-memory last-frame table (RX). Written to SD as a
 * full ID snapshot once per second while recording. */
void can_log_on_frame(const twai_message_t *msg);

/* Non-blocking: own TX — update the table and enqueue an immediate line so
 * sparse pulses (IHU_5 0x52F) are not lost between 1 Hz snapshots. */
void can_log_on_tx(const twai_message_t *msg);
