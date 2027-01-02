# План: компаньон на ESP32-P4-WIFI6-M

> Статус: **железо в KiCad** (схема + PCB, **2026-12-19**); USB-хаб **CH334F** разведён и проверен (DRC 0; USB-пары length-match; CAN/UART/питание ок). Прошивка P4 ещё не начата. Решения §7: **RNDIS к ГУ отказались**; модем MVP — UART A7670E; опционально USB-модем с DN2 хаба. Mini-PCIe **не** делаем.  
> **Исходники KiCad живут вне git и в этом репозитории их нет.** Проект платы: `D:\Dashing\Компаньон\компаньон\`. Производственный комплект: `D:\Dashing\Компаньон\компаньон\production\`. Каталог `hardware/` в git не возвращать без отдельного решения.  
> Модуль: [Waveshare ESP32-P4-WIFI6-M](https://docs.waveshare.com/ESP32-P4-WIFI6) (2×20 штыри, 71×21 мм; то же семейство, что DB-M).  
> База сегодняшнего компаньона (S3): [`firmware/esp32-companion/`](../firmware/esp32-companion/), [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md), [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md).  
> BLE-реле / телефоны: [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md).  
> Климат-дисплей на P4 (другая плата 7B) — **не** этот документ.

## 1. Цель

Один блок **компаньон** на **ESP32-P4 + ESP32-C5**:

| Функция | Как |
|---------|-----|
| 4G uplink ESP | **A7670E** по UART + PPP (`esp_modem`); питание soft/hard cut |
| Телеметрия ESP | MQTT / SMS / AT через тот же модем (не через ГУ) |
| Интернет клиентам | SoftAP на C5 (ESP-Hosted) + NAPT с PPP — **малая скорость** (~0.7–1.5 Мбит/с) |
| Протокол с ГУ | **USB CDC** на J8 (как S3) |
| 3× CAN | 3× TWAI + 3× TJA105x (все в MVP) |
| GNSS | UART → UM980 |
| Компас | I2C |
| Борт / зажигание | ADC (делитель) + цифровой вход |
| GPIO | **2 входа + 2 реле** (+ ignition отдельно) |
| BLE | кнопки Shelly Blu, телефоны, BLE-реле |

**Не цели MVP:** экран/MIPI на этой плате; CAN FD; **USB RNDIS/ECM гаджет к ГУ**; толстый интернет на ГУ через компаньон; замена TBox RNDIS; climate-display; USB Host‑модем (SIM7600 и т.п.) для раздачи на ГУ.

## 2. Архитектура

```mermaid
flowchart TB
  subgraph HU["ГУ Jetour — USB Host"]
    APP["TBox Monitor"]
    TBOX["TBox RNDIS<br/>192.168.225.0/24"]
  end

  subgraph P4["ESP32-P4-WIFI6-M"]
    CDC["USB FS CDC gadget<br/>GPIO26/27 → J8"]
    PROTO["companion proto<br/>JSON frames"]
    PPP["esp_modem PPP"]
    TELE["MQTT / SMS / AT"]
    TWAI["3× TWAI"]
    UART["UART UM980"]
    I2C["I2C mag"]
    ADC["ADC volt"]
    DIN["GPIO: ignition + in0/in1"]
    REL["GPIO: relay0/relay1"]
    MPWR["MDM_PWR + MDM_PWRKEY<br/>+ GNSS_PWR"]
  end

  subgraph C5["ESP32-C5 via ESP-Hosted"]
    AP["SoftAP + NAPT"]
    BLE["BLE: Blu / phone / relay"]
  end

  MODEM["A7670E UART"]
  PHONES["Телефоны"]
  CLOUD["Облако / SMS"]
  BUS1["CAN 1"]
  BUS2["CAN 2"]
  BUS3["CAN 3"]

  APP --- CDC
  APP --- TBOX
  CDC --- PROTO
  MODEM --- PPP
  PPP --- TELE
  TELE --- CLOUD
  MPWR --- MODEM
  PPP --- AP
  AP --- PHONES
  TWAI --- BUS1
  TWAI --- BUS2
  TWAI --- BUS3
  C5 --- P4
```

### 2.1 USB к ГУ (через хаб CH334F)

- Только **CDC** gadget (как S3). **RNDIS / ECM / NCM к ГУ — отказались** (не MVP и не цель).
- OTA и протокол — по **CDC**; семантика кадров та же, что у S3.
- TBox остаётся на своём RNDIS `192.168.225.0/24`; компаньон **не** поднимает второй ethernet на ГУ.
- **Интернет на ГУ от компаньона** — не цель MVP (при желании ГУ может STA в SoftAP — вне MVP).
- **USB-хаб на плате:** **CH334F** (MTT, self-powered, `PSELF` = NC), кварц 12 МГц SMD3225-4P (pads 2/4 → GND на PCB).
  - **UP** ← J8 (Molex Micro-Fit 2×2): сети `USB_HUB_UP_P` / `USB_HUB_UP_N`; **VBUS J8 = NC**.
  - **DN1** → ESP FS **PHY1** GPIO26/27 (`USB1P1_P1` / `USB1P1_N1`) — CDC gadget.
  - **DN2** → разъём **J15 `USB_MDM`** (1×3: D+ / D− / GND, **без VBUS**) — провода к внешнему USB-модему; питание модема со своей ветки `+5V_MDM` / J4.
  - **DN3 / DN4** → **J14** dual stacked USB-A; polyfuse F2 + GANG `PWREN#` (Q7 AO3401A) на `+5V_USB_A`.
  - ESD: **USBLC6-2SC6** (SOT-23-6) U11 UP / U12–U13 USB-A.
  - LCSC (проверено в наличии 2026-12-19): U10 `C5187527`, Y1 `C9002`, U11–U13 `C7519`, F2 `C883156`, Q7 `C15127`, J14 `C3197848`, J15 `C49257`; 100nF 0805 → `C1711` (не `C49678`, OOS).
- **VBUS на J8 не подключен (NC).** Компаньон self-powered (12 В → DC‑DC). VBUS ГУ **не** сажать на `+5V` платы и **не** на `USB0_5V` модуля.
- MX1.25 4PIN HS OTG модуля в MVP **не** занят. **Mini-PCIe на плате не ставим.**
- J4 UART к A7670E: питание `MDM_PWR1` с `+5V_MDM`, не с хаба.

### 2.2 Протокол ГУ ↔ компаньон (CDC)

| Было (S3) | Станет (P4) |
|-----------|-------------|
| USB CDC VID `0x303A` | USB CDC на J8 (тот же класс; VID/PID уточнить на bring-up) |
| Discovery USB device | как S3 |
| OTA CDC | OTA CDC |
| Heartbeat CDC | Heartbeat CDC |

На ГУ: `CompanionTransport` = **`UsbCdc`** в MVP (`TcpRndis` не нужен). Семантика кадров (`hello`, `gps`, `mag`, `bleBtn`, `can*`, `relay*`, `gpio`, …) та же.

### 2.3 4G (A7670E UART + PPP) и SoftAP

**Выбор модема (MVP):** breakout **SIMCom A7670E** (LTE Cat.1) по **UART** — разъём **J4** на carrier (**DNP**). Фактическая распиновка платы (не путать со старым текстом Description):

| J4 pad | Нет | Назначение |
|--------|-----|------------|
| 1 | GND | земля |
| 2 | `MDM_RX` | ESP RX (GPIO51) ← TX модема |
| 3 | `MDM_TX` | ESP TX (GPIO52) → RX модема |
| 4 | через R26 → `MDM_PWRKEY` | PWRKEY |
| 5 | `MDM_PWR1` | +5 В модема (после P-FET) |

Жгут к breakout **не** 1:1 с маркировкой `1:5V 2:GND 3:TX 4:RX 5:PWRKEY` — кроссить по таблице.

Почему так, а не USB‑модем «в ГУ»:

- Нет RNDIS‑гаджета и второго ethernet на ГУ; нет Host+gadget гонки на одном P4 ради толстого uplink.
- UART + `esp_modem` PPP → lwIP: телеметрия ESP (MQTT/TLS, SMS, AT) и **медленная** раздача на SoftAP (~0.7–1.5 Мбит/с при 0.9–2 Мбод) — навигация/мессенджеры/стрим 128–192 кбит/с; не видео 720p+.
- Пины уже на схеме: `MDM_TX`/`MDM_RX` **GPIO52/51**, `MDM_PWRKEY` **GPIO25**, hard cut `MDM_PWR` **GPIO33**.

**Не MVP:** Waveshare SIM7600G-H / Quectel EG25 как USB Host uplink для раздачи интернета на ГУ.

**Уровни выключения (экономия):**

| Уровень | Как | Ток |
|---------|-----|-----|
| Soft sleep | `AT+CFUN=0` / flight | модем жив, RF почти off |
| Soft power-off | AT power‑down или **PWRKEY** hold | модем off, шина питания ещё есть (утечки) |
| **Hard off** | GPIO **MDM_PWR** → load switch / P‑MOSFET на `+5V_MDM` / `MDM_PWR1` | ≈ 0 с модема |

Компаньон: команда с ГУ `modemPower on|off|sleep` → сначала soft, при `off` — hard cut. Перед hard off — корректный soft power‑off по AT, если UART ещё жив.

**Питание:** отдельный K7805 / DC‑DC **`+5V_MDM`** из 12 В борта (не с VBUS ГУ); пики TX — с запасом по току на ветке модема.

SoftAP: C5 ESP-Hosted + NAPT с uplink **PPP**; DNS/firewall — в фазе 4.

### 2.4 BLE / реле / телефоны

Как сейчас ([ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), phone BLE), стек на **C5 Hosted**. На плате компаньона: **2 реле + 2 дискретных входа** (+ отдельный ignition).

## 3. Железо

### 3.1 Плата

- Модуль **ESP32-P4-WIFI6-M** (без MIPI-экрана) на carrier в KiCad. Исходники схемы и PCB — локальный проект на диске разработчика (шапка); в git их нет.
- Питание блока: **12 В борта** → K7805 (логика `+5V`) + отдельный K7805 на модем (`+5V_MDM`) + `+3.3V` с модуля / обвязки для UM980 и логики; P‑FET load switch на **`+5V_GNSS`** и **`MDM_PWR1`** (hard cut).
- Прошивка/отладка: Type-C UART на модуле. К ГУ — **USB FS CDC** (J8). К модему — **UART J4** (A7670E), не USB HS.

### 3.2 BOM (MVP)

| Поз. | Что |
|------|-----|
| 1 | ESP32-P4-WIFI6-M |
| 3 | TJA1051T-3 + терм. 120 Ω + джампер |
| 1 | **UM980** breakout (AE `1005009578760958` / sku `12000049520356660`) + SMA‑антенна; жгут к **J5**: `1=+5V_GNSS`, `2=ESP RX`→TX модуля, `3=ESP TX`→RX модуля, `4=GND` |
| 1 | Магнитометр на выносном I2C (как в S3: RM3100 / IST8310 / …); разъём 3V3/GND/SDA/SCL |
| 1 | **A7670E** UART breakout + LTE‑антенна (J4; DNP на пустой сборке) |
| 2 | N‑FET (gate `GNSS_PWR` / `MDM_PWR`) + P‑FET load switch на GNSS 5 В и питание модема |
| 1 | Level shift 3.3↔ модем I/O для PWRKEY при необходимости |
| 2 | Реле + драйвер |
| 2 | Входы (делители / RC) |
| 1 | Делитель АКБ → ADC (`120k`/`22k`) |
| 1 | Вход зажигания |
| — | DC-DC / K7805 12→5 В + предохранители; J8 Micro-Fit 2×2 к ГУ |

### 3.3 Пины (как в схеме carrier, 2026-12-19)

Занято модулем Waveshare: Wi‑Fi **ESP32-C6** (SDIO и служебные); UART0 отладки; TF/audio по возможности выкл. **Не использовать GPIO46–48** на разъёме (VDDPST / риск) — на плате оставлены NC.

**U6 pad19/20:** в символе могли называться `USBD1_N`/`USBD1_P` — это **GPIO24/25** (USB FS PHY0). На схеме: pad19=`GNSS_PWR`, pad20=`MDM_PWRKEY`. USB CDC к хабу — только **PHY1** GPIO26/27; PHY0 в прошивке не включать.

| Функция | GPIO (pad WIFI6-M) | Нет на схеме |
|---------|-------------------|--------------|
| TWAI0 TX / RX (CAN0) | GPIO2 / 3 | `CAN0_TX` / `CAN0_RX` |
| TWAI1 TX / RX (CAN1) | GPIO4 / 5 | `CAN1_TX` / `CAN1_RX` |
| TWAI2 TX / RX (CAN2) | GPIO20 / 21 | `CAN2_TX` / `CAN2_RX` |
| UM980 ESP TX / ESP RX | GPIO23 / 22 | `TX к UM980` / `RX к UM980` |
| I2C SCL / SDA (mag) | GPIO8 / 7 | `MAG_SCL` / `MAG_SDA` |
| ADC борт | GPIO49 | `+12V_ADC` |
| Ignition | GPIO28 | `IGN` |
| Input 0 / 1 | GPIO31 / 32 | `I1` / `I2` |
| Relay 0 / 1 | GPIO30 / 29 | `O1` / `O2` |
| One-wire | GPIO50 | `ONE_WIRE` |
| MODEM hard cut (gate FET) | GPIO33 | `MDM_PWR` |
| MODEM PWK / PWRKEY | **GPIO25** | `MDM_PWRKEY` |
| GNSS 5 В hard cut (gate FET) | **GPIO24** | `GNSS_PWR` |
| Modem AT/PPP UART ESP TX / RX | **GPIO52 / 51** | `MDM_TX` / `MDM_RX` → J4 |
| USB CDC → ГУ (FS) | GPIO26 / 27 | `USB1P1_*` → **CH334F DN1**; хаб UP → J8 (`USB_HUB_UP_*`) |
| USB-модем (опц.) | — | CH334F **DN2** → J15 `USB_MDM` (D+/D−/GND, без VBUS) |
| Dual USB-A | — | CH334F **DN3/DN4** → J14 + polyfuse/`PWREN#` |
| USB HS OTG (MX1.25 4PIN) | на модуле | **свободен в MVP** |
| `USB0_5V` / J8 VBUS | — | **NC** (self-powered) |

**Свап относительно раннего черновика:** UART модема убран с GPIO24/25 (USB PHY0 / Serial‑JTAG) на **GPIO52/51** (короче к разъёму модема); GPIO24/25 заняты gate’ами `GNSS_PWR` / `MDM_PWRKEY`. Старый кандидат PWRKEY на GPIO46 снят.

Wiring-док для жгутов — обновить в `ESP32_P4_COMPANION_WIRING_RU.md` после стенда; **источник правды по GPIO — KiCad-схема вне git** (в репозитории схемы нет).

**Ограничения:** TWAI = CAN 2.0; ровно 3 контроллера.

### 3.4 Проверка PCB (2026-12-19)

| Область | Результат |
|---------|-----------|
| DRC | 0 errors, 0 unconnected, schematic parity 0 |
| USB HS pairs | A1/A2/MDM/ESP skew OK; UP ~2.8 mm (приемлемо); ESP N — короткий via-swap на B |
| CAN | 3× TJA1051 + 120 Ω/джампер; S→GND |
| UART | треки ок; смотреть распиновку жгутов J4/J5 (§2.3 / §3.2) |
| Питание | F1→+12V; U5→D4→+5V; U4→+5V_MDM; Q3/Q4 hard cut; F2+Q7 USB-A |

Производство: локальный комплект вне git, `D:\Dashing\Компаньон\компаньон\production\` (`GERBER-companion.zip`, `ASSEMBLY-companion.zip`, `PRODUCTION-companion.zip`). DNP: **U6**, **J4**, **J5**.

## 4. Софт: модули

Проект (черновое имя): `firmware/esp32-p4-companion/`, target `esp32p4`.

| Модуль | Содержание |
|--------|------------|
| `board_bsp` | Пины WIFI6-M по §3.3 |
| `usb_gadget_cdc` | TinyUSB CDC на **FS PHY1** (GPIO26/27 → J8) |
| `modem_uart_ppp` | `esp_modem` PPP + AT на UART GPIO52/51 |
| `modem_power` | sleep / AT power‑off / PWRKEY / hard cut `MDM_PWR`; отдельно `GNSS_PWR` |
| `modem_telemetry` | MQTT / SMS / служебные AT с ESP (не через ГУ) |
| `net_nat` | SoftAP ↔ PPP only |
| `wifi_hosted` | SoftAP |
| `companion_cdc` | JSON = текущий CDC-протокол S3 |
| `gnss_uart` / `mag_i2c` / `twai_triple` / `gpio_io` | порт с S3 |
| `ble_hosted` | Blu / phone / relay |
| `ota_cdc` | OTA по CDC |

Android: `CompanionTransport` = **`UsbCdc`** (без `TcpRndis` в MVP).

## 5. Этапы

### Фаза 0 — BOM
- Заказать по §3.2 (A7670E при комплектации с модемом); на ГУ проверить CDC компаньона рядом с TBox RNDIS.

### Фаза 1 — Bring-up
- CDC gadget → enumeration + hello; SoftAP без PPP; один TWAI.

### Фаза 2 — CDC протокол
- `hello`/`hb`/`gpio` (2 in / 2 relay); Monitor feature flag.

### Фаза 3 — GNSS / mag / 3× CAN / ADC / ignition

### Фаза 4 — A7670E PPP + SoftAP NAPT + `modemPower`
- Телеметрия ESP (MQTT/SMS); телефон в SoftAP → интернет на малой скорости; hard off измерен током.

### Фаза 5 — BLE Blu → phone → relay

### Фаза 6 — OTA CDC, wiring-док, инструкция; политика EOL S3

## 6. Риски

| Риск | Митигация |
|------|-----------|
| BLE Hosted | ранний прототип фазы 5 |
| CDC рядом с TBox RNDIS | разные функции; не плодить второй ethernet от компаньона |
| Скорость SoftAP через UART PPP | ожидать ~1 Мбит/с; не обещать видео; при необходимости STA ГУ в SoftAP — вне MVP |
| Пиковые ток TX модема | отдельный `+5V_MDM` + hard cut; не питаться с VBUS ГУ |
| VBUS ГУ | NC на J8; не в `+5V` / `USB0_5V` — только опц. sense |
| 3×CAN нагрузка | фильтры; не ACCEPT_ALL на все шины в UI |

## 7. Зафиксированные решения

1. **RNDIS к ГУ — отказались.** Модем **не** для толстого интернета на ГУ и **не** через USB Host/RNDIS‑гаджет.
2. **Модем (MVP):** **A7670E** UART + PPP (`MDM_TX`/`MDM_RX` GPIO52/51); soft AT / **PWRKEY (GPIO25)** + **hard cut** `MDM_PWR` (GPIO33). J4 DNP до комплектации. USB‑модемы (SIM7600G-H / EG25) — не MVP.
3. **Гаджет к ГУ:** **CDC** по **USB FS** (GPIO26/27 → J8); VBUS J8 = **NC** (self-powered).
4. **CAN:** **3 шины** в MVP (3× TJA1051).
5. **IO:** **2 входа + 2 реле** (+ ignition + ADC борт + one-wire).
6. **Раздача интернета:** SoftAP (C5) + NAPT с PPP; телеметрия ESP — MQTT/SMS с модема.
7. **GNSS_PWR** gate на GPIO24; не использовать GPIO46–48 на разъёме.

## 8. Критерий «готово»

- ГУ: CDC‑протокол (GNSS, mag, 2 in / 2 relay, 3×CAN, BLE) без регрессии автоматизаций.
- ESP: телеметрия через A7670E (MQTT и/или SMS) при поднятом PPP.
- Телефон: SoftAP → интернет на малой скорости с того же модема.
- `modemPower off` даёт измеримое падение тока (hard cut).
- TBox UDP `192.168.225.1` жив рядом (свой RNDIS; компаньон его не заменяет).
- Wiring + инструкция в репо. Исходники KiCad и производственный комплект — вне git, в репозиторий не входят.

## 9. Связанные документы

- [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md)  
- [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md)  
- [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md)  
- [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md)  
- [WIFI_SOFTAP_ESP32_ROUTER_RU.md](WIFI_SOFTAP_ESP32_ROUTER_RU.md)  
- Исходники платы KiCad — вне git, каталог `D:\Dashing\Компаньон\компаньон\` (в репозитории `hardware/` нет)  
- UM980 AE: [item 1005009578760958](https://aliexpress.ru/item/1005009578760958.html) (sku `12000049520356660`)  
- Waveshare: [ESP32-P4-WIFI6](https://docs.waveshare.com/ESP32-P4-WIFI6) (M / DB)  
- SIMCom A7670E Hardware Design / AT (`esp_modem` PPP)
