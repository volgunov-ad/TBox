# Радио штатных ГУ: управление из TBox Monitor (A9 Broadcast Radio / A10 IAdayoDAB)

Исследование штатного радио (FM/AM/DAB) на обеих прошивках Jetour Dashing — цель: добавить управление радио в виджет музыки TBox Monitor (как ранее Bluetooth).

Статус: **A10 — binder `IAdayoDAB`. A9 — Broadcast Radio HAL через привилегированный helper.** Штатный плеер `com.wt.multimedia.local` на машине сам вызывает `RadioManager`/`RadioTuner` (`Tuning to ProgramSelector… 100000`). `com.tinnove.radioservice` на той же машине падает при старте (`WtAudio` / incorrect binder interface) и после двух падений уходит в 30-минутный backoff. TBox не может открыть HAL напрямую: `ACCESS_BROADCAST_RADIO` = `signature|privileged`. Helper `A9RadioHalMain` стартует от root (rootsvc) или shell (ADB) и слушает `127.0.0.1:8771`. mbCAN 154–161 и `canRadioSet` остаются заводским/MCU TX-контуром. Стенд A9 (`192.168.1.128`) — урезанная ГУ с mock HAL; car-проверка — только на машине.

Связанные доки: [STOCK_APPS_ANDROID9_MBCAN_RU.md](STOCK_APPS_ANDROID9_MBCAN_RU.md), [STOCK_APPS_ANDROID10_VHAL_RU.md](STOCK_APPS_ANDROID10_VHAL_RU.md), [MBCAN_VHAL_PARAMETERS_RU.md](MBCAN_VHAL_PARAMETERS_RU.md), [MBCAN_JNI_THREADING_RU.md](MBCAN_JNI_THREADING_RU.md).

## Кратко

| | A10 (VHAL, Adayo) | A9 (Mengbo/TINNOVE) |
|---|---|---|
| Основной API | Binder `IAdayoDAB` (`com.adayo.service.AdayoDABService`) | helper `A9RadioHalMain`: `RadioManager.openTuner`, `tune` / `scan` / `setMute` |
| Fallback | Broadcast `action.adayo.app.media.control` (только prev/next, только когда радио — активный источник) | localhost ADB `app_process`, если rootsvc нет |
| Состояние (частота и т.п.) | `getCurFreq()` / `getBand()` / `getPSName()` / `isPlaying()` | `ProgramInfo` channel (кГц), band, `getMute()`, RDS PS |
| MediaSession | нет (grep по MediaService — 0) | нет |
| Декларации API в исходниках | `D:\Dashing\Android10-VHAL\MediaService\sources\com\adayo\project\aidl\IAdayoDAB.java` | `app/src/main/java/vad/dashing/tbox/radio/A9RadioHalMain.java`; `android.hardware.radio` в публичном SDK нет, компиляция через `app/radio-stubs/` |

Виджет музыки TBox (`MediaControlService.kt`, `MediaSessionManager` + `OnActiveSessionsChangedListener`) радио **не видит** — нужен отдельный `RadioController` рядом с MediaSession-путём.

---

## 1. A10 (Android 10 VHAL / Adayo)

### 1.1 Binder IAdayoDAB — основной путь

- Сервис публикуется в `ServiceManager` под именем **`com.adayo.service.AdayoDABService`** (`ProjectGlobalDef.java:7`; `addService` в `AdayoRadioBinder.java:629` и `AdayoDABBinder.java:61`).
- Дескрипторы AIDL: интерфейс `com.adayo.project.aidl.IAdayoDAB`, колбэк `com.adayo.project.aidl.IProjectCallBack`.
- Образец клиента — `AdayoDABProxy.java`: рефлексия `ServiceManager.getService` + `Stub.asInterface`, **без bind и без разрешений**. TBox может повторить это со своими копиями AIDL.
- API (`IAdayoDAB`): `enterBand(band)` (**AM=1 / FM=2 / DAB=3**), `play()` / `pause()` (play = захват аудиофокуса + unmute, сам переключает источник — `notifyServiceAudioChange("ADAYO_SOURCE_RADIO")`), `prev()` / `next()` (seek-станция), `prevStep()` / `nextStep()` (шаг частоты), `getCurFreq()`, `getBand()`, `getPSName()`, `getRTInfo()`, `fullScan()`, `registerCallback(IProjectCallBack)`.
- Колбэк `IProjectCallBack`: `mode=1002`, `func`: 0 — band, 1 — mute/play-статус, 4 — scan, 30 — частота, 34 — stereo.

### 1.2 Broadcast — fallback

`action.adayo.app.media.control`, extra `control` = `previous` / `next`. Принимается в `AdayoDABService.java:71`. Ограничения: работает **только когда радио — активный аудиоисточник**, и только prev/next.

### 1.3 Прочее

- Радио A10 **не создаёт MediaSession** (grep по `MediaService` — ноль).
- Клиент в штатном Launcher: `RadioManager extends ServiceConnection`, системный сервис **`adayo.radio.v2.0`** (`ServiceConstants.SERVICE_NAME_RADIO_V2_0`, подключение тоже через рефлексию `ServiceManager.getService`) — второй известный binder-сервис.
- Низкоуровневый тюнер-сервис: `com.adayo.service.radio`, intent-filter `com.adayo.radio.service.radioinfo` (`RadioService.apk` в `firmware_analysis\extracted\system\app\RadioService\`).

---

## 2. A9 mbCAN-контур (виджет его не использует)

Штатный плеер и виджет музыки крутят тюнер через Broadcast Radio (§3). Свойства 154–161 и `canRadioSet` — отдельный заводской TX в MCU. `MbCanEngineFacade.canRadioSet` / `readRadioFrequencySnapshot` в коде есть, `RadioPlayer` их не вызывает.

### 2.1 Write-путь: mbCAN свойства (ГУ → RRM-тюнер)

Определения: `MB_AIService\sources\com\mengbo\mbCan\defines\MBVehicleProperty.java` (в копии TBox — `app/src/main/java/com/mengbo/mbCan/defines/MBVehicleProperty.java`). Значения полей — из заводской таблицы `FactoryMode\resources\assets\RRM1_RRM2.csv` (это декодер тех же CAN-сигналов).

| id | Имя | Значения (RRM1_RRM2.csv) | Биты |
|---:|-----|--------------------------|------|
| 154 | `eVEHICLE_SET_RADIO_FREQUANCE_MODE` | 0 Not_Active, **1 FM_Mode, 2 AM_Mode** | 0..1, 2 бита |
| 155 | `eVEHICLE_SET_RADIO_RESEARCH_STS` | 0 Not_Active, 1 Normal, 2 AST, 3 Not_Active | 2..3, 2 бита |
| 156 | `eVEHICLE_SET_RADIO_SOURCE_STATION_MODE` | 0 Not_Active, **1 Radio**, 2 USB, 3 Online_Music, 4 Online_Radio, **5 Bluetooth**, 6 iPOD, 7 LocalStorage | 4..6, 3 бита |
| 158 | `eVEHICLE_FMRADIO_FREQUANCE_VALUE` | диапазон примеров **65..108** (16 бит @ bit 16) | — |
| 159 | `eVEHICLE_AMRADIO_FREQUANCE_VALUE` | диапазон примеров **520..1710** (16 бит @ bit 32) | — |
| 161 | `eVEHICLE_SET_FREQUENCY_STS` | «0x1:PlayOn / 0x0:PlayOff», комментарий «当前收音机频率» (1 бит @ bit 51) — семантика сомнительная, низкая достоверность | — |

Также есть `eSOURCE_STATION_MODE(127)` (`MBVehicleProperty.java:133`) — отдельный id выбора источника (в аудио-домене), назначение на реальном ГУ не проверено.

**Механизм доставки (подтверждён дампом MCU, `mcu_analysis/`)**: Android `canSet(propertyId, value)` → UART-кадр в MCU S32K144 → `X50_Uart_Recv_Data` → `CAN_Msg_Tx_Set_Process` → `IlPutTxIHU_2_FMRadioFrequanceValue` (`0x54CF5`, id 158) / `IlPutTxIHU_2_AMRadioFrequanceValue` (`0x54D29`, id 159) → TX в CAN (`mcu_to_mbcan_map.csv:31-32`, `IlPutTx.csv:44-45`, `SUMMARY.md:120-121`). То есть 154–161 — это именно **управляющие сигналы ГУ→тюнер** (RRM), тот же транспорт, что у остальных `canSetVehicleParam` (климат, сиденья и т.д.), которые в TBox уже работают.

Единицы частоты — **открытый вопрос**: FM-примеры 65..108 намекают на целые МГц с поддержкой диапазона OIRT (65,9–74,0) + CCIR (87,5–108), но шаг 0,1/0,05 МГц требует другого масштаба; AM 520..1710 — почти наверняка кГц. Проверить на машине (см. §5).

### 2.2 Командный API: `canRadioSet`

- `MBCanEngine.canRadioSet(cmdType, value)` → JNI `nativeCanRadioSet` (`MB_AIService\sources\com\mengbo\mbCan\MBCanEngine.java:1662`; в копии TBox — `app/src/main/java/com/mengbo/mbCan/MBCanEngine.java:1553`, native — `MBCanClient.java:41`).
- Команды `MBRadioCmdType` (`app/src/main/java/com/mengbo/mbCan/defines/MBRadioCmdType.java`): 1 BAND, **2 SEEK_UP, 3 SEEK_DOWN**, 4 SEEK_CANCEL, 5 SEEK_AUTO, 6 SEEK_AUTO_CANCEL, **7 STEP_UP, 8 STEP_DOWN**, 9 FREQUENCY_CHECK, 10 PARAM.
- Семантика `value` для команд не задокументирована (вероятно 0/импульс; для BAND — номер диапазона) — проверить на машине.
- Отправитель в штатных приложениях: **`WT_RadioService` (`com.tinnove.radioservice`) в локальной распаковке `D:\Dashing\Android9-mbCan\` отсутствует** (нет ни в `app\`, ни в `pulled_*`) — его внутренности не разобраны. `MB_AIService` свои радио-команды наружу не отдаёт: FM-стек `com.openos.radio.LocalRadioManager` (AOSP `RadioManager`/`RadioTuner`) живёт локально внутри AIS, binder наружу не торчит.
- Заводской отправитель: `FactoryMode` `BaseCanFragment.java:122` — `modular == 3` → `canRadioSet(canID, value)` с описанием из `MBRadioCmdType`. Но строки RRM CSV создаются конструктором `TXEntity` с жёстким `nModular = 2` (`TXEntity.java`), т.е. завод шлёт радио-свойства 154–161 через **`canSetVehicleParam`**; путь `canRadioSet` используется фрагментами с ручным `setnModular(getItemType())` (`TestFragment.java:24`, парсер CSVUtil не декомпилировался).

### 2.3 RX: состояние радио

- `eMBCAN_RADIO_FREQUENCYINFO` (**тип 19**) → `MBCanRadioFrequencyInfo{int nFrequency, byte nStatus, byte nValid, byte nLevel, byte nRev}` (в копии TBox — `app/src/main/java/com/mengbo/mbCan/entity/MBCanRadioFrequencyInfo.java`).
- `eMBCAN_RADIO_PROGRAMSTATE` (**тип 30**) → `MBRadioProgramState{level, radioType, noise, multiPath, freDeviation}` (`entity/MBRadioProgramState.java`).
- Движок подписан на оба типа (`MBCanSubscribeBase` в `MBCanEngine`), но в dispatch-ветках **не раздаёт их никому** (пустые ветки: копия AIS `MBCanEngine.java:401-403` и `586-588`; копия TBox `:362` и `:502`). PUSH-колбэка нет; `registCMDListener` хранит слушателей только для CFG_* типов.
- Чтение — **поллинг `getMbCanData(19, MBCanRadioFrequencyInfo.class)` / `getMbCanData(30, MBRadioProgramState.class)`** из нативного кэша (тот же механизм, что уже используют read-методы `MbCanEngineFacade`). Заводской режим радио через `canGet*` не читает (в `BaseCanFragment` для modular 3 get-ветка отсутствует).
- RDS-текст (PS/RT) над mbCAN не виден — сущности нет; на A9 метаданные ограничены частотой/уровнем/стерео.

### 2.4 Потоки (важно)

A9 mbCAN JNI **не потокобезопасен**: `canRadioSet`, `getMbCanData`, `canSetVehicleParam` — только на рабочем потоке `mbcan-state-apply` (как `MbCanRepository.execute`), никогда с main и не внутри колбэков (re-entrancy → SIGABRT). См. [MBCAN_JNI_THREADING_RU.md](MBCAN_JNI_THREADING_RU.md).

### 2.5 Что уже есть в TBox

- `MbCanEngineFacade.canRadioSet`, `readRadioFrequencySnapshot` (тип 19) и `MbCanRepository.sendRadioCmd` / `getRadioSnapshot` есть. Виджет музыки их не вызывает.
- Сущности 19/30 и `MBRadioCmdType` уже в `app/src/main/java/com/mengbo/mbCan/`.
- `DeepDiagnosticsCatalog.kt:284,326` уже знает имена типов 19/30 — deep-диагностика на машине может сразу показать поток `MBCanRadioFrequencyInfo`.

### 2.6 Открытый вопрос: DAB на A9

В каталоге доки [STOCK_APPS_ANDROID9_MBCAN_RU.md](STOCK_APPS_ANDROID9_MBCAN_RU.md) числятся `MB_DABService` (`com.adayo.service.dab`) и `WT_RadioService`, но в локальной распаковке `D:\Dashing\Android9-mbCan\` их APK нет. Если на реальной ГУ DAB-сервис есть — возможно, он принимает тот же Adayo-протокол, что на A10 (§1.1). Для анализа извлечь APK из `system.img` или снять с ГУ.

---

## 3. Что сделано в TBox Monitor

Общая точка — `MediaControlService.kt`: когда в виджете выбран виртуальный пакет `vad.dashing.tbox.radio`, play/pause/seek идут в `RadioPlayer`, не в MediaSession.

### A10
1. Свои копии AIDL `IAdayoDAB` / `IProjectCallBack` с теми же дескрипторами (`com.adayo.project.aidl.*`).
2. Подключение: рефлексия `ServiceManager.getService("com.adayo.service.AdayoDABService")` + `Stub.asInterface` (по образцу `AdayoDABProxy`).
3. Кнопки: play/pause → `play()`/`pause()`, prev/next → `prev()`/`next()`; переключение FM/AM/DAB → `enterBand`.
4. Метаданные: частота + PS/RT через колбэк mode=1002 или poll `getCurFreq()`/`getPSName()`/`getRTInfo()`.
5. Fallback: broadcast `action.adayo.app.media.control` (только prev/next и только когда радио — активный источник).

### A9 — helper Broadcast Radio

Журнал машины 20.12.2026 (`tbox_logcat_20261220_190427.txt`): штатный `RadioDetailsActivity` шлёт `BroadcastRadioService.Tuner` `ProgramSelector` `100000` / `101900` / `102400` (кГц). `WTRadioService` падает в `WTCarAudioServiceProxy` → `IAudio.getWtAudioService` (`incorrect interface`); после двух падений ActivityManager ставит рестарт на 1 800 000 мс. Виджет 1.2.43 биндил этот сервис и поэтому молчал.

`ACCESS_BROADCAST_RADIO` — `signature|privileged`. `service call broadcastradio 1` от uid TBox возвращает отказ, от uid shell (2000) — список модулей. Helper поэтому не живёт в процессе Monitor.

Старт (`A9RadioHalClient`):

1. Уже слушает `127.0.0.1:8771` — переиспользовать. Порт рядом с External API `8765`, MQTT `8766`, camd `8770`.
2. Иначе rootsvc `helper.ensure`: `name=a9radio`, `kind=dex`, `path` = `base.apk` Monitor, `mainClass=vad.dashing.tbox.radio.A9RadioHalMain`. Служба копирует APK в `/data/local/vad-rootsvc/helpers/` и запускает `app_process` от root.
3. Иначе localhost ADB, как SoftAP: `CLASSPATH=<base.apk> app_process /system/bin vad.dashing.tbox.radio.A9RadioHalMain`, лог `/data/local/tmp/a9radio.log`.

`RadioManager` создаётся на главном looper helper (иначе `Can't create handler inside thread`). `openTuner(..., withAudio=true)`, затем `setConfiguration` FM как у штатного плеера (`87500…108000`, шаг 50). Без конфига журнал машины 21.12.2026 (`tbox_logcat_20261221_124630.txt`): HAL находит `94900` / `106100`, framework пишет `onTuneFailed status=6`, `RadioTuner.channel=0`, `Didn't get program info yet`. `RadioTuner.setMute` там же: `Mute via RadioService is not implemented`. Play helper запрашивает audio focus и `CarAudioManager.createAudioPatch("", 1, 1)`. Команды — одна строка, ответ одна строка:

| Команда | Действие |
|---|---|
| `PING` | `OK pong=1` |
| `SNAPSHOT` | `OK available=1 band=0\|1 freq=<кГц> muted=0\|1 name=<PS или ->` |
| `MUTE 0\|1` | audio focus + `createAudioPatch` / `releaseAudioPatch` |
| `SEEK 0\|1` | `setConfiguration`, затем `scan(DOWN\|UP)`, ждать канал |
| `BAND 0\|1` | `setConfiguration`, затем `tune` на 531 или 87500 кГц |
| `CLOSE` | закрыть тюнер |

`band` **0** AM / **1** FM. Имя станции — RDS PS, пробелы в протоколе заменены на `_`.

Классы `android.hardware.radio.*` в публичный SDK не входят. Компиляция — `app/radio-stubs/` (`compileOnly`, в APK не попадают). R8: `-keep` `A9RadioHalMain.main` в `app/proguard-rules.pro`.

Стенд `192.168.1.128` 21.12.2026: helper от shell, `BAND 1` → `OK … freq=87500`. HAL там mock (`Google Digital radio mock`), антенны нет. На машине звук и поиск ещё не проверены.

---

## 4. Ссылки на источники (A9)

| Факт | Файл |
|------|------|
| Радио-id 154–161, 127 | `app/src/main/java/com/mengbo/mbCan/defines/MBVehicleProperty.java:133,162,165-168`; дубль `MB_AIService\...\MBVehicleProperty.java:168-175` |
| Значения полей 154–161 | `FactoryMode\resources\assets\RRM1_RRM2.csv:153-203` |
| Команды радио 1..10 | `app/src/main/java/com/mengbo/mbCan/defines/MBRadioCmdType.java` |
| `canRadioSet` → native | `app/src/main/java/com/mengbo/mbCan/MBCanEngine.java:1553`; `MBCanClient.java:41` |
| Заводской вызов `canRadioSet` (modular 3) | `FactoryMode\sources\com\mengbo\factory\fragment\BaseCanFragment.java:122` |
| nModular=2 по умолчанию (CSV → `canSetVehicleParam`) | `FactoryMode\sources\com\mengbo\factory\model\TXEntity.java` |
| MCU: 158/159 → IlPutTx (TX-направление) | `mcu_analysis\mcu_to_mbcan_map.csv:31-32`, `IlPutTx.csv:44-45`, `SUMMARY.md:120-121` |
| UART: propertyId == mbCAN id | `mcu_analysis\UART_PROTOCOL.md`, `SUMMARY.md` |
| RX-сущности 19/30 и пустые dispatch-ветки | `app/src/main/java/com/mengbo/mbCan/entity/MBCanRadioFrequencyInfo.java`, `MBRadioProgramState.java`; `MBCanEngine.java:362,502` (копия TBox), `:401,:586` (копия AIS) |
| Сущности/типы уже в TBox | `app/src/main/java/com/mengbo/mbCan/entity/*`, `DeepDiagnosticsCatalog.kt:284,326` |

## 5. Что проверить на машине

Стенд A9 без радиомодуля для этой проверки не подходит.

1. A9 на машине (не на стенде): helper открывает настоящий тюнер, частота FM в кГц совпадает со штатным `RadioDetailsActivity`, play/pause слышно, seek находит станцию, смена FM/AM. На стенде 21.12.2026 проверен только mock: `BAND 1` → `87500`.
2. A10: `play()` не ставит паузу уже играющему радио; FM `9915` показывается как `99.15`. На A10 это уже выглядело нормально по словам с машины, отдельного журнала в этой правке нет.
