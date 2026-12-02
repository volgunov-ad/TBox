# TBox VP: удалённое управление (VCTL) —逆向 MCU-прошивки `TBOX_VP.bin`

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
| Условия VP (state machine) | CAN NM wakeup (`FUN_0008317c`) → напряжение OK (`FUN_0009db92`) → **Remote Mode** (`FUN_0009dbda`, DID **`0x220`** ∈ {1,2}; в чужой прошивке VP — `0x232`, §4.1) → keystate/«engine before» → EXEC |
| Обратный путь | Результат 26 байт (`0xfebf67ad`) → APP через MCI (`FUN_000958b4(0xf,0x2f,0x26,…)` = `FUN_00094fcc`, заголовок `8E 5D`, cmd `0x26`); BLE-модуль — `FUN_000a315e(type, code)` → `FUN_0007d7e2(0x81,[type,code],2)` |

**Важно:** APP (`recv_cmd_vctrl`, `Tbox_bot`'s `send_vctrl_to_mcu`) использует **свою** таблицу
`RemoteControlCmdType` (`0x14` LOCK, `0x20` ENGINE), но **в MCU не пересылает** `0x14`/`0x20`
(DEFAULT в jump table) и вообще шлёт кадр с **APP-типом в `[0]`**, а VP-switch идёт по
**VP-типу**. Поэтому для LOCK/ENGINE ГУ должен слать CRT `0x26` **напрямую с VP-типами**
(`0x02`/`0x00`) — CRT `MsgHandler` пропускает cmds `0x20…0x3F` в MCU, минуя APP jump table.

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
(buffer full → `DAT_febf6822 = 2`). BLE-типы remap в `FUN_0009e9ee` (`recv_BleVctrlCmd`):
1→`[0]=2,[0xf]=0` unlock; 2→`[0]=2,[0xf]=1` lock; 3→`[0]=0,[9]=1` engine on; 4→`[0]=0,[9]=0` off.

---

## 4. VP: state machine `FUN_000a054c` (`0xa054c`–`0xa1527`, 1126 insn)

State = `DAT_febf677b` (uint32 `DAT_febf677b..677e`). Jump table `@0xa0580` (9 `jr`), `jmp 0xa0580[tp]` на `0xa057a`.

| State | Адрес | Что делает |
|-------|-------|------------|
| **0 IDLE** | `0xa05a4` | `FUN_0009422c(0xfebf67cd, &DAT_febf6780, 1)` — pop кадра из ring в `DAT_febf6780[45]`. Копирует в результат `0xfebf67ad`: `cRamfebf67ad = DAT_febf6780` (type), `0xfebf67bb = DAT_febf6789` (param0), `0xfebf67ae..b1 = DAT_febf678a..678d`, `0xfebf67b2..b5 = DAT_febf6781..6788` (msgid). `DAT_febf67b7 = 6` (default result code). `FUN_000a389a(0, 0x3c)` = NM resume (60 с). Для SCENE (`0x18`/`0x1b`) обнуляет msgid-копию. `DAT_febf67e9=0, DAT_febf6818=0, 0xfebf681a=0, 0xfebf6817=0`. → **state 2** |
| **1** | `0xa0854` | таймер `0xfebf67c7/c8++`, `"NET_ON"` → (переход ниже) |
| **2** | `0xa073e` | `FUN_0008317c()` = NM status. `!=0` → `"CAN NM WAKEUP"`, `0xfebf67c7/c8 = 0` → **state 3**. Иначе `"CAN NM WAKEUP ERROR"`, result code `0xce`, `DAT_febf67b6 = 1` (ошибка), `FUN_000958b4(0xf,0x2f,0x26,…)` → **state 8** |
| **3** | `0xa0802` | `FUN_0009db92()` = under-voltage. `!=0` → APP: `"under vol"`, code `0x70`, `DAT_febf67b6=1`, send, `"CTRL_UNDERVOL"` → state 8; BLE: `"ctrl error, under vol"`, `0x7a` → `FUN_000a315e` → state 8. Иначе `"volt normal"` → **state 4** |
| **4** | `0xa0900` | `FUN_0009dbc6()` (keystate), лог `"keystate OFF"`. **«turn on engine before X»**: для SCENE (`0x1b`) с под-флагами → `DAT_febf678a=1, DAT_febf6793=1` («Scene_No_Engine_Cmd»). Для типов `0x01,0x09,0x35,0x36,0x1a,0x38,0x34,0x18,0x07,0x03` при `DAT_febf6789==1` (уже заведён) — скопировать кадр в `DAT_febf67ea` (45 байт), подменить `DAT_febf6780=0` (ENGINE), `cRamfebf67ad = <тип>`, `0xfebf6817=0`. Безусловно: `cRamfebf67ad = 0x32`, `DAT_febf6780=0, DAT_febf6789=1` → **state 6** |
| **5** | `0xa0de6` | **Remote Mode**: `FUN_0009dbda()`; `!=0` → APP: code `0x6f`, `"CTRL_NOREMOTEMODE"`, `"no remote mode"` → state 8; BLE: `"vctrl error no remote"`, `"Current Ble CtrlCmd"`, `0x79` → state 8 |
| **6** | `0xa0eb8` | **EXEC**: `FUN_0009dfc6()` (на `0xa134a`, `0xa13ee`) |
| **7** | `0xa141c` | **CHECK**: `FUN_0009ec5c()`. Затем: air success (`DAT_febf67e9==2` → code 6, send «air vctl success»); для дефрост/стерилайз/автоэр — повтор EXEC (state 6) по `DAT_febf6818`; `FUN_0009fbde()` (RESULT) если не air; «turn on engine success» → восстановить `DAT_febf6780` из `DAT_febf67ea` → state 6; scene (`0x1b`) — `0xfebf67f4..fb` флаги → state 6 |
| **8** | `0xa23f0` | terminal: result sent, state 0 |

Переходы `DAT_febf677b = N` в конце каждого case.

### 4.1 Remote Mode — `FUN_0009dbda` (наш образ, DID **`0x220`**)

Читает DID **`0x220`** (`_CurrentTelematicsMode`): `∈ {1,2}` = Remote Mode → возвращает `false` («OK»).
Иначе — `true` → `CTRL_NOREMOTEMODE` (код `0x6f` для APP, `0x79` для BLE). Это **главный барьер**:
если TBox не в Remote Mode (обычный режим → не `1`/`2`), LOCK/ENGINE через VP не пройдут.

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
по разным DID — для машины с нашим образом верен **`0x220`**. В реальных дампах CAN (`RAW_VALUE_FORMULAS_RU.md`)
`0x220` уже фигурирует как DID с «мало уникальных значений» — согласуется со статусным флагом.

**Что известно о включении (02.12.2026).** Monitor DID `0x220` **не читает и не пишет** — в коде он
только в подсказке `experiments_vctrl_gate_hint` (`uda/UdaProtocol.kt`); CRT GetDid для HdmData
(`crtCmd(0x12, …)` в `BackgroundService.crtGetHdmData`) закомментирован и относится к 8-битным DID,
не к `0x220`. Единственный известный путь к 16-битным DID — CRT: GetDid/SetDid. В старом боте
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
ни одной VCTL-сессии на этой машине не было и **фактическое значение `0x220` неизвестно**.

**Проверка со стенда (02.12.2026).** UDP-запросы CRT GetDid `0x47` к `192.168.225.1:50047` с ПК
не доходят: стендовый TBox в конфигурации `PID_7252` (CDC ECM), RNDIS-адаптер `MI_00` на ПК в
`CM_PROB_FAILED_START`, маршрут к `192.168.225.1` уходит в default route (`192.168.1.1`); на самом TBox
`br-lan 192.168.225.1/24` без несущей. Из userland TBox UDP-клиента нет (busybox `nc` — только TCP,
`lua` 5.1 без LuaSocket/nixio, `python` нет) — read-only проверку `0x220` можно сделать только с ГУ
(tbox-proxy, вкладка «Эксперименты» → hex-поле: CRT `0x47` кадр `01 02 20`), либо после поднятия
RNDIS-драйвера на ПК (§«Подключение TBox к ПК» в `TBOX_PROXY_RU.md`). Скрипт для ПК:
`python tools/tbox_crt_did_probe.py` (stdlib only, кадры как в `TboxProtocol.fillHeader`:
`8E 5D 00 0D 00 00 01 00 23 50 00 03 47 01 02 20 <xor>` = `… 37`; читает `0x220`, `0x232`, `0x33`,
`0xE6`, `0x233`, `0x234` или `--did <hex>`). `0x232` оставлен в наборе только для сверки: на машине
с нашим образом ожидается «DID not found»/нулевое значение.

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
LOCK   (type 0x02): frame[1] = 1 → DID 0x183 ← 1 (UNLOCK), DID 0x18b ← 0xFE
                    frame[1] = 0 → DID 0x183 ← 2 (LOCK),   DID 0x18b ← 0xFD
ENGINE (type 0x00): frame[1] = 1 → DID 0x189 ← 1 (ON)
                    frame[1] ≠ 1 → DID 0x189 ← 2 (OFF)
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

1. **LOCK/ENGINE через APP (`recv_cmd_vctrl`) не работают** — APP-типы `0x14`/`0x20` в DEFAULT.
   Работает только **прямой CRT `0x26`** с VP-типами (`0x02` LOCK, `0x00` ENGINE) и `[1]` = 1/0.
2. Условия на стороне VP: NM wakeup → напряжение → **Remote Mode (DID `0x220` ∈ {1,2})** → EXEC.
   Без Remote Mode VP ответит `0x6f` «CTRL_NOREMOTEMODE» (BLE: `0x79`).
3. Результат приходит в APP (26 байт, cmd `0x26`), APP логирует `VCTRL_TYPE_*`. Для ГУ
   обратной связи по tbox-proxy нет — только по CAN-состоянию (`0x315` замки, `0x33` двигатель).
4. **LOCK значения DID `0x183`**: `1` = unlock, `2` = lock (+ inverse `0x18b`). **ENGINE DID `0x189`**: `1` = ON, `2` = OFF.
   CHECK ждёт `0xe6` (замки) / `0x33` (двигатель) == целевому.
5. Остальные VP-типы (`0x01,0x03..0x0A,0x18..0x3A`) также доступны прямым CRT `0x26`.

### 8.1 Реализация в Monitor (сделано)

`CrtVctrlProtocol` (`uda/UdaProtocol.kt`):
* `VP_*` константы типов, `VP_ACTIVE_TYPES`, `VP_LOCK_DID=0x183`, `VP_ENGINE_DID=0x189`, `VP_OFF_PARAM0=1`.
* `buildVpLock(unlock)` / `buildVpEngine(on)` / `buildVpSimple(type, param)` — кадр 45 байт,
  `[0]=VP type`, `[1]=param`.
* `buildLockClose()` / `buildLockOpen()` теперь = `buildVpLock(false/true)` (`[0]=0x02`, `[1]=0/1`).
  Раньше они клали `FRONT_LIGHT` (`0x02`) с param в `frame[9]` — VP читает `frame[1]`, т.е.
  оба intents уходили как **LOCK** (`[1]=0`). Теперь `ACTION_OPEN` = unlock, `ACTION_CLOSE` = lock.
* `buildLock`/`buildEngine` (APP-типы `0x14`/`0x20`) оставлены как эксперимент (не работают через APP).

Пути отправки: `BackgroundService.ACTION_CLOSE/ACTION_OPEN` → `crtCmd(CRT_CMD_VCTRL, frame, …)`;
произвольный кадр — `ACTION_CRT_VCTRL` + `EXTRA_CRT_VCTRL_HEX` (45 байт hex) → `crtVctrlSend(hex)`.

Тесты: `UdaProtocolTest.crtVctrl_openClose_useVpLockTypeAndParamAtOffset1`,
`crtVctrl_vpEngine_paramAtOffset1`, `VctrlHexFrameParserTest` (hex-поле вкладки),
`:app:testRuDebugUnitTest`.

### 8.2 Вкладка «Эксперименты» (`EXPERIMENTS`)

Вкладка выключена по умолчанию — включается в настройках левого меню (как и остальные
скрытые вкладки). Содержимое (`ui/ExperimentsTabContent.kt`):

**VCTRL.** Кнопки Unlock / Lock / Engine ON / Engine OFF шлют готовые кадры
`CrtVctrlProtocol.buildVpLock/buildVpEngine` → `BackgroundService.ACTION_CRT_VCTRL` +
`EXTRA_CRT_VCTRL_HEX` → `crtVctrlSend(hex)` → `crtCmd(CRT_CMD_VCTRL, …)`. Произвольный кадр —
hex-поле: ровно **45 байт**, разделители — любые пробелы/переводы строк, токены `1..2` hex-символа
(без `0x`), регистр не важен (`parseVctrlHexFrame`). Под полем показывается последняя отправленная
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

### 8.3 Следующие шаги

* Проверить на авто кнопки вкладки: VP лог `lock ctrl success`, замки физически; затем
  `engine` (`00 01 00…` on, `00 00 00…` off).
* **Remote Mode (DID `0x220`)** — см. §4.1: локального способа включить нет (Monitor DID не пишет,
  запись через CRT `0x46` в старом боте помечена «не работает», телематика привязана к облаку
  `10.2.3.100`). Практический путь: включить удалённое управление в штатном приложении
  Chery/Jetour (консьерж/Remote Control), затем прочитать `0x220` с ГУ через CRT GetDid `0x47`
  (`01 02 20`) — если ответ `1`/`2`, кнопки вкладки должны дойти до EXEC; иначе VP ответит `0x6f`.
* Скачать MCU log после команды (кнопка во вкладке, с 1.2.7 листинг работает — §8.2) и приложить
  к анализу §9; в логе искать `_CurrentTelematicsMode=`, `CTRL_NOREMOTEMODE`, `lock ctrl success`.
* Опционально: вывод результата из tbox-proxy лога / CAN-состояния (`0x315`, `0x33`).

---

## 9. Открытые вопросы

* Как именно APP упаковывает 45 байт в GATE-биты (`FUN_000a5208(x,0,10)` — 10-битные поля) —
  для ГУ это неважно, если слать CRT `0x26` **напрямую** (CRT принимает сырые 45 байт).
* Точная раскладка 26-байтного результата и кодов (`6` = OK? `0xce/0x70/0x6f` = ошибки NM/вольтаж/Remote).
* Где VP вызывает state machine (dispatcher в RAM-таблице) — для реализации не требуется.
* **Реальных кадров lock/unlock/engine в логах нет.** Проверены все дампы VP:
  `D:\Dashing\TBox\TBox\ydsdata\mmc0\log\mculog\*.log` (10 файлов, 2023-11 … 2025-11) и
  `…\armlog\arm_info.log.*` (11 файлов), плюс `D:\Dashing\журналы\**` (ГУ-логи Monitor и zip).
  Единственные VCTL-строки — `[APP][VCTL]yds_vctl_init` и `[APP][VCTL]Mt exist:true`
  (init при каждой загрузке VP: 88 в `mculog_20250910030736.log`, 6/4/2/8 в четырёх других).
  Ни `lock ctrl success`, ни `engine ctrl success`, ни `recv_VctrlCmd`, ни `CTRL_NOREMOTEMODE`,
  ни `_CurrentTelematicsMode=` (02.12.2026 — проверка по всем 10 `mculog`)
  не встречаются — в этих дампах ни одной VCTL-сессии не было. Для валидации нужен **новый захват**
  mculog при выполнении команды с ГУ (после включения Remote Mode).
* **Кто и как выставляет DID `0x220` (`_CurrentTelematicsMode`)** — не найдено: на TBox нет ни
  конфигов, ни строк `telematics mode` вне VP-прошивки; признаков записи через CRT в старом боте нет
  (раздел помечен «не работает»). Строка `_CurrentTelematicsMode=` в логах отсутствует,
  поэтому текущее значение DID на этой машине неизвестно (см. §4.1 — как прочитать с ГУ).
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
| `0xa241c` | `crt_cmd26_handler` | handler CRT `0x26` от APP |
| `0x9da14` | `app_recv_vctrl` | «APP recv_VctrlCmd», push ring |
| `0x9e9ee` | `ble_vctrl_remap` | BLE→VP remap |
| `0x9cae8` | `ble_recv_vctrl` | BLE receive |
| `0x9db92` | `check_undervolt` | under-voltage |
| `0x9dbda` | `check_remote_mode` | Remote Mode (DID **`0x220`** ∈ {1,2}), ридер `FUN_0003ee02`; строка `0xb36e0` (§4.1). В чужом образе `6F7E…` — `0x9fb5a`, DID `0x232`, ридер `FUN_0003f7ec` |
| `0x9dbc6` | `keystate` | keystate read |
| `0x8317c` | `nm_status` | CAN NM status |
| `0x3ed04` | `did_write` | запись DID (→ Com → CAN) |
| `0x3ee02` | `did_read` | чтение DID |
| `0x7d7e2` | `ble_notify` | уведомление BLE-модуля |
| `0xa315e` | `ble_vctl_result` | BLE VCTL result (`0x81`) |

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
