# Контакты и журнал звонков Bluetooth для DCL

Инструкция для разработчика Dashing Club Launcher. Как на головном устройстве Jetour Dashing читать телефонную книгу и журнал звонков и как запускать повторную загрузку книги. Персональных данных здесь нет: только служба, методы, поля и коды.

Связанные документы: доступ DCL к API Monitor — [DCL_LOCAL_API_ACCESS_RU.md](DCL_LOCAL_API_ACCESS_RU.md); пользовательские запросы External API — [EXTERNAL_API_USER_GUIDE_RU.md](EXTERNAL_API_USER_GUIDE_RU.md); наблюдения стенда — [HEAD_UNITS_WIFI_BLUETOOTH_RU.md](HEAD_UNITS_WIFI_BLUETOOTH_RU.md).

TBox Monitor отдаёт те же данные по HTTP: `GET /v1/phone/contacts`, `GET /v1/phone/calls`, `POST /v1/phone/contacts/lookup`. Этот файл описывает штатные службы A9 и A10, если DCL читает их сам.

## Где лежат контакты

На A9 и на A10 Android `ContactsContract` (`content://com.android.contacts`) пустой: contacts, phones и raw contacts. `READ_CONTACTS` к штатной книге Bluetooth доступа не даёт. Пакета `com.android.contacts` на A9 нет.

Книга и журнал лежат в штатном хранилище Bluetooth головного устройства.

| ГУ | Служба | Пакет | Чтение из обычного приложения |
|---|---|---|---|
| A9 | binder `wt.bluetooth`, дескриптор `com.openos.bluetoothexp.entity.IBluetoothInterface` | `com.wt.wtbtservice` | подтверждено: `getContacts()`, `getCallLogs()`, `setAutoSyncPhoneBook(true)` |
| A10 | `com.adayo.service.BTService` / база `bt_db` | `com.adayo.bt` | 01.01.2027: из процесса Monitor подтверждён `getContactListTotal`, число то же, что в shell. Имена и номера по индексу читали только из shell; из процесса приложения эти вызовы на ГУ ещё не проверялись. Журнал звонков Monitor на A10 не читает |

Команды A10 `startDownload` на A9 нет.

## Binder A9 без локального ADB

Обычное приложение со своим uid, `minSdk=28`, `targetSdk=36` получает службу и вызывает методы. Shell uid 2000 и localhost ADB для этого не нужны. Проверено 28–29.12.2026 двумя временными APK на A9 `X50`. Тот же путь использует TBox Monitor; вызов именно из процесса Monitor на ГУ ещё не проверялся.

1. `android.os.ServiceManager.getService("wt.bluetooth")` — скрытый API, на этой A9 обычному приложению доступен.
2. Путь APK: `PackageManager.getApplicationInfo("com.wt.wtbtservice", 0).sourceDir`.
3. `PathClassLoader` этого APK, класс `com.openos.bluetoothexp.entity.IBluetoothInterface$Stub`, метод `asInterface(IBinder)`.
4. Дальше вызовы через reflection: классы AIDL в APK Monitor и DCL не входят.

`ActivityThread.systemMain()` не вызывать.

Перед чтением: `isHeadsetClientConnected()`. Если `false`, телефона на HFP нет.

Книга готова, когда `isPhoneBookDownloaded()==true` и `getPhoneContactSyncState()==2`. Журнал готов, когда `getCallLogsSyncState()==2`. Пока синхронизация идёт, размер может стать 0, `downloaded` — `false`, sync state — `-1` или `1`.

Чтение списка само загрузку не запускает. `setAutoSyncPhoneBook`, `onlyPullCallLog` и `startDownload` для чтения не вызывать.

## Методы и поля A9

Число строк книги: `getContactSize()`. Это строки «имя + номер», не число людей. На стенде было 529 строк: 526 с именем, 412 разных имён, 525 разных номеров.

Полный список: `getContacts()` → `List` объектов с полями:

| Поле | Тип | Смысл |
|---|---|---|
| `contactName` | `String` | имя; может быть пустым |
| `phoneNumber` | `String` | один номер этой строки |
| `stripSeparatorsNumber` | `String` | номер без разделителей; заполнен у всех 529 строк |

У класса есть и поля `allNumber`, `photoData`: через binder на стенде они пустые у всех строк. Все номера человека собирать по строкам, фото этим путём нет.

Одна строка — одна пара. У человека с двумя номерами две строки.

`getContactsByOffset(offset, count)`: второй аргумент — **количество** строк, не конечный индекс. `(3, 3)` возвращает строки 3..5. Если `offset + count` больше `getContactSize()`, метод возвращает **пустой список**, не хвост. `(0, 0)`, отрицательная длина, отрицательный offset и offset за концом тоже дают пустой список. Хвост читается только когда `count` не больше остатка: `count = min(page, size - offset)`. Проще и уже измерено: один `getContacts()` — 10–17 мс на 529 строк. Загрузка классов штатного APK занимает ещё около 60 мс, поэтому `PathClassLoader` создавать один раз, не на каждый запрос.

Журнал: `getCallLogSize()`, `getCallLogs()`. Порядок `getCallLogs()` на стенде — от новых к старым.

Класс записи журнала `com.openos.bluetoothexp.entity.CallLog`:

| Поле | Тип | Смысл |
|---|---|---|
| `callLogName` | `String` | имя; часто пустое, из книги само не подставляется |
| `phoneNumber` | `String` | номер |
| `callLogType` | `int` | тип звонка |
| `phoneTime` | `long` | Unix-время в миллисекундах, не строка даты |
| `stripSeparatorsNumber` | `String` | номер без разделителей |

`callLogType` сверен со штатным экраном журнала `com.autopai.car.dialer`:

| Код | Смысл |
|---|---|
| 1 | входящий |
| 2 | исходящий |
| 3 | пропущенный |

Других кодов на стенде не было. Это те же значения, что у Android `CallLog.Calls`.

`phoneTime` — эпоха, часового пояса в значении нет. На штатном экране ближние записи показаны как `HH:MM`, более старые — как `yyyy-MM-dd`.

После чтения повторить проверки HFP, готовности и размера. Если размер изменился или не равен числу полученных строк, снимок считать неготовым.

## Binder A10 без локального ADB

На A10 службы `wt.bluetooth` нет. Binder зарегистрирован как `com.adayo.service.BTService`, дескриптор `com.adayo.aidl.IBluetooth`, пакет `com.adayo.bt`. 01.01.2027 процесс TBox Monitor (не shell) получил этот binder и вызвал `getContactListTotal`: число совпало с вызовом из shell в ту же минуту. Тот же in-process путь использует Monitor для списка и поиска по имени. Локальный ADB для чтения списка не нужен. `ActivityThread.systemMain()` не вызывать.

1. `android.os.ServiceManager.getService("com.adayo.service.BTService")`.
2. Путь APK: `PackageManager.getApplicationInfo("com.adayo.bt", 0).sourceDir`.
3. `PathClassLoader` этого APK, класс `com.adayo.aidl.IBluetooth$Stub`, метод `asInterface(IBinder)`.
4. Дальше вызовы через reflection: классы AIDL в APK Monitor и DCL не входят.

Перед чтением: `getConnState()==2`. Книга готова только когда телефон подключён и `getDownloadState()==4` (`SAVED`). Состояние `FINISHED` (`2`) с нулём контактов — книга не готова. Пустая книга при выключенной автозагрузке по-прежнему требует отдельный `contacts_sync` / `startDownload(1)`. Чтение списка само загрузку не запускает.

Число контактов: `getContactListTotal()`. Индекс с 0. Имя: `getContactName(i)`. Основной номер: `getContactNumber(i)`. У части контактов больше одной карточки: сумма `getContactCardNumberTotal` больше числа контактов. Если методы карточек есть, для каждого индекса читать `getContactCardNumberTotal(i)` и `getContactCardNumber(i, card)` и отдавать одну строку на номер. Живого вызова `getContactCardNumber` ещё не было: порядок аргументов и отсчёт `card` с 0 не подтверждены. Поэтому Monitor всегда берёт основной номер из `getContactNumber(i)`, а карточки только добавляет; пустая карточка или ошибка её вызова основной номер не убирает. После обхода снова сверить `getContactListTotal` и `getDownloadState`. Если число или состояние изменились, снимок считать неготовым.

Журнал звонков на A10 этим путём Monitor не отдаёт.

## Синхронизация A9 без ADB

`setAutoSyncPhoneBook(true)` из процесса обычного приложения служба принимает и возвращает `true`. Книга перезагружается: размер падает до 0, затем снова набирается. Успех — видна перезагрузка, затем снова `isPhoneBookDownloaded()==true` и `getPhoneContactSyncState()==2`. Прежний размер не условие: на телефоне могли добавить или удалить контакты. На стенде sync state шёл `2` → `-1` (через 0,25 с) → `1` → `2`; размер возвращался к 529 чуть раньше, чем `downloaded`, поэтому одного размера мало. Повторная загрузка уже лежавшего списка из 529 строк заняла 7,1 и 9,4 с, второй раз — после перезагрузки ГУ. Это не создание книги из пустого хранилища.

Прошлый успех (`downloaded` и sync `2` до команды) сам по себе успехом новой команды не считается: должна быть видна перезагрузка списка.

Чтение во время загрузки получает неготовое состояние. Имеет смысл подождать sync `2` и перечитать `getContacts()`.

## Отключение и смена телефона

В записях `Contact` и `CallLog` нет адреса телефона. Что служба отдаёт сразу после отключения или смены телефона, на стенде не проверялось. Перед каждым показом сохранённого списка проверять `isHeadsetClientConnected()`, при отключении или смене телефона его выбрасывать и читать заново.

## External API Monitor

Если DCL уже ходит в Monitor с токеном, отдельный binder не обязателен.

- Токен тот же, что для остальных `/v1/...`. Тумблер «Опасные команды» на эти три чтения не действует. `contacts_sync` по-прежнему класс `dangerous`.
- Запросы доступны с ГУ и из локальной сети. TLS нет.
- `GET /v1/phone/contacts` — необязательные `offset` и `limit` (1…5000).
- `GET /v1/phone/calls` — необязательный `limit` (1…500).
- `POST /v1/phone/contacts/lookup` с JSON `{ "name": "...", "limit": 5 }` — имя не кладётся в URL.
- Ответы с `Cache-Control: no-store`.
- Неизвестное ГУ: `501 not_supported`. На A10 тот же код у `GET /v1/phone/calls`. Список и поиск по имени на A10 поддерживаются.
- Нет HFP: `409 phone_not_connected`. Книга ещё не готова: `409 phonebook_not_ready`. Штатной службы нет или она не ответила: `503 phonebook_unavailable`. Ответа нет за 8 с: `503 phonebook_loading` с `Retry-After: 3`.
- Monitor держит прочитанное в памяти: книгу до 10 минут, журнал до 30 с. Смена телефона, числа строк или завершённый `contacts_sync` сбрасывают это раньше. Если между страницами изменился `readAt`, начать с `offset=0`.

Имена и номера в журналы Monitor не пишутся. Клиент DCL тоже не должен писать их в свой лог.

## Что не использовать

- Android `ContactsContract` и `READ_CONTACTS` как источник книги ГУ.
- `content://nfore.db.provider/PhoneBookContent` — shell-запрос строк не вернул.
- PBAP `pullPhonebook` из обычного приложения на A9: прокси профиля 17 приложению не приходит.
- Чтение `bt_db` через root.
- Вызов A10 `startDownload` на A9.
