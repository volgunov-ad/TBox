# Аббревиатуры OEM Jetour Dashing (EWD) ↔ TBox Monitor

Словарь по **EN EWD 2023-12-26** (раздел Abbreviation) и соседним схемам. Не полный OEM-глоссарий — только то, что полезно читать рядом с docs/кодом TBM.

Источник PDF: [Яндекс.Диск](https://disk.yandex.ru/d/mpA0-OSqzuCLIg). Парафраз EN full name; колонка «в TBM» — где встречается у нас или «не используем».

| OEM | Полное имя (EN EWD / смысл) | Где в TBM |
|-----|-----------------------------|-----------|
| **CGW** | Central Gateway | Docs топологии; в коде ГУ нет отдельного CGW API |
| **CEM** | (кузовной контроллер; на схемах CEM + PEPS) | BCM/свет/двери через mbCAN; VHAL `CEM_*`; [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md) |
| **PEPS** | Passive Entry Passive Start | Косвенно (замок, remote); отдельного PEPS UI нет |
| **IHU** | Infotainment Head Unit | ГУ A9/A10; mbCAN/VHAL; [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) |
| **ICM** | Instrument Cluster Module | EPB lamp / ICM alarm; [MBCAN…](MBCAN_VHAL_PARAMETERS_RU.md) |
| **CLM** | Climate Module | Климат-виджеты + dual-source `0x52F`; OEM логика CLM↔IHU в §Климат MBCAN |
| **TBOX** | Telematics BOX | [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md), [OEM_TBOX_HU_WIRING_DASHING_RU.md](OEM_TBOX_HU_WIRING_DASHING_RU.md) |
| **FCM** | Front Camera Module | ADAS/SLA контекст; private CAN; trim |
| **FRM** | Front Radar Module | ACC/ADAS; deep diag / домены Acc* |
| **ADAS** | Advanced Driver Assistance System | Виджеты ACC/SLA/LKA и др. |
| **EPB** | Electrical Park Brake | `EpbParkLampDomain`, виджет ручника |
| **ESP** | Electronic Stability Program | Телеметрия ESP_5 (колёса); модуль ESP&EPB в EWD |
| **TPMS** | Tire Pressure Monitor System | `TirePressureDomain`; в EWD почти нет жгута |
| **BSD** | Blind Spot Detection | Deep diag / stock; trim Travel/Flagship |
| **ERA-GLONASS** | Система вызова экстренных служб | Только glossary / fuse RF20; UI нет |
| **AVM** | Around View Monitor | [CAMERAS_A9_RU.md](CAMERAS_A9_RU.md), `:camd` |
| **DMS** | Driver Monitoring System | `dms_service` / sharecamera; trim |
| **OMS** | Occupant / interior camera («Baby Care» в config) | `oms_service`; trim MAX/ULTRA |
| **RVC** | Rear View Camera | AIS / camd задний вход; OEM RVC(MAIN) |
| **SAS / SAM** | Steering Angle (Module) | Угол руля / DR |
| **EPS** | Electric Power Steering | Угол/усилие; Chassis CAN1 |
| **EMS / ECU** | Engine Management | Обороты/темп. через ГУ или TBox CAN |
| **TCU** | Transmission Control Unit | PRND / передачи |
| **ABS** | Anti-lock Brake System | Рядом с ESP на Power CAN |
| **ABM** | Air Bag Module | Не используем в TBM |
| **YAS** | Yaw acceleration Sensor | Lateral accel / DR |
| **DLC** | Data Link Connector (OBD) | Диагностика, не продукт |
| **GVW** | (контроллер «GVW» на high-config схемах) | Не используем; на шинах с TBOX |
| **MFS** | Multi Function Switch | Кнопки руля / hard_key |
| **ESCL** | Electrical Steering Column Lock | Не используем |
| **PLG** | Power Lift Gate | Багажник / trunk |
| **RSM** | Rain Sensor Module | Не используем |
| **IMMO** | Immobilizer | Не используем |
| **ACC** *(два смысла)* | (1) клемма/триггер зажигания на схемах; (2) Adaptive Cruise | **Всегда различать**; круиз — ADAS § MBCAN |

Гибридные аббревиатуры EWD (DHT, IPB, BMS, VCU…) к бензиновому Dashing JX65 в практике TBM **не применялись** — оставлены в OEM-таблице без колонки кода.

Топология шин: [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md). Комплектации: [OEM_TRIM_FEATURES_DASHING_RU.md](OEM_TRIM_FEATURES_DASHING_RU.md). Каталог OEM DTC (P/B/C/U): [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md).
)
