package vad.dashing.tbox.automation

import android.os.SystemClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.CarDataRepository
import vad.dashing.tbox.ForegroundAppMonitor
import vad.dashing.tbox.HeadUnitBrightnessRepository
import vad.dashing.tbox.HeadUnitDayNightRepository
import vad.dashing.tbox.MediaPlayerState
import vad.dashing.tbox.PlatformAudioDomain
import vad.dashing.tbox.PlatformAudioRepository
import vad.dashing.tbox.SharedMediaControlService
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.TripTelemetryRepository
import vad.dashing.tbox.Wheels
import vad.dashing.tbox.bluetooth.BluetoothRadioSnapshot
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.location.LocIndicatorState
import vad.dashing.tbox.mbcan.MbCanAvailability
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.obd.ObdRepository
import vad.dashing.tbox.obd.ObdValueStaleness
import vad.dashing.tbox.trip.TripRepository
import vad.dashing.tbox.ui.estimatePlaybackPositionMs

internal object AutomationSignalReads {
    fun flowFor(key: AutomationSignalKey): Flow<AutomationSignalValue>? =
        when (AutomationSignalCatalog.resolveSource(key.signal, key.source)) {
            AutomationSignalSource.TBOX -> tboxFlow(key.signal)?.withAvailability(
                TboxRepository.tboxConnected,
            )

            AutomationSignalSource.HEAD_UNIT -> headUnitFlowFor(key.signal)?.withAvailability(
                UniversalCanRepository.availability.map { it is MbCanAvailability.Available },
            )

            AutomationSignalSource.APP -> when (key.signal) {
                AutomationSignalId.GEO_POSITION -> geoDisplayFlow()
                AutomationSignalId.GEO_ALTITUDE_M ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.altitudeM(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_SPEED_KMH ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.speedKmh(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_SPEED_SOURCE ->
                    GeoDisplayRepository.state.map { state ->
                        AutomationSignalValue.State(GeoAutomationSignals.speedSourceKey(state))
                    }.distinctUntilChanged()
                AutomationSignalId.GEO_BEARING_DEG ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.bearingDeg(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_SATELLITES_VISIBLE ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.satellitesVisible(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_SATELLITES_USED ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.satellitesUsed(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_FIX_VALID ->
                    GeoDisplayRepository.state
                        .map { GeoAutomationSignals.gnssTruthfulState(it) }
                        .distinctUntilChanged()
                AutomationSignalId.GEO_SOURCE -> locationSourceSettingFlow()
                AutomationSignalId.ESP_GPIO_IN_0 -> espGpioInputFlow(0)
                AutomationSignalId.ESP_GPIO_IN_1 -> espGpioInputFlow(1)
                AutomationSignalId.ESP_GPIO_IN_2 -> espGpioInputFlow(2)
                AutomationSignalId.ESP_GPIO_IN_3 -> espGpioInputFlow(3)
                AutomationSignalId.ESP_RELAY_0 -> espMaskBitFlow(EspCompanionRepository.relayMask, 0)
                AutomationSignalId.ESP_RELAY_1 -> espMaskBitFlow(EspCompanionRepository.relayMask, 1)
                AutomationSignalId.ESP_BLE_RELAY_0,
                AutomationSignalId.ESP_BLE_RELAY_1,
                -> espRelayMaskMapBitFlow(
                    EspCompanionRepository.bleRelayMasks,
                    key.relayId,
                    key.relayChannel,
                )
                AutomationSignalId.ESP_BLE_BOUND -> espBleBoundFlow()
                AutomationSignalId.ESP_BLE_BATTERY -> {
                    val mac = key.mac?.trim().orEmpty()
                    if (mac.isEmpty()) {
                        kotlinx.coroutines.flow.flowOf(AutomationSignalValue.Unavailable)
                    } else {
                        espBleBatteryFlow(mac)
                    }
                }
                AutomationSignalId.WIFI_ENABLED -> wifiSnapshotFlow().map { snap ->
                    wifiAutomationValue(snap, WifiStaSnapshot::radioState)
                }.distinctUntilChanged()
                AutomationSignalId.WIFI_ASSOCIATED -> wifiSnapshotFlow().map { snap ->
                    wifiAutomationValue(snap, WifiStaSnapshot::associatedState)
                }.distinctUntilChanged()
                AutomationSignalId.WIFI_SSID -> wifiSnapshotFlow().map { snap ->
                    wifiAutomationValue(snap, WifiStaSnapshot::ssidState)
                }.distinctUntilChanged()
                AutomationSignalId.BLUETOOTH_ENABLED -> bluetoothSnapshotFlow().map { snap ->
                    bluetoothAutomationValue(snap, BluetoothRadioSnapshot::enabledState)
                }.distinctUntilChanged()
                AutomationSignalId.BLUETOOTH_CONNECTED -> bluetoothSnapshotFlow().map { snap ->
                    bluetoothAutomationValue(snap, BluetoothRadioSnapshot::connectedState)
                }.distinctUntilChanged()
                AutomationSignalId.BLUETOOTH_DEVICE -> bluetoothSnapshotFlow().map { snap ->
                    bluetoothAutomationValue(snap, BluetoothRadioSnapshot::connectedAddressesState)
                }.distinctUntilChanged()
                AutomationSignalId.HU_INTERNET_STATUS ->
                    TboxRepository.huInternetStatus.map { status ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.internet.HuInternetStatusLogic.automationStateKey(status),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.WIFI_MODEM_LINK_STATUS ->
                    TboxRepository.wifiModemLinkStatus.map { status ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.wifimodem.ModemAutomationStates.linkStatusKey(status),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.PHONE_HFP_CONNECTED ->
                    vad.dashing.tbox.phone.PhoneCallStateRepository.snapshot.map { snap ->
                        AutomationSignalValue.State(if (snap.hfpConnected) "on" else "off")
                    }.distinctUntilChanged()
                AutomationSignalId.PHONE_CALL_STATE ->
                    vad.dashing.tbox.phone.PhoneCallStateRepository.snapshot.map { snap ->
                        AutomationSignalValue.State(snap.callState.storageKey)
                    }.distinctUntilChanged()
                AutomationSignalId.PHONE_CALL_DIRECTION ->
                    vad.dashing.tbox.phone.PhoneCallStateRepository.snapshot.map { snap ->
                        AutomationSignalValue.State(snap.direction.storageKey)
                    }.distinctUntilChanged()
                AutomationSignalId.PHONE_CALL_NUMBER ->
                    vad.dashing.tbox.phone.PhoneCallStateRepository.snapshot.map { snap ->
                        AutomationSignalValue.State(snap.number)
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_MOBILE_DATA ->
                    TboxRepository.apnStatus.map { up ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.wifimodem.ModemAutomationStates.mobileDataKey(up),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_NET_TYPE ->
                    TboxRepository.netState.map { net ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.wifimodem.ModemAutomationStates.netTypeKey(net.netStatus),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_SIM_STATUS ->
                    TboxRepository.netState.map { net ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.wifimodem.ModemAutomationStates.simStatusKey(net.simStatus),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.APP_THEME_MODE -> appThemeModeFlow()
                AutomationSignalId.APP_THEME -> appThemeEffectiveFlow()
                AutomationSignalId.HU_SCREEN_BRIGHTNESS -> huScreenBrightnessFlow()
                AutomationSignalId.HU_SCREEN_AUTO_BRIGHTNESS -> huScreenAutoBrightnessFlow()
                AutomationSignalId.HU_MEDIA_VOLUME -> platformVolumeFlow(
                    PlatformAudioRepository.mediaVolume,
                )
                AutomationSignalId.HU_PHONE_VOLUME -> platformVolumeFlow(
                    PlatformAudioRepository.phoneVolume,
                )
                AutomationSignalId.HU_NAVI_VOLUME -> platformVolumeFlow(
                    PlatformAudioRepository.naviVolume,
                )
                AutomationSignalId.HU_VOICE_VOLUME -> platformVolumeFlow(
                    PlatformAudioRepository.voiceVolume,
                )
                AutomationSignalId.HU_HEADREST_SPEAKER -> platformHeadrestFlow()
                AutomationSignalId.HU_SOC_TEMPERATURE,
                AutomationSignalId.HU_CPU_TEMPERATURE,
                AutomationSignalId.HU_GPU_TEMPERATURE,
                -> huTemperatureFlow(key.signal)
                AutomationSignalId.CPU_USAGE_PERCENT,
                AutomationSignalId.FREE_RAM_PERCENT,
                AutomationSignalId.DATA_FILL_PERCENT,
                -> huSystemLoadFlow(key.signal)
                AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S,
                AutomationSignalId.ANDROID_UPTIME_S,
                -> uptimeSignalFlow(key.signal)
                AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START,
                AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S,
                -> previousBackgroundServiceStartFlow(key.signal)
                AutomationSignalId.FOREGROUND_APP -> foregroundAppFlow()
                AutomationSignalId.DCL_ADAS_PANEL_VISIBLE -> dclUiBooleanFlow { it.adasPanelVisible }
                AutomationSignalId.DCL_TOP_BAR_VISIBLE -> dclUiBooleanFlow { it.topBarVisible }
                AutomationSignalId.DCL_BOTTOM_BAR_VISIBLE -> dclUiBooleanFlow { it.bottomBarVisible }
                AutomationSignalId.DCL_NOTIFICATION_SHADE_EXPANDED ->
                    dclUiBooleanFlow { it.notificationShadeExpanded }
                AutomationSignalId.DCL_OVERLAY_OPEN -> dclUiBooleanFlow { it.overlayOpen }
                AutomationSignalId.DCL_SCREEN_MODE ->
                    vad.dashing.tbox.dcl.DclLauncherApiRepository.uiState
                        .map { state ->
                            val mode = state?.screenMode?.trim().orEmpty()
                            if (mode.isEmpty()) {
                                AutomationSignalValue.Unavailable
                            } else {
                                AutomationSignalValue.State(mode)
                            }
                        }
                        .distinctUntilChanged()
                AutomationSignalId.DCL_LEFT_PACKAGE -> dclUiPackageFlow { it.leftPackage }
                AutomationSignalId.DCL_RIGHT_PACKAGE -> dclUiPackageFlow { it.rightPackage }
                AutomationSignalId.DCL_FOREGROUND_PACKAGE ->
                    dclUiPackageFlow { it.foregroundPackage }
                AutomationSignalId.DCL_SMART_ACC_ACTIVE ->
                    dclSmartAccBooleanFlow { it.smartAccActive }
                AutomationSignalId.DCL_SMART_ACC_CONFIG_ENABLED ->
                    dclSmartAccBooleanFlow { it.smartAccConfigEnabled }
                AutomationSignalId.DCL_SMART_ACC_CRUISE_STATE ->
                    vad.dashing.tbox.dcl.DclLauncherApiRepository.smartAccState
                        .map { state ->
                            val cruise = state?.cruiseState?.trim().orEmpty()
                            if (cruise.isEmpty()) {
                                AutomationSignalValue.Unavailable
                            } else {
                                AutomationSignalValue.State(cruise)
                            }
                        }
                        .distinctUntilChanged()
                AutomationSignalId.DCL_EFFECTIVE_SPEED_LIMIT ->
                    dclSmartAccNumberFlow { it.effectiveSpeedLimit }
                AutomationSignalId.DCL_SMART_ACC_SPEED_OFFSET ->
                    dclSmartAccNumberFlow { it.adasAccSpeedOffset }
                AutomationSignalId.DCL_SMART_ACC_TARGET_SPEED ->
                    dclSmartAccNumberFlow { it.targetSpeed }
                AutomationSignalId.CAMD_RECORDER_ENABLED ->
                    vad.dashing.tbox.CamdStatusRepository.status.map { status ->
                        val enabled = status?.recorderEnabled
                        if (enabled == null) {
                            AutomationSignalValue.Unavailable
                        } else {
                            AutomationSignalValue.State(if (enabled) "on" else "off")
                        }
                    }.distinctUntilChanged()
                AutomationSignalId.CAMD_RECORDING_ACTIVE ->
                    vad.dashing.tbox.CamdStatusRepository.status.map { status ->
                        val active = status?.recordingActive
                        if (active == null) {
                            AutomationSignalValue.Unavailable
                        } else {
                            AutomationSignalValue.State(if (active) "on" else "off")
                        }
                    }.distinctUntilChanged()
                AutomationSignalId.CAMD_SERVICE_LISTENING ->
                    vad.dashing.tbox.CamdStatusRepository.status
                        .map(::camdServiceListeningValue)
                        .distinctUntilChanged()
                AutomationSignalId.CAMD_KEEP_AVM_ENABLED ->
                    vad.dashing.tbox.CamdStatusRepository.status
                        .map(::camdKeepAvmEnabledValue)
                        .distinctUntilChanged()
                AutomationSignalId.CAMD_AVM_STATE ->
                    vad.dashing.tbox.CamdStatusRepository.status
                        .map(::camdAvmStateValue)
                        .distinctUntilChanged()
                AutomationSignalId.CAMD_OPEN_WINDOWS ->
                    vad.dashing.tbox.CamdStatusRepository.status
                        .map(::camdOpenWindowsValue)
                        .distinctUntilChanged()
                in CAMD_WINDOW_OPEN_SIGNAL_IDS -> {
                    val cameraId = requireNotNull(camdWindowOpenSpec(key.signal)).cameraId
                    vad.dashing.tbox.CamdStatusRepository.status
                        .map { status -> camdWindowOpenValue(cameraId, status) }
                        .distinctUntilChanged()
                }
                AutomationSignalId.TBOX_CONNECTED ->
                    TboxRepository.tboxConnected.map { connected ->
                        AutomationSignalValue.State(if (connected) "on" else "off")
                    }.distinctUntilChanged()
                AutomationSignalId.ELM327_METRIC -> elmMetricFlow(key.elmPidId)
                AutomationSignalId.MODEM_SIGNAL_LEVEL ->
                    TboxRepository.netState.map { net ->
                        AutomationSignalValue.Number(net.signalLevel.toDouble())
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_RSSI_DBM ->
                    TboxRepository.netState.map { net ->
                        vad.dashing.tbox.wifimodem.ModemAutomationStates.rssiDbmOrNull(net)
                            ?.toDouble()
                            ?.let(AutomationSignalValue::Number)
                            ?: AutomationSignalValue.Unavailable
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_REGISTERED ->
                    TboxRepository.netState.map { net ->
                        AutomationSignalValue.State(
                            vad.dashing.tbox.wifimodem.ModemAutomationStates.registeredKey(
                                net.regStatus,
                            ),
                        )
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_OPERATOR ->
                    TboxRepository.netValues.map { values ->
                        vad.dashing.tbox.wifimodem.ModemAutomationStates.operatorOrNull(values.operator)
                            ?.let(AutomationSignalValue::State)
                            ?: AutomationSignalValue.Unavailable
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_SOURCE -> modemSourceSettingFlow()
                AutomationSignalId.MODEM_THROUGHPUT_DOWN_KBPS ->
                    TboxRepository.netState.map { net ->
                        vad.dashing.tbox.wifimodem.ModemAutomationStates
                            .throughputKbpsOrNull(net.downloadSpeedBps)
                            ?.let(AutomationSignalValue::Number)
                            ?: AutomationSignalValue.Unavailable
                    }.distinctUntilChanged()
                AutomationSignalId.MODEM_THROUGHPUT_UP_KBPS ->
                    TboxRepository.netState.map { net ->
                        vad.dashing.tbox.wifimodem.ModemAutomationStates
                            .throughputKbpsOrNull(net.uploadSpeedBps)
                            ?.let(AutomationSignalValue::Number)
                            ?: AutomationSignalValue.Unavailable
                    }.distinctUntilChanged()
                AutomationSignalId.LOCATE_STATUS ->
                    GeoDisplayRepository.state.map { state ->
                        AutomationSignalValue.State(if (state.locateStatus) "on" else "off")
                    }.distinctUntilChanged()
                AutomationSignalId.FUEL_LEVEL_PERCENT_FILTERED ->
                    TripTelemetryRepository.fuelLevelPercentageFiltered.uintNumberFlow()
                AutomationSignalId.FUEL_LEVEL_LITERS ->
                    TripTelemetryRepository.fuelLevelCalibratedLiters.numberFlow()
                AutomationSignalId.ACTIVE_TRIP_DISTANCE_KM -> activeTripDistanceFlow()
                AutomationSignalId.ACTIVE_TRIP_AVG_FUEL_L100KM -> activeTripAvgFuelFlow()
                AutomationSignalId.ACTIVE_TRIP_DURATION_S -> activeTripDurationFlow()
                AutomationSignalId.ACTIVE_TRIP_MOTOR_HOURS -> activeTripMotorHoursFlow()
                AutomationSignalId.MOTOR_HOURS ->
                    CarDataRepository.motorHours.map { hours ->
                        hours.toDouble().takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
                            ?: AutomationSignalValue.Unavailable
                    }.distinctUntilChanged()
                AutomationSignalId.MEDIA_TITLE -> mediaNowPlayingFlow { it.track }
                AutomationSignalId.MEDIA_ARTIST -> mediaNowPlayingFlow { it.artist }
                AutomationSignalId.MEDIA_PLAYING -> mediaNowPlayingFlow { state ->
                    if (state.isPlaying) "on" else "off"
                }
                AutomationSignalId.MEDIA_POSITION_MS -> mediaPlaybackNumberFlow { state, now ->
                    estimatePlaybackPositionMs(
                        isPlaying = state.isPlaying,
                        durationMs = state.durationMs,
                        positionMs = state.positionMs,
                        playbackSpeed = state.playbackSpeed,
                        positionUpdateTimeMs = state.positionUpdateTimeMs,
                        nowElapsedRealtimeMs = now,
                    ).toDouble()
                }
                AutomationSignalId.MEDIA_DURATION_MS -> mediaPlaybackNumberFlow { state, _ ->
                    state.durationMs.toDouble()
                }
                AutomationSignalId.ROAD_HIGHWAY_CLASS,
                AutomationSignalId.ROAD_SPEED_LIMIT_KMH,
                AutomationSignalId.ROAD_TUNNEL,
                AutomationSignalId.ROAD_SETTLEMENT,
                -> AutomationRoadMatchSignals.flowFor(key.signal)
                else -> null
            }
        }

    private fun tboxFlow(signal: AutomationSignalId): Flow<AutomationSignalValue>? = when (signal) {
        AutomationSignalId.ENGINE_RPM -> CanDataRepository.engineRPM.numberFlow()
        AutomationSignalId.CAR_SPEED -> CanDataRepository.carSpeed.numberFlow()
        AutomationSignalId.ENGINE_TEMPERATURE -> CanDataRepository.engineTemperature.numberFlow()
        AutomationSignalId.OUTSIDE_TEMPERATURE -> CanDataRepository.outsideTemperature.numberFlow()
        AutomationSignalId.INSIDE_TEMPERATURE -> CanDataRepository.insideTemperature.numberFlow()
        AutomationSignalId.FUEL_LEVEL_PERCENT -> CanDataRepository.fuelLevelPercentage.uintNumberFlow()
        AutomationSignalId.ODOMETER_KM -> CanDataRepository.odometer.uintNumberFlow()
        AutomationSignalId.CURRENT_FUEL_CONSUMPTION ->
            CanDataRepository.currentFuelConsumption.numberFlow()

        AutomationSignalId.DISTANCE_TO_EMPTY_KM -> CanDataRepository.distanceToFuelEmpty.uintNumberFlow()
        AutomationSignalId.DISTANCE_TO_MAINTENANCE_KM ->
            CanDataRepository.distanceToNextMaintenance.uintNumberFlow()

        AutomationSignalId.VOLTAGE -> CanDataRepository.voltage.numberFlow()
        AutomationSignalId.STEERING_ANGLE -> CanDataRepository.steerAngle.numberFlow()
        AutomationSignalId.STEERING_SPEED -> CanDataRepository.steerSpeed.numberFlow()
        AutomationSignalId.CRUISE_SET_SPEED -> CanDataRepository.cruiseSetSpeed.uintNumberFlow()
        AutomationSignalId.GEAR_MODE -> CanDataRepository.gearBoxMode.map { value ->
            value.trim().takeIf(String::isNotEmpty)?.let(AutomationSignalValue::State)
                ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.CURRENT_GEAR -> CanDataRepository.gearBoxCurrentGear.numberFlow()
        AutomationSignalId.TARGET_GEAR -> CanDataRepository.gearBoxPreparedGear.numberFlow()
        AutomationSignalId.FRONT_LEFT_WHEEL_PRESSURE ->
            CanDataRepository.wheelsPressure.wheelNumberFlow(Wheels::wheel1)

        AutomationSignalId.FRONT_RIGHT_WHEEL_PRESSURE ->
            CanDataRepository.wheelsPressure.wheelNumberFlow(Wheels::wheel2)

        AutomationSignalId.REAR_LEFT_WHEEL_PRESSURE ->
            CanDataRepository.wheelsPressure.wheelNumberFlow(Wheels::wheel3)

        AutomationSignalId.REAR_RIGHT_WHEEL_PRESSURE ->
            CanDataRepository.wheelsPressure.wheelNumberFlow(Wheels::wheel4)

        AutomationSignalId.FRONT_LEFT_WHEEL_TEMPERATURE ->
            CanDataRepository.wheelsTemperature.wheelNumberFlow(Wheels::wheel1)

        AutomationSignalId.FRONT_RIGHT_WHEEL_TEMPERATURE ->
            CanDataRepository.wheelsTemperature.wheelNumberFlow(Wheels::wheel2)

        AutomationSignalId.REAR_LEFT_WHEEL_TEMPERATURE ->
            CanDataRepository.wheelsTemperature.wheelNumberFlow(Wheels::wheel3)

        AutomationSignalId.REAR_RIGHT_WHEEL_TEMPERATURE ->
            CanDataRepository.wheelsTemperature.wheelNumberFlow(Wheels::wheel4)

        AutomationSignalId.INSIDE_AIR_QUALITY -> CanDataRepository.insideAirQuality.uintNumberFlow()
        AutomationSignalId.OUTSIDE_AIR_QUALITY -> CanDataRepository.outsideAirQuality.uintNumberFlow()
        AutomationSignalId.GEAR_BOX_OIL_TEMPERATURE -> CanDataRepository.gearBoxOilTemperature.numberFlow()

        AutomationSignalId.BRAKE_PEDAL -> CanDataRepository.tboxBodyStatus.map { status ->
            status.brakePedalPressed?.let { pressed ->
                AutomationSignalValue.State(if (pressed) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HAZARD -> CanDataRepository.tboxBodyStatus.map { status ->
            status.turnStatus?.let { raw ->
                AutomationSignalValue.State(if (raw == 3) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.TURN_SIGNAL_LEFT -> CanDataRepository.tboxBodyStatus.map { status ->
            status.turnStatus?.let { raw ->
                AutomationSignalValue.State(if (raw == 1) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.TURN_SIGNAL_RIGHT -> CanDataRepository.tboxBodyStatus.map { status ->
            status.turnStatus?.let { raw ->
                AutomationSignalValue.State(if (raw == 2) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.EPB_PARK_LAMP -> CanDataRepository.tboxBodyStatus.map { status ->
            status.epbApplied?.let { applied ->
                AutomationSignalValue.State(if (applied) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_POWER -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacAcOn?.let { on ->
                AutomationSignalValue.State(if (on) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_RECIRCULATION -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacRecircOn?.let { on ->
                AutomationSignalValue.State(if (on) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_SYNC -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacSyncOn?.let { on ->
                AutomationSignalValue.State(if (on) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_REAR_DEFROSTER -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacRearHeatOn?.let { on ->
                AutomationSignalValue.State(if (on) "on" else "off")
            } ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_FAN_DIRECTION -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacBlowDirection
                ?.let(AutomationSignalStateEncoding::hvacFanDirectionFromTboxRaw)
                ?.let(AutomationSignalValue::State)
                ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.HVAC_TEMPERATURE_LEFT ->
            CanDataRepository.climateSetTemperature1.numberFlow()

        AutomationSignalId.HVAC_TEMPERATURE_RIGHT ->
            CanDataRepository.climateSetTemperature2.numberFlow()

        AutomationSignalId.HVAC_FAN_SPEED -> CanDataRepository.tboxBodyStatus.map { status ->
            status.hvacFanSpeed?.toDouble()?.let(AutomationSignalValue::Number)
                ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.DOOR_OPEN -> CanDataRepository.tboxBodyStatus.map { status ->
            AutomationSignalStateEncoding.doorAjarFromOpen(status.doorOpen)
                ?.let(AutomationSignalValue::State)
                ?: AutomationSignalValue.Unavailable
        }

        AutomationSignalId.ATMO_LIGHT_MODE -> CanDataRepository.tboxBodyStatus.map { status ->
            status.atmoLightMode
                ?.let(AutomationSignalStateEncoding::atmoLightModeFromTboxRaw)
                ?.let(AutomationSignalValue::State)
                ?: AutomationSignalValue.Unavailable
        }

        // TBox `0x490` low nibble is CFG 27 − 1 (0…4 → screen level 1…5).
        AutomationSignalId.ATMO_LIGHT_BRIGHTNESS -> CanDataRepository.tboxBodyStatus.map { status ->
            status.atmoLightBrightness
                ?.plus(1)
                ?.takeIf { it in 1..5 }
                ?.toDouble()
                ?.let(AutomationSignalValue::Number)
                ?: AutomationSignalValue.Unavailable
        }

        // TBox `0x490` high nibble is CFG 28 − 1 (0…7 → colour 1…8).
        AutomationSignalId.ATMO_LIGHT_COLOR -> CanDataRepository.tboxBodyStatus.map { status ->
            status.atmoLightColor
                ?.plus(1)
                ?.takeIf { it in 1..8 }
                ?.toDouble()
                ?.let(AutomationSignalValue::Number)
                ?: AutomationSignalValue.Unavailable
        }

        else -> null
    }

    private fun elmMetricFlow(elmPidId: String?): Flow<AutomationSignalValue> {
        val id = automationElmPidIdOrNull(AutomationSignalId.ELM327_METRIC, elmPidId.orEmpty())
            ?: return flowOf(AutomationSignalValue.Unavailable)
        return combine(
            ObdRepository.connected,
            ObdRepository.values,
            ObdRepository.valueAtMs,
        ) { connected, values, atMs ->
            if (!connected) return@combine AutomationSignalValue.Unavailable
            val raw = values[id] ?: return@combine AutomationSignalValue.Unavailable
            if (!ObdValueStaleness.isFresh(atMs[id], System.currentTimeMillis())) {
                return@combine AutomationSignalValue.Unavailable
            }
            AutomationSignalValue.Number(raw)
        }.distinctUntilChanged()
    }
}
