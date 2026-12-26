package vad.dashing.tbox.automation

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import vad.dashing.tbox.CamdServiceStatus
import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.CarDataRepository
import vad.dashing.tbox.ForegroundAppMonitor
import vad.dashing.tbox.AppContextHolder
import vad.dashing.tbox.bluetooth.BluetoothController
import vad.dashing.tbox.bluetooth.BluetoothRadioSnapshot
import vad.dashing.tbox.HeadUnitBrightnessRepository
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.HeadUnitDayNightRepository
import vad.dashing.tbox.MediaPlayerState
import vad.dashing.tbox.PlatformAudioDomain
import vad.dashing.tbox.PlatformAudioRepository
import vad.dashing.tbox.SharedMediaControlService
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.TripTelemetryRepository
import vad.dashing.tbox.Wheels
import vad.dashing.tbox.esp.EspBleRelayChannel
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.location.LocIndicatorState
import vad.dashing.tbox.mbcan.BodyComfortDomain
import vad.dashing.tbox.mbcan.BodyComfortRawRead
import vad.dashing.tbox.mbcan.HuMcuBoardVoltage
import vad.dashing.tbox.mbcan.MbCanAvailability
import vad.dashing.tbox.mbcan.MbCanBinaryState
import vad.dashing.tbox.mbcan.MbCanSeatModeState
import vad.dashing.tbox.mbcan.MbCanSignal
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.trip.TripRepository
import vad.dashing.tbox.utils.HuTemperatureInfo
import vad.dashing.tbox.utils.SystemMetricsReader

class AutomationSignalProvider(
    private val scope: CoroutineScope,
    private val onSample: suspend (AutomationSignalSample) -> Unit,
) {
    private val jobs = mutableListOf<Job>()
    private var activeKeys: Set<AutomationSignalKey> = emptySet()

    suspend fun replaceInterests(keys: Set<AutomationSignalKey>) {
        ForegroundAppMonitor.setAutomationWatching(
            keys.any {
                it.signal == AutomationSignalId.FOREGROUND_APP
            },
        )
        if (keys == activeKeys) return
        jobs.forEach(Job::cancel)
        jobs.clear()
        activeKeys = keys

        val huSignals = keys
            .asSequence()
            .filter {
                AutomationSignalCatalog.resolveSource(it.signal, it.source) == AutomationSignalSource.HEAD_UNIT
            }
            .mapNotNull { huInterestFor(it.signal) }
            .toSet()
        if (huSignals.isEmpty()) {
            UniversalCanRepository.clearSourceNow(SOURCE_ID)
        } else {
            UniversalCanRepository.setSourceSignals(SOURCE_ID, huSignals)
        }
        HuMcuBoardVoltage.setHeld(
            SOURCE_ID,
            keys.any { key ->
                key.signal == AutomationSignalId.VOLTAGE &&
                    AutomationSignalCatalog.resolveSource(key.signal, key.source) ==
                    AutomationSignalSource.HEAD_UNIT
            },
        )

        keys.forEach { key ->
            val flow = flowFor(key) ?: return@forEach
            jobs += scope.launch {
                try {
                    flow.collect { value ->
                        val sample = AutomationSignalSample(
                            key = key,
                            value = value,
                            observedAtElapsedMillis = SystemClock.elapsedRealtime(),
                        )
                        onSample(sample)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    TboxRepository.addLog(
                        "ERROR",
                        "Automation",
                        "Signal ${key.signal.storageKey}/${key.source.storageKey}: " +
                            (error.message ?: error.javaClass.simpleName),
                    )
                }
            }
        }
    }

    fun stop() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        activeKeys = emptySet()
        ForegroundAppMonitor.setAutomationWatching(false)
        UniversalCanRepository.clearSourceNow(SOURCE_ID)
        HuMcuBoardVoltage.setHeld(SOURCE_ID, false)
    }

    private fun flowFor(key: AutomationSignalKey): Flow<AutomationSignalValue>? =
        AutomationSignalReads.flowFor(key)

    private fun huInterestFor(signal: AutomationSignalId): MbCanSignal? =
        huInterestForSignal(signal)

    companion object {
        const val SOURCE_ID = "user-automations"
    }
}

internal fun espMaskBitFlow(mask: Flow<Int>, bit: Int): Flow<AutomationSignalValue> =
    mask.map { value ->
        AutomationSignalValue.State(if ((value and (1 shl bit)) != 0) "on" else "off")
    }.withAvailability(EspCompanionRepository.connected)

/** One mask bit of one paired board. A blank id is not an index lookup. */
internal fun espRelayMaskMapBitFlow(
    masks: Flow<Map<String, Int>>,
    relayId: String?,
    channel: Int,
): Flow<AutomationSignalValue> =
    combine(
        masks,
        EspCompanionRepository.bleRelays,
        EspCompanionRepository.connected,
    ) { maskMap, relays, connected ->
        if (!connected) return@combine AutomationSignalValue.Unavailable
        val id = EspBleRelayIds.normalize(relayId)
        if (id.isEmpty() || !EspBleRelayChannel.inRange(channel)) {
            return@combine AutomationSignalValue.Unavailable
        }
        if (relays.none { it.id.equals(id, ignoreCase = true) }) {
            return@combine AutomationSignalValue.Unavailable
        }
        val value = maskMap[id] ?: return@combine AutomationSignalValue.Unavailable
        val closed = EspBleRelayChannel.isClosed(value, channel)
        AutomationSignalValue.State(if (closed) "on" else "off")
    }

/**
 * Input levels stay [AutomationSignalValue.Unavailable] until the companion sends a `gpio`
 * snapshot on this link. The default mask (0) and a mask left from the previous session
 * are not a state change.
 */
internal fun espGpioInputFlow(bit: Int): Flow<AutomationSignalValue> =
    combine(
        EspCompanionRepository.connected,
        EspCompanionRepository.gpioInputsReady,
        EspCompanionRepository.gpioMask,
    ) { connected, ready, mask ->
        if (!connected || !ready) {
            AutomationSignalValue.Unavailable
        } else {
            AutomationSignalValue.State(if ((mask and (1 shl bit)) != 0) "on" else "off")
        }
    }.distinctUntilChanged()

internal fun espBleBoundFlow(): Flow<AutomationSignalValue> =
    combine(
        EspCompanionRepository.connected,
        EspCompanionRepository.bleOn,
        EspCompanionRepository.bleMacs,
    ) { connected, bleOn, macs ->
        if (!connected) {
            AutomationSignalValue.Unavailable
        } else {
            AutomationSignalValue.State(
                if (bleOn && macs.isNotEmpty()) "on" else "off",
            )
        }
    }.distinctUntilChanged()

internal fun espBleBatteryFlow(mac: String): Flow<AutomationSignalValue> =
    combine(
        EspCompanionRepository.connected,
        EspCompanionRepository.bleDevices,
    ) { connected, devices ->
        val normalized = mac.trim().lowercase()
        val bat = devices[normalized]?.batteryPercent
        when {
            !connected -> AutomationSignalValue.Unavailable
            bat == null -> AutomationSignalValue.Unavailable
            else -> AutomationSignalValue.Number(bat.toDouble())
        }
    }.distinctUntilChanged()

internal fun foregroundAppFlow(): Flow<AutomationSignalValue> =
    ForegroundAppMonitor.packageName
        .map { pkg ->
            val name = pkg?.trim().orEmpty()
            if (name.isEmpty()) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.State(name)
            }
        }
        .distinctUntilChanged()

internal fun dclUiBooleanFlow(
    read: (vad.dashing.tbox.dcl.DclUiState) -> Boolean?,
): Flow<AutomationSignalValue> =
    vad.dashing.tbox.dcl.DclLauncherApiRepository.uiState
        .map { state ->
            val visible = state?.let(read)
            if (visible == null) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.State(if (visible) "on" else "off")
            }
        }
        .distinctUntilChanged()

/** Package name from DCL UI state; empty / no snapshot → Unavailable. */
internal fun dclUiPackageFlow(
    read: (vad.dashing.tbox.dcl.DclUiState) -> String,
): Flow<AutomationSignalValue> =
    vad.dashing.tbox.dcl.DclLauncherApiRepository.uiState
        .map { state ->
            val pkg = state?.let(read)?.trim().orEmpty()
            if (pkg.isEmpty()) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.State(pkg)
            }
        }
        .distinctUntilChanged()

internal fun dclSmartAccBooleanFlow(
    read: (vad.dashing.tbox.dcl.DclSmartAccState) -> Boolean?,
): Flow<AutomationSignalValue> =
    vad.dashing.tbox.dcl.DclLauncherApiRepository.smartAccState
        .map { state ->
            val value = state?.let(read)
            if (value == null) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.State(if (value) "on" else "off")
            }
        }
        .distinctUntilChanged()

internal fun dclSmartAccNumberFlow(
    read: (vad.dashing.tbox.dcl.DclSmartAccState) -> Int?,
): Flow<AutomationSignalValue> =
    vad.dashing.tbox.dcl.DclLauncherApiRepository.smartAccState
        .map { state ->
            val value = state?.let(read)
            if (value == null) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.Number(value.toDouble())
            }
        }
        .distinctUntilChanged()

internal fun appThemeModeFlow(): Flow<AutomationSignalValue> =
    HeadUnitDayNightRepository.modeState.map { mode ->
        val value = when (mode) {
            HeadUnitDayNightRepository.Mode.LightManual -> "manual_day"
            HeadUnitDayNightRepository.Mode.DarkManual -> "manual_night"
            HeadUnitDayNightRepository.Mode.LightAuto -> "auto_day"
            HeadUnitDayNightRepository.Mode.DarkAuto -> "auto_night"
            null -> null
        }
        value?.let(AutomationSignalValue::State) ?: AutomationSignalValue.Unavailable
    }.distinctUntilChanged()

internal fun appThemeEffectiveFlow(): Flow<AutomationSignalValue> =
    HeadUnitDayNightRepository.modeState.map { mode ->
        val value = when (mode) {
            HeadUnitDayNightRepository.Mode.LightManual,
            HeadUnitDayNightRepository.Mode.LightAuto,
            -> "day"

            HeadUnitDayNightRepository.Mode.DarkManual,
            HeadUnitDayNightRepository.Mode.DarkAuto,
            -> "night"

            null -> null
        }
        value?.let(AutomationSignalValue::State) ?: AutomationSignalValue.Unavailable
    }.distinctUntilChanged()

internal fun huScreenBrightnessFlow(): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return callbackFlow {
        HeadUnitBrightnessRepository.startObserving(context)
        val job = launch {
            HeadUnitBrightnessRepository.brightnessUiLevel.collect { level ->
                trySend(
                    level?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
                        ?: AutomationSignalValue.Unavailable,
                )
            }
        }
        awaitClose {
            job.cancel()
            HeadUnitBrightnessRepository.stopObserving(context)
        }
    }.distinctUntilChanged()
}

internal fun huScreenAutoBrightnessFlow(): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return callbackFlow {
        HeadUnitBrightnessRepository.startObserving(context)
        val job = launch {
            HeadUnitBrightnessRepository.autoBrightness.collect { enabled ->
                trySend(
                    enabled?.let { on -> AutomationSignalValue.State(if (on) "on" else "off") }
                        ?: AutomationSignalValue.Unavailable,
                )
            }
        }
        awaitClose {
            job.cancel()
            HeadUnitBrightnessRepository.stopObserving(context)
        }
    }.distinctUntilChanged()
}

internal fun platformVolumeFlow(
    volume: StateFlow<Int?>,
): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return callbackFlow {
        PlatformAudioRepository.startObserving(context)
        val job = launch {
            volume.collect { level ->
                trySend(
                    level?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
                        ?: AutomationSignalValue.Unavailable,
                )
            }
        }
        awaitClose {
            job.cancel()
            PlatformAudioRepository.stopObserving()
        }
    }.distinctUntilChanged()
}

internal fun platformHeadrestFlow(): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return callbackFlow {
        PlatformAudioRepository.startObserving(context)
        val job = launch {
            PlatformAudioRepository.headrestMode.collect { mode ->
                val key = when (mode) {
                    PlatformAudioDomain.HEADREST_ONLY -> "only"
                    PlatformAudioDomain.HEADREST_ASSIST -> "assist"
                    PlatformAudioDomain.HEADREST_OFF -> "off"
                    else -> null
                }
                trySend(
                    key?.let(AutomationSignalValue::State) ?: AutomationSignalValue.Unavailable,
                )
            }
        }
        awaitClose {
            job.cancel()
            PlatformAudioRepository.stopObserving()
        }
    }.distinctUntilChanged()
}

/**
 * °C from the same thermal zones as the Info «Устройство» block and the temperature widgets.
 * [HuTemperatureInfo] drops CPU/GPU on Android 10 (no `cpuss-*` / `gpu-usr` zones).
 * A missing or unreadable zone is [AutomationSignalValue.Unavailable].
 * Polled at [HuTemperatureInfo.SAMPLE_PERIOD_MS], and the first sample is immediate.
 */
internal fun huTemperatureCelsius(
    reading: HuTemperatureInfo.Reading,
    signal: AutomationSignalId,
): Float? = when (signal) {
    AutomationSignalId.HU_SOC_TEMPERATURE -> reading.socCelsius
    AutomationSignalId.HU_CPU_TEMPERATURE -> reading.cpuCelsius
    AutomationSignalId.HU_GPU_TEMPERATURE -> reading.gpuCelsius
    else -> null
}

internal fun huTemperatureSignalValue(celsius: Float?): AutomationSignalValue =
    celsius?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
        ?: AutomationSignalValue.Unavailable

internal fun huTemperatureFlow(
    signal: AutomationSignalId,
    read: () -> HuTemperatureInfo.Reading = {
        HuTemperatureInfo.read(AutomationSignalCatalog.headUnitMode)
    },
): Flow<AutomationSignalValue> = flow {
    while (true) {
        emit(huTemperatureSignalValue(huTemperatureCelsius(read(), signal)))
        delay(HuTemperatureInfo.SAMPLE_PERIOD_MS)
    }
}.distinctUntilChanged()

/**
 * CPU / free RAM / `/data` fill for automations. Same readers as the tiles and the Info
 * «Загрузка» block. Polled at [HuSystemLoadSignals.SAMPLE_PERIOD_MS].
 * CPU takes two `/proc/stat` snapshots inside one sample ([HuSystemLoadSignals.CPU_PAIR_GAP_MS]),
 * so `flow.first()` (External API / MQTT, 500 ms timeout) already gets a percent.
 * Per-core loads stay on the Info tab.
 */
internal object HuSystemLoadSignals {
    const val SAMPLE_PERIOD_MS = 4_000L

    /**
     * Gap between the two `/proc/stat` snapshots that make one CPU %.
     * Must stay under the External API `flow.first()` timeout (500 ms).
     */
    const val CPU_PAIR_GAP_MS = 200L
}

internal fun huSystemLoadPercentValue(percent: Float?): AutomationSignalValue =
    percent?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
        ?: AutomationSignalValue.Unavailable

/**
 * Age / epoch of the previous successful background-service start.
 * Minutes prefer elapsedRealtime on the same boot (BOOT_COUNT / boot_id / wall mark);
 * epoch stays wall-clock.
 * First emission is immediate so a one-shot `GET /v1/signals` already gets a number or Unavailable.
 */
internal fun previousBackgroundServiceStartValue(number: Double?): AutomationSignalValue =
    number?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
        ?: AutomationSignalValue.Unavailable

internal fun previousBackgroundServiceStartFlow(
    signal: AutomationSignalId,
    nowEpochMs: () -> Long = { System.currentTimeMillis() },
    nowElapsedMs: () -> Long = { SystemClock.elapsedRealtime() },
    minutesSincePrevious: (epochMs: Long, elapsedMs: Long) -> Double? = { epoch, elapsed ->
        BackgroundServiceStartHistory.minutesSincePreviousStart(
            nowEpochMs = epoch,
            nowElapsedMs = elapsed,
        )
    },
    previousEpochSeconds: () -> Double? = {
        BackgroundServiceStartHistory.previousStartEpochSeconds()
    },
    periodMs: Long = BackgroundServiceStartHistory.SAMPLE_PERIOD_MS,
): Flow<AutomationSignalValue> = flow {
    while (true) {
        val value = when (signal) {
            AutomationSignalId.MINUTES_SINCE_PREVIOUS_BACKGROUND_SERVICE_START ->
                previousBackgroundServiceStartValue(
                    minutesSincePrevious(nowEpochMs(), nowElapsedMs()),
                )
            AutomationSignalId.PREVIOUS_BACKGROUND_SERVICE_START_EPOCH_S ->
                previousBackgroundServiceStartValue(previousEpochSeconds())
            else -> AutomationSignalValue.Unavailable
        }
        emit(value)
        delay(periodMs)
    }
}.distinctUntilChanged()

/**
 * One CPU % from two snapshots. Returns null when either read fails or the counters do not move.
 * The gap is inside this call, so the first emission of [huSystemLoadFlow] is already a number.
 */
internal suspend fun readCpuUsagePercent(
    readCpu: () -> SystemMetricsReader.CpuSnapshot?,
    pairGapMs: Long = HuSystemLoadSignals.CPU_PAIR_GAP_MS,
): Float? {
    val first = readCpu() ?: return null
    if (pairGapMs > 0L) delay(pairGapMs)
    val second = readCpu() ?: return null
    return SystemMetricsReader.cpuUsagePercent(first, second)
}

internal fun huSystemLoadFlow(
    signal: AutomationSignalId,
    readCpu: () -> SystemMetricsReader.CpuSnapshot? = { SystemMetricsReader.readCpuSnapshot() },
    readFreeRamPercent: () -> Float? = ::defaultFreeRamPercent,
    readDataFillPercent: () -> Float? = ::defaultDataFillPercent,
    periodMs: Long = HuSystemLoadSignals.SAMPLE_PERIOD_MS,
    cpuPairGapMs: Long = HuSystemLoadSignals.CPU_PAIR_GAP_MS,
): Flow<AutomationSignalValue> = flow {
    while (true) {
        val value = when (signal) {
            AutomationSignalId.CPU_USAGE_PERCENT ->
                huSystemLoadPercentValue(readCpuUsagePercent(readCpu, cpuPairGapMs))
            AutomationSignalId.FREE_RAM_PERCENT ->
                huSystemLoadPercentValue(readFreeRamPercent())
            AutomationSignalId.DATA_FILL_PERCENT ->
                huSystemLoadPercentValue(readDataFillPercent())
            else -> AutomationSignalValue.Unavailable
        }
        emit(value)
        delay(periodMs)
    }
}.distinctUntilChanged()

/**
 * Background-service and Android uptime for automations / External API.
 * Whole seconds; polled at [UptimeSignals.SAMPLE_PERIOD_MS]. First emission is immediate
 * so a one-shot `GET /v1/signals` already gets a number (or Unavailable).
 */
internal object UptimeSignals {
    const val SAMPLE_PERIOD_MS = 1_000L
}

internal fun uptimeSecondsValue(seconds: Double?): AutomationSignalValue =
    seconds?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
        ?: AutomationSignalValue.Unavailable

internal fun uptimeSignalFlow(
    signal: AutomationSignalId,
    nowElapsedMs: () -> Long = { SystemClock.elapsedRealtime() },
    serviceUptimeSeconds: (Long) -> Double? = AutomationUiSnapshot::serviceUptimeSeconds,
    periodMs: Long = UptimeSignals.SAMPLE_PERIOD_MS,
): Flow<AutomationSignalValue> = flow {
    while (true) {
        val now = nowElapsedMs()
        val value = when (signal) {
            AutomationSignalId.BACKGROUND_SERVICE_UPTIME_S ->
                uptimeSecondsValue(serviceUptimeSeconds(now))
            AutomationSignalId.ANDROID_UPTIME_S ->
                uptimeSecondsValue((now.coerceAtLeast(0L) / 1000L).toDouble())
            else -> AutomationSignalValue.Unavailable
        }
        emit(value)
        delay(periodMs)
    }
}.distinctUntilChanged()

private fun defaultFreeRamPercent(): Float? {
    val context = AppContextHolder.appContextOrNull ?: return null
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: return null
    return runCatching { SystemMetricsReader.freeRamPercent(activityManager) }.getOrNull()
}

private fun defaultDataFillPercent(): Float? {
    val path = runCatching { Environment.getDataDirectory().absolutePath }.getOrNull()
        ?: return null
    return SystemMetricsReader.readDiskUsage(path)?.usedPercent
}

/** `on` when the shared STATUS poll has a reply; `off` when it does not. Does not wake camd. */
internal fun camdServiceListeningValue(status: CamdServiceStatus?): AutomationSignalValue =
    AutomationSignalValue.State(if (status != null) "on" else "off")

/** STATUS `keep_avm=`. Unavailable until a reply arrives. */
internal fun camdKeepAvmEnabledValue(status: CamdServiceStatus?): AutomationSignalValue =
    if (status == null) {
        AutomationSignalValue.Unavailable
    } else {
        AutomationSignalValue.State(if (status.keepAvm) "on" else "off")
    }

/** STATUS `avm=` token (`running` / `stopped`, or whatever camd sent). */
internal fun camdAvmStateValue(status: CamdServiceStatus?): AutomationSignalValue {
    val avm = status?.avm?.trim().orEmpty()
    return if (avm.isEmpty()) {
        AutomationSignalValue.Unavailable
    } else {
        AutomationSignalValue.State(avm)
    }
}

/**
 * STATUS `windows=`: `none`, or ids joined the same way (`4,8`).
 * Trigger/condition match is membership: expected `4` is true while 4 is in the set.
 */
internal fun camdOpenWindowsValue(status: CamdServiceStatus?): AutomationSignalValue {
    if (status == null) return AutomationSignalValue.Unavailable
    if (status.windows.isEmpty()) return AutomationSignalValue.State("none")
    return AutomationSignalValue.State(status.windows.joinToString(","))
}

/**
 * One known window: `on` when [cameraId] is in STATUS `windows=`, `off` when STATUS
 * arrived without it, Unavailable before the first reply.
 */
internal fun camdWindowOpenValue(cameraId: Int, status: CamdServiceStatus?): AutomationSignalValue {
    if (status == null) return AutomationSignalValue.Unavailable
    return AutomationSignalValue.State(if (cameraId in status.windows) "on" else "off")
}

internal fun wifiSnapshotFlow(): Flow<WifiStaSnapshot> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(
            WifiStaSnapshot(
                radioEnabled = false,
                associated = false,
                ssid = null,
                radioAvailable = false,
                connectionAvailable = false,
                ssidAvailable = false,
            ),
        )
    return WifiStaController.snapshots(context)
}

internal fun bluetoothSnapshotFlow(): Flow<BluetoothRadioSnapshot> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(
            BluetoothRadioSnapshot(
                enabled = false,
                connected = emptyList(),
                radioAvailable = false,
                devicesAvailable = false,
            ),
        )
    BluetoothController.start(context)
    return BluetoothController.snapshot
}

internal fun wifiEnabledAutomationValue(snapshot: WifiStaSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable) AutomationSignalValue.Unavailable
    else AutomationSignalValue.State(snapshot.radioState())

internal fun wifiAssociatedAutomationValue(snapshot: WifiStaSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable || !snapshot.connectionAvailable) AutomationSignalValue.Unavailable
    else AutomationSignalValue.State(snapshot.associatedState())

internal fun wifiSsidAutomationValue(snapshot: WifiStaSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable || !snapshot.connectionAvailable || !snapshot.ssidAvailable) {
        AutomationSignalValue.Unavailable
    } else {
        AutomationSignalValue.State(snapshot.ssidState())
    }

internal fun bluetoothEnabledAutomationValue(snapshot: BluetoothRadioSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable) AutomationSignalValue.Unavailable
    else AutomationSignalValue.State(snapshot.enabledState())

internal fun bluetoothConnectedAutomationValue(snapshot: BluetoothRadioSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable || !snapshot.devicesAvailable) AutomationSignalValue.Unavailable
    else AutomationSignalValue.State(snapshot.connectedState())

internal fun bluetoothDeviceAutomationValue(snapshot: BluetoothRadioSnapshot): AutomationSignalValue =
    if (!snapshot.radioAvailable || !snapshot.devicesAvailable) AutomationSignalValue.Unavailable
    else AutomationSignalValue.State(snapshot.connectedAddressesState())

internal fun geoDisplayFlow(): Flow<AutomationSignalValue> =
    GeoDisplayRepository.state
        .map { state ->
            val lat = state.latitude
            val lon = state.longitude
            if (
                state.indicator == LocIndicatorState.NONE ||
                state.indicator == LocIndicatorState.LOST ||
                !lat.isFinite() ||
                !lon.isFinite()
            ) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.Position(lat, lon)
            }
        }
        .distinctUntilChanged()

internal fun locationSourceSettingFlow(): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return vad.dashing.tbox.SettingsManager(context).locationSourceFlow
        .map { source ->
            AutomationSignalValue.State(GeoAutomationSignals.locationSourceKey(source))
        }
        .distinctUntilChanged()
}

internal fun modemSourceSettingFlow(): Flow<AutomationSignalValue> {
    val context = AppContextHolder.appContextOrNull
        ?: return flowOf(AutomationSignalValue.Unavailable)
    return vad.dashing.tbox.SettingsManager(context).modemSourceFlow
        .map { source ->
            AutomationSignalValue.State(
                vad.dashing.tbox.wifimodem.ModemAutomationStates.modemSourceKey(source),
            )
        }
        .distinctUntilChanged()
}

internal fun activeTripDistanceFlow(): Flow<AutomationSignalValue> =
    TripRepository.activeTrip.map { trip ->
        val t = trip?.takeIf { it.isCurrentActive }
        t?.distanceKm?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
            ?: AutomationSignalValue.Unavailable
    }.distinctUntilChanged()

internal fun activeTripAvgFuelFlow(): Flow<AutomationSignalValue> =
    TripRepository.activeTrip.map { trip ->
        val t = trip?.takeIf { it.isCurrentActive } ?: return@map AutomationSignalValue.Unavailable
        TripRepository.averageFuelConsumptionLitersPer100Km(t)
            ?.toDouble()
            ?.takeIf(Double::isFinite)
            ?.let(AutomationSignalValue::Number)
            ?: AutomationSignalValue.Unavailable
    }.distinctUntilChanged()

internal fun activeTripDurationFlow(): Flow<AutomationSignalValue> =
    TripRepository.activeTrip.map { trip ->
        val t = trip?.takeIf { it.isCurrentActive } ?: return@map AutomationSignalValue.Unavailable
        val seconds =
            (t.movingTimeMs + t.idleTimeMs + t.parkingTimeMs).coerceAtLeast(0L) / 1000.0
        AutomationSignalValue.Number(seconds)
    }.distinctUntilChanged()

internal fun activeTripMotorHoursFlow(): Flow<AutomationSignalValue> =
    TripRepository.activeTrip.map { trip ->
        val t = trip?.takeIf { it.isCurrentActive } ?: return@map AutomationSignalValue.Unavailable
        t.engineRunningTimeHours().toDouble().takeIf(Double::isFinite)
            ?.let(AutomationSignalValue::Number)
            ?: AutomationSignalValue.Unavailable
    }.distinctUntilChanged()

internal fun mediaNowPlayingFlow(
    pick: (MediaPlayerState) -> String,
): Flow<AutomationSignalValue> =
    SharedMediaControlService.playerStates
        .map { states ->
            val selected = selectMediaPlayerState(states)
            val text = selected?.let(pick)?.trim().orEmpty()
            if (selected == null || text.isEmpty()) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.State(text)
            }
        }
        .distinctUntilChanged()

internal fun mediaPlaybackNumberFlow(
    pick: (MediaPlayerState, Long) -> Double,
): Flow<AutomationSignalValue> =
    SharedMediaControlService.playerStates
        .map { states ->
            val selected = selectMediaPlayerState(states)
                ?: return@map AutomationSignalValue.Unavailable
            val value = pick(selected, SystemClock.elapsedRealtime())
            if (!value.isFinite()) {
                AutomationSignalValue.Unavailable
            } else {
                AutomationSignalValue.Number(value)
            }
        }
        .distinctUntilChanged()

internal fun selectMediaPlayerState(
    states: Map<String, MediaPlayerState>,
): MediaPlayerState? {
    if (states.isEmpty()) return null
    val values = states.values
    return values.firstOrNull { it.isPlaying && (it.track.isNotBlank() || it.artist.isNotBlank()) }
        ?: values.firstOrNull { it.track.isNotBlank() || it.artist.isNotBlank() }
        ?: values.firstOrNull { it.isPlaying }
}

internal fun <T : Number> Flow<T?>.numberFlow(): Flow<AutomationSignalValue> =
    map { value ->
        value?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
            ?: AutomationSignalValue.Unavailable
    }

internal fun Flow<UInt?>.uintNumberFlow(): Flow<AutomationSignalValue> =
    map { value ->
        value?.toDouble()?.let(AutomationSignalValue::Number) ?: AutomationSignalValue.Unavailable
    }

internal fun Flow<Wheels>.wheelNumberFlow(
    selector: (Wheels) -> Float?,
): Flow<AutomationSignalValue> =
    map { wheels ->
        selector(wheels)?.toDouble()?.takeIf(Double::isFinite)?.let(AutomationSignalValue::Number)
            ?: AutomationSignalValue.Unavailable
    }

internal fun Flow<MbCanBinaryState>.binaryFlow(): Flow<AutomationSignalValue> =
    map { state ->
        when (state) {
            MbCanBinaryState.Off -> AutomationSignalValue.State("off")
            MbCanBinaryState.On -> AutomationSignalValue.State("on")
            is MbCanBinaryState.Unavailable,
            MbCanBinaryState.Unknown,
            -> AutomationSignalValue.Unavailable
        }
    }

internal fun Flow<BodyComfortRawRead>.shadeRoofStateFlow(
    selector: (BodyComfortRawRead) -> Int?,
    allowTilt: Boolean,
): Flow<AutomationSignalValue> = map { raw ->
    val value = selector(raw)
    when {
        value == null -> AutomationSignalValue.Unavailable
        BodyComfortDomain.shadeRoofTilted(value) ->
            if (allowTilt) {
                AutomationSignalValue.State(BodyComfortDomain.STATE_TILT)
            } else {
                AutomationSignalValue.Unavailable
            }
        BodyComfortDomain.shadeRoofPercent(value) != null -> AutomationSignalValue.State("$value%")
        else -> AutomationSignalValue.Unavailable
    }
}

internal fun Flow<BodyComfortRawRead>.windowStateFlow(
    selector: (BodyComfortRawRead) -> Int?,
): Flow<AutomationSignalValue> = combine(UniversalCanRepository.mode) { raw, mode ->
    val value = selector(raw)
    val state = if (mode == HeadUnitCanMode.Android10Vhal) {
        BodyComfortDomain.windowStateValueA10(value)
    } else {
        BodyComfortDomain.windowStateValue(value)
    }
    state?.let(AutomationSignalValue::State) ?: AutomationSignalValue.Unavailable
}

internal fun Flow<MbCanSeatModeState>.seatModeFlow(): Flow<AutomationSignalValue> =
    map { state ->
        val value = when (state) {
            MbCanSeatModeState.Off -> "off"
            is MbCanSeatModeState.Heat -> "heat_${state.level}"
            is MbCanSeatModeState.Vent -> "vent_${state.level}"
            is MbCanSeatModeState.Unavailable,
            MbCanSeatModeState.Unknown,
            -> null
        }
        value?.let(AutomationSignalValue::State) ?: AutomationSignalValue.Unavailable
    }

internal fun Flow<AutomationSignalValue>.withAvailability(
    availability: Flow<Boolean>,
): Flow<AutomationSignalValue> =
    combine(availability) { value, available ->
        if (available) value else AutomationSignalValue.Unavailable
    }.distinctUntilChanged()
