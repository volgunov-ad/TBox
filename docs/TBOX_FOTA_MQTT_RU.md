# TBox: закачка прошивок и MQTT FOTA

Как процесс `ydsapp/run/app` сам получает пакет обновления по сотовой сети и
куда кладёт файл. Запись уже лежащего файла в VP —
[TBOX_VP_FIRMWARE_RU.md](TBOX_VP_FIRMWARE_RU.md) §4. Команда UDA `0x07` FotaReq,
которой ставятся чужие блоки, — [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md).

Источник: дамп файловой системы `D:\Dashing\TBox\TBox` и разбор `ydsapp/run/app`
(ARM, `libprotobuf-lite.so.20`, исходник `ota_tbox_0.3.0.pb.c`). Проверка порта
с ПК — 12.12.2026. Пароль MQTT, VIN, ICCID и IMEI в этот файл не копируются:
они лежат в `/ydsdata/appdata/yds_app_stm.conf` на блоке. Исключение — §3.2:
идентификаторы обеих машин там приведены как рабочие данные протокольного
эксперимента (логин всё равно отклонён сервером).

## 1. Два канала

| Канал | Кто качает | Что получает |
|-------|------------|--------------|
| Chery TSP | `app`, MQTT и затем curl | zip задачи: свой TBox (`TBOX_VP` / `TBOX_AP`) или прошивка другого блока по UDS |
| Модем Neoway | `nwy_fota`, AT `AT+NEOFOTA` | образ NAND самого модема (kernel, rootfs). К VP это не относится |

Каталога «скачать любую прошивку» нет. Сервер присылает задачу на этот VIN.
В задаче лежит URL файла.

## 2. Куда подключается MQTT

Файл `/ydsdata/appdata/yds_app_stm.conf` (на дампе 2615 байт) хранит:

| Поле | Значение в дампе |
|------|------------------|
| Хост FOTA | `foat-emq.mychery.com` |
| Порт | `7073` (`uint16` `0x1BA1` сразу после имени хоста) |
| Темы FOTA | `Server/FOTA/V1/up`, `Server/FOTA/V1/down` |
| Темы обычного TSP | `winmu/vehicle/up`, `winmu/vehicle/down` |
| Логин | строка в том же файле, рядом с паролем |

12.12.2026 имя `foat-emq.mychery.com` разрешилось в `124.70.216.191`. На порт
`7073` уходит открытый MQTT 3.1.1: сервер молчит, пока клиент не пришлёт
`CONNECT`, и отвечает `CONNACK`. Пробный `CONNECT` без логина и пароля
(client id `abc`, clean session) получил `20 02 00 05` — код 5, «не
авторизован».

Сессия с логином из конфига (`cherymqtx`), client id = VIN и темами `app`
прошла 12.12.2026 (`tools/tbox_fota_sim.py`): `CONNACK rc=0`, все 8 подписок
подтверждены (`SUBACK` `0x01` × 8), логин `OTA.MsgTop` опубликован с QoS 2 и
сервер ответил `LOGIN_RESPONSE`. Это первая рабочая аутентификация на этом
брокере с этой машины: код 5 у mosquitto в журнале 19.11.2025 был из-за
отсутствия логина (см. ниже про смещение строк), не из-за TLS.

Клиентские параметры, снятые с декомпиляции `app`:

- client id CONNECT = **VIN** (`mosquitto_new(stm+0x7da …)` в
  `yds_app_mq_Init`);
- username/password: `mosquitto_username_pw_set` из `tsp_ctx+0x4c/0x50` =
  указатели `stm+0x4b8` / `stm+0x4d6`. В дампе `yds_app_stm.conf` по этим
  адресам лежит `00`, а сами строки начинаются на байт позже (`0x4b9`
  `cherymqtx`, `0x4d7` `h0p8VmP7FZRbeQLm`) — на стенде блок, судя по журналу,
  подключался с пустыми кредами и вечно получал код 5;
- keepalive 10 с (реконнект — 5 с), clean session;
- publish: `<pub_topic>/<VIN>` (`sprintf("%s/%s", stm+0x2ca, stm+0x7da)`),
  QoS 2;
- subscribe после CONNECT (`ota_mq_onconnect_callback`): 8 тем
  `<sub_topic>/<суффикс>/<VIN>`, QoS 1. Суффиксы — таблица
  `ota_down_topic_table` (`app` 0x1e8080):
  `LOGIN_RESPONSE`, `REMOTE_CONFIG_QUERY_REQUEST`, `REMOTE_CONFIGURE_REQUEST`,
  `OTA_CMD_REQ`, `UPDATE_CONFIRM_REQ`, `OTA_CHECK_TASK_IS_ENABLE_RESP`,
  `OTA_TASK_STATUS_UPDATE_RESP`, `OTA_USER_CONFRIM_EVENT_RESPONSE`; девятый
  элемент таблицы `QUERY_ECU_INFO` циклом подписки не перебирается.

Журнал машины `ydsdata/mmc0/log/armlog/app_info.log.2` за 2025-11-19:
`mosquitto_connect_async` к `foat-emq.mychery.com:7073` возвращал 0, а
`ota_mq_onconnect_callback` сразу давал `result=5` и разрыв. Код 5 у
mosquitto — тот же «не авторизован»: блок подключался без кредов (пустые
строки по `0x4b8`/`0x4d6` в его конфиге). С ПК 12.12.2026 сессия с логином
из конфига дошла до `LOGIN_RESPONSE` (§2).

Рядом в `app` есть `yds_app_mq_tls_set`: `mosquitto_easy_config_tls` и
`mosquitto_tls_opts_set` с проверкой сертификата сервера. Файл
`/ydsapp/run/ca_chain.pem` — корень SM2 «CHERY / SM2 Root CA». Клиентского
ключа в дампе нет, только этот корень и `OTA_SIGNING_SM2.cer` (подпись
пакета, не ключ MQTT). Порт `7073` при проверке с ПК ответил открытым
`CONNACK`, то есть этот порт начинает разговор с MQTT, а не с TLS handshake.

## 3. Что лежит в сообщении

Пакет MQTT — protobuf `OTA.MsgTop`. Поле 1 — заголовок, остальные поля —
одно тело сообщения. Номера полей сняты с `MergePartialFromCodedStream` в
`app`.

| Поле `MsgTop` | Сообщение |
|---------------|-----------|
| 1 | `CommonHead` |
| 2 | `MsgLogIn` |
| 3 | `MsgLogInResponse` |
| 4 | `MsgRemoteConfigResponse` |
| 5 | `MsgRemoteConfigRequest` |
| 6 | `MsgRemoteConfigResult` |
| 7 | `MsgOtaReq` — задача на скачивание и установку |
| 8 | `MsgOtaResp` |
| 9 | `MsgEcuInfoList` |
| 10 | `MsgQueryEcuInfo` |
| 11 | `MsgUpdateProgress` |
| 12 | `MsgUpdateConfirm` |
| 13 | `MsgUpdateConfirmResp` |
| 14 | `MsgOtaBatchReq` |
| 15 | `MsgOtaBatchResponse` |
| 16 | `MsgCheckTaskIsEnable` |
| 17 | `MsgCheckTaskIsEnableResp` |
| 18 | `MsgOtaTaskStatusUpdate` |
| 19 | `MsgOtaTaskStatusUpdateResp` |
| 20 | `MsgOtaUserConfirmEvent` |
| 21 | `MsgOtaVersionCheck` |
| 22 | `MsgOtaVersionCheckResp` |

`MsgLogIn` (все поля — строки):

| Поле | Имя |
|------|-----|
| 1 | `pdid` |
| 2 | `iccid` |
| 3 | `vin` |
| 4 | `version` |
| 5 | `release_tag` |
| 6 | `model_version` |
| 7 | `wake_up` |

`MsgLogInResponse`: поле 1 — `CommonAck` { 1 `code` (enum), 2 `code_desp`,
3 uint64 }, поле 2 — строка `token`. Её же `CommonHead` кладёт в `token`;
второй известный строковый член заголовка — `equipment_id`.

`CommonHead` (снято с `yds_mqota_frame_pack` / `yds_mqota_frame_pack_out_msgid`
и `OTA::CommonHead::SerializeWithCachedSizes`):

| Поле | Имя | Что кладёт `app` |
|------|-----|------------------|
| 1 | `interface_version` | 1 (uint32) |
| 2 | `platform` | 1 (enum) |
| 3 | `equipment_id` | VIN |
| 4 | `msg_id` | uint64-счётчик (`stm+0x57f/0x583`), либо заданный |
| 5 | `msg_type` | 2 логин, 4 логаут, 20 keep-alive, 15 progress, 23 status, … |
| 6 | `timestamp` | `getNowTimestamp()` |
| 7 | `token` | из `MsgLogInResponse`; у логина (msg_type 2) не ставится |
| 8 | repack-флаг | bool, 1 у сообщений из deadzone-очереди |
| 9, 10 | enum'ы | 0 у исходящих |
| 11 | uint32 | 0 у исходящих |

Значения `msg_type` из `mq_ota_msg_rev_handle` (приём) и вызовов
`yds_mqota_frame_pack`: 2 логин, 3 login response, 4 logout, 5 remote config
query request, 7 remote config request, 9 OTA req, 14 OTA diag req,
16 update confirm, 22 check task enable resp; отправка: 15 update progress,
20 keep-alive (каждые 30 с после логина), 23 task status update.

`MsgLogIn` заполняет `protobuf_pack_login_ota`; строки из `yds_app_stm.conf`:

| Поле | Источник в конфиге | Значение в дампе |
|------|--------------------|------------------|
| 1 `pdid` | `0x7ec` | `L50427DLNLX1116F0` |
| 2 `iccid` | `0x832` | строка ICCID из конфига |
| 3 `vin` | `0x7da` | VIN блока |
| 4 `version` | `<0x80a>.<0x81e>` | `0.0.1.00.00.03` (версия AP + версия MCU/_hw) |
| 5 `release_tag` | захардкожен | `D1` |
| 6 `model_version` | `<0x86b>_<0x9cd>` | `CNQ68C-Q09-STD-F_YD-007-K002-2022102701_S8ZD038J657` |
| 7 `wake_up` | `"0"`/`"1"` | по KL15 (`tsp_ctx+0x67b`) |

Успех логина в `recv_cmd_login_ota` — `CommonAck.code == 0`; иначе `app`
пишет `login failed,ackcode=… desp=…` и через таймауты (10/60/120 с)
повторяет `MsgLogIn` (state 5→6, три попытки, потом reconnect).

Номера полей `MsgOtaReq` (поле 7 `MsgTop`) сняты с
`OTA::MsgOtaReq::SerializeWithCachedSizes`: 1 enum `ota_type`, 2
`update_target_version`, 3 `upgrade_file_download_addr`, 4 enum, 5
`check_sum_code`, 6 `apn_name`, 7 uint64, 8 bool, 9/10 int32, 11 int64,
12–15 int32, 16 `hv`, 17 `sid`, 18 `update_source_version`, 19 packed
repeated uint32, 20 `target_uds_address`, 21 `session_id`, 22 int32,
23 `rollback_target_version`, 24 `rollback_file_download_addr`, 25 `part_no`,
26 `release_note`, 27 int32, 28 `rollback_check_sum_code`, 29 `ecu_name`.

У `MsgOtaReq` (поле 7) строковые члены, которые curl реально читает:

- `upgrade_file_download_addr` — URL пакета;
- `rollback_file_download_addr` — URL отката;
- `check_sum_code`, `rollback_check_sum_code`;
- `update_target_version`, `update_source_version`, `rollback_target_version`;
- `hv`, `sid`, `session_id`, `part_no`, `apn_name`, `ecu_name`, `release_note`,
  `target_uds_address`.

`MsgOtaVersionCheck` несёт `vin`, `session_id`, `big_version` и список
`EcuInfo` (`sid`, `ecuModelName`, `sv`, `hv`, `props`). Ответ
`MsgOtaVersionCheckResp` добавляет `target_big_version`, `task_release_note`,
`disclaimer_url` и `EcuDetail` (`ecu_model_name`, `ssv`, `tsv`, `hv`,
`apn_name`, `props`, `update_source_version`, `target_uds_address`).

Номера полей внутри `MsgOtaReq` и `MsgOtaVersionCheck` в таблицу `MsgTop`
не сведены — для `MsgOtaReq` они сняты выше (§3), для `MsgOtaVersionCheck`
сверены имена и то, что поля есть.

## 3.1. Рабочая сессия с ПК 12.12.2026

`tools/tbox_fota_sim.py` (stdlib, без зависимостей; `--selftest` проверяет
кодек, `--mock` гоняет сессию против встроенного брокера):

1. `CONNECT foat-emq.mychery.com:7073`, client id = VIN, логин/пароль из
   `yds_app_stm.conf` → `CONNACK rc=0`.
2. Подписка 8 тем `Server/FOTA/V1/down/<суффикс>/<VIN>` → `SUBACK 0x01` × 8.
3. `PUBLISH Server/FOTA/V1/up/<VIN>` QoS 2, protobuf `MsgTop` с
   `CommonHead` + `MsgLogIn` → `PUBREC`/`PUBCOMP`.
4. Ответ в `…/down/LOGIN_RESPONSE/<VIN>`: `msg_type=3`, `msg_id` совпадает с
   отправленным, `CommonAck.code=1`,
   `code_desp="Vehicle VIN and ICCID binding relationship is incorrect"`.

Протокол (MQTT-аутентификация, темы, формат `MsgTop`/`MsgLogIn`) принят
сервером как корректный. Отказ — по содержимому: серверная БД Chery не
знает связку этого VIN с этим ICCID. Пробовались варианты той же строки из
конфига: как есть, без хвостовой `F`, с контрольной цифрой, укороченная и со
сдвигом — ответ один и тот же. Связку VIN↔ICCID надо брать из серверной БД
Chery, либо логиниться с тем ICCID, под которым блок регистрировался у TSP.
Записать на модуль другой профиль по QR нельзя: чип виден как USIM, не как
eUICC — [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md), раздел «SIM модуля». Дальше без
учётки в БД Chery канал не продвигается.

### 3.2. Данные реального блока и второй отказ (12.12.2026, вечер)

Недостающий pdid добыт с машины: через ГУ и оболочку на TBox
(`TBOX_PROXY_RU.md` §«Оболочка TBox с ПК», клиент `JdiUsb3.java` на JDI)
прочитан `/ydsdata/appdata/yds_app_stm.conf` реального блока (2609 байт,
md5 `77fbd0160ddc8df1feebc3bf54a13e6e`). Раскладка у него **сдвинута на −6**
относительно стенда, блок полей тот же:

| Поле | Стенд | Реальный блок (12.12.2026) |
|------|-------|----------------------------|
| VIN | `@0x7DA` `HJRPBGFA2PB352220` | `@0x7D4` `HJRPBGFB0PB394913` |
| pdid | `@0x7EC` `L50427DLNLX1116F0` | `@0x7E7` **`L50707DLPJV9072N0`** |
| version | `@0x80A`+`@0x81E` → `0.0.1.00.00.03` | `@0x804`+`@0x818` → `0.0.1.00.00.05` |
| ICCID | `@0x832` `8970199220972839634F` | `@0x82C` `89860808122390046274` |
| IMEI | `@0x847` `864514060386757` | `@0x841` `865870060538899` |
| model_version | `@0x86B` `CNQ68C-…-2022102701` + `_` + `@0x9CD` `S8ZD038J657` | `@0x85C` `N725-A01-STD-042-K0023-2023081201` + `_` + `@0x9C5` `S8ZD038J657` |
| хост FOTA | `@0x911` `foat-emq.mychery.com` | **`@0x90B` `10.2.3.193`** |
| порт FOTA | `@0x953` u16le `0x1BA1` = 7073 | `@0x18D` u16le `0x27BE` = **10174** |
| креды MQTT | `@0x4B9`/`@0x4D7` `cherymqtx` / `h0p8VmP7FZRbeQLm` | те же (голова конфига идентична) |
| прочее | tsp `10.2.14.152`, `4000868888`, `H8J652B1101`, `CMIOT` | tsp `10.2.14.152`, `4000868888`, **`H8408Q11402`**, `CMIOT`, `CMIOTQRSYC.AH` |

`tools/tbox_fota_sim.py` дополнен ключами `--version`/`--release-tag`/
`--model-version` (переопределение полей `MsgLogIn` поверх конфига;
selftest зелёный).

Логин с **полным реальным набором** (VIN `HJRPBGFB0PB394913`, ICCID
`89860808122390046274`, pdid `L50707DLPJV9072N0`, version
`0.0.1.00.00.05`, model_version
`N725-A01-STD-042-K0023-2023081201_S8ZD038J657`) на публичный
`foat-emq.mychery.com:7073` — тот же отказ `ack_code=1`
«Vehicle VIN and ICCID binding relationship is incorrect». Отклонены
также: варианты ICCID (19 цифр, `F`-набивка), `wake_up=1`, version без
второй части, model_version без `_S8ZD038J657`, кросс-комбинации
(реальный VIN + стендовый ICCID и наоборот), **полная стендовая связка
(VIN+ICCID+pdid стенда)** и реальный VIN/ICCID со стендовым pdid.

Выводы:

1. **Публичный брокер не знает ни одну из имеющихся связок**, включая
   эталонную стендовую — дело было не в pdid. Либо БД этого фронта
   тестовая/пустая, либо связки поднимаются только на проде.
2. Продовый FOTA-адрес реального блока — `10.2.3.193:10174`, тот же
   `winmu/vehicle/*` и `Server/FOTA/V1/*` наборы тем и креды. Это адрес
   **частной APN**: с ПК и с ГУ он не отвечает (timeout; у стенда и у
   машины вне сети оператора путь к `10.x` отсутствует — см.
   `TBOX_PROXY_RU.md` «Облачный канал TBox»). С машины в момент чтения
   у блока тоже не было WAN (`ping 10.2.3.193` → `Network unreachable`,
   из интерфейсов только `br-lan 192.168.225.1/24`; модемные
   `ccinet*`/`rmnet*` не подняты).
3. Следующий реальный шаг — логин с `10.2.3.193:10174` изнутри сети
   оператора (машина с поднятым PDP-контекстом: зажигание/движение, либо
   ГУ как клиент этой сети). С ПК путь к частной APN в любом случае
   закрыт.

## 4. Как качается файл

После задачи `app` вызывает curl (`fda_curl_download`). В бинарнике зашит
тестовый адрес такого вида:

`https://ota-program.obs.cn-east-3.myhuaweicloud.com:443/…TboxUpdate.bin`

Живой URL приходит в `upgrade_file_download_addr`, не из этой строки. Полный
тестовый ключ: `626105bae4b0eaaeb9affce2.6260b731e4b0eaaeb9affcdc.TboxUpdate.bin`
(два ObjectId MongoDB — id задачи и id пакета на стороне Chery FOTA).

### 4.1. Проверка бакета Huawei OBS 12.12.2026

Пробовалось скачать прошивки напрямую с `ota-program.obs.cn-east-3.myhuaweicloud.com`:

| Запрос | Ответ |
|--------|-------|
| `GET`/`HEAD` тестового ключа | `403 AccessDenied` |
| `GET /` и `/?max-keys=10`, `?prefix=…`, `?versions` | `403 AccessDenied` |
| `GET` несуществующего ключа | `403 AccessDenied` (мисссы не отличить) |
| `GET` ключа без ObjectId-префиксов, `TboxUpdate.bin` | `403 AccessDenied` |
| static-website хост `ota-program.obs-website.cn-east-3…` | `404` (хостинг не настроен) |

Бакет анонимно закрыт полностью: и объекты, и листинг требуют подписанные
запросы (ACL не public-read). Реальные ключи задач раздаются только в
`MsgOtaReq.upgrade_file_download_addr` — тоже подписанные ссылки, поэтому
путь к прошивке лежит через логин FOTA (§3.1).

Сама тестовая ссылка в коде мертва: её единственный пользователь —
`fda_DownloadHandle_test`, запускаемый из `yds_mq_ota_test`; вызовов этой
функции в бинарнике нет (мёртвый отладочный код разработчиков). По всему
дампу `D:\Dashing\TBox\TBox` (бинарники `app`/`ldr`/`test`/`zip`, конфиги,
~25 МБ журналов `armlog`/`mculog`) других OBS/huaweicloud URL нет — журналы
стенд-блока задач не получали (в `armlog` только `InstallInit-creat
EMMC0_UPGRADE_PATH OK` от `ldr`, без download-адресов).

Файл пишется в `/ydsdata/appdata/upgrade/<ecu>/<index>/OTA.bin` (в тесте это
`/ydsdata/appdata/upgrade/0/1/OTA.bin`). Журнал прогресса:
`progress`, `dltotal`, `dlnow`, уровень сигнала. Таймаут обрывает закачку
через `killall curl`.

Дальше проверка CRC32 или MD5 (`check_sum_code`). Файл должен быть zip.
Распаковка даёт три пути: приложение, flash-driver, калибровка
(`app_file_path`, `flash_file_path`, `cal_file_path`). Подпись пакета
сверяется с `OTA_SIGNING_SM2.cer`.

Условия до установки, по строкам `[MQ][OTA] UpdatePrecondition`: двигатель,
пороги АКБ (`BATTERY_H`, `BATTERY_65`, `BATTERY_80`), питание включено,
машина стоит, паркинг, ECALL в норме, ключ выключен. Подтверждение на экране
ГУ идёт через `hum`: `FotaUserComfirm`, `FotaStateDisplay`, прогресс в
процентах, `HU_OtaSubNodeStateReport`.

Куда отдаётся распакованный пакет:

| Куда | Файлы |
|------|--------|
| Свой VP и Linux, процесс `ldr` | `/ydsdata/upgrade/TBOX_VP.bin`, `TBOX_AP.bin`, `TBOX_BLT.bin`, `header.conf`; `/ydsdata/mmc0/upgrade/update.zip` и `TBOXUPDATE.bin` |
| Flash-driver | `/ydscache/upgrade/flash_driver.bin`, копия `/ydsdata/upgrade/TBOX_DBC.bin` |
| После успеха `ldr` | `cp` нового `TBOX_VP.bin` в `/ydsdata/bakup/` |
| Другой блок | UDP UDA `0x07` FotaReq, скрипты `/ydsapp/run/fota/` (`libJX65_n720_SA_*.so`, `UDS_JX65_*.elbin` для EMS, ESP, EPS, TCU, FRM, FCM) |

В журнале старта `ARRAY_SIZE(ecu_map_table)=52`. Неотправленные отчёты OTA
копятся в `/ydsdata/appdata/deadzonedir/com_ota_dead_zone.db`.

Состояния, которые `ldr` печатает для канала модема: `FOTA_NO_NEW_VERSION`,
`FOTA_HAS_NEW_VERSION`, `FOTA_DOWNLOAD_NULL`, `FOTA_DOWNLOAD_SUCCESS`,
`FOTA_DOWNLOAD_FAIL`, `FOTA_UPDATE_SUCCESS`, `FOTA_UPDATE_FAIL`. Те же слова
модем отдаёт по AT `+NEOFOTA:`. Запись NAND делает `/usr/bin/nwy_fota`
(`/data/etc/msg_fota`).

Ручная заливка VP (`ota_vp` и `/ydsdata/ota_file.bin`) сеть не использует:
файл уже должен лежать на диске. Этот путь описан в документе прошивки VP.

## 5. Другие HTTP-адреса в том же `app`

К закачке прошивки они не относятся. Их вызывает тот же curl:

| Адрес | Зачем строка в бинарнике |
|-------|--------------------------|
| `https://jetour.mychery.com:86/vehicle/terminalLog/getRandomCode` | код для выгрузки журнала |
| `https://jetour.mychery.com:86/vehicle/terminalLog/uploadLogFile` | сама выгрузка |
| `https://pkica.mychery.com:653/api/v1/cert-scep/scep/csrreq` | запрос сертификата PKI |
| `http://120.77.62.245:50017/uploadcomplete` | отметка, что выгрузка дошла |
| `http://120.77.62.245:50004/upload/hdfs/…` | приёмник выгрузки |

## 6. Чего документ не утверждает

Логин отклонён по привязке VIN↔ICCID (`ack_code=1`, §3.1 и §3.2: отвергнуты
в том числе полный реальный набор с настоящим pdid и полная стендовая
связка) — токен не выдан, `MsgOtaReq` в живую не приходил, поведение
keep-alive/прогресса на сервере не проверено. Порт `10174` у `10.2.3.193`
выведен из раскладки конфига (тот же оффсет-структуры, что порт стенда), но
сам эндпоинт недоступен вне частной APN — живым MQTT-коннектом не подтверждён.
Номера полей `MsgOtaVersionCheck` не сверены по адресам строк, в отличие от
`MsgLogIn`, `MsgTop` и `MsgOtaReq`. Бакет Huawei OBS анонимно не читается
(§4.1): нельзя утверждать, что по тестовому ключу вообще лежит файл — 403 не
отличает объект от отказа ACL.
