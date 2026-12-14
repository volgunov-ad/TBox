# BOM — ESP32-P4 Companion Carrier r0.1

| # | Поз. | Кол. | Что | Источник / примечание |
|---|------|------|-----|------------------------|
| 1 | U1 | 1 | ESP32-P4-WIFI6-DB-M (без MIPI) | Waveshare |
| 2 | U2 | 1 | Mean Well NSD15-12S5 | 12→5 V, 3 A |
| 3 | U3 | 1 | Waveshare SIM7600G-H 4G Module | + LTE MAIN SMA/IPEX |
| 4 | U4 | 1 | Unicore UM980 breakout | AE [1005009578760958](https://aliexpress.ru/item/1005009578760958.html) sku `12000049520356660` |
| 5 | — | 1 | GNSS антенна SMA (активная по возможности) | к UM980 |
| 6 | J_MAG | 1 | Магнитометр I2C 3.3 V на кабеле | RM3100 / IST8310 / … |
| 7 | U5–U7 | 3 | TJA1050 CAN module | Voltiq или аналог 6-pin |
| 8 | Rterm | 3 | 120 Ω | терминирование CAN |
| 9 | U8–U10 | 3 | PC817 / 4N25 | IGN, DI0, DI1 |
| 10 | Q1 | 1 | P-FET +12 V hard-cut | modem VIN, ≥3 A pulse |
| 11 | Q2–Q3 | 2 | NMOS SOT-23 | драйвер реле |
| 12 | R_DIV | 2 | 100k + 22k (подбор) | делитель 12 V → ADC ≤3.3 V |
| 13 | F1 | 1 | Предохранитель ~3–5 A | вход +12 V |
| 14 | J_HARN | 1 | Header 2.54 1×8 | жгут авто |
| 15 | J_CANx | 3 | Header 2.54 1×3 | CANH/CANL/GND |
| 16 | — | 1 | Carrier PCB | этот проект |

Не входит в PCB, но нужно для стенда: Nano-SIM, LTE-антенна, USB-кабель прошивки DB-M, внешние реле/нагрузки на RLY0/1.
