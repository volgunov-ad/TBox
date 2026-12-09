# Отпечатки TX-команд ГУ (IHU) — для ESP32 climate-display

Журналы canlog с панели `esp32-climate-display` (формат `ms id dlc data…`, RX+TX).
Цель: зафиксировать, **как штатное ГУ реально шлёт** команды на шину, чтобы потом
добавлять любые кнопки на ESP32 тем же разреженным пакетом, что MCU.

Карта битовых полей (DWARF / `IlPutTx*`) — в
[GU_MCU/CAN_TX_ENCODE_V097_RU.md](GU_MCU/CAN_TX_ENCODE_V097_RU.md).
Семантика mbCAN/VHAL property id — в
[MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md).
Упаковка климата на панели — `firmware/esp32-climate-display/main/can_decode.c`
(`can_decode_pack_ihu5_delta`).

## Источники (2026-12-09 / 10, Europe/Moscow)

| Файл | Как получен | Что видно |
|------|-------------|-----------|
| `can_000012.txt` | External API `--preset full` (весь HVAC) + canlog панели | Полный набор **разреженных** `0x52F` / IHU_5; плюс `0x515` blower delay |
| `can_000013.txt` | External API `--preset all_can` (каталог write≠null) | HVAC `0x52F` + импульсы `0x515` / `0x517` / `0x51D` / `0x52A` / `0x579` / `0x57D`. Прогон оборвался на number-командах (баг `min/max` °C → raw, см. #743) — часть каталога в этот лог **не попала** |

Повторить съёмку: canlog на панели → `tools/tbox_climate_can_test.py --preset full` или `--preset all_can` → выключить лог → файл с TF.

## Общий паттерн TX ГУ

1. **Один кадр = одно меняемое поле** (остальное нули или «idle»/фон).
2. **Три копии** одного payload с шагом **~100 ms** (типично 100±10).
3. Климат `IHU_5` (`0x52F`): байт 0 в простое = `F7`  
   (`BlowSpeed=0xF` + `ModeAdjust=7` = «не трогать» эти нибблы).  
   Когда меняют вентилятор — ModeAdjust остаётся `7`, BlowSpeed = уровень.  
   Когда меняют обдув — BlowSpeed = `F`, ModeAdjust = 0…4.
4. Другие IHU-кадры иногда несут **фон** (поля, которые ГУ держит ненулевыми
   между импульсами). Целевое поле — то, что **меняется** между соседними
   тройками; константный фон не копировать вслепую на ESP32 без отдельной
   проверки (для `0x52F` фон не нужен — чистый sparse).

Детектор в разборе: одинаковый `(CAN-ID, payload)` ровно 3 раза с интервалом 50…200 ms.

## `0x52F` — `IHU_5` (климат)

Подтверждено в `can_000012` и `can_000013`. Все payload ниже — ровно **3×** (или 6×, если команда ушла дважды).

| Команда (смысл) | Payload (8 байт) | Поле DWARF | Wire value |
|-----------------|------------------|------------|------------:|
| AC on | `F7 20 00 00 00 00 00 00` | `ACRequestCommand` b1[4:5] | 2 |
| AC off | `F7 10 00 00 00 00 00 00` | то же | 1 |
| Temp L 16.0 °C | `F7 00 00 00 00 40 00 00` | `L_Set_Temperature` b5[1:7] | 32 (= °C×2) |
| Temp L 22.0 °C | `F7 00 00 00 00 58 00 00` | то же | 44 |
| Temp L 22.5 °C | `F7 00 00 00 00 5A 00 00` | то же | 45 |
| Temp L 30.0 °C | `F7 00 00 00 00 78 00 00` | то же | 60 |
| Temp R 22.0 °C | `F7 00 00 00 00 00 B0 00` | `R_Set_Temperature` b5[0]+b6[2:7] | 44 |
| Temp R 23.0 °C | `F7 00 00 00 00 00 B8 00` | то же | 46 |
| Fan 0 | `07 00 00 00 00 00 00 00` | `BlowSpeedLevel` b0[4:7], ModeAdjust=7 | 0 |
| Fan 1…7 | `17`…`77 00 00 00 00 00 00 00` | то же | 1…7 |
| Blow face | `F0 00 00 00 00 00 00 00` | `ModeAdjust` b0[0:2], BlowSpeed=F | 0 |
| Blow foot | `F1 …` | то же | 1 |
| Blow face+foot | `F2 …` | то же | 2 |
| Blow defrost | `F3 …` | то же | 3 |
| Blow defrost+foot | `F4 …` | то же | 4 |
| AUTO on | `F7 00 00 00 10 00 00 00` | `AutoState` b4[3:4] | 2 |
| AUTO off | `F7 00 00 00 08 00 00 00` | то же | 1 |
| Recirc on (внутри) | `F7 01 00 00 00 00 00 00` | `CirculationMode` b1[0:1] | 1 |
| Recirc off | `F7 02 00 00 00 00 00 00` | то же | 2 |
| SYNC on | `F7 00 00 00 00 00 02 00` | `SyncSwtich` b6[0:1] | 2 |
| SYNC off | `F7 00 00 00 00 00 01 00` | то же | 1 |
| Rear defrost on | `F7 80 00 00 00 00 00 00` | `RearDefrostSwitch` b1[6:7] | 2 |
| Rear defrost off | `F7 40 00 00 00 00 00 00` | то же | 1 |
| Front OFF (климат выкл) | `F7 04 00 00 00 00 00 00` | `FrontOFF` b1[2:3] | 1 |
| Front ON (климат вкл) | `F7 08 00 00 00 00 00 00` | то же | 2 |
| Anion / AQS off | `F7 00 00 00 20 00 00 00` | `AnionPurify` b4[5:6] | 1 |
| Anion / AQS on | `F7 00 00 00 40 00 00 00` | то же | 2 |

Шкала уставки: raw = °C×2 (16.0→32, 22.0→44, 22.5→45, 30.0→60), как в MCU
`IlPutTxIHU_5_L/R_Set_Temperature` (не путать с TBox-эхом `raw/4` в
[RAW_VALUE_FORMULAS_RU.md](RAW_VALUE_FORMULAS_RU.md)).

### Пока не снято на шине (есть в каталоге / DWARF, в этих логах нет)

- `Control_Mode_Req` (ECO / Comfort / Strong, mbCAN **140**)
- `AC MAX` (**228**) — отдельного sparse `0x52F` в логах нет
- Окна `*WindowCon_Req` на `0x52F` b3/b4 (A10 пишет окна через IHU_5)
- Полный перебор аромата / зеркал / follow-me и т.д. — частично в § ниже

## `0x515` — `IHU_1` (кузов / аромат / blower delay)

Импульсы **не** чисто нулевые: часто фон `b5=C0` (`FraganceSwitchSt=3`, похоже на
«не трогать») и `b7=FF` (`PLG_SAS`). Ниже — **меняемое** поле (остальное фон).

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| Blower delay / AC clean off | `00 00 00 20 00 C0 00 FF` | `IPM_Blower_Delay` b3[5:6] | 1 |
| Blower delay on | `00 00 00 40 00 C0 00 FF` | то же | 2 |
| Fragrance switch «off-ish» | `00 00 00 00 00 40 00 FF` | `FraganceSwitchSt` b5[6:7] | 1 |
| Fragrance smell 1…3 | `… D0 / E0 / F0 …` (+ `FragSw=3`) | `FraganceTaste` b5[4:5] | 1…3 |
| Fragrance conc. 1…3 | `… C4 / C8 / CC …` | `FraganceConcentration` b5[2:3] | 1…3 |
| First blowing 1/2 | `… C0 01 / C0 02 …` | `IPM_First_Blowing` b6[0:1] | 1 / 2 |
| Remote lock feedback 1…3 | `00 00 00 0N 00 C0 00 FF` | `RemoteLockFeedback` b3[0:2] | 1…3 |
| Turn flash / blanking 1…3 | `00 00 0N 00 00 C0 00 FF` | `Blankingnumber` b2[0:1] | 1…3 |
| Auto lock off/on | `00 01/02 00 00 00 C0 00 FF` | `AutoLockSts` b1[0:1] | 1 / 2 |
| Auto unlock off/on | `00 04/08 00 00 00 C0 00 FF` | `AutoUnlockSts` b1[2:3] | 1 / 2 |
| Mirror fold 1/2 | `01/02 00 00 00 00 C0 00 FF` | `Mirror_Fold` b0[0:1] | 1 / 2 |
| Follow-me-home 1…3 | `04/08/0C 00 00 00 00 C0 00 FF` | `FollowMeHome` b0[2:3] | 1…3 |

`can_000012` (только HVAC full) уже содержит тройки blower delay `20`/`40`.

## `0x517` — `IHU_3` (ADAS / BSD)

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| BSD off | `10 00 00 00 00 00 00 00` | `BSDSwitch` b0[4:5] | 1 |
| BSD on | `20 00 00 00 00 00 00 00` | то же | 2 |

## `0x51D` — `IHU_8` (ADAS / ESP / радар)

Фон во всех импульсах лога: `b4` с `SLA=2`, часто `HMA=2`, `b6=0A`
(`TimeGapLast=2`, `LDWsens=2`). Ниже — поле, ради которого ушёл импульс
(по дельте к соседям).

| Смысл | Пример payload | Поле | Value |
|-------|----------------|------|------:|
| ACC time-gap 1…3 | `02/04/06 00 00 00 08 02 0A 00` | `TimeGapSet1Req` b0[1:3] | 1…3 |
| TJA/ICA off/on | `00 20/40 00 00 08 02 0A 00` | `TJA_ICA_ON_OFF` b1[5:6] | 1 / 2 |
| ESP off/on | `00 00 01/02 00 08 02 0A 00` | `ESCOFF_ON_OFF` b2[0:1] | 1 / 2 |
| PAS / радар off/on | `00 00 40/80 00 08 02 0A 00` | `SET_PAS_Switch` b2[6:7] | 1 / 2 |
| HDC off/on | `00 00 80 40/80 08 02 0A 00` | `HDC_ON_OFF` b3[6:7] | 1 / 2 |
| AVH off/on | `00 00 00 00 48/88 02 0A 00` | `AVH_ON_OFF` b4[6:7] | 1 / 2 |
| HMA off | `00 00 00 00 08 01 0A 00` | `HMAOnOffReq` b5[0:1] | 1 |

Перед копированием на ESP32 уточнить, обязателен ли ADAS-фон или достаточно
чистого sparse только с целевым полем (отдельный стендовый прогон).

## `0x52A` — `IHU_RBCM` (задние сиденья / лобовое)

Чистый sparse (остальное 00):

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| Rear L seat heat 1…4 | `01/02/03/04 00 00 00 00 00 00 00` | `LRSeatHeatVentSwReq` b0[0:2] | 1…4 |
| Rear R seat heat 1…4 | `08/10/18/20 00 00 00 00 00 00 00` | `RRSeatHeatVentSwReq` b0[3:5] | 1…4 |
| Front windscreen heat off/on | `00 00 01/02 00 00 00 00 00` | `FrontWindscreenHeatiReq` b2[0:1] | 1 / 2 |

Передние сиденья (heat/vent) в этих логах **не** попали — искать другой IHU-ID
или повторный `all_can` после #743.

## `0x579` — `IHU_13` (свет / люк / руль)

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| Low beam adjust 1…4 | `01`…`04 00 00 00 00 00 00 00` | `SET_LowBeam_adjust` b0[0:2] | 1…4 |
| Sunroof / PSRFCMD 1…12 | `00 00 00 00 00 0N 00 00` | `SET_PSRFCMD` b5[0:3] | 1…12 |
| Rear wiper off/on | `00 00 00 00 00 00 04/08 00` | `SET_RearWiper_Switch` b6[2:3] | 1 / 2 |
| MFS heat off/on | `00 00 00 00 00 00 40/80 00` | `SET_MFS_Heat` b6[6:7] | 1 / 2 |

## `0x57D` — `IHU_Set_HUD`

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| HUD height 1…10 | `04`…`28 00 00 00 00 00 00 00` (шаг 4 = raw×4 в b0[2:5]) | `HUDHeight` | 1…10 |
| HUD auto brightness off/on | `00 00 00 00 40/80 00 00 00` | `Auto_HUDBrightness` b4[6:7] | 1 / 2 |

## Не командные / шум (не копировать как UX-кнопки)

| ID | Имя | В логах |
|----|-----|---------|
| `0x385` | `IHU_19` | Частые нули «тройками» — не UX |
| `0x537` | `IHU_9` | Периодика `00 00 01 02 C0 00 00 00` |
| `0x540` | `IHU_6` ambient | Много сменяющихся payload; похоже на поток/сцену, не на одиночный sparse UX. Отдельный разбор ambient — позже |
| `0x578` | `IHU_14` | В `all_can` редкие `96`/`A2` (light control) — уточнить отдельно |

## Что делать на ESP32 дальше

1. Климат уже совпадает с таблицей `0x52F` — эталон для новых кнопок.
2. Для новой функции: найти ID+поле в этом файле → `can_decode_pack_*_delta` по
   образцу IHU_5 → 3×100 ms TX.
3. Доснять пробелы повторным `--preset all_can` (после фикса options[]) и
   дописать сюда строки «подтверждено».
4. Не опираться на периодические IHU без проверки тройки sparse.

## Связанные файлы в репо

- `tools/tbox_climate_can_test.py` — пресеты `full` / `all_can`
- `firmware/esp32-climate-display/main/can_decode.c` — pack/decode IHU_5
- `docs/GU_MCU/CAN_TX_ENCODE_V097_RU.md` — полная битовая карта TX
- `docs/MBCAN_VHAL_PARAMETERS_RU.md` — property id ↔ поведение ГУ
