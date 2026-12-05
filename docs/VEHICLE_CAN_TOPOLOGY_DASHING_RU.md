# Топология CAN Jetour Dashing (OEM)

Краткий ориентир по **заводским шинам** автомобиля (не по API mbCAN/VHAL головного устройства). Нужен при диагностике «почему сигнала нет на ГУ» и при сопоставлении модулей (TBOX, ADAS, климат) с семейством шины.

## Источник

- Публичная папка OEM: [Яндекс.Диск](https://disk.yandex.ru/d/mpA0-OSqzuCLIg)
- Опора: **JETOUR DASHING Electrical Wiring Diagram**, EN, **Version 00, 2023-12-26** (JX65), раздел *Network Topological Diagram* и схемы узлов TBOX / Audio / ADAS / ESP&EPB
- Текст ниже — **парафраз и сводные таблицы**, не копия страниц EWD

Связанные заметки: [OEM_TBOX_HU_WIRING_DASHING_RU.md](OEM_TBOX_HU_WIRING_DASHING_RU.md), [OEM_ABBREVIATIONS_DASHING_RU.md](OEM_ABBREVIATIONS_DASHING_RU.md), [OEM_TRIM_FEATURES_DASHING_RU.md](OEM_TRIM_FEATURES_DASHING_RU.md), программный слой ГУ — [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md) и [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md).

## Важно: это не mbCAN

| Слой | Что это | Где в TBox Monitor |
|------|---------|--------------------|
| **Vehicle CAN** (этот документ) | Физические/логические шины кузова, шасси, развлечений; шлюзы | Только docs / hardware debug |
| **mbCAN / VHAL** | Софтстек ГУ Mengbo/Adayo: property id, JNI, VHAL | `UniversalCanRepository`, виджеты, автоматизации |
| **TBox CRT (UDP)** | Кадры, которые ARM TBox отдаёт приложению через tbox-proxy | [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md) |

Сигнал в Monitor **не привязан один-к-одному** к имени шины из EWD. Таблица ниже — ориентир «какой ECU вообще на этой шине», а не карта decode.

## Семейства шин (по Network Topology)

На схемах Dashing явно выделены:

| Шина (OEM) | Типичные обозначения на пинах | Роль (кратко) |
|------------|------------------------------|---------------|
| **Power CAN** | P-CAN H/L | Силовая/трансмиссионная: ESP, TCU, ECU, OBD; T-BOX и GVW (высокие комплектации) |
| **Chassis CAN1** | C-CAN1 H/L | Шасси-1: T-BOX, ESP, EPS (угол), OBD; GVW на high-config |
| **Chassis CAN2** | C-CAN2 H/L | Шасси-2 / ADAS-контур: радары, FCM, ADAS Controller, ERA-GLONASS-B, airbag, рычаг/актуатор КПП, T-BOX |
| **Body CAN** | B-CAN H/L | Кузов: CEM, HVAC, ADAS (часть), ICM, зеркала, Bluetooth-модуль, T-BOX, доменные контроллеры L/R |
| **Entertainment CAN** | I-CAN H/L | Мультимедиа: Audio (IHU), HUD, wireless charging, spiral cable (руль), активный выпуск, T-BOX |
| **LIN** | отдельные линии | Датчики/актуаторы низкого уровня (дождь, антиpinch и т.п.) — см. раздел LIN в том же EWD |

Дополнительно на схемах встречаются **Left / Right Distribution Gateway** (распределённые шлюзы) и в аббревиатурах **CGW** (Central Gateway). Полные 94-пиновые таблицы GW в репозиторий не переносились — при hardware debug смотреть EWD §*Left/Right Distribution Gateway Module Definition*.

Часть узлов помечена **Only for High Configuration** / trim-метками KING\* — см. [OEM_TRIM_FEATURES_DASHING_RU.md](OEM_TRIM_FEATURES_DASHING_RU.md).

## Кто на какой шине (сводка)

Узлы собраны по диаграммам topology + схемам модулей. Список **неполный**; «?» — в EWD видно подключение, но роль для TBM не разобрана.

### Power CAN

- ESP Controller, TCU-6DCT / TCU-7DCT, ECU (1.5T / 1.6T), OBD / OBD2 / OBD_HIDE
- **T-BOX**, GVW (high-config)

### Chassis CAN1

- **T-BOX**, ESP, EPS / Angle Sensor, OBD
- GVW RH (high-config)

### Chassis CAN2

- **T-BOX**, ADAS Controller, Multi-function Front View Camera (**FCM**), Front / Corner Microwave Radar (**FRM** и углы), ERA-GLONASS-B, Airbag, Angle Sensor, Shift Actuator / lever (DCT)
- Часть радаров — private/internal CAN на пинах FRM/FCM (**не** путь Monitor)

### Body CAN

- **T-BOX**, **CEM**, HVAC (**CLM**-контур), Instrument Cluster, ADAS Controller (вторая нога), Bluetooth Module, зеркала, Power Back Door, Domain Controller L/R, External Speaker, Light Show, Hidden Door Handle, collision warning radar RL/RR (по схеме)

### Entertainment CAN

- **T-BOX**, **Audio / IHU** (разъёмы C/D: I-CAN, плюс на том же узле B/P/C-CAN — см. wiring-док), HUD, Wireless Charging, Spiral Cable, Active Exhaust Noise L/R, OBD

## TBOX на нескольких шинах

Модуль TBOX на topology одновременно виден на **Power, Chassis CAN1, Chassis CAN2, Body, Entertainment**. Это согласуется со схемой *TBOX System* и пинами Audio/TBOX (C-CAN1/2, B-CAN, P-CAN, I-CAN). Подробнее питание и аудио/видео к ГУ: [OEM_TBOX_HU_WIRING_DASHING_RU.md](OEM_TBOX_HU_WIRING_DASHING_RU.md).

## Gateway

- **Left / Right Distribution Gateway** — физические шлюзы между сегментами (пины A/B/C в EWD).
- **CGW** — в словаре аббревиатур; отдельная однозначная «коробка CGW» на topology-страницах как единственный хаб **не выделена** так же явно, как Dist. GW — считать CGW логическим центральным шлюзом OEM-терминологии, детали — в полном EWD.
- Monitor **не** ходит напрямую в private CAN радаров/FCM; доступ — через то, что уже проброшено в mbCAN/VHAL и/или TBox CRT.

## Ориентир «сигнал Monitor ↔ семейство шины»

Только эвристика для логов, не decode-таблица:

| Тема в TBM | Вероятное OEM-семейство | Примечание |
|------------|-------------------------|------------|
| Климат / HVAC widgets | Body CAN ↔ CLM + IHU | [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md) §Климат |
| ACC / SLA / FRM-виджеты | Chassis CAN2 + Body (ADAS) | Private radar CAN с ГУ недоступен |
| EPB park lamp | Power CAN (ESP&EPB) → ICM/BCM на ГУ | [MBCAN…](MBCAN_VHAL_PARAMETERS_RU.md) EPB |
| TPMS | В EWD почти нет электрики; данные на ГУ через CEM/mbCAN | Шасси-мануал: датчики на ободе |
| TBox UDP / CRT | Модуль TBOX на всех шинах + Ethernet/USB к ГУ | Не путать с Entertainment CAN |
| Камеры AIS / camd | Видеожгуты к IHU, не CAN | [CAMERAS_A9_RU.md](CAMERAS_A9_RU.md) |

## Неизвестно / не тащить

- Message-level матрица ID на каждой шине (нужен NEW CAN EWD или трассировка) — **не сведено**.
- Полные pinout Dist. GW — только по необходимости hardware debug.
- Соответствие маркетинговых trim ↔ конкретный Dist. GW population — см. trim-док; пробелы помечены там.

OEM DTC (в т.ч. U-коды «потеря связи» по узлам на этих шинах): [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md).
)
