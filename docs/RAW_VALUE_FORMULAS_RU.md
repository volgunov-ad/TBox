# Формулы пересчёта сырых значений (TBox / mbCAN / VHAL)

Справочник **масштабирующих** формул: `raw → физическая величина`.  
Дискретные enum/on-off (1=Off, 2=On и т.п.) — в [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md).  
Протокол UDP и роли модулей — в [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md).

| Источник | Где в коде |
|----------|------------|
| **TBox LOC / CRT PowVol / Cycle** | `BackgroundService.ansLOCValues`, `ansCRTPowVol`, `ansCRTCycleSignal` |
| **TBox CRT CAN-кадры** | `utils/CanFramesProcess.kt` (зеркало: `tools/can_log_to_xlsx.py`) |
| **mbCAN (Android 9)** | `MbCanEngineFacade`, `HvacClimateDomain`, `SlaSpeedLimitDomain` |
| **VHAL (Android 10)** | `Android10VhalRepository`, те же домены |

> **Важно:** для RPM и t° ОЖ масштаб на шинах **разный**: TBox CAN — `raw/4` и `raw×0.75−48`; VHAL RPM — `raw×4`, VHAL coolant — та же `raw×0.75−48`. mbCAN telemetry часто отдаёт уже готовые float (RPM/скорость as-is; coolant на практике `0.0`).  
> **ReverseGearSwitch** — дискретный enum: A9 mbCAN **0/2 engaged, 1 not**; A10 VHAL **1 (и 2) engaged, 0 not** — см. [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md) (`VehicleGearDomain.decodeReverseGearSwitch` / `decodeVhalReverseGearSwitch`).

---

## 1. Сводка одинаковых величин по источникам

| Параметр | TBox (CAN / Cycle / LOC) | mbCAN (A9) | VHAL (A10) | Ед. |
|----------|--------------------------|------------|------------|-----|
| Скорость | CAN `0x430`/`0x502`/`0x310`: **raw/16**; Cycle: **raw/16**; LOC GPS: **raw/10** | as-is (float ≥ 0) | **557845547** `MCU_REPLY_SPEED`: **км/ч = raw as-is** | км/ч |
| RPM | CAN `0xFA` / Cycle: **raw/4** | as-is (float ≥ 0) | **raw × 4** | об/мин |
| t° ОЖ | CAN `0x501`: **raw×0.75 − 48** | as-is °C (часто `0.0`) | **raw×0.75 − 48** | °C |
| Топливо % | CAN `0x430`: as-is 0…100 | 0…100 | 0…100 | % |
| Одометр | CAN `0x430` UINT20 / Cycle UINT32: as-is | km → UInt | int km as-is | км |
| Напряжение бортсети | CAN `0x430`: **raw/10**; PowVol/Cycle: **raw/1000** | — | — | В |
| Давление шин | CAN `0x51B` / Cycle: **raw/36** (`0xFF` → null) | mbCAN: `fPressure` bar as-is (−1 invalid) | VHAL: **raw × 0.0275** (≤0 или >3.5 → null) | бар |
| t° шин | CAN `0x51B`: **raw − 60**; Cycle: as-is при флаге валидности | mbCAN: `nTemperature` °C as-is (−100 invalid) | VHAL: **raw − 60** (raw ≤0 или ≥150 → null) | °C |
| t° снаружи | CAN `0x535`: **raw×0.5 − 40** | signed byte °C; **87** = invalid | **(raw & 0xFF)×0.5 − 40**; вне [−40; 87) → null | °C |
| HVAC setpoint | CAN `0x52F`: лево/sync b5 **raw/4**; право b6 **raw/8** (если b6∉{1,2}) | mbCAN **37/111**: `decodeHvacSetpointRaw` | VHAL: тот же decode (×2 / ×10 / уже °C) | °C |
| SLA знак | — | LKA Spdlimit: **(raw−1)×5** | то же | км/ч |

---

## 2. TBox — нативные модули (UDP)

### 2.1. LOC GPS — `ansLOCValues` (LOC `0x05` / DID `0x82`)

Декод: `LocPayloadParser` (тело после 6 байт заголовка).

**Бинарный формат** (если первый байт ≠ `$`):

| Параметр | Сырой тип | Формула | Ед. |
|----------|-----------|---------|-----|
| Долгота | int32 + dir uint8 | `raw / 1_000_000 × (−1 если dir==1 иначе 1)` | ° |
| Широта | int32 + dir uint8 | `raw / 1_000_000 × (−1 если dir==1 иначе 1)` | ° |
| Высота | int32 | `raw / 1_000_000` | м |
| Скорость GPS | uint16 | `raw / 10` | км/ч |
| Истинный / магнитный курс | uint16 | `raw / 10` | ° |
| UTC, спутники, locateStatus | uint8 | as-is / `!= 0` | — |

**NMEA** (если тело начинается с `$…RMC` / `$…GGA`): широта/долгота из `ddmm.mmmm` → десятичные градусы; скорость RMC в узлах → **× 1.852** км/ч; `locateStatus` = RMC `A` или GGA quality > 0.

Mock GPS: `speed_m/s = speed_kmh / 3.6` (`LocationMockManager`).

### 2.2. CRT напряжения — `ansCRTPowVol`

| Параметр | Сырой тип | Формула | Ед. |
|----------|-----------|---------|-----|
| voltage1…3 | uint16 LE | `raw / 1000` | В |

### 2.3. CRT Cycle Signal — `ansCRTCycleSignal`

Blob ≥346 байт; `offset = −4` если size==346, иначе `0`.

| Параметр | Смещение / тип | Формула | Ед. |
|----------|----------------|---------|-----|
| Напряжение | uint16 LE @1 | `raw / 1000` | В |
| Одометр | uint32 LE @9+off | as-is | км |
| Давление шин 1–4 | uint8 @21–24+off; `0xFF`→null | `raw / 36` | бар |
| Скорость | uint16 LE @28+off | `raw / 16` | км/ч |
| Ускорение поперечное / продольное | uint16 LE @30 / @32+off | `raw / 1000 − 2` | м/с² |
| RPM | uint16 LE @36+off | `raw / 4` | об/мин |
| Скорости колёс 1–4 | uint16 LE @103…114+off | **без масштаба** (raw float) | сырое |
| t° колёс 1–4 | uint8 (+ флаг валидности) | as-is при флаге==1, иначе null | °C |
| Угловая скорость (yaw) | uint16 LE @135+off | `raw / 100 − 180` | °/с |

---

## 3. TBox — CRT CAN-кадры (`CanFramesProcess`)

Payload 8 байт, multi-byte — big-endian, если не указано иное.

**Область применимости:** таблица ниже относится к наблюдаемому потоку CRT/TBox, не к любой шине автомобиля с теми же ID. При сравнении с эталонными MCU ГУ обнаружены конфликты семантики ID (`0x430`, `0x51B`, `0x535`, `0x53A`). Карты ГУ и поля UART JSON нельзя автоматически переносить в этот декодер. Источники, ограничения и порядок проверки новых сигналов: [HEAD_UNITS_CAN_COMPATIBILITY_RU.md](HEAD_UNITS_CAN_COMPATIBILITY_RU.md#7-применимость-к-декодеру-сырых-кадров-tbox-monitor).

| Параметр | CAN ID | Сырое | Формула | Ед. / примечание |
|----------|--------|-------|---------|------------------|
| Угол руля | `0xC4` | uint16; `65535`→null | `(raw − 32767) / 16` | ° |
| Скорость руля | `0xC4` | int8 (b2) | as-is | °/с (отображение) |
| RPM | `0xFA` | uint16 | `raw / 4` | об/мин |
| param1 (педаль газа, гипотеза) | `0xFA` | uint8 b3 | `raw / 2.55` | % |
| param2 (крутящий момент, гипотеза) | `0xFA` | uint16 @+4 | `(raw − 2000) / 2` | Н·м |
| param3 (скорость по колёсам, гипотеза) | `0x200` | uint16 @+4 | `raw / 100` | км/ч (кратна 1; ≈ средняя 0x310) |
| t° ОЖ (вычисляется, не публикуется с этого ID) | `0x278` | uint8 b0 | `raw × 0.75 − 48` | °C (в UI temp с `0x501`) |
| param4 (дроссель, гипотеза) | `0x278` | uint8 b5 | `raw / 2.55` | % (255 = WOT) |
| До ТО | `0x287` | uint16 @+4 | as-is | км |
| Тормозная сила | `0x2E9` | uint8 b2 | as-is | — |
| t° масла КПП | `0x300` | uint8 b2 | `raw − 40` | °C |
| Круиз setpoint | `0x305` | uint8 b0 | as-is | км/ч |
| Скорости колёс ×4 | `0x310` | 4× uint16 | `raw / 16` | км/ч |
| Скорость авто | `0x430` | uint16 | `raw / 16` | км/ч |
| Напряжение | `0x430` | uint8 b2 | `raw / 10` | В |
| Топливо % | `0x430` | uint8 b4 | as-is | % |
| Одометр | `0x430` | UINT20 nibble-BE @+5 | as-is | км |
| Мгновенный расход | `0x4E0` | uint16 @+2; `0xFFFF`→null | `raw / 160` | л/100 км |
| t° ОЖ | `0x501` | uint8 b2 | `raw × 0.75 − 48` | °C |
| param5 (обороты, гипотеза) | `0x501` | uint8 b4 | `raw × 32` | об/мин (грубая копия RPM с `0xFA`) |
| Скорость точная | `0x502` | UINT12 nibble @+1; b2==0 → 0 | `raw / 16` | км/ч |
| t° шины | `0x51B` | uint8 b3; `0xFF`→null | `raw − 60` | °C |
| Давление шин ×4 | `0x51B` | uint8 b4…b7; `0xFF`→null | `raw / 36` | бар |
| Климат setpoint (лево/sync) | `0x52F` | uint8 b5; 0 игнор. | `raw / 4` | `CanDataRepository.climateSetTemperature1` |
| Климат setpoint (правая зона) | `0x52F` | uint8 b6; если b6∈{1,2} — не температура (см. sync) | `raw / 8` (`B0`→22.0, `B4`→22.5, `B8`→23.0; журнал 2026-12-01, CFG **111**) | `CanDataRepository.climateSetTemperature2` |
| Климат: sync echo | `0x52F` | uint8 b6 ∈ {1,2} | рядом с CFG **94**; **tentative** полярность: `2`→вкл, `1`→выкл; температурные значения b6 sync не переписывают | `TboxBodyStatus.hvacSyncOn` |
| Климат: скорость вентилятора | `0x52F` | uint8 b0 >> 4 | **0…7** — ручной уровень (журнал 2026-12-01: `47/57/67/77/17` → CFG **38** = 4/5/6/7/1). **0xF** — авто: в байте нет уровня, `hvacFanSpeed` обнуляется и `hvacFanAuto` = true; прежний ручной уровень не удерживается (`17` → `F7` сбрасывает 1). Фактическую скорость в авто продолжает сообщать CFG 38, в этот кадр она не пишется. Ниббл 8…E → скорость null, авто false | `TboxBodyStatus.hvacFanSpeed` / `hvacFanAuto` |
| Климат: направление обдува | `0x52F` | uint8 b0 & 0x0F | as-is (0…15). В том же журнале младший ниббл оставался **7** на ручных ступенях и при авто (`x7`). Целый байт `47/57/67/77/17/F7` смешивает уровень вентилятора и направление | `TboxBodyStatus.hvacBlowDirection` |
| Климат: флаги HVAC | `0x52F` | uint8 b1 | `0x01` рециркуляция вкл (`0x02` выкл); `0x20` кондиционер вкл (`0x10` выкл); `0x80` задний обогрев вкл (`0x40` выкл) | `TboxBodyStatus.hvacRecircOn / hvacAcOn / hvacRearHeatOn` |
| Запас хода | `0x530` | uint16 @+2 | as-is | км |
| t° салона / снаружи | `0x535` | uint8 b5 / b6 | `raw × 0.5 − 40` | °C |
| Качество воздуха | `0x53A` | 2× uint16 BE: b0–b1 салон, b2–b3 улица; 0 или 65535→null | as-is. b1 — младший байт слова салона (`00 03` / `00 04` / `00 05` в журнале 2026-12-01) и не следует за CFG 38. b3 растёт (`04`…`2F`) и тоже не уровень вентилятора | AQI-like |
| Атмо: режим | `0x490` | uint8 b1 | **0** выкл / **1** «Подсветка» / **2** «Принудительный» (журнал 2026-12-01). Это не таблица ГУ CFG **26**: там **0** подсветка / **1** выкл / **2** принудительный | `TboxBodyStatus.atmoLightMode` |
| Атмо: яркость | `0x490` | uint8 b2 & 0x0F (младший ниббл) | `raw + 1` = CFG **27** (1…5), хранится raw 0…4; `0x03`→4, `0x01`/`0x21`/`0x51`/`0x41`→2 | `TboxBodyStatus.atmoLightBrightness` (raw 0…4) |
| Атмо: цвет | `0x490` | uint8 b2 >> 4 (старший ниббл, 0…7) | `raw + 1` = CFG **28** (`0x21`→3 зелёный, `0x51`→6 красный, `0x41`→5 оранжевый) | `TboxBodyStatus.atmoLightColor` (raw 0…7) |
| Поворотники / аварийка | `0x392` | uint8 b2 (`nTurnSts`) | **0** выкл / **1** левый / **2** правый / **3** аварийка; b1 мигает `0x48↔0x4C` (поворот) / `0x48↔0x4B` (аварийка) | `TboxBodyStatus.turnStatus` |
| Ручник (ICM) | `0x393` | uint8 b0 — **битовая маска ламп приборки** (не значение mbcan `nICM_7_InfoDisplay`: в ту же секунду 22:40:07 mbcan = 40, tbox b0 = `91`/`11`) | бит `0x10` — **уровень** «затянут»: стоит всё время, пока ручник затянут (`11` 178 кадров 22:26:35→22:29:32; `91`→`11` 22:40:07→20; `11` 245 кадров 22:40:33→конец). Бит `0x20` — **однокадровый** флаг «снятие» (`22` @22:29:33 / 22:40:21), приходит вместе с падением `0x10`; затем `00`. `80`/`C2` @22:40:04–06 — предварительные флаги перед затяжкой (не EPB). Декод: `& 0x10` → true, `& 0x20` → false, иначе держится прежнее (`epbApplied`). b1 `0x20`/`0x10` — те же биты в зеркале | `TboxBodyStatus.icmInfoDisplay` (маска) / `epbApplied` |
| EPB процесс актуатора | `0x4F0` | uint8 b0 | `0x28` — apply in progress; `0x27` — release in progress; иначе `0` (idle, в т.ч. `0x20`/`0x00`). **Не уровень** — уровень в `0x393` | `TboxBodyStatus.epbActuatorProcess` |
| Педаль тормоза | `0x313` b4 / `0x316` b5 | бит 0 | `1` нажата (кадры согласованы между собой) | `TboxBodyStatus.brakePedalPressed` |
| Скорости колёс ESP (перед) | `0x313` | 2× uint16 BE @b0 / @b2 | `km/h ≈ raw / 117.9` (pearson 1.00 с `0x310` w0/w1) | `CanDataRepository.espWheelsSpeed` wheel1/2 |
| Скорости колёс ESP (зад) | `0x316` | 2× uint16 BE @b0 / @b2 | `km/h ≈ raw / 117.9` vs `0x310` w2/w3 | `CanDataRepository.espWheelsSpeed` wheel3/4 |
| Дверь открыта (BCM) | `0x391` | uint8 b2 | `0xC8` → true (MARK «разблок»); иное → false. Мигание поворотников на b0 не декодируется (см. `0x392`) | `TboxBodyStatus.doorOpen` |
| Угол руля (эхо) | `0x394` | uint16 BE @b2; `65535`→null | `(raw − 32767) / 16` (ср. \|ошибка\| ~0.29° к `0xC4`); **не** переписывает `steerAngle` | `CanDataRepository.steerAngleEcho` |

Кадр `0x490` целиком: `00 b1 b2 00 40 00 02 F5` (b4 `0x40`, b6 `0x02` стабильны). Журнал 2026-12-01: `00 00 03 …` → яркость CFG 27 = 4, режим выкл; `00 00 21 …` → зелёный (CFG 28 = 3) при яркости CFG 27 = 2; `00 00 51 …` → красный (CFG 28 = 6); `00 00 41 …` → оранжевый (CFG 28 = 5). Младший ниббл b2 остаётся яркостью. Голубой, жёлтый, розовый и фиолетовый (CFG 2, 4, 7, 8) в этом журнале не встречались. Дыхание/ритм музыки не проверялись.

Журнал `tbox_app_log_20261201_222635`: ручные шаги вентилятора видны в `0x52F` b0 на следующей секунде после CFG 38 (`47/57/67/77/17`). Включение авто в 22:34:41 ставит старший ниббл `F` (`F7`); CFG дальше присылает 3, затем 5, 4, 3 — эту скорость кадр `0x52F` не содержит, прежний уровень 1 не удерживается. `0x53A` в те же секунды остаётся `00 03 …` или `00 04 …`: b1 — младший байт AQI салона, в декодер вентилятора не входит. Виджеты климата читают скорость только с ГУ (CFG 38 / VHAL); TBox `0x52F` — для автоматизаций/API/журнала, не для плиток панели.

Режимы КПП, сидений, блокировка стёкол — битовые/enum-маппинги (без scale), см. код `CanFramesProcess`.

### Неизвестные / частично декодированные CAN ID (журналы `09` / 2026-12-01)

В логах ~63 ID; `CanFramesProcess` декодирует поля у ~30. Уже внедрены из high-confidence: ESP-скорости `0x313`/`0x316`, дверь `0x391` b2=`C8`, эхо руля `0x394`, EPB-процесс `0x4F0`, правый setpoint/sync `0x52F` b6 — см. таблицу выше. Остаётся:

| CAN ID | Наблюдение | Гипотеза |
|--------|------------|----------|
| `0x391` | b0 мигает `0x48↔0x49/0x4B` с поворотом/аварийкой; b0 `0x48`→`0x40` и b2 `0x08`→`00` **не** связаны с ручником | полный bitmap ламп BCM — needs_probe; аварийка из `0x392`; дверь `b2=C8` уже в коде |
| `0x3A6`, `0x3A8` | `0x3A6` b2 `6B↔69/6A`; `0x3A8` b2 `44↔45`, b5 `A2/A0/9B` | статусы обогревов/вентиляции сидений; в UI не используются |
| `0x127` | u16@2 ≈ 1684…2318, центр ~2000–2048; слабая связь с рулём | вероятно yaw / поперечное ускорение (offset ~2048) |
| `0x1B2`, `0x31C` | байты шагают комплементарно (`xx yy F0…` / `00 yy xx…`) | alive / rolling counter |
| `0x260` | два одинаковых u16; на ХХ ~25776, в движении ~9600–10100 | неизвестно (не RPM; возможно давление/нагрузка — нужна проверка) |
| `0x1AE`, `0x220` | мало уникальных значений + «шум» в младших байтах | статусы / флаги + счётчик. **Не путать** с DID `0x220` (`_CurrentTelematicsMode`, Remote Mode в VP TBox): тот DID — это байт 0, биты 4–5 кадра **`0xBF` приватной CAN TBox** (VP ↔ MCU/кузов, ID ≤ `0x103`), на шине mbCAN ГУ его нет; см. `TBOX_REMOTE_CONTROL_RU.md` §4.1 |
| `0x3AB`…`0x3C1`, `0x517` | байты с 2 значениями, коррелируют с t° масла/салона | скорее **режимные флаги** (корреляция через время прогрева), не сами температуры |
| `0x560`, `0x565`, `0x58D`, `0x5D4`, `0x5E3`, `0x5F6` | константы весь лог | конфиг / заглушки |
| `0x323`, `0x480`, `0x5EE` | 1–2 значения | битовые флаги |

Не внедрять в UI без дорожной проверки (кроме уже внесённых param1–5).

---

## 4. mbCAN (Android 9) и VHAL (Android 10) — непрерывные величины

| Параметр | mbCAN / A9 | VHAL / A10 (id) | Формула decode | Encode (если ≠) | Ед. |
|----------|------------|-----------------|----------------|-----------------|-----|
| Engine RPM | telemetry float | **289414951** | A9: as-is; A10: **raw × 4** | — | об/мин |
| Coolant temp | telemetry float | **289414949** | A9: as-is °C; A10: **raw × 0.75 − 48** | — | °C |
| Vehicle speed | telemetry float | **557845547** `MCU_REPLY_SPEED` | **км/ч = raw as-is** (INT32 ≥ 0) | — | км/ч |
| Steering angle | telemetry float ° / °/с | **557845548** `MCU_REPLY_STEERING_WHEEL_ANGLE` | **° = raw as-is**; °/с нет | — | ° |
| Fuel % | `getFuelLevel` | **289414929** | 0…100 identity | — | % |
| Odometer | `getOdometer` | **289414930** | km as-is → UInt | — | км |
| Outside temp | unsigned byte (may arrive signed) | **289412223** | **(raw & 0xFF)×0.5 − 40**; вне [−40; 87) → null | — | °C |
| Gas pedal % | `getfGasPedalPosition` (уже %) | **289414943** | A9: as-is 0…100; A10: **% = raw × 100 / 255** (raw 0…255); invalid ≠ 0 → null | — | % |
| Instant fuel | `getFuelRollingCounter` | **289414918** | A9: **raw / 10**; A10: **raw × 0.1**; ≤0 → null | — | л/100 км |
| Average fuel | `getICM_4_AverageFuelConsume` | **289414933** | A9: float as-is; A10: **raw × 0.1**; ≤0 → null | — | л/100 км |
| HVAC temp L/R | **37** / **111** | read **289415169** / **289415168** (если статус пустой — эхо записи **289415313** / **289415314**) | `decodeHvacSetpointRaw`: **32…60 → raw/2**, **160…300 → raw/10**, **16…30 шаг 0,5 → уже °C** | A9: `°C×10`; A10: `°C×2`; мост `mbCanTempRawToVhalWrite` | °C |
| Fan speed | **38** | **289415171** | 0…7 identity | identity | уровень |
| SLA recognized limit | LKA `FCM_2_SLASpdlimit` | **289415711** | **(raw − 1) × 5**; raw≤1 → null; raw>27 → **130** | — | км/ч |
| Limiter target | DataStore | write resolve(**253**) | clamp 0…150, шаг 5 | identity km/h | км/ч |

Код: `Android10VhalRepository.decodeEngineRpm` / `decodeEngineTemperature`, `HvacClimateDomain.mbCanTempRawToCelsius` / `vhalTempRawToCelsius`, `SlaSpeedLimitDomain.decodeRecognizedSpeedKmh`.

---

## 5. Производные (не шина)

Не сырой decode с TBox/mbCAN/VHAL, но часто рядом:

| Величина | Формула | Где |
|----------|---------|-----|
| Литры (линейно) | `pct / 100 × tankLiters` | `FuelLevelMath` / `FuelCalibrationLive` |
| Калиброванные литры | smart estimator от sensor liters + ambient °C | `FuelSmartEstimator` — см. [fuel-refuels-calibration.md](fuel-refuels-calibration.md) |

---

## 6. Быстрый индекс scale/offset

```
TBox LOC:     lat/lon/alt = raw/1e6 (±dir); speed/course = raw/10
TBox PowVol:  V = raw/1000
TBox Cycle:   V=raw/1000; P=raw/36; v=raw/16; a=raw/1000−2; rpm=raw/4; yaw=raw/100−180
TBox CAN:     steer=(raw−32767)/16; rpm=raw/4; oilT=raw−40; speed=raw/16; V=raw/10
              L/100km=raw/160; engT=raw×0.75−48; tyreT=raw−60; P=raw/36
              setT=raw/4; cabin/out=raw×0.5−40
mbCAN/VHAL HVAC setpoint: 32…60 → raw/2; 160…300 → raw/10; 16…30 шаг 0,5 → уже °C
VHAL RPM:     rpm = raw×4
VHAL coolant: °C = raw×0.75−48
VHAL gas pedal: % = raw×100/255
SLA limit:    km/h = (raw−1)×5
```

При изменении формул обновляйте этот файл вместе с тестами декодеров и, для property HU, [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md).
