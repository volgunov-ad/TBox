# Климат-дисплей (esp32-climate-display)

Прошивка для **Waveshare ESP32-S3-Touch-LCD-7** (7" 800×480 ST7262, GT911, ESP32-S3 N16R8):
экран климата Jetour Dashing. Отдельный вид компаньона — в hello передаётся `"kind":"display"`.
**Без реле и без входов** — GPIO платы заняты RGB-панелью и тачем.

Версия: `CLIMATE_FW_VERSION` в `main/companion_link.h`; история — [Changelog.dm](Changelog.dm).
Отпечатки TX штатного ГУ (какие кадры слать с панели) —
[docs/HU_CAN_TX_COMMAND_FINGERPRINTS_RU.md](../../docs/HU_CAN_TX_COMMAND_FINGERPRINTS_RU.md).

## Железо

- RGB-панель ST7262: pclk 16 МГц, тайминги hsync 4/8/8, vsync 4/8/8, RGB565, 2 framebuffer в PSRAM.
  Bounce buffer 30 строк во внутренней RAM (поле — пиксели; в демо Waveshare часто
  передают байты). Десяти строк не хватает на первый экран; 20 было минимумом.
  Код и константы остаются во flash, не в PSRAM.
  Развёртка стартует после того, как «Климат» и «Машина» уже нарисованы в оба кадра: иначе первый показ климата пишется в буфер, который DMA уже читает, и помехи держатся, пока не открыть второй экран.
  Оба кадра перед стартом заливаются чёрным; warm-draw без swap красит только fb0,
  поэтому fb0 зеркалится в fb1. Подсветка (EXIO2) гасится в `board_bsp_init`
  **до** `panel_init` (0.2.14; dance без EXIO2). Включается после settle +
  flush в темноте + 200 ms.   TWAI стартует только после этого (+800 ms; 0.2.16) — с шиной CAN ранний
  RX + LVGL wake на первом `CAN приём` давали ghosting (0.2.15). Первые 1.5 с
  climate→UI без wake; `canrx` ниже LVGL. Runtime LVGL flush — `esp_lvgl_port`
  без `esp_cache_msync`
  (bounce копирует FB через DCache; C2M на каждый redraw давал сдвиг). Tear-avoid
  ждёт `on_bounce_frame_finish` (`bb_mode`). Bounce 30 строк. `RESTART_IN_VSYNC`
  **выключен**: на ESP32-S3 каждый VSYNC шёл через `dma_restart_link` (~17 px
  skip) и после underrun картинка залипала со сдвигом (IDFGH-18722).
  Отложенный старт TWAI mid-settle + тяжёлый redraw (0.2.6) дал стойкий
  разъезд и «мёртвый» тач — откатан в 0.2.7. 0.2.14 снова откладывает TWAI,
  но только до после warm+settle+BL on (стенд: без шины чисто, с шиной — нет).
  SPIRAM XIP (0.2.8) на этой плате тоже дал стойкий разъезд после cold power —
  откатан в 0.2.9. Код и константы остаются во flash, PSRAM только под framebuffer.
  Сборка на **ESP-IDF v5.5.5**. Перед `idf.py build` —
  `scripts/apply_idf_patches.sh` +
  `patches/esp-idf-v5.5.5-rgb-full-restart.patch`: IDFGH-18602 (`!=` EOF) +
  IDFGH-18263 (всегда сброс `bb_eof_count`) + IDFGH-18722 (из `try_restart` —
  полный `lcd_rgb_panel_start_transmission` вместо restart_link).
  Пины: VSYNC=3, HSYNC=46, DE=5, PCLK=7, DATA0..15 = 14,38,18,17,10,39,0,45,48,47,21,1,2,42,41,40.
- I2C0: SDA=8, SCL=9, 400 кГц. CH422G: режим выходов `0x01→0x24`, регистр выходов по `0x38`
  (7-bit): reset-танец тача `0x2C` → GPIO4 low → `0x2E`; мультиплексор USB/CAN на EXIO5,
  SD_CS на EXIO4 (active low). База EXIO1|2|3 = `0x0E`, без карты EXIO4 высокий:
  `0x1E` = USB+подсветка, `0x3E` = CAN+подсветка; при записи CAN на TF EXIO4 низкий
  (`0x2E` в режиме CAN).
- TF-слот SPI: MOSI=GPIO11, SCK=GPIO12, MISO=GPIO13, CS=CH422G EXIO4. Карта FAT32.
- GT911: адрес 0x5D выбирается низким уровнем GPIO4 (TP_IRQ) на время сброса EXIO1.
  После сброса GPIO4 отпускается во вход: это линия прерывания, её нельзя держать выходом.
- **CAN** платы: TX=GPIO20, RX=GPIO19, 500 кбит/с, режим NORMAL.
  При приёме CAN картинка «съезжала» (даже на 1 Гц): кастомный flush с
  `esp_cache_msync` конкурировал с bounce ISR за PSRAM. Исправление (0.2.3):
  штатный flush без msync, `bb_mode`, без `bb_invalidate_cache`. Дополнительно
  UI notify только для `0x470`/`0x52F`, бейдж без счётчика кадров.
  Команда климата — `IHU_5` (`0x52F`), статус — `CGW_CEM_IPM` (`0x470`), те же битовые
  поля, что в MCU ГУ (`IlPutTxIHU_5_*` / DWARF `_c_CGW_CEM_IPM_msgTypeTag`).
  Vehicle-сигналы: DWARF-контейнеры **little-endian** (ARM S32K144), `CanRxId0` = id<<2;
  `ExternalTemperatureRaw` — байт 6 кадра `0x49F` (DLC 7), не байт 7.
  Картинка по умолчанию из `0x470`. Кнопка «статус» временно читает сам `0x52F`.
  EXIO5 высокий переключает эти пины с USB на трансивер. После этого native USB пропадает;
  журнал остаётся на UART0 115200 (отдельный USB-UART платы). Подсветка EXIO2 только вкл/выкл,
  ШИМ на плате нет. Типовое потребление экрана по документации Waveshare — 5 В, 450 мА.

## Прошивка

- LVGL 9 через `espressif/esp_lvgl_port` v2 (`lvgl_port_add_disp_rgb`, direct mode + avoid_tearing).
- Климат: левая и правая уставки, вентилятор 0..7 и AUTO, A/C, SYNC, рециркуляция,
  задний обогрев, сырой ниббл направления обдува. Сверху строка: улица
  (`CEM_IPM_3_ExternalTemperatureRaw`), PM2.5 density, обдув (салонной t° в MCU RX нет).
  Кнопка CAR — все поля, которые умеет `CanFramesProcess` / TBM (`can_decode.c`):
  `0xC4` руль, `0xFA` об/газ/момент, `0x200`/`0x278` гипотезы, `0x287` ТО, `0x2E9` тормозная сила,
  `0x300` КПП, `0x305` круиз, `0x310` колёса, `0x313`/`0x316` ESP+педаль, `0x391` дверь,
  `0x392` поворот, `0x393`/`0x4F0` ручник, `0x394` эхо руля, `0x430` скорость/борт/топливо/одо,
  `0x490` атмо, `0x4E0` расход, `0x501` ОЖ, `0x502` точн. скорость, `0x51B` TPMS,
  `0x530` запас, `0x535` салон/улица, `0x53A` AQI, `0x5C4` сиденья, `0x5FF` стёкла.
  Климат TX/статус (`0x52F`/`0x470`) на этом экране не трогаем. Список прокручивается.
  На «Машина» кнопка **Запись CAN**: в RAM — таблица последнего кадра на каждый
  CAN ID; раз в 1 с в `/sdcard/canlog/can_NNNNNN.txt` пишется полный срез
  (строка на ID: `ms wallclock id dlc data…`, общий `ms`/`wallclock` на срез;
  `wallclock` = `YYYY-MM-DDTHH:MM:SS` из `IHU_7`/`0x453` или `-`).
  Свои TX кнопок (`0x52F`) пишутся сразу отдельной строкой (TWAI NORMAL не эхоит TX).
  Файлы ≤5 МБ, ротация ≤50, карта и ≥1 МБ свободно. Статус под таблицей параметров.
- Кнопки температуры, вентилятора, AUTO, A/C, SYNC, рециркуляции, заднего обогрева и
  обдува шлют **разреженный** `IHU_5` (`0x52F`) как штатное ГУ: в кадре только
  меняемое поле, остальное нули; ModeAdjust=`7` / BlowSpeed=`0xF` = «не трогать».
  Три копии с шагом 100 ms. Примеры с шины: AC on `F7 20…`, fan 3 `37…`,
  ноги/стекло `F3…`, temp 22.0 `F7…58…`, SYNC on `F7…02` в b6.
  Экран по-прежнему рисует статус `0x470`. Кнопка «статус» / «кадр 52F» временно
  читает `0x52F`. Включённые кнопки рисуются зелёными.
- Стартовой имитации нет. Пока по CAN нет уставок, температура на экране «--»,
  кнопки вентилятора и А/С не подсвечены. Дальше экран меняется только от кадров
  и от нажатий.
- Компаньон-линк (`companion_link.c`): линия hello раз при старте и hb каждую секунду,
  JSON-строки, `v=1` (совпадает с `EspCompanionProtocol.PROTOCOL_VERSION`),
  `"kind":"display"`. Текущее приложение HU незнакомые поля игнорирует — поддержка
  отдельного вида на стороне HU будет отдельной задачей.

## EEZ Studio

Вёрстка лежит в [`eez/climate-display.eez-project`](eez/climate-display.eez-project)
(LVGL 9, без EEZ Flow, 800×480). Страницы **Climate** и **Vehicle**.
Build в Studio пишет C в `main/ui/` и перезаписывает эти файлы.
Нажатия и подстановка значений остаются в `climate_view.c` (`action_*` и
`climate_view_refresh`): Studio их не генерирует. Имена виджетов, которые
прошивка читает из `objects` (`temp_left`, `fan_0`…`fan_7`, `mode_label`,
`car_spd`, `btn_can_log`, `can_log_status`, `fw_version`, `fw_version_v`, …),
при переименовании нужно поправить и в `climate_view.c`. Проект EEZ держать
в синхроне с `main/ui/`. Версия на экране — `CLIMATE_FW_VERSION`.

## Прошивка платы

Готовый комплект без ESP-IDF: [прошивка/ИНСТРУКЦИЯ.md](прошивка/ИНСТРУКЦИЯ.md).
`Прошить.cmd` пишет bootloader, таблицу разделов, `ota_data` и приложение через общий [`firmware/esptool.exe`](../esptool.exe) 5.6.0.

## Сборка

ESP-IDF **v5.5.5** (`C:\esp\v5.5.5\esp-idf`). Перед сборкой один раз (или после
свежего clone IDF) накатить патч RGB:

```
cmd /c ""C:\esp\v5.5.5\esp-idf\export.bat" && bash scripts/apply_idf_patches.sh && idf.py set-target esp32s3 && idf.py build"
```

Прошивка/OTA-слоты по 0x2A0000 (partitions.csv), 16 МБ flash, octal PSRAM 40 МГц (120 МГц на этой плате усиливает помехи).

## Стендовая проверка по USB-CAN

Кабель CAN подключается к разъёму CAN платы (не к USB-C программирования: те же GPIO19/20
уже отданы трансиверу). Со стороны ПК для CANable candleLight:

```
python tools/climate_can_sim.py --gsusb --interval 0.5
```

Адаптер slcan по-прежнему `--slcan COM5`. Скрипт шлёт статус `0x470` в раскладке MCU.
Команды панели `0x52F` печатаются строкой `команда`; после первой качание останавливается
и `0x470` повторяет принятую уставку. `--mock` — прогон без железа.

SYNC: `b6[0:1]` = 2 вкл / 1 выкл (как `IlPutTxIHU_5_SyncSwtich_Req`). Подсветка не диммируется.
