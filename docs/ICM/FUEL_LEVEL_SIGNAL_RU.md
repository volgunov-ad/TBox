# ICM UpdateApp — сигнал уровня топлива (что видно / чего нет)

Источник: UpdateApp SV0.05 / flashdriver S19 + перекрёстно [GU_MCU/CAN_RX_DECODE_V097_RU.md](../GU_MCU/CAN_RX_DECODE_V097_RU.md).  
Соглашения: [README.md](README.md). Полный разбор образа: [FIRMWARE_TEARDOWN_RU.md](FIRMWARE_TEARDOWN_RU.md).

## Display % на шине

ГУ читает **`ICM_1_FuelLevel`**: кадр **`0x301`** (`CGW_ICM_1`), **байт 4**, 8 бит. В Monitor / VHAL — **0…100** identity.

В UpdateApp слот mailbox `0x301` есть (буфер `0x200054dc`, см. [CAN_MAILBOX_UPDATEAPP_RU.md](CAN_MAILBOX_UPDATEAPP_RU.md)). Код образа читает **другие** байты этого буфера; **доступа к байту +4 (FuelLevel) не найдено**.

## ADC

В UpdateApp есть драйвер **ADC AC7811** (`0x40003000`), init с каналом **`2`** и параметром **`1700`** через масштаб `(x·4095)/5000` (похоже на мВ→код при Vref 5 V). **Привязка этого канала к датчику топлива и к `ICM_1_FuelLevel` не доказана.**

## Фильтр / LUT

Таблиц сопротивление→% / ADC→%, строк уровня бака и фильтра, однозначно привязанного к FuelLevel, **в этих двух файлах нет**. Полный конвейер датчика, по имеющимся артефактам, в UpdateApp **не восстанавливается** (нужен полный app/BL).

Сброс среднего расхода в UI: строки `A.F.C Clear` — это **не** уровень бака.
