# Параметры mbCAN и VHAL в TBox Monitor

Справочник по **фактически используемым** в приложении property: чтение, запись, декодирование сырых значений и механизмы push/pull.

Источники в коде:

- ID и политики команд: `MbCanKnownVehiclePropertyId`, `MbCanCommandRegistry`, `MbCanAudioCommandRegistry`
- Маппинг mbCAN ↔ VHAL (Android 10): `FirmwareVehicleJsonMapper.kt`
- Android 9: `MbCanRepository.kt`, `MbCanSignalStateEngine.kt`, домены (`SlaSpeedLimitDomain`, `AccCruiseDomain`, `HvacClimateDomain`, `TrunkDoorDomain`)
- Android 10: `Android10VhalRepository.kt`
- Общий API: `UniversalCanRepository.kt`
- ACC/CCS step-loop: `AccCruiseController.kt`

См. также: [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md), сводная таблица scale/offset — [RAW_VALUE_FORMULAS_RU.md](RAW_VALUE_FORMULAS_RU.md). Радио ГУ (FM/AM) в виджете музыки: исследование и механизмы — [RADIO_CONTROL_STOCK_APPS_RU.md](RADIO_CONTROL_STOCK_APPS_RU.md), параметры — таблица «Аудио» ниже; реализация — `radio/RadioPlayer.kt` + `MbCanEngineFacade.canRadioSet` / `readRadioFrequencySnapshot` (A9), binder `IAdayoDAB` (A10).

---

## A10: заводской режим DSP (не mbCAN/VHAL)

**Настройки → Система → Специальные опции для ГУ A10 → Режим DSP** доступны в экспертном режиме. `HuDspMode`, `HuDspClient` и `HuDspSettingsCard` используют службу `adayo.setting.v2.0` через localhost ADB, без root: `service call adayo.setting.v2.0 86 i32 <mode>` (`ISettingsServiceInterfaceAIDL.setSoundEffectMode`). Это не CAN property: новые ID в `MbCanCommandRegistry`, `FirmwareVehicleJsonMapper` и декодерах сигналов не добавляются.

Whitelist из штатного `FactoryMode` (`effect_key` / `effect_value`): **0** — неизвестный эффект (на проверенном ГУ это реальный профиль «без обработки», см. ниже); **1** — Adayo; **2** — SONY; **3–10** — отдельные неизвестные эффекты; **250** — стандартный эффект встроенного DSP. Режимы **9 и 10 в список TBox Monitor не включены**: на проверенном ГУ они валят HAL (см. ниже), сохранённый ранее выбор 9/10 при чтении нормализуется в 1. Неизвестные названия не заменяются выдуманными профилями. В TBox Monitor сохраняется выбранный ID (по умолчанию 1), но до ручного применения или явного включения автоопции никаких команд DSP не отправляется.

Штатная цепочка: `SettingsServiceImpl.setSoundEffectMode` → `VolumeControl.setEqMode` → `android.hardware.audiodsp.V2_0.IAudiodsp.setEqMode`. Служба сохраняет `sound_effect_mode` и повторно применяет fader/balance. Только ответ Binder **0** считается принятием команды; отрицательные коды (`-1` — не готова структура БД, `-3` — неверный аргумент), exception Parcel, ошибка shell или отсутствие ответа показываются как ошибка. Соответствующего getter в изученном AIDL нет. UI показывает **сохранённый выбор**, а не фактическое состояние DSP. Код 0 не подтверждает активацию профиля: Java-обёртка не передаёт результат HAL; наличие пункта SONY не доказывает поддержку железом (подтверждено на ГУ: реально применяются только режимы 0, 1 и 2; 3–8 и 250 молча отклоняются, 9 и 10 валят HAL — см. ниже).

Сохраняемый opt-in «Выставлять режим DSP при запуске» по умолчанию выключен. При включении и только для `Android10Vhal` приложение применяет выбор сразу, затем через интервалы 10, 20, 30 и 60 секунд (ориентировочно на отметках 10/30/60/120 секунд плюс время выполнения команд). Это ограниченные повторы для позднего старта/сброса OEM-службой, не постоянный poll. Если TCP-ADB был выключен, серия включает его один раз и выключает после последней попытки (или при отмене), а не перезапускает `adbd` на каждой попытке. Изменение выбора перезапускает последовательность; выключение опции или переход на A9 отменяет будущие попытки, уже принятую команду не откатывает. Каждый результат записывается в журнал с тегом `HU_DSP`. Пробуждение без перезапуска процесса само по себе новую последовательность не запускает. Интервалы выбраны не быстрее ~10 с: переключения с паузой в единицы секунд валят OEM HAL (см. ниже).

### Проверено на реальном ГУ (Adayo/A10, SoC AutoChips X9H, прошивка DSP 2023.03–2023.04)

**Транспорт (strace):** один вызов `setEqMode` = HAL открывает `/dev/snd/controlC0`, пишет 16× `SNDRV_CTL_IOCTL_TLV_WRITE` (по одному на `para[0..15]`, лог `AudioDspHal`), 8× ELEM_INFO/READ/WRITE для fader/balance, закрывает; затем открывает `/dev/auddsp` (misc 10:36), 4× ioctl `_IOC(0,0,0x6,0x1000)` и закрывает. Выбор IIR-банка уходит через ioctl `/dev/auddsp`.

**Какие режимы реально работают (проверены все режимы whitelist — 0–10 и 250; снимки `tinymix` сравнивались побайтово):**

| Режим | Поведение на этой прошивке | Состояние DSP (tinymix) |
|---|---|---|
| **0** | **применяется полностью** | профиль «без обработки»: фронт `CH_L/R_Vol` = 131072 (0 дБ), **все** `CH_*_Delay` и `CH_*_Delay_sample` = 0, IIR-банк `Get_iir_Param` обнулён (32 пустых слота) |
| **1 (Adayo)** | **применяется полностью** | фронт 116818 (≈ −1.0 дБ), задержки фронта 3.4/2.3 мс (`CH_L/R_Delay` 34/23 в единицах 0.1 мс) и сурраунда 4.6 мс; `Delay_sample` (48 кГц) 165/112/223/223; полный IIR-банк №1 |
| **2 (SONY)** | **применяется полностью** | фронт 131072 (0 дБ), фронт без задержек, сурраунд 3.6 мс; `Delay_sample` 0/0/171/171; полный IIR-банк №2 |
| **3–8** | молча отклонён | без изменений: снимки побайтово равны состоянию последнего успешного режима |
| **9, 10** | **краш HAL** — SIGSEGV `Audiodsp::setEqMode+24` сразу после `para[0]` (краш на входе, состояние DSP не меняется) | без изменений |
| **250** | молча отклонён | без изменений |

Отклонённые режимы HAL логирует как `audiodsp_set_Eq_mode: failed to set iir id = <id> 4ch` с закономерностью **id = (режим − 1) × 16**: 3→32, 4→48, 5→64, 6→80, 7→96, 8→112, 250→3984. В прошивке DSP есть только слот режима 2 (id 16); банки режимов 0 и 1 — встроенные. Во всех этих случаях `setSoundEffectMode` возвращает 0 (**ложный успех**), и DSP остаётся в предыдущем режиме. Режимы 9 и 10 вместо ошибки iir сразу валят HAL.

**Расшифровка значений (интерпретация дампов `tinymix`):** громкости — линейные коэффициенты, 131072 = 0 дБ (единичное усиление); 116818 = 0.891 ≈ −1.0 дБ. Задержки заданы в выборках 48 кГц: 165/112/223/223 = 3.4/2.3/4.6/4.6 мс (при 343 м/с ≈ 1.2/0.8/1.6/1.6 м); контрол `CH_*_Delay` показывает те же значения в единицах 0.1 мс (34/23/46). Левый фронт задержан сильнее правого на 1.1 мс ≈ 0.38 м — выравнивание под водителя (левый руль, левый динамик ближе); тыл дополнительно отстаёт от фронта на 1.2–2.3 мс. В режиме 2 фронт не выравнивается, а тыл отстаёт от фронта на все 3.6 мс — более выраженный эффект «окружения». IIR-банк (`Get_iir_Param`, 3456 Б) — 32 слота по 108 Б, похоже на секции 2-го порядка (биквады) с полями (частота, Гц; Q×100; усиление ×0.1 дБ); каждая секция продублирована попарно (пара каналов; сообщения об ошибках «4ch»). В банке режима 2 читаются частоты полос 80/125/170/180/250/300/630/705/1000/1248/1890/2400/4800/8000/10000/12500 Гц с усилениями в основном −2…−8 дБ (отдельные подъёмы +1/+3 дБ); в банке режима 1 — 20/48/63/80/100/200/500/570/900/1500/2000/4000/8000/12000 Гц с подъёмами до +2…+5 дБ в низу и середине — отсюда, вероятно, и запас −1 дБ на фронте режима 1 (компенсация бустов против клиппинга). Режим 0 — все коэффициенты нулевые, обработка отключена (bypass). Полный побайтовый разбор формата не выполнялся — это оценка по косвенным признакам.

**Сброс при загрузке подтверждён:** после перезагрузки ГУ DSP стартует в дефолте прошивки (`CH_*_Vol`=131072, задержки 0), и никто его не восстанавливает — единственный вызов `setEqMode` в прошивке находится внутри `setSoundEffectMode`, а бут-инициализация `VolumeControl.setStreamVolumeDefaultValue` применяет громкости, пользовательский EQ (`sound_effect`) и fader/balance, но **не** `sound_effect_mode`. Автоприменение при запуске в TBox Monitor — единственный способ сохранить выбранный режим между перезагрузками. Пользовательский EQ штатных настроек (`sound_effect`, 7 = «пользовательский») — отдельный слой поверх заводского режима и при ручной правке НЧ/СЧ/ВЧ сам становится 7.

**OEM-краши HAL (две независимые сигнатуры):** (1) быстрые переключения — эксперимент с паузой ~2 с уронил `android.hardware.audiodsp@2.0-service` — SIGSEGV в `audiodsp_set_Eq_mode+208` (запись в read-only страницу); (2) сами режимы 9 и 10 — SIGSEGV в `Audiodsp::setEqMode+24` на входе в функцию даже при корректных паузах ≥10 с. В обоих случаях HAL перезапускается сам, но `com.adayo.midware.settings` остаётся с мёртвым прокси HwBinder: все дальнейшие `setEqMode` падают с `HwBinder Error: (-32)`, `RemoteException` глотается, и `setSoundEffectMode` по-прежнему возвращает 0 — **ложный успех**, в том числе для кнопки «Применить» и автозапуска. Служба Adayo не persistent, восстановление одно — перезагрузка ГУ. Практические выводы: не переключать режимы чаще ~раз в 10 с (интервалы повторов автозапуска это соблюдают); режимы 9/10 в списке приложения не предлагаются именно из-за этого; после краша HAL повторные применения бесполезны до перезагрузки.

**Железо:** DSP — ядро Cadence/Tensilica HiFi3 (Xtensa) внутри SoC AutoChips X9H (ядро Linux 4.9.118); прошивка DSP зашита в модуль `auddsp.ko` (`audio_hifi_img*.c`, две версии: 2023.03.17 и 2023.04.14, контрол `dsp_version`). Движок эффектов — `aud_se` (EQ, 10-полосный фильтр, bass/mid/treble boost, loudness, reverb, upmix, ATS). Тракт: HiFi3 DSP (GEQ/PEQ/IIR) → PCM1681 (ЦАП) → 2× TFP632C → TDA75616EP.

## Общие правила push и pull

| Механизм | Android 9 (mbCAN) | Android 10 (VHAL) |
|----------|-------------------|-------------------|
| **Pull (опрос)** | `MbCanJobManager`: один последовательный цикл каждые **30 с**; после команды — **burst 1,5 с** в течение **15 с** (`requestBurst`). Новые интересы **будят** цикл (не ждут 30 с); приоритет — новые и видимые сигналы | Аналогично: **30 с** / burst **1,5 с × 15 с**; `setSourceSignals` сразу перезапускает poll, новые сигналы первыми |
| **Push (события)** | Coalesce **200 ms**, затем запись в `StateFlow` | `onChangeEvent` VHAL, coalesce **200 ms** |
| **Подписка на pull** | По `MbCanSignal` → `subscribeDataTypes` (например `eMBCAN_CFG_VEHICLE`) | По `MbCanSignal` → `signalReadPropertyIds` + `syncPushSubscriptions` |
| **После записи** | `canSetVehicleParam` / `canSetAudioParam` + burst + `refreshSignal` | `setIntProperty` + burst + `refreshSignal` |

**Car Settings tab:** пока открыта вкладка «Настройки авто», интерес — **объединение сигналов всех секций** (`carSettingsTabMbCanSignals`), а не только текущей. Так не дёргаются `eMBCAN_CFG_AUDIO` ↔ `eMBCAN_CFG_VEHICLE` при быстром переключении пунктов меню. Текущая секция сразу читается через `refreshSignalsNow` (видимые пункты первыми); остальные догоняет общий последовательный poll. Числовые UI-значения (`Int?`) удерживают последнее валидное (`HoldLastKnown`) на **A9 mbCAN и A10 VHAL**: сырые `-1` / out-of-range / transient unavailable при poll/push не гасят выбранные кнопки режима.

Типы push на Android 9:

| Канал | Когда | Что обновляет |
|-------|--------|---------------|
| `eMBCAN_CFG_VEHICLE` → `scheduleVehicleCfgPush` | Изменение vehicle-cfg property | Бинарные переключатели, HVAC, сиденья, SLA/limiter switch, car settings EPS/drive |
| `eMBCAN_VEHICLE_LKA_STATUS` → `scheduleLkaSlaPush` | LKA/SLA от камеры | Знак: `FCM_2_SLAOnOffsts` + `FCM_2_SLAState` + `FCM_2_SLASpdlimit` (AdasCard) |
| `eMBCAN_VEHICLE_FRM_INFO` → `scheduleFrmAccPush` / `scheduleFrmDxTarObjPush` | FRM ACC + DxTarObj | `FRM_3_ACCMode` + `FRM_3_VSetDis` (виджет ACC/CCS); `FRM_3_DxTarObj` + `FRM_3_ObjValid` |
| `eMBCAN_VEHICLE_GASPED_STATUS` → `scheduleGaspedCcsPush` / `scheduleGasPedalPush` | CCS status + педаль газа | `nCruiseControlStatus`; `fGasPedalPosition` + `nGasPedalPositionInvalidData` |
| BCM telemetry → `scheduleTrunkBcmPush` | Движение/статус багажника | `TrunkDoorRepository` |
| `eMBCAN_CFG_AUDIO` → `scheduleAudioCfgPush` | Аудио-cfg | Громкость, volume-vs-speed, EQ, balance/fader |
| Engine/speed telemetry → `schedule*Push` | RPM, температура, скорость | Соответствующие `StateFlow` |

Диагностическое окно **Настройки → Прочее → Тест кнопок руля** подписывается только на время показа. На A9 оно использует `eMBCAN_HARDKEY` / `IMBHardKeyListener` и показывает `keyCode`, `keyStatus`, `keyType` (с расшифровкой известных кодов и статуса). На A10 оно отдельным listener, не меняющим production-набор `syncPushSubscriptions`, пробует неподтверждённые кандидаты `HW_KEY_INPUT` **289475088**, `MPU_SEND_KEY_VALUE` **560991239**, `MCU_REPLY_KEY_STATUS` **557845512**, `MCU_SWC_SETTINGINFO_CMD` **561003776** и показывает raw value/type/area/timestamp/status либо ошибку регистрации. Это диагностические кандидаты, а не подтверждённые рабочие свойства; окно также на время показа регистрирует экспортированный receiver для OEM broadcast `adayo.keyEvent.onKeyDown`/`onKeyUp`/`onKeyLongPress`/`onSingleValue`, логирует `action` и целое extra `InputKey` — код кнопки, который кладёт `android.car.input.service` и читает штатный SourceMng (`getIntExtra("InputKey")`; `getStringExtra("hardKey")` для этого extra пустой). Если в рассылке есть строковый extra `hardKey` от старого `keyeventservice`, он тоже пишется, и пытается получить обычные Android `KeyEvent` в фокусе с `scanCode`/`androidKeyCode`/`deviceId`/`source`/`meta`/`repeat` нативного события. Рассылка OEM зависит от `keyeventservice`: при отсутствующем `usedkeyeventservice` конфигурация APK по умолчанию отключает её; подписка не запускает службу и не гарантирует получение событий, особенно для клавиш вне её конфигурации. Прямое подключение к нативному MCU/JNI этим окном не выполняется.

Экспертное окно **Настройки → Система → Сырой Get/Set mbCAN/VHAL** (кнопка видна только при включённом экспертном режиме, под тумблером расширенной диагностики; при выключении режима окно закрывается) — ручной Get/Set id из каталога `MbCanKnownVehiclePropertyId` / `MbCanKnownAudioPropertyId`, полного OEM-хвоста `MbCanOemVehiclePropertyId` / `MbCanOemAudioPropertyId` и прямых VHAL-констант `FirmwareVehicleJsonMapper`, которые приложение уже декодирует (обороты, скорость, топливо, двери, шины, ACC/SLA и остальные из этого набора). OEM-хвост даёт Android 9 Get/Set по ordinal сразу. Пары Android 10, собранные по совпадению имени с `VehiclePropertyIds` (`ExpertRawVhalCandidates`), видны только в этом окне и не попадают в боевые `explicitReadIdMap` / `explicitWriteIdMap`. Ароматизатор, ограничитель 253/254, EQ, balance/fader и пароль Wi-Fi в эти пары не входят. Коды значений (`LIGHTCONTROL_*`, `LAS_MODE_LDW/LKA/OFF`, `HVAC_FAN_DIRECTION_*`, `WINDOW_A10_*`, `SUNROOF_TILT`) в список не попадают, поэтому не затирают property с тем же числом (`DOOR_AUTO_LOCK` 1, `DOOR_IGNOFF_UNLOCK` 2, `DEFENCES_PROMPT` 3, `MIRROR_AUTOFOLD_SW` 4, `LAS_MODE_SELECTION` 17). Положение стёкол, шторки и люка в прямых строках нет: их VHAL id уже стоят на логических строках. Устаревший алиас скорости `VHAL_MCU_REPLY_SPEED_PROPERTY_ID` не дублируется. **Получить** читает raw через существующие каналы (`MbCanEngineFacade.canGet*Param` на A9; `resolveReadPropertyId` + VHAL `getIntProperty` на A10; прямая строка на A10 бьёт в сам VHAL id). Список фильтруется по режиму ГУ: A9 показывает vehicle/audio и объекты mbCAN и скрывает прямые VHAL-строки; A10 показывает логические строки, у которых есть VHAL read или write id, прямые `R_*` и отдельные write-only `T_*` (`VhalFirmwareWriteIds`), и скрывает объекты mbCAN и логические строки без VHAL id. В списке A10 имя и число берутся из таблицы прошивки (`R_… (readId)` и `T_… (writeId)`, если известны), а не из ordinal mbCAN. **Задать** требует тумблер «разрешить запись» (по умолчанию выкл.) и явное подтверждение; значение уходит как целое без политик `MbCanCommandRegistry` / VHAL-encode. Попытки пишутся в DEBUG-журнал тегом `EXPERT_CAN` (при включённой диагностике) и в `HuCanMarkLog` (`expertGet` / `expertSet`).

Дополнительно в окне: **объекты mbCAN** (шина `MbCanObject`, только A9, только чтение) — по строке на каждый `MBCanDataType` из `DeepDiagnosticsCatalog.mbcanObjectDataTypes` (без CFG_* и служебных USB/UART/upgrade); **Получить** вызывает `getMbCanData(type, Object.class)` (OEM только кастует, поэтому подходит любой entity-класс) и показывает все поля структуры, включая вложенные (`stLightSts.nHighBeamSts`, `stLightSts.nDRLSts`, `stWindowSts.*` у BCM и т. д., разбор — `MbCanObjectDump`). **Все `R_*` id таблицы прошивки** (`VhalFirmwareReadIds`, сгенерирован из `docs/reference/VehiclePropertyIds.java`) добавлены прямыми VHAL-строками с именами прошивки, если тот же read id ещё не стоит на другой строке. **Все `T_*` id** (`VhalFirmwareWriteIds`, тот же источник) добавлены отдельными строками только для записи, если этот write id ещё не стоит на сопоставленной строке; снимок их не читает. **Снимок / Сравнить**: «Снимок» читает строки, доступные текущему режиму ГУ (A9: vehicle/audio/объекты; A10: строки с read id, без write-only `T_*`), паузой 15 мс между чтениями (на A9 — одним проходом в `mbcan-state-apply`); «Сравнить» читает ещё раз и показывает только изменившиеся значения (до 300 строк на экране). Полный снимок и разница пишутся в журнал тегом `EXPERT_CAN` уровнем INFO (`snapshot key=… value=…`, `snapshotDiff …`). На A9 у vehicle-строки рядом с int читается `canGetVehicleValue` (поле `bytes`). На A10 чтение идёт через `getProperty`, поэтому float, boolean и массивы тоже попадают в снимок, а не только int. Вкладка журнала имеет кнопку «Метка» (`CANDIAG_MARK`); `tools/app_log_mbcan_to_xlsx.py` по ней строит лист Marks (±3 с).

**Расширенная диагностика mbCAN/VHAL** (`ACTION_SET_MBCAN_DEEP_DIAGNOSTICS`, тумблер в экспертном режиме рядом с обычной диагностикой) — сессионный режим «подписаться на всё и записывать изменения»: A10 подписывает весь каталог `DeepDiagnosticsCatalog` (VHAL-константы + `explicitReadIdMap` + экспериментальные id + все 374 `R_*` id прошивки из `VhalFirmwareReadIds`) отдельным deep-listener порциями по 10 id / 500 мс; A9 подписывает все `MBCanDataType` каталога, логирует raw `onCmdChanged` (не-CFG типы — отдельные `IMBCmdListener`, CFG — fan-out из production-листенеров) и **зеркалирует по полям каждый объект OEM-колбэков** (`IMBCanSettingsCallback`, `IMBVehicleListener`, LKA/SLA, FRM, Gasped, двери): строки `mbcan dt=<type> field=<path> value=<v>`, у BCM это в том числе весь `MBCanLightStatus` (дальний, ближний, аварийка, ПТФ, габариты, DRL), стеклоочиститель, окна, люк. На время режима эти мосты регистрируются даже без виджетов. Дополнительно регистрируются AVM, BSD, DOW, RCTA, радар, Chime, ICM alarm и DVR param; сиденья, DVR status и PM2.5 — через поля слушателей ACC и air-purge (без их OEM register, который при снятии отписывает BCM). При включении снимается начальный снимок: все объекты, все vehicle/audio int и широкие байтовые значения; типы без push (ICM drive info, EPB и список `mbcanPollOnlyDataTypes`) опрашиваются раз в 30 с на `mbcan-state-apply`. На A10 сначала пишется полный `getPropertyList` (`vhal config …`) и начальное значение каждого читаемого id, затем подписка на каталог плюс эти id. События идут в DEBUG-журнал тегами `CANDIAG_VHAL` / `CANDIAG_MBCAN` с delta-фильтром и коалессингом 1 с / 5 с. При активной записи журнала (меню «Журнал») режим также пишет в файл журнала все сырые CAN-кадры от TBox (UDP tbox-proxy) тегом `CANDIAG_TBOX` (`id=0x52F ms=042 data=AA BB …`) — мимо in-app ring; так по переключению кондиционера/оборудования видно, какие CANID и байты меняются, а `tools/app_log_mbcan_to_xlsx.py` разбирает тег (`--tbox-frames {all,changes,off}`) и учитывает кадры в листе Marks. Режим только читает; write-only `T_*` в подписку расширенной диагностики не входят (в окне сырого Get/Set они есть отдельными строками для записи). Подробности — [CAN_BACKENDS_RU.md §4.6.1](CAN_BACKENDS_RU.md).

### Верифицированные коды кнопок (Jetour Dashing, замер через окно теста)

**A9 mbCAN (`keyStatus`):** 0 = нажата, 1 = отпущена.

| Кнопка | keyCode | Кнопка | keyCode |
|--------|---------|--------|---------|
| Руль слева, джойстик вверх | 29 | Руль справа, джойстик вверх | 115 |
| Руль слева, джойстик вниз | 30 | Руль справа, джойстик вниз | 114 |
| Руль слева, джойстик влево | 31 | Руль справа, джойстик влево | 163 |
| Руль слева, джойстик вправо | 32 | Руль справа, джойстик вправо | 165 |
| Руль слева, нажатие джойстика | 33 | Руль справа, нажатие джойстика | 28 |
| Руль слева, кнопка сверху | **216** (подтверждено) | Руль справа, кнопка сверху | 158 |
| Руль слева, кнопка снизу | 316 | Руль справа, кнопка снизу | 582 |
| Дверь пассажира | 210 | | |
| Дверь сзади справа | 211 | | |
| Дверь сзади слева | 212 | | |

**216** — подтверждённый `keyCode` верхней левой кнопки руля (A9 mbCAN); в техническом журнале: `WHEEL_LEFT_BTN_TOP`. В UI (пикер автоматизаций / привязка кнопки виджета / строка диагностики) показывается локализованная подпись («Руль слева, кнопка сверху · 216» / EN: «Steering wheel left, top button · 216»); технические id (`WHEEL_*`) остаются в логах и JSON.

Окно дополнительно расшифровывает прочие известные коды (не руль/двери): 103 `UP`, 105 `LEFT`, 106 `RIGHT`, 108 `DOWN`, 116 `POWER`, 587 `HOME`. Код 28 на этом ГУ подтверждён как нажатие правого джойстика руля (а не отдельная кнопка OK).

**A10 `InputKey`** (`android.car.input.service`, замер 2026-11-08). Короткое нажатие и удержание (`onKeyLongPress`) дают один и тот же код. Верхней левой кнопки в этой комплектации нет.

| Кнопка | InputKey | Кнопка | InputKey |
|--------|----------|--------|----------|
| Руль слева, колесо вверх | 19 | Руль справа, кнопка сверху | 4 |
| Руль слева, колесо вниз | 20 | Руль справа, кнопка снизу | 231 |
| Руль слева, колесо влево | 21 | Руль справа, колесо вверх | 24 |
| Руль слева, колесо вправо | 22 | Руль справа, колесо вниз | 25 |
| Руль слева, колесо центр | 195 | Руль справа, колесо влево | 88 |
| Руль слева, кнопка снизу | 189 | Руль справа, колесо вправо | 87 |
| Руль слева, кнопка сверху | нет в комплектации | Руль справа, колесо центр | 91 |

В журнале теста рядом с числом пишется то же техническое имя, что у A9 (`WHEEL_LEFT_JOY_UP` и остальные). Кандидаты VHAL `289475088`/`560991239`/`557845512`/`561003776` по-прежнему не несут эти нажатия.

**A10 дверные кнопки** не приходят в `adayo.keyEvent` на короткое нажатие. Штатный `ModeAdapter.toCheckDoor` читает VHAL `R_0402_CEM_PsngrDoor_buttonsts` **289412276** (правая передняя), `R_0402_CEM_LHRdoor_buttonsts` **289412309** (левая задняя), `R_0402_CEM_RHRdoor_buttonsts` **289412275** (правая задняя). Значение **1** — нажатие: штат ждёт **2200 мс** и, если `Settings.System` `RIGHT_FRONT_KEY` / `LEFT_REAR_KEY` / `RIGHT_REAR_KEY` равен **1** (голос, это значение по умолчанию; **0** — выключено, **2** — подогрев сиденья), шлёт `adayo.keyEvent.onKeyDown` с `InputKey` **231**, через **800 мс** — `onKeyUp` с тем же кодом. Окно теста на время показа подписывается на эти три id и пишет `name=DOOR_*`.

**Production-использование кодов:** триггер автоматизаций `hard_key` и привязка кнопки виджета читают одну шину `AutomationTriggerHardKeyEventBus`. На A9 это `eMBCAN_HARDKEY` (`MbCanRepository.setAutomationHardKeyTrackingEnabled`). На A10 это broadcast `InputKey` для руля и VHAL дверных кнопок (`Android10HardKeySource`); в пикере коды из таблицы A10, двери сохраняются как **210** / **211** / **212**, как на A9. Подписка включается, пока есть включённое runnable-правило с `hard_key` или на экране видна плитка с такой привязкой. Повторные события той же кнопки и статуса в течение 120 мс подавляются (`AutomationHardKeyForwarder`). Синтетические жесты `single` / `double` / `long` вычисляет `AutomationHardKeyGestureRecognizer` (окно двойного 400 мс, долгое ≥ 500 мс). CCS-трекинг `RES+`/`SET−` по-прежнему только A9 mbCAN (коды **29** / **30**).

---

## Car Settings: климат, экраны и overspeed

| Функция | Android 9 mbCAN R/W | Android 10 VHAL read → write | Значения / декодирование |
|---------|---------------------|-------------------------------|--------------------------|
| First blowing | **53** `eVEHICLE_PROPERTY_POWER_FIRST_BREATH` | **289415188** → **289412677** | A9: 1 Off / 2 On; A10: 2 Off / 1 On |
| BT reduce fan | **51** `eVEHICLE_PROPERTY_BT_REDUCED_WIND_SPEED` | **289415190** → **289412667** | A9: 1 Off / 2 On; A10: 2 Off / 1 On |
| Auto ventilation | **141** `eHVAC_VENTILATION_AUTO_SWITCH` | **289415187** → **289412704** | A9: 1 Off / 2 On; A10 read: **0 On**, **1 Off** (штатный `AcFragment`); write: **1 On / 2 Off** |
| Anion / очистка воздуха | **42** `eVEHICLE_PROPERTY_HVAC_AQS` | **289415191** `R_0200_CEM_IPM_AnionPurify` → **289415310** `T_0201_IHU_5_AnionPurify_Req` | A9: 1 Off / 2 On; A10 read: **1 On**, write: **2 On / 1 Off**. A9 cfg push **в allowlist** `scheduleVehicleCfgPush` |
| Fragrance switch | **33** `eVEHICLE_PROPERTY_FRAGRANCE_SWITCH` | — (A9-only) | 1 Off / 2 On |
| Fragrance smell | **34** `eVEHICLE_PROPERTY_FRAGRANCE_SMELL` | — (A9-only) | 1 Meteor / 2 Boss / 3 Tea |
| Fragrance concentration | **35** `eVEHICLE_PROPERTY_FRAGRANCE_CONCENTRATION` | — (A9-only) | 1 low / 2 mid / 3 high |
| HUD on/off | **220** | **289412235** → **289412716** | A9: 1 Off / 2 On; A10: 2 Off / 1 On |
| HUD height | **221** | **289412236** → **289412717** | 1…10 |
| HUD brightness | **222** | **289412238** → **289412719** | 1…10 |
| HUD display mode | **223** | **289412239** → **289412718** | 1 standard, 2 snow |
| HUD auto brightness | **227** | **289412243** → **289412723** | A9: 1 Off / 2 On; A10: 2 Off / 1 On |
| Overspeed alarm | **296** `eVEHICLE_OVERSPEEDALARM_SET` (best effort) | **289415091** `T_0901_IHU_21_OverspeedAlarm_Set` read/write | `raw = (km/h − 30) / 5`, display = `raw×5 + 30` |

Anion использует split backend: A9 `HVAC_AQS` и отдельные A10 read/write VHAL ID. Fragrance реализован только через A9 mbCAN; на Android 10 не используются неподтверждённые stub VHAL ID, поэтому controls disabled.

### Атмосферная подсветка (Car Settings → «Атмосферная подсветка»)

Раздел повторяет полный набор штатных A9 `LightFragment` (`canGet/canSetVehicleParam`, modular 2) и A10 `CarAmbientLightFragment` (`MainServer.intProperty`): `T_0407_IHU_6_SET_*` запись → `R_0400_CEM_ALM_1_STAT_*` статус. Один `MbCanSignal.AmbientLight` (`eMBCAN_CFG_VEHICLE` push + pull `refreshAmbientLight`) на весь блок; все записи — `SetProperty` с allowlist значений (`MbCanCommandRegistry`).

| Функция | Android 9 mbCAN R/W | Android 10 VHAL read → write | Значения |
|---------|---------------------|-------------------------------|----------|
| Режим подсветки | **26** `eVEHICLE_PROPERTY_ATMO_LIGHT_BRIGHT` | **289412159** `R_0400_CEM_ALM_1_STAT_ControlSwitch` → **289412624** `T_0407_IHU_6_SET_ControlSwitch` | **0** Подсветка / **1** Выкл / **2** Принудительный. A9 считает выключенным только `1` (`atmo_switch_value` `{1,0,2}`, первый элемент — «выкл»); капсула пишет `0` и `2`. A10: «Закрыть»=`1`, «Подсветка»=`0`, «Принудительный»=`2`. В нашем UI подпись — «Выкл» |
| Яркость | **27** `eVEHICLE_PROPERTY_ATMO_LIGHT_BRIGHTNESS` | **289412161** `STAT_Apiluminance` → **289412626** `SET_Apiluminance` | Экран **1…8**. A9 raw = подпись (`1…8`, ползунок min 1 / max 8). A10 raw = подпись − 1 (`0…7`), на экране raw+1. Заводской список ещё содержит `0` и `8`; штатный ползунок их не показывает, и чтение их не подсвечивает. TBox `0x490` младший ниббл по-прежнему `0…4` |
| Цвет | **28** `eVEHICLE_PROPERTY_ATMO_LIGHT_COLOR` | **289412160** `STAT_Static_Colour` → **289412625** `SET_Static_Colour` | **1** синий / **2** голубой / **3** зелёный / **4** жёлтый / **5** оранжевый / **6** красный / **7** розовый / **8** фиолетовый (`AtmoLightColorAdapter`, A9 `value = index+1`). В TBox-кадре `0x490` старший ниббл b2 >> 4 = **28 − 1** (`0x21` → 3 зелёный, `0x51` → 6 красный, `0x41` → 5 оранжевый; младший ниббл — яркость). A10 `setStaticColorDataMsg` пишет индекс **0…7** — в этот экран не переносилось |
| Эффект (ритм света) | **169** `eVEHICLE_SET_STATIC_EFFECT` | **289412158** `STAT_StaticEffect` → **289412623** `SET_StaticEffect` | **0** выкл / **1** монохромное дыхание / **3** многоцветное дыхание (`array_breathing_lamp_new_value`) |
| 64 цвета | **168** `eVEHICLE_SET_64COLOUR` | **289412156** `STAT_64Colour` → **289412627** `SET_64Colour` | Ползунок. A9 **0…63** (`0` — первый цвет). A10 **1…64**; статус `0` — палитра из 8 цветов, ползунок его не выбирает. Если после записи статус остаётся `0`, экран держит выбранное число |
| Ритм музыки | **30** `eVEHICLE_PROPERTY_MUSICAL_RHYTHM` | **289412168** `STAT_Music` → **289412620** `SET_Music` | A9 `MBWTSwitch`: **1** выкл / **2** вкл. A10: **0** / **1** |
| Связь с режимом вождения | **31** `eVEHICLE_PROPERTY_ATMO_LIGHT_ASSOCIATE_DRIVING_MODE` | **289412167** `STAT_AssociatedWithDriverMode` → **289412619** `SET_AssociatedDriverMode` | A9 заводской список: **1** выкл / **2** вкл. На A10 штатного пункта нет, пишем **0** / **1** |
| Дыхание (`BREATHING_LAMP`) | **29** `eVEHICLE_PROPERTY_BREATHING_LAMP` | — (в A10 `MainServer` отдельного id нет) | Заводской список: **1** одноцветное / **2** полноцветное. В экран не выведено: штатные «усиление сигнализации открытой двери» скрыты и к этому id не привязаны |
| Эффект приветствия / прощания | **32** `eVEHICLE_PROPERTY_WELCOME_LAMP` | **289412166** `STAT_WelcomeWaterLamp` → **289412618** `SET_WelcomeWaterLamp` | A9 заводской список: **1** выкл / **2** вкл. На A10 пункт скрыт, пишем **0** / **1** |

Диапазон при чтении фильтруется (`{0,1,2}`, `0..8`, `1..8`, `{0,1,3}`, `0..64`, переключатели `0..2`, дыхание `1..2`), вне диапазона держится последнее известное (`HoldLastKnown`). Яркость/цвет/эффект/64 цвета/музыка в UI активны только при режиме ≠ **1** («Выкл»). Остальные OEM-id атмо (`LIGHT_SHOW` 50, `LIGHT_SHOW_MODE` 151, `EXTERNAL_LIGHT_WELCOME_LAMP_MODE` 152, `AMBIENTLIGHT_SCENEMODE` 170, `SMART_SCENE_MODE` 204 / `T_0901_IHU_SmartSceneMode` 289415086, `LIGHT_DECORATIVE_SWITCH` 242, `NAVI_ASSOCIATE_LIGHT_ATMO` 314, `BREATHING_UNLOCK` 48 / `BREATHING_LOCK` 49) в раздел не внесены — их значения на этой машине не проверялись.

**Виджеты яркости (stepper 1…10):** `huScreenBrightnessWidgetHorizontal/Vertical` — экран ГУ через `HeadUnitBrightnessRepository` (не mbCAN/VHAL; те же права, что Car Settings → Экраны). `icmBrightnessWidgetHorizontal/Vertical` — ICM mode **208** + manual **209** (иконка `settings_brightness` / рамка+A). `hudBrightnessWidgetHorizontal/Vertical` — HUD brightness **222** + auto **227** (та же схема иконок, что ICM). Центр — toggle авто; при выключении авто явно пишется текущий уровень; ± при авто сначала выключает авто и сразу применяет ±1.

**Виджеты положения шторки / люка (stepper 0…100 %, шаг 10 %):** `sunshadePositionWidgetHorizontal/Vertical` и `sunroofPositionWidgetHorizontal/Vertical` — те же property id, что Car Settings → Окна / автоматизации (`SUNSHADE_POS` **46**, `SUNROOF_CONTROL` **45**; A10 VHAL write/read как в таблице ниже). Подписка `MbCanSignal.BodyComfort`. Центр показывает процент (без иконки); тап по центру пишет **0 %**, если положение больше 0 % или люк откинут, и **100 %** с 0 % или когда положение неизвестно. Люк **без откидывания** (tilt 12 не пишется; при чтении tilt центр «—», тап закрывает в 0 %, ± считает базу 10 %). Запись через `DebouncedCanCommandHost` (**800 ms** после последнего ±, свайпа или тапа по центру): локальный % сразу, на шину — один `SetProperty` с финальным процентом; пока таймер активен, live BodyComfort не перебивает preview (яркость ICM/HUD без этого debounce).

---

## ADAS: SLA и ограничитель скорости

### Распознанный дорожный знак (виджет km/h)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Распознанный знак SLA | LKA `FCM_2_SLAOnOffsts` + `FCM_2_SLAState` + `FCM_2_SLASpdlimit` | UI как AdasCard (`resolveSlaSignUiState`): OnOff=**2** и State∈{1,2,3}: Spdlimit **1** → «конец ограничения»; Spdlimit≥2 → **(raw−1)×5** км/ч (cap 130); иначе полупрозрачный «—». State **0**=скрыто/неактивно, **4**=fault (у нас как inactive) | — (только чтение) | — | **Push:** LKA `scheduleLkaSlaPush`. **Pull:** не для знака |
| **Android 10** — Распознанный знак SLA | VHAL **289415709** + **289415708** + **289415711** | То же `resolveSlaSignUiState` | — | — | **Push:** onChange. **Pull:** `refreshSignal(SlaSpeedLimit)` |

### Переключатель «Распознавание дорожных знаков» (SLA on/off)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — SLA on/off | mbCAN **18** `eVEHICLE_PROPERTY_TSR_SPEED_LIMIT_SIGN` | **1** → Off, **2** → On (`decodeSlaOnOffRaw`) | mbCAN **18** | **1** → выкл, **2** → вкл (`encodeSlaSwitchOn`) | **Push:** cfg_vehicle item 18. **Pull:** `refreshSlaSpeedLimit()` (signal `SlaSpeedLimit`). LKA `FCM_2_SLAOnOffsts` **игнорируется** |
| **Android 10** — SLA on/off | VHAL **289415709** `R_0B00_FCM_2_SLAOnOffsts` (read map от 18) | raw == 1 On (`decodeSlaOnOffVhalRaw`) | VHAL **289415947** `T_0B01_IHU_8_SLAOnOffReq` (write map от 18) | **1** → выкл, **2** → вкл (mbCAN-семантика в `encodeSlaSwitchOn`) | **Push:** onChange 289415709. **Pull:** `refreshSignal(SlaSpeedLimit)`. В штатных app (CarSettings / HVAC / Launcher ADAS / MediaService / SpeechHMI) **UI encode/decode не найден** — только ID в `VehiclePropertyIds` |

### Ограничитель скорости — переключатель

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Limiter switch | mbCAN **254** `eVEHICLE_SPEEDLIMIT_SWITCH` | **1** → Off, **2** → On (`decodeSpeedLimiterSwitchRaw`); UI/settings also keep raw Int | mbCAN **254** | as-is (`SetAnyInt`; widget encode **1**/**2**) | **Push:** cfg_vehicle 254. **Pull:** `refreshSpeedLimiter()` |
| **Android 9** — Limiter target | mbCAN **253** `eVEHICLE_SPEEDLIMIT_VALUESET` → `speedLimiterValueSetRaw` | identity Int? (нет данных → виджет «—») | mbCAN **253** | виджет: clamp 0…150 шаг 5; без данных первый ± → **30**; settings: as-is (`SetAnyInt`) | **Push:** cfg_vehicle 253. **Pull:** `refreshSpeedLimiter()` |
| **Android 10** — Limiter switch | VHAL id из **явного** `resolveReadPropertyId(254)` (без fallback на 254) | raw == 1 On (`decodeSpeedLimiterSwitchVhalRaw`); raw Int retained | VHAL id из явного `resolveWritePropertyId(254)` | as-is | **Push/Pull только при remap.** На Dashing без карты — `Unavailable`, подписка на 253/254 не ставится |
| **Android 10** — Limiter target | VHAL id из **явного** `resolveReadPropertyId(253)` (без fallback на 253) | то же | VHAL id из явного `resolveWritePropertyId(253)` | то же | то же |

> На Jetour Dashing карта VHAL для 253/254 обычно отсутствует. A10 больше **не** подписывается на сырые mbCAN-ordinals 253/254 (это не VHAL property id) — иначе WARN `property config not found` / `unregister failed`. Виджет без remap → unavailable.

DataStore `speedLimiterTargetKmh` пока сохраняется виджетом при ± (возможный будущий fallback), но **отображение** идёт только с CAN VALUESET.

UI ограничителя (раздел автонастроек «Ограничитель скорости», тип плитки `speedLimiterWidget` в диалоге выбора, CAN 253/254 в пикерах автоматизаций) скрыт флагом `SPEED_LIMITER_UI_HIDDEN` (`SpeedLimitWidgets.kt`). Уже поставленные плитки и сохранённые правила не удаляются. Знак SLA (`slaSpeedLimitWidget`) и `tsr_switch` не скрываются. Чтобы вернуть UI, поставьте флаг в `false`.

---

## ADAS: уставка / статус круиз-контроля (ACC / CCS)

### Штатные логические состояния (0 / 1 / 2)

Условная модель штатного круиза (для виджетов и документации):

| Состояние | Смысл |
|-----------|--------|
| **0 Off** | Выключен; RES+/SET− не активируют |
| **1 Standby** | Предварительно включён; SET− = текущая скорость, RES+ = прежняя уставка |
| **2 Active** | Ведёт; RES+/SET− ±; тормоз → Standby; газ → Override пока нажат |
| **Override** | Только ACC: `ACCMode == 7` — водитель держит газ, ACC не тормозит; после отпускания снова Active. Иконка виджета статуса зелёная; тап/свайпы как у Active |
| **Fault** | Только ACC: `ACCMode == 9` (ошибка); иконки оранжевые (`WidgetActiveColors.Secondary`), тапы no-op |

**Маппинг чтения ACC** (`ACCMode`): `0 → Off`; `1,2,6 → Standby`; `3,4,5 → Active`; `7 → Override`; `9 → Fault`.

Полная таблица значений ACCMode (стоковый decode — A10 Launcher `CarSettingsManager.updateAccMode`: `enable = v ∈ 1..7`, `active = v ∈ {3,4,5}`, при `v == 7` предупреждение `info_acc_mode_override` на 3000 мс — «When you step on the gas, ACC can't slow down»):

| ACCMode | Штатный смысл | Наше состояние / виджет статуса |
|---------|---------------|----------------------------------|
| 0 | off (карта ADAS скрыта) | Off |
| 1 | enable, не active | Standby |
| 2 | enable, не active | Standby |
| 3 | active | Active |
| 4 | active | Active |
| 5 | active | Active |
| 6 | enable, не active | Standby |
| 7 | enable, не active + предупреждение «газ перебивает ACC» | Override (зелёная иконка `#4CAF50`) |
| 9 и прочие вне 1–7 | штатка считает «выкл»/скрывает карту | Fault (только 9; наша интерпретация) |

**Маппинг чтения CCS** (`CruiseControlStatus`, ICM-хинт): `0 → Off`; `1 → Active`; `2 → Standby`; иное/null → Off. Для MFS key-mode сток считает «on» оба `{1,2}` (`isCcsEngaged`).

**Автоматизации:** отдельные state-сигналы `acc_cruise_state` (ACCMode → `off`/`standby`/`active`/`override`/`fault`) и `ccs_cruise_state` (CruiseControlStatus → `off`/`standby`/`active`; Override/Fault только у ACC). Метка `override` в UI — «Перебивка газом». Не путать с `acc_status` (ключ зажигания). Уставка по-прежнему `cruise_set_speed`.

**MFS (дорожная семантика на Dashing):** **210** из Active → полное Off; **212** Cancel → пауза Active→Standby; **214** SET− активирует из Standby; **213** RES+.

### Виджеты

Виджет `accCruiseWidget` (**Уставка круиз-контроля**): single — Off/Standby → enable+SET− затем converge к уставке; Active и не на уставке → только converge; Active и уже на уставке → **212** (пауза). Double — **210** (полное Off), если не Off/Fault. После converge — пауза **1 с**, проверка уставки и догон при ±1; abort converge при уходе из Active (тормоз→Standby или Off). Мигает только нажатая плитка. Ключ данных не менялся.

Виджет `cruiseStatusWidget`: показывает **текущую** уставку ACC (`VSetDis`) или **запомненную** уставку CCS (сессия процесса). Single — Off → **210** + **SET−** (текущая); Standby → **RES+**, если уставка есть, иначе **SET−**; Active/Override → **212**; Fault → no-op. Иконка: Active — `activeContent`, Override — зелёная (`#4CAF50`), Fault — оранжевая, Standby — тусклая. **Standby**: свайп вниз → **SET−**, вверх → **RES+**. **Active/Override**: свайп вверх → **RES+** (+1), вниз → **SET−** (−1). Double — **210** из Standby/Active/Override. Путь ACC/CCS — из глобальной настройки «Вид круиз-контроля» (не из плитки).

### ACC (адаптивный)

Шаги ±1 км/ч по `VSetDis` после активации; активный цвет, когда ACC Active на уставке виджета. Интервалы шагов — раздельно +/−.

**Контроль уставки после converge:** пауза **1 с** → принудительный `RefreshSignal(AccCruise)` (A10 — реальный pull; A9 push-only, работает как дополнительная выдержка) → ещё **1 с** → сверка `VSetDis` с уставкой. Догон до **5** шагов ±1, и после каждого шага снова refresh + выдержка **700 мс**, чтобы не проскочить на ±1 по устаревшему значению.

### Состояние ACC (режим и отображаемая уставка)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — ACCMode / VSetDis | FRM `getFRM_3_ACCMode` / `getFRM_3_VSetDis` | Mode: Active ∈ **{3,4,5}**, Standby ∈ **{1,2,6}**, Override **7**, Fault **9**. VSetDis: byte = **км/ч** (`decodeMbCanVSetDisKmh`) | — (только чтение) | — | **Push:** `registIMBVehicleFrmDectInfoListener` → `scheduleFrmAccPush` (ставит `accFrmFeedbackAvailable`; ненулевой ACCMode — ещё `accModeEverNonZero`). **Pull:** нет (push-only) |
| **Android 10** — ACCMode / VSetDis | VHAL **289415689** `R_0B00_FRM_3_ACCMode`, **289415680** `R_0B00_FRM_3_VSetDis` | Mode: то же. VSetDis: `ceil(raw × 0.5)` км/ч (`decodeVhalVSetDisKmh`, как Launcher) | — | — | **Push:** onChange. **Pull:** `refreshSignal(AccCruise)` |

### CCS (обычный круиз, без ACC)

Цикл converge шагает сессионную **запомненную уставку** (`CcsRememberedSetpoint`) к цели виджета — тот же смысл, что `VSetDis` у ACC. **Не** использует текущую скорость автомобиля как обратную связь: машина отстаёт от внутренней уставки CCS, и старый speed-based batch (пачки до 5×±1 по `carSpeed`) «выкручивал» stalk дальше цели. После SET− baseline = текущая скорость; каждый RES+/SET− nudges remembered ±1; стоп при `remembered == target` (таймаут **30 с**). Затем post-verify **1 с** и догон по remembered. Abort: статус не Active (Standby/Off / тормоз) или смена generation (double-tap). TBox `cruiseSetSpeed` **не** используется.

**Запомненная уставка CCS** (`CcsRememberedSetpoint`, только сессия процесса): HU не отдаёт VSetDis, поэтому уставку ведём сами.

Источники (только CCS; ACC не затрагивается):

1. **Виджет** — MFS 213/214 + nudge remembered; окно «наш импульс» **2 с** глушит speed-эвристики / reconcile (не hardkey: write MFS на hardkey-канал не попадает).
2. **A9 hardkey** — левый джойстик руля: вверх **29** = RES+, вниз **30** = SET− (`eMBCAN_HARDKEY`, production fan-out вместе с «Тест кнопок руля»). **Standby+RES+** → keep remembered (resume); **Standby+SET−** → capture текущей скорости; **Active ±** → remembered ±1. Debounce **120 мс**, только `keyStatus=0` (нажатие). На **A10** те же движения приходят как `InputKey` **19** / **20**, но hardkey-трекинг читает только A9 mbCAN и на A10 не включается.
3. **Fallback без hardkey** (A10 / пропуск): вход в Active — если скорость дальше **2 км/ч** от remembered → capture (SET), иначе keep (RES); Active ±1 по скорости после settle **500 мс**.
4. **Stable reconcile**: Active, скорость в полосе **±1 км/ч** от якоря **≥2 с**, и `|v − remembered| ≥ 2` → принять `round(v)` (рассинхрон / газ / пропущенный stalk). Не работает в окне нашего импульса (чтобы не ломать converge).

**Active→Standby** сохраняет; **Off (0)** и unbind очищают. На статус-плитке в Standby/Active показывается запомненное значение (как VSetDis у ACC).

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — CCS status | Gasped `getnCruiseControlStatus` | **0** Off, **1** Active, **2** Standby; key-mode on ∈ **{1,2}**; identity | — | — | **Push:** `registIMBCanVehicleGaspedStatusListener` → `scheduleGaspedCcsPush`. **Pull:** нет |
| **Android 10** — CCS status | VHAL **289414945** `R_0900_EMS_1_CruiseControlStatus` (2 bit, receive.json) | то же | — | — | **Push:** onChange. **Pull:** `refreshSignal(AccCruise)`. (`R_0900_ACC_Cruise_Control` **289414946** в штате без UI-декода — не используем) |
| Скорость для baseline SET− | `TripTelemetryRepository.carSpeed` (HU) | float км/ч; захват remembered при SET− / пустой памяти / stable reconcile | — | — | — |
| Обратная связь converge | `CcsRememberedSetpoint` (сессия) | exact ±1 как ACC VSetDis; **не** live `carSpeed` | — | — | — |
| **Android 9** — stalk RES+/SET− | `eMBCAN_HARDKEY` keyCode **29** / **30** | press=`keyStatus` **0**; production listener в `CcsRememberedSetpoint` | — | — | **Push:** `registHardKeyListener` (shared с диагностикой) |

### Команды MFS (импульсы)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Cruise / Cancel / RES+ / SET− | — | — | mbCAN **210** / **212** / **213** / **214** | импульс **1** (`SetExact`) | Write-only pulse; HAL/шина сбрасывает |
| **Android 10** — Cruise / Cancel / RES+ / SET− | — | — | VHAL **289415956** / **289415954** / **289415953** / **289415960** | импульс **1** | то же (`reset: true` в send.json) |

Глобальный вид круиза (Настройки → Автомобиль → «Вид круиз-контроля», ключ DataStore `vad.dashing.tbox.cruise_control_type`: `acc` / `ccs`, по умолчанию **ACC**) задаёт путь ACC/CCS для всех плиток круиза и Builtin `cruise_*`. Поле `cruiseControlType` в JSON плитки ещё читается/пишется для совместимости бэкапов, но UI выбора на плитке убран; рантайм всегда берёт глобальный тип. Настройки плитки `accCruiseWidget`: `accCruiseTargetKmh` (30…150), `accCruiseIncreaseIntervalMs` / `accCruiseDecreaseIntervalMs` (50…1500). Step-loop: `AccCruiseController` (ACC / CCS).

---

## Кузов и комфорт (бинарные переключатели)

Общая mbCAN-семантика для большинства toggles: **1 = Off, 2 = On** (`decodeSteeringWheelHeatRaw`).  
На VHAL **чтение** бинарных ON/OFF как в штате: **selected = (raw == 1)** (`decodeVhalBinaryOneIsOn`); исключение — **Front OFF**: selected = `(raw == 0)`. **Запись** — per-property (см. таблицу).

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Подогрев руля | **188** | 1 Off / 2 On | **188** | toggle: 1↔2 | cfg push **188** + pull `SteeringWheelHeat` |
| **Android 10** — Подогрев руля | VHAL **289412111** ← 188 | raw == 1 On | VHAL **289412679** ← 188 | **1** on / **2** off | onChange + pull |
| **Android 9** — Обслуживание дворников | **185** | **1** Off (рабочий) / **2** On (сервис) | **185** | **2** on / **1** off (как доп. меню) | cfg push **185** + pull |
| **Android 10** — Обслуживание дворников | VHAL **289412194** ← 185 | raw == 1 On | VHAL **289412682** ← 185 | **1** on / **2** off (как CarSettings) | onChange + pull. Виджет `wiperMaintenanceWidget`: chrome On/Off от этого сигнала; иконка — live `WiperSts` (см. телеметрию) |
| **Android 9** — Парктроник (PAS) | **218** | 1 Off / 2 On | **218** | 1↔2 | cfg push + pull |
| **Android 10** — Парктроник | VHAL **289412233** ← 218 | raw == 1 On | VHAL **289415942** ← 218 | **2** on / **1** off | onChange + pull |
| **Android 9** — AVH (Auto Hold) | **142** | **2** On / **1** Off (`AvhDomain.decodeEnabled`). Журнал `tbox_app_log_20261010_214807`: «выключаю» → **1** (21:48:44), «включаю» → **2** (21:49:44); «держу на автохолд» cfg 142 не сменил, остался **2**. Виджет `avhWidget` и переключатель в настройках светятся только при **2**. Запись та же пара | **142** | **2** on / **1** off | cfg push + pull `AvhSwitch` |
| **Android 10** — AVH | VHAL **289412184** ← 142 | On если raw == 1 \|\| 2 (stock ConvertValue) | VHAL **289415945** ← 142 | **1** on / **2** off | onChange + pull |
| **Android 9** — HDC | **143** | **2** On / **1** Off (`decodeHdcSwitchRaw`, как штатный `MBWTActivatedButton`; ≠ AVH-декод) | **143** | **2** on / **1** off | cfg push + pull `HdcSwitch` |
| **Android 10** — HDC | VHAL **289412117** ← 143 | On если raw == 1 \|\| 2 (stock ConvertValue) | VHAL **289415944** ← 143 | **1** on / **2** off | onChange + pull |
| **Android 9** — ESP off | **144** | On если raw == 2 (`decodeEspOffStatusRaw`, 1 = ESP/VDC active) | **144** | **2** on / **1** off | cfg push + pull `EspOffSwitch`; виджет `espOffWidget` (chrome по умолчанию — Heat/оранжевый) |
| **Android 10** — ESP off | VHAL **289412118** ← 144 | On если raw == 1 (stock CarCommon1) | VHAL **289415943** ← 144 | **1** on / **2** off | onChange + pull; виджет `espOffWidget` (Heat/оранжевый) |
| **Android 9** — LAS mode (LDW/LKA/OFF) | **17** `eVEHICLE_PROPERTY_LAS_MODE_SELECTION` | **1** LDW / **2** LKA / **3** OFF | **17** | **1** / **2** / **3** | cfg push + pull `LasModeSelection`; виджеты LDW/LKA |
| **Android 10** — LAS mode | VHAL **289415706** ← 17 | то же 1/2/3 (stock LDWLKA_LaneAssitfeedback) | VHAL **289415946** ← 17 | **1** LDW / **2** LKA / **3** OFF | onChange + pull |
| **Android 9** — NGP (TJA/ICA) | **23** `eVEHICLE_PROPERTY_TJA_ICA` | 1 Off / 2 On | **23** | 1↔2 | cfg push + pull `TjaIca` |
| **Android 10** — NGP (TJA/ICA) | VHAL **289415716** ← 23 | raw == 1 On | VHAL **289415939** ← 23 | **2** on / **1** off | onChange + pull |
| **Android 9** — ACC time-gap | FRM `getFRM_3_TimeGapSet_ICM` | **0** tauGap_0 средняя / **1** tauGap_1 дальняя / **2** tauGap_2 ближняя; **3** нет иконки. Журнал `tbox_app_log_20261010_115553`: пользователь менял дистанцию при активном ACC, запрос **1/2/3** совпал со статусом **0/1/2**. Статус **3** вместе с cfg **95=4**, когда ACC иконку не показывает (11:57:38 ACCMode 0 и 12:01:13) | **95** `eTIMEGAPSET1REQ` | **0** Not_Active, **1** средняя, **2** дальняя, **3** ближняя; чтение **4** — не дистанция (пара к статусу **3**) | FRM push `AccTimeGap`; запрос не читается как уровень |
| **Android 10** — ACC time-gap | VHAL **289415687** (`R_0B00_FRM_3_TimeGapSet_ICM`) | то же **0 / 1 / 2** | VHAL **289415938** (`T_0B01_IHU_8_TimeGapSet1Req`, 3 бита, `reset: true`) | **1 / 2 / 3** | onChange + pull |
| **Android 9** — LDW switch | **80** `eDVD_LDWSWITCH` | **1** Off / **2** On (A9 log co-moves with LAS **17**: LKA→80=1, LDW→80=2) | **80** | **2** on / **1** off | cfg push + pull `LdwSwitch`; UI widget — follow-up |
| **Android 10** — LDW switch | VHAL **289415717** ← 80 (`R_0B00_FCM_2_LDWOnOffSts`) | raw == 1 On | VHAL **289415056** ← 80 (`T_0901_IHU_3_LDWSwitch`) | **1** on / **2** off | onChange + pull |
| **Android 9** — HMA (smart high beam) | **19** `eVEHICLE_PROPERTY_ID_HEADLIGHTS_SWITCH` (штатный `switchIntelligentHighBeamsHMA`; id **130** `eVEHICLE_SMART_HIGHBEAM_SWITCH` не отражал и не управлял HMA) | 1 Off / 2 On | **19** | **2** on / **1** off | cfg push + pull `HmaSwitch`; виджеты `hmaWidget` / `highBeamWidget` (вариант иконки с «A») |
| **Android 10** — HMA | VHAL **289415702** ← 19 | raw == 1 On (stock CarOutLight) | VHAL **289415948** ← 19 | **1** on / **0** off (≠ 1/2) | onChange + pull; виджеты `hmaWidget` / `highBeamWidget` |
| **Android 9/10** — BSD | A9 **15**; A10 read **289415723** | A9 2 On / 1 Off; A10 raw 1 On | A9 **15**; A10 write **289415055** | A9 2 on / 1 off; A10 1 on / 2 off | settings only, `Bsd` |
| **Android 9/10** — DOW | A9 **13**; A10 read **289415729** | A9 2 On / 1 Off; A10 raw 1 On | A9 **13**; A10 write **289415065** | A9 2 on / 1 off; A10 1 on / 2 off | settings only, `Dow` |
| **Android 9/10** — FCW master | A9 **96**, **20**, **22**; A10 **289415696**, **289415698**, **289415699** | A9 2 On / 1 Off; A10 raw 1 On | A10 **289415937**, **289415941**, **289415940** (`DistanceWarning_On_Off`, не **289415942** PAS) | 2 on / 1 off; writes all three together | settings only, `Fcw` |
| **Android 9/10** — FCW sensitivity | A9 **97**; A10 **289415697** | **3** Far / **1** Standard / **2** Near (штатка A9 Close/Standard/Far = 2/1/3; A10 Far/Standard/Near = 3/1/2) | A10 **289415936** | **3** / **1** / **2** на обоих бэкендах | settings only |
| **Android 9/10** — LDW sensitivity | A9 **16**; A10 **289415707** | **1** High / **0** Low на обоих бэкендах (stock A10 `ConvertValue` для 289415707: raw 1 → UI High, raw 0 → UI Low) | A10 **289415949** | A10 1 High / 0 Low | settings only |
| **Android 9** — Режим фар (Lightcontrol) | **135** `eVEHICLE_LIGHTCONTROL` | **1** AUTO / **2** PARK / **3** LOW / **4** OFF (`decodeLightControlRaw`) | **135** | **1…4** | cfg push + pull `LightControl`; виджет цикла |
| **Android 10** — Режим фар | VHAL **289412613** ← 135 (read = write-echo `T_0405_SET_Lightcontrol`; не LowBeamSts **289412250**, тот binary) | то же 1…4 | VHAL **289412613** ← 135 | **1** AUTO / **2** PARK / **3** LOW / **4** OFF | onChange + pull |
| **Android 9** — Задний ПТФ | **136** `eVEHICLE_REARFOGLIGHT` | **1** Off / **2** On (`decodeRearFogMbCanRaw`) | **136** | 1↔2 | cfg push + pull `RearFogLight` |
| **Android 10** — Задний ПТФ | VHAL **289412136** ← 136 | raw == 1 On (`decodeVhalBinaryOneIsOn`) | VHAL **289412612** ← 136 | **1** on / **2** off (stock CarOutLight) | onChange + pull |
| **Android 9/10** — Auto lock / Auto unlock | **1** / **2** | A9: 1 Off / 2 On; A10: raw 1 On / 2 Off | **1** / **2**; VHAL **289412661** / **289412660** | A9: 1↔2; A10: **1** on / **2** off | cfg push/pull; VHAL onChange + pull |
| **Android 9/10** — Follow-me-home | **7** | A9 30/60/3(off); A10 **289412130** = 1/2/3 | **7**; VHAL **289412656** | A9 30/60/3; A10 1/2/3 | `FollowMeHome`, normalized enum |
| **Android 9/10** — Unlock mode / lock feedback | **131** / **3** | unlock 1/2; A9 feedback **1** light / **2** horn / **3** light+horn; A10 status **289412144** **0** light+horn / **1** light / **2** horn | **131** / **3**; VHAL **289412608** / **289412668** | unlock 1/2; A9 feedback 1/2/3; A10 write **2** light / **3** horn / **1** light+horn | cfg/onChange + pull |
| **Android 9/10** — Wiper sensitivity / rear wiper | **191** / **186** | sensitivity 1..4 (A10 статус **289412140** штатным UI не потребляется — CarSet5 читает эхо write **289412688** `mWiperSpeed`: raw 1..4 → idx raw−1; семантика статуса не подтверждена); rear A9 1 Off / 2 On, A10 **289412193** raw 1 On / 2 Off (CarSet5 `num==1`) | **191** / **186**; VHAL **289412688** / **289412681** | sensitivity 1..4; rear A10 1 on / 2 off | settings only |
| **Android 9/10** — Low beam height / turn flashes | **129** / **8** | A9 1..4 (stock EmbarkationLamp seekbar: pos 0..3 → value 1..4, без инверсии); A10 **289412261** raw = позиция 0..3 (0=«0档» … 3=«3档», CarOutLightFragment), **289412257** zero-based 0..2 → UI 1..3 (3/5/7 миганий) | **129** / **8**; VHAL **289412610** / **289412665** | low beam VHAL = позиция+1 («3档»→4 … «0档»→1), приложение UI→4/3/2/1; flashes write **1/2/3** (3/5/7 миганий) | normalized StateFlow |
| **Android 9** — Подогрев лобового стекла | **316** | 1 Off / 2 On | **316** | 1↔2 | cfg push + pull |
| **Android 10** — Подогрев лобового | VHAL **289412114** ← 316 | raw == 1 On | VHAL **289415309** ← 316 | **2** on / **1** off | onChange + pull |
| **Android 9** — Беспроводная зарядка | **264** | 1 Off / 2 On | **264** | 1↔2 | cfg push + pull `WirelessChargingSwitch` |
| **Android 10** — Беспроводная зарядка | — (pull/push **не подключены**) | — | VHAL id из firmware для **264** (если есть) | 1↔2 | **Pull/push в A10 не реализованы** (`signalReadPropertyIds` = ∅) |

Сверено по штатным исходникам A10 (CarSet1 / CarSet5 / CarOutLightFragment / CarCommon5 + MainServer): auto lock/unlock и rear wiper read raw **1 = On**; unlock mode **289412214** raw **1 = только водительская / 2 = все двери**; lock feedback **289412144** raw **0 = свет+звук / 1 = свет / 2 = звук**; follow-me-home **289412130** raw **1 = 30 с / 2 = 60 с / 3 = Off**; mirror autofold read **289412131** raw **0 = On** (CarCommon5), write **289412657** **1 = On / 2 = Off** — decode/encode приложения совпадают со штатом по всем этим строкам.

Инверсия low beam (read `4 − raw` / write `5 − level`) взаимно обратима и согласована со штатной парой A10 (read = позиция 0..3, write = позиция+1), т.е. на A10 приложение не может разойтись само с собой. Принятое направление (UI 1 = «3档») совпадает с порядком обоих штатных UI (A10: «3档»…«0档»; A9: value 1 в крайней левой позиции seekbar), но прямого маппинга A9 mbCAN **129** на позиции в исходниках нет (он внутри нативного mbCAN-демона) — направление A9↔A10 подтверждается только тестом на авто.

---

## Климат (HVAC)

Виджеты панели климата (AC, рециркуляция, задний обогрев, SYNC, вентилятор, уставки L/R, обдув) **всегда** через mbCAN/VHAL ГУ — без выбора TBox (`HU_FORCED_CLIMATE_WIDGET_DATA_KEYS`). Запись климат-команд и раньше шла только через ГУ. TBox `0x52F` — см. [RAW_VALUE_FORMULAS_RU.md](RAW_VALUE_FORMULAS_RU.md); dual-source остаётся у автоматизаций/API и у ручника.

### OEM-контекст: CLM ↔ IHU и узлы Auto A/C

По реммануалу `X-1 электрика` и схеме *Auto A/C* в EN EWD **2023-12-26** ([Яндекс.Диск](https://disk.yandex.ru/d/mpA0-OSqzuCLIg)):

- Панель климата и **головное устройство (DVD/IHU)** обмениваются по CAN с модулем **CLM**: голос/UI на IHU → сигнал на CLM → исполнительные органы; статусы обратно на IHU. DTC «потеря связи с CLM / TIHU_IHU» — про этот контур, не про mbCAN property id (каталог: [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md)).
- На жгуте Auto A/C отдельно сидят **вентилятор**, модуль скорости, датчик **PM2.5**, **ультрафиолетовый** излучатель и **генератор анионов** (часть — с CAN H/L на узле; часто метка KING MAX/ULTRA). Это железо очистки/комфорта, не отдельные виджеты TBM.
- Зачем dual-source: кадр TBox **`0x52F`** отражает телематический/CRT срез климата; панель Monitor пишет и читает **только** HU (CLM↔IHU через mbCAN/VHAL). Расхождение TBox vs HU на стоянке или при remote A/C — ожидаемо, пока автоматизации явно не выбрали источник. Новых property id из OEM здесь не вводится.
- Шина кузова / CLM: [VEHICLE_CAN_TOPOLOGY_DASHING_RU.md](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md), словарь — [OEM_ABBREVIATIONS_DASHING_RU.md](OEM_ABBREVIATIONS_DASHING_RU.md), DTC CLM/CEM/U — [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md).

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Управление кондиционером (AC, компрессор) | **36** `HVAC_POWER` | 1 Off / 2 On | **36** | 1↔2 | cfg push + pull |
| **Android 10** — Управление кондиционером (AC) | VHAL **289415180** ← 36 | raw == 1 On | VHAL **289415300** ← 36 | **2** on / **1** off | onChange + pull |
| **Android 9** — AC MAX | **228** `eVEHICLE_SET_RRM_ACMAX_REQ` | 1 Off / 2 On | **228** | 1↔2 | cfg push + pull `HvacAcMax` |
| **Android 10** — AC MAX | VHAL **289412209** ← 228 | On если raw == 2 (stock AcFragment) | VHAL **289412714** ← 228 | **2** on / **1** off | onChange + pull |
| **Android 9** — HVAC custom (ECO/Comfort/Strong) | **140** `eHVAC_CUSTOM` | **1** ECO / **2** Comfort / **3** Strong | **140** | **1** / **2** / **3** | cfg push + pull `HvacCustomMode` |
| **Android 10** — HVAC custom | VHAL **289415186** ← 140 | raw **0..2** → UI = raw+1 | VHAL **289415317** ← 140 | **1..3** | onChange + pull |
| **Android 9** — AUTO | **110** | 1 Off / 2 On | **110** | 1↔2 | cfg push + pull |
| **Android 10** — AUTO | VHAL **289415182** ← 110 | raw == 1 On | VHAL **289415311** ← 110 | **2** on / **1** off | onChange + pull |
| **Android 9** — Рециркуляция | **39** | **1** → On (внутри), **2** → Off (снаружи) | **39** | 1↔2 | cfg push + pull |
| **Android 10** — Рециркуляция | VHAL **289415172** ← 39 | raw == 1 On (внутри); штат UI «снаружи» = raw == 2 | VHAL **289415302** ← 39 | **1** recirc on / **2** off | onChange + pull |
| **Android 9** — Очистка AC при запирании (Blower Delay) | **52** `HVAC_BLOWER_DELAY` | **1** Off / **2** On (`decodeHvacBlowerDelayMbCanRaw`) | **52** | **2** on / **1** off (stock ACSettings `MBWTSwitch`) | cfg push + pull `HvacAcCleanWhenLocked` |
| **Android 10** — Очистка AC при запирании | VHAL **289415189** ← 52 | raw == 1 On (`decodeVhalBinaryOneIsOn`) | VHAL **289412666** ← 52 | **1** on / **2** off (stock `AcFragment`; ≠ mbCAN) | onChange + pull |
| **Android 9** — Обогрев заднего стекла + зеркал | **41** `HVAC_DEFROSTER` | 1 Off / 2 On | **41** | 1↔2 | cfg push + pull |
| **Android 10** — Обогрев заднего стекла | VHAL **289415177** ← 41 | raw == 1 On | VHAL **289415299** ← 41 | **2** on / **1** off | onChange + pull |
| **Android 9** — Front OFF (передняя зона выкл) | **90** | **1** → UI On (климат выкл), **2** → UI Off | **90** | **2** climate on / **1** off (`encodeHvacFrontOffMbCanWrite`) | cfg push + pull |
| **Android 10** — Front OFF | VHAL **289415175** ← 90 | raw == **0** On (`decodeHvacFrontOffVhalRaw`) | VHAL **289415301** ← 90 | **1** on (climate off) / **2** off | onChange + pull; **интерес регистрируется вместе с climate panel виджетами** (`HVAC_CLIMATE_WIDGET_DATA_KEYS` → `MbCanSignal.HvacFrontOff`) |
| **Android 9** — SYNC dual-zone | **94** | **2** On / **1** Off (`decodeHvacSyncMbCanRaw`) | **94** | **2** on / **1** off | cfg push + pull |
| **Android 10** — SYNC | VHAL **289415181** ← 94 | raw == 1 On (`decodeHvacSyncVhalRaw`) | VHAL **289415308** ← 94 | **2** on / **1** off | onChange + pull |
| **Android 9** — Температура левая | **37** | `decodeHvacSetpointRaw`: 32…60 → °C = raw/2, 160…300 → °C = raw/10, 16…30 (шаг 0,5) уже в °C | **37** | 160…300, шаг 5. Виджет ±: `hvacTempStepTenths` 5 (0,5 °C, по умолчанию) или 10 (1,0 °C: 22,5 + → 23,0, 22,5 − → 22,0, далее ±1,0). `HvacClimateDomain.adjustCelsius` | cfg push + pull |
| **Android 10** — Температура левая | VHAL **289415169** ← 37; если статус не декодируется — эхо записи **289415313** | тот же `decodeHvacSetpointRaw` (int или float) | VHAL **289415313** ← 37 | VHAL raw через `mbCanTempRawToVhalWrite`. Тот же шаг виджета, запись всё равно на сетке 0,5 °C | onChange + pull. Чтение `/v1/signals` само держит интерес `HvacTempLeft`, виджет на экране не нужен |
| **Android 9** — Температура правая | **111** | то же | **111** | то же | cfg push + pull |
| **Android 10** — Температура правая | VHAL **289415168** ← 111; запасное эхо **289415314** | тот же decode | VHAL **289415314** ← 111 | convert | onChange + pull |
| **Android 9** — Скорость вентилятора | **38** | **0…7** | **38** | 0…7 | cfg push + pull |
| **Android 10** — Скорость вентилятора | VHAL **289415171** ← 38 | 0…7 | VHAL **289415296** ← 38 | 0…7 (identity) | onChange + pull |
| **Android 9** — Обдув лобового (defrost blow) | **40** `HVAC_FAN_DIRECTION` | raw **4,5** → On; **1,2,3** → Off (`decodeHvacFrontDefrostMbCanRaw`) | **40** | toggle target 4↔face/foot (`resolveHvacFrontDefrostMbCanToggleTarget`) | cfg push + pull `HvacDefrosterFront` |
| **Android 10** — Обдув лобового | VHAL **289415174** ← 40 | raw **4** → On; 0,1,2,3 → Off | VHAL **289415298** ← 40 | **4** on / **0** off (face) | onChange + pull |
| **Android 9** — Режим обдува (cycle) | **40** (тот же) | **1** face, **2** foot, **3** face+foot, **4** defrost, **5** defrost+foot → `HvacBlowMode` | **40** | mbCAN mode 1…5 | cfg push + pull `HvacBlowMode` |
| **Android 10** — Режим обдува | VHAL **289415174** ← 40 | **0** face, **2** foot, **1** face+foot, **4** defrost, **3** defrost+foot | VHAL **289415298** ← 40 | через `mbCanBlowModeToVhalWrite` | onChange + pull |

---

## Сиденья

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Переднее левое heat/vent | **138** | 1 off; 2–4 heat L1–L3; 5–7 vent L1–L3 | **138** | 1…7 | cfg push + pull |
| **Android 10** — Переднее левое | VHAL **289415193** ← 138 | то же | VHAL **289415316** ← 138 | 1…7 | onChange + pull |
| **Android 9** — Переднее правое | **139** | то же | **139** | 1…7 | cfg push + pull |
| **Android 10** — Переднее правое | VHAL **289415192** ← 139 | то же | VHAL **289415315** ← 139 | 1…7 | onChange + pull |
| **Android 9** — Заднее левое (только heat) | **318** | 1 off; 2–4 heat L1–L3 | **318** | 1…4 | cfg push + pull |
| **Android 10** — Заднее левое | VHAL **289415203** ← 318 | то же | VHAL **289415345** ← 318 | 1…4 | onChange + pull |
| **Android 9** — Заднее правое | **319** | то же | **319** | 1…4 | cfg push + pull |
| **Android 10** — Заднее правое | VHAL **289415202** ← 319 | то же | VHAL **289415344** ← 319 | 1…4 | onChange + pull |

---

## Багажник и зеркала

### Багажник — статус и движение (чтение)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Статус открыт/закрыт | BCM `nTrunkSts` (snapshot) | **1** closed, **2** open (`decodeBinaryOpenMbCan`) | — | — | **Push:** BCM `scheduleTrunkBcmPush`. **Pull:** `refreshTrunkDoor()` → BCM snapshot |
| **Android 9** — Направление движения | BCM `nRearDoorMoveDir` | **0** closing, **1** opening, **2** stopped | — | — | push + pull (то же) |
| **Android 10** — Статус | VHAL **289412273** ← `TRUNK_STATUS` (71343) | **0** closed, **1** open (`decodeBinaryOpenVhal`) | — | — | onChange + pull `TrunkDoor` |
| **Android 10** — Направление | VHAL **289412272** ← `TRUNK_REAR_DOOR_MOVE_DIR` (71341) | 0 / 1 / 2 (как A9) | — | — | onChange + pull |

### Багажник — импульс открыть/закрыть (запись)

| Платформа + наименование | Параметр чтения | Сырые значения чтения | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|----------------------|-----------------|----------------------|-------------|
| **Android 9** — PLG pulse | — | — | **134** `TRUNK_PLG_CONTROL` | **1** или **2**, затем **0** через 310 ms | После pulse — burst + `refreshTrunkDoor` |
| **Android 10** — PLG pulse | — | — | VHAL **289412638** ← 134 | **1** / **2**, затем **0** | то же |

### Складывание зеркал (только запись)

| Платформа + наименование | Параметр чтения | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-----------------|----------------------|-------------|
| **Android 9** — Mirror fold | — (статус не читается) | **230** `MIRROR_FOLD_SWITCH` | **1** fold / **2** unfold | Только команда; без pull |
| **Android 10** — Mirror fold | — | VHAL **289412705** ← 230 | **1** fold / **2** unfold | то же |

Виджет `mirrorFoldWidget`: фактическое положение зеркал недоступно, поэтому приложение запоминает последнюю **успешно отправленную** команду **только в рамках текущего процесса** (`MirrorFoldLastCommandStore` в RAM). После перезапуска приложения снова считается, что зеркала разложены (как при старте автомобиля).

### Автоскладывание зеркал при запирании

Это отдельная настройка Car Settings, не pulse-команда `MIRROR_FOLD_SWITCH`.

| Платформа | Чтение | Запись | Значения | Сигнал |
|---|---|---|---|---|
| **Android 9** | Vehicle **4** `MIRROR_AUTOFOLD_SW` | **4** | 1 Off / 2 On | `MirrorAutoFold` |
| **Android 10** | VHAL **289412131** `R_0400_CEM_2_Mirror_Fold_Sts` | VHAL **289412657** `T_0401_IHU_1_DVD_SET_Mirror_Fold` | write: 1 On / 2 Off; read: **0 On**, иначе Off | `MirrorAutoFold` (A10: onChange **и** pull применяют StateFlow) |

- **Одиночное нажатие** — отправляет противоположную команду относительно последней в этой сессии (toggle). По умолчанию последняя считается **unfold (2)**, значит первый одиночный тап шлёт **fold (1)**.
- **Двойное нажатие** — всегда **fold (1)** и обновляет запомненную команду на fold до конца сессии.

### Шторка, люк и стёкла (запись)

Одинаковый UX на A9 и A10 для шторки и люка, но **свои** property id. Стёкла на A9 и A10 — разные протоколы.

| Платформа + наименование | Параметр чтения | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-----------------|----------------------|-------------|
| **Android 9** — Шторка | `canGet` / cfg **46** — в BCM поля шторки нет | **46** `SUNSHADE_POS` `canSetVehicleParam` | **1** закрыто (0%) … **11** открыто (100%); value = процент/10 + 1 | Команда + cfg push 46 + pull `BodyComfort` |
| **Android 10** — Шторка | VHAL **289412302** `R_0402_CEM_Abat_VentCMDSts` | VHAL **289412652** `T_0403_SET_Abat_VentCMD` ← 46 | **1** … **11** | Команда + onChange / pull `BodyComfort` |
| **Android 9** — Люк | `canGet` / cfg **45** (BCM `getSunRoof()` = −1, не используем) | **45** `SUNROOF_CONTROL` `canSetVehicleParam` | **1** закрыто (0%) … **11** открыто (100%), **12** откинуть; чтение 10% или 102 = откинут | Команда + cfg push 45 + pull |
| **Android 10** — Люк | VHAL **289412303** `R_0402_CEM_PSRFCMDSts` | VHAL **289412653** `T_0403_SET_PSRFCMD` ← 45 | **1** … **11**, **12** tilt | Команда + onChange / pull |
| **Android 9** — Стекло (все / FL / FR / RL / RR) | BCM `getVehicleWindow()` байты 0…100 | `canSetWindowStatus` (не `canSetVehicleParam` 47/55–58). Логические id **47 / 56 / 55 / 58 / 57**. Байты FR, FL, RR, RL; **−1** = не трогать | **0 / 20 / 80 / 100** (Car Settings и автоматизации; машина квантует остальные в эти четыре) | Команда + BCM push / pull |
| **Android 10** — Стекло FL / FR / RL / RR | VHAL **289412305 / 308 / 307 / 306** `R_0402_CEM_4_*_WIN_Position` — статус-enum **0…4**, не процент: **1** закрыто (в покое), **0/2/3/4** открыто / в движении (журнал 2026-10-23) | VHAL **289415306 / 289415307 / 289415305 / 289415312** (`T_0201_IHU_5_*WindowCon_Req`). «Все стёкла» пишет все четыре | **1** закрыть / **2** открыть / **3** щель | Команда + onChange / pull |

Автоматизации публикуют эти команды через `AutomationCanCatalog` / `MbCanCommandPolicy.SetWindowPosition` (стёкла) и `SetExact` (шторка, люк). **Car Settings → Окна** и stepper-плитки `sunshadePositionWidget*` / `sunroofPositionWidget*` пишут те же property id. Live-статус для UI и триггеров — один `MbCanSignal.BodyComfort` (см. телеметрию). В разделе «Окна» заголовки строк показывают процент положения (`BodyComfortRawRead`: шторка / люк / FL / FR / RL / RR; люк — «откинут» на 10% / 102), на A10 стёкла показывают статус «закрыто» (**1**) / «открыто» (**0/2/3/4**), а не процент. Кнопки зажигаются от живого чтения: write = процент/10 + 1 (0/20/80/100 для стёкол A9; A10-стёкла: 1 → «Закрыть», 0/2/3/4 → «Открыть», «Щель» не зажигается — в статусном enum нет подтверждённого кода щели), у люка «10%» и «Откинуть» зажигаются вместе.

---

## Настройки автомобиля (Car Settings)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — EPS mode | **25** | **0…6** (`decodeCarSettingsIntZeroToSix`). Журналы 2026-10-10: режим руля сам следует за режимом движения (`DriveModeFollowDomain`): drive **145=2** → EPS **2**, drive **145=0** → EPS **1**. Имена этих двух режимов не зафиксированы. Audio item **25** — другой сигнал | **25** | 0…6 | cfg push (EPS/Drive ids) + pull `CarSettingsVehicleParams` |
| **Android 10** — EPS mode | VHAL **289412124** ← 25 | 0…6 | VHAL **289412662** ← 25 | 0…6 | onChange + pull |
| **Android 9** — Drive mode | **145** | 0…6. Журналы 2026-10-10: пользователь менял режим, вместе с ним EPS **25** (**2↔2**, **0↔1**). 6DCT wet **149** оставался **2**, BCM `nDriverMode` оставался **0** | **145** | 0…6 | cfg push + pull |
| **Android 10** — Drive mode | VHAL **289412123** ← 145 | 0…6 | VHAL **289412695** ← 145 | 0…6 | onChange + pull |
| **Android 9** — Drive mode 6DCT Wet | **149** | 0…6 | **149** | 0…6 | cfg push + pull |
| **Android 10** — Drive mode 6DCT Wet | VHAL **289412692** ← 149* | 0…6 | VHAL **289412692** ← 149 | 0…6 | onChange + pull |

\* В `explicitReadIdMap` для 6DCT Wet указан тот же VHAL id, что и для write — проверяйте на конкретной прошивке.

Виджеты `driveModeWidget` (кнопка одного режима) и `driveModeCycleWidget` (цикл по выбранным) пишут те же свойства **145** / **149**. Для 6DCT в конфиге плитки используются синтетические rawValue `100–102` (см. `DriveModeWidget.kt`); на шину уходит `propertyValue` 0/1/2. Циклический виджет определяет текущий режим через `resolveDriveModeCycleCurrentRaw` по семейству `selectedDriveModes` (стандарт → **145**, 6DCT → **149**), а не через `resolveDriveModeThemeKey` (темы: сначала стандарт, иначе 6DCT).

---

## Аудио

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|----------------------|-------------|
| **Android 9** — Громкость медиа/телефон/навигатор/голос | Platform OpenOS usage **1/2/12/16** (fallback `AudioManager` streams) | 0…31 / 1…31 / 0…10 / 2…10 | same | Car Settings → Аудио; виджет медиа | **не** mbCAN; poll **500 ms** while UI observes |
| **Android 10** — Громкость медиа/телефон/навигатор/голос | SettingsSvc streams **3/6/7/9** | same ranges | same | Car Settings → Аудио; виджет медиа | **не** VHAL; poll **500 ms** while UI observes |
| **Android 9** — Динамик подголовника | Audio **37** `eAUDIO_AUDIO_HEADREST_SPEAKER` | **0** выкл / **1** только подголовник / **2** ассистент → UI 3/1/2 | **37** | UI 1/2/3 → 1/2/0 | pull 30 s / burst 1.5 s на `mbcan-state-apply` (не main; OEM JNI не thread-safe) |
| **Android 10** — Динамик подголовника | SettingsSvc `get/setHeadrestSpeakerMode` | **1** только / **2** ассистент / **3** выкл | same | 1/2/3 | Car Settings → Аудио; poll 30 s / burst 1.5 s |
| **Android 9** — Volume vs speed | Audio **13** | raw **0** Off / **1** Low / **2** Mid / **3** High → UI 1…4 | **13** | UI 1…4 → raw 0…3 | cfg_audio push + pull |
| **Android 10** — Volume vs speed | VHAL **557849227** | raw **1** Off / **2** Low / **3** Mid / **4** High | VHAL **557849227** | 1…4 | onChange + pull |
| **Android 9** — Звук клавиш | Audio **17** `eAUDIO_PROPERTY_VOLUME_KEY` | **0** mute / **1** low / **2** medium / **3** high | Audio **17** | **0…3** | cfg_audio push + pull `AudioKeyToneVolume`; Car Settings only |
| **Android 10** — Звук клавиш | — | Platform audio stream only; verified VHAL map отсутствует | — | — | control disabled |
| **Android 9** — Громкость тревоги парктроника | Audio **11** `eAUDIO_PROPERTY_VOLUME_RADAS` | **1** low / **2** medium / **3** high | Audio **11** | **1…3** | cfg_audio push + pull `AudioRadarAlarmVolume`; Car Settings only |
| **Android 10** — Громкость тревоги парктроника | — | Platform audio stream only; verified VHAL map отсутствует | — | — | control disabled |
| **Android 9** — EQ mode | Audio **10** `eAUDIO_PROPERTY_EQMODE` | **1** Pop / **2** Rock / **3** Jazz / **4** Classic / **5** Voice / **255** Custom (stock `AudioViewModel`; UI position 0 = Custom) | Audio **10** | same | cfg_audio push + pull `AudioEqMode`; Car Settings only |
| **Android 9** — EQ bands | Audio **5** bass, **6** mid, **7** treble | each **−7…+7** | same | **−7…+7** | cfg_audio push + pull; Car Settings only |
| **Android 9** — Balance / fader | Audio **3** / **4** | raw **0…14** → UI **raw−7** (−7…+7) | same | UI **+7** → raw **0…14** | cfg_audio push + pull; Car Settings only |
| **Android 10** — EQ / balance / fader | — | Platform `SettingsSvc` only; no verified VHAL map | — | — | controls disabled; no VHAL subscription or writes |
| **Android 9** — ICM manual brightness | Vehicle **209** `eVEHICLE_ICM_BRIGHTNESS_MANUAL_ADJ` | **1…10** | **209** | 1…10 | cfg_vehicle push + pull `IcmManualBrightness` |
| **Android 10** — ICM manual brightness | VHAL **289415087** `T_0901_IHU_ICMBrightnessManualAdj` (T-эхо; как штатный `MeterLightFragment`) | **1…10** | VHAL **289415087** `T_0901_IHU_ICMBrightnessManualAdj` | 1…10 | onChange + pull |
| **Android 9** — ICM brightness mode | Vehicle **208** `eVEHICLE_SET_ICM_BRIGHTNESS_MODE` | **0** auto / **1** manual | **208** | 0 auto / 1 manual | cfg_vehicle push + pull `IcmBrightnessMode` |
| **Android 10** — ICM brightness mode | VHAL **289415088** `T_0901_IHU_SET_ICMBrightnessMode` | **0** auto / **1** manual | VHAL **289415088** | 0 auto / 1 manual | onChange + pull |
| **Android 9** — Радио ГУ FM/AM (виджет музыки) | getMbCanData **19** `eMBCAN_RADIO_FREQUENCYINFO` (`nFrequency`/`nValid`/`nLevel`) + Vehicle **154** `eVEHICLE_SET_RADIO_FREQUANCE_MODE` | частота — масштаб не проверен (целые МГц / 0,1 / 0,01 МГц; FM 65,9–108, AM 520–1710 кГц — эвристика в `RadioFrequencyFormat`); 154: **1** FM / **2** AM; RX-типы 19/30 без OEM push — только poll | Vehicle **154** (FM/AM), **161** `eVEHICLE_SET_FREQUENCY_STS` play/pause (низкая достоверность), `canRadioSet` **2/3** seek, **7/8** step | value-семантика команд не задокументирована (проверить на машине) | poll 3 с на `mbcan-state-apply` через `MbCanRepository.getRadioSnapshot`; команды `sendRadioCmd`/`sendRadioVehicleSet`; JNI не на main |
| **Android 10** — Радио ГУ FM/AM (виджет музыки) | binder `com.adayo.service.AdayoDABService` `IAdayoDAB`: `getBand()` / `getCurFreq()` / `getPSName()` / `isPlaying()` (raw Parcel-транзакции 4/21/94/7) | band: **1** AM / **2** FM; частота в шкале сервиса (эвристика как у A9); PS-имя станции — RDS | `enterBand` (**1** AM / **2** FM) (txn 3), `play`/`pause` (txn 5/6), `prev`/`next` seek (txn 8/9) | — | poll 2 с из `RadioPlayer` (Dispatchers.Default); колбэк `IProjectCallBack` mode=1002 не используется; broadcast `action.adayo.app.media.control` — fallback вне виджета |

---

## Телеметрия (RPM, температура двигателя, скорость, PRND, топливо, одометр, t° снаружи)

| Платформа + наименование | Параметр чтения | Сырые значения чтения и декод | Параметр записи | Push / Pull |
|--------------------------|-----------------|-------------------------------|-----------------|-------------|
| **Android 9** — Engine RPM | `readVehicleEngineRpm()` (telemetry) | float ≥ 0 | — | **Push:** telemetry bridge. **Pull:** `refreshEngineRpm` (30 s / burst) |
| **Android 10** — Engine RPM | VHAL **289414951** `R_0900_EMS_1_EngineSpd` | raw × **4** (`decodeEngineRpm`) | — | onChange + pull |
| **Android 9** — Coolant temp | telemetry float | °C as-is from facade; **на практике с mbCAN всегда `0.0`** | — | push + pull; **в учёте поездок не используется** (только TBox CRT). Автоматизации, внешний API и MQTT на A9 тоже читают только TBox (`AutomationSignalCatalog.headUnitUnsupported`, вместе с `target_gear`; на A10 так же `steering_speed`) |
| **Android 10** — Coolant temp | VHAL **289414949** | raw × **0,75 − 48** | — | onChange + pull; в поездках приоритет TBox, HU если TBox stale |
| **Android 9** — Vehicle speed | telemetry float | km/h ≥ 0 | — | push + pull |
| **Android 10** — Vehicle speed | VHAL **557845547** `MCU_REPLY_SPEED` (штатный SystemSettings `AdayoCanManager`) | **км/ч = raw as-is** (INT32 ≥ 0; `VehicleSpeedDomain.decodeMcuReplyKmh`). Не CAN raw/16 | — | onChange (continuous rate) + pull |
| **Android 9** — Gear PRND | `readVehicleGearMode()` / `MBCanVehicleSpeed.getGear()` (type **20**, fallback **1**) | **1→N, 2→R, 4→P, 8→D** (`VehicleGearDomain.decodePrndBitmask`); иначе null | — | **Push:** `onCanVehicleSpeed` (тот же callback для `eMBCAN_VEHICLE_GEAR`) + pull. Виджет `gearBoxMode` с `useMbCanVhal` |
| **Android 10** — Gear PRND | VHAL **289408000** `GEAR_SELECTION` (+ fallback **289408001** `CURRENT_GEAR`) | то же bitmask. Кадр MCU `0x8300` байт 6 — другая шкала режима (8 R, 9 P, 10 N, 11 D), в плитки не подключён | — | onChange + pull |
| **Android 9** — ReverseGearSwitch | `readReverseGearSwitch()` / `MBCanVehicleBcmStatus.getReverseGearSwitch()` (type **21**) | Dashing: **0 и 2** → engaged (`true`) / **1** → not reverse (`false`); иное → null (`decodeReverseGearSwitch`). **2** — журналы `tbox_app_log_20261010_115553` и `162750` (raw 2 ровно пока `nGear=2` / R, иначе 1). **0** оставлен с прежней расшифровки CEM | — | **Push:** `onVehicleBcmStatusChange` + pull. StateFlow `reverseGearSwitchState`. **DR/mock:** настройка `mock_consider_reverse` + `VehicleGearDomain.isReverseEngaged` — 1) HU PRND `R`, 2) известный не-`R` HU → не задняя (switch игнор), 3) нет HU PRND → switch, 4) иначе TBox PRND `R`. Не применяется в режиме «Прямой» |
| **Android 10** — ReverseGearSwitch | VHAL **289412135** `R_0400_CEM_2_ReverseGearSwitch` | **не** A9-шкала: **1** (и редко **2**) → engaged / **0** → not reverse (`VehicleGearDomain.decodeVhalReverseGearSwitch`). Журнал `tbox_app_log_20261102_192540` (P→R→D): raw **1** только в окне R, **0** на P/D — классический CEM 1-bit, инверсный к A9 для 0/1. Raw **2** в логе не было; **2→engaged** оставлен как безопасное зеркало редкого enum A9 | — | onChange + pull; та же лестница `isReverseEngaged` при включённой опции |
| **Android 9** — AccStatus | `readAccStatus()` / `MBCanVehicleAccStatus.getAccStatus()` (type **6** `eMBCAN_VEHICLE_ACCSTATUS`) | **4→acc** (ACC ON), **5→ign** (ON), **0…3→off**; иное → null (`AccStatusDomain.decodeMbCan`) | — | **Push:** `onVehicleAccStatusChange` (settings telemetry, только payload) + pull. StateFlow `accStatusState`. Автоматизации: HU-only сигнал `acc_status` |
| **Android 10** — AccStatus | VHAL **557845540** `MCU_REPLY_ACC_STATUS` | шкала **не** 4/5: **1 и 2→acc**, **0 и 3→off**; иное → null (`AccStatusDomain.decodeMcuReply`). Штатный CarSettings: 1=доступен, 2=переход 4 с, 3=недоступен | — | onChange + pull; тот же `MbCanSignal.AccStatus` |
| **Android 9** — положение ключа | `readIgnitionKey()` / `MBCanVehicleAccStatus.getIgnSts()` (тот же type **6**) | **0→off**, **1→acc**, **2→on** (зажигание), **3→crank** (стартер); иное → null (`IgnitionKeyDomain.decode`) | — | **Push:** тот же `onVehicleAccStatusChange`, поле `getIgnSts()`, без повторного `getMbCanData` в callback + pull type 6. StateFlow `ignitionKeyState`. Автоматизации: HU-only `ignition_key` |
| **Android 10** — положение ключа | VHAL **289412126** `R_0400_CEM_2_KeySts` | та же шкала 0/1/2/3. Это не `IGNITION_STATE` 289408009 (шкала OpenOS lock/off/acc/on/start) | — | onChange + pull; `MbCanSignal.IgnitionKey` |
| **Android 9** — режим ГУ | `readHuSystemMode()` / `getSystemMode()` (type **8** `eMBCAN_SYSTEMMODE`) | **1→standby**, **2→active**, **6→hold_15m** (удержание ГУ после снятия ACC/зажигания, около 15 минут), **7→sleep**; 0, 3, 4, 5, 8 и прочие → null (`HuSystemModeDomain.decode`). `hold_15m` — режим экрана/питания ГУ, не окно дистанционного запуска | — | **Push:** поле `mbCanVehicleAccStatusCallback.onVehicleSystemModeChange` без `registACCListener` (тот метод подписался бы и на BCM) + pull type 8. Подписка JobManager только на `eMBCAN_SYSTEMMODE`. StateFlow `huSystemModeState`. Автоматизации: HU-only `hu_system_mode` |
| **Android 10** — режим ГУ | нет аналога `eMBCAN_SYSTEMMODE` | значение остаётся null. `ADAYO_SYSTEM_STATUS` — другая шкала (initing/fakeshut/normal/…) и в автоматизации не отображается | — | `MbCanSignal.HuSystemMode` на A10 без property; `headUnitUnsupported` |
| **Android 9** — GasPedal | `readGasPedalPercent()` / `MBCanVehicleGaspedStatus` (type **36** `eMBCAN_VEHICLE_GASPED_STATUS`) | `%` 0…100; invalid ≠ 0 или вне диапазона → null (`PedalDomain.decodeGasPedalPercent`) | — | **Push:** тот же OEM gasped listener, что CCS (`registIMBCanVehicleGaspedStatusListener`, один слот) + pull `getMbCanData(36)`. StateFlow `gasPedalPercentState`. Виджет `gasBrakeWidget`. Автоматизации: HU-only `gas_pedal` |
| **Android 10** — GasPedal | VHAL **289414943** `R_0900_EMS_1_GasPedalPosition` + **289414944** `…InvalidData` | **raw 0…255** → `% = raw × 100 / 255`; invalid ≠ 0 → null (`PedalDomain.decodeVhalGasPedalPercent`) | — | continuous + onChange invalid + pull; `MbCanSignal.GasPedal` |
| **Android 9** — BrakePedal | `readBrakePedalPressed()` / `MBCanVehicleBcmStatus.getBrakePedalSts()` (type **21**) | **2** нажата / **1** отпущена; 0 и иное → null (`PedalDomain.decodeBrakePressed`). Не CEM 1-bit и не inverted reverse-gear | — | **Push:** `onVehicleBcmStatusChange` (payload only) + pull. StateFlow `brakePedalPressedState`. Виджет `gasBrakeWidget` (красный текст). Автоматизации: HU-only `brake_pedal` (`on`/`off`) |
| **Android 10** — BrakePedal | VHAL **289412311** `R_0400_CEM_2_BrakePedalSts` | **0** отпущена / **1** нажата (`PedalDomain.decodeVhalBrakePressed`); иное → null | — | onChange + pull; `MbCanSignal.BrakePedal` |
| **Android 9** — WiperSts | `readWiperOperatingMode()` / `MBCanVehicleBcmStatus.getWiperSts()` (type **21**) | TTG: **0** Off / **1** INT / **2** Low / **3** High; иное → null (`WiperStsDomain.decode`). TTG на части комплектаций рисует AUTO вместо INT для raw **1** — у нас raw **1** всегда Intermittent, overlay **1/2/3 черты**. Wash в TTG нет | — | **Push:** `onVehicleBcmStatusChange` (payload only) + pull. StateFlow `wiperOperatingModeState`. Виджет `wiperMaintenanceWidget` (иконка). Автоматизации: HU-only `wiper_sts` (`off`/`int`/`low`/`high`) |
| **Android 10** — WiperSts | VHAL **289412138** `R_0400_CEM_2_WiperSts` | та же шкала 0…3 | — | onChange + pull; `MbCanSignal.WiperSts` (piggyback к виджету обслуживания). Автоматизации: тот же HU-only `wiper_sts` |
| **Android 9** — RainDetected | `readRainDetected()` / `MBCanVehicleBcmStatus.getRainDetectedSts()` (type **21**) | CEM 1-bit: **1** дождь / **0** сухо; иное → null (`RainDetectedDomain.decodeDetected`). Электросхема `S_RAIN=0x1:TRUE`. Штатный CarSettings бит не рисует | — | **Push:** `onVehicleBcmStatusChange` (payload only) + pull. StateFlow `rainDetectedState`. Автоматизации: HU-only `rain_detected` (`on`/`off`) |
| **Android 10** — RainDetected | VHAL **289412139** `R_0400_CEM_2_RainDetected` | то же CEM 1-bit | — | onChange + pull; `MbCanSignal.RainDetected`. Не `RainSensorFailSts` **289412141** |
| **Android 9** — Шторка / люк / стёкла | Шторка: `canGet`/cfg **46** (в BCM нет). Люк: `canGet`/cfg **45** (не BCM `getSunRoof` −1). Стёкла: BCM `getVehicleWindow()` 0…100; **−1** — стекло между остановками 0/20/80/100 (точный процент машина не отдаёт). −1 принимается только после первого чтения 0…100, иначе пропуск кадра выглядел бы как «открыто» | `BodyComfortDomain`: **0/1** закрыто; люк **12** и **102** откинут; **2…11** и **13…100** открыто (статус люка — проценты, не команда 1…11). Стекло **0** закрыто, **1…30** щель, **31…100** и **−1** открыто | запись — см. раздел выше | Один `MbCanSignal.BodyComfort` (`eMBCAN_VEHICLE_BCM_STATUS` + `eMBCAN_CFG_VEHICLE`). **Push:** BCM стёкла; cfg 45/46 люк/шторка; pull. StateFlows `sunshadePositionState` / `sunroofPositionState` / `window*State`. Автоматизации: HU-only `sunshade` / `sunroof` (`0%`…`100%` шаг 10, `tilt` = откинут), `window_*` (`0%` / `20%` / `80%` / `100%`, при −1 значение `open`). Состояние `open` в триггерах и условиях выполняется при −1, 20, 80 и 100 (на A10 — при любом статусном значении стекла, кроме 1: 0/2/3/4); остальные — точное совпадение. Веб-панель и приложение телефона (снимок компаньона 0.10.5, страница окон) читают те же сигналы через внешний API: стекло −1 показывается «Открыто», команды стёкол — `close` / `vent` / `comfort_open` / `open` (на A10 без `comfort_open`), люк — проценты 0/20/50/80/100 и `tilt`, шторка — 0/20/50/80/100 |
| **Android 10** — Шторка / люк / стёкла | VHAL **289412302** `Abat_VentCMDSts`, **289412303** `PSRFCMDSts`, **289412305/308/307/306** `*_WIN_Position` | шторка/люк — та же декодация (проценты 0…100, tilt 12/102); стекло — статус-enum **0…4**, не процент и не команда записи: **1** закрыто (подтверждено в покое), **0/2/3/4** открыто (`BodyComfortDomain.decodeWindowA10Status`; журнал 2026-10-23 — при гонке стёкол значения только 0…4, точная семантика 0/2/3/4 не подтверждена). Автоматизации `window_*` на A10: **`0%`** (статус 1) / **`open`** (0/2/3/4) | запись — см. раздел выше | onChange + pull; тот же `MbCanSignal.BodyComfort`. Автоматизации: те же ключи |
| **Android 9** — TurnSignals (L/R/hazard) | `MBCanVehicleTurnLight` (type **2** `eMBCAN_VEHICLE_TURNLIGHT`) | raw **2** = active (`TurnSignalsDomain.decodeMbCanTurnLightActive`); оба **2** ⇒ hazard (`fromMbCanTurnLightRaw` / stock `AutoMapTransfer`) | — | **Push:** общий `IMBVehicleListener` (`syncImbVehicleListener`) `onVehicleTurnLightChange` + pull. Один `MbCanSignal.TurnSignals` на все три. StateFlow `turnSignalsState` (сырой). **Защёлка:** `UniversalCanRepository.turnSignalsLatchedSide` / `latchedTurnSignalSide()` — L/R, hold 2,5 с после вспышки; L↔R и hazard сбрасывают другую сторону. **DR/mock:** interest вместе с gear в `mock-location-dr-gear`. Matcher и любые другие потребители читают latched, не сырой. geo-debug: `geo-debug-steering` также держит TurnSignals; `turn.side` сырой, `turn.latched` защёлка |
| **Android 10** — TurnSignals (L/R/hazard) | VHAL **289412258** `DirectionIndLeft`, **289412259** `DirectionIndRight`, **289412154** `HazardLightSW` | CEM 1-bit: **1** on / **0** off (`decodeCemBinaryActive`). Для DR — DirectionInd (стабильный stalk), не мигающий `LH/RHTurnlightSts` | — | onChange + pull тем же `MbCanSignal.TurnSignals`; та же защёлка в `UniversalCanRepository` (хвост 2,5 с после снятия стебля) / geo-debug |
| **Android 9** — HighBeam (дальний свет) | `MBCanVehicleBcmStatus.getLightStatus().getHighBeamSts()` (type **21**) / `readHighBeamOn()` | OEM enum (подтверждено на машине): **2** on / **1** off, **0** = off (`HighBeamDomain.decodeOn`; та же шкала CEM-switch, что HDC/ESP/TurnLight); не режим фар LIGHTCONTROL **135**. Моргание 16:29:10 (`162750`) на одну секунду подняло и `nLowBeamSts` в **2**; это то же моргание дальним, не отдельный ближний | — | **Push:** `onVehicleBcmStatusChange` (payload only) + pull. StateFlow `highBeamOnState`. Автоматизации: HU-only `high_beam` (`on`/`off`); виджет `highBeamWidget` (подсветка при включённом дальнем; тап — toggle HMA) |
| **Android 10** — HighBeam (дальний свет) | VHAL **289412252** `R_0404_CEM_2_HighBeamSts` | CEM 1-bit: **1** on / **0** off (`decodeCemBinaryActive`); шкала отличается от A9 BCM | — | onChange + pull; `MbCanSignal.HighBeam`; тот же StateFlow и триггер `high_beam`; виджет `highBeamWidget` |
| **Android 9** — Radar sensor | `MBCanRadarSensor` (type **7** `eMBCAN_RADARSENSOR`) | Журналы `tbox_app_log_20261010_115553` и `162750`, `RadarSensorDomain`: `nRadarWorkSts` **0** выкл / **1** вкл (следует за cfg **218**: запись 2 → work 1, запись 1 → work 0, около 1 с). `nRadarDetectSts` **0** нет объекта / **1 и 2** объект (коды не различаются). `nAudibleBeepRate` **0** тишина / **>0** звук (1…4 не ранжируются по дистанции). Нет цели: передние LHF/RHF/LHMF/RHMF raw **175**, задние и задние средние LHR/RHR/LHMR/RHMR raw **335**. Боковые LHSF/LHSR/RHSF/RHSR — отдельная шкала (1, 2, 20…24), sentinel 175/335 к ним не применяется. Переключатель PAS — cfg **218**, шкала 1/2 без изменений | — | **Push** deep-diag: `registRadarSensorListener` подписывает type 7, поля в `CANDIAG_MBCAN`. Дискретный coalesce 1 с. Декодер есть, виджета нет |
| **Android 9** — DRL | BCM `stLightSts.nDRLSts` / `readDrlOn()` | `BcmLightStatusDomain.decodeDrlOn`: **2** горят / **1** погашены. Подтверждено на ходу (**2**), при открытом багажнике (**1**, 16:29:51 и 16:30:31) и кнопкой аварийки в `tbox_app_log_20261011_132614` (**1** с 13:26:54, обратно **2** в 13:27:04). Передняя ПТФ, задняя ПТФ и габариты за сессии остались **1**, пользователь их не включал — шкала on для них не зафиксирована | — | **Push:** `onVehicleBcmStatusChange` + pull. StateFlow `drlOnState`. Автоматизации и API: HU-only `drl` (`on`/`off`). Виджета нет |
| **Android 10** — DRL | VHAL **289412249** `R_0404_CEM_2_DRLSts` | CEM 1-bit: **1** on / **0** off (`decodeCemBinaryActive`). Шкала **не подтверждена на этой машине**: журналы ДХО сняты на A9, где **2** on / **1** off | — | onChange + pull; `MbCanSignal.Drl`; тот же StateFlow и сигнал `drl` |
| **Android 9** — Аварийка | BCM `nTurnSts` + `nDirectionLightSts` / `readHazardActive()` | `decodeHazardActive`: **3+1** включена на всё время вспышки (кнопка и открытый багажник). Журнал `132614`: кнопка 13:26:56 дала **3+1** уже в 13:26:54 и держала пару до **0+0** в 13:27:04. **0+0**, **2+2** и **1+1** — выключена, чтобы поворот не читался как аварийка. Иная пара — неизвестно. `decodeTrunkOpenHazard` по-прежнему называет только **3+1** / **0+0** (остальное null). Объект поворотников в окне кнопки мигает L/R **2↔1** и для сигнала не используется. `nHazardLightSts` оставался **0**. `nLaserLightSts` **1→2** на стоянку с багажником и обратно в **1** при начале движения; лампа не названа | — | **Push:** `onVehicleBcmStatusChange` + pull. StateFlow `hazardActiveState`. Автоматизации и API: HU-only `hazard` (`on`/`off`). Виджета нет |
| **Android 10** — Аварийка | VHAL **289412154** `R_0400_CEM_1_HazardLightSW` | CEM 1-bit: **1** on / **0** off (`decodeCemBinaryActive`). Тот же id, что у `TurnSignals.hazardActive`; отдельный StateFlow не зависит от интереса поворотников и не мигает | — | onChange + pull; `MbCanSignal.Hazard`; сигнал `hazard` |
| **Android 9** — RCTA | `MBCanRctaAlarm` type **11** `eMBCAN_RCTA_ALARM` | `RctaAlarmDomain`: `nLeftSts` / `nRightSts` **1** нет предупреждения / **2** предупреждение. Подтверждено справа в заднем ходе 16:28:31 (`162750`). Слева в том же манёвре тоже было **2** около двух секунд. `nRCWWarning` во время предупреждения оставался **0** | — | Deep push. Виджета нет |
| **Android 9** — Беспроводная зарядка | `MBCanWpcStatus` type **14** `eMBCAN_WPC_STATUS` | `WpcStatusDomain`: на площадке лежал телефон без беспроводной зарядки. `nWPC_PhoneDetection_Status` **0** — такого телефона нет. `nChargSts` **9** — это не заряд (`fWPC_Electricity` 0). **1** в том же окне не расшифрован: телефон на площадке лежал и тогда | — | Deep push. Виджета нет |
| **Android 9** — EPB / ручник | ICM `MBVehicleIcmAlarmInfo.getnICM_7_InfoDisplay()` (type **49** `eMBCAN_ICM_ALARM_INFO`) — основной источник; BCM `getEPBParkLampSts()` (type **21**) — запасной | **OEM (EWD 2023-12-26):** модуль ESP&EPB, пины EPB SW (SW1/3/4/6 + индикатор), моторы EPB RL/RR, fuse **EF44**; Monitor читает лампу/событие ICM/BCM, не пины SW ([Яндекс.Диск](https://disk.yandex.ru/d/mpA0-OSqzuCLIg), [топология](VEHICLE_CAN_TOPOLOGY_DASHING_RU.md), DTC C18xx EPB — [OEM_DTC_DASHING_RU.md](OEM_DTC_DASHING_RU.md)). `EpbParkLampDomain.decodeIcmInfoDisplayApplied` — **события, не уровень**: **40** — событие «затянут» (latch on), **39** — событие «снятие» (latch off). Журнал `tbox_app_log_20261201_222635`: 40 держится ~4 с (22:40:07→11, 22:40:33→38) и сменяется на **0**, хотя ручник остаётся затянутым (подтверждено пользователем: лампа на приборке горит постоянно); 39 аналогично (22:29:34→39, 22:40:22→27). Поэтому **0** и иные значения (**11**, **22**, **42** — другие лампы) → null, StateFlow держит latch. BCM-поле `getEPBParkLampSts` на этой машине **всегда 0** даже при затянутом ручнике: `decodeOn` (2 on / 0,1 off) используется только пока ICM-события ещё не было (`icmEpbLampSeen`); после первого ICM-события BCM-push игнорируется, а pull при кэше 0 сохраняет latch | — | **Push:** `IMbCanICMAlarmInfoCallback.onAlarmInfo` — постоянный прокси `syncIcmAlarmInfoListener` (production + deep mirror), тип 49 подписан в `MbCanSignal.EpbParkLamp`; pull `readIcmEpbApplied()` → fallback `readEpbParkLampOn()` (только до первого ICM-события). StateFlow `epbParkLampOnState`. Автоматизации/API: HU-only `epb_park_lamp`; виджет `epbParkLampWidget` (Danger/красный; тап — no-op). В TBox-потоке — `0x393` b0 как **битовая маска** (`CanFramesProcess`, `TboxBodyStatus.icmInfoDisplay` / `epbApplied`): бит `0x10` — **уровень** «затянут» (стоит всё время, пока ручник затянут: 178 / 14 / 245 кадров подряд в журнале), бит `0x20` — однокадровый флаг «снятие» (`22`), после него `00`; `0x4F0` b0 `28`/`27` — процесс актуатора на 3–4 с. В отличие от TBox-кадра, mbcan-значение 40/39 — именно событие (4 с), поэтому там нужен latch, а в TBox-декоде latch только страхует кадры без обоих битов |
| **Android 10** — EPB park lamp (прокси) | VHAL **289414965** `R_0900_ICM_7_EPBWarningLampSts` | Best-effort прокси лампы EPB; декод как CEM 1-bit **1** on / **0** off (`decodeCemBinaryActive`). **Не подтверждено на машине**, что это тот же сигнал, что A9 park lamp | — | onChange + pull; `MbCanSignal.EpbParkLamp` |
| **Android 9** — Engine oil pressure warning | `MBCanVehicleIcmDriverInfo.getICM_EngineOil()` (type **44** `eMBCAN_VEHICLE_ICM_DRIVE_INFO`) / `readIcmDriverWarningLamps()` | OEM текст «please turn off engine check oil level» → warning lamp. Предположена CEM 1-bit (TBD): **1** warning / **0** ok (`IcmWarningLampDomain.decodeWarningActive`). Не шкала HighBeam 2=on | — | **Только poll/pull** (OEM settings callback для type 44 пустой). JobManager `eMBCAN_VEHICLE_ICM_DRIVE_INFO`. StateFlow `engineOilPressureWarningState`. Автоматизации: HU-only `engine_oil_pressure` (`on`=warning); виджет `engineOilPressureWidget` (Danger/красный; тап — no-op) |
| **Android 10** — Engine oil pressure warning | VHAL **289414935** `R_0900_ICM_4_Engine_Oil_Pressure` | CEM 1-bit **1** warning / **0** ok (`decodeCemBinaryActive`). **TBD на машине**, если шкала иная | — | onChange + pull; `MbCanSignal.EngineOilPressure` |
| **Android 9** — Brake fluid warning | `MBCanVehicleIcmDriverInfo.getICM_Brakefluid()` (type **44**) / `readIcmDriverWarningLamps()` | OEM текст «please add brake fluid» → warning lamp. CEM 1-bit (TBD): **1** warning / **0** ok (`IcmWarningLampDomain`) | — | **Только poll/pull** (тот же type 44, один read на оба сигнала). StateFlow `brakeFluidWarningState`. Автоматизации: HU-only `brake_fluid`; виджет `brakeFluidWidget` (Danger/красный; тап — no-op) |
| **Android 10** — Brake fluid warning | VHAL **289414936** `R_0900_ICM_4_Brake_Fuel_Level` (OEM typo Fuel=Fluid) | CEM 1-bit **1** warning / **0** ok (`decodeCemBinaryActive`). **TBD на машине** | — | onChange + pull; `MbCanSignal.BrakeFluid` |
| **Android 9** — Gear numbers (текущая) | `MBCanVehicleBcmStatus.getGSM_GearShiftPos()` (type **21**) | Сырое неотрицательное int as-is (`GearNumberDomain.decode`); target на A9 недоступен → null | — | **Push:** BCM + pull. StateFlows `currentGearNumberState` / `targetGearNumberState`. Виджеты `gearBoxCurrentGear` / `gearBoxPreparedGear` с `useMbCanVhal`. Автоматизации: `current_gear` / `target_gear` (bothSources) |
| **Android 10** — Gear numbers | VHAL **289414947** `GSM_GearShiftPos`, **289414953** `EMS_TargetGearPosition` | Сырые int as-is. Байт `gear` кадра MCU `0x8300` — не номер, а режим (см. строку Gear PRND) | — | onChange + pull; `MbCanSignal.GearNumbers` (оба свойства). Target gear доступен только на A10 |
| **Android 9** — FRM DxTarObj | FRM `getFRM_3_DxTarObj` + `getFRM_3_ObjValid` | ObjValid **1 или 2** → dx raw; **0**/иное → null (`FrmDxTarObjDomain`). В журнале всегда `dx=` + `valid=` (единицы dx **не** подтверждены как метры). A9: интересные dx чаще при valid=**2** | — | **Push:** тот же FRM listener, что ACC (`syncFrmDectInfoListener`); interest `FrmTargetDistance` или `AccCruise`. StateFlow `frmDxTarObjState`. Виджет `frmDxTarObj` (только ГУ). Автоматизации: HU-only `frm_dx_tar_obj` |
| **Android 10** — FRM DxTarObj | VHAL **289415681** `R_0B00_FRM_3_DxTarObj`, **289415683** `R_0B00_FRM_3_ObjValid` | то же | — | onChange + pull; `MbCanSignal.FrmTargetDistance` |
| **Android 9** — FRM TimeGapSet_ICM | FRM `getFRM_3_TimeGapSet_ICM` | **0** средняя / **1** дальняя / **2** ближняя / **3** нет иконки. Тот же `accTimeGap`, что и строка настроек | — | **Push:** FRM listener → `AccTimeGap` |
| **Android 9** — Двери open/closed (BCM) | `MBCanVehicleDoor` из BCM `getDoorStatus()` / deep `registCarDorListener` | FL/FR/RL/RR + hood + driverLock (+ trunk/srf). Шкала как багажник: **1** closed / **2** open (**подтверждено логами** FL/FR). **Не** cfg 1/2/13 (автозамки) | — | **Push:** BCM bridge → `telemetry/doors` + StateFlow `bcmDoorsState`; deep — typed door callback + `CANDIAG` object snapshot. **Pull:** `refreshTrunkDoor()` также сидирует `bcmDoorsState` из BCM snapshot. Без UI-виджетов на каждую дверь |
| **Android 9** — Окна (журнал) | BCM `getVehicleWindow()` | Байты 0…100 (как BodyComfort) | — | Помимо StateFlow: `telemetry/windows` в journal (не только cfg 55–58 echo) |
| **Android 9** — Ремень | `MBCanSeatBeltWarning` type **15** | `driverWarn` / `passengerWarn` raw. OEM push Runnable **пустой** → только poll | — | Deep: poll `getMbCanData` ~2 с → `telemetry/seat_belt` + `CANDIAG` object. Без виджета |
| **Android 10** — Двери ajar / капот | VHAL CEM_2 **289412271/270/266/267/269** (+ CEM_1/lock в deep experimental) | **Код предполагает** CEM 1-bit via `decodeCemBinaryActive` / `decodeAjarOpenVhalCem`: **1** open / **0** closed (как TurnSignals/HighBeam CEM). Raw≠0/1 → null. **Live A10 ajar values в доступных журналах не подтверждены** (только subscribe) — при иной шкале (напр. 1/2 как BCM) автоматизации `door_*` на A10 будут неверны | — | Deep catalog + production: interest `TrunkDoor` подписывает CEM_2; onChange `publishVhalDoorAjar` → `vhalDoorAjarRaw` + DEBUG `telemetry/doors`; **pull** `refresh TrunkDoor` сидирует FL/FR/RL/RR (+hood) |
| **Android 10** — Ремень | VHAL ICM_1 **289414928/927** (+ ICM_2/ABM в deep) | Raw as-is → `vhalSeatBeltRaw` | — | Deep catalog + production: interest `BrakeFluid` также подписывает ICM_1 belt; `applyPush` → DEBUG `telemetry/seat_belt` |
| **Android 9** — Fuel level % | `readVehicleFuelLevelPercent()` / `getFuelLevel()` | **0…100**; иначе null | — | push `onCanVehicleFuelLevel` + pull |
| **Android 10** — Fuel level % | VHAL **289414929** `R_0900_ICM_1_FuelLevel` | int **0…100** | — | onChange + pull |
| **Android 9** — Total odometer | `readTotalOdometerKm()` / `getOdometer()` | float km → UInt | — | push `onVehicleTotalOdoMeterChange` + pull |
| **Android 10** — Total odometer | VHAL **289414930** `R_0900_ICM_1_TotalOdometer_Km` | int km as-is | — | onChange + pull |
| **Android 9** — Wheel pulse counters | `MBCanVehicleWheel` / `eMBCAN_VEHICLE_WHEEL` (4); LHF/RHF/LHR/RHR | int, **wrap 13 бит** (0…8191); `WheelPulseOdometer.COUNTER_BITS` | — | **Push:** `IMBVehicleListener.onPull` (`syncImbVehicleListener` + interest `WheelPulse`) + pull; `WheelPulseOdometer` |
| **Android 10** — Wheel pulse counters | VHAL **289412182/179/175/177** `R_0400_ESP_5_*PulseCounter` LHF/RHF/LHR/RHR | int, **wrap 13 бит** (тот же ESP_5) | — | onChange + pull (`MbCanSignal.WheelPulse`); `WheelPulseOdometer` |
| **Android 9** — Outside temp | `readOutsideTemperatureC()` / `getExternalTemperatureRaw()` | raw byte **°C**; **87** = invalid (`OutsideTemperatureDomain.decodeMbCanCelsiusRaw`) | — | **Push:** `onCanVehicleExternalTemp` (ветка в `MBCanEngine` ранее была пустой) + pull |
| **Android 10** — Outside temp | VHAL **289412223** `R_0400_CEM_IPM_3_ExternalTemperatureRaw` | **°C = (raw & 0xFF) × 0.5 − 40** (`decodeVhalRaw`); вне [−40; 87) → null. То же кодирование, что TBox CAN `0x535` | — | onChange + pull |
| **Android 9** — TPMS (P/T ×4) | `MBCanVehicleTires` / `eMBCAN_VEHICLE_TIRE` (34); `vstTire[0..3]` LF/RF/LR/RR | **OEM:** в EWD почти нет электрики TPMS (только аббревиатура); `X-1 шасси` — давление/обод при шиномонтаже, не жгут к ГУ. Данные на Monitor — через mbCAN/CEM. `fPressure` bar (**−1** = invalid); `nTemperature` °C (**−100** = invalid) → `TirePressureDomain` | — | **Push:** `onCanVehicleTires` + pull; виджеты с «Работа через CAN». **Давление:** null-debounce + disk persist в **отдельные** HU-ключи (`wheel*_pressure_last_hu`) |
| **Android 10** — TPMS pressure | VHAL **289411849–852** `R_0300_CEM_5_*TyrePressure` FL/FR/RL/RR | **бар = raw × 0.0275**; ≤0 или >3.5 → null (stock UI) | — | onChange + pull; тот же null-debounce / HU persist |
| **Android 10** — TPMS temperature | VHAL **289411853–856** `R_0300_CEM_5_*TyreTemperature` | **°C = raw − 60**; raw ≤0 или ≥150 → null | — | onChange + pull (без disk persist) |
| **Android 9** — Instant fuel | `MBCanVehicleEngine.getFuelRollingCounter` (type 22) | **л/100км = raw / 10**; ≤0 → null (`MBOilWearView`) | — | push только из поля engine-callback (без re-read `getMbCanData`); иначе pull; виджеты с `useMbCanVhal` |
| **Android 10** — Instant fuel | VHAL **289414918** `R_0900_ICM_6_FuelRollingCounter` | **л/100км = raw × 0.1** (`convertOilInteger`) | — | onChange + pull |
| **Android 9** — Average fuel | `MBCanVehicleIcmInfo.getICM_4_AverageFuelConsume` (type **42** `eMBCAN_VEHICLE_ICM_INFO`) | float **л/100км as-is**; ≤0 → null (`AverageFuelConsumptionDomain`) | — | pull; виджет `averageFuelConsumption` при источнике mbCAN/VHAL |
| **Android 10** — Average fuel | VHAL **289414933** `R_0900_ICM_4_AverageFuelConsume` | **л/100км = raw × 0.1** (как instant fuel); ≤0 → null | — | onChange + pull |
| **Android 9** — Maintenance tips | `IcmTripInfo.getICM_6_Maintenance_tips` (type 48) | км as-is; &lt;0 → null (`MBMaintenanceView`) | — | pull |
| **Android 10** — Maintenance tips | VHAL **289414920** `R_0900_ICM_6_Maintenance_tips` | км as-is; &lt;0 → null | — | onChange + pull |
| **Android 9** — Distance to empty | `MBCanVehicleFuelLevel.getDistenceToEmpty` (type 12) | float км as-is; ≤0 → null (`MBVehicleFuelLevelView`) | — | push с fuel level + pull |
| **Android 10** — Distance to empty | VHAL **289414938** `R_0900_ICM_4_DistenceToEmpty_Km` | int км as-is; ≤0 → null | — | onChange + pull |
| **Android 9** — PM2.5 density | `MBCanPM25` Indensity/outdensity (type 28) | as-is; вне 1…65534 → null (`MBPM25View`) | — | pull |
| **Android 10** — PM2.5 density | VHAL **289412224** / **289412226** Indensity/Outdensity | as-is; вне 1…65534 → null (HVAC) | — | onChange + pull |
| **Android 9** — Steering angle | `MBCanVehicleSteeringAngle` (type 3) | float ° / °/с as-is | — | **Push:** `IMBVehicleListener.onSteeringWheel` → `scheduleSteeringAnglePush` + pull `getMbCanData(3)`; interest держит `eMBCAN_VEHICLE_STEERING_ANGLE` через `MbCanJobManager` (после reapply — `ensureOemSubscriptions`, иначе subscribe мог «застрять» deferred и push молчал ≈30 с poll). geo-debug: `geo-debug-steering`; mock DR: `mock-location-dr-steering` |
| **Android 10** — Steering angle | VHAL **557845548** `MCU_REPLY_STEERING_WHEEL_ANGLE` | **° = raw as-is** (`SteeringAngleDomain.decodeMcuReplyDeg`); °/с нет | — | onChange (continuous) + pull; `steerSpeed` на A10 всегда null; те же interest id, что на A9 |
| **Android 9** — Lateral acceleration (YAS) | `MBCanVehicleSpeed.getfLateraAccaleleration()` (type **1** `eMBCAN_VEHICLE_SPEED`) | float **g** (±2 g; на шине не м/с²: по журналам 10.10.2026 `fYAS_2_LongitudinalAcceleration` ≈ (dv/dt)/9.81) → м/с² ×9.80665 (`LateralAccelerationDomain.decodeMbCanFloat`) | — | **Push:** `onCanVehicleSpeed` + pull `readLateralAccelerationMps2()`; `MbCanSignal.LateralAcceleration` (`WheelHeadingIntegrator`, geo-debug) |
| **Android 10** — Lateral acceleration (YAS) | VHAL **289414960** `R_0900_YAS_1_LateraAccaleleration` | **g** → м/с² ×9.80665 (`LateralAccelerationDomain.decodeVhalRaw`: float в g при \|v\| ≤ 2 или raw CAN int 100..4000 → `raw / 1000 − 2` g; 0xFFFF и прочее — null). TBox cycle (`CycleDataRepository.lateralAcceleration`) — тот же сигнал в g | — | onChange + pull (`MbCanSignal.LateralAcceleration`); `WheelHeadingIntegrator`, geo-debug |
| **Android 10** — Напряжение бортовой сети | MCU dev-status **`0x8305`** (`HuMcuBoardVoltage`, JNI `libmcucommproxy_jni`, functionId 3) | В колбэке uint16 **LE** (на проводе в журнале `fgemcucomm` тот же short BE), **В = raw / 10**; 0, `0xFFFF` и вне 6…18 В → null. В VHAL вольт нет. Виджет без флага: TBox, иначе это значение. `useMbCanVhal` или «Не подключаться к TBox» — только ГУ. Android 9: см. ниже, в виджет не подключено | — | callback, пока на экране виджет напряжения или автоматизация/API просит источник ГУ. **Release:** пакет `com.adayo.mcucommproxy` (в т.ч. `DevStatusMcuCallback`) должен быть в `-keep` ProGuard — иначе R8 ломает JNI `mcuCommCallback` и процесс падает на главном/плавающих панелях с плиткой напряжения |

### Напряжение бортовой сети

Проверено 7.11.2026 на A10 `192.168.1.7:5555`, MCU `HMA214A-V03.00.23-251015`. Журнал `/sdcard/AdayoLog/logcat/128_004.log`.

**A10.** Вольты не являются свойством VHAL. `MCU_REPLY_BATTERY_STATUS` (`0x21400C23`) — целый статус. `R_0400_CEM_UnderVoltageSts` — 1 бит предупреждения, `R_0400_FRAG_VoltageSt` — 2 бита. Константы диагностического APK `PERF_BCM_BAT_VOLTAGE`, `VEHICLE_CAN_TO_IVI_BAT_VOLTAGE`, `VEHICLE_CAN_TO_IVI_INPUT_VOLTAGE` на этом HAL не зарегистрированы.

Измерение сидит в периодическом ответе MCU **dev-status `0x8305`** (раз в секунду, functionId 3 = `PROTOCOL_CMD_DEV_STATUS`). Разбор: `BoardVoltageCodec`. Живой кадр на стоянке с выключенным ACC: в журнале `fgemcucomm` `830500760076` (short big-endian `0x0076`). В JNI-колбэк `McuProtocolLibDevStatus::mcuBattValue` отдаёт этот short уже в порядке хоста: `830576000076`, little-endian 118 → **11.8 В**. Чтение байтов 2–3 как big-endian даёт 3020.8 В и отбрасывается фильтром 6…18 В. Явного деления в прошивке нет; шаг 0.1 В — единственный масштаб, при котором число попадает в диапазон 12 В. Класс `McuCommMsg0x8305.battValue` — этот short.

Рядом по UART, не вольты:

| Кадр | Что наблюдалось |
|---|---|
| `0x8300` | Статус питания, JNI-колбэк 17 байт. Байт 6 — поле `McuCommMsg0x8300.gear`, это **режим КПП**, не номер передачи: **8 = R, 9 = P, 10 = N, 11 = D**. В плитки и автоматизации не подключён. Режим КПП в приложении по-прежнему VHAL `GEAR_SELECTION` (маска 1 N / 2 R / 4 P / 8 D), номер текущей передачи — `GSM_GearShiftPos`. |
| `0x8B20` | Байт `batteryVoltage` в снимке питания. В диагностике кладётся в `PowerStatus` как есть. В этом журнале периодического `0x8B20` не было. |
| `0x8302` | Гироскоп и INS (`MCU_SEND_INS_*` в HAL есть). За сессию кадров не было. |
| `0x8504` | Сопротивление и объём датчика топлива. В эфире только неизменный `8506020000`. |
| `0x8900` | Счётчик, хвост `06000B020B` постоянный. |
| `0x8B30` | Heartbeat. |
| `0x8401` | Часы ГУ, в дампе залипли на `2021-01-01`. |

В VHAL есть, в приложении ещё не разобраны как телеметрия: `R_0900_BCM_13_EBS_SOC` (8 бит), `R_0900_YAS_2_LongitudinalAcceleration` (16 бит), `R_0900_ICM_1_DisplayVehicleSpeed` и `R_0900_ICM_4_AverageVehicleSpeed` (по 13 бит), `R_0900_ICM_7_Average_fuel_consumption2` (8 бит). Штатные `ENGINE_OIL_TEMP` / `ENGINE_RPM` / `ENGINE_COOLANT_TEMP` в списке свойств есть, `receive.json` их не кормит.

**A9.** Кадра `0x8305` и библиотеки `libmcucommproxy_jni` нет: UART другой (`mb_can_service`). Ближайший объект — mbCAN тип **39** `eMBCAN_VEHICLE_EBS_SOC`, класс `MBCanVehicleEbsSoc`:

| Поле | Смысл в штатном коде |
|---|---|
| `nEbs_Soc` | Байт. Виджет `MBEbsSocView` рисует его как процент 0…100. Это заряд, не вольты. |
| `fBMS_BattVoltDisp` | float, уже после масштаба mbCAN. Имя — напряжение BMS на дисплее (на PHEV это тяговая батарея). На бензиновом Dashing как 12 В не проверялось. |
| `fBMS_BattCurrDisp` | float, ток того же дисплея. Тоже не проверялся. |

`SET_UnderVoltage` на A9 — только тумблер предупреждения, не измерение. Единственный подтверждённый путь вольт бортовой сети на A9 — TBox: байт кадра `0x430` / 10 и три напряжения CRT `ansCRTPowVol` (`raw / 1000`).

Поездки/заправки читают `TripTelemetryRepository` (смесь HU+TBox); `CanDataRepository` — только TBox. Приоритет HU для RPM/speed/odo/fuel/outside; ОЖ: на **Android 9** только TBox; на **Android 10** — TBox first, HU если TBox stale. Масло КПП — только TBox (в CDR). Смешивание с окном **45 с**; учёт в `BackgroundService` через `accounting*` держит кэш, пока жив путь (TBox UDP или HU collectors), и даёт `null` только при потере обоих путей. CDR не очищается. TPMS / instant fuel / DTE / maintenance / PM2.5 / steering / **PRND (`gearBoxMode`)** через CAN — только виджеты с `useMbCanVhal` (не поездки). Виджет **средний расход** (`averageFuelConsumption`) читает HU ICM_4, когда в «Дополнительно» выбран источник mbCAN/VHAL (не флаг `useMbCanVhal`); иначе — средняя по текущей или суточной поездке (`fuel_used * 100 / distance`). Давления TBox и HU **не смешиваются** на диске (`wheel*_pressure_last` vs `wheel*_pressure_last_hu`).

---

## Система

| Платформа + наименование | Параметр чтения | Параметр записи | Сырые значения записи | Push / Pull |
|--------------------------|-----------------|-----------------|----------------------|-------------|
| **Android 9** — Перезагрузка ГУ | — | **74** `eSYSTEM_REBOOT` (fallback) | **1** (`SYSTEM_REBOOT_VALUE`) | Сначала rootsvc `power.reboot` (`svc power reboot`); mbCAN — если rootsvc недоступен. Перед командой — `backupAll` + reboot-flush marker + fsync + пауза/`sync` (`adb/HuReboot`); boot heal из `.bak` при silent rollback. Без pull |
| **Android 10** — Перезагрузка ГУ | — | — (не VHAL) | — | localhost ADB: `su 0 svc power reboot` (`adb/HuReboot` → `HuRebootAdb`); перед командой — `backupAll` + reboot-flush marker + fsync + пауза/`sync`. См. [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) |

---

## Сводка VHAL id (explicit map)

Полный список verified write/read пар — в `FirmwareVehicleJsonMapper.kt` (`explicitWriteIdMap`, `explicitReadIdMap`).  
Если property нет в explicit map, Android 10 использует **identity fallback** по `send.json` / `receive.json` на ГУ.

Ключевые SLA/VHAL константы:

| Роль | VHAL id | CAN-имя |
|------|---------|---------|
| Знак (read) | 289415711 | `R_0B00_FCM_2_SLASpdlimit` |
| SLA status (read) | 289415709 | `R_0B00_FCM_2_SLAOnOffsts` |
| SLA state (read) | 289415708 | `R_0B00_FCM_2_SLAState` (0 off, 1–3 active, 4 fault) |
| SLA request (write) | 289415947 | `T_0B01_IHU_8_SLAOnOffReq` |

---

## Пользовательские автоматизации

`AutomationCanCatalog` публикует для автоматизаций проверенное подмножество
`MbCanCommandRegistry` / `MbCanAudioCommandRegistry`. Новых property id, raw encode или
отдельного backend path нет: executor всегда вызывает `UniversalCanRepository.execute`.

Фильтр безопасности:

- `SetAnyInt` не публикуется;
- `SYSTEM_REBOOT`, сырые MFS cruise pulses (210/212/213/214) и raw speed-limiter 253/254 не
  публикуются; управление круизом ACC/CCS — Builtin `cruise_*` → `AccCruiseController`
  (как виджеты; режим только ACC или CCS);
- `TRUNK_PLG_CONTROL` публикуется только как `MbCanCommand.TrunkPulse(1|2)`, без отдельной
  программной проверки скорости или PRND (как у виджета багажника);
- допустимые set-значения берутся непосредственно из `SetExact` / `SetRange` /
  `ToggleBinary` / `SetWindowPosition`, поэтому вручную изменённый JSON не обходит
  policy registry. Стёкла: A9 **0 / 20 / 80 / 100**, A10 **1/2/3**; шторка **1…11**; люк **1…11** и **12**;
  атмосферная подсветка — CFG **26** режим (`0` подсветка / `1` выкл / `2` принудительный),
  CFG **27** яркость (экран **1…8**; A9 raw = уровень, A10 raw = уровень−1), CFG **28** цвет **1…8**.

Триггеры автоматизаций регистрируют отдельный interest sourceId `user-automations` только
для реально используемых `MbCanSignal`. Источник каждого условия/триггера выбирается явно:
TBox либо текущий backend ГУ (mbCAN/VHAL); автоматического fallback между ними нет.

Подробнее: [AUTOMATIONS_RU.md](AUTOMATIONS_RU.md).

---

## Примечания

1. **mbCAN id** в таблицах — это `MbCanKnownVehiclePropertyId.*` (legacy `MBVehicleProperty`).
2. **Декодеры** намеренно различаются между A9 и A10 там, где stock-приложения используют разную семантику (SLA, SYNC, trunk, VHAL binary read).
3. Параметры из `MbCanCatalog.controls`, не подключённые к отдельному `MbCanSignal`
   (PM2.5 toggle, UV lamp, sterilize, brake feel и т.д.), в основных таблицах не перечислены.
   Они могут записываться из Car Settings/автоматизаций через registry, но не доступны как
   signal-триггеры без отдельного read/decode flow.
4. При изменении decode/write логики обновляйте этот файл вместе с доменными тестами (`*DomainTest`, `MbCanSignalStateEngine`).
