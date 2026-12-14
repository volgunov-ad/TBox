# План: компаньон на ESP32-P4-WIFI6-DB-M

> Статус: **план** (2026-12-14). Реализация не начата.  
> Плата: [Waveshare ESP32-P4-WIFI6-DB](https://docs.waveshare.com/ESP32-P4-WIFI6-DB) (вариант **DB-M** — с распаянными штырями).  
> База сегодняшнего компаньона: [`firmware/esp32-companion/`](../firmware/esp32-companion/), [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md), [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md).  
> BLE-реле / телефоны: [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md).  
> Климат-дисплей на P4 (другая плата 7B) — **не** этот документ; см. обсуждение HMI отдельно.

## 1. Цель

Один блок **компаньон** на **ESP32-P4 + ESP32-C5**:

| Функция | Как |
|---------|-----|
| Интернет с 4G | Модем → NAT на P4 |
| Интернет на ГУ | **USB RNDIS/ECM** (gadget) |
| Интернет телефонам | **SoftAP** на C5 (ESP-Hosted) |
| Протокол с ГУ | **TCP** по USB-сети (не CDC bulk) |
| 3× CAN | 3× TWAI + 3× TJA105x |
| GNSS | UART → UM980 (и автодетект как сейчас) |
| Компас | I2C |
| Борт / зажигание | ADC (делитель) + цифровой вход |
| GPIO / реле | как сейчас (лимиты по пинам) |
| BLE | кнопки Shelly Blu, телефоны, BLE-реле |

**Не цели MVP:** экран/MIPI на этой плате; CAN FD; замена TBox RNDIS; полный порт climate-display.

## 2. Архитектура

```mermaid
flowchart TB
  subgraph HU["ГУ Jetour — USB Host"]
    APP["TBox Monitor"]
    TBOX["TBox RNDIS<br/>192.168.225.0/24"]
    COMP_IF["Компаньон RNDIS/ECM<br/>192.168.226.0/24"]
  end

  subgraph P4["ESP32-P4-WIFI6-DB-M"]
    NAT["lwIP NAT / forward"]
    TCP["TCP server<br/>companion proto"]
    TWAI["3× TWAI"]
    UART["UART UM980"]
    I2C["I2C mag"]
    ADC["ADC volt"]
    DIN["GPIO ignition / inputs"]
    REL["GPIO relays"]
    HOST["USB Host → 4G"]
    GADGET["USB HS gadget<br/>RNDIS/ECM"]
  end

  subgraph C5["ESP32-C5 via ESP-Hosted"]
    AP["SoftAP + NAPT"]
    BLE["BLE: Blu / phone / relay"]
  end

  MODEM["4G modem"]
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
  NAT --- AP
  AP --- PHONES
  TCP --- APP
  TWAI --- BUS1
  TWAI --- BUS2
  TWAI --- BUS3
  C5 --- P4
```

### 2.1 USB к ГУ

- Только **сетевой гаджет** (RNDIS предпочтительно для Android 9/10 ГУ; ECM — запасной профиль).
- **CDC для протокола не использовать.**
- Подсеть компаньона: **`192.168.226.0/24`**, гаджет = **`.1`**, ГУ получает DHCP **`.2+`** (не пересекаться с TBox `192.168.225.0/24`).
- На одном USB Host ГУ: TBox + компаньон как **два** ethernet — проверить маршруты Adayo (default via companion; UDP TBox остаётся на 225.1).

### 2.2 Протокол ГУ ↔ компаньон (TCP)

Перенос контракта из JSON-over-CDC ([ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md)):

| Было (S3) | Станет (P4) |
|-----------|-------------|
| USB CDC VID `0x303A`, строки JSON | TCP `192.168.226.1:8766` (порт **черновик**; не занимать 8765 External API / 8770 camd) |
| Discovery по USB device | Discovery: up RNDIS iface → connect fixed IP (опц. mDNS `_tbox-companion._tcp`) |
| OTA по CDC chunks | OTA по TCP (тот же framing / отдельный stream) |
| Heartbeat по CDC | Heartbeat по TCP |

На ГУ: новый транспорт `CompanionTcpSession` рядом с текущим USB CDC; UI «Подключаться к компаньону» выбирает **P4/TCP**, старый S3/CDC остаётся на переходный период.

Фреймы (`hello`, `gps`, `mag`, `bleBtn`, `can*`, `relay*`, `gpio`, …) — **семантика та же**, чтобы минимизировать дифф автоматизаций и вкладки «Компаньон».

### 2.3 4G и SoftAP

1. Модем: USB Host на втором OTG P4 **или** UART PPP/AT (предпочтение по наличию модуля).
2. Uplink → lwIP; NAPT на SoftAP (телефоны) и default route в USB-сеть ГУ.
3. SoftAP на C5 через ESP-Hosted (есть примеры APSTA/NAPT для P4 host).
4. Политика DNS/firewall — отдельный подпункт (блокировать утечки, опц. split: только ГУ / только телефоны).

### 2.4 BLE / реле / телефоны

Логика как в текущем компаньоне и [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md), но стек BLE — **на C5 через Hosted**, не NimBLE на том же ядре, что S3. Этап «BLE port» — отдельный риск (скан BTHome, phone GATT `0x7B0E`, relay client).

## 3. Железо

### 3.1 Плата

- **ESP32-P4-WIFI6-DB-M** (без MIPI-экрана в роли компаньона).
- Питание: **отдельный DC-DC 5 В** (модем + 3× TJA + UM980); USB ГУ — только данные/гаджет, не единственный источник.
- Прошивка платы: Type-C UART (CH343); работа с ГУ — **OTG HS** (разъём/4PIN USB на плате — зафиксировать в wiring, какой порт = gadget).

### 3.2 Навесное

| Узел | Примечание |
|------|------------|
| 3× TJA1050/1051 | CANH/CANL + 120 Ω по месту; TX/RX 3.3 V к TWAI |
| UM980 | 3.3 V, UART, антенна |
| Магнитометр | I2C, кабель 20–50 см |
| Делитель АКБ/шины | в ADC ≤ 3.3 V |
| Зажигание | оптрон / делитель → GPIO |
| 4G | USB-модем или UART-модуль; внешняя антенна |
| Реле / входы | как сейчас по числу свободных GPIO |

### 3.3 Черновик пинов (уточнить по схеме DB + не занятым C5/TF/audio)

Занято платой (не трогать): **C5 SDIO GPIO14–19, RESET 54**; UART0 37/38 (debug); опц. TF 39–45; опц. audio 9–13, 53.

| Функция | Кандидаты (черновик) |
|---------|----------------------|
| TWAI0 TX/RX | GPIO2 / 3 |
| TWAI1 TX/RX | GPIO4 / 5 |
| TWAI2 TX/RX | GPIO20 / 21 |
| UM980 UART | GPIO22 / 23 |
| I2C SDA/SCL (mag) | GPIO7 / 8 (общая шина платы) |
| ADC напряжение | GPIO49 или 50 (ADC2; 16–19 заняты Wi‑Fi) |
| Ignition in | GPIO28 |
| Relay 0/1 | GPIO29 / 30 |
| Extra inputs | GPIO31–33 |
| USB gadget | штатный HS OTG → ГУ |
| USB host modem | второй OTG / 4PIN header |

Финальную таблицу вынести в `ESP32_P4_COMPANION_WIRING_RU.md` после первого стенда.

**Ограничения чипа:** TWAI = CAN 2.0 (не FD). Три контроллера — потолок без MCP2515/внешних SPI-CAN.

## 4. Софт: модули

Новый (или ветка) проект: `firmware/esp32-p4-companion/` (имя черновое), target `esp32p4`, IDF ≥ версии BSP Waveshare DB.

| Модуль | Содержание |
|--------|------------|
| `board_bsp` | Пины DB-M, питание TF/audio off |
| `usb_gadget_net` | TinyUSB RNDIS (или ECM), DHCP server |
| `usb_host_modem` | CDC-ECM/MBIM/AT — по выбранному модему |
| `net_nat` | Forward + NAPT SoftAP ↔ modem ↔ USB net |
| `wifi_hosted` | SoftAP credentials, канал |
| `companion_tcp` | JSON framing = текущий CDC протокол |
| `gnss_uart` | Порт с S3 |
| `mag_i2c` | Порт с S3 |
| `twai_triple` | 3 инстанса, фильтры, light stream |
| `gpio_io` | inputs / relays / ignition / adc |
| `ble_hosted` | port Blu / phone / relay |
| `ota_tcp` | образ app |

На Android (`:app`):

1. `CompanionTransport` interface: `UsbCdc` | `TcpRndis`.
2. Детект RNDIS iface компаньона (subnet / USB vid-pid гаджета).
3. OTA / can console / BLE UI без смены семантики кадров.
4. Документация вкладки «Компаньон»: два поколения железа.

## 5. Этапы

### Фаза 0 — Решение и BOM
- Зафиксировать модем (модель, USB vs UART).
- Заказать DB-M + 3× TJA + UM980 + mag + модем + DC-DC.
- Проверить на ГУ: два ethernet (TBox + тестовый RNDIS), default route.

### Фаза 1 — Bring-up платы
- IDF + BSP DB без экрана.
- USB gadget RNDIS → ПК/ГУ, ping `192.168.226.1`.
- SoftAP C5, телефон получает IP.
- Один TWAI loopback / одна шина.

### Фаза 2 — TCP протокол
- Минимальный `hello`/`hb`/`gpio` по TCP.
- Порт сессии в TBox Monitor (feature flag).
- Параллельная поддержка S3 CDC.

### Фаза 3 — GNSS / mag / IO / 3× CAN
- Порт с S3; canlog / light; делитель и ignition в `hello`/telemetry.

### Фаза 4 — 4G + NAT
- Uplink модема; интернет на ГУ по USB; SoftAP для телефонов.
- Стабильность при reboot ГУ / unplug.

### Фаза 5 — BLE экосистема
- Shelly Blu → phone link → BLE-реле (в этом порядке).
- Регрессия автоматизаций на ГУ.

### Фаза 6 — Полировка
- OTA TCP, wiring-док, BOM, инструкция прошивки, pack `прошивка/` при необходимости.
- Решение по EOL S3-компаньона (оставить read-only / оба поколения).

## 6. Риски

| Риск | Митигация |
|------|-----------|
| Два RNDIS на ГУ ломают маршруты / TBox UDP | Разная subnet; тест A9/A10; опц. policy «интернет только с компаньона» |
| BLE через Hosted не тянет BTHome scan + phone GATT | Прототип фазы 5 рано; запас — второй ESP только BLE (уже есть relay) |
| USB Host модем + gadget одновременно | Два OTG на P4; иначе модем UART |
| Плотность 3×CAN + TCP + NAT | Фильтры TWAI; backpressure; не ACCEPT_ALL на все шины в UI |
| Питание | Не питать модем с 5 В ГУ |
| Срок порта | Держать S3 компаньон рабочим до конца фазы 5 |

## 7. Открытые решения (нужен выбор до фазы 1–2)

1. **Модем:** конкретная модель и интерфейс (USB ECM / MBIM / UART).
2. **Гаджет:** RNDIS first vs ECM (под Android 9 mbCAN / A10).
3. **TCP порт** и нужен ли TLS на локальном USB (скорее нет для MVP).
4. Число **реле/входов** на первом ревиз. платы разводки.
5. Нужны ли **все 3 CAN** в MVP или 1–2 + задел под третий.

## 8. Критерий «готово»

- ГУ получает IPv4 по USB от компаньона и ходит в интернет через 4G.
- Телефон в SoftAP выходит в интернет через тот же 4G.
- Вкладка «Компаньон» по TCP: GNSS, mag, GPIO, CAN console, BLE кнопки/телефон/реле — без регрессии автоматизаций.
- TBox UDP на `192.168.225.1` жив одновременно с компаньоном.
- Документы wiring + BOM + инструкция прошивки в `docs/` / `firmware/…`.

## 9. Связанные документы

- [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md) — текущий S3 протокол  
- [ESP32_COMPANION_WIRING_RU.md](ESP32_COMPANION_WIRING_RU.md) — S3 схемы  
- [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md) — BLE-реле  
- [PHONE_COMPANION_BLE_PLAN_RU.md](PHONE_COMPANION_BLE_PLAN_RU.md) — телефонный канал  
- [WIFI_SOFTAP_ESP32_ROUTER_RU.md](WIFI_SOFTAP_ESP32_ROUTER_RU.md) — SoftAP/роутер исследования на ГУ  
- Waveshare: [ESP32-P4-WIFI6-DB](https://docs.waveshare.com/ESP32-P4-WIFI6-DB)
