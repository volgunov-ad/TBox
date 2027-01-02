# mb_daemon на A9: флаги на флешке — ADB по сети (`wifiport`) и USB host→device (`adbenable`, UART-адаптеры)

Реверс штатного демона `mb_daemon` головного устройства A9 (Jetour Dashing, SM6150): он сам отслеживает USB-hotplug, при подключении флешки ищет в каталоге `mblog/` файлы-флаги и выполняет ветки «ADB по сети», «перевод USB-порта в режим device», «autorun-скрипт» и «выгрузка логов на флешку». Документ описывает подтверждённые строки бинарника, лог-свидетельства и практические рецепты. Root-примитив `autorun.sh` (через свойства) — отдельно в [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) §10; здесь — только события USB.

## 1. Бинарник и метод

- Рабочая копия: `D:\Dashing\sysui_test\usb_unlock\mb_daemon` (135 840 байт; выгрузка строк `mb_daemon.strings.txt` рядом). На живом ГУ процесс виден в logcat как `I/mb-daemon(  561)`.
- Исходные пути в строках: `vendor/menbgo/proprietary/mb_daemon/*.c` (опечатка «menbgo» вместо «mengbo» в дереве сборки): `main.c`, `adbenable.c`, `autorun.c`, `cmd.c`, `logger.c`, `utils.c`, `usb.c`, `files.c`, `fifos.c`, `board.c`, `board_i2c.c`, `sysinfo.c`.
- Ключи запуска (usage из `main.c`): `-f` — «unuse FTDI serial for changing USB HOST to DEVICE», `-F` — «use FTDI serial …, default» (по умолчанию детект UART-адаптера **включён**), `-H` — dump gpu/cpu/mem, `-v` — verbose.
- Лог-свидетельство hotplug: `D:\Dashing\Android9-mbCan\usb_autoplay_test2.txt:16154` —
  `09-18 23:36:02.734 I/mb-daemon(  561): [DBG]   detect usb storage plug in, and with wifiport flag ...`
  (подключалась флешка `idVendor=0418 idProduct=349c`; второй девайс из логов — `8401:2949`).
- В APK штатных приложений (`MB_CarSettings`, `MB_SystemSettings`, `MB_AIService`) строки `wifiport` нет — логика целиком в демоне; после строки детекта в logcat действий не видно (`setprop`/`ctl.start` в лог не попадают).

## 2. Как демон ищет флаги (files.c / usb.c)

1. Демон слушает USB-события и сверяет `idVendor`/`idProduct` из `/sys/bus/usb/devices/<dev>/…` (строки `hotplug: %s [%d] idProduct[%04x] idVendor[%04x]`, `find module %s idVendor=%s idProduct=%s`); класс `usb-storage` определяется через `/sys/class/scsi_host` → `<host>/proc_name`.
2. Смонтированный том ищется под `/mnt/media_rw` (строка `find usb storage %s is %s`).
3. Путь флага строится шаблоном **`%s/%s/mblog/%s`** = **`<том>/mblog/<имя флага>`**; каталог флагов — `<том>/mblog` (строка `The flag [%s] is invlaid` — для неизвестного имени файла в `mblog/`).
4. Имена флагов в таблице `files.c`: **`pull`**, **`wifiport`**; отдельно в `adbenable.c`/`autorun.c` — **`adbenable`** и **`autorun`** (сообщения `detect usb storage plug in, and with adbenable flag ...` / `… with autorun flag ...`).

То есть на флешке (FAT32/exFAT, NTFS — см. оговорку про keyguard/vold в [SYSTEMUI_A9_DISABLE_RU.md](SYSTEMUI_A9_DISABLE_RU.md)) создаётся каталог `mblog`, в него кладётся файл-флаг с именем ветки, флешка втыкается в USB-порт ГУ.

## 3. `wifiport` — ADB по сети с флешки

Подтверждённые строки ветки (непрерывный блок в бинарнике): `detect usb storage plug in, and with wifiport flag ...` → **`service.adb.tcp.port`** → **`stop adbd`** → **`start adbd`**.

- Демон выставляет `service.adb.tcp.port` и перезапускает `adbd` — стандартный механизм ADB-over-TCP. Литерала `5555` в бинарнике **нет**, поэтому значение порта демон берёт **из содержимого файла-флага** (инференс; проверено будет при первом применении: положить в файл `5555` и подключиться `adb connect <IP>:5555`).
- Тот же блок собирает дамп Wi-Fi-состояния в файл **`wlan1.txt`** (на том же томе): `echo ''`, `iw wlan1 info`, `ap passwd:` + `cat /data/misc/wifi/softap.conf | tail -c 8` (пароль собственной точки доступа ГУ), `ifconfig wlan1`, `ip neigh show` (клиенты AP), `ifconfig wlan0`. Удобно: IP ГУ для `adb connect` оказывается в том же файле.
- Состояние логгера при этом переключается строками `settings put global ro.mb.usblogger.state <N>` (значения `0`,`1`,`2`,`3`,`11` встречаются в разных ветках; `1/2/3` — прогресс выгрузки логов, `11/0` — ветка adbenable).

Рецепт (инференс на шаге содержимого файла):

```
<флешка>/mblog/wifiport   — файл, содержимое «5555»
→ вставить в USB ГУ → adb connect <IP из wlan1.txt или DHCP>:5555
```

## 4. `adbenable` — перевод USB-порта ГУ в режим device

Блок `adbenable.c` (подтверждённые строки): флаг `adbenable` → свойство **`persist.usb.adbenable`** (значения-строки `0` / `1` лежат рядом) → переключение режима контроллера записью в **`/sys/bus/platform/devices/a600000.ssusb/mode`**: `host` → **`peripheral`** (строка `device` используется в сообщении результата), с итогом `SUCCESS from [%s] switch to [%s] ...` / `FAILED from [%s] switch to [%s] !!!`. Для проекта `SSANG_YONG` вместо ssusb-ноды используется GPIO `/sys/class/gpio/gpio1278/value`, для остальных — `/sys/class/gpio/gpio97/value`.

Свойство — то же, которым управляет штатный FactoryMode: `USBSupport.enableADB` пишет `persist.usb.adbenable` = «1»/«0» (UI `USBFragment`/`MainViewModel`, `D:\Dashing\Android9-mbCan\FactoryMode\sources\com\mengbo\common\…`), т.е. флаг на флешке и сервисное меню делают одно и то же: перевести порт в device-режим, чтобы ГУ стало USB-устройством (ADB/fastboot на ПК).

Рецепт: `<флешка>/mblog/adbenable` → вставить в порт ГУ → порт уходит в `peripheral`, на ПК появляется ADB-гаджет. Обратно в host — либо убрать свойство (`persist.usb.adbenable=0` через FactoryMode/root), либо перезагрузка без флешки (инференс: поведение при извлечении флешки не проверялось).

Пользовательский порядок установки приложений после включения Wi-Fi ADB или USB ADB: [INSTALL_APPS_ADB_FLASH_RU.md](INSTALL_APPS_ADB_FLASH_RU.md).

## 5. USB-UART адаптеры: FTDI/CH340 как «ключ» device-режима

Ветка детекта последовательных адаптеров (`usb.c`/`adbenable.c`, включена по умолчанию — ключ `-F`):

| Адаптер | USB ID | Строки детекта | Узел |
|---|---|---|---|
| FTDI | `0403:6001` | `detect usb ftdi serial plug in ...` | `ttyFTDI` |
| CH340 | `1a86:7523` | `detect usb chd serial plug in ...` | `chd` → `ttyUSB` |

При детекте адаптера демон выполняет то же переключение «USB HOST to DEVICE» (см. usage `-f`/`-F` и строки `peripheral`/`device`): втыкание USB-UART брелока в порт ГУ само переводит порт в device-режим. Параллельно демон отдаёт serial-узел приложениям: `ls /dev | grep ttyUSB | wc -l`, `chown system:system /dev/ttyUSB%d`, `chmod 777 /dev/ttyUSB%d` — лог/утилиты могут читать адаптер из-под `system`.

Это объясняет пользовательские инструменты в `D:\Dashing\sysui_test\usb_unlock\` (`UnlockUsb.java/.class`, `autorun.sh`, `usbmount.apk`): раньше USB-unlock делался самодельным autorun-скриптом, тогда как прошивка имеет штатные входы — `mblog/adbenable` (флешка) или FTDI/CH340-адаптер.

## 6. `autorun` и `pull` — смежные ветки

- **`autorun`** (`autorun.c`): флаг `autorun`/файл `autorun.sh` (+ `autorun.txt`), запуск `sh %s %s` с логом времени (`run [%s] cost [%.3f] second`), свойства `vendor.autorun.usb.logfile` (флаг на флешке) и `vendor.autorun.sdcard.logfile` (флаг на `/sdcard`, файл `/sdcard/autorun.sh`); после выполнения `rm -f %s` и `delete [%s] & clear prop ...`. Побочный вход `detect sdcard autorun file & flag ...` — тот же канал, что описан в [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) §10.1 (DCL/rootsvc/`:camd` используют именно его).
- **`pull`** (рядом в `files.c` + logger): выгрузка логов на флешку — «Enter mblog dump thread», «First, double check usb storage flag», `tar -zhcf %s %s.tar.gz`, `mount --bind %s /sdcard/mb/logs`, `/sdcard/mb/logs`, прогресс через `settings put global ro.mb.usblogger.state 1/2/3`; непрерывные логи: `/data/local/logs/{mainlog,kernlog,hwlog}/…` (`mb_logger.txt`, `bootdmesg.txt`, `dmesg.txt`, `hwlog.txt`, скриншоты `/data/local/logs/screencap/…`), ротация `mv %s %s.%d` + tar.

## 7. Меры уверенности

| Факт | Статус |
|---|---|
| Путь флага `<том>/mblog/<имя>`, имена `pull`/`wifiport`/`adbenable`/`autorun` | подтверждено (строки бинарника + log 16154) |
| `wifiport` → `service.adb.tcp.port` + `stop/start adbd`, дамп `wlan1.txt` | подтверждено (строки) |
| Значение порта берётся из содержимого файла-флага | инференс (литерала порта в бинарнике нет) |
| `adbenable` → `persist.usb.adbenable` + ssusb `host`→`peripheral`, gpio97/gpio1278 (SSANG_YONG) | подтверждено (строки; связь с FactoryMode) |
| FTDI `0403:6001` / CH340 `1a86:7523` → USB→device + chown/chmod `/dev/ttyUSB*` | подтверждено (строки) |
| Поведение при извлечении флешки/адаптера (возврат в host) | не проверено |

Проверка на живом ГУ: флешка с `mblog/wifiport` (и отдельная — с `mblog/adbenable`), по логам `logcat | grep mb-daemon` и `adb connect`. Инструменты стенда: `tools/hu_perf/hu_mb_daemon_bench.ps1` (семантика autorun-канала, [HU_PERF_TESTS_RU.md](HU_PERF_TESTS_RU.md) §4).
