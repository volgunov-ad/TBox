# Changelog — Климат-дисплей (`firmware/esp32-climate-display`)

Версия прошивки: `CLIMATE_FW_VERSION` в `main/companion_link.h` (semver).
При выпуске поднять строку версии и дописать блок с тем же номером сверху.
Готовый комплект: `прошивка/` (после `idf.py build` обновить `.bin`).

0.2.18
1. UI: не чаще одного `climate_view_refresh` за 250 ms (было 80 ms) — меньше LVGL/bounce нагрузки при частых climate notify.
2. Экран «Машина»: декод TBM `CanFramesProcess` (все уверенные поля) вместо MCU DWARF CanRx; прокручиваемый список.
3. Canlog: в RAM таблица последнего кадра на CAN ID; раз в 1 с полный срез в файл (тот же формат строки). Свои TX (`0x52F`) — сразу отдельной строкой.
4. Климат info: салон/улица (`0x535`), AQ (`0x53A`), сиденья (`0x5C4`) из TBM; сиденья больше не из MCU `0x470`.
5. Климат-панель: убран декод `0x470` и переключатель «статус/кадр 52F»; картинка только sticky `0x52F` (idle/нули не затирают модель).
6. В `прошивка/` — собранный **0.2.18** (CI).

0.2.17
1. Часы ГУ: декод `IHU_7` (`0x453`) → дата/время на экранах «Климат» и «Машина». Нет кадра или тишина >1 мин — лейбл скрыт. Без LVGL wake на каждый `0x453`.
2. Canlog: строка `ms wallclock id dlc data…` — `wallclock` = `YYYY-MM-DDTHH:MM:SS` из IHU_7 (свежее ≤1 мин) или `-`; `ms` как раньше (uptime). Кадр `0x453` декодируется в RX до canproc, чтобы в своей строке не было `-`/старой секунды.
3. В `прошивка/` — собранный **0.2.17** (CI).

0.2.16
1. По видео 0.2.15 с шиной: после старта UI ещё терпимо, в момент первого `CAN приём` — сильный ghosting/сдвиг. После BL +800 ms до TWAI; 1.5 с без climate→LVGL wake на RX; `canrx` prio 2 (ниже LVGL).
2. В `прошивка/` — собранный **0.2.16** (CI).

0.2.15
1. На экранах «Климат» и «Машина» — версия прошивки (`fw_version` / `fw_version_v` из `CLIMATE_FW_VERSION`). EEZ + `main/ui/` в синхроне.
2. В `прошивка/` — собранный **0.2.15** (CI).

0.2.14
1. Стенд: без CAN старт чистый, с шиной — артефакты. TWAI/`canproc`/`can_log` стартуют **после** warm+settle+BL (не как 0.2.6 mid-settle). EXIO5 mux по-прежнему рано. I2C+BL off **до** `panel_init` (короткий синий POR на 0.2.13).
2. В `прошивка/` — собранный **0.2.14** (CI).

0.2.13
1. По видео cold-start (0.2.12): пустой синий ~2 с — TP dance `0x2C`/`0x2E` включал EXIO2; моргание при первом свете — live flush + короткий wait до BL. Теперь: BL off сразу после I2C (до dance), dance `0x28`/`0x2A` без подсветки, restore EXIO; после start ~150 ms → один flush в темноте → ещё **200 ms** → BL on.
2. В `прошивка/` — собранный **0.2.13** (CI).

0.2.12
1. Старт без видимых морганий/сдвигов: подсветка EXIO2 выключена, пока оба FB не прогреты и RGB stream не «отстоялся»; убраны два немедленных полных `lv_refr_now` после `panel_start` (они дрались с bounce EOF и давали blink/shift на 0.2.11). Офлайн warm+mirror → start → ~120 ms тишины → один live flush → подсветка вкл. TWAI не откладываем (регресс 0.2.6).
2. В `прошивка/` — собранный **0.2.12** (CI).

0.2.11
1. Целевой ESP-IDF: **v5.5.5** (CI + README). Старый патч v5.5.1 EOF убран.
2. Новый патч `patches/esp-idf-v5.5.5-rgb-full-restart.patch`: IDFGH-18602 (`bb_eof_count != expect`), IDFGH-18263 (всегда сброс счётчика), **IDFGH-18722** — из `try_restart` полный `lcd_rgb_panel_start_transmission` (IRAM) вместо `dma_restart_link` (~16 px залипающий сдвиг после underrun).
3. `CONFIG_LCD_RGB_RESTART_IN_VSYNC` выключен (полный restart каждый VSYNC тяжёлый и всё равно шёл через restart_link). Включён `CONFIG_LCD_RGB_ISR_IRAM_SAFE`. Bounce 30 строк.
4. В `прошивка/` — собранный **0.2.11** (CI IDF v5.5.5 + патч full-restart).

0.2.10
1. Патч ESP-IDF v5.5.1 `esp_lcd` RGB EOF (IDFGH-18602 / PR #19350): в `try_restart` всегда сбрасывается `bb_eof_count`, сравнение EOF через `!=` вне `RESTART_IN_VSYNC`. CI/локально: `scripts/apply_idf_patches.sh` + `patches/esp-idf-v5.5.1-rgb-eof-count.patch`. Цель — реже залипать bounce после underrun при `CONFIG_LCD_RGB_RESTART_IN_VSYNC`. В `прошивка/` — собранный **0.2.10**.

0.2.9
1. Откат SPIRAM XIP из 0.2.8: на стенде картинка съезжала и после cold power. Код снова только во flash, как в 0.2.7. В `прошивка/` — бинарник **0.2.7** (прошить сразу); CI-сборка 0.2.9 без XIP — следом.

0.2.8
1. SPIRAM XIP (`CONFIG_SPIRAM_XIP_FROM_PSRAM` / `FETCH_INSTRUCTIONS` / `RODATA`) — **регресс** (стойкий разъезд), откатан в 0.2.9.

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
