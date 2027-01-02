== TBox Monitor для Jetour Dashing

Приложение для головного устройства (ГУ) Jetour Dashing: мониторинг TBox, CAN и геопозиции, плитки на главном экране и в плавающих окнах, учёт поездок и топлива, климат/багажник/зеркала через mbCAN или VHAL, темы оформления, управление служебными процессами блока TBox.

**Текущая версия:** 1.2.1 (`ru` / `en` flavor).

== Основные возможности

* **TBox и сеть:** модем, SIM, APN, CSQ, перезапуск модема, перезагрузка TBox/ГУ, команды SUSPEND/STOP для APP/SWD/MDC/LOC, снижение лишних перезагрузок по таблице HW.
* **Данные с машины:** CAN (скорость, RPM, топливо, одометр, давление/температура шин и др.), геопозиция TBox; обмен через **tbox-proxy** (UDP).
* **CAN головного устройства:** **mbCAN** (Android 9) и **VHAL** (Android 10) — климат HVAC, сиденья/стёкла, багажник, зеркала, режимы вождения, настройки автомобиля.
* **Интерфейс:** вкладки «Модем», «Данные авто», «Геопозиция», «Поездки», **«Заправки»**, **«Автоматизации»**, **«Темы»**, «Плитки», настройки; **главный экран** с панелями и обоями; **плавающие панели** поверх других приложений; настраиваемый вид плиток (выравнивание, вес шрифта, зазор сетки).
* **Автоматизации:** свои правила «если случилось — сделать» (машина, время, место, приложение, Wi‑Fi) без открытого экрана приложения.
* **Поездки:** автоматический старт/стоп по RPM, split time, parking/moving/idle, расход и заправки по калиброванному уровню топлива, виджеты (полный / упрощённый / настраиваемый / мини), экспорт.
* **Топливо:** журнал заправок, цены с сети, калибровка нелинейности датчика по чекам, отфильтрованный % и калибровка с CAN **только в активной поездке**.
* **Темы:** экспорт/импорт `.tboxtheme`, темы по режиму вождения, обои light/dark по страницам.
* **Прочее:** музыкальный виджет, ярлыки и HTTP-запросы, App Widget, OTA-обновления, резервная копия JSON, журнал/AT/CAN в экспертном режиме.

== Плавающие панели

Несколько независимых панелей: сетка плиток, размер и позиция в пикселях, фон, индикатор TBox, порядок наложения, опционально скрытие при выбранных приложениях. Редактирование: **долгое нажатие** — режим перемещения/размера; **короткий тап** по ячейке в edit mode — назначение плитки (диалог в главном окне).

== Разрешения

* Отображение поверх других окон — плавающие панели.
* Хранилище — экспорт JSON, логов, файлов поездок.
* Геолокация — данные TBox и связанные плитки.
* Уведомления — музыкальный виджет.
* Статистика использования (по запросу) — скрытие панелей для выбранных приложений.
* **Изменение системных настроек** + ADB `WRITE_SECURE_SETTINGS` — виджеты **«Тема день/ночь»** и **«Регулировка зеркал»** (см. ниже).

### Виджеты «Тема день/ночь» и «Регулировка зеркал»

Эти плитки пишут штатные ключи головного устройства. После установки APK:

1. В настройках Android включите для **TBox Monitor** доступ к **изменению системных настроек**.
2. Выполните команду ADB:

```
adb shell pm grant vad.dashing.tbox android.permission.WRITE_SECURE_SETTINGS
```

== Хранение

Настройки — DataStore; поездки, заправки, моторные часы и др. — отдельное хранилище приложения. Лимиты: **31** поездка, **30** заправок, **25** избранных поездок.

== Варианты сборки по языку

* `ru` — русская сборка  
* `en` — английская сборка  

Примеры команд:

```
./gradlew :app:assembleRuDebug
./gradlew :app:assembleRuRelease
./gradlew :app:assembleEnDebug
./gradlew :app:assembleEnRelease
```

Debug и release подписываются `keystore/debug.keystore` из репозитория — облачная сборка ставится поверх уже установленного приложения.

Имя APK: `tbox-monitor-<версия>-<ru|en>-<debug|release>.apk`. У остальных приложений префикса `tbox-` в имени файла нет (`store-…`, `camd-…`, `mqtt-…`). У каждого свой `Changelog.dm`. Проверка: `python tools/check_app_versions.py --base origin/preRelease` (журнал совпадает с `versionName`, `versionCode` не ниже, чем в `preRelease`, и вырос при новой `versionName`). Её же запускает workflow «App versions» на PR в `preRelease`/`master`. Сборка одного приложения в папку вне репозитория: `python tools/build_app_release.py --module <имя> --output-dir <папка>`.

=== APK из GitHub Actions

Workflow [Build APK](.github/workflows/build-apk.yml):

* **push в `preRelease`** — собирает Monitor `ruDebug` и кладёт APK в Artifacts;
* **Actions → Build APK → Run workflow** — вручную выбрать модуль, для Monitor и Store ещё `ru`/`en`, и `debug`/`release`.

Скачать: вкладка **Actions** → нужный run → блок **Artifacts** → `tbox-monitor-ru-debug-<sha>` (для других модулей имя без `tbox-`, хранение 30 дней).

=== Прошивка компаньона (ESP32-S3) из GitHub Actions

Workflow [Build Companion Firmware](.github/workflows/build-companion-firmware.yml):

* **push в `preRelease`**, если менялось `firmware/esp32-companion/**` — собирает прошивку автоматически;
* **Actions → Build Companion Firmware → Run workflow** — ручной запуск в любой момент.

Скачать: **Actions** → run → Artifacts → `esp32-companion-<sha>` (30 дней). Внутри:

* `esp32_companion.bin` — app image для **OTA с ГУ** (вкладка «Компаньон»);
* `bootloader.bin`, `partition-table.bin`, `ota_data_initial.bin` — для первой прошивки по UART.

Пошагово с ПК (UART / CDC OTA): [docs/ESP32_COMPANION_FLASH_PC_RU.md](docs/ESP32_COMPANION_FLASH_PC_RU.md).

== Документация

| Файл | Содержание |
|------|------------|
| [docs/USER_GUIDE_RU.md](docs/USER_GUIDE_RU.md) / [PDF](docs/USER_GUIDE_RU.pdf) | Руководство пользователя (единый документ: интерфейс, панели, шаги) |
| [docs/WIDGETS_CATALOG_RU.md](docs/WIDGETS_CATALOG_RU.md) | Полный список плиток TBox Monitor |
| [docs/ADB_TBOX_MONITOR_RU.md](docs/ADB_TBOX_MONITOR_RU.md) | Вкладка ADB: локальный TCP, USB к TBox, logcat, скрипты, `pm hide` |
| [docs/STOCK_APPS_USER_RU.md](docs/STOCK_APPS_USER_RU.md) | Штатные приложения A9 и A10: зачем нужны и что можно скрыть |
| [docs/HU_FIRMWARE_ROLLBACK_RU.md](docs/HU_FIRMWARE_ROLLBACK_RU.md) | Старая прошивка ГУ поверх новой: MCU Android 9, система Android 9 и пакет Android 10 |
| [docs/DOWNLOAD_AND_STORE_RU.md](docs/DOWNLOAD_AND_STORE_RU.md) | Где скачать TBox Monitor и как впервые поставить Dashing Store |
| [docs/APPS_ECOSYSTEM_RU.md](docs/APPS_ECOSYSTEM_RU.md) | Программы экосистемы: зачем нужны, на каком Android и откуда скачать |
| [docs/ESP32_COMPANION_FLASH_PC_RU.md](docs/ESP32_COMPANION_FLASH_PC_RU.md) | Прошивка компаньона ESP32-S3 с компьютера |
| [docs/ESP32_COMPANION_WIRING_RU.md](docs/ESP32_COMPANION_WIRING_RU.md) | Схема подключений устройств компаньона (GNSS, компас, CAN, GPIO) |
| [docs/TBOX_PROXY_RU.md](docs/TBOX_PROXY_RU.md) | Обмен с TBox по UDP через tbox-proxy; оболочка через ADB ГУ; USIM, eSIM нет |
| [docs/TBOX_VP_FIRMWARE_RU.md](docs/TBOX_VP_FIRMWARE_RU.md) | Прошивка VP: образы, почему flash не читается, прямой UART DAS на COM21 |
| [docs/TBOX_VCTRL_CAN_BUSES_RU.md](docs/TBOX_VCTRL_CAN_BUSES_RU.md) | VCTRL: какой CAN-ID и на какую из трёх шин TBox уходит каждая команда |
| [docs/TBOX_FOTA_MQTT_RU.md](docs/TBOX_FOTA_MQTT_RU.md) | Как TBox качает прошивки: MQTT Chery `foat-emq`, protobuf `OTA.MsgTop`, curl и `ldr` |
| [docs/CAN_BACKENDS_RU.md](docs/CAN_BACKENDS_RU.md) | mbCAN (Android 9) и VHAL (Android 10), `UniversalCanRepository` |
| [docs/RAW_VALUE_FORMULAS_RU.md](docs/RAW_VALUE_FORMULAS_RU.md) | Формулы пересчёта сырых значений TBox / mbCAN / VHAL |
| [docs/PANELS_AND_WIDGETS_RU.md](docs/PANELS_AND_WIDGETS_RU.md) | Плитки: вкладка «Плитки», главный экран, плавающие панели, новый виджет |
| [docs/OBD_ELM327_RU.md](docs/OBD_ELM327_RU.md) | Bluetooth ELM327: Mode 01 виджет, Mode 03 DTC во вкладке |
| [docs/JETOUR_UDS_DASHING_RU.md](docs/JETOUR_UDS_DASHING_RU.md) | UDS Dashing: все блоки, DID, live-параметры и сервисные действия |
| [docs/AUTOMATIONS_RU.md](docs/AUTOMATIONS_RU.md) | Пользовательские автоматизации: триггеры, условия, действия и CAN-безопасность |
| [docs/EXTERNAL_API_RU.md](docs/EXTERNAL_API_RU.md) | Внешний HTTP API: контракт (LAN, pairing, signals/invoke/RunNow) |
| [docs/EXTERNAL_API_USER_GUIDE_RU.md](docs/EXTERNAL_API_USER_GUIDE_RU.md) | Инструкция API: включение, ручной токен, curl / телефон / Tasker |
| [docs/VOICE_APK_RU.md](docs/VOICE_APK_RU.md) | План Voice APK: STT/TTS/NLU, этапы MVP |
| [docs/MQTT_APK_RU.md](docs/MQTT_APK_RU.md) | TBox MQTT (`:mqtt`): брокер, каталог API, Home Assistant discovery |
| [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) §6.8 | «Расширение /data» (`:dataresize`): перенос `userdata` в свободный хвост eMMC на A10 |
| [tools/hu_rescue/ИНСТРУКЦИЯ.md](tools/hu_rescue/ИНСТРУКЦИЯ.md) | Восстановление ГУ A10 через отладочный UART (`tools/hu_rescue/`: диагностика, Wi-Fi/ADB, откат/ремонт GPT, fastboot) |
| [docs/USB_AUDIO_A10_RU.md](docs/USB_AUDIO_A10_RU.md) | Звук через USB-карту на A10: хаб-обход бага ядра, защита eMMC, постоянное включение (`:usbaudio`) и временный bind в TBox Monitor |
| [docs/USB_MODEM_A10_RU.md](docs/USB_MODEM_A10_RU.md) | USB-модем ZTE на A10: один `eth1`, дубли сетей ConnectivityService, перезагрузка и маршрут модема |
| [docs/USB_AUDIO_A10_SIMPLE_RU.md](docs/USB_AUDIO_A10_SIMPLE_RU.md) | То же самое простыми словами: Блокнот + копировать/вставить, без диагностики |
| [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) §5.2 | «Файрвол ГУ» (`:fwunlock`): постоянный белый список сети для приложений на A10 (файрвол Adayo), рантайм-фикс в TBox Monitor — страховка |
| [docs/HEAD_UNITS_WIFI_BLUETOOTH_RU.md](docs/HEAD_UNITS_WIFI_BLUETOOTH_RU.md) | Проба 24.12.2026: Wi-Fi и Bluetooth из обычного приложения на A9 и A10, повторы с телефоном, контакты |
| [docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md](docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md) §7.8 | «AA/CarPlay окна ГУ» (`:winpatch`): постоянная установка/откат универсальных патченных AndroidAuto p6 и CarPlayView p6 (и встроенных стоковых резервов) на всех прошивках A10 |
| [docs/LAUNCHER_A9_APP_WINDOW_RU.md](docs/LAUNCHER_A9_APP_WINDOW_RU.md) | Штатный лаунчер A9: полный экран и окно приложений (`start_activity`), сетка карточек |
| [docs/CAMERAS_A9_RU.md](docs/CAMERAS_A9_RU.md) | Камеры A9: чистый кадр `ais_server`, XML-окна `qcarcam_test`, запрет сокета (только root) |
| [docs/CAMD_RU.md](docs/CAMD_RU.md) | Приложение «Камеры ГУ» (`:camd`): описание, план, что сделано и чего нет |
| [docs/DCL_CAMD_CAMERA_API_FOR_VENDOR_RU.md](docs/DCL_CAMD_CAMERA_API_FOR_VENDOR_RU.md) | API окон `camd` для вендора DCL: TCP `127.0.0.1:8770`, команды OPEN/CLOSE/AVM/STATUS |
| [docs/MB_DAEMON_USB_FLAGS_RU.md](docs/MB_DAEMON_USB_FLAGS_RU.md) | mb_daemon A9: флаги на флешке `mblog/wifiport` (ADB по сети) и `mblog/adbenable` (USB host→device), FTDI/CH340-адаптеры |
| [AGENTS.md](AGENTS.md) (`:camview`) | «Тест камер ГУ (Mengbo)» (`:camview`): тестовое приложение превью камер AVM/OMS/DMS через Mengbo SDK и `*_sharecamera` на A9 |
| [docs/Trips.md](docs/Trips.md) | Логика поездок: split, parking, перезапуск службы, топливо |
| [docs/Themes.md](docs/Themes.md) | Темы: `.tboxtheme`, кэш материализации, режимы вождения |
| [docs/fuel-refuels-calibration.md](docs/fuel-refuels-calibration.md) | Заправки, калибровка, пороги 4% / 0,3%, gate по активной поездке |
| [docs/BRANCHING.md](docs/BRANCHING.md) | Ветки `preRelease` / `master`, feature-ветки и релизный процесс |
| [Changelog.dm](Changelog.dm) | История версий TBox Monitor (0.12 … 1.2.1). У остальных приложений свой `Changelog.dm` |
| [AGENTS.md](AGENTS.md) | Сборка и окружение для разработки (Cursor Cloud) |

== Архитектура данных

| Подсистема | Документ |
|------------|----------|
| TBox, модем, GPS, CAN с блока | [docs/TBOX_PROXY_RU.md](docs/TBOX_PROXY_RU.md) |
| CAN головного устройства (климат, сиденья, режимы) | [docs/CAN_BACKENDS_RU.md](docs/CAN_BACKENDS_RU.md) |
| Панели и виджеты | [docs/PANELS_AND_WIDGETS_RU.md](docs/PANELS_AND_WIDGETS_RU.md) |
| Автоматизации | [docs/AUTOMATIONS_RU.md](docs/AUTOMATIONS_RU.md) |
| Внешний HTTP API (клиенты / голос / MQTT) | [docs/EXTERNAL_API_RU.md](docs/EXTERNAL_API_RU.md), [инструкция](docs/EXTERNAL_API_USER_GUIDE_RU.md), [MQTT](docs/MQTT_APK_RU.md) |

== Техническая документация по CAN backend
Подробное описание выбора режима `mbCAN`/`VHAL`, работы `UniversalCanRepository`, подключения и диагностики:
* [docs/CAN_BACKENDS_RU.md](docs/CAN_BACKENDS_RU.md)
