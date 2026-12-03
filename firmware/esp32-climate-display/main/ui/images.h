#ifndef EEZ_LVGL_UI_IMAGES_H
#define EEZ_LVGL_UI_IMAGES_H

#include "lvgl.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct _ext_img_desc_t {
    const char *name;
    const void *img_dsc;
} ext_img_desc_t;

extern const ext_img_desc_t images[1];

#ifdef __cplusplus
}
#endif

#endif /*EEZ_LVGL_UI_IMAGES_H*/
