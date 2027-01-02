# IHU / GU MCU (A9 S32K144) — карты CAN из прошивки

**IHU** (Infotainment Head Unit) — то же, что MCU ГУ: SoC S32K144 на головном устройстве.
UDS diag-пара `74A→75A` (см. [JETOUR_ELM327_RU.md](../JETOUR_ELM327_RU.md) §1, [JETOUR_UDS_DASHING_RU.md](../JETOUR_UDS_DASHING_RU.md), [MCU_SOFTWARE_CONFIG_RU.md](../MCU_SOFTWARE_CONFIG_RU.md)).

Источник: **только** ELF MCU A9

`IVI_Chery_JX65-Intel_S32K144_20240904_V097.21.009.elf` (V097.21.009, S32K144).

Ничего из TBox Monitor, mbCAN/VHAL JSON или предположений здесь нет: только таблицы
`CanRxId0` / `CanRxDataPtr` / `CanRxDataLen`, `CanTxId0` / `CanTxDataPtr` / `CanTxDLC`
и DWARF-структуры `_c_<MSG>_msgTypeTag`.

## Документы

| Файл | Содержание |
|---|---|
| [CAN_RX_DECODE_V097_RU.md](CAN_RX_DECODE_V097_RU.md) | Все RX-кадры MCU: CAN ID, DLC, имя буфера, каждое поле (байт/биты) |
| [CAN_TX_ENCODE_V097_RU.md](CAN_TX_ENCODE_V097_RU.md) | Все TX-кадры MCU: CAN ID, DLC, имя буфера, каждое поле + индекс `IlPutTx*` |

Связанный обзор без побитовой карты: [HEAD_UNITS_CAN_COMPATIBILITY_RU.md](../HEAD_UNITS_CAN_COMPATIBILITY_RU.md).
Сравнение 97/101: [MCU_OTA_FLASH_97_101_RU.md](../MCU_OTA_FLASH_97_101_RU.md).
Разбор прошивки приборки (другой SoC, AC7811): [ICM/](../ICM/README.md).

## Соглашения

1. **CAN ID** в таблицах Vector: в `CanRxId0` / `CanTxId0` лежит значение `can_id << 2` (u16 LE). В документах указан сам `can_id`.
2. **DLC** — `CanRxDataLen` / `CanTxDLC` (длина, которую IL считает для буфера; у RX может быть меньше фактического DLC на шине).
3. **Имя сообщения** — символ BSS-буфера по указателю из `CanRxDataPtr` / `CanTxDataPtr`.
4. **DWARF bitfield (ARM EABI, контейнер 16 бит LE):** у члена `DW_AT_data_member_location = loc`, `DW_AT_bit_size = bs`, `DW_AT_bit_offset = bo` (отсчёт `bo` от MSB контейнера).  
   `word = d[loc] | (d[loc+1] << 8)`, `lsb_start = 16 - bo - bs`, поле занимает биты `lsb_start … lsb_start+bs-1` контейнера.  
   Нумерация битов в байте: **бит 0 = младший**. Запись вида `d[B][lo:hi]` — включительно.
5. Структуры `*_RDS_msgTypeTag` — дубликаты раскладки для RDS; в таблицах взяты `_c_<MSG>_msgTypeTag` без `_RDS`.
6. Поля с суффиксами `_0` / `_1` в DWARF — отдельные куски одного логического сигнала (как в IL). Склейка значений здесь не описывается. Для TX соответствующий `IlPutTx*` часто называется без суффикса (`IlPutTxIHU_5_R_Set_Temperature` пишет оба куска).
7. Имена `unusedN` — запас/паддинг из DWARF, не сигналы приложения.
8. Записи RX с `ptr=0` / `DLC=0` (`0x340`, `0x305`) — слоты таблицы без буфера в этом образе.

## Объём V097

- RX: **78** слотов `CanRx*` (из них 76 с буфером и DWARF), **870** полей (включая `unused*`).
- TX: **26** кадров `CanTx*`, **414** полей.
- `IlPutTx*`: **194** функции записи TX-полей.
