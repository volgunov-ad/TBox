#pragma once

#include <stdbool.h>
#include <stdint.h>

/* Matches phone BLE layout / Monitor climateControlType. */
typedef enum {
    CLIMATE_HVAC_ORDINARY = 0, /* ordinary AC: knob + FrontOFF, no AUTO/SYNC */
    CLIMATE_HVAC_SINGLE = 1,   /* 1-zone climate: knob/FL, AUTO, no SYNC */
    CLIMATE_HVAC_DUAL = 2,     /* 2-zone: absolute L/R + SYNC */
} climate_hvac_type_t;

void climate_settings_init(void);

climate_hvac_type_t climate_settings_hvac_type(void);

/* Persists to NVS. Returns false if type invalid or NVS write failed. */
bool climate_settings_set_hvac_type(climate_hvac_type_t type);

bool climate_settings_is_dual(void);
bool climate_settings_is_ordinary(void);
bool climate_settings_uses_temp_knob(void);
