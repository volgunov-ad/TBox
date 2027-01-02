# IHU (MCU ГУ): UDS-диагностика, код конфигурации (SoftwareConfiguration) и security access

**IHU** = Infotainment Head Unit = MCU головного устройства (S32K144). В ELM-таблице платформы это пара **`74A→75A`** (иногда «Infotainment HU»); не путать со строкой `7E3→7EB MCU` в [JETOUR_ELM327_RU.md](JETOUR_ELM327_RU.md) §1 — там другой блок. В коде/UI пока часто ещё «MCU» / «конфигурация MCU» — то же устройство.

Дата: 28.11.2026. Прошивка: V101.21.009 (ELF `IVI_Chery_JX65-Intel_S32K144_20240911_V120.21.008.elf` = текущая на ГУ). Анализ статический (ELF с символами); живые UDS-сессии по `74A` подтверждены позже (ELM, см. §8–9).

Вопрос: можно ли сменить код конфигурации IHU (кодировку автомобиля) прямо из Android? Короткий ответ: **прямого пути из Android нет** (нет ни транспорта, ни mbCAN-propertyId), но механизм в прошивке есть и полностью разобран ниже — вход через UDS `WriteDataByIdentifier` на DID SoftwareConfiguration с security access level 2.

Связанные документы: [прошивка MCU/IHU 97/101](MCU_OTA_FLASH_97_101_RU.md), [JETOUR_ELM327_RU.md](JETOUR_ELM327_RU.md) (адресация), [каталог UDS Dashing](JETOUR_UDS_DASHING_RU.md) (блоки, параметры, сервисные действия), [разбор MCU V101.21.009](../../../D:/Dashing/Android9-mbCan/mcu_analysis/SUMMARY.md) (`D:\Dashing\Android9-mbCan\mcu_analysis\`).

## 1. Где живёт конфиг и как он используется

- RAM-глобал **`softwareConfiguration`** — `0x1FFF8A10`, 32 байта, `.data` init-образ `FF×28 + DF…` (то есть «не задан»).
- Читатели: `jmain` (стартовая логика), `isRadioMode` (`0x21EDC`, radio-mode: все 32 байта `FF`, или `[9] == 0xFE`), `Read_PCB_Headrest_PartNumber` (`0x21E21`), `PHEV_Check_Service` (`0x244BD`), `ADAS_Active_Service` (`0x244ED`), `Diag_Task` (`0x1F3AD`), `DIAG_CheckValidationSC` (`0x3CF2D`).
- Побочный эффект при записи: **бит 0 байта 0x17 → `r_sonysound`** (`0x1FFF858D`) — тот же флаг Sony-EQ, что включает shell-команда `sony on`.
- NVM: `DIAG_WriteDataSCnVINToNVM` (`0x3CF08`) сохраняет связку конфиг+VIN, `DIAG_CheckValidationSC` сверяет RAM с NVM. Уточнение (дизасм обработчика WDBI): **`DIAG_WriteDataSCnVINToNVM` вызывается прямо внутри `ApplDescWriteDidSoftwareConfiguration`** — запись персистится сразу при успешном WDBI, отдельной NVM-команды не требуется. Поведение после ребута MCU (FF vs NVM-восстановление) всё равно требует живой проверки.

## 2. Запись конфига: `ApplDescWriteDidSoftwareConfiguration` (0x4DDD0)

Семантика по дизасму:

1. `DescGetStateSecurityAccess()` (0x4FDAC) — должно вернуть `2` (security level 2 разблокирован), иначе `DescSetNegResponse(0x31)` (requestOutOfRange).
2. Копирует **32 байта** из payload запроса в `softwareConfiguration` побайтно. Полная длина запроса WDBI — **0x23 = 35 байт** (`2E` + DID 2 байта + 32 байта данных), закреплено в записи сервиса (reqLen 0x23, точное сравнение в `DescDispatcher`).
3. Если `softwareConfiguration[0x17] != 0xFF`: `shell_value_0 = 0x3C` (60) — таймаут-триггер для NVM-сохранения, и `r_sonysound = softwareConfiguration[0x17] & 1`.
4. `DIAG_WriteDataSCnVINToNVM()` (0x3CF08), затем `DescProcessingDone()` (0x5044C).

Чтение: `ApplDescReadDidSoftwareConfiguration` (0x4EBA0) — просто отдаёт те же 32 байта (длина ответа 0x20). **Read и write — один DID `D009`**: читать — **`22 D0 09`** (read-таблица, word `0x0020D009`, handler `ApplDescReadDidSoftwareConfiguration`), писать — **`2E D0 09`** (WDBI-паттерны в 0x77F00: `D0 09` → WriteSoftwareConfiguration, `F1 00` → QFIMode, `F1 01` → USB, `F1 90` → VIN). Word `0x0023DEAD` в read-таблице — это **DID `DEAD` + длина 0x23**: handler `ApplDescReadDidMCU_Error_Record_1` (35 байт данных), **не** SoftwareConfiguration. Battery_voltage на чтении — **`D000`**, не `D009`. (Ранняя ошибка интерпретации: «асимметрия read `DEAD` / write `D009`» и «read `D009` = Battery» — неверна для V097/V101; сверка ELF 07.12.2026.)

Прочие write-DID (для полноты): `WriteDidQFIModeCmd` (0x4DE48; payload `20 10 30` + `r_Device[3]==1` → `QFIModeState=4`), `WriteDidUSBDeviceCmd` (0x4DEB5), `WriteDidVINDataIdentifier` (0x4DF49).

## 3. Security access level 2: seed/key

- Контекст: `g_descSecurityAccessContext` (0x20005B90), `gDiagSAKey` (0x2000571C), попытки/таймаут — `g_descSecureNrOfAttempts` (0x20005B9C), `g_descSecureTimer` (0x20005B9E), коды NRC — `g_descNegResCode` (0x20005B84).
- `DescOemSecuritySeed` (0x50CEC): генерирует seed = **`rand() & 0xFFFF`** (`DiagGenSA(seed, &seed2)`), задержка 1 с при исчерпании попыток, NRC 0x36; сравнение уровня через `DescGetStateSecurityAccess`.
- `DescOemSecurityKey` (0x50DE1): ключ — **u16 (2 байта, big-endian)** из payload; сверяется с `gDiagSAKey`.
- **`ApplDescSecurityAccessCheckKey` (0x4E790)**: ключ из запроса (2 байта BE) сравнивается с `gDiagSAKey` **или с константой `0xFD6C`** — второй допустимый ключ. Неверный ключ: `context->bIsKeyOk = 1`-флаг ошибки + лог `%s %x %x`.
- `DiagGenSA` (0x4E618): seed → key, точная signed-семантика восстановлена из дизасма (`ldrsh`/`sxth`): `crc = 0xFFFE; для байтов seed в порядке hi, lo: crc ^= b<<8 (маска u16); 8 итераций на байт: если crc<0 (signed s16) — pre = crc<<1 (u16); если (crc & 0x80) != 0 → crc = pre ^ 0x8408, иначе crc = pre ^ 0x8025; иначе (crc>=0) crc <<= 1; всё с маской int16`. Полиномы **0x8408 / 0x8025** (не стандартный CRC16-CCITT). Проверочные значения эмуляции: seed 0x1234 → key 0x017A, 0xABCD → 0xFAA5, 0x0001 → 0x1A94.
- Рабочая реализация: `%TEMP%\rufp\updater\svc_table.py` (каталог временный), точная эмуляция даёт осмысленные ключи; **на устройстве не проверялась** — живой UDS-seed обязателен (бэкап 32 байт перед записью).

## 4. Каналы доступа и почему «из Android» не выйдет

- UDS живёт на CAN ISO-TP (`Desc*`/`Tp*`-стек, `DescUsdtNetIsoTp*`). Для доступа нужен диагностический CAN-запрос; Android-софт общается с MCU только через mbCAN (UART SoC↔MCU), а там диспетчер принимает только propertyId.
- В `MBVehicleProperty` **нет** id, который транслировался бы в запись DID: проверенные ветки UART-диспетчера `X50_Uart_Recv_Data`:
  - **112 `eSYSTEM_REBOOT`, 113 `eSOFTWARE_CONFIG`** (`0x2B2F8`, `0x2B374`) — заглушки-логгеры («CALL_NUM/CALL_NAME : len %d cnt:%d pre_cnt:%d»), пишут payload в буфер Call_Name/Phone_Number с дедупликацией; reboot/конфиг не делают.
  - **62/63 `eCFG_WIFI_NAME/PASSWORD`** (`0x2C2EA+`), **69 `eLCD_BRIGHTNESS`** (`0x2A5A2+`), **71 `eSCREEN_SAVE`** (`0x2A0FE`) — реальные ветки: ставят команды в очереди `ak7739_cmd2_q` / `tef6686_cmd_q` (`q2_en`), лог «X50_Uart_Recv_Data() MSG_PRESET %d».
  - **129/131** — не UART-команды: это константы тюнера SI479XX (`TunerPrcBandChangeSeq`/`TunerPrcStepDownSeq`) и flash-драйвера.
- Прямой путь — только с диагностического CAN-адаптера (UDS-клиент), т.е. не из Android и не через TBox Monitor.

## 4а. UDS-диспетчер: таблицы сервисов (полный разбор ELF)

Архитектура (`DescDispatcher` 0x501B4, корректный дизасм с vaddr→offset): запрос → SID (байт 0) → LUT `0x77BCC` (SID→индекс записи; вне {0x10, 0x11, 0x14, 0x19, 0x22, 0x27, 0x28, 0x2E, 0x2F, 0x31, 0x34, 0x36, 0x37, 0x3E, 0x45} → NRC 0x11) → запись 8-байтной таблицы на **0x77C14** ({b0, b1=0xRW (R=ширина паттерна), b2=маска доступа: биты0–1 AND session (0x03=любая, 0x02=только extended; иначе NRC 0x7F), b3=reqLen (NRC 0x13), b4=minLen, b5=база svcInst, b6=окно паттернов}; список полных записей — в `%TEMP%\rufp\updater\svc_table.txt`) → `SessionCheckHelper` (0x5006C) выбирает экземпляр → `svcInst` @0x77CA0+idx*16 (38 шт.): **u16@+0 — точная длина запроса** (0 → переменная), байт+2 — требуемый security (**0x05 = «любой ненулевой»**, 0x0F = безусловный пропуск), байт+4 = параметр обработчику, +8 = индекс строки переходов, **+0xC — обработчик** (вызов `blx`). Для SID без паттернов (0x22) экземпляр = b5 напрямую — DID ищет сам обработчик по read-таблицам 0x77F44+/0x78000+. Отрицательные ответы: 0x7F (сессия), 0x22 (security-условие), 0x13 (длина), 0x31/0x12 (нет subfunction/DID), 0x7E→0x31 (SA-контекст), 0x35/0x36 (попытки + задержка 1 с), 0x24 (sequence).

Экземпляры, относящиеся к рецепту (выбор по subfunction/DID — паттерны в 0x77F00, см. §4в):

| svcInst | u16 reqLen | байт+2 | байт+8 | обработчик | сервис |
|---|---|---|---|---|---|
| 0x77D10 (i=7) | 0x0002 | 0x05 (secReq≠0) | 4 (без перехода) | 0x5095D `DescOemGetRequstSeedOfSecurityLevel2` | 0x27 sub **0x03** |
| 0x77D20 (i=8) | 0x0004 | 0x05 (secReq≠0) | 3 → entry sec:=2 | 0x50975 `DescOemSendRequstSeedOfSecurityLevel2_Key` | 0x27 sub **0x04** |
| 0x77D50 (i=11) | 0x0023 | 0x05 (secReq≠0) | 4 | 0x4DDD1 `ApplDescWriteDidSoftwareConfiguration` | 0x2E DID **0xD009** |
| 0x77D60 (i=12) | 0x0006 | 0x05 | 4 | 0x4DE49 `WriteDidQFIModeCmd` | 0x2E DID 0xF100 |
| 0x77D70 (i=13) | 0x0007 | 0x05 | 4 | 0x4DEB5 `WriteDidUSBDeviceCmd` | 0x2E DID 0xF101 |
| 0x77D80 (i=14) | 0x0014 | 0x05 | 4 | 0x4DF49 `WriteDidVINDataIdentifier` | 0x2E DID 0xF190 |
| 0x77D00 (i=6) | 0x0000 (перем.) | 0x0F (sec0) | 4 | 0x51495 `DescReadDataByIdentifier` | 0x22 (любой DID) |
| 0x77CB0 (i=1) | 0x0002 | 0x0F | 1 → entry | 0x50945 `DescOemStartSessionExtended` | 0x10 sub **0x03** |
| 0x77CA0 (i=0) | 0x0002 | 0x0F | 0 → entry | 0x5092D `DescOemStartSessionDefault` | 0x10 sub 0x01 |

- `SessionCheckHelper` (0x5006C): записи 0x77C14 = {b0=класс/resp, b1=0xRW (младший ниббл R = ширина паттерна, старший W), b2=маска доступа, b3=reqLen, b4=minLen, **b5=база svcInst**, **b6=начало окна паттернов**}. Если R>0 — сравнение байтов запроса (после SID) с окном 0x77F00 [b6_i … b6_{i+1}) шириной R; экземпляр = b5 + индекс совпавшего паттерна; не совпало — NRC 0x31/0x12. Проверка сходится на всех записях: 0x10 окно `01 03` → i=0/1, 0x11 `01` → i=2 (EcuResetHard), 0x14 `02` → i=3, 0x19 → i=4 (DTC), 0x22 окно пустое → i=6 (DID ищет обработчик), 0x27 `03 04` → i=7/8, 0x28 CommCtrl `03 04` → i=9/10, 0x2E окно `D0 09 F1 00 F1 01 F1 90` (ширина 2) → i=11/12/13/14, IOC 0x2F → i=31–38. `g_descSvcInst` — 38 экземпляров × 16 байт (0x77CA0…0x77F00, заканчивается ровно на таблице паттернов).
- Таблица переходов `0x77BAC` (индекс = байт+8 экземпляра, строки по 8 байт = 2 dwords {mask, value}; применяются к контекстному байту 0x20005B64, где биты0–1 = security, биты2–3 = session): **e3 = {0x01, 0x02}** → после `27 04` security = **2** (биты сессии сохраняются маской 0x01) — sendKey (svcInst байт+8 = 3); e0 = {0x0E, 0x05} — default session (i=0), e1 = {0x0E, 0x09} — extended session (i=1), e2 = {0x0C, 0x04} — EcuReset → security 0, session 1 (i=2); у GetSeed/WDBI/RDBI байт+8 = 4 → без перехода (только `DescProcessingDone`). Перед таблицей dword `0x2A` @0x77BA0 — размер/маркер.
- `ApplDescSetSecurityAccessLevel` (0x4FD50): `g_descSecurityAccessContext` (0x20005B64) биты 0–1 = security, биты 2–3 = session; смена через `DescApplySecurity(0x4FF3C)`+`ApplDescOnTransitionSecurityAccess(0x4DC1E)`, затем `bfi`. При session→1 сброс S3-таймера 5 с (`0x20005B5E = 0x1F4` тиков).
- `DescOemSecuritySeed`/`Key` (0x50CEC/0x50DE0): контекст 0x20005B90 (offset+5 = уровень 2, +8 = сокет), «уже разлочено» → NRC 0x24; 3-я попытка → NRC 0x36 + задержка `g_descSecureTimer = 1000` (1 с); неверный subfunction/порядок → NRC 0x24. Таймер ожидания обработки запроса: `0x1F3` тиков (≈499 мс, окно для NRC 0x78) в `0x20005B5C` (post-обработчик 0x4FC88); номинальные P2/S3 при смене сессии — 0x32 / 0x1F4 (`DescPrepSessionHelper`).

## 4в. Subfunction-коды и DID-паттерны (таблица 0x77F00, байты)

Дамп 0x77F00: `01 03 01 02 0a 03 04 00 03 d0 09 f1 00 f1 01 f1 90 70 11 00 70 11 03 70 12 00 70 12 03 70 13 00 …` — конкатенация окон паттернов (границы = b6 записей 0x77C14):

- SID 0x10: окно `01 03`, ширина 1: sub **0x01** → default, sub **0x03** → extended. **Sub 0x02 не поддержан**.
- SID 0x11 окно `01 02` (EcuResetHard sub 01), SID 0x14 `0a`, SID 0x27 окно `03 04 00` — requestSeed **0x03**, sendKey **0x04** (терминатор), SID 0x28 CommCtrl окно `03 … 04 …`.
- SID 0x2E: окно `D0 09 F1 00 F1 01 F1 90`, ширина 2 — DID-паттерны: **`D0 09`** → WriteSoftwareConfiguration (svcInst 11), `F1 00` → QFIMode, `F1 01` → USB, `F1 90` → VIN.
- далее IOC-паттерны 0x2F (`70 11`/`70 12`/`70 13`… — SpeakFL/FR/Display…).

Уровень security 2 = sendKey sub **0x04** (стандарт (sub+1)/2=2 ✓). RDBI 0x22 паттернов не имеет — DID ищет обработчик по таблицам read.

## 4б. Диагностические CAN-ID — разрешено полностью (таблицы CanHL/TP)

Пайплайн приёма: `CanHL_BasicCanMsgReceived`/`CanHL_FullCanMsgReceived` (0x48ED8/0x4901C) → `ApplCanMsgReceived` (0x559E0, мониторинг/NM) → `CanHL_ReceivedRxHandle` (0x490F0) → indication-таблица → TP-прекопи (`TpPrecopy` 0x4CC8C, `TpFuncPrecopy` 0x4D95C) → `DescGetBuffer`/`DescGetFuncBuffer` → `DescUsdtNetAbsStartReception` → `DescContextStateTask` → `DescDispatcher` (0x501B4).

- **ApplCanMsgReceived** принимает только 0x600–0x67F (OSEK NM) и сравнивает ID с **0x74A** и **0x7DF** — но лишь для таймштампов `GetTickCount` (0x200008CC/0x200008D0) и NM-хистрисиса; на UDS-маршрут не влияет.
- **Match-таблица RX** 0x7757C→0x77618: 78 записей, match = **CAN-ID<<2** → локальный HRH-индекс. Ключевые: **0x1D28 = 0x74A<<2 → HRH 0x4D** (физический diag-запрос, hw mailbox FullCAN), **0x1F7C = 0x7DF<<2 → HRH 0x4C** (функциональный OBD-II flow, базовый mailbox без аппаратного фильтра, SW-скан в `CanHL_BasicCanMsgReceived`). Ответы у TP-объектов (HRH 0x4C/0x4D) — `NULL`-буферы и indication 0x4D95C/0x4CC8C: TP сам выделяет из пула `DescGetBuffer`.
- **TP-колбэки** (таблицы 0x7783C/0x77974, все 49 записей) — однотипные «поставить бит события в 0x20005628+» (физ./функ. отдельные байты), содержательного роутинга нет — весь UDS идёт в единый DescDispatcher.
- **TX**: `TpTransmit` (0x4D228) только ставит задачу; кадры собирает `CANTp_Send_Func` (0x1EEDC, single/first/consecutive, STmin-деление) → `TpTxStateTask` (0x4D2A4) → `CanTransmit` (0x48BF8) с lclHrl = **0** → HOBJ 0x18 (24). TX-ID берётся из таблицы **0x773A0[lclHrl]**: **0x1D68 = 0x75A<<2 → ответный ID = 0x75A**. Пара: **request 0x74A / response 0x75A** (физ.), работает и функциональный 0x7DF → ответ тоже на 0x75A.
- `CANTp_Init_data` (0x1D774) — это `memcpy(0x200001D8 ← 0x200001B8, 0x1E)`: перенос контекста, не конфиг ID (обе области — bss).
- Фильтры hw-mailbox'ов (FullCAN) строятся в `CanHL_ReInit` (0x4885C) из match-таблицы; базовый mailbox (idx 0, 0x49900) принимает всё — поэтому 0x7DF ловится без фильтра.
- Прочие записи: RX-диапазон 0x0C14–0x17FC (ID 0x305…0x5FF — штатная телематика), TX 0x75A (diag), 0x618, 0x5C8, 0x59A, 0x57F/0x57D/0x579/0x578/0x577… (статусные сообщения), 0x202 — NM.

Практический итог для ELM327: `ATSH 74A` (или `ATCRA 74A`), ответы слушать на **0x75A** (`ATCRA 75A` при ручной фильтрации); стандартный OBD-II `0100` на 0x7DF MCU игнорирует содержимо (это diag-SID 0x01–0x0A, диспетчер вернёт NRC 0x11/0x7F, а не OBD-данные).

## 5. Инструментальная оговорка сессии

Первая попытка дизасма читала байты по vaddr без маппинга vaddr→file offset (ELF у этой прошивки имеет сдвиг `.text` `+0x9B48`): старые CMP-списки (`uart_cmd_ids_all.csv`, смещение `@0x29C35` vs `0x29C34`) и «LPUART-код» оказались мусорными. Все выводы выше сделаны по корректным дампам (`%TEMP%\rufp\updater\real_disasm.txt`, `init_comm_full.txt`, `did_cfg.txt`). Артефакты `mcu_analysis` (`mcu_to_mbcan_map.csv`, `mcu_to_mbcan_map` корректны — там использовался отдельный корректный экспорт).

## 6. Что это даёт практически

1. Смена кодировки: только через UDS-клиента на диагностическом CAN (не Android). Ключи security access восстановлены (включая постоянный `0xFD6C`), но алгоритм `DiagGenSA` и запись надо проверить на живой машине.
2. Для TBox Monitor ничего не меняется: спецкоманд из Android нет, звук — только штатные propertyId (mute/volume/fade/balance/EQ-mode), произвольные CAN-фреймы MCU не отправляет (белый список `IlPutTx*`, raw/ISO-TP каналов для SoC нет).

## 7. Оговорки и не проверено

- `DiagGenSA` — точная signed-эмуляция даёт осмысленные ключи (0x1234→0x017A), алгоритм подтверждён дизасмом (poly 0x8408, init 0xFFFE), но применить его некуда: `27 xx` закрыт NRC 0x7F во всех достижимых сессиях (§8).
- NVM-цепочка `DIAG_CheckValidationSC`/`DIAG_WriteDataSCnVINToNVM` разобрана по символам и literal-ссылкам, построчно не прослежена; поведение после ребута MCU (FF vs NVM-восстановление) не проверено (запись недостижима).
- Диагностические CAN ID: **разрешены из ELF (§4б) и подтверждены живьём** (ELM327-сессия 29.11.2026): request 0x74A / response 0x75A, функциональный 0x7DF → 0x75A; физические запросы на 0x74A доходят (при `ATSH 74A`; опечатка `ATSH 745` в ранних тестах давала полную тишину).
- Логика `DescPrepSessionHelper` (0x4FF14, вызов сессионных обработчиков) и хвост `DescOemSecuritySeed` (таблица 0x77F44 — DID-таблица read; известные записи Battery_voltage **`0xD000`**, SoftwareConfiguration **`0xD009`**, MCU_Error_Record_1 **`0xDEAD`**) просмотрены частично.

## 8. UDS-рецепт ELM327 (сводка, сверено живой сессией 29.11.2026)

**ID-пара: request 0x74A → response 0x75A (физический), 0x7DF → 0x75A (функциональный).** Настройка ELM327: `ATSP6` (ISO 15765-4 CAN 11-bit 500 kbps; **не ATSP5** — под ELM327 это ISO 14230-4 KWP fast init на K-линии, `ATFI` даёт `BUS INIT: ERROR`); **`ATSH 74A`** (именно 74A; «745» — опечатка, MCU на 0x745 не отвечает и негативных NRC не шлёт — полная тишина); `ATCRA 75A` (узкий фильтр, опционально — без него тоже отвечает). 8-байтовые инжект-кадры клон v1.4 может отклонять («?»), 2-байтовые UDS-запросы проходят.

### Что реально работает (проверено на машине)

| Запрос | Ответ | Смысл |
|---|---|---|
| `ATSH74A`, `ATCRA75A` | OK | настройка физического пути |
| `10 03` (74A или 7DF) | `50 03 00 32 01 F4` | extended-сессия (P2 50 мс, S3 5000 мс) |
| `10 01` (74A) | `50 01 00 32 01 F4` | default-сессия |
| `3E 00` (7DF) | `7E 00` | TesterPresent — MCU жив и в сессии |
| `11 01` (7DF) | нет ответа на 7DF, но ECU реально перезапускается (роняет BT/лаунчер ГУ) | EcuResetHard — осторожно |
| `22 D0 09` (**74A**) | FF `62 D0 09` + 32 байта (ISO-TP len `023`) | чтение SoftwareConfiguration — **настоящий конфиг**; на **7DF** живьём был `7F 22 22` (кнопка) |
| `22 DE AD` (7DF) | FF `62 DE AD` + 35 байт данных (0x26) | чтение DID 0xDEAD = **MCU_Error_Record_1** — **только функционально** (не конфиг) |
| `22 DE AD` (74A) | `7F 22 31` | физически DID 0xDEAD = requestOutOfRange |
| `22 D0 00` | Battery_voltage | напряжение АКБ (не путать с D009) |
| `22 12 34` (7DF) | тишина | неизвестный DID — без NRC |
| `27 03` / `27 01` | `7F 27 7F` | security access запрещён в достижимых сессиях |
| `10 02` / `10 60` (74A/7DF) | `7F 10 12` | programming-сессия не входит ни через 0x02, ни через 0x60 |

### Сессийные маски сервисов (LUT 0x77BCC → таблица 0x77C14, поле b2&3)

`11` = default+extended: 0x10, 0x11, 0x22, 0x28, 0x2E, 0x31, 0x34–0x37, 0x3E и др. **`01` (default-only, но живьём отклонено и в default — NRC 0x7F; фактический «замок»)**: 0x27 (security access), 0x19, 0x2F. NRC-логика диспатчера (0x501B6): **0x7F** = сессия не та, **0x22** = security не открыт, **0x12** = subFunctionNotSupported, **0x31** = requestOutOfRange, **0x11/0x13** = serviceNotSupported. Часть DID разделяется: функциональный 0x7DF имеет собственную DID-таблицу (`0xDEAD` = Error Record, 35 байт данных), физический 0x74A — другую (`0xDEAD` → 0x31). SoftwareConfiguration (`0xD009`) — обычный DID на обеих таблицах.

### Итог по изменению конфигурации

Рецепт записи через UDS (`2E D0 09 …`) **заблокирован дизайном прошивки**: security access (0x27) требует сессии с битом `10` (programming), а вход в programming запрещён диспатчером (`10 02` и `10 60` → `7F 10 12`). Ключ `DiagGenSA(seed)`/0xFD6C и обработчик записи существуют (`ApplDescSecurityAccessCheckKey` 0x4E790: принимает вычисленный `gDiagSAKey` 0x2000571C или мастер 0xFD6C), но недостижимы без programming-сессии. Путь модификации конфига — только перепрошивка/бутлоадер (FLASH-путь `__FLASH_DRV_CommandSequence_veneer`, который и слушает 0x74A), не UDS.

Историческая справка: ранние живые прогоны читали `22 DE AD` и называли ответ «конфигом» — это **MCU_Error_Record_1** (35 байт). Настоящий бэкап/чтение SoftwareConfiguration — **`22 D0 09`** (32 байта). Запись `2E D0 09 <32 байта>` по-прежнему закрыта NRC 0x7F из‑за недоступности programming/SA.

## 9. Кнопка «Читать конфигурацию MCU» в TBox Monitor (v1.2.11+)

Вкладка ELM327 → блок «Конфигурация MCU»: кнопка запускает плотную цепочку без UI-пауз (`Elm327Manager.runReadMcuConfig`), каждая строка пишется в лог Терминала:

```
ATSP6 → ATSH 74A → ATCRA 75A → ATFC SH 74A → ATFC SD 300000 → ATFC SM 1 → 10 03 [→ один немедленный повтор при ELM-ошибке] → 22 D0 09 (остаёмся на ATSH 74A) → ATAR → ATFC SM 0 → ATSH 7DF → ATSP0 → ATST32
```

- **Чтение только физически (`ATSH 74A`)**: живой дамп кнопки с `ATSH 7DF` перед `22 D0 09` дал `7F 22 22` (conditionsNotCorrect); «Настроить шину» + ручной `22 D0 09` на `74A` — позитив `023 0:62D009…`. Негативный UDS пробрасывается в UI как код `7F2222` (строка «условия не выполнены…»), а не «Неожиданный ответ».
- Хвост `ATAR` → `ATFC SM 0` → `ATSH 7DF` → `ATSP0` → `ATST32` выполняется в `finally`, в том числе если чтение оборвалось ошибкой: иначе фильтр `ATCRA 75A` и `ATFC SM 1` оставляют Mode 01/09 без ответов до переподключения. Голый `ATCRA` на этом клоне отвечает `?` и фильтр не снимает — поэтому `ATAR`. `ATST32` возвращает таймаут init-профиля.
- **Причина обрыва мультифрейма — не заголовок FC, а его отсутствие**: клон ELM по умолчанию в режиме `ATFC SM 0` и **вообще не шлёт ISO-TP flow control**, поэтому ответ обрезался после первого кадра и с `7DF`, и с физическим `74A` (живые прогоны 29.11.2026, ~17:44). Настройка авто-FC: `ATFC SH 74A` (FC-кадры уходят с заголовком физического тестера), `ATFC SD 300000` (BS=0, ST=0), `ATFC SM 1` (посылать FC на каждый First Frame). Все три ответили `OK` (живая сессия ~17:47); `ATFC H` — несуществующая команда (`?`). `ATFC SH` независим от `ATSH`.
- Ответ без продолжения (`21 …`) — не успех, а ошибка `truncated_response` (или `fc_setup_failed`, если ATFC-команды не приняты): валидация требует полный UDS payload 35 байт (`62 D0 09` + 32).
- **`ATSP6` обязателен**: init менеджера оставляет `ATSP0` (автопоиск), и на тихой шине клон ELM отвечает `UNABLE TO CONNECT` на первый `10 03` (он же bus-init). Явный протокол + один повтор — рабочая комбинация (живая сессия 29.11.2026).
- S3-таймаут MCU ~5 с, поэтому `22 D0 09` идёт сразу после позитива `50 03 …` (`5000303201F4`).
- Ответ: мультифрейм ISO-TP, UDS payload `62 D0 09` + 32 байта (ISO-TP len `023`), всего 35. Сборка — `Elm327Protocol.parseIsoTpMultiframe`.
- **Формат индексных строк клона**: реальный адаптер печатает строки **без пробелов** — `023` (маркер длины для SC), затем `0:62D009…`, `1:…` (7 байт на строку, hex подряд после индекса). Иногда клон **склеивает** маркер с первой индексной строкой в одну физическую строку (`023 0:62D009FFFFFFF` — живой дамп терминала); без отдельного разбора это выглядело как «Неожиданный ответ». Парсер понимает и форму с пробелами (`0: 62 D0 09 …`), и форму без (`0:62D009…`), и ATH1 (`7EA 10 23 …`), и склеенный маркер+`0:…`.
- **Исторический живой прогон `22 DE AD` (29.11.2026, 19:31, APK 1.2.5)**: полный мультифрейм Error Record собран (`026`, `0:62DEAD…`, UI «Байт: 38») — это **не** SoftwareConfiguration; с v1.2.11 кнопка читает `22 D0 09`.
- Результат — hex-таблица 16 байт на строку со смещениями и ASCII-колонкой (`McuConfigBlock` в `Elm327TabContent.kt`); состояние — `mcuConfig*` StateFlow в `ObdRepository`.
- Быстрая команда терминала `22 DE AD` оставлена отдельно как «MCU Error Record 1».
- Запись (`2E D0 09 …`) не реализована сознательно — заблокирована дизайном прошивки (§8).
