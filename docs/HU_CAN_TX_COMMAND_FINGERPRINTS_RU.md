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
| `can_000012.txt` | `--preset full` (HVAC) | Полный sparse `0x52F`; blower delay на `0x515` |
| `can_000013.txt` | `--preset all_can` (обрыв на number °C→raw, до #743) | HVAC + часть кузова/ADAS/HUD |
| `can_000014.txt` | Короткий обрывок (~15 строк) | Только периодика — **не использовать** |
| `can_000015.txt` | `--preset all_can` после #743 | Полный прогон: лестницы temp L/R, **окна на `0x52F`**, **ECO/AC MAX/передние сиденья на `0x57F`**, шторка, HUD, EPS, FCW/LAS, ambient `0x540`, свет `0x578` |

Повторить: canlog на панели → `tools/tbox_climate_can_test.py --preset all_can` → файл с TF.

## Общий паттерн TX ГУ

1. **Один кадр = одно меняемое поле** (остальное нули или idle/фон).
2. **Три копии** с шагом **~100 ms**.
3. Климат `IHU_5` (`0x52F`): idle байт 0 = `F7` (`BlowSpeed=0xF`, `ModeAdjust=7`);
   тройки **байт-в-байт одинаковые**.
4. `IHU_15` (`0x57F`): тройки **не идентичны** — в `b7[0:3]` крутится
   `IHU15_MessageCounter` (часто 0 → N → N+1). Детектор «3× одинаковый payload»
   их **пропускает**; смотреть поля с обнулённым счётчиком.
5. Другие IHU иногда несут **фон** (например `0x515` `b5=C0`/`b7=FF`, `0x51D` ADAS,
   `0x57F` `b1=E0`/`b6=38`). Целевое поле — то, что **меняется** между тройками.
   Для `0x52F` фон не нужен.

Детектор по умолчанию: одинаковый `(CAN-ID, payload)` ровно 3 раза с интервалом
50…200 ms. Для `0x57F` — тот же интервал, но сравнивать payload с
`b7 &= 0xF0` (счётчик снят).

## `0x52F` — `IHU_5` (климат + окна)

### Климат (подтверждено 012 / 013 / 015)

| Команда | Payload | Поле DWARF | Wire |
|---------|---------|------------|-----:|
| AC on / off | `F7 20 …` / `F7 10 …` | `ACRequestCommand` b1[4:5] | 2 / 1 |
| Temp L | `F7 00 00 00 00 XX 00 00` | `L_Set_Temperature` b5[1:7] | raw=°C×2 |
| Temp R | `F7 00 00 00 00 00 YY 00` | `R_Set_Temperature` b5[0]+b6[2:7] | raw=°C×2 |
| Fan 0…7 | `07`…`77 00 00 00 00 00 00 00` | `BlowSpeedLevel` + ModeAdjust=7 | 0…7 |
| Blow face…defrost+foot | `F0`…`F4 00 00 00 00 00 00 00` | `ModeAdjust` + BlowSpeed=F | 0…4 |
| AUTO on / off | `F7 00 00 00 10/08 00 00 00` | `AutoState` b4[3:4] | 2 / 1 |
| Recirc on / off | `F7 01/02 …` | `CirculationMode` b1[0:1] | 1 / 2 |
| SYNC on / off | `F7 … 02/01 00` в b6 | `SyncSwtich` b6[0:1] | 2 / 1 |
| Rear defrost on / off | `F7 80/40 …` | `RearDefrostSwitch` b1[6:7] | 2 / 1 |
| Front OFF / ON | `F7 04/08 …` | `FrontOFF` b1[2:3] | 1 / 2 |
| Anion off / on | `F7 00 00 00 20/40 00 00 00` | `AnionPurify` b4[5:6] | 1 / 2 |

**Уставки (015):** полный шаг **0.5 °C**, raw **32…60** (16.0…30.0).

- L: `b5 = raw×2` → `40,42,…78` (чётные).
- R: `b6 = raw×4` при `b5=00` → `80,84,…F0` (кратность 4); примеры 22.0=`B0`, 22.5=`B4`, 23.0=`B8`.

### Окна на `0x52F` (впервые в 015)

A10 пишет стёкла через IHU_5 (`*WindowCon_Req`). Значения **1…4** на шине
(как ступени команды; соответствие % / open-close — см. MBCAN doc).

| Стекло | Payload (префикс `F7 00 00`) | Поле |
|--------|------------------------------|------|
| FL 1…4 | `04` / `08` / `0C` / `10` `00 00 00 00` | `FLWindowCon` b3[2:4] |
| LR 1…4 | `20` / `40` / `60` / `80` `00 00 00 00` | `LRWindowCon` b3[5:7] |
| RR 1…4 | `00 01` / `00 02` / `00 03` / `00 04` `00 00 00` | `RRWindowCon` b4[0:2] |
| FR (split) | `01 00 00 00 00` → FR_1=1; `02 00…` → FR_1=2; `00 80 00 00 00` → FR_0=1; `01 80…` → оба бита | `FRWindowCon` b3[0:1]+b4[7] |

### Нет на `0x52F` в этих логах (ищутся на `0x57F`)

- `Control_Mode_Req` (A10 VHAL map **140** → IHU_5 b2) — в 012/013/015 **ни разу**;
  на A9/mbCAN ECO/Comfort/Strong уходит как `SET_IPMCustomairconditioning` на `0x57F`
- `AC MAX` (**228**) и передние сиденья — тоже `0x57F`, не `0x52F` / `0x52A`

## `0x57F` — `IHU_15` (ECO / AC MAX / передние сиденья) *(015)*

Фон в командных тройках: `b1=E0` (`SET_LeftMirrorCtrl=7`), `b6=38`
(`SET_RightMirrorCtrl=7`). Счётчик `IHU15_MessageCounter` в `b7[0:3]` меняется
внутри тройки — ниже в примерах первый кадр (часто `ctr=0`).

| Команда | Payload (1-й кадр тройки) | Поле DWARF | Wire |
|---------|---------------------------|------------|-----:|
| ECO / Comfort / Strong (**140**) | `01/02/03 E0 00 00 00 00 38 00` | `SET_IPMCustomairconditioning` b0[0:1] | 1 / 2 / 3 |
| AC MAX off / on (**228**) | `00 E0 … 38 10` / `… 38 20` | `SET_IHU_ACMAXReq` b7[4:5] | 1 / 2 |
| FL seat heat/vent 1…7 | `04/08/0C/10/14/18/1C E0 … 38 00` | `SET_FLSeatHeatVentSwReq` b0[2:4] | 1…7 |
| FR seat heat/vent 1…7 | `20/40/60/80/A0/C0/E0 E0 … 38 00` | `SET_FRSeatHeatVentSwReq` b0[5:7] | 1…7 |

Примеры троек (ctr растёт; поле команды стабильно):

- FL=1: `04 E0 … 38 00` → `… 38 04` → `… 38 05`
- AC MAX on: `00 E0 … 38 20` → `… 38 2D` → `… 38 2E`
- ECO: `01 E0 … 38 00` → `… 38 0B` → `… 38 0C`

Задние сиденья — по-прежнему `0x52A` (`IHU_RBCM`), без счётчика.

Для ESP32: копировать 3×~100 ms с фоном `E0`/`38`; счётчик можно слать `0,1,2`
или оставить `0` на всех трёх — стенд на машине.

## `0x515` — `IHU_1`

Фон: часто `b5=C0` (`FraganceSwitchSt=3` ≈ idle) и `b7=FF`.

| Смысл | Payload (с фоном) | Поле | Value |
|-------|-------------------|------|------:|
| Blower delay off/on | `… 20/40 00 C0 00 FF` | `IPM_Blower_Delay` b3[5:6] | 1 / 2 |
| BT reduce wind off/on | `… 08/10 00 C0 00 FF` | `BT_Reduce_Wind_Speed` b3[3:4] | 1 / 2 *(015)* |
| EPS mode 1…3 | `00 00 40/80/C0 00 00 C0 00 FF` | `EPSmode` b2[6:7] | 1…3 *(015)* |
| Fragrance switch | `… 40 00 FF` (без C0) | `FraganceSwitchSt` | 1 |
| Fragrance smell 1…3 | `… D0/E0/F0 …` | `FraganceTaste` | 1…3 |
| Fragrance conc. 1…3 | `… C4/C8/CC …` | `FraganceConcentration` | 1…3 |
| First blowing 1/2 | `… C0 01/02 …` | `IPM_First_Blowing` | 1 / 2 |
| Remote lock fb 1…3 | `00 00 00 0N 00 C0 00 FF` | `RemoteLockFeedback` | 1…3 |
| Turn flash 1…3 | `00 00 0N 00 00 C0 00 FF` | `Blankingnumber` | 1…3 |
| Auto lock / unlock | `00 01/02 …` / `00 04/08 …` | AutoLock / AutoUnlock | 1 / 2 |
| Mirror fold 1/2 | `01/02 00 … C0 00 FF` | `Mirror_Fold` | 1 / 2 |
| Follow-me-home 1…3 | `04/08/0C 00 …` | `FollowMeHome` | 1…3 |

## `0x517` — `IHU_3`

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| BSD off/on | `10/20 00 00 00 00 00 00 00` | `BSDSwitch` | 1 / 2 |
| DOW off/on | `00 00 01/02 00 00 00 00 00` | `DVD_Set_DOW` b2[0:1] | 1 / 2 *(015)* |

## `0x51D` — `IHU_8`

Фон типичен: `PAS=2`, `SLA=2`, `HMA=2`, `b6=0A`. Ниже — целевое поле по дельте.

| Смысл | Пример | Поле | Value |
|-------|--------|------|------:|
| ACC time-gap 1…3 | `02/04/06 00 80 00 08 02 0A 00` | `TimeGapSet1Req` | 1…3 |
| FCW off / on+opt | `10 …` / `60/A0/E0 …` | `FCW_ON_OFF` + `FCW_OPTION` | 1; 2+opt1…3 *(015)* |
| TJA off/on | `00 20/40 80 …` | `TJA_ICA_ON_OFF` | 1 / 2 |
| ESP off/on | `00 00 81/82 …` | `ESCOFF_ON_OFF` | 1 / 2 |
| PAS off/on | `… 40/80 …` в b2 | `SET_PAS_Switch` | 1 / 2 |
| HDC off/on | `… 40/80` в b3 | `HDC_ON_OFF` | 1 / 2 |
| AVH off/on | `… 48/88 …` в b4 | `AVH_ON_OFF` | 1 / 2 |
| SLA off | `… 04 …` в b4 (SLA=1) | `SLAOnOffReq` | 1 *(015)* |
| LAS / LDW type 1…3 | `… 18/28/38 …` в b4 | `LDWLKA_LaneAssit_TypeReq` | 1…3 *(015)* |
| LDW sens 1 | `… b6=06` | `LDW_LKA_SensitivityReq` | 1 *(015)* |
| HMA off/on | `… b5=01/02` | `HMAOnOffReq` | 1 / 2 |

Перед ESP32-копией — стенд: нужен ли ADAS-фон или хватит чистого sparse.

## `0x52A` — `IHU_RBCM`

Чистый sparse:

| Смысл | Payload | Value |
|-------|---------|------:|
| Rear L seat 1…4 | `01/02/03/04 00 00 00 00 00 00 00` | 1…4 |
| Rear R seat 1…4 | `08/10/18/20 00 …` | 1…4 |
| Front WS heat off/on | `00 00 01/02 00 00 00 00 00` | 1 / 2 |

## `0x578` — `IHU_14` (свет / дворники) *(015)*

Фон часто `Tunnel=2`, `RearFog=2`. Меняемые:

| Смысл | Payload | Поле | Value |
|-------|---------|------|------:|
| Light control 1…4 | `A2/A4/A6/A8 00 …` (при fog/tunnel фоне) | `SET_Lightcontrol` b0[1:3] | 1…4 |
| Wiper sensitivity 1…4 | `A8 01…04 00 …` | `SET_Wiper_Sensitivity` b1[0:2] | 1…4 |
| (редкий) | `96 00 …` | LightCtrl=3, RearFog=1, Tunnel=2 | — |

## `0x579` — `IHU_13`

| Смысл | Payload | Value |
|-------|---------|------:|
| Low beam adjust 1…4 | `01`…`04 00 00 00 00 00 00 00` | 1…4 |
| Driver unlock 1/2 | `20/40 00 00 00 00 00 00 00` | 1 / 2 *(015)* |
| Sunroof PSRFCMD 1…12 | `00 00 00 00 00 0N 00 00` | 1…12 |
| Sunshade AbatVent 1…11 | `00 00 00 00 00 N0 00 00` (`10`…`B0`) | 1…11 *(015)* |
| Wiper maintenance off/on | `00 00 00 00 00 00 01/02 00` | 1 / 2 *(015)* |
| Rear wiper off/on | `… 04/08 00` | 1 / 2 |
| MFS heat off/on | `… 40/80 00` | 1 / 2 |

## `0x57D` — `IHU_Set_HUD`

| Смысл | Payload | Value |
|-------|---------|------:|
| HUD mode 1/2 | `01/02 00 00 00 00 00 00 00` | 1 / 2 *(015)* |
| HUD on/off | `40/80 00 00 00 00 00 00 00` | 1 / 2 *(015)* |
| HUD height 1…10 | `04`…`28 00 …` (шаг 4 в b0[2:5]) | 1…10 |
| HUD brightness 1…10 | `00 10`…`00 A0 00 00 00 00 00 00` | 1…10 *(015)* |
| HUD auto bright off/on | `00 00 00 00 40/80 00 00 00` | 1 / 2 |

## `0x540` — `IHU_6` ambient *(015, осторожно)*

Тройки с тяжёлым фоном `FC 7x FF FF 8F FF FF FF`. Меняются в основном:

- `ControlSwitch` b1[0:1] → `7C/7D/7E/7F…`
- `Apiluminance` b2[0:3] → `F0`…`F7` при `Static_Colour=0xF`
- `Static_Colour` b2[4:7] → `0F`…`7F`

Похоже на команду яркости/цвета при «залипшем» остальном стейте. Для ESP32 —
отдельный стенд: минимальный sparse vs копирование фона.

## Не командные / шум

| ID | Имя | Заметка |
|----|-----|---------|
| `0x385` | `IHU_19` | Нули «тройками» |
| `0x537` | `IHU_9` | Периодика `00 00 01 02 C0 00 00 00` |

`0x57F` раньше ошибочно считался шумом: из‑за `MessageCounter` тройки не
совпадали байт-в-байт. Команды — в таблице выше.

## Что делать на ESP32 дальше

1. Климат + окна: таблица `0x52F` — копировать 1:1 (3×100 ms).
2. ECO / AC MAX / передние сиденья: таблица `0x57F` (фон `E0`/`38`, учитывать ctr).
3. Кузов/HUD/люк: брать payload из таблиц; для `0x515`/`0x51D`/`0x540`/`0x578`
   сначала проверить, нужен ли фон.
4. Не брать периодику без проверки тройки sparse (для `0x57F` — со снятым ctr).

## Связанные файлы

- `tools/tbox_climate_can_test.py` — `full` / `all_can`
- `firmware/esp32-climate-display/main/can_decode.c` — IHU_5 pack
- `docs/GU_MCU/CAN_TX_ENCODE_V097_RU.md` — битовая карта
- `docs/MBCAN_VHAL_PARAMETERS_RU.md` — property id
