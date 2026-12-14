# План: компаньон на ESP32-P4-WIFI6-DB-M

> Статус: **план** (2026-12-14). Решения §7 зафиксированы. Реализация не начата.  
> Плата: [Waveshare ESP32-P4-WIFI6-DB](https://docs.waveshare.com/ESP32-P4-WIFI6-DB) (вариант **DB-M** — с распаянными штырями).  
> База сегодняшнего компаньона: [`firmware/esp32-companion/`](../firmware/esp32-companion/), [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md), [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md).  
> BLE-реле / телефоны: [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md).  
> Климат-дисплей на P4 (другая плата 7B) — **не** этот документ.

## 1. Цель

Один блок **компаньон** на **ESP32-P4 + ESP32-C5**:

| Функция | Как |
|---------|-----|
| Интернет с 4G | **Waveshare SIM7600G-H** (USB → P4 Host) + управление питанием; запас — Quectel EG25-G |
| Интернет на ГУ | **USB RNDIS** gadget (`192.168.226.0/24`) |
| Интернет телефонам | SoftAP на C5 (ESP-Hosted) |
| Протокол с ГУ | **TCP** по USB-сети (не CDC) |
| 3× CAN | 3× TWAI + 3× TJA105x (все в MVP) |
| GNSS | UART → UM980 |
| Компас | I2C |
| Борт / зажигание | ADC (делитель) + цифровой вход |
| GPIO | **2 входа + 2 реле** (+ ignition отдельно) |
| BLE | кнопки Shelly Blu, телефоны, BLE-реле |

**Не цели MVP:** экран/MIPI на этой плате; CAN FD; замена TBox RNDIS; climate-display.

## 2. Архитектура

```mermaid
flowchart TB
  subgraph HU["ГУ Jetour — USB Host"]
    APP["TBox Monitor"]
    TBOX["TBox RNDIS<br/>192.168.225.0/24"]
    COMP_IF["Компаньон RNDIS<br/>192.168.226.0/24"]
  end

  subgraph P4["ESP32-P4-WIFI6-DB-M"]
    NAT["lwIP NAT / forward"]
    TCP["TCP server<br/>companion proto"]
    TWAI["3× TWAI"]
    UART["UART UM980"]
    I2C["I2C mag"]
    ADC["ADC volt"]
    DIN["GPIO: ignition + in0/in1"]
    REL["GPIO: relay0/relay1"]
    MPWR["MODEM_PWR_EN + PWK/PWRKEY"]
    HOST["USB Host → 4G modem"]
    GADGET["USB HS gadget RNDIS"]
  end

  subgraph C5["ESP32-C5 via ESP-Hosted"]
    AP["SoftAP + NAPT"]
    BLE["BLE: Blu / phone / relay"]
  end

  MODEM["SIM7600G-H / EG25-G"]
  PHONES["Телефоны"]
  BUS1["CAN 1"]
  BUS2["CAN 2"]
  BUS3["CAN 3"]

  APP --- COMP_IF
  APP --- TBOX
  COMP_IF --- GADGET
  GADGET --- NAT
  NAT --- HOST
  HOST --- MODEM
  MPWR --- MODEM
  NAT --- AP
  AP --- PHONES
  TCP --- APP
  TWAI --- BUS1
  TWAI --- BUS2
  TWAI --- BUS3
  C5 --- P4
```

### 2.1 USB к ГУ

- Только **RNDIS** gadget (зафиксировано).
- **CDC для протокола не использовать.**
- Подсеть: **`192.168.226.0/24`**, гаджет **`.1`**, ГУ DHCP **`.2+`** (рядом с TBox `192.168.225.0/24`).
- На одном USB Host: TBox + компаньон — два ethernet; default route через компаньон, UDP TBox на 225.1.

### 2.2 Протокол ГУ ↔ компаньон (TCP)

| Было (S3) | Станет (P4) |
|-----------|-------------|
| USB CDC VID `0x303A` | TCP `192.168.226.1:8766` (черновик; не 8765 / 8770) |
| Discovery USB device | RNDIS up → connect fixed IP (опц. mDNS) |
| OTA CDC | OTA TCP |
| Heartbeat CDC | Heartbeat TCP |

На ГУ: `CompanionTransport` = `UsbCdc` \| `TcpRndis`; S3 CDC живёт параллельно на переходный период. Семантика кадров (`hello`, `gps`, `mag`, `bleBtn`, `can*`, `relay*`, `gpio`, …) та же.

### 2.3 4G (SIM7600G-H / EG25-G) и SoftAP

**Выбор модема (MVP):** [Waveshare SIM7600G-H 4G Module](https://www.waveshare.com/product/iot-communication/long-range-wireless/4g-gsm-gprs/sim7600g-h-4g-module.htm) (плата SIMCom **SIM7600G-H**, global). Wiki: [SIM7600X_4G_Module](https://www.waveshare.com/wiki/SIM7600X_4G_Module).

Почему для РФ и компаньона:

- LTE Cat 4, FDD **B1/B3/B7/B8/B20** (+ TDD B38/B39/B40/B41) — МТС / Билайн / Мегафон / Tele2.
- Готовая обвязка: USB (DP/DN), UART, Nano‑SIM, **PWK** / RST / FLT, VIN **5–26 V** (рекомендованная SIMCom схема до 3 A peak), BAT 3.7 V, MAIN/AUX/GNSS IPEX (или SMA в pre‑soldered).
- USB net: **PPP / NDIS / RNDIS** к P4 Host (uplink для lwIP); AT на том же USB.
- Документация Waveshare + примеры под ESP32 — быстрее стенд, чем «голый» LGA + carrier.

Вариант комплектации: **pre‑soldered + SMA** или standard IPEX + внешняя MAIN‑антенна (AUX по желанию). GNSS на модеме **не обязателен** (у компаньона UM980).

**Запас (та же роль):** [Quectel EG25-G](https://www.quectel.com/) на core / mini‑PCIe / M.2 carrier (в т.ч. сторонние 40×40 с Micro‑USB, `PWR`/`VBAT`). USB net: **`AT+QCFG="usbnet",1`** → **ECM**. Запас той же семьи Quectel: **EC25-E** (Eurasia). Не брать: USB‑свистки HiLink (E3372 и т.п.), breakout **только RJ45** без USB‑модема к P4.

| | SIM7600G-H (MVP) | EG25-G (запас) |
|--|------------------|----------------|
| Чип | SIMCom | Quectel |
| USB net к P4 | RNDIS / NDIS / PPP | ECM |
| Soft on/off | **PWK**, RST | **PWRKEY**, RESET_N |
| Hard cut | GPIO **MODEM_PWR_EN** на **VIN** (или BAT) платы | на **VBAT** 3.8 V модуля |
| Обвязка | Waveshare board | carrier / core board |

**Уровни выключения (экономия):**

| Уровень | Как | Ток |
|---------|-----|-----|
| Soft sleep | `AT+CFUN=0` / flight (`FLT` / airplane) | модем жив, RF почти off |
| Soft power-off | AT power‑down или **PWK**/PWRKEY hold | модем off, шина питания ещё есть (утечки) |
| **Hard off** | GPIO **MODEM_PWR_EN** → load switch / P‑MOSFET на питание модема (VIN / BAT / VBAT) | ≈ 0 с модема |

Компаньон: команда с ГУ `modemPower on|off|sleep` → сначала soft, при `off` — hard cut. Перед hard off — корректный soft power‑off по AT, если USB ещё жив.

**Питание:** не с 5 В ГУ напрямую на пики TX. Для Waveshare — отдельный DC‑DC на **VIN** (из 12 В борта / 5 В блока) с запасом по току; для EG25 — DC‑DC **3.8–4.0 В ≥ 2 A peak** на VBAT. USB модема → Host OTG P4.

SoftAP: C5 ESP-Hosted + NAPT с uplink модема; DNS/firewall — в фазе 4.

### 2.4 BLE / реле / телефоны

Как сейчас ([ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), phone BLE), стек на **C5 Hosted**. На плате компаньона: **2 реле + 2 дискретных входа** (+ отдельный ignition).

## 3. Железо

### 3.1 Плата

- **ESP32-P4-WIFI6-DB-M** без MIPI-экрана.
- Питание блока: DC-DC **12 В→5 В** (логика/USB/гаджет) + питание модема (**VIN** Waveshare или **3.8 В VBAT** для EG25) + 3.3 В для UM980/логики.
- Прошивка: Type-C UART; к ГУ — **USB HS gadget** (какой разъём — в wiring).

### 3.2 BOM (MVP)

| Поз. | Что |
|------|-----|
| 1 | ESP32-P4-WIFI6-DB-M |
| 3 | TJA1050/1051 + терм. 120 Ω |
| 1 | **UM980** breakout (AE `1005009578760958` / sku `12000049520356660`) + SMA‑антенна; UART по жгуту 6P: 5V / RX3 / TX3 / RTK / EVT / GND |
| 1 | Магнитометр на выносном I2C (как в S3: RM3100 / IST8310 / …); на carrier — разъём 3V3/GND/SDA/SCL (не SDA/SCL самого UM980) |
| 1 | **Waveshare SIM7600G-H 4G Module** + LTE MAIN‑антенна (SMA или IPEX); запас — EG25‑G carrier |
| 1 | Load switch / MOSFET на **VIN**/BAT (SIM7600) или VBAT (EG25) |
| 1 | Level shift 3.3↔ модем I/O для PWK/PWRKEY/RESET при необходимости |
| 2 | Реле/SSR + драйвер |
| 2 | Входы (оптрон/делители) |
| 1 | Делитель АКБ → ADC |
| 1 | Вход зажигания (оптрон) |
| — | DC-DC **NSD15-12S5** (12→5 В) + предохранители; несущая плата — [`hardware/esp32-p4-companion-carrier/`](../hardware/esp32-p4-companion-carrier/) |

### 3.3 Черновик пинов

Занято платой: **C5 SDIO 14–19, RESET 54**; UART0 37/38; TF/audio по возможности выкл.

| Функция | Кандидат |
|---------|----------|
| TWAI0 TX/RX | GPIO2 / 3 |
| TWAI1 TX/RX | GPIO4 / 5 |
| TWAI2 TX/RX | GPIO20 / 21 |
| UM980 UART TX/RX | GPIO22 / 23 |
| I2C SDA/SCL (mag) | GPIO7 / 8 |
| ADC борт | GPIO49 (ADC2) |
| Ignition | GPIO28 |
| Input 0 / 1 | GPIO31 / 32 |
| Relay 0 / 1 | GPIO29 / 30 |
| MODEM_PWR_EN | GPIO33 (hard cut VIN/VBAT) |
| MODEM_PWK / PWRKEY | GPIO46 (через согласователь уровня) |
| USB gadget → ГУ | HS OTG |
| USB host → модем | второй OTG / 4PIN (DP/DN) |

Финальная таблица — в `ESP32_P4_COMPANION_WIRING_RU.md` после стенда.

**Ограничения:** TWAI = CAN 2.0; ровно 3 контроллера.

## 4. Софт: модули

Проект (черновое имя): `firmware/esp32-p4-companion/`, target `esp32p4`.

| Модуль | Содержание |
|--------|------------|
| `board_bsp` | Пины DB-M |
| `usb_gadget_rndis` | TinyUSB RNDIS + DHCP |
| `usb_host_modem` | USB net uplink (RNDIS/NDIS SIM7600 или ECM EG25) + AT port |
| `modem_power` | sleep / AT power‑off / PWK·PWRKEY / hard cut |
| `net_nat` | SoftAP ↔ modem ↔ USB RNDIS |
| `wifi_hosted` | SoftAP |
| `companion_tcp` | JSON = текущий CDC-протокол |
| `gnss_uart` / `mag_i2c` / `twai_triple` / `gpio_io` | порт с S3 |
| `ble_hosted` | Blu / phone / relay |
| `ota_tcp` | OTA |

Android: `CompanionTransport` UsbCdc \| TcpRndis; детект iface `192.168.226.*`.

## 5. Этапы

### Фаза 0 — BOM
- Заказать по §3.2; на ГУ проверить два RNDIS (TBox + тестовый гаджет).

### Фаза 1 — Bring-up
- RNDIS gadget → ping `.1`; SoftAP; один TWAI.

### Фаза 2 — TCP протокол
- `hello`/`hb`/`gpio` (2 in / 2 relay); Monitor feature flag.

### Фаза 3 — GNSS / mag / 3× CAN / ADC / ignition

### Фаза 4 — SIM7600G-H (или EG25) + NAT + `modemPower`
- Интернет на ГУ (RNDIS) и телефонах (SoftAP); hard off измерен током.

### Фаза 5 — BLE Blu → phone → relay

### Фаза 6 — OTA, wiring-док, инструкция; политика EOL S3

## 6. Риски

| Риск | Митигация |
|------|-----------|
| Два RNDIS на ГУ | subnet 226; тест A9/A10 |
| BLE Hosted | ранний прототип фазы 5 |
| Host+gadget USB | два OTG P4; иначе AT/data только UART у модема (хуже) |
| Пиковые ~2–3 A TX модема | отдельный DC‑DC на VIN (SIM7600) / 3.8 В VBAT (EG25) |
| RNDIS host vs ECM | абстракция `usb_host_modem`; на стенде проверить SIMCom RNDIS на P4 |
| 3×CAN нагрузка | фильтры; не ACCEPT_ALL на все шины в UI |

## 7. Зафиксированные решения

1. **Модем (MVP):** Waveshare **SIM7600G-H** 4G Module, USB к P4 (RNDIS/NDIS/PPP + AT); питание: soft AT / **PWK** + **hard cut** VIN (GPIO). Запас — Quectel **EG25-G** (ECM) или **EC25-E**.
2. **Гаджет к ГУ:** **RNDIS**.
3. **CAN:** **3 шины** в MVP (3× TJA).
4. **IO:** **2 входа + 2 реле** (+ ignition + ADC борт отдельно).
5. **TCP:** без TLS на USB-LAN в MVP; порт `8766` до уточнения.

## 8. Критерий «готово»

- ГУ: IPv4 по RNDIS и интернет через SIM7600G-H (или EG25).
- Телефон: SoftAP → тот же 4G.
- `modemPower off` даёт измеримое падение тока (hard cut).
- TCP-компаньон: GNSS, mag, 2 in / 2 relay, 3×CAN, BLE — без регрессии автоматизаций.
- TBox UDP `192.168.225.1` жив рядом.
- Wiring + BOM + инструкция в репо.

## 9. Связанные документы

- [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md)  
- [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md)  
- [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md)  
- [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md)  
- [WIFI_SOFTAP_ESP32_ROUTER_RU.md](WIFI_SOFTAP_ESP32_ROUTER_RU.md)  
- Несущая плата (KiCad r0.1): [`hardware/esp32-p4-companion-carrier/`](../hardware/esp32-p4-companion-carrier/) — README / BOM / sch+pcb  
- UM980 AE: [item 1005009578760958](https://aliexpress.ru/item/1005009578760958.html) (sku `12000049520356660`)  
- Waveshare: [ESP32-P4-WIFI6-DB](https://docs.waveshare.com/ESP32-P4-WIFI6-DB), [SIM7600G-H 4G Module](https://www.waveshare.com/product/iot-communication/long-range-wireless/4g-gsm-gprs/sim7600g-h-4g-module.htm), [wiki SIM7600X](https://www.waveshare.com/wiki/SIM7600X_4G_Module)  
- Quectel EG25-G Hardware Design / AT (usbnet ECM, PWRKEY, VBAT) — запасной модем  
- SIMCom SIM7600 Series AT / Hardware Design (PWK, USB RNDIS/NDIS)
