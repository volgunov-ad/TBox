# ESP32-P4 Companion Carrier (MVP)

Несущая плата под **Waveshare ESP32-P4-WIFI6-DB-M** для автомобильного компаньона TBox:
3×CAN (TJA1050), UM980 RTK, выносной компас I2C, Waveshare SIM7600G-H, DC-DC Mean Well **NSD15-12S5**,
оптронные DI (IGN + 2), драйверы 2 реле, делитель АКБ → ADC.

План: [`docs/ESP32_P4_COMPANION_PLAN_RU.md`](../../docs/ESP32_P4_COMPANION_PLAN_RU.md).

## KiCad 10

Открывать **`esp32-p4-companion-carrier.kicad_pro`** в **KiCad 10**.

Форматы файлов (как пишет KiCad 10.0):

| Файл | version |
|------|---------|
| `.kicad_sch` | `20260306` |
| `.kicad_pcb` / `.kicad_mod` | `20260206` |
| `.kicad_sym` | `20251024` |

r0.1 не открывался: лишняя `)` после `(lib_symbols)`, UUID не в формате UUID,
урезанный `.kicad_pro` без `top_level_sheets`, заголовки KiCad 8.

r0.2 всё ещё не открывался в KiCad 10.0.5: у вложенных unit-символов был
префикс `lib:NAME_0_1` (нужно короткое `NAME_0_1`), а у `gr_text` —
`(at x y unlocked)` (pcbnew ждёт только `(at x y)`).

Перегенерация:

```bash
python3 hardware/esp32-p4-companion-carrier/gen_kicad.py
```

## Карта GPIO (план §3.3)

| Функция | GPIO |
|---------|------|
| TWAI0 TX/RX | 2 / 3 |
| TWAI1 TX/RX | 4 / 5 |
| TWAI2 TX/RX | 20 / 21 |
| UM980 UART | 22→RX3 / 23←TX3 |
| Mag I2C | 7 / 8 |
| ADC бортсети | 49 |
| Ignition / DI0 / DI1 | 28 / 31 / 32 |
| Relay0 / 1 | 29 / 30 |
| MODEM_PWR_EN / PWK | 33 / 46 |
| USB host DP/DM | 25 / 24 |

## UM980

AE [1005009578760958](https://aliexpress.ru/item/1005009578760958.html) sku `12000049520356660`.  
Жгут 6P: `5V / RX3 / TX3 / RTK / EVT / GND`. SDA/SCL на модуле — I2C GNSS, не компас.

## Статус

- r0.3: проверено `kicad-cli` 10.0.5 (`sch/pcb upgrade` успешно).
- Далее: проводники в Eeschema, ERC/DRC, сверловка по железу, Gerber.
