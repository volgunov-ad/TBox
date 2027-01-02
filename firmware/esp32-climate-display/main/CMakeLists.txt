idf_component_register(
    SRCS "main.c" "board_bsp.c" "can_decode.c" "can_link.c" "can_log.c" "can_map.c"
        "climate_model.c" "climate_settings.c" "climate_view.c" "companion_link.c" "sd_card.c"
        "ui/ui.c" "ui/screens.c" "ui/images.c" "ui/styles.c"
        "ui/fonts/lv_font_montserrat_16_cyr.c" "ui/fonts/lv_font_montserrat_20_cyr.c"
        "ui/fonts/lv_font_montserrat_24_cyr.c" "ui/fonts/lv_font_montserrat_32_cyr.c"
        "ui/fonts/lv_font_montserrat_48_cyr.c"
    INCLUDE_DIRS "."
    REQUIRES driver esp_timer esp_lcd esp_mm fatfs json nvs_flash sdmmc
)
