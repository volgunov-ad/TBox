# ELM327 / OBD-II (Bluetooth SPP)

Подключение классического Bluetooth-адаптера **ELM327** (RFCOMM/SPP) для чтения live-параметров OBD-II Mode 01, freeze frame (Mode 02) и кодов ошибок (Mode 03 / 07).

Платформенный справочник Jetour (адреса ECU, UDS-PID, CVT25): [JETOUR_ELM327_RU.md](JETOUR_ELM327_RU.md). Полный каталог блоков, параметров и сервисных действий: [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md). **IHU** (= MCU ГУ, Infotainment) — diag-пара `74A→75A`; конфиг блока — [MCU_SOFTWARE_CONFIG_RU.md](MCU_SOFTWARE_CONFIG_RU.md).

## Возможности

- Вкладка меню **ELM327** с четырьмя разделами (`HorizontalSectionTabRow`): **Подключение** (вкл/выкл ELM, Bluetooth, статус шины ATDP/ATDPN, BT/MAC/PIN), **Диагностика** (снимок, мониторы, DTC, VIN, freeze frame), **PID** (discovery), **Терминал** (сырые AT/hex, быстрые UDS-команды, чтение конфигурации IHU / MCU ГУ). На Диагностике, PID и в Терминале, если ELM выключен или адаптер не подключён, сверху показывается пояснение; состояние само по себе остаётся на вкладке «Подключение».
- Старт ELM после завершения инициализации фоновой службы (`Running`) и появления mbCAN/VHAL (не Unknown), с короткой паузой. `BackgroundService` по-прежнему включает Bluetooth, если он выключен. `Elm327Manager` вызывает `ensureEnabled` не больше одного раза за `start()`; если радио выключили после этого, статус `bt_off` и цикл ждёт включения без нового `enable()`.
- **Discovery PID** по кнопке + сброс; сохранение в DataStore; в searchable-пикере виджета/автоматизаций пометка «нет в ECU» без фильтрации списка. Если на `0100`/`0120` (и Mode 02 `0200`) отвечают несколько ECU, 4 байта каждого кадра складываются по ИЛИ.
- **DTC**: Mode 03 (stored), Mode 07 (pending), Mode 0A (permanent), Mode 04 clear с подтверждением. Многокадровый CAN (`014`/`00A`, строки `N:` и ATH1 `7E8 10`/`21`) собирается до разбора: индекс, маркер длины и слова `NO DATA` / `SEARCHING...` / `BUS INIT: ...OK` в hex не попадают. Маркер (`00A` = 10 байт) и 12-битная длина First Frame обрезают кадр, поэтому заполнение ISO 15765 (`00`/`55`/`AA`) не становится кодами. Кадр K-line/J1850 — заголовок и ровно 6 байт без байта числа кодов (`43 01 33 00 00 00 00` = P0133, не P3300). Ответы разных ECU отдельными строками не склеиваются. DTC, у которого старший байт совпал с заголовком ответа (`C0300` = `43 00` внутри `43`), не обрывает кадр.
- **VIN**: Mode 09 `0902`, та же сборка мультифрейма (CAN: `1G1JC5444R7252367` из `014` / `0:` / `1:` / `2:`).
- **Полный снимок**: кнопка читает мониторы + DTC (03/07/0A) + freeze frame + VIN и сохраняет txt в Загрузки.
- **Расшифровка DTC**: общий SAE-каталог в `assets/obd/dtc_*.tsv` (~3100 кодов). Flavor `ru` → `dtc_ru.tsv`, `en` → `dtc_en.tsv`. Английский P0 взят из MIT-каталога mytrile и выровнен по номерам SAE (в исходном CSV описание часто стоит на соседнем коде); P1/B/C/U не менялись. Русский текст — glossary `tools/translate_obd_dtc_ru.py`. Коды производителя могут отсутствовать.
- **Статус мониторов**: Mode 01 PID `01` / `41` — MIL, число DTC, readiness (spark/compression).
- **Freeze frame (Mode 02)**: по кнопке — DTC-причина (`020200`, кадр 0), support bitfield (`020000`…), затем известные PID с теми же формулами, что Mode 01. Если ответ `NO DATA` или негатив `7F`, один повтор старой формой без байта кадра (`0202`). Сбрасывается вместе с Mode 04.
- **Экспорт DTC**: кнопка / полный снимок → `Downloads/tbox_obd_dtc_*.txt`. Значения freeze frame пишутся с точностью PID и единицей измерения (`rpm=1726 об/мин`), не сырым `Double`.
- **Конфигурация IHU** (в UI ещё «MCU»; терминал): `ATSP6` → `ATSH 74A` → `ATCRA 75A` → `ATFC SH 74A` → `ATFC SD 300000` → `ATFC SM 1` → `10 03` → `22 D0 09` на физическом `74A` (SoftwareConfiguration, 32 байта; `22 DE AD` — Error Record 1, не конфиг; функциональный `7DF` перед D009 даёт `7F 22 22`). На любом выходе, в том числе при ошибке, адаптер возвращается к опросу OBD: `ATAR` (снять CRA-фильтр; голый `ATCRA` на клоне — `?`), `ATFC SM 0`, `ATSH 7DF`, `ATSP0`, `ATST32` (таймаут init-профиля после `ATZ`). Кнопка «Сбросить адаптер (ATZ + init)» гоняет `Elm327Protocol.INIT_COMMANDS` (список начинается с `ATZ`).
- **Терминал**: команды `04`, `14`, `27`, `2E`, `31`, `11`, `28`, `85` (первый hex-байт, не AT) спрашивают подтверждение, в том числе быстрые `27 01` / `27 03`. «Настроить шину 74A» оставляет фильтр IHU (`ATCRA 75A`); после отправки статус напоминает нажать «Сбросить адаптер», иначе живые виджеты OBD остаются без данных.
- Пробное чтение тех же DID через TBox живёт только на вкладке «Эксперименты» (UDA ReadDid). Виджет и `elm327_metric` по-прежнему читают ELM. В каталоге Jetour нет живого RPM; пробный набор — скорость `220108`/`220148` и напряжение АКБ `22010A` на `7E0`. См. [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md).
- Виджет **«Параметр OBD»** (`obdMetricWidget`): Mode 01 / ATRV **и** Jetour UDS из `assets/obd/jetour_dashing_pids.json` (id `uds:HDR:CMD`). Выбор параметра — диалог с поиском (как пикер действий автоматизаций); пустой запрос = полный список. Значение старше 5 с — прочерк. Опрос UDS: `ATSP6` + `ATST64` (ответ проверяется; ошибка пишется в raw-лог, опрос UDS не стартует), затем по HDR `ATSH`/`ATCRA` + BCM (`1001` / ATFC…) → `22xxxx` → ACM; после круга restore возвращает `ATST32`; разбор ISO-TP понимает ATS0-компакт (`6201…`) и SF PCI; hex нечётной длины отвергается, компактный NRC (`7F…` / `037F…`) не считается данными. После пяти `NO DATA` / `UNABLE TO CONNECT` подряд опрос замедляется до одного круга раз в 5 с (ожидание режется по 250 мс и прерывается запросом DTC/VIN/терминала или сменой набора PID) и снова идёт обычно после первого ответа с данными. Между кругами цикла всегда пауза 250 мс. Когда виджеты, вкладка и автоматизации ничего не опрашивают, счётчик NO DATA сбрасывается, а раз в 30 с уходит `ATRV`: три тихих ответа без `>` переподключают мёртвую сессию, не дожидаясь нажатия.
- **Автоматизации**: сигнал `elm327_metric` (APP) + поле `elmPidId` (те же id, что у виджета); тот же searchable-пикер. Опрос UDS — только для interested метрик: BCM по HDR, затем ACM / возврат адаптера к OBD defaults.
- Ошибки в UI (`not_connected`, `not_elm327`, `7F xx 22` и остальные коды менеджера) показываются строками ресурсов; неизвестный текст остаётся как есть. На API 31+ без `BLUETOOTH_CONNECT` статус `no_permission` (текст про разрешение) и цикл ждёт, а не падает с `SecurityException`. После `ATZ` сессия принимается только если в ответе или в дополнительном `ATI` есть `ELM327`. `ATDP`/`ATDPN` читаются ещё раз после первого успешного ответа Mode 01, поэтому строка протокола не остаётся на `AUTO`/`A0`. Включение и MAC читаются одной парой, менеджер на старте службы запускается один раз.

## Ограничения

- Только classic Bluetooth (не BLE / Wi‑Fi ELM).
- Расшифровки DTC: `ru` — русский каталог, `en` — английский; OEM-коды без записи показываются как «нет в каталоге».
- Проба 24.12.2026: обычное приложение на A9 и A10 может выключить и включить Bluetooth. На A10 ELM327 среди сопряжённых не было; на A9 живого ELM-соединения не было. Когда телефон не был подключён, скрытое подключение выбранного устройства фактической связи не дало. Когда приложение видело телефон фактически подключённым, на A9 и на A10 отключение и обратное подключение телефона сработали. Наблюдения: [HEAD_UNITS_WIFI_BLUETOOTH_RU.md](HEAD_UNITS_WIFI_BLUETOOTH_RU.md).

## Подключение

1. DataStore: `elm327_enabled`, `elm327_device_address`, `elm327_pairing_pin`,
   `elm327_supported_pids`, `elm327_discovery_at_ms`.
2. `BackgroundService` стартует `Elm327Manager` при enable + непустом MAC.
3. При отсутствии bond: из фона один `createBond` за попытку (сохранённый PIN, затем по одному из 1234/0000/6789/8888). Пока адаптер ни разу не ответил — не чаще чем раз в 5 мин и таймаут 12 с; если `createBond` сразу вернул false, ожидание не держится. Сработавший PIN пишется в `elm327_pairing_pin`.
4. RFCOMM. Пока связи не было (или короткая лесенка после обрыва уже исчерпана): один insecure SPP, таймаут 8 с, паузы 30 с → 2 мин → 5 мин → 10 мин. Сразу после живой сессии: insecure → secure → channel 1, таймаут 15 с, паузы 3 / 10 / 30 с, затем та же длинная лесенка. `BluetoothAdapter.enable()` — только если радио не включилось само за 2.5 с. `stop` закрывает сокет, чтобы сорвать зависший connect.
5. AT-init: `ATZ ATE0 ATL0 ATS0 ATH0 ATSP0`, далее poll только interested PID + ATRV при интересе вкладки/виджета.

## Discovery поддерживаемых PID

- Виджет **всегда** показывает полный каталог PID в searchable-пикере (поиск не ограничивает сохраняемый набор — только отображаемый список).
- Во вкладке ELM327: кнопки **«Опросить PID»** / **«Сбросить»**.
- Опрос по кнопке: `0100` → при необходимости `0120` / `0140`…; результат = множество Mode 01 байт + timestamp в DataStore.
- Сброс очищает сохранённый снимок. Poll виджетов **не** ограничивается discovery.

## Архитектура

| Класс | Роль |
|-------|------|
| `obd/Elm327BluetoothSession` | RFCOMM сокет, line IO, connect timeout/fallback |
| `obd/Elm327BtPairing` | createBond + PIN |
| `obd/Elm327Protocol` | AT-init, parse Mode 01 / 02 / 09 VIN / ATRV / DTC / monitor status / ISO-TP UDS (в т.ч. ATS0-компакт `6201…`; нечётный hex отвергается) |
| `obd/Elm327Manager` | reconnect, poll interested Mode 01 + Jetour UDS, Mode 01 monitors / 02 / 03 / 04 / 07 / 09 / 0A, diag pack, чтение IHU (MCU ГУ) и возврат настроек адаптера |
| `obd/ElmMetricCatalog` / `JetourUdsPid` | единый id-space Mode 01 + `uds:HDR:CMD` из JSON |
| `obd/JetourUdsNameCatalog` | RU-оверлей имён Jetour UDS (`jetour_uds_names_ru.tsv`); `en` — `NM` из JSON |
| `obd/ElmMetricPickerOptions` | searchable-пикер (виджет + автоматизации), фильтр как у действий |
| `ui/Elm327TabContent` | четыре раздела вкладки, тексты ошибок |
| `ui/DashboardObdMetricWidget` | плитка параметра; live-ключ — `ElmMetricCatalog.repositoryValueId` (`uds:…` не схлопывается в RPM до загрузки JSON); прочерк, если значение старше 5 с |
| `obd/ObdDtcCatalog` | TSV lookup for DTC descriptions (`assets/obd/dtc_{ru,en}.tsv`) |
| `obd/ObdRepository` | StateFlow для UI / виджетов / автоматизаций |
| `obd/ObdInterestAggregator` | объединяет PID с панелей и источника `automations` |

Служба: `BackgroundService` стартует manager при `elm327Enabled` + непустом MAC.

## Настройки DataStore

- `elm327_enabled` (default false)
- `elm327_device_address` (MAC)
- `elm327_pairing_pin` (опционально)
- `elm327_supported_pids` (CSV hex Mode 01, пусто = нет discovery)
- `elm327_discovery_at_ms` (0 = сброшено / не выполнялось)

## Виджет и автоматизации

- `dataKey`: `obdMetricWidget`
- конфиг: `obdPidId` — Mode 01 (`rpm`, `coolant_temp`, …) или Jetour UDS (`uds:7E0:220108`)
- панели публикуют interest через `publishObdInterest`; runnable-правила — через `ObdInterestAggregator` source `automations`
- автоматизации: сигнал `elm327_metric`, JSON-поле `elmPidId`; сводки графа/списка (`AutomationDisplayFormat`) показывают `pid.name` (RU-оверлей / JSON `NM`), не сырой `uds:…`

## Разрешения

- `BLUETOOTH` / `BLUETOOTH_ADMIN` (API ≤ 30)
- `BLUETOOTH_CONNECT` (API 31+)
- `BLUETOOTH_SCAN` + location (только для кнопки сканирования во вкладке)
- `uses-feature bluetooth` optional
