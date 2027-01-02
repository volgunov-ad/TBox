# TBox VP: удалённое управление (VCTL) —逆向 MCU-прошивки `TBOX_VP.bin`

Общий разбор, что прошивка VP делает и почему её нельзя снять с чипа целиком:
[TBOX_VP_FIRMWARE_RU.md](TBOX_VP_FIRMWARE_RU.md). На какую из трёх шин уходит
каждая команда VCTRL: [TBOX_VCTRL_CAN_BUSES_RU.md](TBOX_VCTRL_CAN_BUSES_RU.md).
Адреса в этом файле относятся к образу `21DA…`, не к `00.00.02` / `00.00.03`.

Объект: прошивка VP-процессора TBox **`TBOX_VP.bin`** (RH850F1K `R7F7015813`, 1 MiB,
`D:\Tools\1\Dashing\CAN\TBOX_VP.bin`, MD5 `21DA6127C24EBCE6CA46C9E4C2E7C5FB`).
Это **не** та прошивка, что разобрана в репозитории `srasim9239/tbox-research`
(`6F7E510C…`): код сдвинут кусками (`0x1F06` / `0x1F80` / `~0x1FA4`), поэтому все адреса
ниже — **наши**, получены Ghidra 11.4 (`V850:LE:32:default`) на нашем образе.

Инструментарий: Ghidra-проект `C:\Users\volgu\AppData\Local\Temp\rufp\ghidra_proj\TBoxVp`,
Jython-скрипты в `…\rufp\ghidra_scripts\` (`FixExec.py`, `FixJT.py`, `FixLoop4.py`,
`DumpFns*.py`). Java-скрипты в headless не компилируются (OSGi), только `.py`.

---

## 1. Итог одной таблицей

| Что | Как |
|-----|-----|
| Транспорт ГУ → TBox | tbox-proxy UDP `192.168.225.1:50047` → CRT **cmd `0x26`** (`CMD_CRT_VCTRL`) → `Crt_Transmit(sid, 0x03, 0x26, data, len, 1)` → MCI-кадр `8E 5D …` → VP |
| Payload CRT `0x26` | **45 байт** = vctrl-кадр: `[0]` тип VP, `[1..8]` msgid, `[9..44]` параметры |
| Типы VP (первый байт) | `0x00` ENGINE, `0x01` AIRCOND, `0x02` LOCK, `0x03` FIND, `0x04` WINDOWS, `0x05` ROOF/DWM, `0x06` SEAT, `0x07` seat heat/vent, `0x09` AUTOAIR, `0x0A` PUR/FAN, `0x18`…, `0x1A`, `0x1B` SCENE, `0x1E`, `0x32` STEERING, `0x33`, `0x34` STERILIZE, `0x35` REPID_HEAT, `0x36` REPID_COOL, `0x38`, `0x39`, `0x3A` |
| **LOCK** | `[0]=0x02`, `[1]`: `1` = **unlock**, `0` = **lock** → DID `0x183` ← 1/2, затем DID `0x18b` ← `~v` |
| **ENGINE** | `[0]=0x00`, `[1]`: `1` = **ON**, иначе **OFF** → DID `0x189` ← 1/2 |
| Условия VP (state machine) | CAN NM wakeup → напряжение OK → **keystate** (`FUN_0001a142(0x6b)`, один раз). Чтение `== 1` → лог `keystate OFF` и сразу EXEC, DID `0x220` не читается (так TSP закрывает/заводит стоящую машину). Чтение `!= 1` → лог `keystate ON` и Remote Mode: DID **`0x220`** ∈ {1,2}, иначе `0x6F` (§4, §4.2). На стенде без машины чтение `≠ 1` |
| Что такое `0x220` | **байт 0, биты 4–5 кадра `0xBF` приватной CAN TBox** (COM-буфер VP, `tools/vp_did_map.py --did 220`), не шина mbCAN и не UDS-DID ГУ; writer'ов DID `0x21f…0x223` в VP нет — значение кладёт COM-стек (§4.1). В прошивке 2025 г. (`JX65_EX`) — **байт 7, биты 6–10 кадра `0xB3`**, привязка прошивко-зависима (§4.1) |
| Обратный путь | Результат 26 байт (`0xfebf67ad`) → APP через MCI (`FUN_000958b4(0xf,0x2f,0x26,…)` = `FUN_00094fcc`, заголовок `8E 5D`, cmd `0x26`); BLE-модуль — `FUN_000a315e(type, code)` → `FUN_0007d7e2(0x81,[type,code],2)` |

**Важно:** APP-сторона (`recv_cmd_vctrl`, §3.3) кладёт TSP-команду `MsgRemoteControlCmd` в очередь и
отправляет в MCU тем же CRT `0x26` 45 байт — **без ремапа типов**: `cmdType` → `frame[0]` как есть,
и нумерация `TSP.RemoteControlCmdType` **совпадает с VP-типами** (`0x00` ENGINE, `0x02` LOCK —
подтверждено кодом: `case 0x2` читает `LockParameter`). Т.е. кадр Monitor (`[0]=0x02`, `[1]=1/0`)
— это **и есть штатный TSP-путь**, только в обход MQTT-очереди APP: CRT `MsgHandler` пропускает
cmds `0x20…0x3F` в MCU напрямую. «APP-типы `0x14` LOCK / `0x20` ENGINE» из старого анализа tbox_bot —
из **третьей прошивки**, в нашем образе (`JX65_CL`) и в `JX65_N725` таких веток нет (DEFAULT).

---

## 2. APP-сторона (подтверждение)

* `yds_mq_vctrl_sendto_mcu` (`app.c:244557`): `local_c = 0x2d`, `CirqBuff_Init(vctrl_req_Buffer, vctrlCmd_Req_data, 0x32, 0x2d)`.
* `recv_cmd_vctrl` (`app.c:246706`): `cmp r0,#0x67` / jump table `@0x1ba6fc`. PACK-ветки:
  `0x00–0x0B, 0x0E, 0x0F, 0x11, 0x12, 0x15–0x1B, 0x1D, 0x1E, 0x32–0x3A`; DEFAULT (без MCU):
  `0x0C, 0x0D, 0x10, 0x13, **0x14**, 0x1C, 0x1F, **0x20**…0x31, 0x3B…0x67`.
* `yds_crt_rc_MsgHandler` (`crt.c:5339`) → `Crt_Transmit(sid, 0x03, cmd, data, len, 1)` для cmd `0x20…0x3F`.
* Заголовок MCI `yds_mci_build_head` (`lib_ARM 0x1A890`): `[0]=0x8E [1]=0x5D [2..3]=len(BE) [4]=seq [6]=dst [7]=type [8..9]=data_len [10]=cmd`.

---

## 3. VP: приём команды `0x26` от APP/ГУ

### 3.1 Handler `FUN_000a241c(param_1, msg)` (`0xa241c`, prepare `{r20,r21,lp},8`)

```c
auStack_35[0] = FUN_000a4d64(*(u32*)(msg + 4));       // тип (10 бит)
switch (auStack_35[0]) {                               // по типу — сколько полей читать
  case 0:  LAB_a2512: [1] = x(msg+8);                                  break;   // ENGINE: 1 поле
  case 1:  LAB_a24d6: [1..5] = x(msg+8,0xc,0x10,0x14,0x18);            break;   // AIRCOND: 5 полей
  case 2:  [1] = x(msg+8);  goto LAB_a245e;                            // LOCK: 1 (+общие)
  case 4,5,6,7,8,9,10: LAB_a245e: [1..4] = x(msg+8,0xc,0x10,0x14);     // 4 поля
}
FUN_0009da14(0xf, auStack_35, 0x2d);                   // → "APP recv_VctrlCmd = …", push в ring
```

`FUN_000a4d64(x)` = `FUN_000a5208(x, 0, 10)` — извлечение **10 бит** из 32-битного слова
(битовые поля GATE/MCI-пакета). `FUN_0009da14(src=0xf, buf, 0x2d)`:
лог `"APP recv_VctrlCmd = "` + hexdump 45 байт, `FUN_000a4ff2(&DAT_febf6780,0,0x2d)` (очистка),
`FUN_00093fde(0xfebf67cd, buf, 1)` (push в ring-буфер `0xfebf67cd`), **`DAT_febf6822 = 1`** (source = APP).
Если `*param_2 == 'g'` (`0x67`) — ветка «GET» (копия 9 байт, `[9]=0`, `FUN_000958b4(0xf,0x2f,0x26,…,0x1a,0)`).

### 3.2 BLE-путь (для сравнения)

`FUN_000a30f6`: `[BLE]: vctl:%d` → `FUN_0009cae8(param, type)` → `FUN_0009ca62` (not-idle check,
`[BLE][VCTL] ctrl error, not idle status`, `FUN_000a315e(*p, 0xd)`) → `FUN_0009cab0`
(buffer full → `DAT_febf6822 = 2`). BLE-типы remap в `FUN_0009cae8` (`[APP]recv BleVctrlCmd:%d`,
`DAT_febf6823` = исходный BLE-тип; полный remap — §3.4): 1→`[0]=2,[9]=0` unlock; 2→`[0]=2,[9]=1` lock;
3→`[0]=0,[9]=1` engine on; 4→`[0]=0,[9]=0` off. Далее — **тот же** ring `0xfebf67cd` и та же
state machine §4, т.е. тот же шлюз `FUN_0009dbda()` (DID `0x220`): при отказе BLE получает
`[BLE][VCTRL] vctrl error,no remote mode` + `FUN_000a315e(BleCmd, 0x79)` (`vp_vctl_loop.c:259–270`).

### 3.3 APP: путь TSP → APP → MCU (как штатно включается Remote Control)

Разобрано по Ghidra-выгрузке APP `/ydsapp/run/app` (`D:\Tools\1\Dashing\CAN\app.c`, md5 образа
`bbd6bd2807c31c6904e466841de8d92e`). Схема:

```
TSP MQTT  winmu/vehicle/down  (MsgTop, protobuf)
  └─ tsp_mq_message_callback → mq_msg_rev_handle (app.c:215548)
       MsgTop.common_head.msg_type:  9 → recv_cmd_vctrl   3 register / 5 login / 7 remote_config
                                     0x68 remote_config_query  0x6d xcall_queryRes
                                     0x6e / 0x6f / 0x70 / 0x71 → recv_cmd_ble   (§3.4)
            └─ recv_cmd_vctrl (app.c:246706): MsgRemoteControlCmd.cmdType → frame[0],
               параметр → frame[1] (TSP-тип == VP-тип: case 0x2 LOCK LockParameter, case 0x0 ENGINE …)
               45-байтный кадр → CirqBuffPush(vctrl_req_Buffer)   [очередь 50 × 45]
            └─ yds_mq_vctrl_loop (основной цикл, app.c:215993) → yds_app_vctrl_queue_state (:245576)
                 если CirqBuff_State==1 и очередь не пуста и u8ReceiveMcuVctrlFlag → CirqBuffPop
                 → yds_mq_vctrl_sendto_mcu(frame)  (:244557) = yds_mci_SendDataEx(0x2f,0x23,0x26,…) len 0x2d
                 т.е. CRT cmd 0x26 — тот же кадр, что шлёт Monitor (CrtVctrlProtocol)
                 одна команда за раз; таймаут ответа MCU 42 тика (u8ReceiveMCUTime < 0x29)
                 → отчёт TSP с кодом «нет ответа»; при переполнении очереди старейшая выкидывается
            └─ yds_mq_vctrl_recv_vp_result (app.c:245772): 0x67 HuAwk → HUM (MCI 0x2f/0x30/0xc);
               0x1e LightShow → HUM (0x2f/0x30/0xf); 0x18 AutoAir / 0x1b Scene → буфер booking
               (t_VctrlBooking, повтор через 3 с); иначе → yds_mq_vctrl_report → TSP
```

Что это даёт:

* **TSP включает Remote Control не «командой», а условиями.** Никакой отдельной TSP-команды
  «включить Remote Mode» в APP нет: TSP шлёт обычный `MsgRemoteControlCmd`, APP кладёт его в
  очередь и отправляет в MCU/VP, а VP сам решает по `FUN_0009dbda()` (DID `0x220` в таблице VP).
  Это значение DID пишет **ECU по CAN**, APP его только читает. CAN-id `0x220` в журнале ГУ —
  другая сущность (`RAW_VALUE_FORMULAS_RU.md`: «статусы / флаги + счётчик»), не этот DID.
  Поэтому «повторить TSP-путь с ГУ» = послать тот же CRT `0x26` (что Monitor и делает) — шлюз
  DID `0x220` он **не обходит**.
* **Таблица типов TSP = таблица VP.** `RemoteControlCmdType` APP (protobuf enum; `IsValid`
  `app.c:66244`: валидны `0x00…0x1F`, `0x32…0x3B`, `0x64…0x67`, `200…201`; `n_values = 0x30`),
  строковый пул `.rodata` — 49 имён в алфавитном порядке: `ACTION_TEST, AIR_CONDETION_LEVEL,
  AIR_CONDITION, AIR_CONDITION_CTRL, AIR_CONDITION_CTRL_MODE, AIR_PURIFIER, AUTOAIR_TIMELY,
  AUTO_AIR_CONDITION_CTRL, CHARGE_RESERVE, CLEAN_FAULT_CODE, DEFROSTING, DIGITAL_KEY_CONTROL,
  DOWNLOAD_CERTIFICATE, ELE_FENCE, ENGINE, FIND_VEHICLE, FRAGRANCE_SYS_CONTROL, FRONT_LIGHT,
  GET_CAN_STREAM, GET_ECU_CONF_CODE, GET_TBOX_LOG, GREENCABIN_AUTO, GREENCABIN_MANUAL, HU_AWAKEN,
  KEY_UPDATE, LIGHT_SHOW_CTRL, LIGHT_SHOW_MODEL, LOCK, MANUALAIR_TIMELY, POWER_ON_OFF, POWER_PHEV,
  QUERY_CERTIFIVCATE, QUERY_ECUINFO, REMOTE_DIAG, REPID_COOLING, REPID_HEATING, RESET_ECU,
  ROOF_WINDOW, SEAT, SEAT_VEN, SECNE_CTRL, STEERING_WHEEL_HEATING, STERILIZE, TRUNK_DOOR,
  VEHICLE_EXAM, WINDOWS, WINDOW_ALL, WRITE_CONFIG_CODE, WRITE_VIN`. **Нумерация — как в VP §1**:
  это видно прямо по коду `recv_cmd_vctrl` — `case 0x0` читает `EngineParameter` (`cmd+0x70`, 1 байт),
  **`case 0x2` читает `LockParameter`** (`cmd+0x1c` → `_LockParameter_default_instance_`, байт `[0x10]`
   → `frame[1]`), `0x3`/`0x39` — общий handler, `0x32…0x36/0x38/0x3a` — общий, `0x1a`/`0x1b` —
   booking (AutoAir/Scene). Одинаково в обоих образах APP: наш **JX65_CL / AP_NEOWAY** (`app.c`,
  md5 `bbd6bd28…`, `n_values 0x30`) и **JX65_N725** (`app001.c`, `n_values 0x31`, `IsValid ≤ 0x20`).
  PACK-ветки: `0x0–0x9, 0xa, 0xb, 0xe, 0xf, 0x11, 0x12, 0x15–0x1b, 0x32–0x36, 0x38, 0x39, 0x3a`
  (в N725 дополнительно `0x1d, 0x1f, 0x37, 0x64, 0x65, 0x67`); `0x14`/`0x20` (и `0xc, 0xd, 0x10,
  0x13, 0x1c, 0x1f, 0x21…0x31, 0x37, 0x3b, 0x64…0x67` в CL) — **DEFAULT: `return`, в MCU не уходят**.
  *Точные пары «имя ↔ число» для всех 49 имён по Ghidra-присваиваниям `RemoteControlCmdType_entries._N_4_`
  восстанавливать нельзя* — в декомпиляции они перемешаны с `RemoteConfigItem_entries` (общий
  init-блок) и дают ложные пары; для чтения массива нужен бинарник (`EnumEntry` = 12 байт
  `{name_ptr, number}`, 48 записей, `.data.rel.ro`).
* `recv_cmd_vctrl` дополнительно обрабатывает: `0x67` HuAwk — не в очередь, сразу `yds_mq_vctrl_recv_hum_HuAwk`
  (HUM `0x2f/0x30/0xc`); `0x1e` LightShow — `yds_mq_vctrl_recv_hum_LightShow` (HUM `0x2f/0x30/0xf`,
  результат `errcode` → `CSWTCH_168` → TSP); `0x18` AutoAir / `0x1b` Scene — «booking» (`t_VctrlBooking`
  + `yds_timer_countdown_ms(…,3000)`, кадр хранится и исполняется по таймеру — «заводит двигатель
   перед климатом», §4 state 4/7). `0x0c`/`0x0d` (`WRITE_CONFIG_CODE`/`DIGITAL_KEY_CONTROL`
   по пулу имён) в APP — DEFAULT; в VP `case 0x0c` = `FUN_0003ed04(0x137,…)` (запись DID, без MCU EXEC).
* `yds_mq_vctrl_Init` (`app.c:245003`): `CirqBuff_Init(vctrl_req_Buffer, vctrlCmd_Req_data, 0x32, 0x2d)`
  — очередь 50 команд по 45 байт; `Start/Stop/DeInit` — только лог.

### 3.4 BLE / Digital Key: канал APP ↔ VP ↔ BLE-модуль (MCI `0x2A`) и что нужно телефону

Штатный Bluetooth машины — **отдельный BLE-модуль**, подключённый к VP (не к ГУ и не к APP).
VP общается с ним по UART (приём — `FUN_000a4aae` «`[APP] cmd2:%x data1:%d`», отправка — `FUN_000a42f6`),
а APP — с VP через **CRT MCI cmd `0x2A`** (`app_ap_to_vp`, `app.c:215120`:
`yds_mci_SendDataEx(0x2f, 0x23, 0x2a, [type, data…], len+1)`; обратно — `app_vp_to_ap`, `app.c:215149`,
`recv def type=%d`). CRT сам ничего не разбирает — это маршрутизатор (`0x2f` = «в VP», `0x23` = «от APP»).

| Под-тип `0x2A` | Направление | Что | Где |
|-----|-----|-----|-----|
| `5` | APP→VP | «дай BLE-инфо» → VP собирает 39 байт (`vin[17]`, `mac[6]`, `uuid[6]`, `randnum[4]`, `passwd[6]`) и шлёт модулю `FUN_000a42f6(5, buf, 0x27)` | `FUN_000a4346` ← `FUN_000a49ba` case 5; `FUN_000a34d6` |
| `6` | APP→VP | **записать BLE-ключ** (90 байт, hex-строка от TSP) → VP → MCU cmd **`0x46`** (`FUN_000a437e` → `FUN_000a340c` → `FUN_0007d7e2(0x46, key, 90)`) | `recv_vp_get_write_ble_key_result` |
| `7` | APP→VP | **записать numlist** (20 байт `key_hash` от TSP) → VP → MCU cmd **`0x0c`** | `FUN_000a438a` → `FUN_000a33ee` |
| `8` | APP→VP | `FUN_000a4396`: sub `1/2/3` → `DAT_febda148/14c/150` (три слота «разрешённых» параметров) | — |
| `0xb` | APP→VP | `FUN_000a43fa`: 20-сек таймер, `DAT_febda154=1`, `158 = 1/2` по `[0]` (старт «спаривания»?) | — |
| `0xe` | APP→VP | `FUN_000a444a`: 4 × u16 → `/100` в `+0x5a/0x5e/0x5c/0x60` (значения от TSP, вероятно пороги/калибровка) | — |
| `0xf` | APP→VP | `FUN_000a499c`: `DAT_febda159=1`, копия 9 байт → «начать подтверждение ключа» (`FUN_000a4654` → `FUN_000a44f6` → MCU `0xf` 26 байт, таймаут 7 × 100 мс) | `FUN_000a3ba4` (10 мс) |
| `5/6/7` (ответ) | VP→APP | результат MCU (`blue_result %d, mcu_result %d` / `blue_numlist_result`) → `FUN_000a42f6(6/7,…)` → CRT → `app_vp_to_ap` type 6/7 | `FUN_000a2fdc` / `FUN_000a2fa4` |
| `1` (от BLE-модуля) | BLE→VP | 90-байтный **unique** (ключ модуля = «TBox-ключ» для TSP) → `FUN_000a340c(buf, 0x5a)` → MCU `0x46` (то же место, что и ключ от TSP) | `FUN_000a4aae` cmd 1 |
| `2` (от BLE-модуля) | BLE→VP | «модуль проснулся / есть соединение» → `FUN_0007d7e2(0x47)` → `DAT_febda108 = 1` (MCU busy), сброс через 45 тиков | `FUN_000a4aae` cmd 2; `FUN_000a3670` |

TSP-сообщения (`mq_msg_rev_handle` → `recv_cmd_ble`, `app.c:218427`): APP **не разбирает** их сам —
`SerializeToString(MsgTop)` (≤ 250 байт) в кольцевой буфер `ble_ctx` (25 × 256) → `yds_mq_ble_loop`
(`app.c:218756`) → по `msg_type`: **`0x70`** `MsgBleKeyUpdate.ble_key_new` (hex → 90 байт) →
`app_ap_to_vp(6, key, 0x5a)`; **`0x71`** `MsgBleNumberList.key_hash` (hex → 20 байт) →
`app_ap_to_vp(7, hash, 0x14)`; **`0x6e`** `MsgBleRequest` → `app_ap_to_vp(5,0,0)`. Ответ — через
10 с таймер (`DAT_00222f44`), `yds_mq_ble_report`: `0x6e` → `MsgBleResponse` msg_type `0x6f`
(`ble_vin` 17 Б, `mac` 6, `uuid` 6, `randum` 4, `passwd` 6 — то, что модуль вернул на тип 5);
`0x70/0x71` → `CommonAck` msg_type **`0x1a`** (код `219` = таймаут).

**Вывод по «управлять машиной с телефона через штатный BLE»:**

* BLE-модуль — это **не** Bluetooth ГУ и не generic BLE: он хранит/проверяет ключи (90 байт =
  unique от TSP, 20 байт numlist = hash телефонов) **в MCU**, и модуль отвечает на команды только
  «своего» спаренного телефона (digital key). Схема Chery: TSP выдаёт `ble_key_new` (90 Б) и
  `key_hash` (20 Б) после привязки телефона в приложении; MCU/VP пишут их через `0x46`/`0x0c`.
* Чтобы телефон стал «ключом», нужно **то же самое, что делает TSP**: (1) получить 90-байтный
  `unique` TBox'а (BLE-инфо `vin/mac/uuid/randnum/passwd` — тип 5; или `ble_vin`/`mac`/`uuid`/
  `randum`/`passwd` из `MsgBleResponse`), (2) сгенерировать/получить от TSP `ble_key_new` и
  `key_hash` — **без TSP это невозможно** (ключ выдаёт облако, APP только транзит). Значит
  «свой» телефон в штатный BLE-модуль не добавить.
* **Но**: ГУ может послать VP `app_ap_to_vp(5,0,0)`-эквивалент (CRT `0x2A` type 5) и **прочитать**
  BLE-инфо TBox'а (VIN/MAC/UUID/rand/passwd), а по `0x2A` type `0xf` — инициировать «подтверждение»
  (`FUN_000a4654` → `FUN_000a44f6` → MCU `0xf`). Что именно происходит на этом шаге (какой ключ
  подтверждается), без дампа MCU не видно. Практический вывод: штатный BLE-модуль для «своего»
  управления с телефона **не подходит** — используйте уже работающий путь: телефон ↔ ГУ по
  прямому RFCOMM (`PhoneDirectWire`, `docs/PHONE_COMPANION_BLE_PLAN_RU.md` §8) и дальше ГУ →
  TBox CRT `0x26`.

---

## 4. VP: state machine `FUN_000a054c` (`0xa054c`–`0xa1527`, 1126 insn)

State = `DAT_febf677b` (uint32 `DAT_febf677b..677e`). Jump table `@0xa0580` (9 `jr`), `jmp 0xa0580[tp]` на `0xa057a`.

| State | Адрес | Что делает |
|-------|-------|------------|
| **0 IDLE** | `0xa05a4` | `FUN_0009422c(0xfebf67cd, &DAT_febf6780, 1)` — pop кадра из ring в `DAT_febf6780[45]`. Копирует в результат `0xfebf67ad`: `cRamfebf67ad = DAT_febf6780` (type), `0xfebf67bb = DAT_febf6789` (param0), `0xfebf67ae..b1 = DAT_febf678a..678d`, `0xfebf67b2..b5 = DAT_febf6781..6788` (msgid). `DAT_febf67b7 = 6` (default result code). `FUN_000a389a(0, 0x3c)` = NM resume (60 с). Для SCENE (`0x18`/`0x1b`) обнуляет msgid-копию. `DAT_febf67e9=0, DAT_febf6818=0, 0xfebf681a=0, 0xfebf6817=0`. → **state 2** |
| **1** | `0xa0854` | таймер `0xfebf67c7/c8++`, `"NET_ON"` → (переход ниже) |
| **2** | `0xa073e` | `FUN_0008317c()` = NM status. `!=0` → `"CAN NM WAKEUP"`, `0xfebf67c7/c8 = 0` → **state 3**. Иначе `"CAN NM WAKEUP ERROR"`, result code `0xce`, `DAT_febf67b6 = 1` (ошибка), `FUN_000958b4(0xf,0x2f,0x26,…)` → **state 8** |
| **3** | `0xa0802` | `FUN_0009db92()` = under-voltage. `!=0` → APP: `"under vol"`, code `0x70`, `DAT_febf67b6=1`, send, `"CTRL_UNDERVOL"` → state 8; BLE: `"ctrl error, under vol"`, `0x7a` → `FUN_000a315e` → state 8. Иначе `"volt normal"` → **state 4** |
| **4** | `0xa0900` | `FUN_0009dbc6()` → `FUN_0002bb62()` → `FUN_0001a142(0x6b)` (кэш `DAT_febd8dcd`). Чтение `== 1` → возврат 0, лог `keystate OFF`; у климата с param 1 кадр сохраняется и подменяется на ENGINE («engine before»); оба выхода этих `if` — `jr`/`bne` на `0xa1754` (**state 6**), DID `0x220` не читается. Чтение `!= 1` → возврат 1, ветка `0xa0d94`, лог `keystate ON` → **state 5**. Декомпиляция Ghidra (switch overridden) ошибочно показывала безусловную подмену на руль и прыжок сразу в state 6 — по байтам подмена только внутри `bne` (§4.2) |
| **5** | `0xa0de6` | **Remote Mode**: `FUN_0009dbda()`. Возврат 0 (DID `0x220` ∈ {1,2}) → `beq` на `0xa1754` (**state 6**). Иначе APP: code `0x6f`, `"CTRL_NOREMOTEMODE"`, `"no remote mode"` → state 8; BLE: `"vctrl error no remote"`, `0x79` → state 8. Ветку успеха декомпилятор из-за ручного switch выкинул |
| **6** | `0xa0eb8` | **EXEC**: `FUN_0009dfc6()` (на `0xa134a`, `0xa13ee`) |
| **7** | `0xa141c` | **CHECK**: `FUN_0009ec5c()`. Затем: air success (`DAT_febf67e9==2` → code 6, send «air vctl success»); для дефрост/стерилайз/автоэр — повтор EXEC (state 6) по `DAT_febf6818`; `FUN_0009fbde()` (RESULT) если не air; «turn on engine success» → восстановить `DAT_febf6780` из `DAT_febf67ea` → state 6; scene (`0x1b`) — `0xfebf67f4..fb` флаги → state 6 |
| **8** | `0xa23f0` | terminal: result sent, state 0 |

Переходы `DAT_febf677b = N` в конце каждого case. Общий выход «state = 6» — `mov 6` + `st.b` по адресу состояния на `0xa1754`.

### 4.2 Стенд 02.12.2026 (вечер): ключ, TSP, CRT, конфигурация

Объект: стендовый TBox `96071A5F` (`VID_2949&PID_8401`), VP-образ `21DA…`, CRT **version 3.3.9** (сборка `06:25:21 Jun 7 2023`; ответ на CRT cmd `0x01`, payload `00 00`, приходит с UDP **`50035`**, не с `50047`). Сеть с ПК — §«RNDIS на стенде» в `TBOX_PROXY_RU.md`. Кадры слались с адреса `192.168.225.32` на `192.168.225.1:50047`.

**Как TSP обходит `0x220`.** TSP не пишет Remote Mode. `MsgRemoteControlCmd` доезжает до VP тем же CRT `0x26`, что шлёт Monitor (§3.3). Дальше решает keystate (§4, state 4):

* чтение `FUN_0001a142(0x6b) == 1` → `keystate OFF` → NM и напряжение → EXEC. Это стоящая машина: замок и двигатель исполняются, кадр `0xBF` не смотрится;
* чтение `!= 1` → `keystate ON` → state 5 → DID `0x220` должен уже быть 1 или 2, иначе `0x6F`.

`FUN_0001a142(0x6b)` — разовый поиск параметра `0x6B` в таблице VP (`0x23528`, база `0xabce8`), результат кэшируется в `DAT_febd8dcd`. Это не ридер COM-DID `FUN_0003ee02`. Совпадение номера с COM-DID `0x6B` (кадр `0x6F`, байт 1 бит 4, `vp_did_map.py --did 6b`) числом только: keystate его не вызывает.

**Живой кадр замка.** CRT `0x26`, 45 байт `02 01 00…` (unlock), дважды. Ответа по UDP нет — результат VP пишет в mculog, не отправителю. В `mculog_20250621112648.log` (часы блока `18-01-01`, тики `0009157051` и `0009628791`):

```
recv_VctrlCmd = len:45 Data: 02 01 …
keystate ON
_CurrentTelematicsMode=0
CTRL_NOREMOTEMODE send result: … 6F …
```

На столе без машины чтение `0x6B` не равно 1, поэтому каждая команда идёт в строгую ветку и видит режим 0.

**Команды CRT этой прошивки — не `0x46`/`0x47`.** `yds_crt_MsgHandler` принимает cmd `0x01…0x3F`; `0x46` и `0x47` отвергаются. Журнал ARM (`arm_info.log`, часы `1980-01-06 02:40:30`): `gate … recvform pc ip addr:192.168.225.32`, затем `[CRT]invalid Cmd 0x46, Len 6` и `[CRT]invalid Cmd 0x47, Len 3` (`u8Cmd=70 errCode=6`, `u8Cmd=71 errCode=3`). Повторный замок после SetDid `0x46` снова дал `_CurrentTelematicsMode=0`.

Таблица `gtCrtRcProcTable` в ELF `/ydsapp/run/crt` (14×5 байт, VA `0x13db4`):

| cmd | Обработчик |
|-----|------------|
| `0x01` | `yds_crt_rc_GetVersion` |
| `0x02` | Suspend |
| `0x03` | Resume |
| `0x04` | Stop |
| `0x10` | GetPowVolInfo |
| `0x11` | GetMcuLog |
| **`0x12`** | **GetDid** |
| **`0x13`** | **SetDid** |
| `0x14` | GetHdmInfo |
| `0x15` | GetCanFrame |
| `0x16` | GetCycleSignal |
| `0x17` | GetChangeSignal |

`0x20…0x3F` уходят в VP как есть (`0x26` — vctrl, `0x2B` — reboot). `Did_SetMultiData` / `StmDidTable` (43 записи, VA `0x153e0`) — **8-битные** DID: `0x00…0x24` и `0x80…0x85`. Прокидка в MCU без локальной записи — только байтовые id `0xB0…0xFD`. **`0x220` в таблице нет**, поэтому SetDid `0x13` его не адресует. Скрипт `tools/tbox_crt_did_probe.py` шлёт cmd `0x47` (формат чужого бота); на этом CRT ответа не будет. Значение `0x220` на стенде видно в mculog, когда keystate ON и пришёл vctrl.

**Код конфигурации — другой байт.** Дилерский поток `D:\Dashing\TBox\Jetour_Потокданных_20261202234019.pdf` (02.12.2026 23:40, Dashing, путь TBOX): Transmission Type `6MT`, Remote Start `Not Exist`, Software Configuration Bar Code начинается с `67 3F 20 E3 …` (38 байт). При старте VCTL (`0x9c9d0`) VP читает конфиг id `0x0E` (`jarl 0x8fefa`), печатает `DID_MANU_CFG_INFO` и берёт **байт 2, маска `0xE0`**. `0x00` или `0x20` → байт `0xfebf6819 = 1`, лог `Mt exist:true`; иначе `0` и `Mt exist:false`. В штрихкоде отчёта байт 2 = `0x20`, то есть **Mt exist = true**, что совпадает со строкой `6MT`. Флаг читается в EXEC (например `0x9e55c`: сравнение с 0/1/2 и запись DID через `FUN_0003ed04`). Это выбор ветки коробки, не шлюз `0x220`. Строка отчёта Remote Start — другое поле того же штрихкода; отдельной подписи в VP у неё нет.

**Кто кладёт `0x220`.** Отдельной DID-команды нет. Это байт 0, биты 4–5 кадра **`0xBF`** (§4.1). На том же кадре — `0x221`/`0x222`/`0x223`, которые CHECK только ждёт (шаг климата). Writer'а `0x21F…0x223` в VP нет. На стенде нет socketcan и `cansend`, кадр с ПК не отправить; без кузовного узла на этой шине буфер остаётся 0. TSP этот байт не пишет.

### 4.1 Remote Mode — `FUN_0009dbda` (наш образ, DID **`0x220`**)

Читает DID **`0x220`** (`_CurrentTelematicsMode`): `∈ {1,2}` = Remote Mode → возвращает `false` («OK»).
Иначе — `true` → `CTRL_NOREMOTEMODE` (код `0x6f` для APP, `0x79` для BLE). Вызывается **только из state 5**,
то есть когда keystate ON (§4, §4.2). Ветка `keystate OFF` (чтение параметра `0x6B == 1`) до этой
функции не доходит: стоящую машину TSP проводит без `0x220`.

Декомпиляция в Ghidra-проекте `…\ghidra_proj\TBoxVp` (наш образ `21DA…`, `%TEMP%\rufp\vp_audit_remote.c`):

```c
bool FUN_0009dbda(void) {
  char local_9;
  FUN_0003ee02(0x220, &local_9);                         // VP-ридер DID (таблица Com), §6
  FUN_00096ad6(8, "[APP][VCTL]_CurrentTelematicsMode=%d", local_9);
  return local_9 != '\x01' && local_9 != '\x02';         // true = «не Remote Mode»
}
```

Ридер — **`FUN_0003ee02`** (тот же, что в CHECK §6): читает VP-таблицу DID `*(_DAT_febe44d4 + 0x14)`
(записи по `0x48`), при привязке к Com-signal вызывает `FUN_000407ae`, иначе копирует значение
из таблицы (`iVar5 + 0x20`, размер по типу `+0x24`). Это **не** UDS-запрос к ECU — значение DID
живёт в VP и обновляется из CAN-стека VP.

**Откуда взялся `0x232` и почему это ошибка (исправлено 02.12.2026, аудит).** Выгрузка
`%TEMP%\rufp\tbox-research\tbox_vp_analysis\TBOX_VP_vctrl_functions.c` — это **чужой** образ
(`6F7E510C…` из репозитория `srasim9239/tbox-research`), а не наш: в ней та же функция лежит на
`0x9fb5a` (сдвиг `+0x1F80`), читает `FUN_0003f7ec(0x232, …)` и ссылается на строку `0xb5c34`.
В нашем образе строка `[APP][VCTL]_CurrentTelematicsMode=%d` лежит на `0xb36e0`, функция — `0x9dbda`,
ридер `0x3ee02`; функции `0x3f7ec` в нашем образе **нет** (`// no function at 0x3f7ec`). Код функций
совпадает байт-в-байт, кроме смещений и **одного immediate**: `20 36 32 02` (`0x232`, чужой) vs
`20 36 20 02` (`0x220`, наш). Т.е. в разных прошивках VP один и тот же флаг Remote Mode разложен
по разным DID — для машины с нашим образом верен **`0x220`**. Этот номер здесь — **DID таблицы VP**
На CRT 3.3.9 этого блока cmd `0x47` — invalid (§4.2); значение видно в mculog. В `RAW_VALUE_FORMULAS_RU.md` строка `0x1AE`, `0x220` — про другое:
неизвестные **CAN-id** журнала ГУ («статусы / флаги + счётчик»). Кадр CAN `0x220` и DID `0x220`
совпадают только числом; по CAN-кадру `_CurrentTelematicsMode` не виден.

**Что известно о включении (02.12.2026).** Monitor DID `0x220` **не читает и не пишет** — в коде он
только в подсказке `experiments_vctrl_gate_hint` (`uda/UdaProtocol.kt`); CRT GetDid для HdmData
(`crtCmd(0x12, …)` в `BackgroundService.crtGetHdmData`) закомментирован и относится к 8-битным DID,
не к `0x220`. Транспорт к 16-битным DID — CRT GetDid `0x47` / SetDid `0x46` с ПК
(`tools/tbox_crt_did_probe.py`, ниже). В старом боте
(`%TEMP%\rufp\tbox-research\tbox_telegram_bot\tbox_bot.c`, `set_did_16`/`get_did_16`) есть запись
через **CRT cmd `0x46` (SetDid 16-bit)** с payload `00 00 01 XX XX <value>` и чтение через **cmd `0x47`**
с `01 XX XX`, но раздел меню бота «REMOTE MODE (DID 0x232)» помечен «НЕ РАБОТАЕТ через CRT; требуется
UDS по CAN к ECU авто» — т.е. **рабочего подтверждения, что запись через CRT что-то меняет, нет**
(и бот делался под чужой образ). В `docs/MCU_SOFTWARE_CONFIG_RU.md` показано, что запись
конфигурационных DID в MCU этого авто вообще закрыта security access (нужна programming-сессия),
поэтому ожидать, что Remote Mode пишется простой CRT-командой, не стоит.

**Косвенные признаки, кем выставляется `0x220`.** Телематика APP-стороны TBox ходит на MQTT-брокер
TSP с приватным адресом (`10.2.3.100` в `/ydsdata/appdata/yds_app_stm.conf`, фактически из DID —
`10.2.14.152:9001`; это частная APN оператора, не VPN — см. «Облачный канал TBox» в `TBOX_PROXY_RU.md`;
топики `winmu/vehicle/up|down`, `Server/FOTA/V1/up|down`, логин `cherymqtx`), т.е. режим удалённого
управления — это состояние **облачного сервиса Chery/Jetour + автомобиля** (в штатном приложении
включается на стороне сервера и подтверждается по CAN — предположение, не проверялось). Локальных конфигов с `telematics`/`remote` на TBox нет (проверены `/etc`,
`/ydsdata/config`, `/ydsdata/appdata`, `/bin/atcmdsrv`), в `mculog` и `armlog` дампов — ни одной
строки `_CurrentTelematicsMode=` (10 файлов `mculog`, 2023-11 … 2025-11, 11 `arm_info`), значит
ни одной VCTL-сессии в тех дампах не было. Вечером 02.12.2026 на стенде значение измерено: **0** (§4.2).

**Как прочитать DID `0x220`.** `python tools/tbox_crt_did_probe.py --did 220` шлёт CRT cmd **`0x47`**,
payload `01 02 20`, кадр `8E 5D 00 0D 00 00 01 00 23 50 00 03 47 01 02 20 37`. На CRT 3.3.9
этого блока cmd `0x47` invalid (§4.2) — скрипт молчит даже при живом UDP. Рабочее наблюдение:
послать vctrl при keystate ON и прочитать в mculog строку `_CurrentTelematicsMode=`.

Поле VCTRL на вкладке «Эксперименты» этот запрос не отправляет: оно принимает ровно **45 байт**
и `crtVctrlSend` заворачивает их в vctrl, CRT **`0x26`**. Поле «Команда CRT» (`parseCrtCommand`)
берёт первый байт как cmd, поэтому `47 01 02 20` уходит как cmd `0x47`. На CRT 3.3.9 этого блока
`0x47` всё равно invalid (§4.2) — ответа по UDP не будет. Рабочий GetDid этой прошивки — cmd `0x12`
и только 8-битные DID.

**Проверка со стенда (02.12.2026).** UDP с ПК до `192.168.225.1:50047` нет, поэтому `--did 220`
ответа не получает: стендовый TBox в конфигурации `PID_7252` (CDC ECM), RNDIS-адаптер `MI_00`
на ПК в `CM_PROB_FAILED_START`, маршрут к `192.168.225.1` уходит в default route (`192.168.1.1`);
на самом TBox `br-lan 192.168.225.1/24` без несущей. Из userland TBox UDP-клиента нет (busybox
`nc` — только TCP, `lua` 5.1 без LuaSocket/nixio, `python` нет). Вечером RNDIS поднят
(§«RNDIS на стенде» в `TBOX_PROXY_RU.md`): пинг есть, но `tbox_crt_did_probe.py --did 220`
по-прежнему без ответа, потому что cmd `0x47` этот CRT отвергает (§4.2).

**Где физически живёт `0x220`: привязка DID → кадр приватной CAN TBox (02.12.2026, разбор ROM-таблиц VP).**
В образе `TBOX_VP.bin` лежат статические таблицы, из которых VP строит свою COM-конфигурацию
(RAM-структура `_DAT_febe44d4`; её инициализатора в образе нет). Разбор делает
`python tools/vp_did_map.py --image <TBOX_VP.bin> --did 220 --frame 4d` (stdlib, таблицы ищутся по
структуре; адреса ниже — для нашего образа `21DA…`):

| Таблица | Адрес в `TBOX_VP.bin` | Запись | Содержимое |
|---------|----------------------|--------|------------|
| DID | `0x66970…0x724c8` (619 запис., `0x000…0x26a`) | `0x48` Б | `+0x00` u16 bitOffset в буфере кадра, `+0x04` u16 длина (**биты**), `+0x10` u32 comIdx (= позиция записи), `+0x24` тип (`1` число, `2` строка, `4` 8-байтная строка), `+0x40` u16 **индекс кадра** (`0xffff` = без привязки) |
| Кадры | `0x72528…0x75310` (113 запис., `0x00…0x70`) | `0x68` Б | `+0x08` ptr на список DID кадра, `+0x2c` **CAN-ID** (11-бит), `+0x30` флаг, `+0x34` DLC, `+0x24…0x2c` `FF×8` |
| Списки DID | `0x716f8…0x724c8` | u32 ptr на записи DID, `0` = конец | по одному на кадр |

Номер DID = позиция записи (`FUN_0003ee02(n)` читает `table[n*0x48]`); `sig` = поле `+0x40` = индекс
кадра (ридер: `DAT_000a7078 + sig*0x28` — буфер кадра, `_DAT_febe44d4+0xc + sig*0x68` — конфиг).
В образе все 618 привязанных записей дают `+0x40` ровно равным индексу кадра, которому принадлежит
запись по списку `+0x08` — привязка однозначна. Результат для интересующих DID:

| DID | Кадр | CAN-ID | Флаг `+0x30` | DLC | Положение | Что это |
|-----|------|--------|--------------|-----|-----------|---------|
| **`0x220`** (`_CurrentTelematicsMode`) | `0x4d` | **`0xBF`** | 0 | 6 | **байт 0, биты 4–5** (2 бита → 0…3) | статус телематики в кадре TBox |
| `0x21f` | `0x4d` | `0xBF` | 0 | 6 | байт 0, биты 0–1 | соседнее поле того же кадра |
| `0x221`/`0x222`/`0x223` | `0x4d` | `0xBF` | 0 | 6 | байт 2 биты 0–1 / байт 3 биты 6–7 / байт 4 биты 3–4 (по 2 бита) | статус шага климата (`airstep` / `Auto airstep`, CHECK §6) |
| `0x224…0x22b` | `0x4e` | `0xCB` | 0 | 6 | байт 1, по 1 биту | группа DID, writer `FUN_0003ce2e…` |
| `0x22c…0x233` | `0x4f` | **`0xD3`** | 0 | 6 | байт 1, по 1 биту (`0x232` = бит 6) | группа DID `0x224…0x24b` (по 8 DID на writer, `FUN_0003ce2e…0x3d088`) |
| `0x234…0x23b` / `0x23c…0x243` | `0x50` / `0x51` | `0xE6` / `0x103` | 0 | 6 | байт 1, по 1 биту | те же writer'ы |
| `0x183` LOCK / `0x189` ENGINE | `0x39` | `0x100` | 0 | 8 | байт 1 биты 2–3 / байт 3 биты 0–1 | то, что VP **пишет** перед EXEC (§5) |
| `0x33` / `0xE6` / `0x199` | `0x09` / `0x19` / `0x3b` | `0x40` / `0x73` / `0x93` | 1 | 8 | байт 1 бит 6 / байт 7 биты 0–3 / байт 1 биты 4–9 | статусы, которые VP читает |

(`bOff`/`len` — **битовые**: `FUN_000407ae` берёт `buf + (bOff >> 3)`, `FUN_00040bd0` пишет `len` бит;
контроль: `0x33` `bOff=0xe,len=1` — 1-битовое перечисление, `0xE6` `bOff=0x3c,len=4` — 4 бита
(значения 0…5), `0x1CF` `len=8` — байт, `0x22` `len=0x40` — 8-байтная строка.)

**Выводы.** (1) `0x220` — это **не внутренняя переменная VP и не UDS-DID шины ГУ**, а поле **кадра
`0xBF` приватной CAN TBox** (ID ≤ `0x103`; на шине mbCAN ГУ таких ID нет — там `0xC4`…`0x530`,
`RAW_VALUE_FORMULAS_RU.md`). Значит «включить Remote Control через mbCAN» нельзя принципиально:
**mbCAN этого кадра не видит**, VP читает флаг из своего COM-буфера кадра `0xBF`.
(2) Направление кадра по флагу `+0x30` **не доказано**: у кадра `0x100`, куда VP **пишет** LOCK/ENGINE
(`FUN_0009dc0e` → `FUN_0003ed04` → `FUN_000404ee` → `FUN_00041444` отправка), флаг тоже `0`, как у `0xBF`;
у кадров со статусами, которые VP читает (`0x40`, `0x73`, `0x93`), — `1`. Похоже, флаг означает
«циклический приём»/«имеет Rx-конфиг» (`+0x3c` → `0x724d0`/`0x724d8`), а не Tx/Rx; в RAM-записи
`+0x10`/`+0x18` направление задаётся отдельно (`FUN_00040480`: `+0x18==1` и `+0x28∈{1,3}` → периодическая
отправка), из ROM-шаблона это не выводится. (3) Ни один writer DID (`FUN_0003ed04`) `0x21f…0x223` в VP
не вызывается, читает `0x220` только шлюз `FUN_0009dbda` — значит, значение в буфер кладёт COM-стек
(принятый кадр `0xBF` либо `Com_SendSignal` по signal-id, `FUN_0004178c` → `FUN_00040636`), а не DID-API.
Имя узла-отправителя в образе не подписано. На стенде без этого узла значение 0 (§4.2).
(4) На шине mbCAN этот флаг не наблюдается. CRT `0x47` его не читает.

**Та же привязка в образе `JX65_EX` 00.00.03 (2025 г.) — Remote Mode переехал в кадр `0xB3`.**
Пользователь предоставил прошивку `00.00.03 TRIP 2.zip` (подтверждена как прошивка блока TBox, март 2025):
`uds_core_file-703002186AA-00.00.03.mot` (RH850 V850, `(C) Hangzhou Yodosmart`, 0xF0000 Б, md5
`00bc87b92662d9406b56c0525d71a0c2`) — это **VP `JX65_EX`**, а не наш `JX65_CL` 2022 г. (`21DA…`,
md5 `21da6127c24ebce6ca46c9e4c2e7c5fb`; совпадение байт 31 %). S-record собирается в `.bin` построчно
(Python), адрес в ROM = смещение в файле **+ `0x10000`** — поэтому инструменту нужен `--base 0x10000`:

```
python tools/vp_did_map.py --image <uds_core_file-...00.00.03.mot.bin> --base 0x10000 --did 220 --frame 50
```

Схема таблиц та же (та же структура записей `0x48` / `0x68` / списки u32), другие размеры и адреса:

| Таблица | Файл (ROM) | Записей | Примечание |
|---------|-----------|---------|-----------|
| DID | `0x585ac…0x63d0c` (ROM `0x685ac`) | **652** (`0x000…0x28b`) | comIdx = позиция у 651 из 652 (последняя `0x28b` — не строго) |
| Кадры | `0x64ba0…0x67d98` (ROM `0x74ba0`) | **123** (`0x00…0x7a`) | `+0x24…0x2c` `FF×8` у **121 из 123** |
| Списки DID | ROM `0x73f30…0x74xxx` | u32 ptr, `0` = конец | все 652 DID привязаны, битых списков 0 |

Поле `+0x40` совпадает с привязкой по спискам у всех 652 записей (0 расхождений, как в `21DA…`).
Два кадра **без** `FF×8` на `+0x24` — там лежат иные данные (например `ffffffff00000000ffffffffff…`):
кадр `0x1a` (CAN-ID `0xFF`, flag 0, DLC 8) и кадр `0x33` (CAN-ID `0x11A`, flag 0, DLC 8). Из-за этого
поиск по `FF×8` даёт разрывы шага `0xd0` (`0x68` + «выпавший» кадр), и инструмент с версии 02.12.2026
при поиске таблицы опирается на `+0x08` = список указателей + валидные CAN-ID/flag/DLC, а `FF×8`
использует только как подсказку для **первого** кадра (в обоих образах он с `FF×8`); при обходе
таблицы кадр без `FF×8` не заканчивает её. Результат для интересующих DID:

| DID | Кадр | CAN-ID | Флаг | DLC | Положение | Сравнение с `21DA…` |
|-----|------|--------|------|-----|-----------|---------------------|
| **`0x220`** (`_CurrentTelematicsMode`) | `0x50` | **`0xB3`** | 0 | 8 | **байт 7, биты 6–10 (5 бит)**, type 1 | в `21DA…` — кадр `0x4d` / `0xBF` / DLC 6 / байт 0 биты 4–5 (2 бита) |
| `0x21f` | `0x4f` | `0xB0` | 1 | 8 | байт 4 биты 2–3 | в `21DA…` — тот же кадр `0xBF`, байт 0 биты 0–1 |
| `0x221` | `0x50` | `0xB3` | 0 | 8 | байт 5 биты 3–7 (5 бит) | в `21DA…` — байт 2 биты 0–1 |
| `0x222` / `0x223` | `0x50` | `0xB3` | 0 | 8 | байт 7 бит 5 / байт 5 бит 2 | в `21DA…` — байт 3 биты 6–7 / байт 4 биты 3–4 |
| `0x224…0x235` | `0x50` | `0xB3` | 0 | 8 | байт 5 бит 1, байт 5 бит 0, байт 4 биты 3–5, байт 4 биты 0–2, байт 3 биты 0–1, байт 3 биты 2–3, байт 2 биты 6–7, байт 2 биты 4–5 (`0x22b`), байт 2 биты 2–3 (`0x22c`), байт 2 биты 0–1, байт 1 биты 6–7, байт 1 биты 3–5, байт 1 биты 0–2, байт 0 бит 5, байт 0 бит 4 (`0x232`), байт 0 бит 3 (`0x233`), байт 0 бит 2 (`0x234`), байт 0 биты 0–1 (`0x235`) | в `21DA…` — группа разложена по кадрам `0x4e…0x51` (`0xCB`/`0xD3`/`0xE6`/`0x103`), по 1 биту в байте 1 |
| `0x23b` | `0x52` | `0xD6` | 0 | 6 | байт 0 биты 0–1 | в `21DA…` — `0x23b` в кадре `0x50` / `0xE6` |
| `0x183` LOCK / `0x189` ENGINE | `0x38` | `0x84` | 1 | 2 | байт 3 бит 7 / байт 5 биты 0–1 | в `21DA…` — кадр `0x39` / `0x100` / flag 0 / DLC 8 / байт 1 биты 2–3 и байт 3 биты 0–1 |
| `0x33` / `0xE6` / `0x199` | `0x09` / `0x1b` / `0x3d` | `0x77` / `0x8C` / `0x11C` | 1 / 1 / 0 | 8 | байт 1 бит 0 / байт 3 бит 5 / байт 0 биты 3–5 | в `21DA…` — `0x40` / `0x73` / `0x93` |
| `0x1cf` / `0x1de` | `0x40` / `0x44` | `0x8` / `0xA8` | 0 / 1 | 8 | байт 5 (1 Б) / байт 5 биты 1–7 | в `21DA…` — `0x9` / `0xA` |

Выводы по `JX65_EX`: (1) **Remote Mode (`0x220`) живёт в кадре `0xB3`**, а не `0xBF` — CAN-ID
приватной шины TBox изменились между редакциями 2022 и 2025 г. (то же для `0x21f` → `0xB0`,
LOCK/ENGINE → `0x84`), так что привязку из `21DA…` нельзя переносить на другие прошивки: перед
использованием прогонять `vp_did_map.py` на образе конкретного блока. (2) Поле `0x220` описано как
**5 бит с бита 62**, т.е. биты 62–66 при DLC 8 (биты 0–63) — три бита выходят за пределы кадра.
Это не ошибка разбора: в обоих образах 28–29 DID имеют `bitOff+len > DLC*8` (AUTOSAR COM читает
такое поле как 0 / не обновляет), а `0x221` — тоже 5 бит, но внутри кадра (биты 43–47). Похоже,
ROM-шаблон задаёт максимально возможную ширину, а фактическая длина/фактическая позиция
проставляются в RAM-конфиге (`_DAT_febe44d4` в `21DA…`), инициализатора которого в образе нет.
Что реально читает `0x220` в 2025-й прошивке — **по образу не установить** (нужен Ghidra-разбор
`JX65_EX`, код writers/readers в новом образе не исследовался) либо живой захват шины. (3) mbCAN ГУ кадр `0xB3` также не видит (ID ≤ `0x103` на приватной шине; на mbCAN другие ID), вывод (1) из
блока `21DA…` выше остаётся в силе. (4) Кадры `0x1a`/`0x33` без `FF×8` — не особенность Remote Mode,
просто другая заливка `+0x24`; их DIDs (`0x0cf…0x0dc`, `0x14b`/`0x14c`) к `0x220` отношения не имеют.

---

## 5. VP: EXEC — `FUN_0009dfc6` (`0x9dfc6`, switch по `DAT_febf6780`, JT `@0x9e008`, 59 веток)

`FUN_0009dc0e()` перед switch — сброс всех VCTL DID (запись `0` в `0x183,0x180,0x181,0x184,0x185,0x182,0x186,0x187,0x18e,0x189,0x188,0x18c,0x194,0x18d,0x191,0x192,0x193,0x196,0x1bb,0x1bc,0x1bd,0x1be,0x1c1`, `1` в `0x196`).
`local_34[]` = копия `DAT_febf6789..` (**кадр со смещением 1**, т.е. `local_34[0]` = кадр `[1]`).

| Type | Case | APP (`DAT_febf6822==1`) | BLE |
|------|------|------------------------|-----|
| **0x00 ENGINE** | `0xec` | `local_34[0]==1 \|\| (DAT_febf678a==1 && DAT_febf6793==1)` → `v=1` else `v=2` → **DID `0x189` ← v** | `DAT_febf6823 ∈ {3,0x15,0x16}` → `0x136←3` else `0x136←4`; `DAT_febf6824=1` |
| **0x02 LOCK** | `0x26c` | `local_34[0]==1` → `v=1`; `==0` → `v=2`; иначе `v` не меняется (bStack_35 garbage) → **DID `0x183 ← v`**, затем **`0x18b ← ~v`** | `DAT_febf6823==1` → `0x136←1` else `0x136←2` |
| 0x03 FIND | `0x2cc` | `0x187 ← 1` | `0x136←5` + inverse |
| 0x04 WINDOWS | `0x31a` | `0x180←f(local_34[2])`, `0x181←f(local_34[0])`, `0x184←f(local_34[1])`, `0x185←f(local_34[3])` (`FUN_0009df1c` = map) | `0x136←6/7` |
| 0x05 ROOF/DWM | `0x3ca` | `DAT_febf678f==1 \|\| local_34[0]==1` → `0x182←1`; `local_34[0]==0` → `0x182←2` | `0x136←8/9` |
| 0x06 SEAT | `0x454` | `local_34[0]`: 1→`0x186←1`, 0→`0x186←2`, иное→`0x186←0` → inverse `0x1c2`? (нет — `0x18b`) | — |
| 0x07 seat hv | `0x49e` | `0x1bb←v, 0x1bc←v`, `*2` → `0x1c2` | — |
| 0x08 | `0x4ea` | — | `0x136←10/11` → `0x13a` |
| 0x09 AUTOAIR | `0x538` | по `DAT_febf6818` (шаг): `0x192←main tmp`, `0x193←vice tmp` → `0x198` | — |
| 0x0A PUR/FAN | `0x65c` | `local_34[0]==1\|\|local_34[8]==1` → «scene pur send» `0x18e←1`; `==0` → «FAN OFF send» `0x18e←0` | — |
| 0x18 | `0x6d8` | `0x192/0x193 ← local_34[5]*2` | — |
| 0x1A | `0x728` | `0x191←3` (`DAT_febf6818==2`) | — |
| 0x1B SCENE | `0x6a4` | `local_34[0]∈{0,1,2}` → `0x1c1←1`; `==3` → `0x1c1←2` → `0x1c2` | — |
| 0x1D | `0x77c` | `0x1bd←1/2` → `0x1c2` | — |
| 0x1E | — | — | — |
| 0x32 STEERING | `0x7d4` | `0x1bb/0x1bc←6`, `*2` → `0x1c2` | — |
| 0x33 | `0x832` | `0x1be←1` (`DAT_febf6818==0` → `0x190←1`) → `0x1c2` | — |
| 0x34 STERILIZE | `0x8c6` | `0x191←1/2` | `0x136←0x13` |
| 0x35 REPID_HEAT | `0x93e` | `0x194←1` (`DAT_febf6818==2`), `0x193←1` (`==3`) | `0x136←0x14` |
| 0x36 REPID_COOL | `0x98c` | `0x18d←6` | — |
| 0x38 | `0x9fc` | windows all: `0x180/181/184/185←2` → `0x198` | — |
| 0x39 | `0xa00` | `0x180/181/184/185←3` (on) / `1` (off) → `0x198` | — |
| 0x3A | `0xa00` | то же | — |

`FUN_0003ed04(did, &val)` = **запись DID** (Com-signal через таблицу `_DAT_febe44d4`, `FUN_00040bd0` = Com_SendSignal → IPdu → CAN). Возврат `0x81` = «DID not found», `0x80` = «ошибка».

### 5.1 Значения для LOCK / ENGINE

```
Параметр, который сравнивает EXEC, — **байт 9**, не байт 1.
`FUN_0009dfc6` копирует кадр с `0xfebf6789` (= байт 9 буфера `0xfebf6780`).
Байт 1 попадает только в эхо результата и на решение не влияет.
Проверка 10.12.2026: при байте 9 = 0 (все кнопки так и слали) VP писал значение 2,
замки открывались. Байт 9 = 1 — вторая ветка, на машине ещё не проверялась.

LOCK   (type 0x02): frame[9] = 1 → DID 0x183 ← 1,        DID 0x18b ← 0xFE
                    frame[9] = 0 → DID 0x183 ← 2 (открыло замки), DID 0x18b ← 0xFD
ENGINE (type 0x00): frame[9] = 1 → DID 0x189 ← 1 (ON)
                    frame[9] = 0 → DID 0x189 ← 2 (OFF)
```

---

## 6. VP: CHECK — `FUN_0009ec5c` (`0x9ec5c`, JT `@0x9ec98`, 59 веток)

Возвращает `true` = «не готово / ошибка» (остаёмся в state 7 и ждём), `false` = «OK».
`FUN_0003ee02(did, &out)` = чтение DID.

| Type | Логика CHECK |
|------|--------------|
| 0x00 ENGINE | `0x33` (engine state). `local_30[0]==1 \|\| (DAT_febf678a==1 && DAT_febf6793==1)` → `LAB_9f5e6` (`return bStack_33 != 1`). Если `local_30[0]!=1` и не (678a&&6793): если `local_30[0]!=0` → `true`; если `DAT_febf678a!=1` → `true`; если `DAT_febf6793!=0` → `true`; иначе `LAB_9f5fe` (`return bStack_33 != 0`). Итог: ON → ждём `0x33==1`; OFF → ждём `0x33==0` |
| 0x01 AIRCOND | airstep: `DAT_febf67e9` 0→`0x19f/0x19b`, 1→`0x1ce`, 2→`0x19c`, 3→`0x19d`; OFF → `0x19f` |
| **0x02 LOCK** | `0xe6` (door lock state). `return (DID_0xe6 != желаемое)` — т.е. ждём подтверждения замка |
| 0x03 FIND | `0x222` |
| 0x04 WINDOWS | `0x201,0x200,0x1ff,0x1fe` |
| 0x05 ROOF | `0x221` |
| 0x06 SEAT | `0xdb` |
| 0x07 | `0x20b,0x20a` → `!= 3` |
| 0x09 AUTOAIR | `0x19f,0x199,0x19a`, `DAT_febf6818` (шаг) |
| 0x0A | `0x1a9` |
| 0x18 | `0x19f,0x199,0x19a` |
| 0x1A | `0x19f,0x199,0x19a` (`cStack_34/35 != '0'` → NOT OK) |
| 0x1B SCENE | `return false` (всегда OK) |
| 0x1E | `0xc8` (200): `local_30[0] ∈ {0,1,2}` |
| 0x32 | `0x1de` |
| 0x33 | `0x20b,0x20a` → `!= 6`/`!= 1` |
| 0x34 | `0x223` |
| 0x35/0x36 | `0x19f,0x199,0x19a` (+`DAT_febf6822`) |
| 0x38 | `0x19f,0x19c` |
| 0x3A | `0x201..0x1fe`: `local_30[0]==0` → ждём `1`, иначе `3` |

---

## 7. VP: RESULT — `FUN_0009fbde` (`0x9fbde`, JT `@0x9fc3e`, 59 веток)

* APP-путь (`DAT_febf6822==1`): `FUN_000958b4(0xf,0x2f,0x26,0xfebf67ad,0x1a,0)` → `FUN_00094fcc` —
  **отправка 26-байтного результата в APP** по MCI (заголовок `8E 5D`, dst `0x2f`, src `0xf`, cmd `0x26`), затем `FUN_00096d34("…send result", 0xfebf67ad, 0x1a)` (hexdump).
* BLE-путь: `FUN_00096ad6("[BLE][VCTL] lock ctrl success")` + `FUN_000a315e(DAT_febf6823, 1)` → `FUN_0007d7e2(0x81,[type,1],2)` (уведомление BLE-модуля).
* ENGINE (`0xec`): «engine on before air/auto/repid/defrost/sterilize/green/heat/wheel/seat» → `uRamfebf6817 = 1`; «scene engine on/off» (`DAT_febf67ea==0x1b`); иначе `FUN_000958b4` + «send result».
* LOCK (`0x386`): BLE → «lock ctrl success» → `LAB_a0484`; APP → send result `0xb4154`.
* FIND (`0x3d2`), WINDOWS (`0x41e`), DWM (`0x48a`), SEAT (`0x526`), TRUNK (`0x576` → «trunk ctrl success» → `FUN_000a315e(DAT_febf6823,1)`), AUTOAIR (`0x58e`), PUR (`0x5de`), `0x6be` = scene errorcode (`FUN_0009ebca/ebf6`, min из 9 байт `0xfebf67be`), WHEEL (`0x712`), SEAT_VEN (`0x760`), STERILIZE (`0x7b6`), REPID (`0x802`/`0x85e` → `DAT_febf6822==2`), `0x8a4`, `0x8dc`, `0x90a`.

Структура результата `0xfebf67ad` (26 байт): `[0]=type` (`cRamfebf67ad`), `[1..3]` ?, `[6]=result code` (`DAT_febf67b7`, default `6`), `[7..9]` msgid, `[10..13]` `DAT_febf678a..678d`, `[7..10]` `DAT_febf6781..6788` … (точная раскладка — по case 0 state machine).

---

## 8. Что это значит для TBox Monitor

1. **LOCK/ENGINE с ГУ = штатный TSP-путь.** TSP-типы = VP-типы (`0x02` LOCK, `0x00` ENGINE, §3.3),
   APP принимает команды только из MQTT `winmu/vehicle/down` (mTLS China Mobile SCM, ключ в SE
   модема — `docs/TBOX_PROXY_RU.md`, «Облачный канал TBox»), поэтому с ГУ путь — **прямой CRT `0x26`**
   с теми же типами и `[1]` = 1/0 (то, что шлёт `CrtVctrlProtocol.buildVpLock/buildVpEngine`).
   `buildLock`/`buildEngine` с `0x14`/`0x20` — из третьей прошивки (tbox_bot), для нашего TBox
   не существуют (DEFAULT в APP, VP-switch их не знает).
2. Условия на стороне VP: NM wakeup → напряжение → **Remote Mode (DID `0x220` ∈ {1,2})** → EXEC.
   Без Remote Mode VP ответит `0x6f` «CTRL_NOREMOTEMODE» (BLE: `0x79`).
3. Результат приходит в APP (26 байт, cmd `0x26`), APP логирует `VCTRL_TYPE_*`. Для ГУ
   обратной связи по tbox-proxy нет — только по CAN-состоянию (`0x315` замки, `0x33` двигатель).
4. **LOCK значения DID `0x183`**: `1` = unlock, `2` = lock (+ inverse `0x18b`). **ENGINE DID `0x189`**: `1` = ON, `2` = OFF.
   CHECK ждёт `0xe6` (замки) / `0x33` (двигатель) == целевому.
5. Остальные VP-типы (`0x01,0x03..0x0A,0x18..0x3A`) также доступны прямым CRT `0x26`.

### 8.1 Реализация в Monitor (сделано)

`CrtVctrlProtocol` (`uda/UdaProtocol.kt`):
* `VP_*` константы типов, `VP_ACTIVE_TYPES`, `VP_LOCK_DID=0x183`, `VP_ENGINE_DID=0x189`, `VP_OFF_PARAM0=9`.
* `buildVpLock(unlock)` / `buildVpEngine(on)` / `buildVpSimple(type, param)` — кадр 45 байт,
  `[0]=VP type`, `[9]=param`.
* `buildLockClose()` / `buildLockOpen()` = `buildVpLock(false/true)` (`[0]=0x02`, байт 9 = 1 / 0).
  Параметр EXEC берёт из **байта 9** (`0xfebf6789`). Сборка 1.2.7 клала его в байт 1,
  байт 9 оставался 0, и замок, и двигатель шли в ветку `== 0` (значение DID 2).
  На машине 10.12.2026 это открывало замки. Unlock шлёт байт 9 = 0, Lock — байт 9 = 1.
* `buildLock`/`buildEngine` (APP-типы `0x14`/`0x20`) оставлены как эксперимент (не работают через APP).

Пути отправки: `BackgroundService.ACTION_CLOSE/ACTION_OPEN` → `crtCmd(CRT_CMD_VCTRL, frame, …)`;
произвольный кадр — `ACTION_CRT_VCTRL` + `EXTRA_CRT_VCTRL_HEX` (45 байт hex) → `crtVctrlSend(hex)`.

Тесты: `UdaProtocolTest.crtVctrl_openClose_useVpLockTypeAndParamAtOffset1`,
`crtVctrl_vpEngine_paramAtOffset1`, `VctrlHexFrameParserTest` (hex-поле вкладки),
`:app:testRuDebugUnitTest`.

### 8.2 Вкладка «Эксперименты» (`EXPERIMENTS`)

Вкладка выключена по умолчанию — включается в настройках левого меню (как и остальные
скрытые вкладки). Содержимое (`ui/ExperimentsTabContent.kt`):

**Пробное чтение UDS.** Под командой CRT: скорость ECM и напряжение АКБ из каталога Jetour (`7E0` / `220108`, `220148`, `22010A`). Кнопка шлёт UDA DiagReq ReadDid. Сырой ответ пишется под секцией; формула каталога применяется только к `62` + DID. CanTP в приложении не собран, кадр `22`+DID только показан. Подробности — [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md) (раздел UDA).

**Команда CRT.** Поле над VCTRL: первый байт — номер команды, дальше payload
(`parseCrtCommand` в `crt/CrtCommand.kt`). Чипы подставляют кадры, которые сервис и так шлёт
из `BackgroundService` (`01 00 00` версия, `12 00 00 01 04/05/0F` GetDid SW/HW/VIN,
`10 01 01` напряжения, `15 01 02` CAN-кадр, `16 01 01` cycle, `14 03 00` HDM), плюс
`2A 05` (BLE-инфо, §3.4) и `2B 02` (перезагрузка TBox — тот же payload, что `crtRebootTbox`).
Чип только заполняет поле; уходит кадр по «Отправить команду»
(`ACTION_CRT_CMD` → `crtRawSend` → `crtCmd`). На CRT 3.3.9 живые cmd — `0x01…0x3F`;
`0x46`/`0x47` модуль отвергает (§4.2), но поле их не блокирует. Ответ (cmd или cmd+`0x80`,
окно 5 с) пишется под полем; для `0x81` и GetDid `0x92` рядом показывается текст.
Команды `0x20…0x3F` CRT отдаёт в VP, по UDP ответа часто нет.

**VCTRL.** Кнопки Unlock / Lock / Engine ON / Engine OFF шлют готовые кадры
`CrtVctrlProtocol.buildVpLock/buildVpEngine` → `BackgroundService.ACTION_CRT_VCTRL` +
`EXTRA_CRT_VCTRL_HEX` → `crtVctrlSend(hex)` → `crtCmd(CRT_CMD_VCTRL, …)`. Произвольный кадр —
hex-поле: ровно **45 байт**, разделители — любые пробелы/переводы строк, токены `1..2` hex-символа
(без `0x`), регистр не важен (`parseVctrlHexFrame`). Короче или длиннее 45 байт — «Отправить»
выключена: поле только для vctrl CRT `0x26`. Кадр `47 01 02 20` кладётся в поле «Команда CRT» выше;
на CRT 3.3.9 cmd `0x47` модуль отвергает (§4.2).
Чтение DID `0x220` — §4.1, скрипт на ПК. Под полем показывается последняя отправленная
строка. Кнопки активны только при подключённом tbox-proxy (`TboxRepository.tboxConnected`),
иначе — «TBox не подключён». Шлюз MCU (NM → напряжение → Remote Mode DID `0x220`) показан
подсказкой под кнопками.

**MCU log.** Кнопка «Скачать MCU log» (активна при живом ADB-подключении из вкладки ADB,
USB или TCP) читает `/ydsdata/mmc0/log/mculog/*.log` (`ls`, затем `cat` каждого файла через
`streamShell`, байты 1:1) в `Загрузки/tbox_mcu_log/<yyyyMMdd_HHmmss>/`; лимиты — 64 файла,
64 MiB на файл (большой файл обрезается с пометкой «truncated»), кнопка «Стоп» прерывает.
Пока идёт скачивание, ADB-консоль/скрипты/logcat недоступны (общий флаг занятости). Это и есть
«новый захват mculog» из §9: нажать Remote-кнопку, затем скачать лог и искать в нём
`recv_VctrlCmd` / `lock ctrl success` / `CTRL_NOREMOTEMODE`.

**«Файлы log не найдены» (01.12.2026, машина, Monitor 1.2.6, TBox подключён) — причина найдена и
исправлена.** TBox — это **OpenWrt 21.02** (не Android), `/bin/ls` с `TERM=linux` красит вывод
цветом даже без tty: `ls /ydsdata/mmc0/log/mculog/*.log` возвращает
`ESC[1;32m/ydsdata/mmc0/log/mculog/mculog_….logESC[0m`. Парсер брал имя после последнего `/`, получал
`mculog_….logESC[0m`, проверка `endsWith(".log")` падала — все файлы отбрасывались, Toast показывал
`no *.log files on TBox`, хотя на модуле лежат 3 файла (`mculog_1970010116…`, `…1970010200…`, `…1970012017…`,
по ~1 МБ, `drwx------ root`). В 1.2.7+: команда листинга `ls --color=never …` **и** парсер снимает
ANSI-escape (`AdbMcuLogCapture.stripAnsiEscapes`) — двойная защита; stderr/exit-код пустого листинга
попадают в Toast и в журнал (`MCU log: no *.log files in … (ls: … , exit N)`). Shell на TBox —
`uid=0(root)`, авторизация ADB на модуле отключена (`ro.adb.secure` отсутствует). `cat` отдаёт байты
1:1 без цвета. Для отладки вручную на вкладке ADB (USB → TBox): `ls --color=never -la
/ydsdata/mmc0/log/mculog/`; inline-команды без `(`, `base64`/`stat`/`od` на модуле нет.

*Скачать MCU log после команды (кнопка во вкладке) и приложить к анализу §9.*

**Bakup.** Кнопка «Скачать bakup» рядом с MCU log читает файлы `/ydsdata/bakup`
(`ls --color=never -p`, затем `cat` каждого файла) в `Загрузки/tbox_bakup/<yyyyMMdd_HHmmss>/`.
Обычно там один `TBOX_VP.bin` — копия, которую `ldr` кладёт после своей успешной установки.
`ota_vp` этот каталог не обновляет. Лимиты и занятость ADB те же, что у MCU log.

### 8.3 Следующие шаги

* Проверить на авто кнопки вкладки при выключенном ключе: в mculog должно быть `keystate OFF`,
  затем `lock ctrl success` и физические замки; затем `engine` (`00 01` on, `00 00` off).
  На стенде `96071A5F` (02.12.2026) тот же кадр `02 01` дал `keystate ON`,
  `_CurrentTelematicsMode=0`, `0x6F` — keystate там не 1, до EXEC не доходит (§4.2).
* **Remote Mode (DID `0x220`)** — шлюз только ветки keystate ON (§4.2). Локально не пишется:
  CRT `0x46`/`0x47` на прошивке 3.3.9 invalid, SetDid `0x13` адресует только 8-битные DID
  `0x00…0x24` и `0x80…0x85`. Кадр `0xBF` на столе некому прислать. На машине с ключом OFF
  этот DID не нужен; с ключом ON кузов уже должен публиковать 1 или 2.
* Скачать MCU log после команды (кнопка во вкладке, с 1.2.7 листинг работает — §8.2);
  в логе искать `keystate`, `_CurrentTelematicsMode=`, `CTRL_NOREMOTEMODE`, `lock ctrl success`.
* Опционально: вывод результата из tbox-proxy лога / CAN-состояния (`0x315`, `0x33`).
* **Эксперимент «BLE-инфо TBox'а»** (§3.4): на вкладке чип «BLE-инфо» заполняет CRT `0x2A`,
  payload `05` (MCI `0x2f/0x23/0x2a`). Ответ VP (`[BLE]vin`, `[BLE]bluetooth_mac/uuid/randnum/passwd`)
  по UDP может не прийти — его снимают в mculog. Для управления с телефона это **не нужно**
  (ключ выдаёт только TSP) — путь остаётся телефон ↔ ГУ по RFCOMM (`PhoneDirectWire`).

---

## 9. Открытые вопросы

* Как именно APP упаковывает 45 байт в GATE-биты (`FUN_000a5208(x,0,10)` — 10-битные поля) —
  для ГУ это неважно, если слать CRT `0x26` **напрямую** (CRT принимает сырые 45 байт).
* Точная раскладка 26-байтного результата и кодов (`6` = OK? `0xce/0x70/0x6f` = ошибки NM/вольтаж/Remote).
* Где VP вызывает state machine (dispatcher в RAM-таблице) — для реализации не требуется.
* **Кадр замка со стенда есть (02.12.2026, вечер).** `mculog_20250621112648.log`: `recv_VctrlCmd` `02 01`, `keystate ON`, `_CurrentTelematicsMode=0`, `CTRL_NOREMOTEMODE` / `0x6F` — дважды, второй раз после отвергнутого SetDid `0x46` (§4.2). `lock ctrl success` и `engine ctrl success` по-прежнему не встречались. Старые дампы без единой VCTL-сессии:
  `D:\Dashing\TBox\TBox\ydsdata\mmc0\log\mculog\*.log` (10 файлов, 2023-11 … 2025-11) и
  `…\armlog\arm_info.log.*` (11 файлов), плюс `D:\Dashing\журналы\**` (ГУ-логи Monitor и zip).
  Единственные VCTL-строки — `[APP][VCTL]yds_vctl_init` и `[APP][VCTL]Mt exist:true`
  (init при каждой загрузке VP: 88 в `mculog_20250910030736.log`, 6/4/2/8 в четырёх других).
  Ни `lock ctrl success`, ни `engine ctrl success`, ни `recv_VctrlCmd`, ни `CTRL_NOREMOTEMODE`,
  ни `_CurrentTelematicsMode=` (02.12.2026 — проверка по всем 10 `mculog`)
  не встречаются — в этих дампах ни одной VCTL-сессии не было. Для валидации нужен **новый захват**
  mculog при выполнении команды с ГУ (после включения Remote Mode).
* **Кто кладёт DID `0x220`** — кадр `0xBF` приватной CAN (§4.1, §4.2). На том же кадре статусы шага климата, которые VP только ждёт; writer'а `0x21F…0x223` нет. TSP шлёт только `MsgRemoteControlCmd` и этот байт не пишет: при `keystate OFF` он и не нужен. На стенде значение измерено: **0**. CRT `0x46`/`0x47` этот CRT отвергает, 8-битный SetDid `0x13` номер `0x220` не содержит. CAN-id `0x220` журнала ГУ — другой объект (`RAW_VALUE_FORMULAS_RU.md`). Имя узла, который передаёт `0xBF` в машине, по образу не подписано. Код конфигурации TBox (штрихкод дилерского отчёта, `DID_MANU_CFG_INFO`) задаёт флаг `Mt exist` (байт 2, маска `0xE0`), не `0x220`.
  **Привязка прошивко-зависима (02.12.2026):** в образе VP `JX65_EX` 00.00.03 (2025 г.) `0x220` —
  **байт 7, биты 6–10 (5 бит) кадра `0xB3`**, `0x21f` — кадр `0xB0`, LOCK/ENGINE — кадр `0x84`
  (§4.1, «Та же привязка в образе `JX65_EX`»); CAN-ID и раскладка полей приватной шины между
  редакциями 2022 и 2025 г. изменились. Writers/readers в `JX65_EX` кодом (Ghidra) не исследовались,
  поле `0x220` там выходит за DLC — что реально читает `0x220` в 2025-й прошивке, по образу не установлено.
  Перед использованием на другом блоке — прогонять `python tools/vp_did_map.py --image <образ> --base 0x10000`
  (`--base` только для S-record-образов `uds_core_file-*.mot`).
* **Штатный BLE-модуль для «своего» телефона** (§3.4): ключ (90 Б) и numlist (20 Б hash) выдаёт TSP
  (`MsgBleKeyUpdate`/`MsgBleNumberList`), APP — транзит в VP (MCI `0x2A`), VP — в MCU (`0x46`/`0x0c`).
  Без TSP добавить телефон нельзя; BLE-путь VCTL к тому же проходит тот же шлюз `0x220`
  (`[BLE][VCTRL] vctrl error,no remote mode`). Открытый пункт — что именно делает MCU на `0x46`/`0x0c`/`0xf`
  (формат ключа, проверка на модуле): нужен дампа MCU, в APP/VP этого нет.
* ~~Расхождение адресов `FUN_0009dbda` и `FUN_0009fb5a`~~ — объяснено на аудите 02.12.2026 (§4.1):
  это две разные прошивки VP (`21DA…` наш / `6F7E…` чужой, сдвиг `+0x1F80`), в них разные DID
  (`0x220` / `0x232`). Ghidra-проект `…\ghidra_proj\TBoxVp` — наш образ; при новых адресных ссылках
  декомпилировать в нём (`analyzeHeadless … -process TBOX_VP.bin -noanalysis -postScript …`).

---

## Приложение A. Карта функций VP (наш образ)

| Адрес | Имя (наше) | Роль |
|-------|-----------|------|
| `0x958b4` | `mci_send` | → `FUN_00094fcc` |
| `0x94fcc` | `FUN_00094fcc` | MCI-отправка (заголовок `8E 5D`, XOR) |
| `0x96ad6` | `log` | лог с таймстампом |
| `0x96d34` | `hexdump` | hex-дамп в лог |
| `0x93fde` | `ring_push` | ring-буфер push (`0xfebf67cd`) |
| `0x9422c` | `ring_pop` | ring-буфер pop |
| `0x9dc0e` | `did_reset_all` | сброс всех VCTL DID |
| `0x9dfc6` | **`vctl_exec`** | EXEC switch (JT `0x9e008`) |
| `0x9ec5c` | **`vctl_check`** | CHECK switch (JT `0x9ec98`) |
| `0x9fbde` | **`vctl_result`** | RESULT switch (JT `0x9fc3e`) |
| `0xa054c` | **`vctl_state_machine`** | state machine (JT `0xa0580`) |
| `0xa241c` | `crt_cmd26_handler` | handler CRT `0x26` от APP (а также приём от BLE-модуля — `FUN_000a30f6`) |
| `0x9da14` | `app_recv_vctrl` | «APP recv_VctrlCmd», push ring, `DAT_febf6822 = 1` |
| `0x9cae8` | **`ble_vctrl_remap`** | `[APP]recv BleVctrlCmd`, полный remap BLE→VP (§3.4), `DAT_febf6823` = исходный тип |
| `0x9e9ee` | `ble_vctrl_remap_stub` | пустая (size 1) — не используется |
| `0x9cab0` | `ble_push_ring` | push в ring, `DAT_febf6822 = 2` (source = BLE) |
| `0x9ca62` | `ble_not_idle_check` | `[BLE][VCTRL] ctrl error, not idle status` |
| `0x9db92` | `check_undervolt` | under-voltage |
| `0x9dbda` | `check_remote_mode` | Remote Mode (DID **`0x220`** ∈ {1,2}), ридер `FUN_0003ee02`; строка `0xb36e0` (§4.1). В чужом образе `6F7E…` — `0x9fb5a`, DID `0x232`, ридер `FUN_0003f7ec` |
| `0x9dbc6` | `keystate` | keystate read |
| `0x8317c` | `nm_status` | CAN NM status |
| `0x3ed04` | `did_write` | запись DID (→ Com → CAN) |
| `0x3ee02` | `did_read` | чтение DID |
| `0x7d7e2` | **`mcu_send`** | общий отправитель VP→MCU (`0x46` ключ, `0x0c` numlist, `0x47` BLE-опрос, `0x81` результат, `0x43/0x41/0x45/0x44` BLE-периодика, `0x8b` VIN/SN, `0x8e` RTC, `0x2/0x3` ...) |
| `0xa315e` | `ble_vctl_result` | BLE VCTL result (`0x81 [type,code]`), только при `DAT_febda108 == 0` |
| `0xa49ba` | **`app_mci_0x2a_dispatch`** | «[APP]Recv Arm Data pData[0]=%d» — приём MCI `0x2A` от APP: `5/6/7/8/0xb/0xe/0xf` → BLE-обработчики (§3.4) |
| `0xa4346` | `ble_info_send` | тип 5: собрать `vin/mac/uuid/randnum/passwd` → `FUN_000a42f6(5, buf, 0x27)` |
| `0xa34d6` | `ble_info_build` | сборка 39-байтной BLE-инфо (`FUN_0008fefa(0xf, vin)`, `FUN_000a345c` hex→mac) |
| `0xa437e` → `0xa340c` | `ble_key_to_mcu` | тип 6: 90-байтный ключ → MCU cmd **`0x46`** |
| `0xa438a` → `0xa33ee` | `ble_numlist_to_mcu` | тип 7: 20 байт → MCU cmd **`0x0c`** |
| `0xa4aae` | `ble_module_recv` | «[APP] cmd2:%x data1:%d» — приём от BLE-модуля: cmd 1 (90 Б unique) → MCU `0x46`; cmd 2 → MCU `0x47` («проснулся») |
| `0xa42f6` | `ble_module_send` | `FUN_000958b4(0xf, 0x2f, 0x2a, [cmd, data], len+1)` → BLE-модуль через CRT |
| `0xa2fdc` / `0xa2fa4` | `ble_result_from_mcu` | «blue_result %d, mcu_result %d» / numlist → `FUN_000a42f6(6/7, …)` → APP |
| `0xa34b8` / `0xa3670` | `mcu_busy_set/clr` | `DAT_febda108` («MCU занят BLE») = 1 при MCU `0x47`, сброс через 45 тиков |
| `0xa4654` / `0xa44f6` | `ble_key_confirm` | тип `0xf`: подтверждение ключа → MCU `0xf` (26 Б), 7 × 100 мс; из `FUN_000a3ba4` (10 мс) |

## Приложение B. Адреса строк (наш образ, `.rodata`)

| Строка | Адрес |
|--------|-------|
| `lock ctrl success` | `0xb416e` |
| `engine ctrl success` | `0xb4124`? (см. `s__APP__VCTL_turn_on_engine_succes_000b4c18`) |
| `CTRL_NOREMOTEMODE` | `0xb4855` |
| `keystate ON` / `OFF` | `0xb4848` / `0xb461e` |
| `VCTRL_TYPE_ENGINE` (APP) | `0xb3759` |
| `VCTRL_TYPE_ENGINE` (BLE) | `0xb3777` |
| `Current Ble CtrlCmd` | `0xb48c1` |
| `scene_engine` | `0xb4907` |
| `vctl:%d` | `0xb561d` |
