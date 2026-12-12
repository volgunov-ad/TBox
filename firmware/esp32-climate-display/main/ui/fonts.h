#ifndef EEZ_LVGL_UI_FONTS_H
#define EEZ_LVGL_UI_FONTS_H

#include "lvgl.h"

/* Montserrat Medium, bpp 4, with Russian letters. screens.c (EEZ) still
 * names the built-in Latin fonts; these macros point those names here so
 * Cyrillic labels render. Regenerating the EEZ project keeps this block
 * via the fonts.h template in eez/climate-display.eez-project. */
LV_FONT_DECLARE(lv_font_montserrat_16_cyr)
LV_FONT_DECLARE(lv_font_montserrat_20_cyr)
LV_FONT_DECLARE(lv_font_montserrat_24_cyr)
LV_FONT_DECLARE(lv_font_montserrat_32_cyr)
LV_FONT_DECLARE(lv_font_montserrat_48_cyr)

#define lv_font_montserrat_16 lv_font_montserrat_16_cyr
#define lv_font_montserrat_20 lv_font_montserrat_20_cyr
#define lv_font_montserrat_24 lv_font_montserrat_24_cyr
#define lv_font_montserrat_32 lv_font_montserrat_32_cyr
#define lv_font_montserrat_48 lv_font_montserrat_48_cyr

#endif /*EEZ_LVGL_UI_FONTS_H*/
