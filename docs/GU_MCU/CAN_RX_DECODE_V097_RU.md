# MCU V097 — decode (CanRx): все поля

Источник: `IVI_Chery_JX65-Intel_S32K144_20240904_V097.21.009.elf`.
Соглашения: [README.md](README.md).

Ниже — каждый слот `CanRxId0` с полями `_c_<имя>_msgTypeTag`.

## Оглавление по CAN ID

| CAN ID | DLC | Сообщение | Полей |
|---|---:|---|---:|
| `0x0FA` | 7 | `HCU_2_G` | 16 |
| `0x127` | 8 | `CGW_HCU_3_G` | 12 |
| `0x278` | 4 | `AVM_APA_3_CAN3ToCAN4_Reserved` | 10 |
| `0x280` | 2 | `HCU_EMS_2_G` | 3 |
| `0x2C0` | 6 | `ICM_A` | 8 |
| `0x2E9` | 6 | `OBC_3` | 9 |
| `0x301` | 8 | `CGW_ICM_1` | 15 |
| `0x305` | 0 | `—` | 0 |
| `0x307` | 6 | `CGW_PLG_1` | 9 |
| `0x313` | 7 | `BMS_5` | 9 |
| `0x320` | 8 | `CGW_CEM_RADAR_1` | 18 |
| `0x323` | 6 | `SRR_1` | 18 |
| `0x340` | 0 | `—` | 0 |
| `0x358` | 5 | `CGW_EMS_1` | 7 |
| `0x380` | 6 | `BMS_8` | 9 |
| `0x391` | 4 | `CGW_ICM_2` | 14 |
| `0x392` | 1 | `AVAS_1` | 3 |
| `0x3A8` | 4 | `YAS_1` | 4 |
| `0x3B8` | 4 | `WCM_1` | 9 |
| `0x401` | 4 | `CGW_YAS_2` | 4 |
| `0x40A` | 5 | `CGW_ZDC_RADAR_2_Reserved` | 10 |
| `0x414` | 7 | `CGW_HCU_4_G` | 12 |
| `0x416` | 6 | `CGW_CEM_PEPS` | 8 |
| `0x41A` | 8 | `CGW_CEM_ALM_1` | 23 |
| `0x421` | 2 | `CGW_IPB_ESP_15` | 5 |
| `0x42A` | 8 | `CGW_EMS_4` | 10 |
| `0x42B` | 8 | `CGW_EMS_1_G` | 20 |
| `0x430` | 8 | `CGW_BMS_24` | 10 |
| `0x436` | 4 | `GSM_1` | 9 |
| `0x43B` | 6 | `CGW_ABS_ESP_G` | 19 |
| `0x440` | 3 | `CGW_EMS_4_G` | 6 |
| `0x449` | 7 | `CGW_ICM_6` | 12 |
| `0x44F` | 7 | `CGW_ABS_ESP_5` | 11 |
| `0x452` | 3 | `RLC_1` | 5 |
| `0x457` | 8 | `CGW_ICM_7` | 11 |
| `0x460` | 1 | `AVM_APA_2_CAN3ToCAN4_Reserved` | 6 |
| `0x470` | 8 | `CGW_CEM_IPM` | 32 |
| `0x475` | 8 | `CGW_CEM_BCM_5` | 15 |
| `0x476` | 1 | `TBOX_3` | 2 |
| `0x480` | 8 | `HUD_2` | 9 |
| `0x490` | 8 | `CGW_ICM_3_Reserved` | 9 |
| `0x497` | 6 | `CGW_ICM_4` | 12 |
| `0x49F` | 7 | `CGW_CEM_IPM_3` | 9 |
| `0x4B2` | 8 | `CGW_ABS_ESP_1` | 15 |
| `0x4D9` | 6 | `CGW_PM25_1` | 9 |
| `0x4E0` | 7 | `CGW_RBCM_1` | 17 |
| `0x4E5` | 2 | `CGW_TCU_G` | 5 |
| `0x4EE` | 7 | `CEM_FRAG` | 18 |
| `0x4F0` | 1 | `CEM_RLHS` | 5 |
| `0x508` | 4 | `HUD_1` | 12 |
| `0x51A` | 8 | `CGW_FRM_3` | 24 |
| `0x51B` | 8 | `CGW_FCM_2` | 26 |
| `0x522` | 7 | `CGW_ABS_ESP_3` | 9 |
| `0x52C` | 4 | `CGW_CEM_BCM_4` | 9 |
| `0x52E` | 4 | `CGW_ABM_1_G` | 6 |
| `0x530` | 8 | `BMS_9` | 8 |
| `0x535` | 6 | `BMS_10` | 6 |
| `0x53A` | 4 | `MFS_3` | 16 |
| `0x53C` | 8 | `BMS_11` | 8 |
| `0x560` | 4 | `CGW_SAS_1_G` | 8 |
| `0x565` | 4 | `BMS_20` | 4 |
| `0x57E` | 7 | `TBOX_4` | 11 |
| `0x58D` | 8 | `CGW_CEM_BCM_6` | 30 |
| `0x59C` | 8 | `CGW_CEM_BCM_7` | 18 |
| `0x5A8` | 2 | `CGW_CEM_SRF` | 4 |
| `0x5A9` | 5 | `CGW_DHM_1` | 7 |
| `0x5C0` | 2 | `CGW_EPS_1` | 4 |
| `0x5C4` | 4 | `CGW_CEM_BCM_1` | 20 |
| `0x5D4` | 8 | `CGW_CEM_BCM_2` | 48 |
| `0x5E0` | 8 | `CGW_CEM_Reason_Feedback` | 14 |
| `0x5E3` | 3 | `CGW_CEM_BCM_13_Reserved` | 3 |
| `0x5ED` | 1 | `CGW_CEM_DHM_Control` | 4 |
| `0x5EE` | 8 | `CGW_CEM_AQS` | 14 |
| `0x5FE` | 1 | `CGW_WSD_1` | 4 |
| `0x5FF` | 6 | `CGW_CLM_UVC` | 10 |
| `0x74A` | 8 | `HCU_1_G` | 13 |
| `0x7DF` | 7 | `CGW_CEM_BCM_3` | 18 |
| `0x7FF` | 1 | `TEST_MSG_FOR_FACTORY` | 1 |

---

## `0x0FA` — `HCU_2_G`

- DLC (CanRxDataLen): **7**
- Буфер: `HCU_2_G` @ `0x20005DE0`
- DWARF: `_c_HCU_2_G_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `HCU_RangeAval_1` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `HCU_EnergyFlow` | байт 1, биты 2…6 | 5 | `d[1][2:6]` |
| `unused1` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `HCU_RangeAval_0` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused2` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused3` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `HCU_SetSOCFed` | байт 4, биты 1…3 | 3 | `d[4][1:3]` |
| `unused4` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `HCU_RegenerateLevel` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `unused5` | байт 5, бит 2 | 1 | `d[5][2:2]` |
| `HCU_SocManageFed` | байт 5, биты 3…5 | 3 | `d[5][3:5]` |
| `unused6` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `unused7` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `HCU_2_G_ChrgnFctMemSt` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `unused8` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |

## `0x127` — `CGW_HCU_3_G`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_HCU_3_G` @ `0x20005DD0`
- DWARF: `_c_CGW_HCU_3_G_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `HCU_3_G_SumFuCns_1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused1` | байт 2, биты 0…6 | 7 | `d[2][0:6]` |
| `HCU_3_G_SumFuCns_0` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `HCU_HundECAver_1` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `HCU_HundECHis_1` | байт 4, биты 0…6 | 7 | `d[4][0:6]` |
| `HCU_HundECAver_0` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `unused2` | байт 5, биты 0…5 | 6 | `d[5][0:5]` |
| `HCU_HundECHis_0` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `HCU_3_G_SumElecCns_1` | байт 6, биты 0…2 | 3 | `d[6][0:2]` |
| `unused3` | байт 6, биты 3…7 | 5 | `d[6][3:7]` |
| `HCU_3_G_SumElecCns_0` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x278` — `AVM_APA_3_CAN3ToCAN4_Reserved`

- DLC (CanRxDataLen): **4**
- Буфер: `AVM_APA_3_CAN3ToCAN4_Reserved` @ `0x20005E30`
- DWARF: `_c_AVM_APA_3_CAN3ToCAN4_Reserved_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `APA_3AVMDisplaySts` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `unused0` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `AVM_APA_SystemSts` | байт 2, биты 0…2 | 3 | `d[2][0:2]` |
| `unused2` | байт 2, биты 3…5 | 3 | `d[2][3:5]` |
| `APA_3AVMFeedbackSts_RemoteMode` | байт 2, бит 6 | 1 | `d[2][6:6]` |
| `AVM_FactoryMode` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `unused3` | байт 3, биты 0…2 | 3 | `d[3][0:2]` |
| `APA_Parking_Space_Search_Sts` | байт 3, бит 3 | 1 | `d[3][3:3]` |
| `unused4` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |

## `0x280` — `HCU_EMS_2_G`

- DLC (CanRxDataLen): **2**
- Буфер: `HCU_EMS_2_G` @ `0x20005DCC`
- DWARF: `_c_HCU_EMS_2_G_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CruiseLimitSpeedValue_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `LimitSpeedSts` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `CruiseLimitSpeedValue_0` | байт 1, биты 3…7 | 5 | `d[1][3:7]` |

## `0x2C0` — `ICM_A`

- DLC (CanRxDataLen): **6**
- Буфер: `ICM_A` @ `0x20005E78`
- DWARF: `_c_ICM_A_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `ICM_6_SumTrip_2` | байт 3, биты 0…2 | 3 | `d[3][0:2]` |
| `unused3` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |
| `ICM_6_SumTrip_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused4` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `ICM_6_SumTrip_0` | байт 5, биты 2…7 | 6 | `d[5][2:7]` |

## `0x2E9` — `OBC_3`

- DLC (CanRxDataLen): **6**
- Буфер: `OBC_3` @ `0x20005DC4`
- DWARF: `_c_OBC_3_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `OBC_CC_ConnectSts` | байт 4, биты 1…2 | 2 | `d[4][1:2]` |
| `unused5` | байт 4, биты 3…7 | 5 | `d[4][3:7]` |
| `OBC_DischgSts` | байт 5, биты 0…2 | 3 | `d[5][0:2]` |
| `unused6` | байт 5, биты 3…7 | 5 | `d[5][3:7]` |

## `0x301` — `CGW_ICM_1`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_ICM_1` @ `0x20005D08`
- DWARF: `_c_CGW_ICM_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_1_DisplayVehicleSpeed_1` | байт 0, биты 0…4 | 5 | `d[0][0:4]` |
| `ICM_1_RFSeatBeltWarningSts` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `ICM_1_RRSeatBeltWarningSts` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `ICM_1_RMSeatBeltWarningSts` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `ICM_1_DisplayVehicleSpeed_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused0` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused1` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `ICM_1_DriverSeatBeltWarningSts` | байт 3, бит 1 | 1 | `d[3][1:1]` |
| `ICM_1_PassengerSeatBeltWarningSts` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `unused2` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |
| `ICM_1_FuelLevel` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `ICM_1_TotalOdometer_Km_2` | байт 5, биты 0…3 | 4 | `d[5][0:3]` |
| `unused3` | байт 5, биты 4…7 | 4 | `d[5][4:7]` |
| `ICM_1_TotalOdometer_Km_1` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `ICM_1_TotalOdometer_Km_0` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x305` — `—`

- DLC (CanRxDataLen): **0**
- Буфер: `—` (нет)
- DWARF: нет структуры / пустой слот

## `0x307` — `CGW_PLG_1`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_PLG_1` @ `0x20005C54`
- DWARF: `_c_CGW_PLG_1_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `PLG_1_RearDoorStatus` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `unused0` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `PLG_1_RearDoorMoveDir` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `unused3` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `unused4` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused5` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `PLG_1_SAS_Sts` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

## `0x313` — `BMS_5`

- DLC (CanRxDataLen): **7**
- Буфер: `BMS_5` @ `0x20005E1C`
- DWARF: `_c_BMS_5_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `BMSH_SOCDisp_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `BMSH_SOCDisp_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused0` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_PackRemainEnergy_1` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `unused1` | байт 3, биты 2…7 | 6 | `d[3][2:7]` |
| `BMSH_PackRemainEnergy_0` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `BMSH_PackPowerRealTime_1` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused2` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `BMSH_PackPowerRealTime_0` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |

## `0x320` — `CGW_CEM_RADAR_1`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_RADAR_1` @ `0x20005CCC`
- DWARF: `_c_CGW_CEM_RADAR_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_RAD1_LHRRadarSensorDistance` | байт 0, биты 0…5 | 6 | `d[0][0:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `CEM_RAD1_RHMRRadarSensorDistance` | байт 1, биты 0…5 | 6 | `d[1][0:5]` |
| `unused1` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `CEM_RAD1_LHMRRadarSensorDistance` | байт 2, биты 0…5 | 6 | `d[2][0:5]` |
| `unused2` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `CEM_RAD1_RHRRadarSensorDistance` | байт 3, биты 0…5 | 6 | `d[3][0:5]` |
| `unused3` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `CEM_RAD1_LHFRadarSensorDistance` | байт 4, биты 0…4 | 5 | `d[4][0:4]` |
| `unused4` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `CEM_RAD1_RHFRadarSensorDistance` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `CEM_RAD1_Pas_Switch` | байт 5, бит 5 | 1 | `d[5][5:5]` |
| `unused5` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `CEM_RAD1_RHMFRadarSensorDistance` | байт 6, биты 0…4 | 5 | `d[6][0:4]` |
| `CEM_RAD1_AudibleBeepRate` | байт 6, биты 5…7 | 3 | `d[6][5:7]` |
| `CEM_RAD1_LHMFRadarSensorDistance` | байт 7, биты 0…4 | 5 | `d[7][0:4]` |
| `CEM_RAD1_RadarWorkSts` | байт 7, бит 5 | 1 | `d[7][5:5]` |
| `CEM_RAD1_RadarDetectSts` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

## `0x323` — `SRR_1`

- DLC (CanRxDataLen): **6**
- Буфер: `SRR_1` @ `0x20005C84`
- DWARF: `_c_SRR_1_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SRR_1_SystemState` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `SRR_1_BSDState` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `SRR_1_RCTAState` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `SRR_1_BSDWarningLeft` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `SRR_1_BSDWarningRignt` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `SRR_1_DOWSts` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `SRR_1_RCWWarning` | байт 1, биты 1…2 | 2 | `d[1][1:2]` |
| `SRR_1_RCWSts` | байт 1, бит 3 | 1 | `d[1][3:3]` |
| `unused0` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `SRR_1_RCTAWarningRight` | байт 1, бит 6 | 1 | `d[1][6:6]` |
| `SRR_1_RCTAWarningLeft` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `unused1` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `SRR_1_DOWWarningLeft` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `SRR_1_DOWWarningRight` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `unused2` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `SRR_1_MessageCounter` | байт 4, биты 0…3 | 4 | `d[4][0:3]` |
| `unused3` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `SRR_1_Checksum` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

## `0x340` — `—`

- DLC (CanRxDataLen): **0**
- Буфер: `—` (нет)
- DWARF: нет структуры / пустой слот

## `0x358` — `CGW_EMS_1`

- DLC (CanRxDataLen): **5**
- Буфер: `CGW_EMS_1` @ `0x20005BF4`
- DWARF: `_c_CGW_EMS_1_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `EMS_1_GasPedalPosition` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused3` | байт 4, биты 0…4 | 5 | `d[4][0:4]` |
| `EMS_1_CruiseControlStatus` | байт 4, биты 5…6 | 2 | `d[4][5:6]` |
| `EMS_1_GasPedalPositionInvalidData` | байт 4, бит 7 | 1 | `d[4][7:7]` |

## `0x380` — `BMS_8`

- DLC (CanRxDataLen): **6**
- Буфер: `BMS_8` @ `0x20005E14`
- DWARF: `_c_BMS_8_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_LeftChargeTime_1` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused3` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `BMS_8_CC2Sts` | байт 4, бит 1 | 1 | `d[4][1:1]` |
| `BMS_8_PackDCChargingSt` | байт 4, биты 2…5 | 4 | `d[4][2:5]` |
| `BMSH_LeftChargeTime_0` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `BMSH_SOH` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

## `0x391` — `CGW_ICM_2`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_ICM_2` @ `0x20005D04`
- DWARF: `_c_CGW_ICM_2_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_2_STAT_Chime` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `ICM_2_AirBagLampFailSts` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused0` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `ICM_2_DriverSeatBeltWarningSts` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `ICM_2_PassengerSeatBeltWarningSts` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `unused1` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `ICM_2_DISFail` | байт 2, бит 2 | 1 | `d[2][2:2]` |
| `unused2` | байт 2, бит 3 | 1 | `d[2][3:3]` |
| `ICM_2_RSeatBeltBuckleSwitchSts` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `unused3` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `ICM_2_RLSeatBeltWarningSts` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `ICM_2_RRSeatBeltWarningSts` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `ICM_2_RMSeatBeltWarningSts` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `unused4` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |

## `0x392` — `AVAS_1`

- DLC (CanRxDataLen): **1**
- Буфер: `AVAS_1` @ `0x20005DC0`
- DWARF: `_c_AVAS_1_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `AVAS_FunctionSts` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `unused1` | байт 0, биты 5…7 | 3 | `d[0][5:7]` |

## `0x3A8` — `YAS_1`

- DLC (CanRxDataLen): **4**
- Буфер: `YAS_1` @ `0x20005E64`
- DWARF: `_c_YAS_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `YAS_1_LateraAccaleleration_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `YAS_1_LateraAccaleleration_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |

## `0x3B8` — `WCM_1`

- DLC (CanRxDataLen): **4**
- Буфер: `WCM_1` @ `0x20005C18`
- DWARF: `_c_WCM_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `WCM_WirelessChargingSetStatus` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `WCM_WirelessChargingStatus` | байт 0, биты 1…4 | 4 | `d[0][1:4]` |
| `WCM_PhoneDetectionStatus` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `Enter_super_fast_charge` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `WCM_Electricity_integer` | байт 2, биты 0…6 | 7 | `d[2][0:6]` |
| `unused1` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `WCM_Electricity_decimal` | байт 3, биты 0…6 | 7 | `d[3][0:6]` |
| `unused2` | байт 3, бит 7 | 1 | `d[3][7:7]` |

## `0x401` — `CGW_YAS_2`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_YAS_2` @ `0x20005C6C`
- DWARF: `_c_CGW_YAS_2_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `YAS_2_LongitudinalAcceleration_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `YAS_2_LongitudinalAcceleration_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |

## `0x40A` — `CGW_ZDC_RADAR_2_Reserved`

- DLC (CanRxDataLen): **5**
- Буфер: `CGW_ZDC_RADAR_2_Reserved` @ `0x20005BEC`
- DWARF: `_c_CGW_ZDC_RADAR_2_Reserved_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `RAD2_RHSRRadarSensorDistance` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `RAD2_LHSRRadarSensorDistance` | байт 1, биты 0…6 | 7 | `d[1][0:6]` |
| `unused1` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `unused2` | байт 2, бит 0 | 1 | `d[2][0:0]` |
| `RAD2_RHSFRadarSensorDistance` | байт 2, биты 1…7 | 7 | `d[2][1:7]` |
| `RAD2_LHSFRadarSensorDistance` | байт 3, биты 0…6 | 7 | `d[3][0:6]` |
| `unused3` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `RAD2_Radar_FunctionModel_Status` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `unused4` | байт 4, биты 3…7 | 5 | `d[4][3:7]` |

## `0x414` — `CGW_HCU_4_G`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_HCU_4_G` @ `0x20005DD8`
- DWARF: `_c_CGW_HCU_4_G_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…6 | 7 | `d[1][0:6]` |
| `FuelTankLidSts` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `HCU_4_G_AvgFuCns_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `HCU_4_G_AvgElecCns_1` | байт 3, биты 0…6 | 7 | `d[3][0:6]` |
| `HCU_4_G_AvgFuCns_0` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `HCU_4_G_AvgEnergyCns_1` | байт 4, биты 0…3 | 4 | `d[4][0:3]` |
| `HCU_4_G_AvgElecCns_0` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `HCU_4_G_SumEgyCns_1` | байт 5, биты 0…2 | 3 | `d[5][0:2]` |
| `HCU_4_G_AvgEnergyCns_0` | байт 5, биты 3…7 | 5 | `d[5][3:7]` |
| `unused2` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `HCU_4_G_SumEgyCns_0` | байт 6, биты 2…7 | 6 | `d[6][2:7]` |

## `0x416` — `CGW_CEM_PEPS`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_CEM_PEPS` @ `0x20005C4C`
- DWARF: `_c_CGW_CEM_PEPS_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `CEM_PEPS_Polling_Sts` | байт 5, бит 5 | 1 | `d[5][5:5]` |
| `unused6` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |

## `0x41A` — `CGW_CEM_ALM_1`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_ALM_1` @ `0x20005C7C`
- DWARF: `_c_CGW_CEM_ALM_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_ALM_1_STAT_DriveApiluminance_1` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `CEM_ALM_1_STAT_64Colour` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `CEM_ALM_1_STAT_ControlSwitch` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `CEM_ALM_1_STAT_StaticEffect` | байт 1, биты 2…4 | 3 | `d[1][2:4]` |
| `CEM_ALM_1_STAT_PM2_5Monitoring` | байт 1, биты 5…6 | 2 | `d[1][5:6]` |
| `CEM_ALM_1_STAT_DriveApiluminance_0` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `CEM_ALM_1_STAT_Apiluminance` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `CEM_ALM_1_STAT_Static_Colour` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `unused0` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `CEM_ALM_1_SceneMode_ControlSwitch` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `CEM_ALM_1_STAT_DMSMonitoring` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `CEM_ALM_1_STAT_Music` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `CEM_ALM_1_STAT_AssociatedWithDriverMode` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `CEM_ALM_1_STAT_WelcomeWaterLamp` | байт 4, биты 4…5 | 2 | `d[4][4:5]` |
| `CEM_ALM_1_PersonalSetSts` | байт 4, бит 6 | 1 | `d[4][6:6]` |
| `unused1` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `unused2` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `CEM_ALM_1_Wash_Car_Status` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `CEM_ALM_1_Seat_Set_Pop_Up` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `CEM_ALM_1_Seat_Set_Status` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `CEM_ALM_1_PersonalSeatEn` | байт 7, биты 0…1 | 2 | `d[7][0:1]` |
| `CEM_ALM_1_PersonalBeamEn` | байт 7, биты 2…3 | 2 | `d[7][2:3]` |
| `CEM_ALM_1_DeletePeronalSet_FB` | байт 7, биты 4…7 | 4 | `d[7][4:7]` |

## `0x421` — `CGW_IPB_ESP_15`

- DLC (CanRxDataLen): **2**
- Буфер: `CGW_IPB_ESP_15` @ `0x20005E2C`
- DWARF: `_c_CGW_IPB_ESP_15_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `CST_SensitivitySts` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `BrakepedalFeelSts` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `CST_Status` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |

## `0x42A` — `CGW_EMS_4`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_EMS_4` @ `0x20005D2C`
- DWARF: `_c_CGW_EMS_4_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…5 | 6 | `d[1][0:5]` |
| `EMS_4_EngineSts` | байт 1, бит 6 | 1 | `d[1][6:6]` |
| `unused2` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `unused3` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused4` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused5` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused6` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused7` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `EMS_4_IntakeAirPressure` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x42B` — `CGW_EMS_1_G`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_EMS_1_G` @ `0x20005C9C`
- DWARF: `_c_CGW_EMS_1_G_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `EMS1G_GPFWarning` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `unused1` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `EMS1G_ISS_Sts` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `EMS1G_CruiseControlStsFordisplay` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused2` | байт 1, биты 2…7 | 6 | `d[1][2:7]` |
| `EMS1G_EngineCoolantTemperture` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `EMS1G_FuelRollingCounter` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `EMS1G_EMS1G_EngineSpeed_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `EMS1G_ISS_Sts_GS` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `EMS1G_EMS1G_EngineSpeed_0` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `EMS1G_TargetGearPosition_1` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `unused3` | байт 6, биты 2…5 | 4 | `d[6][2:5]` |
| `EMS1G_EngineSpeedValidData` | байт 6, бит 6 | 1 | `d[6][6:6]` |
| `unused4` | байт 6, бит 7 | 1 | `d[6][7:7]` |
| `unused5` | байт 7, биты 0…1 | 2 | `d[7][0:1]` |
| `EMS1G_EngineSts` | байт 7, бит 2 | 1 | `d[7][2:2]` |
| `unused6` | байт 7, биты 3…4 | 2 | `d[7][3:4]` |
| `EMS1G_IMMOCodeWarningLightSts` | байт 7, биты 5…6 | 2 | `d[7][5:6]` |
| `EMS1G_TargetGearPosition_0` | байт 7, бит 7 | 1 | `d[7][7:7]` |

## `0x430` — `CGW_BMS_24`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_BMS_24` @ `0x20005DF0`
- DWARF: `_c_CGW_BMS_24_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `BMSH_BatteryCurrent_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_BatteryCurrent_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `BMSH_BattVolt_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `BMSH_BattVolt_0` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused2` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused3` | байт 7, биты 0…1 | 2 | `d[7][0:1]` |
| `BMSH_PackChargingThermalSt` | байт 7, биты 2…4 | 3 | `d[7][2:4]` |
| `unused4` | байт 7, биты 5…7 | 3 | `d[7][5:7]` |

## `0x436` — `GSM_1`

- DLC (CanRxDataLen): **4**
- Буфер: `GSM_1` @ `0x20005BD0`
- DWARF: `_c_GSM_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `GSM_CHKSM_GSM_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused0` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `GSM_ALIVE_GSM_1` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `GSM_GearShiftPos` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `GSM_GearShiftPosInverse` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `GSM_STAT_ParkButton` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `GSM_STAT_ShifterLeverFault` | байт 3, биты 2…4 | 3 | `d[3][2:4]` |
| `unused1` | байт 3, бит 5 | 1 | `d[3][5:5]` |
| `ACC_Cruise_Control` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |

## `0x43B` — `CGW_ABS_ESP_G`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_ABS_ESP_G` @ `0x20005E68`
- DWARF: `_c_CGW_ABS_ESP_G_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ESP_G_VDCActive` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `ESP_G_TCSActive` | байт 0, бит 1 | 1 | `d[0][1:1]` |
| `ESP_G_VDCFailSts` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `ESP_G_TCSFailSts` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `unused0` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `ESP_G_ABSFailSts` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `unused1` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused2` | байт 1, биты 0…5 | 6 | `d[1][0:5]` |
| `ESP_G_ESPoffSwitchSts` | байт 1, бит 6 | 1 | `d[1][6:6]` |
| `unused3` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `unused4` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused5` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused6` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused7` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `ESP_G_HDCFailSts` | байт 5, бит 2 | 1 | `d[5][2:2]` |
| `ESP_G_AVHActive` | байт 5, бит 3 | 1 | `d[5][3:3]` |
| `unused8` | байт 5, бит 4 | 1 | `d[5][4:4]` |
| `ESP_G_AVHStandby` | байт 5, бит 5 | 1 | `d[5][5:5]` |
| `unused9` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |

## `0x440` — `CGW_EMS_4_G`

- DLC (CanRxDataLen): **3**
- Буфер: `CGW_EMS_4_G` @ `0x20005E38`
- DWARF: `_c_CGW_EMS_4_G_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `FuelTankLidSystemFailureSts` | байт 2, бит 2 | 1 | `d[2][2:2]` |
| `FuelTankPressureConditionReached` | байт 2, биты 3…4 | 2 | `d[2][3:4]` |
| `unused3` | байт 2, биты 5…7 | 3 | `d[2][5:7]` |

## `0x449` — `CGW_ICM_6`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_ICM_6` @ `0x20005D3C`
- DWARF: `_c_CGW_ICM_6_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_6_Trip1_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `ICM_6_Display_1` | байт 1, биты 0…5 | 6 | `d[1][0:5]` |
| `ICM_6_Trip1_0` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `ICM_6_FuelRollingCounter_1` | байт 2, биты 0…5 | 6 | `d[2][0:5]` |
| `ICM_6_Display_0` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `ICM_6_Maintenance_tips_2` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `ICM_6_FuelRollingCounter_0` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `ICM_6_Maintenance_tips_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `ICM_6_Average_fuel_consumption_1` | байт 5, биты 0…5 | 6 | `d[5][0:5]` |
| `ICM_6_Maintenance_tips_0` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `unused0` | байт 6, биты 0…5 | 6 | `d[6][0:5]` |
| `ICM_6_Average_fuel_consumption_0` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |

## `0x44F` — `CGW_ABS_ESP_5`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_ABS_ESP_5` @ `0x20005BE0`
- DWARF: `_c_CGW_ABS_ESP_5_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ESP_5_LHRPulseCounter_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused0` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `ESP_5_LHRPulseCounter_0` | байт 1, биты 3…7 | 5 | `d[1][3:7]` |
| `ESP_5_RHRPulseCounter_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `ESP_5_RHFPulseCounter_2` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `unused1` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `ESP_5_RHRPulseCounter_0` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |
| `ESP_5_RHFPulseCounter_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `ESP_5_LHFPulseCounter_1` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `ESP_5_RHFPulseCounter_0` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `ESP_5_LHFPulseCounter_0` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |

## `0x452` — `RLC_1`

- DLC (CanRxDataLen): **3**
- Буфер: `RLC_1` @ `0x20005E58`
- DWARF: `_c_RLC_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `LightShowSts` | байт 2, биты 2…6 | 5 | `d[2][2:6]` |
| `unused3` | байт 2, бит 7 | 1 | `d[2][7:7]` |

## `0x457` — `CGW_ICM_7`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_ICM_7` @ `0x20005D34`
- DWARF: `_c_CGW_ICM_7_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_7_InfoDisplay` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `ICM_7_Drivingtime2_1` | байт 2, биты 0…4 | 5 | `d[2][0:4]` |
| `unused1` | байт 2, биты 5…7 | 3 | `d[2][5:7]` |
| `ICM_7_Drivingtime2_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `ICM_7_Average_fuel_consumption2` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused2` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `ICM_7_Drvingtime1_1` | байт 6, биты 0…5 | 6 | `d[6][0:5]` |
| `ICM_7_EPBWarningLampSts` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `unused3` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `ICM_7_Drvingtime1_0` | байт 7, биты 4…7 | 4 | `d[7][4:7]` |

## `0x460` — `AVM_APA_2_CAN3ToCAN4_Reserved`

- DLC (CanRxDataLen): **1**
- Буфер: `AVM_APA_2_CAN3ToCAN4_Reserved` @ `0x20005E34`
- DWARF: `_c_AVM_APA_2_CAN3ToCAN4_Reserved_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `APA_2_AVMFaultStatusCameraFront` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `APA_2_AVMFaultStatusCameraLeft` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `APA_2_AVMFaultStatusCameraRear` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `APA_2_AVMFaultStatusCameraRight` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `APA_2_AVMStatusFault` | байт 0, бит 7 | 1 | `d[0][7:7]` |

## `0x470` — `CGW_CEM_IPM`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_IPM` @ `0x20005CA4`
- DWARF: `_c_CGW_CEM_IPM_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_IPM_FLTempsts_1` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `CEM_IPM_FRTempsts` | байт 0, биты 2…7 | 6 | `d[0][2:7]` |
| `CEM_IPM_FrontBlowSpdCtrlsts` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `CEM_IPM_FLTempsts_0` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `unused0` | байт 2, бит 0 | 1 | `d[2][0:0]` |
| `CEM_IPM_FrontOFFSts` | байт 2, бит 1 | 1 | `d[2][1:1]` |
| `CEM_IPM_FrontBlowModeSts` | байт 2, биты 2…4 | 3 | `d[2][2:4]` |
| `CEM_IPM_ACStatus` | байт 2, бит 5 | 1 | `d[2][5:5]` |
| `CEM_IPM_RecyMode` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `CEM_IPM_RearTempsts` | байт 3, биты 0…5 | 6 | `d[3][0:5]` |
| `CEM_IPM_RearDefrosts` | байт 3, бит 6 | 1 | `d[3][6:6]` |
| `CEM_IPM_RearOFFsts` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `CEM_IPM_TempknobRollingCounter_1` | байт 4, биты 0…3 | 4 | `d[4][0:3]` |
| `CEM_IPM_RearBlowSpdCtrlSts` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |
| `CEM_IPM_RearAutoACSts` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `CEM_IPM_RearBlowModeSts` | байт 5, биты 1…2 | 2 | `d[5][1:2]` |
| `CEM_IPM_FrontAutoACSts` | байт 5, бит 3 | 1 | `d[5][3:3]` |
| `CEM_IPM_SyncSts` | байт 5, бит 4 | 1 | `d[5][4:4]` |
| `CEM_IPM_AC_DisplaySts` | байт 5, бит 5 | 1 | `d[5][5:5]` |
| `unused1` | байт 5, бит 6 | 1 | `d[5][6:6]` |
| `CEM_IPM_TempknobRollingCounter_0` | байт 5, бит 7 | 1 | `d[5][7:7]` |
| `CEM_IPM_BT_Reduce_Wind_SpeedSts` | байт 6, бит 0 | 1 | `d[6][0:0]` |
| `CEM_IPM_Blower_DelaySts` | байт 6, бит 1 | 1 | `d[6][1:1]` |
| `CEM_IPM_First_BlowingSts` | байт 6, бит 2 | 1 | `d[6][2:2]` |
| `CEM_IPM_Automatic_Ventilation` | байт 6, бит 3 | 1 | `d[6][3:3]` |
| `unused2` | байт 6, бит 4 | 1 | `d[6][4:4]` |
| `CEM_IPM_Custom_Air_Conditioning` | байт 6, биты 5…6 | 2 | `d[6][5:6]` |
| `CEM_IPM_PM25_Detect` | байт 6, бит 7 | 1 | `d[6][7:7]` |
| `CEM_IPM_FLSeatHeatVentSwSts` | байт 7, биты 0…2 | 3 | `d[7][0:2]` |
| `CEM_IPM_FRSeatHeatVentSwSts` | байт 7, биты 3…5 | 3 | `d[7][3:5]` |
| `unused3` | байт 7, бит 6 | 1 | `d[7][6:6]` |
| `CEM_IPM_AnionPurify` | байт 7, бит 7 | 1 | `d[7][7:7]` |

## `0x475` — `CGW_CEM_BCM_5`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_BCM_5` @ `0x20005CE4`
- DWARF: `_c_CGW_CEM_BCM_5_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_5_TirePositionWarning_RFTyre_1` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `CEM_5_TirePositionWarning_LFTyre` | байт 0, биты 1…3 | 3 | `d[0][1:3]` |
| `CEM_5_TirePressureWarningLampSts` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `CEM_5_WarningBuzzerSts` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `CEM_5_TirePressureSystemFailSts` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `CEM_5_TirePositionWarning_RRTyre` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `CEM_5_TirePositionWarning_LRTyre` | байт 1, биты 3…5 | 3 | `d[1][3:5]` |
| `CEM_5_TirePositionWarning_RFTyre_0` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `CEM_5_TyrePosition` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `CEM_5_Not_Used` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `CEM_5_TyreTemperature` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `CEM_5_LFTyrePressure` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `CEM_5_RFTyrePressure` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `CEM_5_LRTyrePressure` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `CEM_5_RRTyrePressure` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x476` — `TBOX_3`

- DLC (CanRxDataLen): **1**
- Буфер: `TBOX_3` @ `0x20005C78`
- DWARF: `_c_TBOX_3_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `TBOX_3_BatteryPowerLimit` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `unused0` | байт 0, биты 2…7 | 6 | `d[0][2:7]` |

## `0x480` — `HUD_2`

- DLC (CanRxDataLen): **8**
- Буфер: `HUD_2` @ `0x20005CDC`
- DWARF: `_c_HUD_2_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `HUD_2_F_DL` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `HUD_2_PCItype` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `HUD_2_DATA1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `HUD_2_DATA2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `HUD_2_DATA3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `HUD_2_DATA4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `HUD_2_DATA5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `HUD_2_DATA6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `HUD_2_DATA7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x490` — `CGW_ICM_3_Reserved`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_ICM_3_Reserved` @ `0x20005CB4`
- DWARF: `_c_CGW_ICM_3_Reserved_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_3_F_DL` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `ICM_3_PCItype` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `ICM_3_DATA1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `ICM_3_DATA2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `ICM_3_DATA3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `ICM_3_DATA4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `ICM_3_DATA5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `ICM_3_DATA6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `ICM_3_DATA7` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x497` — `CGW_ICM_4`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_ICM_4` @ `0x20005CAC`
- DWARF: `_c_CGW_ICM_4_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ICM_4_AverageFuelConsume_1` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `ICM_4_Brake_Fuel_Level` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `ICM_4_Engine_Oil_Pressure` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `ICM_4_ICMLanguageSet` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `ICM_4_AverageFuelConsume_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `ICM_4_DistenceToEmpty_Km_1` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `ICM_4_BrightnessFed` | байт 2, биты 2…5 | 4 | `d[2][2:5]` |
| `unused0` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `ICM_4_DistenceToEmpty_Km_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `ICM_4_AverageVehicleSpeed_1` | байт 4, биты 0…4 | 5 | `d[4][0:4]` |
| `unused1` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `ICM_4_AverageVehicleSpeed_0` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

## `0x49F` — `CGW_CEM_IPM_3`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_CEM_IPM_3` @ `0x20005C70`
- DWARF: `_c_CGW_CEM_IPM_3_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…4 | 5 | `d[4][0:4]` |
| `CEM_IPM_3_ACMAXReq_Sts` | байт 4, биты 5…6 | 2 | `d[4][5:6]` |
| `unused5` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `unused6` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `CEM_IPM_3_ExternalTemperatureRaw` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |

## `0x4B2` — `CGW_ABS_ESP_1`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_ABS_ESP_1` @ `0x20005C5C`
- DWARF: `_c_CGW_ABS_ESP_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `ESP_1_VehicleSpeedVSOSig_1` | байт 3, биты 0…4 | 5 | `d[3][0:4]` |
| `unused3` | байт 3, бит 5 | 1 | `d[3][5:5]` |
| `ESP_1_VehicleSpeedVSOSigValidData` | байт 3, бит 6 | 1 | `d[3][6:6]` |
| `ESP_1_AEBdecActive` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `ESP_1_VehicleSpeedVSOSig_0` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `ESP_1_Checksum` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused4` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `ESP_1_HDCCtrlSts` | байт 6, биты 4…5 | 2 | `d[6][4:5]` |
| `unused5` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `unused6` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `ESP_1_VDCControlSts` | байт 7, бит 4 | 1 | `d[7][4:4]` |
| `unused7` | байт 7, биты 5…7 | 3 | `d[7][5:7]` |

## `0x4D9` — `CGW_PM25_1`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_PM25_1` @ `0x20005C44`
- DWARF: `_c_CGW_PM25_1_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `PM2_5_Indensity_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `PM2_5_Indensity_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `PM2_5_Outdensity_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `PM2_5_Outdensity_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `PM2_5_AirInQLevel` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `PM2_5_AirIOutQLevel` | байт 4, биты 3…5 | 3 | `d[4][3:5]` |
| `PM2_5_Sts` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `PM2_5_ErrSts` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `unused0` | байт 5, биты 2…7 | 6 | `d[5][2:7]` |

## `0x4E0` — `CGW_RBCM_1`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_RBCM_1` @ `0x20005D64`
- DWARF: `_c_CGW_RBCM_1_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `RBCM_2_LRSeatHeatVentSwSts` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `RBCM_2_RRSeatHeatVentSwSts` | байт 0, биты 3…5 | 3 | `d[0][3:5]` |
| `RBCM_MFS_HeatSts` | байт 0, бит 6 | 1 | `d[0][6:6]` |
| `RBCM_MFS_ShakeSts` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `RBCM_FGHeat_Request_CommandFB` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `RBCM_QueenSeatOpenSts` | байт 1, биты 1…2 | 2 | `d[1][1:2]` |
| `RBCM_QueenSeatCloseSts` | байт 1, биты 3…4 | 2 | `d[1][3:4]` |
| `unused0` | байт 1, биты 5…7 | 3 | `d[1][5:7]` |
| `unused1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused2` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `RBCM_PassengerSeat_BackFRSts` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `RBCM_PassengerSeat_FRSts` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `RBCM_PassengerSeat_LegUDSts` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `unused3` | байт 4, биты 2…7 | 6 | `d[4][2:7]` |
| `unused4` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused5` | байт 6, биты 0…2 | 3 | `d[6][0:2]` |
| `RBCM__Psngrseat_location` | байт 6, биты 3…7 | 5 | `d[6][3:7]` |

## `0x4E5` — `CGW_TCU_G`

- DLC (CanRxDataLen): **2**
- Буфер: `CGW_TCU_G` @ `0x20005C98`
- DWARF: `_c_CGW_TCU_G_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `TCU_G_DriverMode_7` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `unused0` | байт 0, биты 2…7 | 6 | `d[0][2:7]` |
| `unused1` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `TCU_G_GBPositoionDisplay_7` | байт 1, биты 2…6 | 5 | `d[1][2:6]` |
| `unused2` | байт 1, бит 7 | 1 | `d[1][7:7]` |

## `0x4EE` — `CEM_FRAG`

- DLC (CanRxDataLen): **7**
- Буфер: `CEM_FRAG` @ `0x20005BD4`
- DWARF: `_c_CEM_FRAG_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `FRAG_FraganceSwitchResp` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `FRAG_FraganceTaste` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `FRAG_FraganceConcentration` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `FRAG_FraganceTaste1RemanentRatio` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `FRAG_1_LINResponseError` | байт 1, бит 4 | 1 | `d[1][4:4]` |
| `FRAG_Error` | байт 1, биты 5…7 | 3 | `d[1][5:7]` |
| `FRAG_StepperMotorStepErr` | байт 2, бит 0 | 1 | `d[2][0:0]` |
| `unused1` | байт 2, биты 1…7 | 7 | `d[2][1:7]` |
| `FRAG_FraganceTaste2RemanentRatio` | байт 3, биты 0…3 | 4 | `d[3][0:3]` |
| `FRAG_FraganceTaste3RemanentRatio` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `FRAG_FraganceBoxALoad` | байт 4, биты 0…4 | 5 | `d[4][0:4]` |
| `unused2` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `FRAG_FraganceBoxBLoad` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `unused3` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `FRAG_FraganceCoxCLoad` | байт 6, биты 0…4 | 5 | `d[6][0:4]` |
| `FRAG_BlowerMotorSt` | байт 6, бит 5 | 1 | `d[6][5:5]` |
| `FRAG_VoltageSt` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |

## `0x4F0` — `CEM_RLHS`

- DLC (CanRxDataLen): **1**
- Буфер: `CEM_RLHS` @ `0x20005D74`
- DWARF: `_c_CEM_RLHS_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `S_AUTOPANEL` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `unused1` | байт 0, биты 3…4 | 2 | `d[0][3:4]` |
| `S_RAIN` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `unused2` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |

## `0x508` — `HUD_1`

- DLC (CanRxDataLen): **4**
- Буфер: `HUD_1` @ `0x20005D20`
- DWARF: `_c_HUD_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `STAT_HUD` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `STAT_HUDHeight` | байт 0, биты 2…5 | 4 | `d[0][2:5]` |
| `STAT_HUDDisplayOnOff` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `STAT_Navigati_OnDisplay` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `STAT_HUDDisplayMod` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `STAT_HUDBrightness` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `unused0` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `STAT_Auto_HUDBrightness` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `STAT_BluetoothWechart_Display` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `STAT_ADASDisplay` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `unused1` | байт 3, биты 0…4 | 5 | `d[3][0:4]` |
| `STAT_HUDProfileID` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |

## `0x51A` — `CGW_FRM_3`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_FRM_3` @ `0x20005C10`
- DWARF: `_c_CGW_FRM_3_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `FRM_3_VSetDis_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `FRM_3_ObjValid` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `FRM_3_FrontObject_Type` | байт 1, биты 1…3 | 3 | `d[1][1:3]` |
| `FRM_3_DxTarObj` | байт 1, биты 4…6 | 3 | `d[1][4:6]` |
| `FRM_3_VSetDis_0` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `FRM_3_TimeGapSet_ICM` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `FRM_3_TakeOverReq` | байт 2, бит 2 | 1 | `d[2][2:2]` |
| `FRM_3_Textinfo` | байт 2, биты 3…7 | 5 | `d[2][3:7]` |
| `FRM_3_Obiect_Dx_1` | байт 3, биты 0…5 | 6 | `d[3][0:5]` |
| `FRM_3_TimeGapSet_DVD` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |
| `FRM_3_FCWMode_1` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `FRM_3_ACCMode` | байт 4, биты 2…5 | 4 | `d[4][2:5]` |
| `FRM_3_Obiect_Dx_0` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `FRM_3_FCW_ON_OFF_Sts` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `FRM_3_TimeGapLastSet_DVD` | байт 5, бит 1 | 1 | `d[5][1:1]` |
| `FRM_3_FCW_PreWarning` | байт 5, бит 2 | 1 | `d[5][2:2]` |
| `FRM_3_DistanceWarning` | байт 5, бит 3 | 1 | `d[5][3:3]` |
| `FRM_3_AEBMode` | байт 5, биты 4…6 | 3 | `d[5][4:6]` |
| `FRM_3_FCWMode_0` | байт 5, бит 7 | 1 | `d[5][7:7]` |
| `FRM_3_MessageCounter` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `FRM_3_DistanceWarning_On_Off_Sts` | байт 6, бит 4 | 1 | `d[6][4:4]` |
| `FRM_3_AEB_ON_OFF_Sts` | байт 6, бит 5 | 1 | `d[6][5:5]` |
| `FRM_3_FCW_OPTION_Sts` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |
| `FRM_3_CRC` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x51B` — `CGW_FCM_2`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_FCM_2` @ `0x20005C08`
- DWARF: `_c_CGW_FCM_2_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `HMA_Status` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `unused0` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `HMAOnOffsts` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `FCM_2_LDW_LKA_LeftVisualization` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `FCM_2_LDWLKA_Sensitivityfeedback_1` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `FCM_2_LDWLKA_LaneAssitfeedback` | байт 1, биты 1…2 | 2 | `d[1][1:2]` |
| `FCM_2_LDW_LKA_Status` | байт 1, биты 3…5 | 3 | `d[1][3:5]` |
| `FCM_2_LDW_LKA_RightVisualization` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `FCM_2_SLASpdlimit_1` | байт 2, биты 0…2 | 3 | `d[2][0:2]` |
| `FCM_2_SLAState` | байт 2, биты 3…5 | 3 | `d[2][3:5]` |
| `unused1` | байт 2, бит 6 | 1 | `d[2][6:6]` |
| `FCM_2_LDWLKA_Sensitivityfeedback_0` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `FCM_2_SLASpdlimitWarning` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `FCM_2_SLAOnOffsts` | байт 3, биты 1…2 | 2 | `d[3][1:2]` |
| `FCM_2_SLASpdlimit_0` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |
| `FCM_2_TJA_ICA_Textinfo` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `unused2` | байт 4, биты 3…4 | 2 | `d[4][3:4]` |
| `FCM_2_ADAS_TakeoverReq` | байт 4, бит 5 | 1 | `d[4][5:5]` |
| `FCM_2_Camera_Textinfo` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `unused3` | байт 5, биты 0…1 | 2 | `d[5][0:1]` |
| `FCM_2_LDWOnOffSts` | байт 5, биты 2…3 | 2 | `d[5][2:3]` |
| `FCM_2_TJA_ICA_ON_OFF_Sts` | байт 5, бит 4 | 1 | `d[5][4:4]` |
| `FCM_2_TJA_ICA_Mode` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `FCM_2_MessageCounter` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `unused4` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `FCM_2_CRCCheck` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x522` — `CGW_ABS_ESP_3`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_ABS_ESP_3` @ `0x20005D24`
- DWARF: `_c_CGW_ABS_ESP_3_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused6` | байт 6, биты 0…3 | 4 | `d[6][0:3]` |
| `ESP_3_AVHSts` | байт 6, биты 4…5 | 2 | `d[6][4:5]` |
| `unused7` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |

## `0x52C` — `CGW_CEM_BCM_4`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_CEM_BCM_4` @ `0x20005BE8`
- DWARF: `_c_CGW_CEM_BCM_4_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `CEM_4_FL_WIN_Position` | байт 1, биты 4…6 | 3 | `d[1][4:6]` |
| `unused2` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `CEM_4_FR_WIN_Position` | байт 2, биты 0…2 | 3 | `d[2][0:2]` |
| `CEM_4_RL_WIN_Position` | байт 2, биты 3…5 | 3 | `d[2][3:5]` |
| `unused3` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `CEM_4_RR_WIN_Position` | байт 3, биты 0…2 | 3 | `d[3][0:2]` |
| `unused4` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |

## `0x52E` — `CGW_ABM_1_G`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_ABM_1_G` @ `0x20005C8C`
- DWARF: `_c_CGW_ABM_1_G_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `ABM_1_PsngrSeatBeltWarning` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `unused0` | байт 0, биты 2…5 | 4 | `d[0][2:5]` |
| `ABM_1_AirBagFailSts` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `ABM_1_CrashOutputSts` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |

## `0x530` — `BMS_9`

- DLC (CanRxDataLen): **8**
- Буфер: `BMS_9` @ `0x20005E0C`
- DWARF: `_c_BMS_9_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `BMSH_InsulationResis_1` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `BMSH_InsulationResis_0` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x535` — `BMS_10`

- DLC (CanRxDataLen): **6**
- Буфер: `BMS_10` @ `0x20005E04`
- DWARF: `_c_BMS_10_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `BMSH_TempSensor_TempMaxNum` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_TempSensor_MaxTemp` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `BMSH_TempSensor_TempMinNum` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `BMSH_TempSensor_MinTemp` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |

## `0x53A` — `MFS_3`

- DLC (CanRxDataLen): **4**
- Буфер: `MFS_3` @ `0x20005BFC`
- DWARF: `_c_MFS_3_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `L_UP_SW` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `L_DW_SW` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `L_LEFT_SW` | байт 0, биты 4…5 | 2 | `d[0][4:5]` |
| `L_RIGHT_SW` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `L_OK_SW` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `L_WECHAT_SW` | байт 1, биты 2…3 | 2 | `d[1][2:3]` |
| `L_USER_SW` | байт 1, биты 4…5 | 2 | `d[1][4:5]` |
| `R_UP_SW` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `R_DW_SW` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `R_LEFT_SW` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `R_RIGHT_SW` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `R_OK_SW` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `R_RETURN_SW` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `R_SPEECH_SW` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `SAND_SW` | байт 3, биты 4…5 | 2 | `d[3][4:5]` |
| `unused0` | байт 3, биты 6…7 | 2 | `d[3][6:7]` |

## `0x53C` — `BMS_11`

- DLC (CanRxDataLen): **8**
- Буфер: `BMS_11` @ `0x20005DFC`
- DWARF: `_c_BMS_11_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `BMSH_CellVoltMax_Num` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_CellVoltMin_Num` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `BMSH_CellVoltMax_1` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `BMSH_CellVoltMax_0` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `BMSH_CellVoltMin_1` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `BMSH_CellVoltMin_0` | байт 7, биты 0…7 | 8 | `d[7][0:7]` |

## `0x560` — `CGW_SAS_1_G`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_SAS_1_G` @ `0x20005C94`
- DWARF: `_c_CGW_SAS_1_G_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `SAS_1_G_SteeringAngle_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `SAS_1_G_SteeringAngle_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `SAS_1_G_SteeringAngleSpeed` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `SAS_1_G_SteeringAngleSpeedValidData` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `SAS_1_G_SteeringAngleValidData` | байт 3, бит 1 | 1 | `d[3][1:1]` |
| `SAS_1_G_SASCalibrated` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `unused0` | байт 3, биты 3…6 | 4 | `d[3][3:6]` |
| `SAS_1_G_AngleFailure` | байт 3, бит 7 | 1 | `d[3][7:7]` |

## `0x565` — `BMS_20`

- DLC (CanRxDataLen): **4**
- Буфер: `BMS_20` @ `0x20005DF8`
- DWARF: `_c_BMS_20_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `BMSH_SingleChargeEnergy_1` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `BMSH_SingleChargeEnergy_0` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `BMSH_SingleDisChargeEnergy_1` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `BMSH_SingleDisChargeEnergy_0` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |

## `0x57E` — `TBOX_4`

- DLC (CanRxDataLen): **7**
- Буфер: `TBOX_4` @ `0x20005E24`
- DWARF: `_c_TBOX_4_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `TBOX_TimeToStartChargeMinuteFed_1` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `TBOX_TimeToStartChargeHourFed` | байт 0, биты 3…7 | 5 | `d[0][3:7]` |
| `TBOX_TimeToStopChargeHourFed` | байт 1, биты 0…4 | 5 | `d[1][0:4]` |
| `TBOX_TimeToStartChargeMinuteFed_0` | байт 1, биты 5…7 | 3 | `d[1][5:7]` |
| `TBOX_TimeToStopChargeMinuteFed` | байт 2, биты 0…5 | 6 | `d[2][0:5]` |
| `unused0` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `unused1` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused2` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused3` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `unused4` | байт 6, биты 0…5 | 6 | `d[6][0:5]` |
| `TBOX_ChargeModeSts` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |

## `0x58D` — `CGW_CEM_BCM_6`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_BCM_6` @ `0x20005D5C`
- DWARF: `_c_CGW_CEM_BCM_6_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_HighBeam_adjustSts` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `CEM_Smart_HighBeamSts` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `CEM_PsngrDoor_buttonsts` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `CEM_LHRdoor_buttonsts` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `CEM_RHRdoor_buttonsts` | байт 0, бит 5 | 1 | `d[0][5:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `CEM_LeftMirrorCtrlSts` | байт 1, биты 0…2 | 3 | `d[1][0:2]` |
| `CEM_RightMirrorCtrlSts` | байт 1, биты 3…5 | 3 | `d[1][3:5]` |
| `CEM_MirrorFlip_CFGSts` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |
| `CEM_DriverSeat_BackFRSts` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `CEM_DriverSeat_FRSts` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `CEM_DriverSeat_FrontendUDSts` | байт 2, биты 4…5 | 2 | `d[2][4:5]` |
| `CEM_DriverSeat_RearendUDSts` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `CEM_DriverLumbart_FRSts` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `CEM_DriverLumbart_UDSts` | байт 3, биты 2…3 | 2 | `d[3][2:3]` |
| `unused1` | байт 3, биты 4…7 | 4 | `d[3][4:7]` |
| `CEM_IPM_FLSeatHeatVentSwStsBCM6` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `CEM_IPM_FRSeatHeatVentSwStsBCM6` | байт 4, биты 3…5 | 3 | `d[4][3:5]` |
| `unused2` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `CEM_MirrorFold_switchSts` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `CEM_Wiper_MaintenanceSts` | байт 5, бит 1 | 1 | `d[5][1:1]` |
| `CEM_RearWiper_SwitchSts` | байт 5, бит 2 | 1 | `d[5][2:2]` |
| `CEM_Mirror_Driverseat_location` | байт 5, биты 3…7 | 5 | `d[5][3:7]` |
| `CEM_DriverLumbart_FR_Locaton_1` | байт 6, биты 0…2 | 3 | `d[6][0:2]` |
| `RBCM_Passenger_massageSts` | байт 6, бит 3 | 1 | `d[6][3:3]` |
| `unused3` | байт 6, биты 4…7 | 4 | `d[6][4:7]` |
| `RBCM_passageVibrationSts` | байт 7, биты 0…1 | 2 | `d[7][0:1]` |
| `RBCM_massagemodeSts` | байт 7, биты 2…4 | 3 | `d[7][2:4]` |
| `CEM_UnderVoltageSts` | байт 7, бит 5 | 1 | `d[7][5:5]` |
| `CEM_DriverLumbart_FR_Locaton_0` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

## `0x59C` — `CGW_CEM_BCM_7`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_BCM_7` @ `0x20005D54`
- DWARF: `_c_CGW_CEM_BCM_7_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_Lmirror_UD_Locaton_1` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `CEM_Lmirror_LR_Locaton` | байт 0, биты 2…7 | 6 | `d[0][2:7]` |
| `CEM_Rmirror_LR_Locaton_1` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `CEM_Lmirror_UD_Locaton_0` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |
| `CEM_Rmirror_UD_Locaton` | байт 2, биты 0…5 | 6 | `d[2][0:5]` |
| `CEM_Rmirror_LR_Locaton_0` | байт 2, биты 6…7 | 2 | `d[2][6:7]` |
| `CEM_DriverSeat_FR_Locaton_1` | байт 3, биты 0…2 | 3 | `d[3][0:2]` |
| `CEM_DriverSeat_BackFR_Locaton` | байт 3, биты 3…7 | 5 | `d[3][3:7]` |
| `CEM_DriverSeat_RearendUD_Locaton_1` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `CEM_DriverSeat_FrontendUD_Locaton` | байт 4, биты 1…5 | 5 | `d[4][1:5]` |
| `CEM_DriverSeat_FR_Locaton_0` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `CEM_PassengerSeat_BackFR_Locaton_1` | байт 5, биты 0…3 | 4 | `d[5][0:3]` |
| `CEM_DriverSeat_RearendUD_Locaton_0` | байт 5, биты 4…7 | 4 | `d[5][4:7]` |
| `CEM_PassengerSeat_LegUD_Locaton_1` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `CEM_PassengerSeat_FR_Locaton` | байт 6, биты 2…6 | 5 | `d[6][2:6]` |
| `CEM_PassengerSeat_BackFR_Locaton_0` | байт 6, бит 7 | 1 | `d[6][7:7]` |
| `CEM_DriverLumbart_UD_Locaton` | байт 7, биты 0…4 | 5 | `d[7][0:4]` |
| `CEM_PassengerSeat_LegUD_Locaton_0` | байт 7, биты 5…7 | 3 | `d[7][5:7]` |

## `0x5A8` — `CGW_CEM_SRF`

- DLC (CanRxDataLen): **2**
- Буфер: `CGW_CEM_SRF` @ `0x20005D50`
- DWARF: `_c_CGW_CEM_SRF_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_PSRFCMDSts` | байт 0, биты 0…3 | 4 | `d[0][0:3]` |
| `CEM_Abat_VentCMDSts` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |
| `unused0` | байт 1, биты 0…3 | 4 | `d[1][0:3]` |
| `CEM_SRFclosingConditions` | байт 1, биты 4…7 | 4 | `d[1][4:7]` |

## `0x5A9` — `CGW_DHM_1`

- DLC (CanRxDataLen): **5**
- Буфер: `CGW_DHM_1` @ `0x20005D44`
- DWARF: `_c_CGW_DHM_1_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `DHM_1_Doorkonb_time_freeback` | байт 4, биты 2…3 | 2 | `d[4][2:3]` |
| `unused5` | байт 4, биты 4…7 | 4 | `d[4][4:7]` |

## `0x5C0` — `CGW_EPS_1`

- DLC (CanRxDataLen): **2**
- Буфер: `CGW_EPS_1` @ `0x20005C90`
- DWARF: `_c_CGW_EPS_1_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `EPS_1_EPSFailSts` | байт 1, биты 0…1 | 2 | `d[1][0:1]` |
| `unused1` | байт 1, биты 2…5 | 4 | `d[1][2:5]` |
| `EPS_1_EPSModeSts` | байт 1, биты 6…7 | 2 | `d[1][6:7]` |

## `0x5C4` — `CGW_CEM_BCM_1`

- DLC (CanRxDataLen): **4**
- Буфер: `CGW_CEM_BCM_1` @ `0x20005E44`
- DWARF: `_c_CGW_CEM_BCM_1_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_1_RHTurnlightSts` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `CEM_1_LHTurnlightSts` | байт 0, бит 1 | 1 | `d[0][1:1]` |
| `CEM_1_HighBeamSts` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `CEM_1_LowBeamSts` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `unused0` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `CEM_1_KeySts` | байт 0, биты 5…6 | 2 | `d[0][5:6]` |
| `unused1` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `unused2` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused3` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `CEM_1_HazardLightSW` | байт 2, бит 2 | 1 | `d[2][2:2]` |
| `unused4` | байт 2, биты 3…6 | 4 | `d[2][3:6]` |
| `CEM_1_DriverDoorLockSts` | байт 2, бит 7 | 1 | `d[2][7:7]` |
| `CEM_1_DriverDoorSts` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `CEM_1_PsngrDoorSts` | байт 3, бит 1 | 1 | `d[3][1:1]` |
| `CEM_1_HoodSts` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `unused5` | байт 3, бит 3 | 1 | `d[3][3:3]` |
| `CEM_1_RHRDoorSts` | байт 3, бит 4 | 1 | `d[3][4:4]` |
| `CEM_1_LHRdoorSts` | байт 3, бит 5 | 1 | `d[3][5:5]` |
| `CEM_1_TrunkSts` | байт 3, бит 6 | 1 | `d[3][6:6]` |
| `unused6` | байт 3, бит 7 | 1 | `d[3][7:7]` |

## `0x5D4` — `CGW_CEM_BCM_2`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_BCM_2` @ `0x20005D10`
- DWARF: `_c_CGW_CEM_BCM_2_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CEM_2_FollowMeHomeTimeSts` | байт 0, биты 0…1 | 2 | `d[0][0:1]` |
| `CEM_2_ParkLightOnWarning` | байт 0, бит 2 | 1 | `d[0][2:2]` |
| `CEM_2_KeyRemindWarning` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `CEM_2_FollowMeHomeSts` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `CEM_2_KeySts` | байт 0, биты 5…6 | 2 | `d[0][5:6]` |
| `CEM_2_BlankchanginglaneSts` | байт 0, бит 7 | 1 | `d[0][7:7]` |
| `CEM_2_RHTurnlightSts` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `CEM_2_LHTurnlightSts` | байт 1, бит 1 | 1 | `d[1][1:1]` |
| `CEM_2_BrakePedalSts` | байт 1, бит 2 | 1 | `d[1][2:2]` |
| `CEM_2_ParkTailLightSts` | байт 1, бит 3 | 1 | `d[1][3:3]` |
| `CEM_2_HighBeamSts` | байт 1, бит 4 | 1 | `d[1][4:4]` |
| `CEM_2_Laser_LightSts` | байт 1, бит 5 | 1 | `d[1][5:5]` |
| `CEM_2_LowBeamSts` | байт 1, бит 6 | 1 | `d[1][6:6]` |
| `CEM_2_DRLSts` | байт 1, бит 7 | 1 | `d[1][7:7]` |
| `CEM_2_DirectionIndRight` | байт 2, бит 0 | 1 | `d[2][0:0]` |
| `CEM_2_DirectionIndLeft` | байт 2, бит 1 | 1 | `d[2][1:1]` |
| `CEM_2_BlankingnumberSts` | байт 2, биты 2…3 | 2 | `d[2][2:3]` |
| `CEM_2_FollowMeTimeSts` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `CEM_2_DriverDoorSts` | байт 3, бит 0 | 1 | `d[3][0:0]` |
| `CEM_2_PsngrDoorSts` | байт 3, бит 1 | 1 | `d[3][1:1]` |
| `CEM_2_HoodSts` | байт 3, бит 2 | 1 | `d[3][2:2]` |
| `CEM_2_SunRoofSts` | байт 3, бит 3 | 1 | `d[3][3:3]` |
| `CEM_2_RHRDoorSts` | байт 3, бит 4 | 1 | `d[3][4:4]` |
| `CEM_2_LHRdoorSts` | байт 3, бит 5 | 1 | `d[3][5:5]` |
| `CEM_2_TrunkSts` | байт 3, бит 6 | 1 | `d[3][6:6]` |
| `CEM_2_Mirror_Fold_Sts` | байт 3, бит 7 | 1 | `d[3][7:7]` |
| `CEM_2_External_WelcomelightSts` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `CEM_2_RearFogLightSts` | байт 4, бит 2 | 1 | `d[4][2:2]` |
| `CEM_2_ReverseGearSwitch` | байт 4, бит 3 | 1 | `d[4][3:3]` |
| `CEM_2_Laser_High_Beam_Assist_Status` | байт 4, бит 4 | 1 | `d[4][4:4]` |
| `CEM_2_FrontFogLightSts` | байт 4, бит 5 | 1 | `d[4][5:5]` |
| `CEM_2_WiperSelectionSts` | байт 4, биты 6…7 | 2 | `d[4][6:7]` |
| `CEM_2_RARDfstCmd` | байт 5, бит 0 | 1 | `d[5][0:0]` |
| `CEM_2_RainSensorFailSts` | байт 5, бит 1 | 1 | `d[5][1:1]` |
| `CEM_2_WiperSensitivitySWSts` | байт 5, биты 2…4 | 3 | `d[5][2:4]` |
| `CEM_2_RainDetected` | байт 5, бит 5 | 1 | `d[5][5:5]` |
| `CEM_2_WiperSts` | байт 5, биты 6…7 | 2 | `d[5][6:7]` |
| `CEM_2_HazardLampForUrgencyBrakeSts` | байт 6, бит 0 | 1 | `d[6][0:0]` |
| `unused0` | байт 6, бит 1 | 1 | `d[6][1:1]` |
| `CEM_2_Mirror_FlipSts` | байт 6, бит 2 | 1 | `d[6][2:2]` |
| `unused1` | байт 6, биты 3…4 | 2 | `d[6][3:4]` |
| `CEM_2_RemoteLockFeedbackSts` | байт 6, биты 5…6 | 2 | `d[6][5:6]` |
| `CEM_2_AutoUnlockSts` | байт 6, бит 7 | 1 | `d[6][7:7]` |
| `CEM_2_AlarmMode` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `CEM_2RearDefrosts` | байт 7, бит 4 | 1 | `d[7][4:4]` |
| `unused2` | байт 7, бит 5 | 1 | `d[7][5:5]` |
| `CEM_2_RemoteTrunkOnlySts` | байт 7, бит 6 | 1 | `d[7][6:6]` |
| `CEM_2_AutoLockSts` | байт 7, бит 7 | 1 | `d[7][7:7]` |

## `0x5E0` — `CGW_CEM_Reason_Feedback`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_Reason_Feedback` @ `0x20005DB8`
- DWARF: `_c_CGW_CEM_Reason_Feedback_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…1 | 2 | `d[3][0:1]` |
| `CEM_Driver_window_up_Reason_feedback` | байт 3, биты 2…4 | 3 | `d[3][2:4]` |
| `unused4` | байт 3, биты 5…7 | 3 | `d[3][5:7]` |
| `unused5` | байт 4, биты 0…1 | 2 | `d[4][0:1]` |
| `CEM_LR_window_up_Reason_feedback` | байт 4, биты 2…4 | 3 | `d[4][2:4]` |
| `CEM_Passenger_window_up_Reason_feedback` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `unused6` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `CEM_RR_window_up_Reason_feedback` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `unused7` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `CEM_SRF_lockingreason` | байт 7, биты 0…2 | 3 | `d[7][0:2]` |
| `unused8` | байт 7, биты 3…7 | 5 | `d[7][3:7]` |

## `0x5E3` — `CGW_CEM_BCM_13_Reserved`

- DLC (CanRxDataLen): **3**
- Буфер: `CGW_CEM_BCM_13_Reserved` @ `0x20005BDC`
- DWARF: `_c_CGW_CEM_BCM_13_Reserved_msgTypeTag` (byte_size=4)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `BCM_13_EBS_SOC` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |

## `0x5ED` — `CGW_CEM_DHM_Control`

- DLC (CanRxDataLen): **1**
- Буфер: `CGW_CEM_DHM_Control` @ `0x20005D4C`
- DWARF: `_c_CGW_CEM_DHM_Control_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `CEM_DHM_handleunlockswitchfeedback` | байт 0, бит 3 | 1 | `d[0][3:3]` |
| `CEM_DHM_handlelockswitchfeedback` | байт 0, бит 4 | 1 | `d[0][4:4]` |
| `unused1` | байт 0, биты 5…7 | 3 | `d[0][5:7]` |

## `0x5EE` — `CGW_CEM_AQS`

- DLC (CanRxDataLen): **8**
- Буфер: `CGW_CEM_AQS` @ `0x20005D6C`
- DWARF: `_c_CGW_CEM_AQS_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `AQS__SnsrAirQlyRespAirQlySts` | байт 0, биты 0…2 | 3 | `d[0][0:2]` |
| `AQS_SnsrAirQlyRespAQSErrSts` | байт 0, биты 3…5 | 3 | `d[0][3:5]` |
| `unused0` | байт 0, биты 6…7 | 2 | `d[0][6:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…3 | 4 | `d[2][0:3]` |
| `AQS_SnsrAirQlyRespAQSCOSts` | байт 2, биты 4…7 | 4 | `d[2][4:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…3 | 4 | `d[5][0:3]` |
| `AQS_SnsrAirQlyRespAQSNO2Sts` | байт 5, биты 4…7 | 4 | `d[5][4:7]` |
| `unused6` | байт 6, биты 0…7 | 8 | `d[6][0:7]` |
| `unused7` | байт 7, биты 0…3 | 4 | `d[7][0:3]` |
| `AQS_SnsrAirQlyRespAQSLifeCntr` | байт 7, биты 4…5 | 2 | `d[7][4:5]` |
| `unused8` | байт 7, биты 6…7 | 2 | `d[7][6:7]` |

## `0x5FE` — `CGW_WSD_1`

- DLC (CanRxDataLen): **1**
- Буфер: `CGW_WSD_1` @ `0x20005D1C`
- DWARF: `_c_CGW_WSD_1_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `Welcome_Outsound_SwitchSts` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `Person_RemindSts` | байт 0, бит 1 | 1 | `d[0][1:1]` |
| `Welcome_OutsoundSts` | байт 0, биты 2…3 | 2 | `d[0][2:3]` |
| `unused0` | байт 0, биты 4…7 | 4 | `d[0][4:7]` |

## `0x5FF` — `CGW_CLM_UVC`

- DLC (CanRxDataLen): **6**
- Буфер: `CGW_CLM_UVC` @ `0x20005E3C`
- DWARF: `_c_CGW_CLM_UVC_msgTypeTag` (byte_size=6)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `CLM_Coollantfillsts` | байт 0, бит 0 | 1 | `d[0][0:0]` |
| `unused0` | байт 0, биты 1…7 | 7 | `d[0][1:7]` |
| `unused1` | байт 1, биты 0…7 | 8 | `d[1][0:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…2 | 3 | `d[4][0:2]` |
| `CEM_3_UVC_WorkingBf` | байт 4, биты 3…4 | 2 | `d[4][3:4]` |
| `unused5` | байт 4, биты 5…7 | 3 | `d[4][5:7]` |
| `unused6` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `CEM_3_UVC_LuminanceBf` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |

## `0x74A` — `HCU_1_G`

- DLC (CanRxDataLen): **8**
- Буфер: `HCU_1_G` @ `0x20005DE8`
- DWARF: `_c_HCU_1_G_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `HCU_PowertrainFault` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `unused1` | байт 1, биты 1…7 | 7 | `d[1][1:7]` |
| `unused2` | байт 2, биты 0…7 | 8 | `d[2][0:7]` |
| `unused3` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused4` | байт 4, биты 0…7 | 8 | `d[4][0:7]` |
| `unused5` | байт 5, биты 0…7 | 8 | `d[5][0:7]` |
| `HCU_HVReady` | байт 6, бит 0 | 1 | `d[6][0:0]` |
| `HCU_PTReady` | байт 6, бит 1 | 1 | `d[6][1:1]` |
| `unused6` | байт 6, биты 2…7 | 6 | `d[6][2:7]` |
| `unused7` | байт 7, биты 0…2 | 3 | `d[7][0:2]` |
| `HCU_PowerModeFed` | байт 7, биты 3…4 | 2 | `d[7][3:4]` |
| `unused8` | байт 7, биты 5…7 | 3 | `d[7][5:7]` |

## `0x7DF` — `CGW_CEM_BCM_3`

- DLC (CanRxDataLen): **7**
- Буфер: `CGW_CEM_BCM_3` @ `0x20005C64`
- DWARF: `_c_CGW_CEM_BCM_3_msgTypeTag` (byte_size=8)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `unused0` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |
| `unused1` | байт 1, бит 0 | 1 | `d[1][0:0]` |
| `CEM_3_EngineControlSts` | байт 1, бит 1 | 1 | `d[1][1:1]` |
| `unused2` | байт 1, биты 2…7 | 6 | `d[1][2:7]` |
| `CEM_3_DWM_Sts_Msg` | байт 2, биты 0…1 | 2 | `d[2][0:1]` |
| `unused3` | байт 2, биты 2…7 | 6 | `d[2][2:7]` |
| `unused4` | байт 3, биты 0…7 | 8 | `d[3][0:7]` |
| `unused5` | байт 4, бит 0 | 1 | `d[4][0:0]` |
| `CEM_3_Welcome_Seat_Sts` | байт 4, биты 1…2 | 2 | `d[4][1:2]` |
| `CEM_UVC_WorkingBf` | байт 4, биты 3…4 | 2 | `d[4][3:4]` |
| `CEM_IPM_3_ACMAXReq_Sts_BCM3` | байт 4, биты 5…6 | 2 | `d[4][5:6]` |
| `unused6` | байт 4, бит 7 | 1 | `d[4][7:7]` |
| `unused7` | байт 5, биты 0…4 | 5 | `d[5][0:4]` |
| `CEM_UVC_LuminanceBf` | байт 5, биты 5…7 | 3 | `d[5][5:7]` |
| `CEM_3_PM25DisplayToggle_Sts` | байт 6, биты 0…1 | 2 | `d[6][0:1]` |
| `CEM_DHM_Driver_unlockmode_feedback` | байт 6, биты 2…3 | 2 | `d[6][2:3]` |
| `CEM_DHM_Doorkonbmode_feedback` | байт 6, биты 4…5 | 2 | `d[6][4:5]` |
| `unused8` | байт 6, биты 6…7 | 2 | `d[6][6:7]` |

## `0x7FF` — `TEST_MSG_FOR_FACTORY`

- DLC (CanRxDataLen): **1**
- Буфер: `TEST_MSG_FOR_FACTORY` @ `0x20005D18`
- DWARF: `_c_TEST_MSG_FOR_FACTORY_msgTypeTag` (byte_size=2)

| Поле | Положение на шине | Ширина, бит | `wire` |
|---|---|---:|---|
| `Start_Aging` | байт 0, биты 0…7 | 8 | `d[0][0:7]` |

