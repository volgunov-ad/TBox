# Комплектации JX65 / Dashing: DMS, OMS, ADAS, экран

Зачем: понять, **почему на конкретной машине нет камеры, виджета ADAS или «ожидаемого» AIS-входа**. Источник — *Configuration Table* V1.6 и метки *Only for KING…* в **EN EWD 2023-12-26**; PDF на [Яндекс.Диске](https://disk.yandex.ru/d/mpA0-OSqzuCLIg). Парафраз, не копия прайса.

Связано: [CAMERAS_A9_RU.md](CAMERAS_A9_RU.md), [CAMD_RU.md](CAMD_RU.md), [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md), [OEM_ABBREVIATIONS_DASHING_RU.md](OEM_ABBREVIATIONS_DASHING_RU.md).

## Как читать названия

В Version Description EWD фигурируют маркетинговые линейки **RADIANT STAR / KING PRO / PLUS / SPORT / MAX / ULTRA**.  
В Configuration Table колонки названы иначе: **Standard / Entry / HEntry / Basic / Youth / Travel / Flagship** при силовых **1.5T-6MT / 1.5T-6DCT / 1.6T-7DCT**.

Однозначного столбца «KING MAX = Travel» в извлечённом тексте **нет**. Ниже:

- таблица по **колонкам Configuration Table**;
- отдельно — **метки на видеосхемах** (KING PLUS/SPORT/MAX/ULTRA).

При сомнении смотреть фактическое оборудование на машине (DMS/OMS в салоне, размер экрана, наличие ACC/BSD в штатном меню).

## Экран и камеры салона (Configuration Table)

| Функция | Standard | Entry | HEntry | Basic | Youth | Travel | Flagship |
|---------|----------|-------|--------|-------|-------|--------|----------|
| Экран | 12.8″ | 12.8″ | 12.8″ | 12.8″ | 12.8″ | **15.6″** | **15.6″** |
| **DMS** (Eye/Behavior, усталость) | нет | нет | нет | нет | **есть** | **есть** | **есть** |
| **OMS** (interior / Baby Care) | нет | нет | нет | нет | нет | **есть** | **есть** |
| Remote Start | нет | нет | есть | есть | есть | есть | есть |
| Emergency Call (ERA) | есть | есть | есть | есть | есть | есть | есть |

## ADAS / обзор (фрагмент Configuration Table)

● = заявлено, ○ = опция, — = нет (по таблице EWD).

| Функция | Standard | Entry | HEntry | Basic | Youth | Travel | Flagship |
|---------|----------|-------|--------|-------|-------|--------|----------|
| Обычный круиз (constant) | — | ● | ● | ● | — | — | — |
| **ACC** full-speed | — | — | — | — | ● | ● | ● |
| ICA / LKA / TJA / HMA | — | — | — | — | ● | ● | ● |
| FCW / AEB / LDW | — | — | — | — | ● | ● | ● |
| **BSD** / DOW / merge assist | — | — | — | — | — | ● | ● |
| RCTA | — | — | — | — | — | ● | ● |
| **SLA** | — | — | — | — | ● | ● | ● |
| Transparent chassis | — | — | — | — | ● | ● | ● |
| 360° panoramic | — | — | ○ | ● | ● | ● | ● |
| Rear reversing + guideline | ● | ● | ● | ● | ● | ● | ● |
| APA | — | — | — | — | — | ● | ● |
| EPB / AUTOHOLD | ● на всех колонках | | | | | | |

Полная матрица (HiCar, FOTA, Huawei ADA…) в EWD длиннее — в TBM не нужна; при необходимости открывать PDF.

## Метки на схеме видео (AVM / DMS / OMS)

Схема *AVM Camera, DMS Camera, OMS Camera*:

| Канал | OEM-условие на схеме |
|-------|----------------------|
| DMS | Only for **KING PLUS / SPORT / MAX / ULTRA** |
| OMS | Only for **KING MAX / ULTRA** |
| RVC | Only for Reversing View Configuration |
| AVM LH/RH (+ panoramic front/rear) | Only for Panoramic View Configuration |
| PM2.5 / UV / anion (климат) | Often **KING MAX / ULTRA** на Auto A/C |

Это согласуется с тем, что DMS/OMS в Configuration Table появляются ближе к верхним колонкам, но **имена KING\* ≠ имена колонок таблицы** — не склеивать без проверки на машине.

## Практический вывод для camd / виджетов

- Нет DMS/OMS в trim → не ждать кадр `dms_service` / `oms_service` / sharecamera; AIS input **1** (OMS) и **3** (DMS/RVC по XML) могут отсутствовать физически.
- Нет panoramic → четвёрка AVM (AIS **4/5/8/9**) может быть неполной или отсутствовать; RVC при этом часто всё равно есть.
- Нет ACC/BSD в штате → соответствующие mbCAN/VHAL сигналы могут молчать или быть заглушками; это не баг Monitor.
- EPB есть на всех комплектациях таблицы — отсутствие лампы в UI скорее софт/источник сигнала, не «нет EPB на машине».

## Неизвестно

- Точный маппинг RU прайсов дилера (названия пакетов 2024–2026) → колонка V1.6.
- Наличие железа vs «серый» пункт меню на конкретной прошивке ГУ.
)
