# Changelog — Климат-дисплей (`firmware/esp32-climate-display`)

Версия прошивки: `CLIMATE_FW_VERSION` в `main/companion_link.h` (semver).
При выпуске поднять строку версии и дописать блок с тем же номером сверху.
Готовый комплект: `прошивка/` (после `idf.py build` обновить `.bin`).

0.2.8
1. Эксперимент против RGB drift: SPIRAM XIP (`CONFIG_SPIRAM_XIP_FROM_PSRAM` / `FETCH_INSTRUCTIONS` / `RODATA`) — код и rodata в PSRAM, чтобы flash/SD не глушили cache во время bounce ISR. PSRAM по-прежнему 40 МГц. Проверить soft-reset после прошивки и запись CAN на TF.

0.2.7
1. Откат settle/отложенного TWAI из 0.2.6: на стенде экран разъезжался и не принимал нажатия даже после cold power. Порядок старта снова как в 0.2.5 (CAN до RGB stream). Canlog TX (0.2.5) сохранён. В `прошивка/` — собранный **0.2.7**.

0.2.6
1. Старт TWAI/canproc после RGB stream + settle (~150 ms тишины и два refresh) — **регресс**, откатан в 0.2.7.

0.2.5
1. Запись CAN на TF включает собственные TX (кнопки `0x52F`), а не только RX.

0.2.4
1. Команды климата по `0x52F` как у штатного ГУ: разреженный IHU_5 (только меняемое поле), 3×100 ms; убран snapshot всего стейта в один кадр.

0.2.3
1. Правильный RGB/bounce путь: убран runtime `esp_cache_msync` из LVGL flush (bounce читает FB через DCache), `bb_mode=true`, `bb_invalidate_cache=0`, bounce 20 строк, `CONFIG_LCD_RGB_RESTART_IN_VSYNC`.
2. Оба RGB framebuffer получают Климат до и после старта потока (mirror fb0→fb1 + два live refresh) — иначе сдвиг держался, пока не открыть «Машина» и вернуться.

0.2.2
1. Картинка больше не дёргается на каждом принятом кадре (в т.ч. при 1 Гц `0x470`): `esp_cache_msync` по кускам с yield, бейдж без счётчика кадров, UI notify только для климата, телеметрия машины — тихо, bounce buffer 48 строк.

0.2.1
1. При потоке кадров на CAN картинка RGB больше не «съезжает»: в очередь UI только known ID, redraw только при реальном изменении состояния, bounce buffer 40 строк, очереди TWAI/soft 64.

0.2.0
1. Климат и страница «Машина» по картам MCU ГУ; статус с `0x470`, команды `0x52F`; запись CAN на TF; стабильный старт RGB/LVGL на Waveshare ESP32-S3-Touch-LCD-7.
