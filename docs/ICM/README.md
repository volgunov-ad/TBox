# ICM (Jetour JX65 / Dashing) — разбор прошивки UpdateApp

Источник: **только** пользовательские S19/SREC образа ICM

| Файл | SHA-256 | Роль |
|---|---|---|
| `icm-9yw-f16-7911075hb-flashdriver.s19` | `732232f42d160d0e907254363632234b31523ed15dc8bc47108081ea8890de4d` | Flash-driver / параметры алгоритма прошивки (32 B @ `0x019F0000`) |
| `jetour_jx65_updateapp_bv104_sv0.05_hv0.0.5_20240311.srec` | `dd933b4fd0730a89f4e6f90233a3024d24299f95666673983f53c51ddce8f7b1` | UpdateApp ICM (приложение обновления приборки) |

Ничего из TBox Monitor, mbCAN/VHAL JSON или предположений о недостающих образах здесь нет:
только парсинг S0/S3/S7, CRC/VT заголовка, ASCII/UTF-8 строки, эвристика mailbox-таблицы
и перенос **имён** CAN ID из [GU_MCU/CAN_RX_DECODE_V097_RU.md](../GU_MCU/CAN_RX_DECODE_V097_RU.md)
там, где ID совпал с таблицей ICM.

Дата разбора: **2026-12-07** (Europe/Moscow). Партномер: **`F16-7911075HB`**. SoC: **AutoChips AC7811** (S0: `JX65_AC7811_2023.srec`).

## Документы

| Файл | Содержание |
|---|---|
| [FIRMWARE_TEARDOWN_RU.md](FIRMWARE_TEARDOWN_RU.md) | Формат S19/SREC, карта памяти UpdateApp, BL vs app, версии, UI-строки, UDS/DID (что есть / чего нет), метод |
| [CAN_MAILBOX_UPDATEAPP_RU.md](CAN_MAILBOX_UPDATEAPP_RU.md) | 62 CAN ID из mailbox-таблицы UpdateApp + имена по доке ГУ V097, где совпали |
| [FUEL_LEVEL_SIGNAL_RU.md](FUEL_LEVEL_SIGNAL_RU.md) | Уровень топлива: `0x301`/`ICM_1_FuelLevel` на шине; ADC в UpdateApp без доказанной связи; LUT/фильтр % не восстановлены |

Связанный обзор шины: [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](../VEHICLE_CAN_TOPOLOGY_DASHING_RU.md) (ICM на Body CAN).  
Карты MCU ГУ (другой SoC, S32K144): [GU_MCU/](../GU_MCU/README.md).  
Сигналы ICM со стороны Monitor: [RAW_VALUE_FORMULAS_RU.md](../RAW_VALUE_FORMULAS_RU.md), [MBCAN_VHAL_PARAMETERS_RU.md](../MBCAN_VHAL_PARAMETERS_RU.md).

## Соглашения

1. **Источник истины** — два указанных S19/SREC. Слот bootloader’а (`0x08000000`…`0x08009FEF`) в поставке **отсутствует**; о нём говорится только как о незаполненном регионе flash.
2. **UpdateApp ≠ полный flash ICM.** Имя файла / S0 / CRC-заголовок подтверждают роль образа обновления приложения.
3. **CAN ID** в [CAN_MAILBOX_UPDATEAPP_RU.md](CAN_MAILBOX_UPDATEAPP_RU.md) — значения `u32 LE` из дескрипторов UpdateApp. Имена сообщений — **не** из ICM-образа: они перенесены из документации MCU ГУ V097 при совпадении ID. Направление RX/TX по таблице ICM однозначно не размечено.
4. **UDS / DID** из этих двух файлов **не восстанавливаются** (см. teardown §8). Не выводить карту DID из совпадений байт в Thumb-коде.
5. ZIP `all_update_JX65_…V097…` из того же комплекта загрузок — прошивка **IVI S32K144** (MCU ГУ), к ICM AC7811 не относится.
6. Префикс `9YW` в имени flashdriver — площадочный/релизный ярлык поставки; как ASCII в бинарнике UpdateApp **не найден**.
