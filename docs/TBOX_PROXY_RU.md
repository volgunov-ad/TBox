# TBox и tbox-proxy: обмен данными

Документ описывает, как приложение **TBox Monitor** на головном устройстве (ГУ) обменивается данными с блоком **TBox** Jetour Dashing. Транспорт — **UDP** через библиотеку **[tbox-proxy](https://github.com/jsparrow2006/tbox-proxy)** (зависимость `com.github.jsparrow2006:tbox-proxy`).

> **Временно — форк.** До выхода 3.0.0 у автора ([PR #11](https://github.com/jsparrow2006/tbox-proxy/pull/11)) приложение использует форк [volgunov-ad/tbox-proxy](https://github.com/volgunov-ad/tbox-proxy), версия `3.0.0-fork.1` с JitPack: привязка UDP к сети TBox (`usb0`, исправляет A10 с включённым Wi-Fi), протокол v3 и совместимость с 1.x/2.x. Возврат на оригинал — в `gradle/libs.versions.toml`: `group = "com.github.jsparrow2006"` и версия автора (например, `v3.0.0`). Для проверки локальной сборки библиотеки: `-PtboxProxyLocalAar=<путь к core-release.aar>`.

Пользовательские сценарии (модем, перезагрузки, настройки) — в [USER_GUIDE_RU.md](USER_GUIDE_RU.md). CAN с шины ГУ (mbCAN / VHAL) — отдельный путь, см. [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md).

OEM-проводка штатного модуля TBOX ↔ IHU (питание RF16/RF24, Audio D, video `I-067`, ACC/KL15): [OEM_TBOX_HU_WIRING_DASHING_RU.md](OEM_TBOX_HU_WIRING_DASHING_RU.md). Семейства шин автомобиля: [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md).

---

## Роли компонентов

| Компонент | Где | Назначение |
|-----------|-----|------------|
| **TBox** (ARM) | `192.168.225.1` | Модем, CAN-шлюз (CRT), GPS (LOC), облако (APP), watchdog (SWD) |
| **tbox-proxy** | Библиотека + `TBoxBridgeService` | Единственный владелец UDP-сокета на порту **50047** |
| **`BackgroundService`** | Приложение | Протокол, команды, парсинг, поездки/топливо |
| **`TboxRepository`** | Singleton | `StateFlow` для UI, виджетов и broadcast-подписчиков |
| **`TboxProtocol`** | Утилиты | Заголовок пакета, XOR-контрольная сумма |
| **`CanFramesProcess`** | Утилиты | Декод CAN-кадров из ответа CRT → `CanDataRepository` |

```mermaid
flowchart LR
  subgraph HU["Головное устройство"]
    UI["UI / виджеты"]
    BS["BackgroundService"]
    TR["TboxRepository"]
    UI --> TR
    BS --> TR
    BS --> TP["TboxProtocol"]
  end

  subgraph Proxy["tbox-proxy"]
    TC["TBoxClient"]
    TBS["TBoxBridgeService :50047"]
    TC --> TBS
  end

  subgraph TBox["TBox 192.168.225.1"]
    MDC["MDC модем"]
    CRT["CRT CAN"]
    LOC["LOC GPS"]
    APP["APP облако"]
    SWD["SWD"]
  end

  BS -->|sendRawMessage| TC
  TC -->|UDP| TBox
  TBox -->|UDP| TC
  TC -->|onDataReceived| BS
  BS -->|ansCRTCanFrame| CFP["CanFramesProcess"]
```

**Важно:** UI **не** открывает UDP напрямую. Все запросы идут через `BackgroundService` → `TBoxClient.sendRawMessage()`.

---

## Сеть

| Параметр | Значение | Константа / место |
|----------|----------|-------------------|
| IP TBox | `192.168.225.1` | `BackgroundService.DEFAULT_TBOX_IP` |
| UDP-порт TBox | `50047` | `serverPort`, `NOTIFICATION_ID` |
| Идентификатор ГУ на шине | `0x50` | `SELF_CODE` |

Библиотека tbox-proxy дополнительно использует локальный порт и TCP для IPC между процессами (см. README tbox-proxy). Приложение эти параметры не переопределяет.

### ADB к TBox (вкладка «ADB»)

TBox — **составное** USB-устройство: системный **RNDIS** (сеть `192.168.225.1`) и отдельно интерфейс **ADB** (`0xFF/0x42/0x01`).

На ГУ Adayo закрытие `UsbDeviceConnection` (usbfs FD) для этого композита может отвязать системный RNDIS и оборвать UDP-связь приложения с TBox. Вкладка «ADB» поэтому:

- claim ADB-интерфейса с `force=false` (без `usb_detach_kernel_driver` у соседнего RNDIS);
- при Disconnect на RNDIS+ADB **не закрывает** usbfs FD — только `releaseInterface`, дескриптор держится для повторного подключения (поведение ближе к Bugjaeger по USB);
- при физическом DETACH **не вызывает** `releaseInterface`/`close` на уже мёртвом handle (на части OEM это даёт native crash) — только сбрасывает park;
- DETACH учитывается и во время CONNECTING (`activeUsbDeviceId`); `bulkTransfer`/`claimInterface` обёрнуты в `runCatching`; протухший park не `close()`-ится.

TCP-режим (`127.0.0.1:5555` и т.п.) — отдельно, для shell на самом ГУ; к TBox по USB используйте USB-режим.

### Оболочка TBox с ПК через ГУ (12.12.2026)

Штатный `adb` на ГУ до TBox не доходит: узел `/dev/bus/usb` имеет режим `0660` и группу `usb`, uid оболочки `2000` в эту группу не входит, `su` на ГУ нет. По сети `usb0` адрес `192.168.225.1` пингуется, а TCP `22`, `5555` и `80` на нём закрыты. Рабочий путь — уже запущенный TBox Monitor: у него есть разрешение USB на Neoway, и он сам открывает интерфейс `FF/42/01` через `AdbRepository.connectUsb`.

Цепочка в тот день:

1. С ПК `adb connect 192.168.1.128:5555`. ГУ в этой сессии — `sm6150_au` / `X50`, serial `72f6f7b4`. Адрес ГУ в LAN раньше встречался и как `192.168.1.7`.
2. Пакет `vad.dashing.tbox` был debuggable и `testOnly` (сборка `1.2.20-ru`, `versionCode` 10056, uid `10107` / `u0_a107`, SELinux `untrusted_app`). `run-as vad.dashing.tbox` с этой оболочки работает. Разрешение на `VID 0x2949` / `PID 0x7252` (serial `123456789ABCD`, в списке USB это `vendorId=10569`) у этого uid уже было.
3. `adb forward tcp:8700 jdwp:<pid процесса vad.dashing.tbox>`. Если процесс перезапустился, forward нужно поставить заново.
4. С ПК к `127.0.0.1:8700` цепляется JDWP. Вызов идёт не из отладчика напрямую: ставится breakpoint на `android.os.Handler.dispatchMessage`, и уже в этом потоке вызываются методы живого `AdbRepository.INSTANCE`.

Порядок вызовов внутри процесса:

1. `ActivityThread.currentApplication()`.
2. `initialize(context)`, затем `refreshUsbDevices()`.
3. Из `getUsbCandidates()` берётся `deviceId` записи с `vendorId=10569`. Номер USB на ГУ в сессии прыгал (`1054` … `1057`): после переподключения TBox его читают заново.
4. `connectUsb(deviceId)` и опрос `getState()`, пока фаза не станет `CONNECTED`.
5. `clearLog()`, затем `execute(команда)`. Ответ читается из `getConsoleLog()`.

Одноразовый клиент этого сеанса лежал вне репозитория (`JdiUsb.java` во временном каталоге ПК). В аргументе команды префикс `@` означает «прочитать текст команды из файла»: в PowerShell символы `>` и `&` в аргументе `java` до процесса не доходят. `PEEK` пропускает `clearLog` и `execute` и только печатает консоль. Перед новым заходом снимаются зависшие suspend (`thaw`).

Повторный сеанс 12.12.2026 (оболочка для чтения `yds_app_stm.conf` реального блока, см. `TBOX_FOTA_MQTT_RU.md` §3.2) — клиент на **готовом JDI** (`com.sun.jdi` из JBR Android Studio, `SocketAttach` на `127.0.0.1:8700`), не на самодельном JDWP: сырой клиент упёрся в нестандартную раскладку ответов ART (в `IdSizes` приходило 5 int, id 4/8 байт), а JDI это пережёвывает сам. Клиент сохранён в репозитории: `tools/tbox_hu_shell/` (`Запуск.cmd` / `start.ps1` / `JdiUsb3.java`, инструкция там же). Выводы сеанса:

- **На машине два adb-сервера** (`D:\Tools\platform-tools` 37.0.1 и SDK `AppData\Local\Android\Sdk\platform-tools` 36.0.0). Порт `8700` слушает тот сервер, который поднялся раньше, а `forward` надо ставить **тем же бинарём**, чей сервер держит порт: иначе команда создаёт форвард «в другом» сервере и соединение висит.
- **Invoke только в потоке, остановленном на breakpoint** `android.os.Handler.dispatchMessage` (`SUSPEND_EVENT_THREAD`). `vm.suspend()` и `thread.suspend()` дают `IncompatibleThreadStateException` (поток main в `nativePollOnce` — не на байткод-границе). До первого события — ждать (`eq.remove(timeout)`), приложение само что-то постит в Handler постоянно. Ссылку на `ThreadReference` из `BreakpointEvent` можно переиспользовать для серии invoke-ов, пока не сделан `EventSet.resume()`.
- Фаза `ERROR` («USB device disconnected» — номер `/dev/bus/usb/…` устарел после переподключения TBox) сбрасывается вызовом `AdbRepository.disconnect()` — она приводит state к `DISCONNECTED`, дальше штатный `connectUsb`.
- Маркер конца команды в консоли сравнивать **точным равенством строки** (`equals("] PDID_DONE")`): эхо команды `$ …; echo ] PDID_DONE` тоже оканчивается маркером, `endsWith` срабатывает на эхе и обрывает ожидание до вывода.
- Успешный прогон: `connectUsb(1078)` → CONNECTED за ~4 с; `id`, `md5sum`, `ls --color=never`, `dd | hexdump` на TBox отработали.

Отдельный процесс `app_process`, который сам звал `UsbManager`, интерфейс `FF/42/01` захватывал, но на первом bulk `CNXN` получал `SIGKILL` (код 137). Закрытие `UsbDeviceConnection` у этого композита отвязывает системный RNDIS. Поэтому оболочку открывает тот процесс, который уже держит вкладку ADB, и его usbfs FD не закрывают.

Консоль вкладки хранит 500 строк. Маркер вроде `] DONE_VP_B64`, оставшийся от прошлой команды, срабатывает сразу. Одна огромная строка base64 при чтении через JDWP давала `ObjectCollectedException`. Перед `execute` лог очищают и ждут свой маркер в конце команды (в той сессии — `] OTA2_END`).

Оболочка на TBox — OpenWrt 21.02, busybox, `uid=0`. Нет `setsid`, `nohup`, `base64`, `od`. Есть `openssl`, `hexdump`, `lua` 5.1, `start-stop-daemon`. `nc` только клиент (`nc IP PORT`), слушать им нельзя. `ls` красит вывод и без tty: в командах нужен `--color=never`. `/tmp` пропадает при перезагрузке.

Файл с ГУ на TBox передавался так. На ГУ `toybox nc -l -p ПОРТ -q 5 < файл` (в stdin именно файл: пустой stdin обрывал передачу на нескольких килобайтах). На TBox `nc <IPv4 usb0 ГУ> ПОРТ > назначение`. Адрес `usb0` на ГУ в сессии менялся (`192.168.225.241`, затем `.168`, затем `.192`); перед копированием его читают заново (`ip -4 -o addr show usb0`). После копии сверяют MD5.

`start-stop-daemon -S -b -a /bin/sh` на этом образе отвечает, что `/bin/sh` уже запущен. Фоновый скрипт запускали как `-S -b -x /tmp/скрипт.sh`.

### Подключение TBox к ПК по USB (диагностика 01.12.2026)

Два экземпляра TBox (`VID_2949` Neoway, `PID_8401`, `MDM9607-MTP`, `bcdDevice 0318`, 8 интерфейсов)
отличаются **сетевым интерфейсом** — от этого зависит, работает ли ethernet на ПК:

| | TBox из машины (`SN 38851711`) | TBox со стенда (`SN 96071A5F`) |
|---|---|---|
| `1:0` / `1:1` | `E0/01/03` (**RNDIS**, IAD) + `0A/00/00` CDC-Data | `02/06/00` — **CDC ECM** (bus-reported `CDC ECM`), без CDC-Data |
| `1:5` | `FF/42/01` ADB | `FF/42/01` ADB |
| Остальные | `FF/00/00` ×3, `FF/FF/FF` ×2 | `FF/00/00` ×4, `FF/FF/FF` ×2 (`MI_07` = `FF/FF/FF`) |
| ГУ (Android) | `rndis_host` → `usb0 192.168.225.x` | работает и так |
| Windows 10 1909 | RNDIS → `usb_rndis6x`/`usbrndis6`, ethernet был | **ECM не поддерживается** → сетевой интерфейс не поднимается |

Что наблюдалось на ПК (Windows 10.0.18363) со стендовым TBox `96071A5F`:

- `MI_00` (`02/06/00`) Windows по compatible-ID `USB\Class_02&SubClass_06` подменяет RNDIS-драйвером
  (`oem163.inf` = `mydtloem.inf`, секция `RNDIS.NT.5.1` → `usbrndis6` / `usb80236.sys`, rank `0x80ff2000`,
  «Not digitally signed»). Драйвер стартует с ошибкой: **код 10**, `ProblemStatus 0xC0000001`,
  Kernel-PnP 411; адаптер «Подключение по локальной сети 3» без MAC и без состояния. Мастер
  «Обновить драйвер» (23:02) был отменён (`ERROR_CANCELLED`), в папке
  `Downloads\41xxx-45xxx_Windows_Driver_Installer_Package` одни каталоги без INF — выбрать не из чего.
- `MI_07` (`FF/FF/FF`) — в хранилище есть Qualcomm `innosnet.inf` 1.0.7.9 (`oem161`/`oem165`) с ID
  `USB\VID_2949&PID_8401&MI_07` → сервис `qcusbnet` (`innosusbnet.sys`, NDIS 5.1), адаптер
  **«Ethernet 3» = NEOWAY HS-USB WWAN Adapter 8401** ставится без ошибки, но **линка нет** (`Disconnected`,
  `LinkSpeed 0`, APIPA `169.254.62.78` Tentative; NDIS 10317 «Network Interface deleted while PNP Device
  still exists» в 22:59:52). Это второй по счёту сетевой интерфейс модема (в машинном TBox его нет),
  в конфигурации MTP он не активен — считать его рабочим путём нельзя.
- `MI_02/03/04/06` (`FF/00/00`) — код 28, драйверов нет; не критично (диагностические/AT).
- ADB `MI_05` (`winusb.inf`, `ADB.NT`) — ОК, но `adb devices` показывает **`offline`**. Трассировка
  adb-сервера с ПК (`ADB_TRACE=usb,transport,auth`, 01.12.2026 23:32): USB-хэндл `MI_05` открывается,
  пакет `CNXN` (`arg0=0x1000001`, len 291) **записывается**, но ответа нет — ни `AUTH` (не авторизация),
  ни ответного `CNXN`; через ~1,6 с `BlockingConnectionAdapter: stopping` → `offline`, цикл повторяется.
  `adb kill-server`/`start-server` не помогает. **Физическое переподключение USB (23:38, `LastArrivalDate`
  обновился, интерфейсы перечислились заново) не помогло**: тот же `CNXN` без ответа; в первой попытке
  чтения `AdbReadEndpointSync failed … (31)` = **`ERROR_GEN_FAILURE`** («Устройство, подключённое к системе,
  не работает») — **мгновенно после записи `CNXN`**, а `(995)` появляется только на отмене чтения самим
  адаптером. `adb reconnect offline` — то же.
- **Второй TBox (тот же стендовый `96071A5F`, но в конфигурации `PID_7252`, serial `123456789ABCD`:
  `MI_00` CDC ECM, `MI_02/04` CDC Serial → COM9/COM10, `MI_06/07` Marvell DIAG/DEBUG, `MI_08` `Neoway`
  `FF/42/01` ADB) — та же картина: `offline`, `CNXN` записан, первое чтение `(31)`.** Оба TBox на ГУ
  (Qualcomm) работают, на этом ПК — нет. Это **не** adbd и не ключ: ранее сделанный вывод «adbd завис»
  был неверным.
- Что проверено на ПК и исключено: драйвер ADB-интерфейса (`winusb.inf`, `FF/42/01`, GUID
  `{F72FE0D4-…}` один), реестр (`Device Parameters` чистые, `ConfigFlags 0`), class/device фильтры
  (`UpperFilters`/`LowerFilters` пусты), `libusb0`/`FlashUSB` остановлены и никому не привязаны,
  глобальный USB-фильтр VirtualBox пуст (`<USBDeviceFilters/>`), обновлений Windows с 06.2021 нет,
  ошибок USB-стека в `System` нет. Серверы adb **36.0.0** (SDK, scrcpy) и **37.0.1** (`D:\Tools\platform-tools`)
  на отдельных портах — одинаково `offline` (37.0.1 за 5 с устройство даже не нашёл).
- **Решающая проверка: AT-команда `AT` на COM9/COM10 (CDC Serial, `usbser.sys`) → `IOException`
  «Устройство, подключённое к системе, не работает» (та же ошибка 31).** То есть падают **любые**
  bulk/interrupt transfers устройства, а control (дескрипторы, enumeration) проходят — это не WinUSB
  и не adb, а **USB-канал между TBox и хост-контроллером**.
- TBox подключён напрямую (без хаба) к `USB\ROOT_HUB20\4&1A43899B&0` → **AMD xHCI `PCI\VEN_1002&DEV_4396`
  (USB 3.0)**. На плате есть и EHCI (`DEV_4397`/`4399`) — другие физические порты. На ПК также
  установлен `VBoxUSBMon` (`VBoxUSBMon.sys`, SYSTEM_START, RUNNING, обновлён 17.10.2025; VirtualBox 7.2.4,
  Nox) — глобальный фильтр пуст, но драйвер в IRP-цепочке; остановить без администратора нельзя
  (`sc stop` → ошибка 5). `USB selective suspend` в схеме питания включён (`0x1`).

  **Итог 02.12.2026: `offline` с ПК на обоих TBox — проблема физического USB-порта на этом ПК**
  (AMD xHCI `DEV_4396`, порт `ROOT_HUB20\4&1A43899B`: enumeration проходит, bulk/interrupt STALL),
  не TBox и не adbd. **Подтверждено: после переключения TBox в другой порт (через USB-хаб/накопитель,
  `ROOT_HUB20\4&1622FF0`) тот же TBox сразу стал `device`**, авторизация не потребовалась (на TBox
  `ro.adb.secure` отсутствует, shell — `uid=0(root)`). Что проверить при повторении: (а) другой
  физический USB-порт, желательно USB 2.0 (EHCI); (б) без удлинителя, другой кабель; (в) от
  администратора `sc stop VBoxUSBMon` (`VBoxUSBMon.sys` RUNNING с 17.10.2025); (г) выключить
  «Временное отключение USB-порта» в схеме питания; (д) внешний USB 2.0-хаб с питанием. После любого
  изменения — `adb kill-server; adb start-server; adb devices`.
- **TBox сам периодически перезагружается** (известная проблема модуля): при этом adb уходит в
  `offline` на ~10–20 с, `LastArrivalDate` обновляется, `/data/local/tmp` очищается (tmpfs) —
  скрипты туда класть бессмысленно, выполнять команды inline или через `adb shell sh -c`.
- **TBox — не Android, а OpenWrt 21.02** (`OW21.02_asr1803n725_rls211__20230812_00_52`, kernel 5.4.195,
  armv7l, ASR1803): нет `base64`, `stat`, `od`, `getprop` (свойства Android отсутствуют), `/bin/sh` —
  busybox/ash, круглые скобки в inline-команде — `syntax error`. `/etc/profile` OpenWrt, `TERM=linux`,
  **`/bin/ls` красит вывод цветом даже без tty** (`ESC[1;32m…ESC[0m`) — см. §MCU log в
   `TBOX_REMOTE_CONTROL_RU.md` (`ls --color=never`). На ГУ подключение работает потому, что Monitor
   использует свою пару (`AdbAuthKeys.loadOrCreate(directory)` в `adbcore`).
 - **UDP до TBox с ПК в конфигурации `PID_7252` не идёт (02.12.2026).** ADB-канал при этом жив
   (`123456789ABCD device`, root shell), но сетевого пути нет: RNDIS-адаптер `MI_00`
   (`USB\VID_2949&PID_7252&MI_00`, `rndismp`/`usb_8023`, «Подключение по локальной сети 4») в
   **`CM_PROB_FAILED_START`**, IPv4 `192.168.225.x` на ПК нет, маршрут к `192.168.225.1` уходит в
   default route (`192.168.1.1`), `ping` — 100 % потерь. На самом TBox `br-lan 192.168.225.1/24`
   поднят, но `NO-CARRIER`; `gate` слушает UDP `0.0.0.0:50047` (и `50032…50056`). Проверено
   с ПК: кадры SWD VERSION / GATE VERSION / CRT `0x10`/`0x14`/`0x16` и GetDid `0x47` — ответов нет
   (пакеты до `gate` не доходят). Отправить UDP **с самого TBox** тоже нечем: busybox `nc` там только
   TCP (`nc IPADDR PORT`), `lua` 5.1 без LuaSocket/nixio, `python`/`socat` нет (`udpsvd` — сервер).
   Поэтому CRT-чтение с этого стенда в конфигурации ECM не проходит. Вкладка «Эксперименты»:
   поле VCTRL по-прежнему шлёт только кадр 45 байт, CRT `0x26` (`parseVctrlHexFrame` / `crtVctrlSend`).
   Поле «Команда CRT» шлёт произвольный cmd (`parseCrtCommand` / `crtRawSend`): `47 01 02 20` уходит
   как cmd `0x47`. На CRT 3.3.9 этого блока cmd `0x47` invalid (`TBOX_REMOTE_CONTROL_RU.md` §4.2):
   `tbox_crt_did_probe.py --did 220` ответа не получает даже при живом UDP. Значение `0x220` видно
   в mculog после vctrl, если keystate ON. Рабочий GetDid этой прошивки — cmd `0x12` (8-битные DID).

**RNDIS на стенде `96071A5F` / `PID_8401` (02.12.2026, вечер).** Пока гаджет в `ecm,serial,ffs,diag,rmnet`,
шина называет `MI_00` CDC ECM (`Class_02&SubClass_06`), а Windows вешает `usbrndis6` (`oem163.inf`) —
код 10, `CM_PROB_FAILED_START`. Состав переключается из root shell, не AT-командой. Скрипт надо
запускать через `setsid` (обычный `nohup … &` adbd гасит вместе с сессией; `adb push` длинного файла
на этом канале зависает): `echo 0 > /sys/class/android_usb/android0/enable`, затем
`echo rndis,serial,ffs,diag,rmnet > …/functions`, `echo 1 > …/enable`, `ip link set rndis0 up`,
`ip link set rndis0 master bridge0`. После этого `bridge0` `192.168.225.1/24` в `LOWER_UP`,
bus-reported desc становится `RNDIS`, но узел Windows остаётся в коде 43, пока его не выключить
и включить с правами администратора (`Disable-PnpDevice` / `Enable-PnpDevice`). Дальше адаптер
«Remote NDIS…» (**Ethernet 4**) Up, DHCP `192.168.225.32/24`, пинг 1–2 мс, DNS `192.168.225.1:53`
отвечает. CRT cmd `0x01` (payload `00 00`) отвечает с порта **50035**: `CRT version 3.3.9`.

Выбор состава при загрузке — `/data/usb/boot_hsusb_composition`, функция `run_9607`:
`nwy_config -r usb`. Код 0 → `rndis,…` и `f_rndis/wceis=1`; код 1 и любой другой → `ecm,…`.
На этом сеансе `-r usb` напечатал уже выставленную строку `rndis,…` и вернул **1**, то есть
следующая загрузка снова включит ECM и драйвер Windows опять получит код 10. `nwy_config -w`
интерактивный, постоянную запись режима в этом сеансе не делали.

Вывод: «раньше ethernet с TBox работал» относится к **машинному** TBox (`38851711`, RNDIS; 15.09.2026 его
интерфейсы с порта `6&21801C3C` были удалены из `setupapi.dev.log`). Стендовый `96071A5F` — другой
экземпляр с CDC ECM, для Windows 10 нужен сторонний ECM-драйвер (штатный CDC-ECM появился только в
Windows 11 22H2; пакеты Neoway/Qualcomm `41xxx-45xxx` в `Downloads` пустые). Обходные пути с ПК:

1. Авторизовать ключ ПК через ГУ: Monitor на ГУ → вкладка «ADB» → режим **USB** → «Подключить» к TBox;
   поле «Команда» выполняет shell на TBox (`AdbRepository.execute`; shell там читал `/ydsdata/...`,
   т.е. права достаточно высокие — проверить `id`). Ключ ПК — это открытый ключ `~/.android/adbkey.pub`
   (одна строка). Записать его на TBox в одну строку (пример для поля «Команда»; `<KEY>` — содержимое
   `adbkey.pub` без переноса):
   `echo '<KEY>' >> /data/misc/adb/adb_keys && chmod 640 /data/misc/adb/adb_keys && chown system:system /data/misc/adb/adb_keys; cat /data/misc/adb/adb_keys`.
   Затем на ПК `adb kill-server; adb start-server` (или переподключить USB) — `96071a5f` должен стать `device`.
   Тот же путь работает и для машинного TBox (`38851711`), если нужен доступ с ПК по USB.
   Права shell на TBox (`id`) и текущее содержимое `adb_keys` заранее не проверены — это первый
   шаг при выполнении.
2. Перевести гаджет в RNDIS из shell (`rndis,serial,ffs,diag,rmnet` + `rndis0` в `bridge0`) и
   перезапустить узел Windows — сделано 02.12.2026, см. «RNDIS на стенде» выше. Постоянно это
   включает `nwy_config -r usb` с кодом 0 в `run_9607`; сейчас код 1, после перезагрузки снова ECM.
3. Поставить на Windows сторонний CDC-ECM драйвер (пакет Neoway целиком, не пустые каталоги) и
  вручную привязать его к `MI_00` вместо `mydtloem.inf`.

Команды диагностики на ПК: `Get-PnpDevice -PresentOnly | ? InstanceId -match 'VID_2949'`,
`Get-PnpDeviceProperty -InstanceId <id> -KeyName DEVPKEY_Device_BusReportedDeviceDesc,DEVPKEY_Device_ProblemStatus`,
`Get-NetAdapter -IncludeHidden`, `Get-WinEvent -LogName Microsoft-Windows-Kernel-PnP/Configuration`,
`C:\Windows\INF\setupapi.dev.log` (блоки `>>> [Device Install …]`). На ГУ классы интерфейсов:
`cat /sys/bus/usb/devices/<port>/*:1.*/bInterfaceClass` (`e0/01/03` = RNDIS, `02/06/00` = ECM).

---

## Формат пакета (`TboxProtocol`)

Структура: **13 байт заголовка** + **payload** + **1 байт XOR**.

| Смещение | Поле |
|----------|------|
| 0–1 | Магия `0x8E 0x5D` |
| 2–3 | Общая длина (payload + 10), big-endian |
| 6 | Версия протокола `0x01` |
| 8 | **TID** — целевой модуль TBox |
| 9 | **SID** — источник (у ГУ всегда `0x50`) |
| 10–11 | Длина payload, big-endian |
| 12 | **CMD** — команда |
| 13… | Payload |
| последний | XOR байтов с индекса 9 |

Исходящий путь: `fillHeader` → payload → `xorSum`. Входящий: `checkPacket` → `extractData` (с проверкой XOR).

---

## Модули TBox (TID)

| Код | Имя | Назначение в приложении |
|-----|-----|-------------------------|
| `0x23` | **CRT** | CAN-кадры, DID, перезагрузка TBox, напряжения |
| `0x25` | **MDC** | Состояние сети, APN, AT-команды |
| `0x29` | **LOC** | Подписка и данные GPS |
| `0x2D` | **SWD** | Запрет лишних перезагрузок |
| `0x2F` | **APP** | Suspend / Resume / Stop облачного приложения |
| `0x37` | **GATE** | Версия proxy/gate |
| `0x38` | **UDA** | Диагностика UDS/DTC (DiagReq), FOTA |
| `0x50` | *(SELF)* | Идентификатор клиента на ГУ |

Также определены, но почти не используются: `NTM (0x24)`, `HUM (0x30)`.

### UDA (TID `0x38`) — DTC / диагностика

Модуль `ydsapp/run/uda`. Таблица команд (`Uda_Msg_Table`):

| CMD | Ответ | Смысл |
|-----|-------|--------|
| `0x01` | `0x81` | VERSION — тело ответа это сама строка `__UDA_VERSION__: …` (без префикса `00 00 00 00`, как у CRT/MDC) |
| `0x02`/`0x03`/`0x04` | `0x82`… | SUSPEND / RESUME / STOP |
| `0x05` | `0x85` (+ async `0x86`/`0x8a`/`0x8b`) | **DiagReq** (ReadDtc / ClearDtc / ReadDid / WriteDid) |
| `0x07` | `0x87` (+ `0x88`) | FotaReq. Откуда берётся zip и как устроен MQTT Chery: [TBOX_FOTA_MQTT_RU.md](TBOX_FOTA_MQTT_RU.md) |
| `0x09` | `0x89` | AbortReq |
| `0x28`/`0x29` | — | CanTP PassThrough / Ctrl |

DiagReq payload (см. `UdaProtocol.kt`): путь к `libJX65_n720_CFG.so` + type @`0x84` + ecuParam @`0x85` + dataLen @`0x89` + data @`0x8d`.

В UI: «Запросить информацию» читает VERSION UDA. В эксперт-режиме на вкладке «Информация» кнопка «Ошибки блоков» открывает окно: чтение DTC (`19 02`, маска `0xFF`) по `ecuId` из CFG. Ответ `0x86` — `Uda_DiagResultResp_t` (53 байта заголовка: type, ecuId, endCode, resultCode=`ret|0x80000000`, resultInfo, dataLen, затем данные). Строки разных блоков копятся и не затирают друг друга.

Пробное чтение Jetour UDS (вкладка «Эксперименты», Monitor 1.3.2): каталог `jetour_dashing_pids.json` даёт скорость ECM `7E0` `22 01 08` / `22 01 48` и напряжение АКБ `7E0` `22 01 0A`. Полный каталог блоков и DID — [JETOUR_UDS_DASHING_RU.md](JETOUR_UDS_DASHING_RU.md). Живого RPM в каталоге нет. Приложение собирает DiagReq с типом ReadDid и `ecuId` EMS=`3`; соответствие этого id заголовку `7E0` в документах не записано. Байты данных ReadDid в репозитории не описаны — в запрос кладутся два байта DID, UI показывает сырой `0x85`/`0x86`/`0x8a`/`0x8b`. Число появляется только если в ответе есть `62` + DID и хватает байт под формулу каталога. CanTP `0x28`/`0x29` в коде только названы: сборки payload и отправки кадра `22`+DID нет. Это не источник виджета ELM и не сигнал автоматизаций.

### CRT CMD `0x26` — vctrl (MCU)

APP шлёт удалённое управление как CRT `0x26` с кадром **45 байт** (`yds_mq_vctrl_sendto_mcu`).
`frame[0]` = **`TSP.RemoteControlCmdType`** (имена из `RemoteControlCmdType_names` /
`entries_by_number` в `app`). CRT пробрасывает cmds `0x20…0x3F` на MCU — ГУ может
слать те же кадры напрямую (в обход APP jump table).

Хелпер: `CrtVctrlProtocol` в `uda/UdaProtocol.kt`.

**Layout кадра (APP `recv_cmd_vctrl`):** `[0]=opcode`, `[1..8]` TSP id/time,
**`[9]=param0`** у простых команд (on/off/mode). `FIND_VEHICLE` дополнительно
пишет `[10]`/`[11]`.

**Jump table:** `cmp opcode,#0x67` / `ldrls pc,[pc,r1,lsl#2]`. Non-DEFAULT arm
пакует поля и ставит кадр в очередь; **DEFAULT = early return, MCU не шлётся**.
Список PACK: `CrtVctrlProtocol.APP_PACKED_OPCODES`.

**`IsValid`:** валидны `0x00…0x1F`, `0x32…0x3B`, `0x64…0x67`, `200…201`.
Имена `ENGINE…GREENCABIN_MANUAL` (`0x20…0x2F`) есть в enum-таблице имён, но
`RemoteControlCmdType_IsValid` их отвергает.

| Opcode | Имя (proto) | APP jump | Примечание |
|--------|-------------|----------|------------|
| `0x00` | WINDOWS | PACK | `frame[9]` |
| `0x01` | GET_TBOX_LOG | PACK | несколько байт с `frame[9]` |
| `0x02` | FRONT_LIGHT | PACK | Monitor `ACTION_CLOSE`/`OPEN` → off/on `@[9]` |
| `0x03` | AIR_CONDETION_LEVEL | PACK | typo в proto |
| `0x04` | SECNE_CTRL | PACK | typo: SCENE |
| `0x05` | DEFROSTING | PACK | `@[9]` |
| `0x06` | LIGHT_SHOW_CTRL | PACK | `@[9]` |
| `0x07` | CLEAN_FAULT_CODE | PACK | `@[9]` (общий handler с `0x08`/`0x32…`) |
| `0x08` | POWER_ON_OFF | PACK | `@[9]` |
| `0x09` | FIND_VEHICLE | PACK | `@[9..11]` |
| `0x0A` | SEAT_VEN | PACK | `@[9]` |
| `0x0B` | QUERY_CERTIFIVCATE | PACK | typo: CERTIFICATE |
| `0x0C` | WRITE_CONFIG_CODE | DEFAULT | |
| `0x0D` | DIGITAL_KEY_CONTROL | DEFAULT | |
| `0x0E` | ACTION_TEST | PACK | |
| `0x0F` | AIR_CONDITION_CTRL | PACK | |
| `0x10` | AUTOAIR_TIMELY | DEFAULT | |
| `0x11` | TRUNK_DOOR | PACK | |
| `0x12` | GET_ECU_CONF_CODE | PACK | |
| `0x13` | VEHICLE_EXAM | DEFAULT | |
| `0x14` | LOCK | DEFAULT | не путать с Monitor OPEN/CLOSE |
| `0x15` | LIGHT_SHOW_MODEL | PACK | |
| `0x16` | WINDOW_ALL | PACK | |
| `0x17` | ELE_FENCE | PACK | |
| `0x18` | DOWNLOAD_CERTIFICATE | PACK | |
| `0x19` | QUERY_ECUINFO | PACK | |
| `0x1A` | AIR_CONDITION | PACK | |
| `0x1B` | KEY_UPDATE | PACK | |
| `0x1C` | SEAT | DEFAULT | |
| `0x1D` | STERILIZE | PACK | |
| `0x1E` | WRITE_VIN | PACK | `@[9]` |
| `0x1F` | GET_CAN_STREAM | DEFAULT | |
| `0x20` | ENGINE | DEFAULT | + `IsValid=false` |
| `0x21` | ROOF_WINDOW | DEFAULT | + `IsValid=false` |
| `0x22` | RESET_ECU | DEFAULT | + `IsValid=false` |
| `0x23` | GREENCABIN_AUTO | DEFAULT | + `IsValid=false` |
| `0x24` | AIR_PURIFIER | DEFAULT | + `IsValid=false` |
| `0x25` | AUTO_AIR_CONDITION_CTRL | DEFAULT | + `IsValid=false` |
| `0x26` | REPID_COOLING | DEFAULT | typo RAPID; + `IsValid=false` |
| `0x27` | MANUALAIR_TIMELY | DEFAULT | + `IsValid=false` |
| `0x28` | REMOTE_DIAG | DEFAULT | + `IsValid=false` |
| `0x29` | REPID_HEATING | DEFAULT | + `IsValid=false` |
| `0x2A` | CHARGE_RESERVE | DEFAULT | + `IsValid=false` |
| `0x2B` | POWER_PHEV | DEFAULT | + `IsValid=false` |
| `0x2C` | AIR_CONDITION_CTRL_MODE | DEFAULT | + `IsValid=false` |
| `0x2D` | STEERING_WHEEL_HEATING | DEFAULT | + `IsValid=false` |
| `0x2E` | HU_AWAKEN | DEFAULT | + `IsValid=false` |
| `0x2F` | GREENCABIN_MANUAL | DEFAULT | + `IsValid=false` |
| `0x32…0x3A` | *(без имени)* | PACK | `0x37`/`0x39` — отдельные handlers |
| `0x64`/`0x65`/`0x67` | *(без имени)* | PACK | `0x66` — DEFAULT |

**Коррекция 02.12.2026 (наш образ `JX65_CL`/AP_NEOWAY, md5 `bbd6bd28…`, и `JX65_N725`):** колонка
«Имя (proto)» выше — из protobuf-таблицы **третьей прошивки** (tbox_bot). В нашем образе имена
`RemoteControlCmdType` привязаны к числам **иначе и совпадают с VP-типами**: `case 0x0` читает
`EngineParameter`, **`case 0x2` читает `LockParameter`** (`cmd+0x1c` → байт `[0x10]` → `frame[1]`),
`0x3`/`0x39` — общий handler, `0x1a`/`0x1b` — AutoAir/Scene booking. Веток `0x14`/`0x20` в
`recv_cmd_vctrl` **нет вообще** (DEFAULT = `return`). PACK в нашем образе: `0x0–0x9, 0xa, 0xb, 0xe,
0xf, 0x11, 0x12, 0x15–0x1b, 0x32–0x36, 0x38, 0x39, 0x3a`; `IsValid` = `0x00…0x1F, 0x32…0x3B,
0x64…0x67, 200…201`. Детали и как TSP-команда доходит до MCU —
[TBOX_REMOTE_CONTROL_RU.md](TBOX_REMOTE_CONTROL_RU.md) §3.3.

**MCU firmware (`TBOX_VP.bin`, 1 MiB):** образ VP на **RH850F1K** (`R7F7015813`),
стек `Core_V3_0_10` / JX65 (`CanFD/rscan`, CanTp, Dcm). Копия:
`ydsdata/bakup/TBOX_VP.bin` (= `D:\Tools\1\Dashing\CAN\TBOX_VP.bin`).

**VPswitch идёт по СВОИМ типам**, не по `RemoteControlCmdType`: `0x00` ENGINE,
`0x02` LOCK, `0x03` FIND, `0x04` WINDOWS, `0x05` ROOF/DWM, `0x06` SEAT, `0x0A` PUR,
`0x18`/`0x1A`/`0x1B` SCENE, `0x32` STEERING, `0x34` STERILIZE, `0x35`/`0x36` REPID,
`0x38`/`0x39`/`0x3A` windows-all. EXEC — `FUN_0009dfc6` (JT `@0x9e008`, 59 веток),
CHECK — `FUN_0009ec5c` (JT `@0x9ec98`), RESULT — `FUN_0009fbde` (JT `@0x9fc3e`),
state machine — `FUN_000a054c` (JT `@0xa0580`, 9 состояний). Полный разбор:
[TBOX_REMOTE_CONTROL_RU.md](TBOX_REMOTE_CONTROL_RU.md).

| VP type | MCU handler | Com/DID | Наблюдение |
|---------|-------------|---------|------------|
| `0x00` ENGINE | active | **`0x189`** ← `1` ON / `2` OFF | `[1]==1` → ON; иначе OFF; CHECK ждёт `0x33` |
| `0x02` LOCK | **active** | **`0x183`** ← `1` unlock / `2` lock + `0x18b` ← `~v` | `[1]`: `1`=unlock, `0`=lock; CHECK ждёт `0xe6` |
| `0x02` FRONT_LIGHT (APP) | active | **`0x183`** → IPdu **`0x39`** → CAN **`0x315`** bits `[10:11]`; param`1`→val`1`, param`0`→val`2` | тот же DID, что и LOCK (в VP `0x02` = LOCK) |
| `0x03` FIND | active | `0x187` ← 1 | |
| `0x04` WINDOWS | active | `0x180/0x181/0x184/0x185` | |
| `0x05` ROOF/DWM | active | `0x182` | |
| `0x06` SEAT | active | `0x186` | |
| `0x0A` PUR/FAN | active | `0x18e` | |
| `0x1B` SCENE | active | `0x1c1` | |
| `0x32` STEERING | active | `0x1bb/0x1bc` → `0x1c2` | |
| `0x34` STERILIZE | active | `0x1be` | |
| `0x35`/`0x36` REPID | active | `0x191`/`0x194` | |
| APP `0x14` LOCK / `0x20` ENGINE (tbox_bot) | **нет такой ветки** | — | в нашем APP таких case нет (DEFAULT, `return`); в нашем образе TSP `0x02` = LOCK = VP `0x02` (см. коррекцию выше) |

Условия VP перед EXEC: CAN NM wakeup → напряжение (`FUN_0009db92`) → **Remote Mode**
(`FUN_0009dbda`, DID `0x220` ∈ {1,2} в образе машины `21DA…`; иначе `CTRL_NOREMOTEMODE` `0x6f`) → keystate.
**Вывод:** для LOCK/ENGINE ГУ должен слать CRT `0x26` **напрямую** с VP-типами
(`[0]=0x02`/`0x00`, `[1]=1/0`), минуя APP jump table (`recv_cmd_vctrl`).

### Тип `0x02` → Com `0x183` / CAN `0x315` — это **LOCK**, не FRONT_LIGHT

В `TBOX_VP.bin` нет ASCII-имён `Com_Tx_*` (символы сострижены). Привязка по
дескриптору сигнала и таблице IPdu:

| Поле | Значение | Где в образе |
|------|----------|--------------|
| VP type | **`0x02`** = LOCK (RESULT-ветка `0x386` = `"[BLE][VCTL] lock ctrl success"`) | EXEC case `0x26c` (`@0x9e274`) |
| ComSignalId | **`0x183`** | `MOVEA 0x183` в EXEC; record `@0x6d640`; ptr table `@0x71a48[0x183]`→`@0x6d648` |
| ComIPduHandleId | **`0x39`** | поле record+0 |
| Bit layout | start **10**, end **11**, len **2** | record+8…+12 |
| CAN ID / DLC | **`0x315`**, DLC **8** | Com IPdu table `@0x6307c` entry `[0x39]` (+28 = CanId) |
| Values | байт 9 = 1 → **`0x183←1`**, байт 9 = 0 → **`0x183←2`** (10.12.2026 это открыло замки); затем `0x18b ← ~v` | EXEC читает байт 9 |

**Внимание:** в protobuf-таблице третьей прошивки (tbox_bot) `0x02` = `FRONT_LIGHT`, но в **нашем**
образе APP `case 0x2` читает `LockParameter`, а VP трактует тип `0x02` как **LOCK** — TSP и VP здесь
согласованы. Исторические Monitor `ACTION_OPEN`/`ACTION_CLOSE` (`frame[9]=1`/`0`) реально управляют
**центральным замком** (unlock/lock), а не светом. VP сравнивает байт 9 (`0xfebf6789`). Пока параметр лежал в байте 1, байт 9 был 0 и обе команды писали DID `0x183=2`. CHECK ждёт DID `0xe6`.

Соседи того же IPdu `0x39` / CAN `0x315` (другие VCTL Com ids): `0x181…0x18b`
(биты 3…63). IPdu `0x38` → CAN `0x301` (только `0x180`); `0x3A` → CAN `0x320`.

BLE-путь: `FUN_0009cae8` (`[APP]recv BleVctrlCmd:%d`) remap 1→`[0]=2,[9]=0` (unlock),
2→`[0]=2,[9]=1` (lock), 3→`[0]=0,[9]=1` (engine on), 4→`[0]=0,[9]=0` (off), 5→`03`, 7/8→`04`,
9/10→`05`, 11/12→`08`, 21→`35`, 22→`36`; `DAT_febf6822 = 2` (source = BLE), далее тот же ring и
state machine, тот же шлюз DID `0x220`. Ключи/numlist для BLE-модуля: APP → VP по CRT `0x2A`
(`app_ap_to_vp`), VP → MCU `0x46`/`0x0c` — [TBOX_REMOTE_CONTROL_RU.md](TBOX_REMOTE_CONTROL_RU.md) §3.4.
Предварительный разбор CRT `0x15`/`0x16` — в `D:\Tools\1\Dashing\CAN\`;
старый `TBOX_VP_bin_analysis.md` ошибочно считал образ «дампом».

---

## Команды (основные)

Ответ обычно имеет CMD = запрос **| 0x80**.

| CMD | Направление | Смысл |
|-----|-------------|--------|
| `0x01` | → / ← | VERSION |
| `0x02` | → | SUSPEND процесса |
| `0x03` | → | RESUME |
| `0x04` | → | STOP |
| `0x05` | → LOC | Подписка на GPS |
| `0x07` | → MDC | Опрос состояния сети → ответ `0x87` |
| `0x0E` | → MDC | AT-туннель → ответ `0x8E` |
| `0x10` | → MDC | Управление APN |
| `0x11` | → MDC | Запрос состояния APN → `0x91` |
| `0x15` | → CRT | Запрос CAN-кадра → `0x95` |
| `0x2B` | → CRT | Перезагрузка TBox |

---

## Жизненный цикл связи

### Старт службы

1. Загрузка поездок и настроек с диска.
2. `connectTboxClient()` — создание `TBoxClient`, `initialize()`.
3. Фоновые задачи: опрос сети (5 с), APN (10 с), проверка связи, watchdog переподключения, периодика 1 с.
4. `startDataListener()` — учёт поездок, топлива, моторных часов (использует CAN из TBox и отдельно mbCAN/VHAL).

### Подключение (два уровня)

1. **Библиотека:** `onConnectionChanged(connected)` — мост tbox-proxy поднят/упал.
2. **Приложение:** `TboxRepository.tboxConnected` — `true` после первого валидного пакета; `false` при обрыве или **3 подряд** проверках без пакетов дольше `netUpdateTime × 2` (~10 с по умолчанию).

Пока сессия «connected», периодика раз в **5 с** шлёт **SWD VERSION** (UDP keep-alive). Ответ любого модуля обновляет `lastPacketAtMs`; SWD выбран потому, что обычно не останавливается (в отличие от APP/MDC). Это особенно важно, когда опрос MDC net/APN выключен (источник модема Wi‑Fi HTTP) и нет потока LOC/CAN.

### Переподключение

`startTboxClientReconnectWatchdog()`: интервалы **60 → 120 → 600 → 600** с, с **60 с** grace после старта службы.

### Режим «Не подключаться к TBox» (`no_tbox_connect`)

Настройка в DataStore (`SettingsManager.noTboxConnectFlow`, по умолчанию **выкл.**). При **вкл.**:

- служба **не** вызывает `connectTboxClient` / reconnect watchdog / опрос сети и APN / check connection / CRT `get_can_frame`; mid-session переключение — `disconnectTboxClient`;
- вкладки AT / CAN / Данные авто отключаются и блокируются в меню; вкладка **Модем** включается (Wi‑Fi модем без TBox); источник гео **TBox** недоступен (при включении режима, если был TBox — принудительно **Android**); источник модема **TBox** недоступен (если был TBox — принудительно **Wi‑Fi модем**);
- в пикере плиток скрыты типы, которые работают только через UDP/CDR (напряжение, точная скорость, КПП, netWidget*, restartTbox и др. — см. `WidgetsRepository.requiresTboxConnection`); уже добавленные плитки не удаляются;
- для новых/вставленных/импортированных из темы eligible-плиток по умолчанию включается **«Работа через CAN»** (`useMbCanVhal`);
- подвал меню не показывает статус TBox и версию tbox-proxy; рамки «TBox отключён» на панелях не рисуются; FG-уведомление нейтральное;
- вкладка **«Информация»** не показывает блок «Информация TBox» (подключение, подтверждения команд, версии, VIN, «Запросить информацию», «Ошибки блоков»); в **«Настройки» → «Автомобиль»** скрыт блок «Настройки предотвращения перезагрузки»;
- `TboxBroadcastSender` по-прежнему может слать `connected=false` и пустые CDR-extras — это ожидаемо.

При **выкл.** восстанавливаются connect/proxy и типы в пикере; вкладки меню сами не включаются; `useMbCanVhal` не сбрасывается. При флаге выкл. поведение связи — как до этой настройки.

### При установлении связи (`onTboxConnected(true)`)

По настройкам автоматически могут выполняться: SUSPEND/STOP для APP/MDC/SWD/LOC, `swdPreventRestart`, подписка CAN (`crtGetCanFrame`), подписка LOC, запрос версий модулей.

---

## Поток данных

### Исходящие

```
Intent / периодика → sendTboxMessage(tid, sid=SELF, cmd, payload)
  → fillHeader + xorSum → tBoxClient.sendRawMessage (mutex, timeout 1 с)
```

### Входящие

```
onDataReceived → поток tbox-packet-processor → responseWork(packet)
  → ans* по TID/CMD → TboxRepository.update* → ViewModels → UI
```

### CAN из TBox

Ответ CRT `0x95` (`ansCRTCanFrame`) → сырой blob CAN → `CanFramesProcess.process()` → `CanDataRepository` (скорость, RPM, топливо %, шины и т.д.).

Декодирование **включено** только если в настройках включено **«Получать данные CAN»** (`getCanFrame`). Отфильтрованный % и калиброванные литры — дополнительный gate по **активной поездке** (см. [fuel-refuels-calibration.md](fuel-refuels-calibration.md)).

### GPS

`ansLOCValues` — payload после 6-байтного заголовка. Формат зависит от прошивки LOC:

| Формат | Как распознать | Декод |
|--------|----------------|--------|
| **Бинарный** (классика) | не начинается с `$` | ~39 байт LE: статус, UTC, lat/lon/alt, спутники, скорость, курс (`LocPayloadParser.parseBinary`) |
| **NMEA** (часть версий TBox) | тело начинается с `$GNRMC` / `$GNGGA` / … | разбор ASCII-предложений целиком, без обрезки до 39 байт (`LocPayloadParser.parseNmea`) |

Раньше всегда брался срез `[6, 45)` и читался как бинарный — на NMEA-прошивках строка «Сырые данные» обрезалась, а координаты получались мусором. Флаг `isLocValuesTrue` по-прежнему может сверять скорость GPS со скоростью CAN.

### Модем

- Периодический `MDC 0x07` каждые **5 с**; после 2 пропусков — сброс `netState`.
- APN — каждые **10 с** при регистрации в домашней/роуминговой сети.

### Облачный канал TBox (TSP) — частная APN, не VPN (02.12.2026)

Серверы телематики Chery/Jetour (TSP) адресуются приватными `10.2.x.x`: в конфиге
`/ydsdata/appdata/yds_app_stm.conf` вписан `10.2.3.100`, фактически APP берёт адрес из DID
(`[APP][STM]re_tspIp:tsp1:10.2.14.152`, машинный `app_info.log.2`, 19.11.2025) и подключается
к MQTT `MQ_TSP mosquitto_connect_async res=0 ip=10.2.14.152 port=9001`. Это **не VPN-туннель**:
на TBox нет ни `tun`/`ppp`/`wg`-интерфейса, ни соответствующих процессов — только модемные
`ccinet0…7` (ASR1803, в машинных логах — `rmnet_data0/1`). Модем держит **два PDP-контекста**,
оба с адресами из `10.x`, выданными оператором: `rmnet_data0` `10.59.197.136` (gw `10.59.197.137`,
«APN1») и `rmnet_data1` `10.50.197.222` (gw `10.50.197.221`, «APN2»), DNS `85.249.22.248`
(`arm_debug.log`, 12.11.2025). Т.е. SIM TBox — корпоративная с **частной APN** (Carrier Private
Network): пакеты к TSP уходят в сеть оператора и доходят до `10.2.x.x` только изнутри неё;
из интернета эти адреса недоступны, и с ГУ/ПК до них пути нет. APN по умолчанию на модуле —
`cmnet` (`/etc/config/wan_default`, `auto_apn 1`), плюс профили `ims` и `chl_agent`; на стенде
(без SIM) все `ccinet` `down`, маршрут только `192.168.225.0/24 dev br-lan`. Почему
профиль eSIM на модуль не записывается — следующий раздел.

### SIM модуля: USIM, не eSIM (живой блок, 12.12.2026)

Проверено оболочкой root на TBox, открытой через ГУ (раздел «Оболочка TBox с ПК через ГУ»).

Модем — одна обычная USIM. В ядре поток `usim0`, драйвер платформы `usim1`. В работающем
`/ydsapp/run/mdc` строк `euicc`, `esim` и `SM-DP` нет (`grep -a -c` дал 0). Программы,
которая принимает QR-профиль оператора, на блоке нет. Слот `sim[1]` модем не читает
(`N720 get sim[1] info failed`). Порт `/dev/citty0` занят (`Resource temporarily unavailable`).
`/dev/ttymodem0` открывается, на `AT+CPIN?`, `AT+CIMI` и `AT+CCID` ответа не было.

Точки, которые `mdc` записывает в модем (`mdc_apn_set_n720`, 19.11.2025): профиль 1
`CMIOT`, профиль 7 `CMIOTQRSYC.AH`. Новый профиль оператора по QR на этот модуль
записать нельзя: чип в прошивке виден как USIM, не как eUICC.

---

## UI и внешние подписчики

| Путь | Описание |
|------|----------|
| **ViewModels** | Читают `TboxRepository` StateFlow |
| **Intent → Service** | AT, модем, перезагрузка TBox, SUSPEND/STOP, `ACTION_GET_INFO` |
| **`TboxBroadcastSender`** | Рассылка выбранных значений сторонним приложениям через `TBoxBroadcastReceiver` |

Индикатор TBox на плитках: зелёный / жёлтый / красный по `tboxConnected` и состоянию службы (см. [PANELS_AND_WIDGETS_RU.md](PANELS_AND_WIDGETS_RU.md)).

---

## Два источника CAN

Данные с машины могут приходить **двумя независимыми путями**:

| Источник | Транспорт | Типичные поля |
|----------|-----------|---------------|
| **TBox CRT** | UDP → `CanFramesProcess` | Скорость, RPM, топливо %, одометр, давление шин, температура снаружи |
| **ГУ mbCAN / VHAL** | Локальный API ГУ | Климат, сиденья, режим вождения, громкость, опционально RPM/скорость/температура (`useMbCanVhal`) |

Виджеты по умолчанию берут телеметрию с **TBox CAN**. Для части виджетов в «Дополнительно» можно включить **«Использовать mbCAN/VHAL»** — тогда данные идут через `UniversalCanRepository`.

---

## Связанные файлы (для разработчика)

| Область | Файлы |
|---------|--------|
| Служба и протокол | `BackgroundService.kt`, `TboxProtocol.kt` |
| Состояние | `TboxRepository.kt`, `CanDataRepository.kt` |
| Декод CAN | `utils/CanFramesProcess.kt` |
| Формулы raw→физ. | [RAW_VALUE_FORMULAS_RU.md](RAW_VALUE_FORMULAS_RU.md) |
| Зависимость | `gradle/libs.versions.toml` → `tboxProxy`, `tbox-proxy` (сейчас форк `volgunov-ad`) |
| Broadcast | `TboxBroadcastSender.kt`, `TBoxBroadcastReceiver.kt` |
| Boot | `BootCompleteReceiver.kt` |

---

## См. также

- [USER_GUIDE_RU.md](USER_GUIDE_RU.md) — интерфейс и предотвращение лишних перезагрузок TBox
- [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md) — mbCAN и VHAL на ГУ
- [RAW_VALUE_FORMULAS_RU.md](RAW_VALUE_FORMULAS_RU.md) — формулы пересчёта сырых значений
- [PANELS_AND_WIDGETS_RU.md](PANELS_AND_WIDGETS_RU.md) — плитки и источники данных
- [Trips.md](Trips.md) — поездки и учёт топлива по CAN TBox
