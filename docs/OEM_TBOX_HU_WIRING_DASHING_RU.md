# Штатная проводка TBOX ↔ головное устройство (Dashing)

OEM-контекст **заводского** модуля TBOX и его связи с IHU (Audio), без aftermarket ESP32. Протокол UDP/tbox-proxy — [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md); remote/VP — [TBOX_REMOTE_CONTROL_RU.md](TBOX_REMOTE_CONTROL_RU.md).

## Источник

- [Яндекс.Диск (OEM PDF)](https://disk.yandex.ru/d/mpA0-OSqzuCLIg)
- **EN EWD 2023-12-26** (JX65 v00): *TBOX System*, *Audio System* (разъёмы A–D), *AVM/DMS/OMS* video, Instrument Panel fuse table; доп. контекст remote start — `X-1 электрика`
- Парафраз; полные альбомы жгутов в git не копируются

См. также: [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md), [OEM_ABBREVIATIONS_DASHING_RU.md](OEM_ABBREVIATIONS_DASHING_RU.md), OEM DTC — [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md), питание ГУ — [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) (§OEM предохранители).

## Питание и предохранители

На схеме *TBOX System* к модулю сведены линии **30 / 30a / 30b / IGN / ACC1 / ACC2** и предохранители панели приборов:

| Предохр. | Номинал (EWD) | OEM-нагрузка (сводка) | Заметка для TBM |
|----------|---------------|------------------------|-----------------|
| **RF24** | 10 A | CEM / GVW / TFT / **T-BOX** / ADAS / FCM / OBD / Fragrance | Общий «мозговой» контур с CEM и ADAS |
| **RF16** | 10 A | **T-BOX** / GVW / Bluetooth / BSD / microwave radar / External Speaker / NFC | Соседний контур TBOX+радиосвязь/радары |
| **RF20** | 7.5 A | ERA-GLONASS | eCall; в TBM UI нет |
| **EF26** | 20 A | ADAS Controller | Моторный отсек |
| **EF07** | 7.5 A | FRM / Front Microwave Radar | — |
| **EF44** | 5 A | EPB Switch / Microwave Radar | Пересечение с EPB SW |

Точная раскладка клемм блока — в EWD *Instrument Panel Fuse Description*. Для отладки «пропало питание ГУ/TBOX» смотри также Audio: **RF11 / RF12 / RF40** (Audio), **RF10** (ICM & ERA & DAB) — таблица в [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md).

## CAN к TBOX

На схеме TBOX явно подписаны пять систем: **Chassis CAN1 / Chassis CAN2 / Entertainment / Power / Body**. Модуль — участник всех семейств; детали узлов — [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md).

На пинах TBOX (фрагмент определения модуля): KL15, питание/статус, B-CAN H/L, линии «to Head Unit», MIC in/out, mute, кнопка SOS / connection status — рядом с видеоразъёмом к ГУ.

## Аудио и сигналы TBOX ↔ IHU (Audio D и соседние)

Разъём **Audio D** (IHU) несёт, среди прочего:

| Пин (EWD) | Назначение (парафраз) |
|-----------|------------------------|
| D01 / D07 | TBOX Audio + / − |
| D02 | TBOX Audio GND |
| D03 | TBOX Audio Mute In |
| D08 / D09 | Front Right MIC ± |
| D04 / D10 | LED BSD L/R (не аудио) |

На разъёме **TBOX** рядом: выход/вход микрофона к HU, analog ground, **to Head Unit**, mute, индикаторы SOS, detection статуса кнопки.

**Audio C** — I-CAN H/L, KL15, микрофоны салона.  
**Audio B** — питание ГУ: **Operation/Memory Power**, **Trigger Power Supply ACC**, ground, headrest speakers, backlight.  
На общем виде Audio также: **Battery + / −**, **P-CAN**, **B-CAN**, **C-CAN1/2**, **I-CAN**.

Это **не** aftermarket [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md).

## Видео T-BOX → Head Unit

На схеме *AVM Camera, DMS Camera, OMS Camera*:

| OEM-метка | Пример разъёма (EWD) | Trim / условие |
|-----------|----------------------|----------------|
| T-BOX to Head Unit / Video (T-BOX) | **I-067** / I-068 | Видеоканал TBOX→IHU |
| DMS (MAIN) / DMS Camera | I-030 / I-014 | KING PLUS / SPORT / MAX / ULTRA |
| OMS (MAIN) / OMS Camera | B-062 / B-001 | KING MAX / ULTRA |
| RVC (MAIN) / Rear Camera | B-152 / T-020 | конфигурация с задним видом |
| AVM Front / Rear / LH / RH | B-028, T-020, F-006, H-006 | panoramic view configuration |

Мост к AIS `input_id` / camd: [CAMERAS_A9_RU.md](CAMERAS_A9_RU.md), [CAMD_RU.md](CAMD_RU.md). Четырёхпроводной video join — B-061 → Audio C/D.

## ACC / IGN / KL15 / KL30 vs софт

| OEM на схеме | Смысл | Не путать с |
|--------------|-------|-------------|
| **ACC1 / ACC2**, Trigger Power **ACC** на Audio B | Питание/триггер зажигания-аксессуаров | **ACC адаптивный круиз** (ADAS) |
| **IGN** | Зажигание | — |
| **KL15** | Клемма «зажигание» на TBOX/ICM/Audio | — |
| **KL30** | Постоянное + АКБ (на ICM/ERA и др.) | — |
| Софт TBox Monitor `acc_status` / VP keystate | Статус с TBox/протокола | Круиз ACC в [MBCAN…](MBCAN_VHAL_PARAMETERS_RU.md) |

Путаница терминов «ACC» усиливается OEM-схемами: в UI/логах всегда уточнять **зажигание** vs **круиз**.

## Remote start / BT (контекст для VP)

В `X-1 электрика` описаны сценарии дистанционного и BT-запуска, связь с CEM/PEPS и головным устройством. Это **OEM-контекст** для уже разобранных VP-типов CRT `0x26` ([TBOX_REMOTE_CONTROL_RU.md](TBOX_REMOTE_CONTROL_RU.md)), а не новый протокол. При расхождении править docs/сверку VP, не выдумывать кадры.

## Неизвестно

- Полная распиновка всех 40 пинов TBOX «как в книге» — смотреть EWD §*TBOX Module Definition*; сюда вынесены только якоря для TBM.
- Разводка Ethernet/USB между TBOX и ГУ в EN EWD **не сведена** в эту заметку (на практике Monitor ходит UDP `192.168.225.1` — [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md)).
)
