# MCU V097 — encode (CanTx / IlPutTx): все поля

Источник: `IVI_Chery_JX65-Intel_S32K144_20240904_V097.21.009.elf`.
Соглашения: [README.md](README.md).

Раскладка байт/бит — DWARF `_c_<имя>_msgTypeTag` TX-буфера.
Функции `IlPutTx*` — API прошивки, которое пишет эти поля в буфер перед отправкой.

## Оглавление по CAN ID

| CAN ID | DLC | Сообщение | Полей |
|---|---:|---|---:|
| `0x321` | 6 | `IHU_MFS_2` | 13 |
| `0x385` | 8 | `IHU_19` | 13 |
| `0x40B` | 8 | `TIHU_IHU_23` | 11 |
| `0x422` | 8 | `IHU_21` | 20 |
| `0x42D` | 8 | `IHU_20` | 17 |
| `0x453` | 8 | `IHU_7` | 14 |
| `0x515` | 8 | `IHU_1` | 28 |
| `0x516` | 8 | `IHU_2` | 15 |
| `0x517` | 8 | `IHU_3` | 20 |
| `0x51D` | 8 | `IHU_8` | 26 |
| `0x52A` | 8 | `IHU_RBCM` | 11 |
| `0x52B` | 8 | `IHU_12` | 9 |
| `0x52D` | 8 | `IHU_4` | 9 |
| `0x52F` | 8 | `IHU_5` | 25 |
| `0x537` | 8 | `IHU_9` | 17 |
| `0x540` | 8 | `IHU_6` | 21 |
| `0x56D` | 8 | `IHU_WCM_Reserved` | 8 |
| `0x577` | 8 | `IHU_17` | 9 |
| `0x578` | 8 | `IHU_14` | 14 |
| `0x579` | 8 | `IHU_13` | 28 |
| `0x57D` | 8 | `IHU_Set_HUD` | 15 |
| `0x57F` | 8 | `IHU_15` | 21 |
| `0x59A` | 8 | `IHU_DMS_1` | 15 |
| `0x5C8` | 8 | `TIHU_IHU_20` | 10 |
| `0x618` | 8 | `NWM_IHU` | 16 |
| `0x75A` | 8 | `Diag_IHU_RES_1` | 9 |

---

## `0x321` — `IHU_MFS_2`

- DLC (CanTxDLC): **6**
- Буфер: `IHU_MFS_2` @ `0x20005C00`
- DWARF: `_c_IHU_MFS_2_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_MFS_2_CRC` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused0` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `ALIVE_MFS_2` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `unused1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `MFS_Cruise_Control` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `MFS_Seepd_limit` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `MFS_Cancel` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `MFS_RESPlus` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `MFS_SETMinus` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `Reserved_MFS_Shift_up` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `Reserved_MFS_Shift_down` | байт 4, биты 4…5 | 2 | `d[4][4:5]` |
| `MFS_Time_Gap` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `unused2` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_MFS_2_CRC` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused0` | — (паддинг DWARF) |
| `ALIVE_MFS_2` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `MFS_Cruise_Control` | `IlPutTxMFS_Cruise_Control` |
| `MFS_Seepd_limit` | `IlPutTxMFS_Seepd_limit` |
| `MFS_Cancel` | `IlPutTxMFS_Cancel` |
| `MFS_RESPlus` | `IlPutTxMFS_RESPlus` |
| `MFS_SETMinus` | `IlPutTxMFS_SETMinus` |
| `Reserved_MFS_Shift_up` | `IlPutTxReserved_MFS_Shift_up` |
| `Reserved_MFS_Shift_down` | `IlPutTxReserved_MFS_Shift_down` |
| `MFS_Time_Gap` | `IlPutTxMFS_Time_Gap` |
| `unused2` | — (паддинг DWARF) |

## `0x385` — `IHU_19`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_19` @ `0x20005DA8`
- DWARF: `_c_IHU_19_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…5 | 6 | `d[0][0:5]` |
| `ISS_Switch` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `unused1` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `CTP_PowerModeSet` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused2` | байт 1, биты 2…7 | 6 | `d[1][2:7]` |
| `unused3` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused4` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `Set_HundECAverHisClearSts` | байт 3, бит 4 | 1 | `d[3][4:4]` |
| `unused5` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |
| `unused6` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused7` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused8` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused9` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `unused0` | — (паддинг DWARF) |
| `ISS_Switch` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `CTP_PowerModeSet` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `Set_HundECAverHisClearSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |
| `unused7` | — (паддинг DWARF) |
| `unused8` | — (паддинг DWARF) |
| `unused9` | — (паддинг DWARF) |

## `0x40B` — `TIHU_IHU_23`

- DLC (CanTxDLC): **8**
- Буфер: `TIHU_IHU_23` @ `0x20005E48`
- DWARF: `_c_TIHU_IHU_23_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_OTAHvReq` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `IHU_OTASts` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_10_MessageCounter` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `unused6` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `IHU_10_CRC` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `unused0` | — (паддинг DWARF) |
| `IHU_OTAHvReq` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_OTASts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `IHU_10_MessageCounter` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused6` | — (паддинг DWARF) |
| `IHU_10_CRC` | — (нет одноимённого `IlPutTx*` в ELF) |

## `0x422` — `IHU_21`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_21` @ `0x20005D80`
- DWARF: `_c_IHU_21_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_FatigueDriving` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `IHU_UnlockAnimation` | байт 0, биты 5…7 | 3 | `d[0][5:7]` |
| `IHU_LockAnimation` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `IHU_SET_ICMBrightnessMode` | байт 1, бит 3 | 1 | `d[1][3:3]` |
| `IHU_ICMBrightnessManualAdj` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `IHU_SmartSceneMode` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `unused1` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `IHU_21_OverspeedAlarm_Set` | байт 3, биты 0…4 | 5 | `d[3][0:4]` |
| `IHU_21_FatigueDrivingReminder_Set` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |
| `IHU_21MessageCounter_1` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `IHU_21AssociatedNavigationModeSwitch` | байт 4, бит 1 | 1 | `d[4][1:1]` |
| `IHU_21NavigationalTurnType` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `IHU_21_Random_showLamp_SW` | байт 4, биты 4…5 | 2 | `d[4][4:5]` |
| `unused2` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `IHU_21VoiceWake` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `IHU_21VoiceBroadcast` | байт 5, бит 2 | 1 | `d[5][2:2]` |
| `IHU_21MessageCounter_0` | байт 5, биты 3…7 | 5 | `d[5][3:7]` |
| `unused3` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused4` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `unused0` | — (паддинг DWARF) |
| `IHU_FatigueDriving` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_UnlockAnimation` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_LockAnimation` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_SET_ICMBrightnessMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_ICMBrightnessManualAdj` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_SmartSceneMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `IHU_21_OverspeedAlarm_Set` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21_FatigueDrivingReminder_Set` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21MessageCounter_1` | `IlPutTxIHU_21MessageCounter` |
| `IHU_21AssociatedNavigationModeSwitch` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21NavigationalTurnType` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21_Random_showLamp_SW` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused2` | — (паддинг DWARF) |
| `IHU_21VoiceWake` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21VoiceBroadcast` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_21MessageCounter_0` | `IlPutTxIHU_21MessageCounter` |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |

## `0x42D` — `IHU_20`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_20` @ `0x20005E50`
- DWARF: `_c_IHU_20_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_SetSocManage` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `IHU_SetSOC` | байт 0, биты 3…5 | 3 | `d[0][3:5]` |
| `IHU_StopChargeSW` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `unused0` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `IHU_ChargeModeSet` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_17_SetChrgnFctMem` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `unused1` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `Set_AVASFuntion` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `IHU_TimeToStartChargeMinuteSet_1` | байт 2, биты 0…2 | 3 | `d[2][0:2]` |
| `IHU_TimeToStartChargeHourSet` | байт 2, биты 3…7 | 5 | `d[2][3:7]` |
| `IHU_ChargeTimeHourSet` | байт 3, биты 0…4 | 5 | `d[3][0:4]` |
| `IHU_TimeToStartChargeMinuteSet_0` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |
| `IHU_TimeToStopChargeMinuteSet` | байт 4, биты 0…5 | 6 | `d[4][0:5]` |
| `unused2` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `unused3` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused4` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused5` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_SetSocManage` | `IlPutTxIHU_SetSocManage` |
| `IHU_SetSOC` | `IlPutTxIHU_SetSOC` |
| `IHU_StopChargeSW` | `IlPutTxIHU_StopChargeSW` |
| `unused0` | — (паддинг DWARF) |
| `IHU_ChargeModeSet` | `IlPutTxIHU_ChargeModeSet` |
| `IHU_17_SetChrgnFctMem` | `IlPutTxIHU_17_SetChrgnFctMem` |
| `unused1` | — (паддинг DWARF) |
| `Set_AVASFuntion` | `IlPutTxSet_AVASFuntion` |
| `IHU_TimeToStartChargeMinuteSet_1` | `IlPutTxIHU_TimeToStartChargeMinuteSet` |
| `IHU_TimeToStartChargeHourSet` | `IlPutTxIHU_TimeToStartChargeHourSet` |
| `IHU_ChargeTimeHourSet` | `IlPutTxIHU_ChargeTimeHourSet` |
| `IHU_TimeToStartChargeMinuteSet_0` | `IlPutTxIHU_TimeToStartChargeMinuteSet` |
| `IHU_TimeToStopChargeMinuteSet` | `IlPutTxIHU_TimeToStopChargeMinuteSet` |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |

## `0x453` — `IHU_7`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_7` @ `0x20005C34`
- DWARF: `_c_IHU_7_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_7_CurrentTimeHour` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `IHU_7_CurrentTimeMinute` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `IHU_7_CurrentTimeSecond_1` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused0` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `unused1` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `IHU_7_CurrentTimeSecond_0` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `unused2` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_7_CurrentTimeMonth_1` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `IHU_7_CurrentTimeDay` | байт 5, биты 1…5 | 5 | `d[5][1:5]` |
| `unused3` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `IHU_7_CurrentTimeYear_1` | байт 6, биты 0…4 | 5 | `d[6][0:4]` |
| `IHU_7_CurrentTimeMonth_0` | байт 6, биты 5…7 | 3 | `d[6][5:7]` |
| `unused4` | байт 7, биты 0…5 | 6 | `d[7][0:5]` |
| `IHU_7_CurrentTimeYear_0` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_7_CurrentTimeHour` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_7_CurrentTimeMinute` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_7_CurrentTimeSecond_1` | `IlPutTxIHU_7_CurrentTimeSecond` |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |
| `IHU_7_CurrentTimeSecond_0` | `IlPutTxIHU_7_CurrentTimeSecond` |
| `unused2` | — (паддинг DWARF) |
| `IHU_7_CurrentTimeMonth_1` | `IlPutTxIHU_7_CurrentTimeMonth` |
| `IHU_7_CurrentTimeDay` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused3` | — (паддинг DWARF) |
| `IHU_7_CurrentTimeYear_1` | `IlPutTxIHU_7_CurrentTimeYear` |
| `IHU_7_CurrentTimeMonth_0` | `IlPutTxIHU_7_CurrentTimeMonth` |
| `unused4` | — (паддинг DWARF) |
| `IHU_7_CurrentTimeYear_0` | `IlPutTxIHU_7_CurrentTimeYear` |

## `0x515` — `IHU_1`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_1` @ `0x20005CFC`
- DWARF: `_c_IHU_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_1_DVD_SET_Mirror_Fold` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `IHU_1_DVD_SET_FollowMeHome` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `IHU_1_DVD_SET_AidTurningIllumination` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `IHU_1_DVD_SET_HazardLampForUrgencyBrake` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `IHU_1_DVD_SET_AutoLockSts` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_1_DVD_SET_AutoUnlockSts` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `IHU_1_DVD_SET_Laser_High_Beam_Assist` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `IHU_1_DVD_SET_Mirror_Flip` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `IHU_1_DVD_SET_Blankingnumber` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `IHU_1_DVD_Set_12_24_Hour` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `IHU_1_DVD_Set_Wash_Car` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `IHU_1_DVD_SET_EPSmode` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `IHU_1_DVD_SET_RemoteLockFeedback` | байт 3, биты 0…2 | 3 | `d[3][0:2]` |
| `IHU_1_DVD_SET_BT_Reduce_Wind_Speed` | байт 3, биты 3…4 | 2 | `d[3][3:4]` |
| `IHU_1_DVD_SET_IPM_Blower_Delay` | байт 3, биты 5…6 | 2 | `d[3][5:6]` |
| `unused0` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `unused1` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `IHU_1_DVD_SET_Polling` | байт 4, биты 1…2 | 2 | `d[4][1:2]` |
| `IHU_1_DVD_Set_Show_Mode` | байт 4, биты 3…4 | 2 | `d[4][3:4]` |
| `IHU_1_DVD_Set_External_Welcome_Light` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `IHU_1_DVD_SetRolloControlEnable` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `IHU_1_DVD_Set_FraganceConcentration` | байт 5, биты 2…3 | 2 | `d[5][2:3]` |
| `IHU_1_DVD_Set_FraganceTaste` | байт 5, биты 4…5 | 2 | `d[5][4:5]` |
| `IHU_1_DVD_Set_FraganceSwitchSt` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `IHU_1_DVD_SET_IPM_First_Blowing` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `IHU_1_RegenerateLevelCtrl` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `unused2` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `IHU_1_DVD_SET_PLG_SAS` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_1_DVD_SET_Mirror_Fold` | `IlPutTxIHU_1_DVD_SET_Mirror_Fold` |
| `IHU_1_DVD_SET_FollowMeHome` | `IlPutTxIHU_1_DVD_SET_FollowMeHome` |
| `IHU_1_DVD_SET_AidTurningIllumination` | `IlPutTxIHU_1_DVD_SET_AidTurningIllumination` |
| `IHU_1_DVD_SET_HazardLampForUrgencyBrake` | `IlPutTxIHU_1_DVD_SET_HazardLampForUrgencyBrake` |
| `IHU_1_DVD_SET_AutoLockSts` | `IlPutTxIHU_1_DVD_SET_AutoLockSts` |
| `IHU_1_DVD_SET_AutoUnlockSts` | `IlPutTxIHU_1_DVD_SET_AutoUnlockSts` |
| `IHU_1_DVD_SET_Laser_High_Beam_Assist` | `IlPutTxIHU_1_DVD_SET_Laser_High_Beam_Assist` |
| `IHU_1_DVD_SET_Mirror_Flip` | `IlPutTxIHU_1_DVD_SET_Mirror_Flip` |
| `IHU_1_DVD_SET_Blankingnumber` | `IlPutTxIHU_1_DVD_SET_Blankingnumber` |
| `IHU_1_DVD_Set_12_24_Hour` | `IlPutTxIHU_1_DVD_Set_12_24_Hour` |
| `IHU_1_DVD_Set_Wash_Car` | `IlPutTxIHU_1_DVD_Set_Wash_Car` |
| `IHU_1_DVD_SET_EPSmode` | `IlPutTxIHU_1_DVD_SET_EPSmode` |
| `IHU_1_DVD_SET_RemoteLockFeedback` | `IlPutTxIHU_1_DVD_SET_RemoteLockFeedback` |
| `IHU_1_DVD_SET_BT_Reduce_Wind_Speed` | `IlPutTxIHU_1_DVD_SET_BT_Reduce_Wind_Speed` |
| `IHU_1_DVD_SET_IPM_Blower_Delay` | `IlPutTxIHU_1_DVD_SET_IPM_Blower_Delay` |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |
| `IHU_1_DVD_SET_Polling` | `IlPutTxIHU_1_DVD_SET_Polling` |
| `IHU_1_DVD_Set_Show_Mode` | `IlPutTxIHU_1_DVD_Set_Show_Mode` |
| `IHU_1_DVD_Set_External_Welcome_Light` | `IlPutTxIHU_1_DVD_Set_External_Welcome_Light` |
| `IHU_1_DVD_SetRolloControlEnable` | `IlPutTxIHU_1_DVD_SetRolloControlEnable` |
| `IHU_1_DVD_Set_FraganceConcentration` | `IlPutTxIHU_1_DVD_Set_FraganceConcentration` |
| `IHU_1_DVD_Set_FraganceTaste` | `IlPutTxIHU_1_DVD_Set_FraganceTaste` |
| `IHU_1_DVD_Set_FraganceSwitchSt` | `IlPutTxIHU_1_DVD_Set_FraganceSwitchSt` |
| `IHU_1_DVD_SET_IPM_First_Blowing` | `IlPutTxIHU_1_DVD_SET_IPM_First_Blowing` |
| `IHU_1_RegenerateLevelCtrl` | `IlPutTxIHU_1_RegenerateLevelCtrl` |
| `unused2` | — (паддинг DWARF) |
| `IHU_1_DVD_SET_PLG_SAS` | `IlPutTxIHU_1_DVD_SET_PLG_SAS` |

## `0x516` — `IHU_2`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_2` @ `0x20005CF4`
- DWARF: `_c_IHU_2_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_2_RadioFrequanceMode` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `IHU_2_RadioResearchSts` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `IHU_2_SourceStationMode` | байт 0, биты 4…6 | 3 | `d[0][4:6]` |
| `IHU_2_IHUOnSts` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `IHU_2_FMRadioFrequanceValue_1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `IHU_2_FMRadioFrequanceValue_0` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_2_AMRadioFrequanceValue_1` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `IHU_2_AMRadioFrequanceValue_0` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_2_KnobSts` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_2_IHU_Set_Theme` | байт 6, биты 0…2 | 3 | `d[6][0:2]` |
| `IHU_2_FrequencySts` | байт 6, бит 3 | 1 | `d[6][3:3]` |
| `IHU_2_IHULanguageSet` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `IHU_2_Trip1Reset` | байт 7, бит 0 | 1 | `d[7][0:0]` |
| `IHU_2_Trip2Reset` | байт 7, бит 1 | 1 | `d[7][1:1]` |
| `unused0` | байт 7, биты 2…7 | 6 | `d[7][2:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_2_RadioFrequanceMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_RadioResearchSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_SourceStationMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_IHUOnSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_FMRadioFrequanceValue_1` | `IlPutTxIHU_2_FMRadioFrequanceValue` |
| `IHU_2_FMRadioFrequanceValue_0` | `IlPutTxIHU_2_FMRadioFrequanceValue` |
| `IHU_2_AMRadioFrequanceValue_1` | `IlPutTxIHU_2_AMRadioFrequanceValue` |
| `IHU_2_AMRadioFrequanceValue_0` | `IlPutTxIHU_2_AMRadioFrequanceValue` |
| `IHU_2_KnobSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_IHU_Set_Theme` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_FrequencySts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_IHULanguageSet` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_Trip1Reset` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_2_Trip2Reset` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused0` | — (паддинг DWARF) |

## `0x517` — `IHU_3`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_3` @ `0x20005CEC`
- DWARF: `_c_IHU_3_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_APA_OP_SW_1` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `IHU_3_CalibrationRequest` | байт 0, бит 1 | 1 | `d[0][1:1]` |
| `IHU_3_LDWSwitch` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `IHU_3_BSDSwitch` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `IHU_3_DVD_Set_SteeringWheel` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `IHU_3_AVM_OP_VIEW_DVR_SW` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_3_AVM_SET_LANG` | байт 1, биты 2…4 | 3 | `d[1][2:4]` |
| `IHU_3_DVD_Set_RadarWarining` | байт 1, биты 5…6 | 2 | `d[1][5:6]` |
| `IHU_APA_OP_SW_0` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `IHU_3_DVD_Set_DOW` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `IHU_3_DVD_Set_RCW` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `IHU_3_BT_PHONE_Sts` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `IHU_3_DVD_DefDispMode` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `IHU_3_DVD_OP_TP_X_1` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `IHU_3_DVD_OP_TP_X_0` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_3_DVD_OP_TP_Y_1` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_3_DVD_OP_TP_Y_0` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `IHU_3_DVD_SetWorkModeSts` | байт 7, биты 0…2 | 3 | `d[7][0:2]` |
| `IHU_3_DVD_SetScreen` | байт 7, биты 3…4 | 2 | `d[7][3:4]` |
| `IHU_3_Set_Default` | байт 7, биты 5…7 | 3 | `d[7][5:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_APA_OP_SW_1` | `IlPutTxIHU_APA_OP_SW` |
| `IHU_3_CalibrationRequest` | `IlPutTxIHU_3_CalibrationRequest` |
| `IHU_3_LDWSwitch` | `IlPutTxIHU_3_LDWSwitch` |
| `IHU_3_BSDSwitch` | `IlPutTxIHU_3_BSDSwitch` |
| `IHU_3_DVD_Set_SteeringWheel` | `IlPutTxIHU_3_DVD_Set_SteeringWheel` |
| `IHU_3_AVM_OP_VIEW_DVR_SW` | `IlPutTxIHU_3_AVM_OP_VIEW_DVR_SW` |
| `IHU_3_AVM_SET_LANG` | `IlPutTxIHU_3_AVM_SET_LANG` |
| `IHU_3_DVD_Set_RadarWarining` | `IlPutTxIHU_3_DVD_Set_RadarWarining` |
| `IHU_APA_OP_SW_0` | `IlPutTxIHU_APA_OP_SW` |
| `IHU_3_DVD_Set_DOW` | `IlPutTxIHU_3_DVD_Set_DOW` |
| `IHU_3_DVD_Set_RCW` | `IlPutTxIHU_3_DVD_Set_RCW` |
| `IHU_3_BT_PHONE_Sts` | `IlPutTxIHU_3_BT_PHONE_Sts` |
| `IHU_3_DVD_DefDispMode` | `IlPutTxIHU_3_DVD_DefDispMode` |
| `IHU_3_DVD_OP_TP_X_1` | `IlPutTxIHU_3_DVD_OP_TP_X` |
| `IHU_3_DVD_OP_TP_X_0` | `IlPutTxIHU_3_DVD_OP_TP_X` |
| `IHU_3_DVD_OP_TP_Y_1` | `IlPutTxIHU_3_DVD_OP_TP_Y` |
| `IHU_3_DVD_OP_TP_Y_0` | `IlPutTxIHU_3_DVD_OP_TP_Y` |
| `IHU_3_DVD_SetWorkModeSts` | `IlPutTxIHU_3_DVD_SetWorkModeSts` |
| `IHU_3_DVD_SetScreen` | `IlPutTxIHU_3_DVD_SetScreen` |
| `IHU_3_Set_Default` | `IlPutTxIHU_3_Set_Default` |

## `0x51D` — `IHU_8`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_8` @ `0x20005C2C`
- DWARF: `_c_IHU_8_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_8_AEB_ON_OFF_1` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `IHU_8_TimeGapSet1Req` | байт 0, биты 1…3 | 3 | `d[0][1:3]` |
| `IHU_8_FCW_ON_OFF` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `IHU_8_FCW_OPTION` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused0` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `IHU_8_CGW_Set_CSTFunctionSts` | байт 1, биты 1…2 | 2 | `d[1][1:2]` |
| `IHU_8_DistanceWarning_On_Off` | байт 1, биты 3…4 | 2 | `d[1][3:4]` |
| `IHU_8_TJA_ICA_ON_OFF` | байт 1, биты 5…6 | 2 | `d[1][5:6]` |
| `IHU_8_AEB_ON_OFF_0` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `ESCOFF_ON_OFF` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused1` | байт 2, биты 2…5 | 4 | `d[2][2:5]` |
| `SET_PAS_Switch` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `IHU_DVD_SET_IPBAssociateDriveMode` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `IHU_8_CGW_BrakepedalfeelModeSetReq` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `IHU_CST_SensitivityReq` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `HDC_ON_OFF` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `unused2` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `IHU_8_SLAOnOffReq` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `IHU_8_LDWLKA_LaneAssit_TypeReq` | байт 4, биты 4…5 | 2 | `d[4][4:5]` |
| `AVH_ON_OFF` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `IHU_8_HMAOnOffReq` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `unused3` | байт 5, биты 2…7 | 6 | `d[5][2:7]` |
| `IHU_8_TimeGapLastSetReq` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `IHU_8_LDW_LKA_SensitivityReq` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `unused4` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `unused5` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_8_AEB_ON_OFF_1` | `IlPutTxIHU_8_AEB_ON_OFF` |
| `IHU_8_TimeGapSet1Req` | `IlPutTxIHU_8_TimeGapSet1Req` |
| `IHU_8_FCW_ON_OFF` | `IlPutTxIHU_8_FCW_ON_OFF` |
| `IHU_8_FCW_OPTION` | `IlPutTxIHU_8_FCW_OPTION` |
| `unused0` | — (паддинг DWARF) |
| `IHU_8_CGW_Set_CSTFunctionSts` | `IlPutTxIHU_8_CGW_Set_CSTFunctionSts` |
| `IHU_8_DistanceWarning_On_Off` | `IlPutTxIHU_8_DistanceWarning_On_Off` |
| `IHU_8_TJA_ICA_ON_OFF` | `IlPutTxIHU_8_TJA_ICA_ON_OFF` |
| `IHU_8_AEB_ON_OFF_0` | `IlPutTxIHU_8_AEB_ON_OFF` |
| `ESCOFF_ON_OFF` | `IlPutTxESCOFF_ON_OFF` |
| `unused1` | — (паддинг DWARF) |
| `SET_PAS_Switch` | `IlPutTxSET_PAS_Switch` |
| `IHU_DVD_SET_IPBAssociateDriveMode` | `IlPutTxIHU_DVD_SET_IPBAssociateDriveMode` |
| `IHU_8_CGW_BrakepedalfeelModeSetReq` | `IlPutTxIHU_8_CGW_BrakepedalfeelModeSetReq` |
| `IHU_CST_SensitivityReq` | `IlPutTxIHU_CST_SensitivityReq` |
| `HDC_ON_OFF` | `IlPutTxHDC_ON_OFF` |
| `unused2` | — (паддинг DWARF) |
| `IHU_8_SLAOnOffReq` | `IlPutTxIHU_8_SLAOnOffReq` |
| `IHU_8_LDWLKA_LaneAssit_TypeReq` | `IlPutTxIHU_8_LDWLKA_LaneAssit_TypeReq` |
| `AVH_ON_OFF` | `IlPutTxAVH_ON_OFF` |
| `IHU_8_HMAOnOffReq` | `IlPutTxIHU_8_HMAOnOffReq` |
| `unused3` | — (паддинг DWARF) |
| `IHU_8_TimeGapLastSetReq` | `IlPutTxIHU_8_TimeGapLastSetReq` |
| `IHU_8_LDW_LKA_SensitivityReq` | `IlPutTxIHU_8_LDW_LKA_SensitivityReq` |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |

## `0x52A` — `IHU_RBCM`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_RBCM` @ `0x20005E5C`
- DWARF: `_c_IHU_RBCM_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SET_LRSeatHeatVentSwReq` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `SET_RRSeatHeatVentSwReq` | байт 0, биты 3…5 | 3 | `d[0][3:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `SET_FrontWindscreenHeatiReq` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused2` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `SET_LRSeatHeatVentSwReq` | `IlPutTxSET_LRSeatHeatVentSwReq` |
| `SET_RRSeatHeatVentSwReq` | `IlPutTxSET_RRSeatHeatVentSwReq` |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |
| `SET_FrontWindscreenHeatiReq` | `IlPutTxSET_FrontWindscreenHeatiReq` |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |
| `unused7` | — (паддинг DWARF) |

## `0x52B` — `IHU_12`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_12` @ `0x20005DA0`
- DWARF: `_c_IHU_12_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_12_F_DL` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_12_PCItype` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `IHU_12_DATA1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `IHU_12_DATA2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_12_DATA3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `IHU_12_DATA4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_12_DATA5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_12_DATA6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `IHU_12_DATA7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_12_F_DL` | `IlPutTxIHU_12_F_DL` |
| `IHU_12_PCItype` | `IlPutTxIHU_12_PCItype` |
| `IHU_12_DATA1` | `IlPutTxIHU_12_DATA1` |
| `IHU_12_DATA2` | `IlPutTxIHU_12_DATA2` |
| `IHU_12_DATA3` | `IlPutTxIHU_12_DATA3` |
| `IHU_12_DATA4` | `IlPutTxIHU_12_DATA4` |
| `IHU_12_DATA5` | `IlPutTxIHU_12_DATA5` |
| `IHU_12_DATA6` | `IlPutTxIHU_12_DATA6` |
| `IHU_12_DATA7` | `IlPutTxIHU_12_DATA7` |

## `0x52D` — `IHU_4`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_4` @ `0x20005CBC`
- DWARF: `_c_IHU_4_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_4_F_DL` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_4_PCItype` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `IHU_4_DATA1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `IHU_4_DATA2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_4_DATA3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `IHU_4_DATA4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_4_DATA5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_4_DATA6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `IHU_4_DATA7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_4_F_DL` | `IlPutTxIHU_4_F_DL` |
| `IHU_4_PCItype` | `IlPutTxIHU_4_PCItype` |
| `IHU_4_DATA1` | `IlPutTxIHU_4_DATA1` |
| `IHU_4_DATA2` | `IlPutTxIHU_4_DATA2` |
| `IHU_4_DATA3` | `IlPutTxIHU_4_DATA3` |
| `IHU_4_DATA4` | `IlPutTxIHU_4_DATA4` |
| `IHU_4_DATA5` | `IlPutTxIHU_4_DATA5` |
| `IHU_4_DATA6` | `IlPutTxIHU_4_DATA6` |
| `IHU_4_DATA7` | `IlPutTxIHU_4_DATA7` |

## `0x52F` — `IHU_5`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_5` @ `0x20005CC4`
- DWARF: `_c_IHU_5_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_5_ModeAdjust_Req` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `IHU_5_EngineControlEDReq` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `IHU_5_BlowSpeedLevel_Req` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `IHU_5_CirculationMode_Req` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_5_FrontOFF_Req` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `IHU_5_ACRequestCommand` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `IHU_5_RearDefrostSwitch_Req` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `IHU_5_TempknobRollingCounterReq` | байт 2, биты 0…4 | 5 | `d[2][0:4]` |
| `IHU_5_Control_Mode_Req` | байт 2, биты 5…6 | 2 | `d[2][5:6]` |
| `IHU_CoolantFill_Req` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `IHU_5_FRWindowCon_Req_1` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `IHU_5_FLWindowCon_Req` | байт 3, биты 2…4 | 3 | `d[3][2:4]` |
| `IHU_5_LRWindowCon_Req` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |
| `IHU_5_RRWindowCon_Req` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `IHU_5_AutoState` | байт 4, биты 3…4 | 2 | `d[4][3:4]` |
| `IHU_5_AnionPurify_Req` | байт 4, биты 5…6 | 2 | `d[4][5:6]` |
| `IHU_5_FRWindowCon_Req_0` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `IHU_5_R_Set_Temperature_1` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `IHU_5_L_Set_Temperature` | байт 5, биты 1…7 | 7 | `d[5][1:7]` |
| `IHU_5_SyncSwtich_Req` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `IHU_5_R_Set_Temperature_0` | байт 6, биты 2…7 | 6 | `d[6][2:7]` |
| `IHU_5_DVD_DWMCon_Req` | байт 7, биты 0…1 | 2 | `d[7][0:1]` |
| `IHU_5_PM25DisplayToggle` | байт 7, биты 2…3 | 2 | `d[7][2:3]` |
| `IHU_5_UVC_ControlReq` | байт 7, биты 4…5 | 2 | `d[7][4:5]` |
| `IHU_5_UVC_LuminanceReq` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_5_ModeAdjust_Req` | `IlPutTxIHU_5_ModeAdjust_Req` |
| `IHU_5_EngineControlEDReq` | `IlPutTxIHU_5_EngineControlEDReq` |
| `IHU_5_BlowSpeedLevel_Req` | `IlPutTxIHU_5_BlowSpeedLevel_Req` |
| `IHU_5_CirculationMode_Req` | `IlPutTxIHU_5_CirculationMode_Req` |
| `IHU_5_FrontOFF_Req` | `IlPutTxIHU_5_FrontOFF_Req` |
| `IHU_5_ACRequestCommand` | `IlPutTxIHU_5_ACRequestCommand` |
| `IHU_5_RearDefrostSwitch_Req` | `IlPutTxIHU_5_RearDefrostSwitch_Req` |
| `IHU_5_TempknobRollingCounterReq` | `IlPutTxIHU_5_TempknobRollingCounterReq` |
| `IHU_5_Control_Mode_Req` | `IlPutTxIHU_5_Control_Mode_Req` |
| `IHU_CoolantFill_Req` | `IlPutTxIHU_CoolantFill_Req` |
| `IHU_5_FRWindowCon_Req_1` | `IlPutTxIHU_5_FRWindowCon_Req` |
| `IHU_5_FLWindowCon_Req` | `IlPutTxIHU_5_FLWindowCon_Req` |
| `IHU_5_LRWindowCon_Req` | `IlPutTxIHU_5_LRWindowCon_Req` |
| `IHU_5_RRWindowCon_Req` | `IlPutTxIHU_5_RRWindowCon_Req` |
| `IHU_5_AutoState` | `IlPutTxIHU_5_AutoState` |
| `IHU_5_AnionPurify_Req` | `IlPutTxIHU_5_AnionPurify_Req` |
| `IHU_5_FRWindowCon_Req_0` | `IlPutTxIHU_5_FRWindowCon_Req` |
| `IHU_5_R_Set_Temperature_1` | `IlPutTxIHU_5_R_Set_Temperature` |
| `IHU_5_L_Set_Temperature` | `IlPutTxIHU_5_L_Set_Temperature` |
| `IHU_5_SyncSwtich_Req` | `IlPutTxIHU_5_SyncSwtich_Req` |
| `IHU_5_R_Set_Temperature_0` | `IlPutTxIHU_5_R_Set_Temperature` |
| `IHU_5_DVD_DWMCon_Req` | `IlPutTxIHU_5_DVD_DWMCon_Req` |
| `IHU_5_PM25DisplayToggle` | `IlPutTxIHU_5_PM25DisplayToggle` |
| `IHU_5_UVC_ControlReq` | `IlPutTxIHU_5_UVC_ControlReq` |
| `IHU_5_UVC_LuminanceReq` | `IlPutTxIHU_5_UVC_LuminanceReq` |

## `0x537` — `IHU_9`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_9` @ `0x20005C24`
- DWARF: `_c_IHU_9_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_9_NavSpeedLimitStatus` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `IHU_9_NavSpeedLimit` | байт 0, биты 2…7 | 6 | `d[0][2:7]` |
| `IHU_9_NavSpeedLimitUnits` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused0` | байт 1, биты 2…7 | 6 | `d[1][2:7]` |
| `IHU_9_DriveMode_6DCT_wet` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused1` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `IHU_9_ECOModeSWSts` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `IHU_9_DriveMode` | байт 3, биты 1…3 | 3 | `d[3][1:3]` |
| `IHU_9_NavCurrRoadType` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `IHU_9_IHUResolutionX_2` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `unused2` | байт 4, биты 2…5 | 4 | `d[4][2:5]` |
| `IHU10_NavSts` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `IHU_9_IHUResolutionX_1` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `IHU_9_IHUResolutionY_1` | байт 6, биты 0…5 | 6 | `d[6][0:5]` |
| `IHU_9_IHUResolutionX_0` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `unused3` | байт 7, биты 0…2 | 3 | `d[7][0:2]` |
| `IHU_9_IHUResolutionY_0` | байт 7, биты 3…7 | 5 | `d[7][3:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_9_NavSpeedLimitStatus` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_NavSpeedLimit` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_NavSpeedLimitUnits` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused0` | — (паддинг DWARF) |
| `IHU_9_DriveMode_6DCT_wet` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `IHU_9_ECOModeSWSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_DriveMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_NavCurrRoadType` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_IHUResolutionX_2` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused2` | — (паддинг DWARF) |
| `IHU10_NavSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_9_IHUResolutionX_1` | `IlPutTxIHU_9_IHUResolutionX` |
| `IHU_9_IHUResolutionY_1` | `IlPutTxIHU_9_IHUResolutionY` |
| `IHU_9_IHUResolutionX_0` | `IlPutTxIHU_9_IHUResolutionX` |
| `unused3` | — (паддинг DWARF) |
| `IHU_9_IHUResolutionY_0` | `IlPutTxIHU_9_IHUResolutionY` |

## `0x540` — `IHU_6`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_6` @ `0x20005C3C`
- DWARF: `_c_IHU_6_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_6_SET_DriveApiluminance` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `IHU_6_SET_Music` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `IHU_6_SET_AssociatedWithDriverMode` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `IHU_6_SET_WelcomeWaterLamp` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `IHU_6_SET_ControlSwitch` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_6_SET_StaticEffect` | байт 1, биты 2…4 | 3 | `d[1][2:4]` |
| `IHU_6_SET_PM2_5Monitoring` | байт 1, биты 5…6 | 2 | `d[1][5:6]` |
| `unused0` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `IHU_6_SET_Apiluminance` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `IHU_6_SET_Static_Colour` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `IHU_6_SET_DMSMonitoring_1` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `IHU_6_SET_64Colour` | байт 3, биты 1…7 | 7 | `d[3][1:7]` |
| `IHU_6_SET_MusicLoudness_6000HZ` | байт 4, биты 0…3 | 4 | `d[4][0:3]` |
| `IHU_6_AmbientLight_SceneMode` | байт 4, биты 4…6 | 3 | `d[4][4:6]` |
| `IHU_6_SET_DMSMonitoring_0` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `IHU_6_SET_MusicLoudness_1500HZ` | байт 5, биты 0…3 | 4 | `d[5][0:3]` |
| `IHU_6_SET_MusicLoudness_2000HZ` | байт 5, биты 4…7 | 4 | `d[5][4:7]` |
| `IHU_6_SET_MusicLoudness_500HZ` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `IHU_6_SET_MusicLoudness_1000HZ` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `IHU_6_SET_MusicLoudness_120HZ` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `IHU_6_SET_MusicLoudness_250HZ` | байт 7, биты 4…7 | 4 | `d[7][4:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_6_SET_DriveApiluminance` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_Music` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_AssociatedWithDriverMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_WelcomeWaterLamp` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_ControlSwitch` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_StaticEffect` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_PM2_5Monitoring` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused0` | — (паддинг DWARF) |
| `IHU_6_SET_Apiluminance` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_Static_Colour` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_DMSMonitoring_1` | `IlPutTxIHU_6_SET_DMSMonitoring` |
| `IHU_6_SET_64Colour` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_6000HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_AmbientLight_SceneMode` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_DMSMonitoring_0` | `IlPutTxIHU_6_SET_DMSMonitoring` |
| `IHU_6_SET_MusicLoudness_1500HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_2000HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_500HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_1000HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_120HZ` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_6_SET_MusicLoudness_250HZ` | — (нет одноимённого `IlPutTx*` в ELF) |

## `0x56D` — `IHU_WCM_Reserved`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_WCM_Reserved` @ `0x20005C1C`
- DWARF: `_c_IHU_WCM_Reserved_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_5` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_4` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_3` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_2` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_0` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused0` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused1` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_5` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_4` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_3` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_2` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_1` | `IlPutTxIHU_WCM_DVD_NFC_Connect_BM_Addr` |
| `IHU_WCM_DVD_NFC_Connect_BM_Addr_0` | `IlPutTxIHU_WCM_DVD_NFC_Connect_BM_Addr` |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |

## `0x577` — `IHU_17`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_17` @ `0x20005DB0`
- DWARF: `_c_IHU_17_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `Refuel_Requset` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `unused0` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `Refuel_Requset` | `IlPutTxRefuel_Requset` |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |
| `unused7` | — (паддинг DWARF) |

## `0x578` — `IHU_14`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_14` @ `0x20005D90`
- DWARF: `_c_IHU_14_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `SET_Lightcontrol` | байт 0, биты 1…3 | 3 | `d[0][1:3]` |
| `SET_Rearfoglight` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `SET_Tunnel_lamp` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `SET_Wiper_Sensitivity` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `Welcome_Sound_Device_Switching_Signal` | байт 1, биты 3…4 | 2 | `d[1][3:4]` |
| `Sound_Options_Signal` | байт 1, биты 5…7 | 3 | `d[1][5:7]` |
| `RSeatBeltBuckleSwitch` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused1` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `unused2` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused3` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused4` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused5` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused6` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `unused0` | — (паддинг DWARF) |
| `SET_Lightcontrol` | `IlPutTxSET_Lightcontrol` |
| `SET_Rearfoglight` | `IlPutTxSET_Rearfoglight` |
| `SET_Tunnel_lamp` | `IlPutTxSET_Tunnel_lamp` |
| `SET_Wiper_Sensitivity` | `IlPutTxSET_Wiper_Sensitivity` |
| `Welcome_Sound_Device_Switching_Signal` | `IlPutTxWelcome_Sound_Device_Switching_Signal` |
| `Sound_Options_Signal` | `IlPutTxSound_Options_Signal` |
| `RSeatBeltBuckleSwitch` | `IlPutTxRSeatBeltBuckleSwitch` |
| `unused1` | — (паддинг DWARF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |

## `0x579` — `IHU_13`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_13` @ `0x20005D98`
- DWARF: `_c_IHU_13_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SET_LowBeam_adjust` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `SET_Smart_LowBeam` | байт 0, биты 3…4 | 2 | `d[0][3:4]` |
| `SET_Driver_unlockmode` | байт 0, биты 5…6 | 2 | `d[0][5:6]` |
| `unused0` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `SET_Doorkonb_time` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `SET_Doorkonbmode` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `SET_PLG_Control` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `SET_DriverSeat_BackFR` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `SET_DriverSeat_FR` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `SET_DriverSeat_FrontendUD` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `SET_DriverSeat_RearendUD` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `SET_DriverLumbart_FR` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `SET_DriverLumbart_UD` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `SET_PassengerSeat_BackFR` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `SET_PassengerSeat_FR` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `SET_PassengerSeat_LegUD` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `SET_Passenger_massage` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `SET_Vibrationmode` | байт 4, биты 2…4 | 3 | `d[4][2:4]` |
| `SET_massagemode` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `SET_PSRFCMD` | байт 5, биты 0…3 | 4 | `d[5][0:3]` |
| `SET_Abat_VentCMD` | байт 5, биты 4…7 | 4 | `d[5][4:7]` |
| `SET_Wiper_Maintenance` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `SET_RearWiper_Switch` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `SET_UnderVoltage` | байт 6, биты 4…5 | 2 | `d[6][4:5]` |
| `SET_MFS_Heat` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `IHU13_MessageCounter` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `SET_MFS_shake` | байт 7, биты 4…5 | 2 | `d[7][4:5]` |
| `SET_Welcome_Seat` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `SET_LowBeam_adjust` | `IlPutTxSET_LowBeam_adjust` |
| `SET_Smart_LowBeam` | `IlPutTxSET_Smart_LowBeam` |
| `SET_Driver_unlockmode` | `IlPutTxSET_Driver_unlockmode` |
| `unused0` | — (паддинг DWARF) |
| `SET_Doorkonb_time` | `IlPutTxSET_Doorkonb_time` |
| `SET_Doorkonbmode` | `IlPutTxSET_Doorkonbmode` |
| `SET_PLG_Control` | `IlPutTxSET_PLG_Control` |
| `SET_DriverSeat_BackFR` | `IlPutTxSET_DriverSeat_BackFR` |
| `SET_DriverSeat_FR` | `IlPutTxSET_DriverSeat_FR` |
| `SET_DriverSeat_FrontendUD` | `IlPutTxSET_DriverSeat_FrontendUD` |
| `SET_DriverSeat_RearendUD` | `IlPutTxSET_DriverSeat_RearendUD` |
| `SET_DriverLumbart_FR` | `IlPutTxSET_DriverLumbart_FR` |
| `SET_DriverLumbart_UD` | `IlPutTxSET_DriverLumbart_UD` |
| `SET_PassengerSeat_BackFR` | `IlPutTxSET_PassengerSeat_BackFR` |
| `SET_PassengerSeat_FR` | `IlPutTxSET_PassengerSeat_FR` |
| `SET_PassengerSeat_LegUD` | `IlPutTxSET_PassengerSeat_LegUD` |
| `SET_Passenger_massage` | `IlPutTxSET_Passenger_massage` |
| `SET_Vibrationmode` | `IlPutTxSET_Vibrationmode` |
| `SET_massagemode` | `IlPutTxSET_massagemode` |
| `SET_PSRFCMD` | `IlPutTxSET_PSRFCMD` |
| `SET_Abat_VentCMD` | `IlPutTxSET_Abat_VentCMD` |
| `SET_Wiper_Maintenance` | `IlPutTxSET_Wiper_Maintenance` |
| `SET_RearWiper_Switch` | `IlPutTxSET_RearWiper_Switch` |
| `SET_UnderVoltage` | `IlPutTxSET_UnderVoltage` |
| `SET_MFS_Heat` | `IlPutTxSET_MFS_Heat` |
| `IHU13_MessageCounter` | `IlPutTxIHU13_MessageCounter` |
| `SET_MFS_shake` | `IlPutTxSET_MFS_shake` |
| `SET_Welcome_Seat` | `IlPutTxSET_Welcome_Seat` |

## `0x57D` — `IHU_Set_HUD`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_Set_HUD` @ `0x20005D78`
- DWARF: `_c_IHU_Set_HUD_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_Set_HUDDisplayMode` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `IHU_Set_HUDHeight` | байт 0, биты 2…5 | 4 | `d[0][2:5]` |
| `IHU_Set_HUDDisplayOnOff` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `IHU_Set_Navigati_OnDisplay` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused0` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `IHU_Set_HUDBrightness` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `unused1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_Set_BluetoothWechart_Display` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `IHU_Set_ADASDisplay` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `unused2` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `unused3` | байт 4, биты 0…5 | 6 | `d[4][0:5]` |
| `IHU_Set_Auto_HUDBrightness` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `unused4` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused5` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused6` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_Set_HUDDisplayMode` | `IlPutTxIHU_Set_HUDDisplayMode` |
| `IHU_Set_HUDHeight` | `IlPutTxIHU_Set_HUDHeight` |
| `IHU_Set_HUDDisplayOnOff` | `IlPutTxIHU_Set_HUDDisplayOnOff` |
| `IHU_Set_Navigati_OnDisplay` | `IlPutTxIHU_Set_Navigati_OnDisplay` |
| `unused0` | — (паддинг DWARF) |
| `IHU_Set_HUDBrightness` | `IlPutTxIHU_Set_HUDBrightness` |
| `unused1` | — (паддинг DWARF) |
| `IHU_Set_BluetoothWechart_Display` | `IlPutTxIHU_Set_BluetoothWechart_Display` |
| `IHU_Set_ADASDisplay` | `IlPutTxIHU_Set_ADASDisplay` |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `IHU_Set_Auto_HUDBrightness` | `IlPutTxIHU_Set_Auto_HUDBrightness` |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |

## `0x57F` — `IHU_15`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_15` @ `0x20005D88`
- DWARF: `_c_IHU_15_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SET_IPMCustomairconditioning` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `SET_FLSeatHeatVentSwReq` | байт 0, биты 2…4 | 3 | `d[0][2:4]` |
| `SET_FRSeatHeatVentSwReq` | байт 0, биты 5…7 | 3 | `d[0][5:7]` |
| `SET_IPMAutomaticventilation` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `SET_MirrorFlip_CFG` | байт 1, биты 2…4 | 3 | `d[1][2:4]` |
| `SET_LeftMirrorCtrl` | байт 1, биты 5…7 | 3 | `d[1][5:7]` |
| `SET_Passenger_Mirror_location` | байт 2, биты 0…4 | 5 | `d[2][0:4]` |
| `unused0` | байт 2, бит 5 | 1 | `d[2][5:5]` |
| `SET_MirrorFold_switch` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `SET_Lmirror_UD_Locaton_1` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `SET_Lmirror_LR_Locaton` | байт 3, биты 2…7 | 6 | `d[3][2:7]` |
| `SET_Rmirror_LR_Locaton_1` | байт 4, биты 0…3 | 4 | `d[4][0:3]` |
| `SET_Lmirror_UD_Locaton_0` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `SET_Rmirror_UD_Locaton` | байт 5, биты 0…5 | 6 | `d[5][0:5]` |
| `SET_Rmirror_LR_Locaton_0` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `SET_Driver_Mirror_location_1` | байт 6, биты 0…2 | 3 | `d[6][0:2]` |
| `SET_RightMirrorCtrl` | байт 6, биты 3…5 | 3 | `d[6][3:5]` |
| `IHU_SpeechControl` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `IHU15_MessageCounter` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `SET_IHU_ACMAXReq` | байт 7, биты 4…5 | 2 | `d[7][4:5]` |
| `SET_Driver_Mirror_location_0` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `SET_IPMCustomairconditioning` | `IlPutTxSET_IPMCustomairconditioning` |
| `SET_FLSeatHeatVentSwReq` | `IlPutTxSET_FLSeatHeatVentSwReq` |
| `SET_FRSeatHeatVentSwReq` | `IlPutTxSET_FRSeatHeatVentSwReq` |
| `SET_IPMAutomaticventilation` | `IlPutTxSET_IPMAutomaticventilation` |
| `SET_MirrorFlip_CFG` | `IlPutTxSET_MirrorFlip_CFG` |
| `SET_LeftMirrorCtrl` | `IlPutTxSET_LeftMirrorCtrl` |
| `SET_Passenger_Mirror_location` | `IlPutTxSET_Passenger_Mirror_location` |
| `unused0` | — (паддинг DWARF) |
| `SET_MirrorFold_switch` | `IlPutTxSET_MirrorFold_switch` |
| `SET_Lmirror_UD_Locaton_1` | `IlPutTxSET_Lmirror_UD_Locaton` |
| `SET_Lmirror_LR_Locaton` | `IlPutTxSET_Lmirror_LR_Locaton` |
| `SET_Rmirror_LR_Locaton_1` | `IlPutTxSET_Rmirror_LR_Locaton` |
| `SET_Lmirror_UD_Locaton_0` | `IlPutTxSET_Lmirror_UD_Locaton` |
| `SET_Rmirror_UD_Locaton` | `IlPutTxSET_Rmirror_UD_Locaton` |
| `SET_Rmirror_LR_Locaton_0` | `IlPutTxSET_Rmirror_LR_Locaton` |
| `SET_Driver_Mirror_location_1` | `IlPutTxSET_Driver_Mirror_location` |
| `SET_RightMirrorCtrl` | `IlPutTxSET_RightMirrorCtrl` |
| `IHU_SpeechControl` | `IlPutTxIHU_SpeechControl` |
| `IHU15_MessageCounter` | `IlPutTxIHU15_MessageCounter` |
| `SET_IHU_ACMAXReq` | `IlPutTxSET_IHU_ACMAXReq` |
| `SET_Driver_Mirror_location_0` | `IlPutTxSET_Driver_Mirror_location` |

## `0x59A` — `IHU_DMS_1`

- DLC (CanTxDLC): **8**
- Буфер: `IHU_DMS_1` @ `0x20005BC8`
- DWARF: `_c_IHU_DMS_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `IHU_DMS_1_DetectUserIDResult` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_DMS_1_DeletePeronalSet` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `IHU_DMS_1_PersonalSetSeat` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `IHU_DMS_1_PersonalSetBeam` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `IHU_DMS_1_PersonalSetHUD` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `unused0` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `unused1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IHU_DMS_1_DistractionLevel` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `unused2` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `IHU_DMS_1_DetectBabyNeedLight` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `IHU_DMS_1_TriggerAlarm` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `unused3` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `unused4` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused5` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused6` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `IHU_DMS_1_DetectUserIDResult` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_DMS_1_DeletePeronalSet` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_DMS_1_PersonalSetSeat` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_DMS_1_PersonalSetBeam` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_DMS_1_PersonalSetHUD` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused0` | — (паддинг DWARF) |
| `unused1` | — (паддинг DWARF) |
| `IHU_DMS_1_DistractionLevel` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused2` | — (паддинг DWARF) |
| `IHU_DMS_1_DetectBabyNeedLight` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IHU_DMS_1_TriggerAlarm` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |

## `0x5C8` — `TIHU_IHU_20`

- DLC (CanTxDLC): **8**
- Буфер: `TIHU_IHU_20` @ `0x20005E70`
- DWARF: `_c_TIHU_IHU_20_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `NavDistance_2` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `NavDistance_1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `TrafficSts` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `NavDistance_0` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `unused0` | байт 3, биты 0…5 | 6 | `d[3][0:5]` |
| `NextTrafficSts` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `unused1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused2` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused3` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused4` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `NavDistance_2` | — (нет одноимённого `IlPutTx*` в ELF) |
| `NavDistance_1` | `IlPutTxNavDistance` |
| `TrafficSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `NavDistance_0` | `IlPutTxNavDistance` |
| `unused0` | — (паддинг DWARF) |
| `NextTrafficSts` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |

## `0x618` — `NWM_IHU`

- DLC (CanTxDLC): **8**
- Буфер: `NWM_IHU` @ `0x20005CD4`
- DWARF: `_c_NWM_IHU_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SrcNodeID_IHU` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `RMR_IHU` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `NMm_IHU_Reserved1` | байт 1, биты 1…7 | 7 | `d[1][1:7]` |
| `UsrData0_IHU` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `IGNITION_WAKEUP_IHU` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `RESET_WAKEUP_IHU` | байт 3, бит 1 | 1 | `d[3][1:1]` |
| `NETWORK_WAKEUP_IHU` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `ECUSPEC_WAKEUP_IHU` | байт 3, бит 3 | 1 | `d[3][3:3]` |
| `NETWORK_AWAKE_IHU` | байт 3, бит 4 | 1 | `d[3][4:4]` |
| `IGNITION_AWAKE_IHU` | байт 3, бит 5 | 1 | `d[3][5:5]` |
| `DIAGNOSTIC_AWAKE_IHU` | байт 3, бит 6 | 1 | `d[3][6:6]` |
| `ECUSPEC_AWAKE_IHU` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `UsrData2_IHU` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `UsrData3_IHU` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `UsrData4_IHU` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `UsrData5_IHU` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `SrcNodeID_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `RMR_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `NMm_IHU_Reserved1` | — (нет одноимённого `IlPutTx*` в ELF) |
| `UsrData0_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IGNITION_WAKEUP_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `RESET_WAKEUP_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `NETWORK_WAKEUP_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `ECUSPEC_WAKEUP_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `NETWORK_AWAKE_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `IGNITION_AWAKE_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `DIAGNOSTIC_AWAKE_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `ECUSPEC_AWAKE_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `UsrData2_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `UsrData3_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `UsrData4_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |
| `UsrData5_IHU` | — (нет одноимённого `IlPutTx*` в ELF) |

## `0x75A` — `Diag_IHU_RES_1`

- DLC (CanTxDLC): **8**
- Буфер: `Diag_IHU_RES_1` @ `0x20005BC0`
- DWARF: `_c_Diag_IHU_RES_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `IHU_Response_Frame_Type_1` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

### `IlPutTx*` для полей этого кадра

| Поле DWARF | Функция encode |
|---|---|
| `unused0` | — (паддинг DWARF) |
| `IHU_Response_Frame_Type_1` | — (нет одноимённого `IlPutTx*` в ELF) |
| `unused1` | — (паддинг DWARF) |
| `unused2` | — (паддинг DWARF) |
| `unused3` | — (паддинг DWARF) |
| `unused4` | — (паддинг DWARF) |
| `unused5` | — (паддинг DWARF) |
| `unused6` | — (паддинг DWARF) |
| `unused7` | — (паддинг DWARF) |

## Полный индекс `IlPutTx*` (194)

Имена как в таблице символов ELF. Привязка к байту/биту — через поле DWARF TX-кадра выше (по совпадению имени; для `_0`/`_1` — имя без суффикса).

| # | Символ |
|---:|---|
| 1 | `IlPutTxAVH_ON_OFF` |
| 2 | `IlPutTxESCOFF_ON_OFF` |
| 3 | `IlPutTxHDC_ON_OFF` |
| 4 | `IlPutTxIHU13_MessageCounter` |
| 5 | `IlPutTxIHU15_MessageCounter` |
| 6 | `IlPutTxIHU_12_DATA1` |
| 7 | `IlPutTxIHU_12_DATA2` |
| 8 | `IlPutTxIHU_12_DATA3` |
| 9 | `IlPutTxIHU_12_DATA4` |
| 10 | `IlPutTxIHU_12_DATA5` |
| 11 | `IlPutTxIHU_12_DATA6` |
| 12 | `IlPutTxIHU_12_DATA7` |
| 13 | `IlPutTxIHU_12_F_DL` |
| 14 | `IlPutTxIHU_12_PCItype` |
| 15 | `IlPutTxIHU_17_SetChrgnFctMem` |
| 16 | `IlPutTxIHU_1_DVD_SET_AidTurningIllumination` |
| 17 | `IlPutTxIHU_1_DVD_SET_AutoLockSts` |
| 18 | `IlPutTxIHU_1_DVD_SET_AutoUnlockSts` |
| 19 | `IlPutTxIHU_1_DVD_SET_BT_Reduce_Wind_Speed` |
| 20 | `IlPutTxIHU_1_DVD_SET_Blankingnumber` |
| 21 | `IlPutTxIHU_1_DVD_SET_EPSmode` |
| 22 | `IlPutTxIHU_1_DVD_SET_FollowMeHome` |
| 23 | `IlPutTxIHU_1_DVD_SET_HazardLampForUrgencyBrake` |
| 24 | `IlPutTxIHU_1_DVD_SET_IPM_Blower_Delay` |
| 25 | `IlPutTxIHU_1_DVD_SET_IPM_First_Blowing` |
| 26 | `IlPutTxIHU_1_DVD_SET_Laser_High_Beam_Assist` |
| 27 | `IlPutTxIHU_1_DVD_SET_Mirror_Flip` |
| 28 | `IlPutTxIHU_1_DVD_SET_Mirror_Fold` |
| 29 | `IlPutTxIHU_1_DVD_SET_PLG_SAS` |
| 30 | `IlPutTxIHU_1_DVD_SET_Polling` |
| 31 | `IlPutTxIHU_1_DVD_SET_RemoteLockFeedback` |
| 32 | `IlPutTxIHU_1_DVD_SetRolloControlEnable` |
| 33 | `IlPutTxIHU_1_DVD_Set_12_24_Hour` |
| 34 | `IlPutTxIHU_1_DVD_Set_External_Welcome_Light` |
| 35 | `IlPutTxIHU_1_DVD_Set_FraganceConcentration` |
| 36 | `IlPutTxIHU_1_DVD_Set_FraganceSwitchSt` |
| 37 | `IlPutTxIHU_1_DVD_Set_FraganceTaste` |
| 38 | `IlPutTxIHU_1_DVD_Set_Show_Mode` |
| 39 | `IlPutTxIHU_1_DVD_Set_Wash_Car` |
| 40 | `IlPutTxIHU_1_RegenerateLevelCtrl` |
| 41 | `IlPutTxIHU_21MessageCounter` |
| 42 | `IlPutTxIHU_2_AMRadioFrequanceValue` |
| 43 | `IlPutTxIHU_2_FMRadioFrequanceValue` |
| 44 | `IlPutTxIHU_3_AVM_OP_VIEW_DVR_SW` |
| 45 | `IlPutTxIHU_3_AVM_SET_LANG` |
| 46 | `IlPutTxIHU_3_BSDSwitch` |
| 47 | `IlPutTxIHU_3_BT_PHONE_Sts` |
| 48 | `IlPutTxIHU_3_CalibrationRequest` |
| 49 | `IlPutTxIHU_3_DVD_DefDispMode` |
| 50 | `IlPutTxIHU_3_DVD_OP_TP_X` |
| 51 | `IlPutTxIHU_3_DVD_OP_TP_Y` |
| 52 | `IlPutTxIHU_3_DVD_SetScreen` |
| 53 | `IlPutTxIHU_3_DVD_SetWorkModeSts` |
| 54 | `IlPutTxIHU_3_DVD_Set_DOW` |
| 55 | `IlPutTxIHU_3_DVD_Set_RCW` |
| 56 | `IlPutTxIHU_3_DVD_Set_RadarWarining` |
| 57 | `IlPutTxIHU_3_DVD_Set_SteeringWheel` |
| 58 | `IlPutTxIHU_3_LDWSwitch` |
| 59 | `IlPutTxIHU_3_Set_Default` |
| 60 | `IlPutTxIHU_4_DATA1` |
| 61 | `IlPutTxIHU_4_DATA2` |
| 62 | `IlPutTxIHU_4_DATA3` |
| 63 | `IlPutTxIHU_4_DATA4` |
| 64 | `IlPutTxIHU_4_DATA5` |
| 65 | `IlPutTxIHU_4_DATA6` |
| 66 | `IlPutTxIHU_4_DATA7` |
| 67 | `IlPutTxIHU_4_F_DL` |
| 68 | `IlPutTxIHU_4_PCItype` |
| 69 | `IlPutTxIHU_5_ACRequestCommand` |
| 70 | `IlPutTxIHU_5_AnionPurify_Req` |
| 71 | `IlPutTxIHU_5_AutoState` |
| 72 | `IlPutTxIHU_5_BlowSpeedLevel_Req` |
| 73 | `IlPutTxIHU_5_CirculationMode_Req` |
| 74 | `IlPutTxIHU_5_Control_Mode_Req` |
| 75 | `IlPutTxIHU_5_DVD_DWMCon_Req` |
| 76 | `IlPutTxIHU_5_EngineControlEDReq` |
| 77 | `IlPutTxIHU_5_FLWindowCon_Req` |
| 78 | `IlPutTxIHU_5_FRWindowCon_Req` |
| 79 | `IlPutTxIHU_5_FrontOFF_Req` |
| 80 | `IlPutTxIHU_5_LRWindowCon_Req` |
| 81 | `IlPutTxIHU_5_L_Set_Temperature` |
| 82 | `IlPutTxIHU_5_ModeAdjust_Req` |
| 83 | `IlPutTxIHU_5_PM25DisplayToggle` |
| 84 | `IlPutTxIHU_5_RRWindowCon_Req` |
| 85 | `IlPutTxIHU_5_R_Set_Temperature` |
| 86 | `IlPutTxIHU_5_RearDefrostSwitch_Req` |
| 87 | `IlPutTxIHU_5_SyncSwtich_Req` |
| 88 | `IlPutTxIHU_5_TempknobRollingCounterReq` |
| 89 | `IlPutTxIHU_5_UVC_ControlReq` |
| 90 | `IlPutTxIHU_5_UVC_LuminanceReq` |
| 91 | `IlPutTxIHU_6_SET_DMSMonitoring` |
| 92 | `IlPutTxIHU_7_CurrentTimeMonth` |
| 93 | `IlPutTxIHU_7_CurrentTimeSecond` |
| 94 | `IlPutTxIHU_7_CurrentTimeYear` |
| 95 | `IlPutTxIHU_8_AEB_ON_OFF` |
| 96 | `IlPutTxIHU_8_CGW_BrakepedalfeelModeSetReq` |
| 97 | `IlPutTxIHU_8_CGW_Set_CSTFunctionSts` |
| 98 | `IlPutTxIHU_8_DistanceWarning_On_Off` |
| 99 | `IlPutTxIHU_8_FCW_ON_OFF` |
| 100 | `IlPutTxIHU_8_FCW_OPTION` |
| 101 | `IlPutTxIHU_8_HMAOnOffReq` |
| 102 | `IlPutTxIHU_8_LDWLKA_LaneAssit_TypeReq` |
| 103 | `IlPutTxIHU_8_LDW_LKA_SensitivityReq` |
| 104 | `IlPutTxIHU_8_SLAOnOffReq` |
| 105 | `IlPutTxIHU_8_TJA_ICA_ON_OFF` |
| 106 | `IlPutTxIHU_8_TimeGapLastSetReq` |
| 107 | `IlPutTxIHU_8_TimeGapSet1Req` |
| 108 | `IlPutTxIHU_9_IHUResolutionX` |
| 109 | `IlPutTxIHU_9_IHUResolutionY` |
| 110 | `IlPutTxIHU_APA_OP_SW` |
| 111 | `IlPutTxIHU_CST_SensitivityReq` |
| 112 | `IlPutTxIHU_ChargeModeSet` |
| 113 | `IlPutTxIHU_ChargeTimeHourSet` |
| 114 | `IlPutTxIHU_CoolantFill_Req` |
| 115 | `IlPutTxIHU_DVD_SET_IPBAssociateDriveMode` |
| 116 | `IlPutTxIHU_SetSOC` |
| 117 | `IlPutTxIHU_SetSocManage` |
| 118 | `IlPutTxIHU_Set_ADASDisplay` |
| 119 | `IlPutTxIHU_Set_Auto_HUDBrightness` |
| 120 | `IlPutTxIHU_Set_BluetoothWechart_Display` |
| 121 | `IlPutTxIHU_Set_HUDBrightness` |
| 122 | `IlPutTxIHU_Set_HUDDisplayMode` |
| 123 | `IlPutTxIHU_Set_HUDDisplayOnOff` |
| 124 | `IlPutTxIHU_Set_HUDHeight` |
| 125 | `IlPutTxIHU_Set_Navigati_OnDisplay` |
| 126 | `IlPutTxIHU_SpeechControl` |
| 127 | `IlPutTxIHU_StopChargeSW` |
| 128 | `IlPutTxIHU_TimeToStartChargeHourSet` |
| 129 | `IlPutTxIHU_TimeToStartChargeMinuteSet` |
| 130 | `IlPutTxIHU_TimeToStopChargeMinuteSet` |
| 131 | `IlPutTxIHU_WCM_DVD_NFC_Connect_BM_Addr` |
| 132 | `IlPutTxMFS_Cancel` |
| 133 | `IlPutTxMFS_Cruise_Control` |
| 134 | `IlPutTxMFS_RESPlus` |
| 135 | `IlPutTxMFS_SETMinus` |
| 136 | `IlPutTxMFS_Seepd_limit` |
| 137 | `IlPutTxMFS_Time_Gap` |
| 138 | `IlPutTxNavDistance` |
| 139 | `IlPutTxRSeatBeltBuckleSwitch` |
| 140 | `IlPutTxRefuel_Requset` |
| 141 | `IlPutTxReserved_MFS_Shift_down` |
| 142 | `IlPutTxReserved_MFS_Shift_up` |
| 143 | `IlPutTxSET_Abat_VentCMD` |
| 144 | `IlPutTxSET_Doorkonb_time` |
| 145 | `IlPutTxSET_Doorkonbmode` |
| 146 | `IlPutTxSET_DriverLumbart_FR` |
| 147 | `IlPutTxSET_DriverLumbart_UD` |
| 148 | `IlPutTxSET_DriverSeat_BackFR` |
| 149 | `IlPutTxSET_DriverSeat_FR` |
| 150 | `IlPutTxSET_DriverSeat_FrontendUD` |
| 151 | `IlPutTxSET_DriverSeat_RearendUD` |
| 152 | `IlPutTxSET_Driver_Mirror_location` |
| 153 | `IlPutTxSET_Driver_unlockmode` |
| 154 | `IlPutTxSET_FLSeatHeatVentSwReq` |
| 155 | `IlPutTxSET_FRSeatHeatVentSwReq` |
| 156 | `IlPutTxSET_FrontWindscreenHeatiReq` |
| 157 | `IlPutTxSET_IHU_ACMAXReq` |
| 158 | `IlPutTxSET_IPMAutomaticventilation` |
| 159 | `IlPutTxSET_IPMCustomairconditioning` |
| 160 | `IlPutTxSET_LRSeatHeatVentSwReq` |
| 161 | `IlPutTxSET_LeftMirrorCtrl` |
| 162 | `IlPutTxSET_Lightcontrol` |
| 163 | `IlPutTxSET_Lmirror_LR_Locaton` |
| 164 | `IlPutTxSET_Lmirror_UD_Locaton` |
| 165 | `IlPutTxSET_LowBeam_adjust` |
| 166 | `IlPutTxSET_MFS_Heat` |
| 167 | `IlPutTxSET_MFS_shake` |
| 168 | `IlPutTxSET_MirrorFlip_CFG` |
| 169 | `IlPutTxSET_MirrorFold_switch` |
| 170 | `IlPutTxSET_PAS_Switch` |
| 171 | `IlPutTxSET_PLG_Control` |
| 172 | `IlPutTxSET_PSRFCMD` |
| 173 | `IlPutTxSET_PassengerSeat_BackFR` |
| 174 | `IlPutTxSET_PassengerSeat_FR` |
| 175 | `IlPutTxSET_PassengerSeat_LegUD` |
| 176 | `IlPutTxSET_Passenger_Mirror_location` |
| 177 | `IlPutTxSET_Passenger_massage` |
| 178 | `IlPutTxSET_RRSeatHeatVentSwReq` |
| 179 | `IlPutTxSET_RearWiper_Switch` |
| 180 | `IlPutTxSET_Rearfoglight` |
| 181 | `IlPutTxSET_RightMirrorCtrl` |
| 182 | `IlPutTxSET_Rmirror_LR_Locaton` |
| 183 | `IlPutTxSET_Rmirror_UD_Locaton` |
| 184 | `IlPutTxSET_Smart_LowBeam` |
| 185 | `IlPutTxSET_Tunnel_lamp` |
| 186 | `IlPutTxSET_UnderVoltage` |
| 187 | `IlPutTxSET_Vibrationmode` |
| 188 | `IlPutTxSET_Welcome_Seat` |
| 189 | `IlPutTxSET_Wiper_Maintenance` |
| 190 | `IlPutTxSET_Wiper_Sensitivity` |
| 191 | `IlPutTxSET_massagemode` |
| 192 | `IlPutTxSet_AVASFuntion` |
| 193 | `IlPutTxSound_Options_Signal` |
| 194 | `IlPutTxWelcome_Sound_Device_Switching_Signal` |

