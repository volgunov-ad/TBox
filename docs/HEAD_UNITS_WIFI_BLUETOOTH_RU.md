# Wi-Fi и Bluetooth на ГУ: проба обычного приложения (24.12.2026)

Наблюдения стенда 24.12.2026, вечер, Europe/Moscow. Код TBox Monitor не менялся. Пробные APK собирались вне репозитория, ставились только на время проверки и снимались. Контакты не очищались.

Связанные документы: [профили ГУ](HEAD_UNITS_DEVICE_NOTES_RU.md), [автоматизации](AUTOMATIONS_RU.md), [прямой Bluetooth телефона](PHONE_COMPANION_BLE_PLAN_RU.md) §8, [ELM327](OBD_ELM327_RU.md), штатные приложения [A9](STOCK_APPS_ANDROID9_MBCAN_RU.md) и [A10](STOCK_APPS_ANDROID10_VHAL_RU.md).

Проверки обычного приложения шли из его процесса, не из `adb shell` и не под root. Ответ скрытого метода `true` успехом подключения не считался: смотрели фактическую связь. Отдельные проверки синхронизации контактов — разделы «Синхронизация контактов через ADB или root, A10» и «Синхронизация контактов через ADB, A9».

Первая проба шла, когда телефон не был подключён. Поздний повтор на A9 с подключённым телефоном — раздел «Повтор A9 с телефоном». Два повтора на A10 — разделы «Повтор A10 с телефоном» и «Повтор A10 с телефоном, вторая попытка».

Первая проба и успешные повторы шли с разными телефонами. На A9 первая проба целилась в ранее сопряжённый телефон и ещё два устройства; успешный повтор использовал телефон, который пользователь сопряг заново. На A10 в первой пробе был сопряжён один телефон; в повторах сопряжены два, и во второй попытке подключён был не тот телефон, что в первой пробе. Первая проба записала только то, что телефон не был подключён. Дальше ли он был вне зоны, отдельно не проверялось.

## Итог

| ГУ | Радио Wi-Fi и Bluetooth | Скрытое подключение и отключение | Синхронизация контактов обычным приложением |
|---|---|---|---|
| A9 `192.168.1.128` | вкл/выкл из приложения удалось | первая проба: телефон не был подключён, `connect` вернул `true`, связи не появилось. Повтор с другим, заново сопряжённым телефоном: отключение и обратное подключение фактически сработали | Через PBAP-прокси и `ContactsContract` — нет. Поздние пробы 28–29.12.2026: обычное приложение читает `getContacts()` и вызывает `setAutoSyncPhoneBook(true)` без локального ADB |
| A10 `192.168.1.7` | вкл/выкл из приложения удалось | первая проба: телефон не был подключён, `connect` вернул `true`, связи не появилось. Первый повтор: приложение телефон подключённым не увидело, отключение не запускалось. Вторая попытка, когда приложение увидело другой подключённый телефон: отключение и обратное подключение фактически сработали | Через PBAP-прокси и `ContactsContract` — нет. Через штатный сервис `startDownload` из обычного приложения не проверялось |

В первой пробе телефон не был подключён ни к A9, ни к A10. Живой PBAP-pull и отключение уже поднятой связи тогда не проверялись.

Ворота для скрытых `connect` / `disconnect`: на A9 и на A10, когда приложение видело телефон фактически подключённым, обычное приложение отключило его и подключило обратно. Когда телефон не был подключён, `connect` по-прежнему возвращал `true` без связи. Код плиток и действий в этой работе не писался.

Синхронизация контактов обычным приложением: через PBAP-прокси и `ContactsContract` — нет. Через штатный сервис: на A9 `setAutoSyncPhoneBook(true)` из обычного приложения сработал (проба 29.12.2026), на A10 `startDownload` из обычного приложения не проверялся. На A10 через ADB/root штатная команда `com.adayo.bt` `startDownload(1)` записала контакты в базу Bluetooth ГУ; Android `ContactsContract` остался пустым. Вызов этой команды из обычного приложения не проверялся: установка такого APK зависла. На A9 телефон был подключён; штатное хранилище `wt.bluetooth` уже содержало 529 до команды; `setAutoSyncPhoneBook(true)` из shell uid 2000 перезапустил загрузку, размер вернулся к 529; `ContactsContract` остался 0. Это число строк «имя + номер», не людей (проба 28.12.2026). Эта проверка не создавала контакты из пустого хранилища. ADB на A9 root стать не может. Команды A10 `startDownload` на A9 нет.

## Условия первой пробы

Пробный APK `vad.dashing.wifibtprobe`: `targetSdk` 36, `minSdk` 28, разрешения Monitor для Bluetooth, Wi-Fi и геолокации, подпись `keystore/debug.keystore`. Второй APK `vad.dashing.contactsprobe` — та же база плюс `READ_CONTACTS` / `WRITE_CONTACTS` / `GET_ACCOUNTS` и объявленный `BLUETOOTH_PRIVILEGED`.

Исходное состояние обоих ГУ в первой пробе: Bluetooth включён, Wi-Fi включён и связан с клиентской сетью стенда, точка доступа выключена, телефон не подключён. В первой пробе новые устройства не сопрягались.

На ГУ стояли Monitor `1.2.44-ru` (A9) и `1.2.56-ru` (A10), у обоих `targetSdk` 36. В дереве исходников на момент пробы Monitor `1.2.62`; в манифесте нет `READ_CONTACTS`, `WRITE_CONTACTS` и `BLUETOOTH_PRIVILEGED`.

Имя клиентской сети, MAC-адреса и отображаемое имя телефона в этот документ не входят.

## A9 `192.168.1.128` — первая проба, телефон не подключён

Прошивка: API 28, Android 9, `PQ3B.190801.002`, модель `X50`. Сопряжены три устройства: телефон и два устройства, которые похожи на адаптеры. Живого соединения с ELM327 не было. Пакеты стека: `com.android.bluetooth`, `com.nforetek.bt`, `com.wt.wtbtservice`. Штатный телефон: `com.autopai.car.dialer`.

Первый запуск пробного APK оборвался на `HeadsetClient.connect` (ответ `true`). Повторный полный прогон дошёл до конца; ниже его результаты. Вывод этой таблицы про отсутствие связи после `connect` относится к прогону, когда телефон не был подключён. Повтор с другим телефоном — ниже.

| Что проверяли | Результат | API / разрешение | Обычное приложение |
|---|---|---|---|
| Версия системы | API 28 / Android 9, `X50` | `Build.VERSION` | да, чтение |
| Исходные радио | Bluetooth вкл, Wi-Fi вкл и связан, точка доступа выкл | `BluetoothAdapter`, `WifiManager` | да |
| Выкл/вкл Bluetooth | успех, радио реально гасло и возвращалось | `BluetoothAdapter.disable` / `enable`, `BLUETOOTH_ADMIN` | да |
| Выкл/вкл Wi-Fi | успех, связь с сетью вернулась | `WifiManager.setWifiEnabled`, `CHANGE_WIFI_STATE` | да |
| Гаснет ли точка доступа при включении Wi-Fi | не проверено: точка доступа была выкл | скрытый `isWifiApEnabled` | чтение скрытого метода удалось |
| Уровень Wi-Fi | RSSI около −58 dBm, уровень 3 из 0–4; за 8 с RSSI сдвинулся на 1 dBm, уровень не менялся; смена уровня при удалении от точки не проверялась | `WifiInfo.getRssi`, `WifiManager.calculateSignalLevel(rssi, 5)`, `RSSI_CHANGED_ACTION` | да, при `ACCESS_FINE_LOCATION` |
| Список сопряжённых и признак связи | три устройства, все `isConnected=false`, профили HFP/A2DP = 0 | `getBondedDevices`, скрытый `BluetoothDevice.isConnected`, `getProfileConnectionState` | да. Подключённый телефон и ELM327 в этой пробе не наблюдались |
| Прокси HeadsetClient (профиль 16) и A2dpSink (11) | выдаются | `getProfileProxy` | да |
| `BluetoothHeadsetClient.connect` / `disconnect` | `connect` к каждому из трёх сопряжённых вернул `true`, фактической связи за 15 с нет; `disconnect` без связи вернул `false` | скрытые методы профиля 16, `BLUETOOTH` / `BLUETOOTH_ADMIN` | вызов проходит. Телефон не был подключён, успеха связи нет. Живой обрыв в этой пробе не проверялся |
| `BluetoothA2dpSink.connect(BluetoothDevice)` | метода нет, `disconnect` есть | профиль 11 | `disconnect` без связи вернул `false` |
| Подключение при выключенном радио | `connect` вернул `false`, связь не появилась | HeadsetClient | да, отказ виден |
| ACL | событий `ACL_CONNECTED` / `ACL_DISCONNECTED` за окно первой пробы не было | широковещательные ACL | не наблюдалось |
| Контакты на ГУ | провайдер есть, штатный dialer `com.autopai.car.dialer`, записей 0 | `content://com.android.contacts` | без `READ_CONTACTS` отказ; с разрешением чтение пустого списка |
| Запуск PBAP-синхронизации | класс `BluetoothPbapClient` содержит `pullPhonebook`, прокси профиля 17 обычному приложению не выдан, pull не вызван | скрытый PBAP client | нет. `BLUETOOTH_PRIVILEGED` выдать нельзя (`pm grant`: тип разрешения не изменяемый) |
| MAP | прокси профиля 18 не выдан | MAP client | нет |
| Публичный intent синхронизации | в первой пробе `cmd package` не нашёл получателей проверенных PBAP/SYNC actions. Есть UI-action `com.autopai.car.dialer.action.CONTACTS` → `CarDialerActivity` | `cmd package` | это открытие UI, не команда pull. Запуск этого экрана из Monitor не выполнялся |
| Bluetooth вкл без телефона | три сопряжённых, ни одного connected | — | синхронизировать некого |
| Вердикт синхронизации контактов | **нет** | — | root не использовался, путь only-with-root не проверялся |

После первой пробы: Bluetooth включён, три устройства по-прежнему не подключены, Wi-Fi включён.

## Повтор A9 с телефоном

Повтор только на A9 `192.168.1.128`, около 22:18 MSK. A10 не использовался. Новое сопряжение сделал пользователь; это устройство с сопряжения не снималось. Успешный повтор шёл с этим заново сопряжённым телефоном, не с ранее сопряжённым телефоном первой пробы. Контакты не очищались. Пробные APK `vad.dashing.a9liveprobe` и затем `vad.dashing.contactsprobe` ставились только на A9 и сняты. Проверка из процесса обычного приложения, `targetSdk` 36, подпись debug. Перед отключением приложение подтвердило живую связь.

### Связь до отключения

Из приложения, до прокси: Bluetooth включён, целевой сопряжённый телефон `isConnected=true`. Остальные сопряжённые устройства `isConnected=false`.

После выдачи прокси: у телефона HFP=`2` (connected), A2DP sink=`2`, `getConnectedDevices()` обоих прокси содержит этот телефон. PBAP-прокси за 8 с не пришёл, MAP-прокси тоже. `BluetoothAdapter.getProfileConnectionState(HEADSET_CLIENT)` при этом вернул `0`, хотя прокси HeadsetClient показывал connected. Для A2DP тот же adapter-метод вернул `2`.

`dumpsys bluetooth_manager` в тот же момент показывал HeadsetClient Connected к этому телефону, а у A2dpSinkService `mCurrentDevice: null` и `state=Disconnected`. Для признака связи на A9 опираться на прокси приложения и `BluetoothDevice.isConnected()`, а не только на `getProfileConnectionState(16)` и не только на `mCurrentDevice` в dumpsys A2DP.

Звонка не было: `callState=0`, `mCalls` пустой. Музыка не играла: `musicActive=false`, `mMusicActiveMs=0`.

Контакты до отключения, с выданным `READ_CONTACTS`: 0 contacts, 0 phones, 0 raw contacts.

### Отключение

`BluetoothHeadsetClient.disconnect(device)` вернул `true`. `BluetoothA2dpSink.disconnect(device)` вернул `true`. Связь реально пропала: HFP `2→0`, A2DP `2→3→0`, затем `ACL_DISCONNECTED`, `isConnected=false`, оба списка connectedDevices пустые. Успех отключения: да.

Звонок и музыка в момент отключения не были активны, поэтому обрыв разговора или воспроизведения не наблюдался. Звонок не начинали.

### Подключение обратно

`BluetoothHeadsetClient.connect(device)` вернул `true`. У `BluetoothA2dpSink` метода `connect(BluetoothDevice)` по-прежнему нет. Связь реально вернулась: HFP `0→1`, затем `ACL_CONNECTED`, `isConnected=true`. Сразу после этого HFP ещё был в состоянии connecting (`1`), A2DP ещё `0`. Через короткое время пришли connected: HFP `1→2`, PBAP `0→1→2`, A2DP `0→1→2`. В конце пробы приложение снова видело телефон connected по HFP и A2DP.

Успех обратного подключения: да, по фактическому возврату ACL и `isConnected=true`, затем HFP и A2DP. Ответ `true` сам по себе успехом не считался. Первая проба, когда телефон не был подключён, этого не доказала: там тот же `connect` вернул `true` без связи.

### Контакты и PBAP при живом телефоне

После штатной связи и после обратного подключения контакты в `ContactsContract` не появились: обычное приложение с `READ_CONTACTS` снова прочитало 0. Повторное чтение тем же обычным приложением примерно через минуту после восстановления связи тоже дало 0. Shell `content query` совпал.

Класс `android.bluetooth.BluetoothPbapClient` на A9 содержит `pullPhonebook(BluetoothDevice, String, long, int, int)`, `pullVcardListing(...)` и `setPhonebook(...)`. Прокси профиля 17 обычному приложению не выдан ни до отключения, ни после восстановления: `getProfileProxy(17)` стартует и через 8 с заканчивается timeout. Поэтому `pullPhonebook` из процесса приложения вызвать нельзя. `BLUETOOTH_PRIVILEGED` у пробы denied.

Стек сам поднимал PBAP: приложение получило broadcast `android.bluetooth.pbapclient.profile.action.CONNECTION_STATE_CHANGED` для этого телефона со состояниями `0→1→2`. Это наблюдение состояния, не команда синхронизации. В одном снимке `getProfileConnectionState(PBAP_CLIENT)` стал `2`. Позже, уже без нашего pull, тот же adapter-метод снова показал `0`. Контакты после этих PBAP-переходов так и не появились в провайдере. Отдельный provider `content://com.android.bluetooth.pbapclient/phonebook` на A9 не найден.

Вердикт синхронизации контактов на A9 при живом телефоне: **нет**. Обычное приложение не получает PBAP-прокси и не может вызвать `pullPhonebook`. В этом прогоне обычное приложение и shell `content query` читали только `ContactsContract`, там осталось 0. Штатное хранилище Bluetooth в этом прогоне не читали. Поздняя проверка ADB — раздел «Синхронизация контактов через ADB, A9».

### Состояние A9 после повтора

Телефон снова подключён: приложение видело `isConnected=true`, HFP=`2`, A2DP=`2`. После снятия APK `dumpsys` оставил HeadsetClient Connected. Bluetooth включён, Wi-Fi включён и связан. Сопряжения не снимались. Контактов в провайдере по-прежнему 0. Пробные пакеты с A9 удалены.

## A10 `192.168.1.7`

Прошивка: API 28, Android 9, `full_ac8x_demo-userdebug`, модель `ac8x_demo`. В первой пробе сопряжён один телефон. ELM327 среди сопряжённых нет. Пакеты стека: `com.android.bluetooth`, `com.nforetek.bt`, `com.adayo.bt`. Таблица ниже — первая проба без телефона в состоянии connected. Живые повторы — следующие разделы.

| Что проверяли | Результат | API / разрешение | Обычное приложение |
|---|---|---|---|
| Версия системы | API 28 / Android 9, `ac8x_demo` | `Build.VERSION` | да, чтение |
| Исходные радио | Bluetooth вкл, Wi-Fi вкл и связан, точка доступа выкл | `BluetoothAdapter`, `WifiManager` | да |
| Прокси HeadsetClient (16) и A2dpSink (11) | выдаются. У HeadsetClient есть `connect(BluetoothDevice)` и `disconnect(BluetoothDevice)`. У A2dpSink есть `disconnect`, метода `connect(BluetoothDevice)` нет | `getProfileProxy` | да |
| `BluetoothDevice.isConnected()` | метод есть, для сопряжённого телефона вернул `false` | скрытый метод | да, чтение |
| Выкл/вкл Bluetooth | успех: `disable` / `enable` вернули `true`, радио реально погасло (`state=10`) и снова включилось (`state=12`) | `BluetoothAdapter.disable` / `enable`, `BLUETOOTH_ADMIN` | да |
| Подключение выбранного телефона | не удалось: `BluetoothHeadsetClient.connect` вернул `true`, через 15 с `isConnected=false`, HFP=0, A2DP=0 | скрытые методы профиля 16 | вызов проходит. Телефон не был подключён, успеха связи нет |
| Отключение выбранного устройства | не проверено: на старте устройство не было подключено | HeadsetClient / A2dpSink | живой обрыв в первой пробе не проверялся |
| Отключение уже отключённого | `disconnect` HeadsetClient и A2dpSink вернул `false`, устройство осталось отключённым | те же | да, состояние не изменилось |
| Подключение при выключенном радио | HeadsetClient.connect вернул `false`, связь не появилась | профиль 16 | да, отказ виден |
| Выкл/вкл Wi-Fi | успех: `setWifiEnabled(false/true)` вернул `true`, радио реально выключилось и снова связалось с сетью | `WifiManager.setWifiEnabled`, `CHANGE_WIFI_STATE` | да |
| Точка доступа при включении Wi-Fi | не проверено: на старте точка доступа была выключена | `isWifiApEnabled` | — |
| Уровень Wi-Fi | RSSI −62 dBm, уровень 0–4 = 3; за 8 с RSSI не менялся; смена уровня при удалении от точки не проверялась | `getRssi`, `calculateSignalLevel(rssi, 5)` | да, при выданной геолокации SSID тоже виден |
| Обнаружение телефона и ELM327 | телефон виден как сопряжённый и неподключённый через `isConnected()` и состояние профилей. Подключённый телефон не наблюдался. ELM327 на A10 не сопряжён | `isConnected`, профили | частично |
| ACL | событий ACL за окно пробы не было | `ACL_*` | не наблюдалось |
| Прокси PbapClient (17) | выдаётся | `getProfileProxy(17)` | да, но методов pull/connect на классе нет (см. контакты) |
| MAP | прокси за 5 с не пришёл. У класса `BluetoothMapClient` из полезного виден `sendMessage(...)` | MAP client | нет |
| Контакты на ГУ | провайдер и `com.android.contacts` есть, записей 0 | `content://com.android.contacts` | без `READ_CONTACTS` читать нельзя; с разрешением пустой список |
| PBAP pull | на полученном `BluetoothPbapClient` нет `connect`, `disconnect` и `pullPhonebook`: `getDeclaredMethods` показывает только `getConnectedDevices`, `getConnectionState`, `getDevicesMatchingConnectionStates`. Вызовы `pullPhonebook(...)` и `connect(BluetoothDevice)` дают `NoSuchMethodException`. Подключённых PBAP-устройств 0 | скрытый PBAP client | синхронизацию запустить нельзя |
| UI контактов | экспортирован `com.adayo.ui.BT_CONTACT` → `HKBTMainActivity` | intent | это экран, не доказанный sync API. Запуск из Monitor не выполнялся |
| Вердикт синхронизации контактов | **нет** | — | root не проверялся |

В одном снимке кратковременно были HFP=1 или A2DP=1, при этом `isConnected()` у телефона оставался `false`, `mCurrentDevice` пустой. Устойчивых HFP/PBAP/MAP/A2DP нет. Это не считалось подключённым телефоном.

Широковещательные PBAP (`android.bluetooth.pbapclient.profile.action.CONNECTION_STATE_CHANGED` и похожие) из приложения в первой пробе не резолвились.

После пробы радио и связь возвращены: Bluetooth включён, телефон не подключён, Wi-Fi включён.

### Сбой стенда A10 после пробы

Позже, уже после пробы, около 21:25 MSK на A10 перезапустился `system_server`: пользователь остался в `BOOTING`, `bluetooth_manager` пропал. Для восстановления исходных радио ГУ перезагружено. После загрузки: Wi-Fi связан, Bluetooth включён, телефон не подключён. Это наблюдение стенда, не пункт проверки радио или подключения.

## Повтор A10 с телефоном

Повтор только на A10 `192.168.1.7`. A9 в этом прогоне не трогали. Проверка синхронизации через ADB или root не запускалась. Проверка шла из обычного приложения `vad.dashing.a10liveprobe`, `targetSdk` 36, без `adb root`. Перед любым отключением приложение само читало `isConnected` и прокси профилей. В первой пробе на A10 был сопряжён один телефон; в этом повторе сопряжены два.

### Первый снимок приложения, около 22:35 MSK

Пользователь сообщил, что телефон подключён к A10. Приложение этого не подтвердило.

Сопряжены два телефона. У обоих `isConnected=false`, HFP=`0`, A2DP=`0`, PBAP=`0`. Списки `getConnectedDevices()` у HeadsetClient, A2dpSink и PbapClient пустые. Adapter state HFP/A2DP/PBAP тоже `0`. Отключение не запускалось.

До этого `dumpsys` около 22:33 MSK показывал короткое ACL-соединение телефона и обрыв reason 22, затем загрузку `SYSTEM_BOOT`. Это не замена снимку приложения: на момент запуска пробы приложение связи не видело.

Контакты с `READ_CONTACTS`: 0. Звонок и музыка не активны.

PBAP-прокси обычному приложению выдался. На классе по-прежнему нет `connect` и `pullPhonebook`, только `getConnectedDevices`, `getConnectionState`, `getDevicesMatchingConnectionStates`. `connectedDevices=0`.

`com.adayo.bt` резолвит экспортированные экраны `com.adayo.ui.BT_CONTACT`, `BT_ACTIVITY`, `BT_DIAL`, `BT_HISTORY` в `HKBTMainActivity`. Отдельного sync action / receiver / service нет. `ACTION_SYNC` и `com.android.contacts.action.SYNC` не резолвятся. Это наблюдение того прогона: в нём искали sync action, receiver и отдельный sync service. Поздняя проверка ADB/root его перекрыла: найден экспортированный сервис `action.adayo.BTSERVICE` и команда `startDownload(1)`. См. раздел [Синхронизация контактов через ADB или root, A10](#синхронизация-контактов-через-adb-или-root-a10).

### Зависание установки и перезагрузка

После снятия пробного APK повторная установка на A10 зависла: `adb install` и `pm install` не завершались, `packages.xml` не обновлялся. Обычные `pm path` и shell отвечали, launcher был на экране, `system_server` жив. Зависшие клиенты `adb install` / `uninstall` на компьютере сами установку не вернули. Чтобы снова поставить обычное приложение, A10 перезагружен. A9 не перезагружался. После загрузки: `RUNNING_UNLOCKED`, Wi-Fi связан, Bluetooth включён. Повторного зависания `system_server` после этой перезагрузки не было.

### Повторный снимок после перезагрузки

Сразу после загрузки и ещё раз после ожидания приложение снова увидело оба сопряжённых устройства неподключёнными: `isConnected=false`, HFP/A2DP/PBAP=`0`. Отключение снова не запускалось. Обратное подключение не запускалось: связи не было.

Живой disconnect/reconnect на A10 в этом повторе не выполнен. Контакты при реально подключённом телефоне на A10 в этом повторе не проверены.

Вердикт синхронизации контактов обычным приложением на A10 после этого повтора: **нет** для запуска pull. Прокси есть, методов pull/connect нет. Живой телефон приложение не увидело, поэтому появление контактов после связи тогда осталось непроверенным. Root не использовался.

После прогона Bluetooth включён, Wi-Fi как найден, сопряжения не снимались, пробный APK снят. Телефон приложением как подключённый не наблюдался.

## Повтор A10 с телефоном, вторая попытка

Вторая попытка только на A10 `192.168.1.7`, около 23:00 MSK. Без `adb root`. Проверка ADB/root синхронизации не запускалась. A9 не трогали. A10 не перезагружали: установка пробного APK на этот раз прошла. Подключённый телефон в этой попытке — не тот, что был единственным сопряжённым в первой пробе.

Проверка из обычного приложения `vad.dashing.a10liveprobe`, `targetSdk` 36. Сначала приложение подтвердило связь, поэтому отключение запускалось.

### Связь до отключения

Приложение увидело телефон подключённым: `isConnected=true`, HFP=`2`, A2DP=`2`. `getConnectedDevices()` HeadsetClient и A2dpSink содержали этот телефон. Второй сопряжённый телефон не подключён. Подключённый телефон — не тот, что был единственным сопряжённым в первой пробе. Adapter state на этот раз совпал: HFP=`2`, A2DP=`2`. PBAP у прокси=`0`, adapter PBAP=`0`, connectedDevices PBAP пустой. MAP=`0`.

Звонка не было, музыка не играла: `callState=0`, `musicActive=false`.

Контакты до отключения, с `READ_CONTACTS`: 0.

### PBAP при живой связи

Прокси `BluetoothPbapClient` выдался. На классе снова нет `connect`, `pullPhonebook` и `setPhonebook`: только `getConnectedDevices`, `getConnectionState`, `getDevicesMatchingConnectionStates`. Вызовы `pullPhonebook` и `connect` дали `NoSuchMethodException`. После попытки PBAP state остался `0`, контакты остались 0.

`com.adayo.bt` снова резолвит только экспортированные экраны, включая `com.adayo.ui.BT_CONTACT` → `HKBTMainActivity`. Отдельного sync action нет. Это наблюдение того прогона. Поздняя проверка ADB/root его перекрыла: найден экспортированный сервис `action.adayo.BTSERVICE` и команда `startDownload(1)`. См. раздел [Синхронизация контактов через ADB или root, A10](#синхронизация-контактов-через-adb-или-root-a10).

### Отключение

`BluetoothHeadsetClient.disconnect` вернул `true`. `BluetoothA2dpSink.disconnect` вернул `true`. Связь реально пропала: HFP и A2DP перешли в disconnecting (`3`), затем в `0`, пришёл `ACL_DISCONNECTED`, `isConnected=false`, списки connectedDevices пустые. Успех отключения: да.

Звонок и музыка в момент отключения не были активны, поэтому их обрыв не наблюдался. Звонок не начинали.

### Подключение обратно

`BluetoothHeadsetClient.connect` вернул `true`. У `BluetoothA2dpSink` метода `connect(BluetoothDevice)` нет. Связь реально вернулась: HFP `0→1`, затем `ACL_CONNECTED`, `isConnected=true`. Сразу после этого HFP ещё был connecting, A2DP ещё `0`. Через короткое время HFP стал `2`. Успех обратного подключения: да, по фактическому возврату ACL и `isConnected=true`, затем HFP connected.

После reconnect контакты снова 0. Повторная попытка PBAP снова упёрлась в отсутствующие методы, PBAP остался `0`.

### Восстановление после второй попытки

На снимке restore телефон был `isConnected=true`, HFP=`2`, A2DP ещё `0`. Уже после окончания пробы то же приложение получило broadcast A2DP `0→1→2`. A2DP вернулся чуть позже HFP. Bluetooth включён, Wi-Fi включён. Сопряжения не снимались. Контакты не очищались.

Клиент `adb uninstall` снова завис, но пакет с A10 уже снят: `pm path` пустой. Повторной перезагрузки не было. `system_server` остался жив.

Вердикт синхронизации контактов обычным приложением на A10 при живом телефоне: **нет**. Проверка через ADB или root — следующий раздел.

## Синхронизация контактов через ADB или root, A10

Проверка только на A10 `192.168.1.7`. A9 не трогали. Контакты вручную не очищались, сопряжения не снимались.

Перед pull root-снимок подтвердил, что телефон подключён: adapter `STATE_CONNECTED`, HFP `BTA_HF_CLIENT_OPEN_ST`, A2DP sink connected. Повторный Java-снимок: `isConnected=true`, HFP=`2`, A2DP=`2`, PBAP=`0`. Android `ContactsContract` = 0. Штатный UI читает свою базу `bt_db`, не `ContactsContract`; таблица `table_contacts` до команды была 0. Автозагрузка контактов в `com.adayo.bt` была выключена: `auto_download_contact=false`, `getAutoDownloadContacts=false`.

Установка обычного contacts-probe для прикладного снимка зависла и не завершилась. Пакет на ГУ не появился. Связь брали из root-снимка. Из этого не следует, что обычное приложение может вызвать `startDownload`: этот вызов из обычного приложения не проверялся.

### PBAP для привилегированного вызывающего

В процессе `app_process` от root класс `android.bluetooth.BluetoothPbapClient` содержит `connect(BluetoothDevice)` и `disconnect(BluetoothDevice)`, а также `getPriority` / `setPriority`. Метода `pullPhonebook` нет. Тот же набор у `IBluetoothPbapClient`: `connect`, `disconnect`, списки устройств, priority. `pullPhonebook` нет.

Это отличается от обычного приложения с `targetSdk` 36: там на том же классе видны только `getConnectedDevices`, `getConnectionState`, `getDevicesMatchingConnectionStates`.

Живой прокси профиля 17 процессу `app_process` не пришёл: `getProfileProxy` не завершился, `bindService` вернул `Unable to find app for caller`. Поэтому `connect` на живом PBAP-прокси из этого root-процесса вызвать не удалось. `IBluetooth` на этой прошивке не содержит `getProfileInterface`.

В `Bluetooth.apk` binder `PbapClientService` реализует `connect` и `disconnect`, но не `pullPhonebook`. Внутренний `pullPhonebook` есть только у PBAP-сервера `BluetoothPbapObexServer`, это не клиентский API.

### Pull и появление контактов

Через штатный binder `com.adayo.service.BTService` / `com.adayo.aidl.IBluetooth` pull запустился.

Root получил binder через `ServiceManager`. До команды: `getConnState=2`, HFP=`2`, A2DP=`2`, PBAP=`0`, контактов 0. `startDownload(1)` (`BTDownloadType.CONTACTS`) прошёл. Через несколько секунд `getDownloadState` стал `1` LOADING, `getContactListTotal` стал 65, adapter PBAP стал `2`. Сразу после короткого ожидания строки в базе ещё не были видны. Позже штатная база `bt_db`, таблица `table_contacts`, содержала 529 строк номеров, `getContactListTotal=457` контактов, `getDownloadState=4` SAVED, тип загрузки contacts. Android `ContactsContract` остался 0. После завершения PBAP снова `0`. Телефон остался `isConnected=true`, HFP=`2`, A2DP=`2`.

Повторный `startDownload(1)` уже из shell uid 2000 тоже прошёл: total на короткое время стал 0, затем снова вырос до 457 контактов, состояние снова SAVED. Это штатная перезагрузка списка. После неё база снова 529 строк номеров.

Контакты появляются в штатной базе Bluetooth ГУ `bt_db`, не в `content://com.android.contacts`. 457 — число контактов, 529 — число строк номеров.

### Чтение списка A10, 01.01.2027

Проверка на той же A10. Имена, номера, MAC и токены не записывались. До загрузки `getDownloadState` был `FINISHED` и `getContactListTotal=0`. После `startDownload(1)` состояние стало `SAVED`, список вырос. Из shell индексные `getContactName` / `getContactNumber` читали список; поиск имени и поиск номера по уже прочитанным строкам дали совпадение. Сумма `getContactCardNumberTotal` была больше числа контактов. Процесс TBox Monitor (не shell) получил binder `com.adayo.service.BTService` и вызвал `getContactListTotal`: то же число, что shell в ту же минуту. Повторный `startDownload` в этой проверке процесса Monitor не вызывался. `getContactName` / `getContactNumber` из процесса Monitor и `getContactCardNumber` откуда-либо не вызывались. Журнал звонков не читался.

### Команда sync `com.adayo.bt`

Команда sync есть: `IBluetooth.startDownload(int)`, плюс `getDownloadState`, `getContactListTotal`, `setAutoDownloadContacts`. Сервис `action.adayo.BTSERVICE` экспортирован, отдельного permission в манифесте нет. Binder зарегистрирован в `ServiceManager` как `com.adayo.service.BTService`.

Shell uid 2000 без root получил тот же binder, прочитал состояние и успешно вызвал `startDownload(1)`. Обычное приложение в этом шаге отдельно не ставилось: предыдущая установка зависла. Вызов `startDownload` из обычного приложения не проверялся.

У nFore есть свой PBAP API `reqPbapDownload` / `reqPbapDownloadToDatabase`, сервис `NfServicePbap` уже связан с `com.adayo.bt`. Отдельный nFore pull в этом прогоне не вызывался. Методы очистки `clearContactList`, `reqPbapCleanDatabase`, `reqPbapDeleteDatabaseByAddress` не вызывались.

### Сбой и восстановление

Повторный `app_process` с `ActivityThread.systemMain()` совпал с watchdog `system_server` (`Blocked in handler on PackageManager`). После рестарта `system_server` процесс Bluetooth не поднялся, `bluetooth_manager` пропал, `svc bluetooth enable` вернул null adapter. A10 перезагружен один раз. A9 не перезагружался. После загрузки телефон сам переподключился: HFP и A2DP connected. Контакты на тот момент ещё были 0, pull запускался уже после этого подтверждения связи.

### Итог ADB/root на A10

Синхронизация контактов через ADB/root на A10: **да**, если читать штатную базу `com.adayo.bt` `bt_db`. Через Android `ContactsContract`: **нет**. `pullPhonebook` для привилегированного вызывающего нет. `connect` у привилегированного `BluetoothPbapClient` есть, живой вызов из незарегистрированного root-процесса не выполнен. Pull запускается командой `startDownload(1)`; её вызвали из root и из shell uid 2000. Обычное приложение эту команду не вызывало.

Телефон оставлен подключённым. Bluetooth включён, Wi-Fi включён и `CONNECTED`. ADB снова uid 2000. Пробные APK не установлены. Временные jar и логи этой проверки с `/data/local/tmp` сняты.

## Синхронизация контактов через ADB, A9

Проверка только на A9 `192.168.1.128`, около 23:25–23:40 MSK. A10 не использовался. Контакты вручную не очищались, сопряжения не снимались. A9 не перезагружали: Bluetooth оставался пригоден.

Перед любой командой загрузки Java-снимок подтвердил, что телефон подключён: Bluetooth включён, целевой телефон `isConnected=true`. Остальные сопряжённые устройства `isConnected=false`. `dumpsys` в тот же момент показывал HeadsetClient Connected. `BluetoothAdapter.getProfileConnectionState(16)` снова вернул `0` при живом HFP, `getProfileConnectionState(11)` вернул `2`. `IBluetoothInterface.isPbapClientConnected` был `true`. `BluetoothAdapter.getProfileConnectionState(17)` в том же Java-снимке вернул `0`. Для признака PBAP на A9 надёжнее штатный binder, не adapter-метод. Android `ContactsContract` до команды: contacts/phones/raw = 0. Provider `content://com.android.bluetooth.pbapclient` на A9 нет.

### ADB и rootsvc

ADB на A9 — uid 2000 shell. `adb root` отказал: `adbd cannot run as root in production builds`. `su` нет. ADB root стать не может.

Служба `vad.dashing.rootsvc` установлена, abstract socket `@vad.dashing.rootsvc` слушает. Из shell `ping` прошёл: `ok=true`, server `1.1.2`, proto `1`. `hello`, `status` и `script.run` с телом `id` получили `forbidden` / `cap …`. uid 0 через ADB недоступен, shell не в allowlist, поэтому привилегированную команду через rootsvc из ADB выполнить нельзя. Процесс rootsvc не зависал.

### Штатная команда загрузки

На A9 нет сервиса `com.adayo.service.BTService` и нет `com.adayo.bt`. Команды A10 `startDownload` на A9 нет; её не вызывали.

Штатный телефон — `com.autopai.car.dialer` (`WT_BTPhone`, uid 1000). Экспортированный `com.autopai.car.dialer.action.CONTACTS` открывает UI. `ContactMangerService` экспортирован, в манифесте это bind-сервис; отдельной shell-команды загрузки у dialer не найдено.

Рабочий shell-путь — зарегистрированный сервис `wt.bluetooth`, дескриптор `com.openos.bluetoothexp.entity.IBluetoothInterface`, пакет `com.wt.wtbtservice` / `WT_TinnoveBtService`. У интерфейса есть `getContactSize()`, `getContacts()`, `getContactsByOffset(int,int)`, `isPhoneBookDownloaded()`, `getPhoneContactSyncState()`, `getAutoSyncPhoneBook()`, `setAutoSyncPhoneBook(boolean)`, `isPbapClientConnected()`, `isHeadsetClientConnected()`. Метода `startDownload` нет. Команда повторной синхронизации, доступная shell: `setAutoSyncPhoneBook(true)`.

Отдельно в том же APK есть `com.incall.serversdk.bluetooth.phone.IPhoneManager.reFreshContacts()`. Этот binder в `service list` не зарегистрирован, из shell его не вызывали.

Класс `android.bluetooth.BluetoothPbapClient` в процессе shell `app_process` содержит `pullPhonebook`, `pullVcardListing`, `setPhonebook`, `connect`, `disconnect`. Живой PBAP-прокси в этом шаге не запрашивали: штатный сервис уже отдавал контакты.

До команды штатное хранилище уже содержало контакты: `getAutoSyncPhoneBook=true`, `getContactSize=529`, `getContacts` вернул список из 529, `getContactsByOffset(0,3)` вернул 3, `isPhoneBookDownloaded=true`, `getPhoneContactSyncState=2`, PBAP connected, HFP connected. `getContactSize` считает строки «имя + номер», не число людей: 28.12.2026 на этой A9 в 529 строках было 526 непустых имён, 412 разных имён и 525 разных номеров. `getSyncContactsTotal` и `getSyncContactsDownload` остались 0 и во время обновления не менялись, пока `getContactSize` был 529. Для числа контактов использовать `getContactSize` / `getContacts`. Shell-запрос `content://nfore.db.provider/PhoneBookContent` строк не вернул. Второй аргумент `getContactsByOffset(offset, count)` — количество строк. Если `offset + count` больше размера, метод возвращает пустой список, не хвост.

### Запуск и результат

`setAutoSyncPhoneBook(true)` из shell uid 2000 вернул `true`, флаг остался `true`. Через ~2.5 с `getContactSize` стал 192, `isPhoneBookDownloaded=false`, `getPhoneContactSyncState=1`. Ещё через ~2.5 с размер снова 529, downloaded=`true`, syncState=`2`. Дальше около 25 с размер держался 529. Это штатная перезагрузка уже лежавшего списка, не создание контактов из пустого хранилища и не ручная очистка. Android `ContactsContract` после этого остался 0: contacts, phones и raw contacts пустые. Телефон остался `isConnected=true`, HFP connected, PBAP connected.

Контакты лежат в штатном хранилище Bluetooth ГУ, которое читается через `wt.bluetooth`, не в `content://com.android.contacts`.

### Итог ADB на A9

Синхронизация контактов через ADB на A9: **да** для штатного хранилища `wt.bluetooth` / `IBluetoothInterface`. Через Android `ContactsContract`: **нет**. Root для этого не нужен: shell uid 2000 читает список и вызывает `setAutoSyncPhoneBook(true)`. ADB root стать не может. rootsvc `ping` проходит, `script.run` из shell выполнить нельзя. Команды A10 `startDownload` на A9 нет. `getProfileConnectionState(16)` при живом HFP остался `0`. `getProfileConnectionState(17)` вернул `0`, пока `isPbapClientConnected` был `true`. Для числа контактов использовать `getContactSize` / `getContacts`.

Телефон оставлен подключённым. Bluetooth включён, Wi-Fi включён и связан. ADB uid 2000. Пробные jar и логи этой проверки с `/data/local/tmp` сняты. A10 не трогали. Перезагрузки не было.

## Синхронизация контактов

Вопрос пробы: может ли TBox Monitor дать действие автоматизации «синхронизировать контакты с уже подключённым по Bluetooth телефоном».

Краткий ответ: через PBAP-прокси и `ContactsContract` — нет. Через штатный сервис: на A9 `setAutoSyncPhoneBook(true)` из обычного приложения сработал (проба 29.12.2026), на A10 `startDownload` из обычного приложения не проверялся. На A9 при живом подключённом телефоне `ContactsContract` остался 0 после штатной связи и после обратного подключения, PBAP-прокси обычному приложению по-прежнему не выдан. Поздняя проверка ADB на A9 нашла в штатном хранилище `wt.bluetooth` уже 529 до команды; `setAutoSyncPhoneBook(true)` из shell uid 2000 перезапустил загрузку, размер вернулся к 529; `ContactsContract` остался 0. Это число строк «имя + номер», не людей (проба 28.12.2026). На A10 при живом подключённом телефоне обычное приложение тоже не записало контакты в `ContactsContract`, PBAP остался disconnected, методов pull нет. Отдельно на A10 команда `startDownload(1)` из root и из shell uid 2000 записала 457 контактов и 529 строк номеров в штатную базу `com.adayo.bt` `bt_db`; `ContactsContract` остался пустым.

Разница A9 и A10:

- **A9.** Класс `BluetoothPbapClient` содержит `pullPhonebook` / `pullVcardListing` / `setPhonebook`, но прокси профиля 17 обычному приложению не приходит (в первой пробе за 5 с, в повторе за 8 с), поэтому pull из процесса приложения вызвать нельзя. `BLUETOOTH_PRIVILEGED` обычному APK выдать нельзя; у штатного `com.autopai.car.dialer` (uid 1000, privileged) оно есть. Пакета `com.android.contacts` нет. В повторе с живым телефоном стек сам поднимал PBAP, приложение видело broadcast состояния, `ContactsContract` остался 0. Позже ADB uid 2000 прочитал штатное хранилище `wt.bluetooth`: до команды `getContactSize` уже был 529. Что считает это число — людей или номера — не установлено. `setAutoSyncPhoneBook(true)` перезапустил загрузку, размер вернулся к 529; `ContactsContract` остался 0. ADB root стать не может. rootsvc `ping` проходит, `script.run` из shell выполнить нельзя. Команды A10 `startDownload` на A9 нет. `getProfileConnectionState(16)` при живом HFP остался `0`. `getProfileConnectionState(17)` вернул `0`, пока `isPbapClientConnected` был `true`. Для числа контактов использовать `getContactSize` / `getContacts`.
- **A10.** Прокси `BluetoothPbapClient` обычному приложению выдаётся, в том числе без `BLUETOOTH_PRIVILEGED`, но на классе нет методов `connect` / `disconnect` / `pullPhonebook` / `setPhonebook`. У привилегированного classloader на том же классе есть `connect` / `disconnect`, `pullPhonebook` нет; root `app_process` PBAP-прокси не получил. Штатный UI: `com.adayo.bt` (uid 1000, privileged) и `com.adayo.phonelink`. У `com.adayo.bt` `BLUETOOTH_PRIVILEGED` granted. Во второй попытке с живым телефоном контакты в `ContactsContract` остались 0, PBAP остался disconnected. Позже `startDownload(1)` записал 457 контактов и 529 строк номеров в штатную базу `bt_db`; `ContactsContract` остался пустым. Штатный UI читает `bt_db`, не `ContactsContract`. Вызов `startDownload` из обычного приложения не проверялся.

`READ_CONTACTS` открывает только Android `ContactsContract`. На обоих ГУ `ContactsContract` остался пустым, а контакты лежат в штатном хранилище Bluetooth. `READ_CONTACTS` доступа к этому штатному списку не даёт. Этого недостаточно для запуска синхронизации. Публичного API синхронизации на обоих ГУ нет.

## Что ещё не проверялось

На обоих ГУ по-прежнему не проверялись:

- обрыв звонков и музыки на уже подключённом телефоне (в повторах A9 и A10 звонок и музыка не были активны);
- 2 минуты ожидания автоподключения после отключения;
- телефон вне зоны или с выключенным Bluetooth как отдельные сценарии (первая проба показала `connect`=`true` без связи, когда телефон не был подключён; отдельно «далеко / Bluetooth на телефоне выкл» не ставился);
- два телефона сразу;
- 10 циклов подключения/отключения;
- повтор после перезагрузки как отдельный пункт проверки (перезагрузка A10 была только восстановлением стенда);
- беспроводной CarPlay / Android Auto;
- штатный экран Bluetooth во время обрыва;
- смена уровня Wi-Fi при удалении от точки доступа;
- гашение точки доступа ГУ при включении клиентского Wi-Fi (точка доступа на старте была выключена).

Вызов `com.adayo.bt` `startDownload` из обычного приложения не проверялся: установка contacts-probe на A10 в том шаге зависла.

Интерфейсы заводских служб (`com.nforetek.bt`, `com.wt.wtbtservice`, `com.adayo.bt`) как замена скрытым `connect` / `disconnect` из обычного приложения не вызывались. Команда `startDownload` штатного `com.adayo.bt` проверялась отдельно через root и shell на A10, не из обычного приложения. Поздние пробы 28–29.12.2026 вызвали `wt.bluetooth` / `getContacts` и `setAutoSyncPhoneBook(true)` из обычного приложения без локального ADB.

## Состояние после работы

После первой пробы оба ГУ: Wi-Fi включён и связан, Bluetooth включён, устройства не подключены, контактов в провайдере 0. Пробные пакеты сняты.

После повтора A9: телефон оставлен подключённым, Bluetooth включён, Wi-Fi включён и связан, в `ContactsContract` 0, пробные APK с A9 удалены. Штатное хранилище Bluetooth в том прогоне не читали.

После первого повтора A10: приложение телефон подключённым не видело, пробный APK снят, A10 один раз перезагружали из-за зависшей установки.

После второй попытки A10: телефон оставлен подключённым, Bluetooth и Wi-Fi включены, контактов 0, пробный APK снят, повторной перезагрузки не было.

После проверки ADB/root на A10: телефон оставлен подключённым, Bluetooth и Wi-Fi включены. Контакты после `startDownload(1)` лежат в штатной базе `com.adayo.bt` `bt_db`; Android `ContactsContract` пуст. A10 один раз перезагружали после того, как Bluetooth не вернулся. ADB снова uid 2000. Пробные APK не установлены. Временные jar и логи этой проверки сняты.

После проверки ADB на A9: телефон оставлен подключённым, Bluetooth и Wi-Fi включены. Штатное хранилище `wt.bluetooth` снова содержало 529; Android `ContactsContract` остался 0. A9 не перезагружали. A10 не трогали. Пробные файлы этой проверки удалены.

## Реализация в Monitor 1.2.63

Плитки `wifiToggleWidget` / `bluetoothToggleWidget` и действия автоматизаций опираются на эти наблюдения. Подключение и отключение выбранного устройства: скрытые `BluetoothHeadsetClient.connect` / `disconnect` (профиль 16); отключение также вызывает `BluetoothA2dpSink.disconnect`. Ответ `true` успехом не считается. Для телефона успех подключения — `HeadsetClient.getConnectionState == 2`. Успех отключения проверяет и профили, и связь: Headset Client и A2DP Sink оба известны и disconnected, и связи больше нет либо оставшуюся связь держит прямая RFCOMM-связь Monitor именно с этим адресом. `isConnected()`, ACL и список связанных устройств входят в эту проверку связи. Прямая RFCOMM-связь Monitor с тем же адресом успех не отменяет: в пробе ACL поднимался, пока HFP ещё был connecting (`1`). Успех первого отключения и повтора один. Чужая оставшаяся связь — ошибка «связь осталась», в том числе у сопряжённого устройства без телефонных профилей. Если прокси профиля есть, но служба за ним не подключена, `getConnectionState` в AOSP возвращает `0`; это не считается «отключено». Скрытое поле `mService` для этой проверки не читается: отключение принимается только когда слушатель профиля подключён и публичный список устройств или состояние профиля адаптера согласуется с ответом `0`. На Android 9 `getProfileConnectionState(16)` может вернуть `0` и при живом звонковом профиле, поэтому сверка с адаптером не ловит отключённую службу звонкового профиля. Ложный успех наблюдался только когда отвязана лишь служба звонков, музыкальный профиль выключен и открыта прямая связь Monitor с этим же телефоном. Если телефон ещё связан, проверка оставшейся связи всё равно возвращает ошибку. Скрытый `BluetoothDevice.disconnect` не вызывается: в AOSP 9–12 этого метода нет, на ГУ он не проверялся. Неизвестное состояние профиля (прокси ещё не выдан, вызов упал) не считается «отключено»: действие ждёт службу или возвращает ошибку. Сигнал «хоть одно устройство» по-прежнему смотрит на связь. Когда телефон не был подключён, `connect` может вернуть `true` без профиля; тогда действие завершается таймаутом 15 с. Для выбранного ELM327 Monitor вызывает свой `Elm327Manager.start` / `stop`; если ELM327 выключен в настройках, действие сразу возвращает ошибку. Выключение радио ждёт `STATE_OFF`, включение — `STATE_ON`. Приёмник `ACL_*` и `BOND_STATE_CHANGED` регистрируется как exported: на API 28 `NOT_EXPORTED` отбрасывает эти protected broadcasts от процесса Bluetooth.

Синхронизация контактов: на A9 Monitor вызывает `wt.bluetooth` из своего процесса, без localhost ADB; сначала `isHeadsetClientConnected`, затем `setAutoSyncPhoneBook(true)`; успех только если была видна перезагрузка списка. Команду A10 `startDownload` на A9 не вызывают. A10: localhost ADB, `com.adayo.service.BTService`, сначала `getConnState == 2`, затем `startDownload(1)`; успех только после наблюдаемого изменения состояния или числа и последующего `SAVED`. Повторный sync не принимает старый `SAVED`. Контакты остаются в штатном хранилище Bluetooth ГУ, не в Android `ContactsContract`. Чтение списка само pull не запускает. На A10 список и поиск по имени Monitor читает из своего процесса через `com.adayo.service.BTService`; журнал звонков на A10 не поддерживается.

Пробы 28–29.12.2026 на A9: обычное приложение со своим uid получило binder `wt.bluetooth` и вызвало `getContactSize` / `getContacts` / `getCallLogs` и `setAutoSyncPhoneBook(true)` без локального ADB. `setAutoSyncPhoneBook(true)` вернул `true` за 9–10 мс; через 0,25 с размер 0, `isPhoneBookDownloaded=false`, sync state `-1`, затем `1`; книга снова готова через 7,1 с и, после перезагрузки ГУ, через 9,4 с. Чтение всей книги 10–17 мс, журнала до 1 мс, загрузка классов штатного APK 56–67 мс. После синхронизации размер снова 529, `isPhoneBookDownloaded=true`, sync state `2`. `phoneTime` — `long` Unix ms. `callLogType`: 1 входящий, 2 исходящий, 3 пропущенный. Поведение книги после отключения телефона в тех пробах не снималось. Разработчику DCL: [DCL_BLUETOOTH_CONTACTS_RU.md](DCL_BLUETOOTH_CONTACTS_RU.md).
