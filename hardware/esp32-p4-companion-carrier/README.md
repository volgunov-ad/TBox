# ESP32-P4 Companion Carrier (MVP)

Несущая плата под **Waveshare ESP32-P4-WIFI6-DB-M** для автомобильного компаньона TBox:
3×CAN (TJA1050), UM980 RTK, выносной компас I2C, Waveshare SIM7600G-H, DC-DC Mean Well **NSD15-12S5**,
оптронные DI (IGN + 2), драйверы 2 реле, делитель АКБ → ADC.

План софта/пинов: [`docs/ESP32_P4_COMPANION_PLAN_RU.md`](../../docs/ESP32_P4_COMPANION_PLAN_RU.md).  
Протокол S3-компаньона: [`docs/ESP32_COMPANION_RU.md`](../../docs/ESP32_COMPANION_RU.md).

## Открыть в KiCad

KiCad **8+**: открыть `esp32-p4-companion-carrier.kicad_pro`.  
Символы/посадочные — `libs/` (таблицы `sym-lib-table` / `fp-lib-table` уже в проекте).

Схема — **черновик r0.1**: символы и глобальные метки сеток расставлены; полная графика проводников
и ERC — следующий проход в GUI. PCB — контур **160×100 мм** и предварительная рассадка модулей.

Перегенерация артефактов:

```bash
python3 hardware/esp32-p4-companion-carrier/gen_kicad.py
```

## Карта GPIO (план §3.3 → разъём DB-M)

| Функция | GPIO | Примечание |
|---------|------|------------|
| TWAI0 TX/RX | 2 / 3 | → TJA1050 #0 CTX/CRX |
| TWAI1 TX/RX | 4 / 5 | → TJA1050 #1 |
| TWAI2 TX/RX | 20 / 21 | → TJA1050 #2 |
| UM980 UART | 22 / 23 | ESP TX=22 → UM980 **RX3**; ESP RX=23 ← **TX3** |
| Mag I2C | 7 / 8 | SDA/SCL; общая шина DB (экран/аудио на DB-M без панели — ок) |
| ADC бортсети | 49 | делитель с **+12V** на входе NSD15 |
| Ignition | 28 | оптрон |
| DI0 / DI1 | 31 / 32 | оптроны |
| Relay0 / 1 | 29 / 30 | NMOS → вывод жгута (внешние реле) |
| MODEM_PWR_EN | 33 | hard-cut VIN модема (P-FET) |
| MODEM_PWK | 46 | PWK Waveshare (уровень согласован модулем) |
| USB host DP/DM | 25 / 24 | или MX1.25 4PIN на DB → USB SIM7600 |

Занято платой DB: C5 SDIO **14–19**, RESET **54**; UART0 **37/38** (CH343).

## UM980 (AliExpress)

Листинг: [Unicore UM980 RTK module](https://aliexpress.ru/item/1005009578760958.html)  
SKU в ссылке: `12000049520356660`.

Breakout ~квадрат, USB-C + SMA + IPEX, backup supercap, кабель **6P**:

| Пин жгута | Сигнал | На carrier |
|-----------|--------|------------|
| 1 | **5V** | +5V после NSD15 |
| 2 | **RX3** | ← GPIO22 (ESP TX) |
| 3 | **TX3** | → GPIO23 (ESP RX) |
| 4 | RTK | опционально LED/GPIO позже |
| 5 | EVT | NC / reserved |
| 6 | GND | GND |

На самом модуле также выведены **SDA/SCL** — это **I2C GNSS**, не компас.  
Компас — отдельный разъём `J_MAG` на шине P4 GPIO7/8 (кабель 20–50 см, как на S3).

Питание модуля: **5 V** на разъём (на борту LDO → 3.3 V чипа). Не подавать 5 V на пин `3.3V` модуля.

## SIM7600G-H

Waveshare модуль **38.8×42.0 мм**, VIN **5–26 V**, USB + PWK/RST/FLT.  
На carrier: VIN через Q1 (GPIO33), USB D+/D− с P4 host, PWK ← GPIO46.

## Питание

```
АКБ +12V ──fuse──┬── NSD15-12S5 ── +5V ── P4 VSYS / UM980 5V
                 ├── делитель → GPIO49
                 └── Q1 (PWR_EN) ── MODEM VIN
P4 3V3 ── компас / оптроны (логика) / подтяжки
```

NSD15 SIP (по SPEC Mean Well): пины **1 +Vin, 2 −Vin, 3 CTRL, 4 +Vout, 5 −Vout, 6 TRIM**; корпус **50.8×25.4×10.2 мм**.

## Жгут 2.54 мм (`J_HARN`)

| Пин | Сигнал |
|-----|--------|
| 1 | +12V |
| 2 | GND |
| 3 | IGN (+12V sense) |
| 4 | DI0 |
| 5 | DI1 |
| 6 | RLY0 (open-drain к катушке/внешнему реле) |
| 7 | RLY1 |
| 8 | NC |

Отдельно три 3-пин разъёма CAN0/1/2: **CANH / CANL / GND** (+ терминирование 120 Ω на плате, джампер по желанию).

## Компас

Разъём `J_MAG` **3V3 / GND / SDA / SCL**. Чипы как в S3-прошивке: RM3100 / IST8310 / MMC5983 / QMC/HMC… (автодетект).  
Отдельный товарный линк не фиксировали — любой I2C mag 3.3 V.

## Статус

- r0.1: библиотеки, черновая схема/PCB, этот README, BOM.
- Далее: дорисовать проводники в Eeschema, ERC/DRC, уточнить сверловку UM980/SIM7600 по штангенциркулю после прихода плат, Gerber.
