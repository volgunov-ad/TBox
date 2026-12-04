#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "lvgl.h"

#include "climate_model.h"

typedef struct {
    bool can_mode;
    bool sim_enabled;
    bool online;
    uint32_t frames;
    uint32_t dropped;
    uint32_t errors;
    size_t seen;
} climate_link_info_t;

void climate_view_create(lv_obj_t *parent);

/* Draw Vehicle, then Climate twice, while RGB scanout is still stopped.
 * Both framebuffers are left showing a finished Climate frame, and both
 * screens' glyphs are already in the font cache. */
void climate_view_warm_screens(lv_display_t *disp);

/* link == NULL is the PC simulator: controls stay active and the badge says SIM. */
void climate_view_refresh(const climate_state_t *state, const climate_link_info_t *link);
