package vad.dashing.tbox

import java.text.SimpleDateFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import java.util.Date
import vad.dashing.tbox.wifimodem.WifiModemLinkStatus
import vad.dashing.tbox.internet.HuInternetStatus

data class NetState(
    val csq: Int = 99,
    val signalLevel: Int = 0,
    /**
     * Cellular strength in dBm when known (Wi‑Fi modem HTTP: RSSI / RSCP / RSRP).
     * Null for TBox MDC path or when the modem did not report a value.
     */
    val signalDbm: Int? = null,
    /** `2G` / `3G` / `4G` / [vad.dashing.tbox.wifimodem.ModemStatusCodes.NET_NONE] / `-`. */
    val netStatus: String = "",
    /** See [vad.dashing.tbox.wifimodem.ModemStatusCodes] (`home`, `roaming`, `none`, …). */
    val regStatus: String = "",
    /** See [vad.dashing.tbox.wifimodem.ModemStatusCodes] (`ready`, `pin`, `none`, …). */
    val simStatus: String = "",
    val connectionChangeTime: Date? = null,
    /** Downlink throughput in bytes/s when known (Wi‑Fi modem HTTP). */
    val downloadSpeedBps: Long? = null,
    /** Uplink throughput in bytes/s when known (Wi‑Fi modem HTTP). */
    val uploadSpeedBps: Long? = null,
)

data class NetValues(
    val imei: String = "",
    val iccid: String = "",
    val imsi: String = "",
    val operator: String = ""
)

data class APNState(
    val apnStatus: Boolean? = null,
    val apnType: String = "",
    val apnIP: String = "",
    val apnGate: String = "",
    val apnDNS1: String = "",
    val apnDNS2: String = "",
    val changeTime: Date? = null
)

data class LocValues(
    val rawValue: String = "",
    val locateStatus: Boolean = false,
    val utcTime: UtcTime? = null,
    val longitude: Double = 0.0,
    val latitude: Double = 0.0,
    val altitude: Double = 0.0,
    val visibleSatellites: Int = 0,
    val usingSatellites: Int = 0,
    val speed: Float = 0f,
    val trueDirection: Float = 0f,
    val magneticDirection: Float = 0f,
    /** Horizontal DOP from GGA/GSA when known. */
    val hdop: Float? = null,
    /** Position DOP from GSA when known. */
    val pdop: Float? = null,
    /** Vertical DOP from GSA when known. */
    val vdop: Float? = null,
    /**
     * Horizontal RMS from GST (`sqrt(stdLat²+stdLon²)`), meters.
     * Preferred over HDOP for mock [Location] accuracy when present.
     */
    val hrms: Float? = null,
    /** Vertical RMS / stdAlt from GST, meters. */
    val vrms: Float? = null,
    /**
     * NMEA GGA fix quality (0=none, 1=GPS, 2=DGPS, 4=RTK fixed, 5=RTK float, …).
     * Used for mock extras `diffStatus`.
     */
    val fixQuality: Int? = null,
    /** Age of differential corrections from GGA, seconds (when present). */
    val diffAgeSec: Float? = null,
    val updateTime: Date? = null,
)

data class UtcTime(
    val year: Int = 0,
    val month: Int = 0,
    val day: Int = 0,
    val hour: Int = 0,
    val minute: Int = 0,
    val second: Int = 0
) {
    fun formatDateTime(): String {
        return "%02d.%02d.%02d %02d:%02d:%02d".format(
            day, month, year, hour, minute, second
        )
    }

    fun toLocalDateTime(): LocalDateTime? {
        return if (isValid()) {
            LocalDateTime.of(year, month, day, hour, minute, second)
        } else {
            null
        }
    }

    fun toLocalTime(): LocalTime? {
        return if (hour in 0..23 && minute in 0..59 && second in 0..59) {
            LocalTime.of(hour, minute, second)
        } else {
            null
        }
    }

    fun isValid(): Boolean {
        return year > 0 && month in 1..12 && day in 1..31 &&
                hour in 0..23 && minute in 0..59 && second in 0..59
    }
}

data class VoltagesState(
    val voltage1: Float? = null,
    val voltage2: Float? = null,
    val voltage3: Float? = null,
    val updateTime: Date? = null,
)

data class HdmData(
    val isPower: Boolean = false,
    val isIgnition: Boolean = false,
    val isCan: Boolean = false,
)

object TboxRepository {
    private enum class LogLevel(val priority: Int) {
        DEBUG(0),
        INFO(1),
        WARN(2),
        ERROR(3),
    }

    private val _netState = MutableStateFlow(NetState())
    val netState: StateFlow<NetState> = _netState.asStateFlow()

    private val _netValues = MutableStateFlow(NetValues())
    val netValues: StateFlow<NetValues> = _netValues.asStateFlow()

    private val _apnState = MutableStateFlow(APNState())
    val apnState: StateFlow<APNState> = _apnState.asStateFlow()

    private val _apn2State = MutableStateFlow(APNState())
    val apn2State: StateFlow<APNState> = _apn2State.asStateFlow()

    private val _apnStatus = MutableStateFlow(false)
    val apnStatus: StateFlow<Boolean> = _apnStatus.asStateFlow()

    private val _wifiModemLinkStatus = MutableStateFlow(WifiModemLinkStatus.IDLE)
    val wifiModemLinkStatus: StateFlow<WifiModemLinkStatus> = _wifiModemLinkStatus.asStateFlow()

    private val _huInternetStatus = MutableStateFlow(HuInternetStatus.UNKNOWN)
    val huInternetStatus: StateFlow<HuInternetStatus> = _huInternetStatus.asStateFlow()

    private val _voltages = MutableStateFlow(VoltagesState())
    val voltages: StateFlow<VoltagesState> = _voltages.asStateFlow()

    private val _hdm = MutableStateFlow(HdmData())
    val hdm: StateFlow<HdmData> = _hdm.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _atLogs = MutableStateFlow<List<String>>(emptyList())
    val atLogs: StateFlow<List<String>> = _atLogs.asStateFlow()

    private val _tboxConnected = MutableStateFlow(false)
    val tboxConnected: StateFlow<Boolean> = _tboxConnected.asStateFlow()

    private val _preventRestartSend = MutableStateFlow(false)
    val preventRestartSend: StateFlow<Boolean> = _preventRestartSend.asStateFlow()

    private val _tboxAppSuspended = MutableStateFlow(false)
    val tboxAppSuspended: StateFlow<Boolean> = _tboxAppSuspended.asStateFlow()

    private val _tboxAppStoped = MutableStateFlow(false)
    val tboxAppStoped: StateFlow<Boolean> = _tboxAppStoped.asStateFlow()

    private val _tboxMdcSuspended = MutableStateFlow(false)
    val tboxMdcSuspended: StateFlow<Boolean> = _tboxMdcSuspended.asStateFlow()

    private val _tboxMdcStoped = MutableStateFlow(false)
    val tboxMdcStoped: StateFlow<Boolean> = _tboxMdcStoped.asStateFlow()

    private val _tboxSwdSuspended = MutableStateFlow(false)
    val tboxSwdSuspended: StateFlow<Boolean> = _tboxSwdSuspended.asStateFlow()

    private val _tboxLocSuspended = MutableStateFlow(false)
    val tboxLocSuspended: StateFlow<Boolean> = _tboxLocSuspended.asStateFlow()

    private val _tboxAppVersionAnswer = MutableStateFlow(false)
    val tboxAppVersionAnswer: StateFlow<Boolean> = _tboxAppVersionAnswer.asStateFlow()

    private val _tboxMdcVersionAnswer = MutableStateFlow(false)
    val tboxMdcVersionAnswer: StateFlow<Boolean> = _tboxMdcVersionAnswer.asStateFlow()

    //private val _locationSubscribed = MutableStateFlow(false)
    //val locationSubscribed: StateFlow<Boolean> = _locationSubscribed.asStateFlow()

    private val _tboxConnectionTime = MutableStateFlow(Date())
    val tboxConnectionTime: StateFlow<Date> = _tboxConnectionTime.asStateFlow()

    private val _serviceStartTime = MutableStateFlow(Date())
    val serviceStartTime: StateFlow<Date> = _serviceStartTime.asStateFlow()

    private val _locationUpdateTime = MutableStateFlow<Date?>(null)
    val locationUpdateTime: StateFlow<Date?> = _locationUpdateTime.asStateFlow()

    private val _modemStatus = MutableStateFlow(0)
    val modemStatus: StateFlow<Int> = _modemStatus.asStateFlow()

    private val _locValues = MutableStateFlow(LocValues())
    val locValues: StateFlow<LocValues> = _locValues.asStateFlow()

    private val _isLocValuesTrue = MutableStateFlow(false)
    val isLocValuesTrue: StateFlow<Boolean> = _isLocValuesTrue.asStateFlow()

    private val _currentTheme = MutableStateFlow(1)
    val currentTheme: StateFlow<Int> = _currentTheme.asStateFlow()

    private val _canFrameTime = MutableStateFlow<Date?>(null)
    val canFrameTime: StateFlow<Date?> = _canFrameTime.asStateFlow()

    private val _cycleSignalTime = MutableStateFlow<Date?>(null)
    val cycleSignalTime: StateFlow<Date?> = _cycleSignalTime.asStateFlow()

    private val _didDataCSV = MutableStateFlow<List<String>>(emptyList())
    val didDataCSV: StateFlow<List<String>> = _didDataCSV.asStateFlow()

    private val _floatingDashboardShownIds = MutableStateFlow<Set<String>>(emptySet())
    val floatingDashboardShownIds: StateFlow<Set<String>> = _floatingDashboardShownIds.asStateFlow()

    private val _mediaAutoPlayConsumed = MutableStateFlow(false)
    val mediaAutoPlayConsumed: StateFlow<Boolean> = _mediaAutoPlayConsumed.asStateFlow()

    private val _gateVersion = MutableStateFlow<String>("")
    val gateVersion: StateFlow<String> = _gateVersion.asStateFlow()

    private const val MAX_LOGS = 500
    private const val MAX_DIDS = 300

    private val timeFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }
    @Volatile
    private var minLogLevel: LogLevel? = null

    private fun <T> MutableStateFlow<T>.setIfChanged(newValue: T) {
        if (value != newValue) {
            value = newValue
        }
    }

    private fun parseLogLevel(rawLevel: String?): LogLevel? {
        return when (rawLevel?.trim()?.uppercase(Locale.ROOT)) {
            "DEBUG" -> LogLevel.DEBUG
            "INFO" -> LogLevel.INFO
            "WARN" -> LogLevel.WARN
            "ERROR" -> LogLevel.ERROR
            else -> null
        }
    }

    fun updateMinLogLevel(level: String?) {
        minLogLevel = if (level == null) {
            null
        } else {
            parseLogLevel(level) ?: LogLevel.INFO
        }
    }

    private fun shouldPersistLogEntry(level: String): Boolean {
        val threshold = minLogLevel ?: return true
        val entryLevel = parseLogLevel(level) ?: return true
        return entryLevel.priority >= threshold.priority
    }

    /** User mark in the journal: a timestamped line the log tool correlates with nearby CAN changes. */
    fun addJournalMark(text: String) {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(160)
        addLog("INFO", "CANDIAG_MARK", if (clean.isEmpty()) "MARK" else "MARK $clean")
    }

    fun addLog(level: String, tag: String, message: String) {
        if (!shouldPersistLogEntry(level)) {
            return
        }
        val timestamp = timeFormat.get()?.format(Date())
        val logEntry = "[$timestamp] $level: $tag. $message"

        _logs.update { currentLogs ->
            (currentLogs + logEntry).takeLast(MAX_LOGS)
        }
        if (AppLogFileRecorder.isRecording()) {
            AppLogFileRecorder.append(logEntry)
        }
    }

    fun addFileOnlyLog(level: String, tag: String, message: String) {
        if (!shouldPersistLogEntry(level)) {
            return
        }
        if (!AppLogFileRecorder.isRecording()) {
            return
        }
        val timestamp = timeFormat.get()?.format(Date())
        AppLogFileRecorder.append("[$timestamp] $level: $tag. $message")
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun addATLog(message: String) {
        val timestamp = timeFormat.get()?.format(Date())
        val logEntry = "[$timestamp]: $message"

        _atLogs.update { currentLogs ->
            (currentLogs + logEntry).takeLast(MAX_LOGS)
        }
    }

    fun clearATLogs() {
        _atLogs.value = emptyList()
    }

    fun addDidDataCSV(did: String, rawValue: String, value: String) {
        val entry = "$did;$rawValue;$value"

        _didDataCSV.update { currentData ->
            (currentData + entry).takeLast(MAX_DIDS)
        }
    }

    fun updateCycleSignalTime() {
        _cycleSignalTime.value = Date()
    }

    fun updateCanFrameTime() {
        _canFrameTime.value = Date()
    }

    fun updateTboxConnected(value: Boolean) {
        _tboxConnected.setIfChanged(value)
    }

    /*fun updateLocationSubscribed(value: Boolean) {
        _locationSubscribed.value = value
    }*/

    fun updateTboxConnectionTime() {
        _tboxConnectionTime.value = Date()
    }

    fun updateServiceStartTime() {
        _serviceStartTime.value = Date()
    }

    fun updateLocationUpdateTime() {
        if (!vad.dashing.tbox.location.SimulatedLocationSourceLoss.acceptsLocationUpdates()) return
        _locationUpdateTime.value = Date()
    }

    fun updateModemStatus(value: Int) {
        _modemStatus.setIfChanged(value)
    }

    fun updateCurrentTheme(value: Int) {
        _currentTheme.setIfChanged(value)
    }

    fun updateNetState(newState: NetState) {
        _netState.setIfChanged(newState)
    }

    fun updateNetValues(newValues: NetValues) {
        _netValues.setIfChanged(newValues)
    }

    fun updateAPNState(newState: APNState) {
        _apnState.setIfChanged(newState)
    }

    fun updateAPN2State(newState: APNState) {
        _apn2State.setIfChanged(newState)
    }

    fun updateAPNStatus(value: Boolean) {
        _apnStatus.setIfChanged(value)
    }

    fun updateWifiModemLinkStatus(status: WifiModemLinkStatus) {
        _wifiModemLinkStatus.setIfChanged(status)
    }

    fun updateHuInternetStatus(status: HuInternetStatus) {
        _huInternetStatus.setIfChanged(status)
    }

    fun updateLocValues(newValues: LocValues) {
        if (!vad.dashing.tbox.location.SimulatedLocationSourceLoss.acceptsLocationUpdates()) return
        _locValues.setIfChanged(newValues)
    }

    /**
     * Clears the active GNSS mirror used by truth / mock.
     *
     * [preserveTimestamps] keeps the last packet clock and the last fix time so the debug
     * rows stay visible after the stream goes silent. Coordinates and [LocValues.locateStatus]
     * are still dropped — a frozen fix must not look live. Source switches and the simulated
     * loss switch pass false and wipe the clocks too.
     */
    fun clearActiveLocation(preserveTimestamps: Boolean = false) {
        val previousChange = _locValues.value.updateTime
        _locValues.value = if (preserveTimestamps) {
            LocValues(updateTime = previousChange)
        } else {
            LocValues()
        }
        if (!preserveTimestamps) {
            _locationUpdateTime.value = null
        }
    }

    fun updateIsLocValuesTrue(newValues: Boolean) {
        _isLocValuesTrue.setIfChanged(
            newValues && vad.dashing.tbox.location.SimulatedLocationSourceLoss.acceptsLocationUpdates(),
        )
    }

    fun updatePreventRestartSend(newValue: Boolean) {
        _preventRestartSend.setIfChanged(newValue)
    }

    fun updateTboxAppSuspended(newValue: Boolean) {
        _tboxAppSuspended.setIfChanged(newValue)
    }

    fun updateTboxAppStoped(newValue: Boolean) {
        _tboxAppStoped.setIfChanged(newValue)
    }

    fun updateTboxMdcSuspended(newValue: Boolean) {
        _tboxMdcSuspended.setIfChanged(newValue)
    }

    fun updateTboxMdcStoped(newValue: Boolean) {
        _tboxMdcStoped.setIfChanged(newValue)
    }

    fun updateTboxSwdSuspended(newValue: Boolean) {
        _tboxSwdSuspended.setIfChanged(newValue)
    }

    fun updateTboxLocSuspended(newValue: Boolean) {
        _tboxLocSuspended.setIfChanged(newValue)
    }

    fun updateTboxAppVersionAnswer(newValue: Boolean) {
        _tboxAppVersionAnswer.setIfChanged(newValue)
    }

    fun updateTboxMdcVersionAnswer(newValue: Boolean) {
        _tboxMdcVersionAnswer.setIfChanged(newValue)
    }

    fun updateVoltages(newValue: VoltagesState) {
        _voltages.setIfChanged(newValue)
    }

    fun updateHdm(newValue: HdmData) {
        _hdm.setIfChanged(newValue)
    }

    fun updateGateVersion(value: String) {
        _gateVersion.setIfChanged(value)
    }

    /**
     * Reset TBox connection-side state (e.g. UDP disconnect / «Не подключаться к TBox»).
     *
     * When [preserveWifiModemMirror] is true (active [vad.dashing.tbox.wifimodem.ModemSource.WIFI_HTTP]),
     * leave shared net/APN sinks and [wifiModemLinkStatus] alone — the Wi‑Fi HTTP poller owns them
     * and a TBox-side disconnect must not flash empty «Модем → Данные» / wipe link.
     */
    fun resetConnectionData(preserveWifiModemMirror: Boolean = false) {
        _tboxConnected.value = false
        if (!preserveWifiModemMirror) {
            _netState.value = NetState()
            _apnState.value = APNState()
            _apn2State.value = APNState()
            _apnStatus.value = false
            _wifiModemLinkStatus.value = WifiModemLinkStatus.IDLE
        }
        _huInternetStatus.value = HuInternetStatus.UNKNOWN
        _preventRestartSend.value = false
        _tboxAppSuspended.value = false
        _tboxAppStoped.value = false
        _tboxMdcSuspended.value = false
        _tboxMdcStoped.value = false
        _tboxSwdSuspended.value = false
        _tboxLocSuspended.value = false
        _gateVersion.value = ""
    }

    fun updateFloatingDashboardShown(panelId: String, isShown: Boolean) {
        if (panelId.isBlank()) return
        _floatingDashboardShownIds.update { current ->
            if (isShown) {
                current + panelId
            } else {
                current - panelId
            }
        }
    }

    /**
     * Global one-shot gate for music widget autoplay within current process lifetime.
     * Returns true only for the first successful consumer.
     */
    @Synchronized
    fun tryConsumeMediaAutoPlayOnce(): Boolean {
        if (_mediaAutoPlayConsumed.value) return false
        _mediaAutoPlayConsumed.value = true
        return true
    }
}
