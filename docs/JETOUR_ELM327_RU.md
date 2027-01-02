# Jetour Dashing — ELM327: протокол, PID и коды ошибок

Справочник по диагностике Jetour Dashing (платформа 1.5T/1.6T + 7DCT) через ELM327-совместимый адаптер: адресация ECU, инициализация, чтение/очистка DTC по UDS, каталог из **96 UDS-PID** с формулами и коды ошибок вариатора CVT25. Транспорт — CAN 11 bit 500 kbps (ISO 15765-4, «протокол 6» по нумерации ELM).

Артефакты в репозитории:

- [jetour/jetour_dashing_pids.json](jetour/jetour_dashing_pids.json) — PID-профиль Dashing (122 записи, 96 уникальных по HDR+CMD+SBI);
- runtime-копия в APK: `app/src/main/assets/obd/jetour_dashing_pids.json` (виджет OBD + автоматизации `elm327_metric` / `uds:HDR:CMD`);
- [jetour/chery_cvt25.db](jetour/chery_cvt25.db) — база из 39 кодов DTC вариатора CVT25 (BSON: `02` + код ASCII + NUL + u32-длина текста LE + текст; полный список — §5).

Ср. [docs/OBD_ELM327_RU.md](OBD_ELM327_RU.md) — ELM-стек TBox Monitor (Mode 01 + selective Jetour UDS). Полный каталог блоков, DID идентификации, live-параметров и сервисных действий: [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md).

## 1. Адресация ECU (CAN 11 bit)

Краткая таблица адресов платформы Chery/Jetour (запрос → ответ). Полный список имён и ранних пар `6xx` — [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md) §2–3. Не смешивать с DoIP-картой, где ответ часто `+0x80`.

```
7E0→7E8  Engine #1          700→710  Engine #2          702→712  Transmission #1/AWD
7E1→7E9  Transmission #2    703→713  Transmission #3    720→730  ABS
640→650  BCM                646→656  SRS/Airbags        663→673  Parking sensors
666→676  Around view system 66C→67C  Power rear gate    682→692  Rain light sensor
701→711  Fuel pump          705→715  EVCC               724→734  Power steering
72B→73B  EGS/CSA            72E→73E  FCM                740→750  BCM / TPMS#1
747→757  ICM                74A→75A  IHU (MCU ГУ)       74B→75B  HVAC
74C→75C  T-BOX/ECall        760→770  BDM / PEPS         763→773  RADAR/PDC
768→778  ERA                76C→77C  Power lift gate    782→792  Seat heat L1
783→793  Wireless charger   788→798  DMC-IHU            789→799  CCP
7C3→7D3  Radar RL           7C7→7D7  Seat heat L2       7C9→7D9  Seat heat R2
7C4→7D4  Radar RR           7A6→7B6  Seat heat R1       7AF→7BF  CIR
7E3→7EB  MCU (не IHU)       7E5→7ED  BMS                7E6→7EE  Charger
```

**Именование IHU:** в каталоге платформы пара `74A→75A` часто подписана Infotainment / HU. В TBox это **IHU** — MCU головного устройства (S32K144, UDS SoftwareConfiguration `22 D0 09`, см. [MCU_SOFTWARE_CONFIG_RU.md](MCU_SOFTWARE_CONFIG_RU.md)). Историческое «MCU ГУ» = IHU. Строка `7E3→7EB MCU` в таблице — **другой** блок (не IHU); не путать с MCU/IHU ГУ.

Правило ответов: двигатель 7E0→7E8 и КПП 7E1→7E9 — обычный **+8**; нестандартные блоки отвечают **+0x10** (подтверждено PID-профилем Dashing: ABS 720→730, TPMS#2 728→738, TPMS#1 740→750, HVAC 74B→75B; Engine#2 700→710 задаётся в таблице явно). Пара **74A→75A** (IHU) — **+0x20**. Пара **745→765** в полной диагностической таблице имён не найдена: `765→775` там подписан как APM, кузовной BCM на платформе сидит на `640→650` и `740→750`. `740` одновременно используется TPMS#1 и BCM — имя выбирать по ответу идентификации.

## 2. Инициализация адаптера

Рабочая последовательность:

```
ATZ
ATE0          (дважды, с задержкой 300 мс)
ATD
ATH1
ATM0
ATS0
ATAT1
ATAL
ATSP6
ATST64        (таймаут 400 мс; для перебора протоколов стартовать с ATST96)
0100          → ждём 41 00 от 7E8
```

- `0100` → `41 00` от 7E8 подтверждает CAN 11 bit 500k (протокол 6). Для Mode 01 достаточно функционального `ATSH7DF` + `0100`.
- Если `0100` — NO DATA, попробовать `22F400` (WWH-OBD): на новых (2025+) Chery/Jetour есть смысл.
- `ATCRA` (фильтр ответов) важен: на шине много блоков, без фильтра в ответ попадают кадры чужих ECU.
- На адаптерах с ручным flow control по умолчанию выключенным мультифреймовые ответы дают `BUFFER FULL` — тогда включать manual FC (см. §3).

## 3. Формат запросов к блоку

Каждый запрос к конкретному блоку = настройка заголовка + flow control + сама команда:

```
ATSH<hdr>        запрос (например ATSH7E0)
ATCRA<resp>      фильтр ответов (ATCRA7E8)
ATFCSH<resp>     flow control: адрес ответа
ATFCSD300000     flow control: данные (BS=0, ST=0)
ATFCSM1          flow control: ручной режим
1001             диагностическая сессия (ответ 50 03 ...)
22xxxx           UDS ReadDataByIdentifier (ответ 62 xxxx ...)
ATAR;ATFCSM0     сброс: убрать фильтр, вернуть авто-FC
```

- Таймаут на запрос ~2500 мс; при `BUFFER FULL` — manual flow control (как выше).
- Команды длиннее ~15 hex-символов идут мультифреймом (первый кадр `10..`, FC-ответ `30..`, продолжение `21/22...`) — ELM с ATFCSM1 делает это сам.
- Между блоками сбрасывать `ATFCSM0`/`ATAR`, иначе ручной FC останется настроенным на чужой заголовок.
- Пинг в простое (`ATRV`/`0100`) держит сессию живой.

## 4. Чтение и очистка DTC (двигатель, UDS)

Последовательность для 7E0 (другие блоки — те же команды со своим HDR/ответом из §1):

```
ATSH7E0
ATCRA7E8
ATFCSH7E8
ATFCSD300000
ATFCSM1
1001          → 50 03 ...
1902AF        → 59 02 FF ... (список DTC, мультифрейм)
1902AC        → 59 02 ...  (вариант с другой маской статусов)
14FFFFFF      → 54 ...      (очистка всех DTC; positive = 54)
ATFCSM0
ATAR
```

- `1902AF` — reportDTCByStatusMask, маска включает confirmed+pending+permanent; `1902AC` — другой набор статусов. Точные битовые маски уточнять эмпирически.
- Очистка: `14FFFFFF` (ClearDiagnosticInformation, группа all). Обычные OBD-режимы `03`/`07`/`0A` тоже работают через функциональный `7DF` для стандартизованных кодов.
- Пример опроса HVAC (74B):

```
ATSH74B
ATCRA75B
ATFCSH75B
ATFCSD300000
ATFCSM1
1001          → 50 03
22F190        → 62 F190 ... (VIN блока)
22F410        → 62 F410 ...
ATFCSM0
```

## 5. Коды ошибок вариатора CVT25 (39 кодов)

Все коды принадлежат трансмиссии (TCU = ECU 702/7E1, блоки SBW). `SBW` — shift-by-wire селектор. Остальные DTC Jetour — стандартные SAE-коды, описываются обычным словарём (`assets/obd/dtc_*.tsv` в TBox Monitor).

| Код | Описание |
|---|---|
| P175100 | Invalid Engine Actual Torque Signal |
| P175200 | Invalid Brake Pedal Signal |
| P175300 | Invalid Gas Pedal Signal |
| P175400 | Invalid Vehicle Speed Signal |
| P175500 | Invalid Front Left Speed Signal |
| P175600 | Invalid Front Right Speed Signal |
| P175700 | Invalid Rear Left Speed Signal |
| P175800 | Invalid Rear Right Speed Signal |
| P175900 | Invalid Engine Coolant Signal |
| P176000 | Invalid Odormeter (odometer) Signal |
| P176100 | ABS Invalid |
| P176200 | Invalid Master Cylinder Pressure Signal |
| P095600 | Manual Mode Fault |
| U007388 | CAN Bus Off |
| P071500 | Unreasonable Turbine Speed Signal |
| P079100 | Unreasonable Primary Speed Signal |
| P072000 | Unreasonable Secondary Speed Signal |
| P093700 | Unreasonable Oil Temperature Signal |
| P084000 | Unreasonable Primary Pressure Signal |
| P084500 | Unreasonable Secondary Pressure Signal |
| P178000 | SBW CAN Bus Off |
| P178100 | Lost Communication with TCU |
| P178200 | Invalid Data From TCU |
| P178300 | SBW Safety Fault |
| P178400 | SBW Internal Communication Fault |
| P178500 | SBW External Input Fault |
| P178600 | SBW Electrical Fault |
| P178700 | SBW Over Temperature |
| P178800 | SBW Not Tuned |
| P178900 | SBW PID Control Fault |
| P179000 | SBW Mechanical Fault |
| P172500 | Lost Communication with SBW |
| P172600 | Invalid Data From SBW |
| P172700 | SBW Wrong Action |
| P172888 | TCU CAN2 Bus Off |
| P173100 | EGS Request Invalid |
| P088300 | TCU System Over Voltage |
| P088200 | TCU System Under Voltage |
| P070200 | Safety Cut Off Test Failure |

## 6. PID-каталог Dashing (96 UDS-запросов)

### 6.1. Состав

| HDR | Блок | Сессия/FC | Кол-во |
|---|---|---|---|
| 7E0 | ECM (двигатель 1.5T/1.6T) | `1001` | 35 |
| 7E1 | КПП (7DCT «DCT7» = 14 PID + «DCT6w» = 17 PID — два поколения DCT) | `1001` | 31 |
| 720 | ABS (скорости колёс, угол руля) | `ATFCSH720/ATFCSD300000/ATFCSM1/ATCRA730` | 5 |
| 740 | TPMS #1 (давление/температура/ID датчиков) | `ATFCSH740/…/ATCRA750` | 12 |
| 728 | TPMS #2 (второй комплект — запаска/прицеп) | `ATFCSH728/…/ATCRA738` | 12 |
| 74B | HVAC (температура испарителя) | `ATFCSH74B/…/ATCRA75B` | 1 |

Парность TPMS#1/#2 и DCT7/DCT6w: в профиле два варианта одних и тех же PID (разные годы/комплектации); рабочий вариант выбирается по факту ответа.

### 6.2. Формат записи `jetour_dashing_pids.json`

- `NM` — английское отображаемое имя (flavor `en`). Для `ru` APK имена подменяет
  `assets/obd/jetour_uds_names_ru.tsv` (`JetourUdsNameCatalog`, ключ `uds:HDR:CMD`);
  HDR/CMD/декод не меняются.
- `CMD` — UDS-запрос `22xxxx`; `HDR` — заголовок запроса (CAN 11 bit);
- `MUL`/`DIV`/`OFS` — множитель/делитель/смещение (value = raw × MUL ÷ DIV + OFS);
- `FR` — символьная формула (`A` = raw, `if(…;…;…)`);
- `UN` — индекс единицы измерения: 1=км/ч, 5=кПа, 6=об/мин, 7=°, 10=В, 12=л/ч, 13=Н·м, 14=%, 15=°C, 43=м/с², 44=мс, 48=бар, 69=гПа;
- `DL` — длина данных в байтах (`DL=2` — 16-бит big-endian raw; без DL — однобайтовый); `SBI` — индекс байта в ответе (для «вложенных» PID);
- `TP` = 1 — тип данных float;
- `BCM` — before-команды (`;`-разделитель), `ACM` — after-команды; `BCM:"1001"` = перед серией запросов послать `1001` на этот заголовок; строки `ATFCSH…/ATFCSD300000/ATFCSM1/ATCRA…` — ручной flow control с фильтром ответов, `ATAR;ATFCSM0` — сброс после.

### 6.3. Полная таблица (96 PID)

| HDR | CMD | Название | Формула | Ед. | Before (BCM) | After (ACM) | Прочее |
|---|---|---|---|---|---|---|---|
| 720 | 223003 | [ABS] Front left wheel speed | ×0.0563 | км/ч | ATFCSH720;ATFCSD300000;ATFCSM1;ATCRA730 | ATAR;ATFCSM0 | DL=2 |
| 720 | 223004 | [ABS] Front right wheel speed | ×0.0563 | км/ч | ATFCSH720;ATFCSD300000;ATFCSM1;ATCRA730 | ATAR;ATFCSM0 | DL=2 |
| 720 | 223005 | [ABS] Rear left wheel speed | ×0.0563 | км/ч | ATFCSH720;ATFCSD300000;ATFCSM1;ATCRA730 | ATAR;ATFCSM0 | DL=2 |
| 720 | 223006 | [ABS] Rear right wheel speed | ×0.0563 | км/ч | ATFCSH720;ATFCSD300000;ATFCSM1;ATCRA730 | ATAR;ATFCSM0 | DL=2 |
| 720 | 22300C | [ABS] Steering angle | ×0.1 | ° | ATFCSH720;ATFCSD300000;ATFCSM1;ATCRA730 | ATAR;ATFCSM0 | DL=2 |
| 728 | 223400 | [TPMS#2] FL Sensor ID | — | — | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | DL=4 |
| 728 | 223401 | [TPMS#2] FR Sensor ID | — | — | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | DL=4 |
| 728 | 223402 | [TPMS#2] RL Sensor ID | — | — | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | DL=4 |
| 728 | 223403 | [TPMS#2] RR Sensor ID | — | — | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | DL=4 |
| 728 | 223404 | [TPMS#2] FL Pressure | ×3.52 ÷255 | бар | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 223405 | [TPMS#2] FR Pressure | ×3.52 ÷255 | бар | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 223406 | [TPMS#2] RL Pressure | ×3.52 ÷255 | бар | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 223407 | [TPMS#2] RR Pressure | ×3.52 ÷255 | бар | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 223408 | [TPMS#2] FL Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 223409 | [TPMS#2] FR Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 22340A | [TPMS#2] RL Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 728 | 22340B | [TPMS#2] RR Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH728;ATFCSD300000;ATFCSM1;ATCRA738 | ATFCSM0;ATAR | — |
| 740 | 223400 | [TPMS#1] FL Sensor ID | — | — | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | DL=4 |
| 740 | 223401 | [TPMS#1] FR Sensor ID | — | — | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | DL=4 |
| 740 | 223402 | [TPMS#1] RL Sensor ID | — | — | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | DL=4 |
| 740 | 223403 | [TPMS#1] RR Sensor ID | — | — | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | DL=4 |
| 740 | 223404 | [TPMS#1] FL Pressure | ×3.52 ÷255 | бар | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 223405 | [TPMS#1] FR Pressure | ×3.52 ÷255 | бар | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 223406 | [TPMS#1] RL Pressure | ×3.52 ÷255 | бар | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 223407 | [TPMS#1] RR Pressure | ×3.52 ÷255 | бар | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 223408 | [TPMS#1] FL Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 223409 | [TPMS#1] FR Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 22340A | [TPMS#1] RL Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 740 | 22340B | [TPMS#1] RR Temperature | ×6.5 ÷10 +(-40) | °C | ATFCSH740;ATFCSD300000;ATFCSM1;ATCRA750 | ATFCSM0;ATAR | — |
| 74B | 226202 | [HVAC] Evaporator temperature | — | °C¹ | ATFCSH74B;ATFCSD300000;ATFCSM1;ATCRA75B | ATAR;ATFCSM0 | — |
| 7E0 | 220102 | [ECM] Indicated real engine torque | ×100 ÷65535 | % | 1001 | — | DL=2 |
| 7E0 | 220103 | [ECM] Engine temperature | ×0.75 +(-48) | °C | 1001 | — | — |
| 7E0 | 220108 | [ECM] Vehicle speed (high res) | ×78.12 ÷10000 | км/ч | 1001 | — | DL=2 |
| 7E0 | 22010A | [ECM] Battery voltage | ×0.0391 ÷100 | В | 1001 | — | DL=2 |
| 7E0 | 22010D | [ECM] Intake air temperature | ×0.75 +(-48) | °C | 1001 | — | — |
| 7E0 | 220111 | [ECM] Fuel flow | ×0.0021456 | л/ч | 1001 | — | DL=2 |
| 7E0 | 220112 | [ECM] Brake booster pressure | ×0.039062 | гПа | 1001 | — | DL=2 |
| 7E0 | 220114 | [ECM] Boost pressure | ×0.039062 | гПа | 1001 | — | DL=2 |
| 7E0 | 220125 | [ECM] Relative air charge | ×0.75 | % | 1001 | — | — |
| 7E0 | 22012E | [ECM] Temperature of upstream throttle valve | ×0.75 +(-48) | °C | 1001 | — | — |
| 7E0 | 22012F | [ECM] Engine coolant temperature: linearised and calculated | ×0.75 +(-48) | °C | 1001 | — | — |
| 7E0 | 220132 | [ECM] Gear | FR:`if(A=7;-1;A)` | — | 1001 | — | — |
| 7E0 | 220136 | [ECM] Real ignition angle | ×0.75 | ° | 1001 | — | — |
| 7E0 | 220141 | [ECM] Longtitudinal acceleration | ×0.217 | м/с² | 1001 | — | — |
| 7E0 | 220148 | [ECM] Vehicle speed (output to scan tool) | ×78.12 ÷10000 | км/ч | 1001 | — | DL=2 |
| 7E0 | 220156 | [ECM] Engine oil temperature | ×0.023437 +(-273.15) | °C | 1001 | — | DL=2 |
| 7E0 | 220166 | [ECM] Exhaust gas temperature in front of pre-catalyst out of model | ×0.023437 +(-273.15) | °C | 1001 | — | DL=2 |
| 7E0 | 22016D | [ECM] Injection time | ×0.0128 | мс | 1001 | — | DL=2 |
| 7E0 | 220170 | [ECM] Ignition retard Cyl.1 | ×0.75 | ° | 1001 | — | — |
| 7E0 | 220171 | [ECM] Ignition retard Cyl.2 | ×0.75 | ° | 1001 | — | — |
| 7E0 | 220172 | [ECM] Ignition retard Cyl.3 | ×0.75 | ° | 1001 | — | — |
| 7E0 | 220173 | [ECM] Ignition retard Cyl.4 | ×0.75 | ° | 1001 | — | — |
| 7E0 | 220174 | [ECM] Knock control reference level Cyl.1 | ×5 ÷65535 | В | 1001 | — | DL=2 |
| 7E0 | 220175 | [ECM] Knock control reference level Cyl.2 | ×5 ÷65535 | В | 1001 | — | DL=2 |
| 7E0 | 220176 | [ECM] Knock control reference level Cyl.3 | ×5 ÷65535 | В | 1001 | — | DL=2 |
| 7E0 | 220177 | [ECM] Knock control reference level Cyl.4 | ×5 ÷65535 | В | 1001 | — | DL=2 |
| 7E0 | 22017C | [ECM] Engine temperature at start | ×0.75 +(-48) | °C | 1001 | — | — |
| 7E0 | 220181 | [ECM] Misfires: Cyl.2 | — | — | 1001 | — | DL=2 |
| 7E0 | 220182 | [ECM] Misfires: Cyl.3 | — | — | 1001 | — | DL=2 |
| 7E0 | 220184 | [ECM] Area of misfire: min rpm | ×40 | об/мин | 1001 | — | — |
| 7E0 | 220185 | [ECM] Area of misfire: max rpm | ×40 | об/мин | 1001 | — | — |
| 7E0 | 220186 | [ECM] Area of misfire: min load | ×100 ÷255 | % | 1001 | — | — |
| 7E0 | 220187 | [ECM] Area of misfire: max load | ×100 ÷255 | % | 1001 | — | — |
| 7E0 | 22018A | [ECM] Misfires: Cyl.1 | — | — | 1001 | — | DL=2 |
| 7E0 | 2201CA | [ECM] Auxiliary water pump duty cycle | ×0.7812 | % | 1001 | — | — |
| 7E1 | 220106 | [DCT7] Clutch 1 Pressure | — | кПа | 1001 | — | DL=2 |
| 7E1 | 220107 | [DCT7] Clutch 2 Pressure | — | кПа | 1001 | — | DL=2 |
| 7E1 | 220110 | [DCT7] Oil Temperature | +(-40) | °C | 1001 | — | — |
| 7E1 | 220130 | [DCT7] Clutch Oil Temperature Estimate | +(-40) | °C | 1001 | — | — |
| 7E1 | 220145 | [DCT7] Current gear | FR:`if(A=8;-1;A)` | — | 1001 | — | DL=2 |
| 7E1 | 220148 | [DCT7] Clutch 1 Torque | — | Н·м | 1001 | — | — |
| 7E1 | 220149 | [DCT7] Clutch 2 Torque | — | Н·м | 1001 | — | — |
| 7E1 | 22014A | [DCT7] Gear engaged on Shaft 1 | FR:`if(A=8;-1;A)` | — | 1001 | — | DL=2 |
| 7E1 | 22014B | [DCT7] Gear engaged on Shaft 2 | FR:`if(A=8;-1;A)` | — | 1001 | — | DL=2 |
| 7E1 | 22015A | [DCT7] Clutch Overheat Threshold #1 counter | +(-40) | — | 1001 | — | — |
| 7E1 | 22015B | [DCT7] Clutch Overheat Threshold #2 counter | +(-40) | — | 1001 | — | — |
| 7E1 | 22015C | [DCT7] Clutch Overheat Threshold #3 counter | +(-40) | — | 1001 | — | — |
| 7E1 | 220175 | [DCT7] Clutch 1 Pressure Requested | — | кПа | 1001 | — | DL=2 |
| 7E1 | 220176 | [DCT7] Clutch 2 Pressure Requested | — | кПа | 1001 | — | DL=2 |
| 7E1 | 220A67 | [DCT6w] Input shaft 1 speed | ×0.5 | об/мин | 1001 | — | DL=2 |
| 7E1 | 220A68 | [DCT6w] Input shaft 2 speed | ×0.5 | об/мин | 1001 | — | DL=2 |
| 7E1 | 220A6A | [DCT6w] Odometer | ×100 ÷10000 | км | 1001 | — | DL=4 |
| 7E1 | 220A6B | [DCT6w] Clutch 1 Desired Torque | ×1250 ÷10000 | Н·м | 1001 | — | DL=2 |
| 7E1 | 220A6C | [DCT6w] Clutch 2 Desired Torque | ×1250 ÷10000 | Н·м | 1001 | — | DL=2 |
| 7E1 | 220A77 | [DCT6w] Clutch 1 Estimated Torque | ×1250 ÷10000 | Н·м | 1001 | — | DL=2 |
| 7E1 | 220A78 | [DCT6w] Clutch 2 Estimated Torque | ×1250 ÷10000 | Н·м | 1001 | — | DL=2 |
| 7E1 | 220A7D | [DCT6w] Transmission Oil Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |
| 7E1 | 220A81 | [DCT6w] Clutch 1 Friction Disc Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |
| 7E1 | 220A8C | [DCT6w] Clutch 2 Friction Disc Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |
| 7E1 | 220A92 | [DCT6w] Clutch 1 Actual Pressure | ×64 ÷32767 | бар | 1001 | — | DL=2 |
| 7E1 | 220A94 | [DCT6w] Clutch 1 Desired Pressure | ×64 ÷32767 | бар | 1001 | — | DL=2 |
| 7E1 | 220A95 | [DCT6w] Clutch 2 Desired Pressure | ×64 ÷32767 | бар | 1001 | — | DL=2 |
| 7E1 | 220AA8 | [DCT6w] Clutch 2 Actual Pressure | ×64 ÷32767 | бар | 1001 | — | DL=2 |
| 7E1 | 220AAC | [DCT6w] Transmission Control Unit Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |
| 7E1 | 220AC9 | [DCT6w] Transmission Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |
| 7E1 | 220ACA | [DCT6w] Original Transmission Temperature | ×2500 ÷10000 | °C | 1001 | — | DL=2 |

Примечания к таблице:

- Формулы: `×a ÷b +(c)` = value = raw·a/b + c. `FR:` — символьная формула (для передач: 0xFF/7/8 → «N»).
- `DL=2` — 16-бит big-endian raw; без DL — однобайтовый raw.
- ¹ В записи HVAC `UN=1` (км/ч) — явная ошибка каталога; по смыслу (Evaporator temperature) это °C.
- ECM-температуры: `×0.75 −48` (линейная аппроксимация линейзированной OBD-температуры); EGT `×0.023437 −273.15`; DCT6w-температуры `×2500 ÷10000`; скорости колёс ABS `×0.0563` км/ч; TPMS-давление `×3.52 ÷255` (бар), TPMS-температура `×6.5 ÷10 −40` °C.
- ECM `220148`/`220108`: `×78.12 ÷10000` = скорость (2 байта, единица 0.0078125 км/ч на бит).
- `220111 Fuel flow ×0.0021456` л/ч — расход топлива; в л/100км переводится по скорости.
- Заголовки 720/728/740/74B требуют ручного flow control с ATCRA-фильтром ответа (730/738/750/75B), т.е. ответные идентификаторы: ABS 720→730 (+0x10), TPMS#1 740→750 (+0x10), TPMS#2 728→738 (+0x10), HVAC 74B→75B (+0x10) — платформенное правило «ответ +0x10 для нестандартных блоков» (ср. Engine#2 700→710 в §1).

## 7. Ограничения

- Таблица ECU (§1) — платформенные адреса; реальная конфигурация Dashing может отличаться (например, DMC-IHU/T-BOX могут не отвечать на `1001` без security access). Полный перечень блоков, включая ранние пары `6xx` и RBCM без восстановленного адреса, — [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md).
- PID-формулы — профиль платформы X70/X90/X95/Dashing + DCT; Dashing 2024+ с другим ПО ЭБУ может отвечать иначе (двойные варианты DCT7/DCT6w и TPMS#1/#2 в профиле прямо указывают на ревизии).
- TPMS-давление `×3.52 ÷255` даёт бар при 1-байтовом raw (0..255 → 0..3.52 бар); для непрямых датчиков с 2-байтовым raw формула может отличаться.
- Разница масок `1902AF` vs `1902AC` — только эмпирически: AF включает confirmed+pending+permanent, AC — другой набор.

## 8. Практический вывод для TBox Monitor

1. Jetour Dashing — CAN 11 bit 500k (протокол 6), обычный OBD-II: `0100` отвечает от `7E8`; двигатель = 7E0/7E8. Функциональный `ATSH7DF` + `0100` достаточно для Mode 01.
2. Для диагностики без запросов к конкретным ECU manual flow control не нужен (мультифреймы DTC — это и есть manual FC по 7E8).
3. DTC: стандартизованный UDS поверх CAN11: `1001` → `1902AF`/`1902AC` → `14FFFFFF` на `7E0/7E8`; на других блоках — пары из таблицы §1. Описания CVT25 — §5.
4. IHU (`74A→75A`) — конфиг/терминал TBox: [OBD_ELM327_RU.md](OBD_ELM327_RU.md), [MCU_SOFTWARE_CONFIG_RU.md](MCU_SOFTWARE_CONFIG_RU.md). Прочие «расширенные» блоки (HVAC 74B, BCM 640/740, ICM 747, T-BOX 74C и т.д.) — тот же формат §3 (`ATSH`/`ATCRA`/`ATFC` + сессия + `22xxxx`). Сервисные действия и полный каталог — [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md).
5. Не забывать `ATCRA` (фильтр ответов) — на насыщенной шине без него ответы чужих ECU попадают в ReadData.
6. **PID-каталог (§6) — готовая таблица 96 UDS-запросов** с формулами и before/after-последовательностями: ECM 7E0 (35 PID: температура ДВС/масла/EGT, давление наддува, расход топлива, пропуски зажигания, детонация), КПП 7E1 (31 PID: давления/температуры/моменты сцеплений 7DCT и 6DCT, передаточные валы, odometer), ABS 720 (скорости колёс ×0.0563, угол руля), TPMS 740/728 (давление/температура/ID датчиков), HVAC 74B (испаритель). Для TBox-виджетов это даёт точные данные, которых нет в штатном CAN-стеке (ср. `docs/MBCAN_VHAL_PARAMETERS_RU.md`).
7. Правило ответов нестандартных блоков подтверждено профилем: ABS 720→**730**, TPMS#2 728→**738**, TPMS#1 740→**750**, HVAC 74B→**75B** — везде +0x10, как Engine#2 700→710 в §1. Двигатель 7E0→7E8 и КПП 7E1→7E9 — обычный +8.
