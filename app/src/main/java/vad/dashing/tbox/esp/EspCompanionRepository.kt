package vad.dashing.tbox.esp

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import vad.dashing.tbox.LocValues
import vad.dashing.tbox.automation.AutomationHardKeyStatus
import vad.dashing.tbox.automation.AutomationTriggerEspGpioBtnEventBus

/** Two relay keepalives (12 s). A quieter board is offline. */
const val BLE_RELAY_ONLINE_MS = 24_000L

/** After hello advertises BLE, wait this long for bleStatus before asking hello again. */
const val BLE_STATUS_REFRESH_AFTER_MS = 1_500L

/** Cap hello retries while waiting for a complete bleStatus on one USB link. */
const val BLE_STATUS_REFRESH_MAX_ATTEMPTS = 8

data class EspDeviceInfo(
    val firmwareVersion: String = "",
    val gpioInCount: Int = 0,
    val relayCount: Int = 0,
    val gnss: Boolean = false,
    val gnssChip: String = "",
    val gnssModel: String = "",
    val um980: Boolean = false,
    val um980Baud: Int = 115200,
    val can: Boolean = false,
    val canBackend: String = "",
    val canBaud: Int = 500_000,
    val canLight: Boolean = false,
    val mag: Boolean = false,
    val magChip: String = "",
    val magSeen: List<String> = emptyList(),
    val magSupported: Boolean = false,
    val ble: Boolean = false,
    val bleOn: Boolean = false,
    val bleMacs: List<String> = emptyList(),
    val bleKey: Boolean = false,
    val ap: Boolean = false,
    val phone: Boolean = false,
    val bleRelay: Boolean = false,
)

sealed interface PhoneUsbEvent {
    data class Command(val op: Int, val seat: Int, val arg: Int) : PhoneUsbEvent
    data object SnapReq : PhoneUsbEvent
}

data class EspApStatus(
    val on: Boolean = false,
    val sta: Boolean = false,
    val ssid: String = "",
    val password: String = "",
    val ip: String = "",
    val freqMhz: Int = 0,
    val channel: Int = 0,
    val huIp: String = "",
    val panelPort: Int = 8765,
)

data class EspBleBtnEvent(
    val mac: String,
    val btn: Int,
    val act: String,
    val bat: Int = -1,
    val rssi: Int = 0,
    val ms: Long = 0L,
    val atMs: Long = System.currentTimeMillis(),
)

/** Per-MAC runtime BLE state from companion `bleBtn` / `bleStatus`. */
data class EspBleDeviceRuntime(
    val mac: String,
    val batteryPercent: Int? = null,
    val lastBtn: Int? = null,
    val lastAct: String? = null,
    val lastRssi: Int? = null,
    val lastAtMs: Long = 0L,
) {
    fun lastEventLabel(): String {
        val btn = lastBtn ?: return "—"
        val act = lastAct?.ifBlank { null } ?: "—"
        val rssiPart = lastRssi?.let { " rssi=$it" }.orEmpty()
        return "btn$btn $act$rssiPart"
    }
}

data class EspMagSample(
    val chip: String = "",
    val hx: Float = 0f,
    val hy: Float = 0f,
    val hz: Float = 0f,
    val headingDeg: Float = 0f,
    val fs: Float = 0f,
    val ok: Boolean = false,
)

data class Um980LastResponse(
    val cmd: String = "",
    val lines: List<String> = emptyList(),
    val ok: Boolean = false,
    val atMs: Long = 0L,
)

enum class Um980LogDirection {
    TX,
    RX,
}

data class Um980LogEntry(
    val atMs: Long,
    val direction: Um980LogDirection,
    val text: String,
)

enum class CompanionLogDirection {
    TX,
    RX,
}

data class CanLogEntry(
    val atMs: Long,
    val direction: CompanionLogDirection,
    val frame: CanFrame,
)

/**
 * Live state of the ESP32 USB companion.
 * GPS from the device is also mirrored into [vad.dashing.tbox.TboxRepository] when
 * [LocationSource.ESP32] is selected (see [EspCompanionManager]).
 */
object EspCompanionRepository {
    private const val UM980_LOG_MAX = 100
    private const val UM980_GEO_LOG_MIN_INTERVAL_MS = 5_000L
    private const val MAG_LOG_MIN_INTERVAL_MS = 5_000L
    private const val CAN_LOG_MAX = 200

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _deviceInfo = MutableStateFlow(EspDeviceInfo())
    val deviceInfo: StateFlow<EspDeviceInfo> = _deviceInfo.asStateFlow()

    private val _locValues = MutableStateFlow(LocValues())
    val locValues: StateFlow<LocValues> = _locValues.asStateFlow()

    private val _gpioMask = MutableStateFlow(0)
    val gpioMask: StateFlow<Int> = _gpioMask.asStateFlow()

    /**
     * True only after a full `gpio` snapshot on the current link.
     * USB connect and `gpioEvent` update the mask earlier; automations must not
     * treat that as a level change.
     */
    private val gpioLevelLock = Any()
    private val _gpioInputsReady = MutableStateFlow(false)
    val gpioInputsReady: StateFlow<Boolean> = _gpioInputsReady.asStateFlow()

    private val _relayMask = MutableStateFlow(0)
    val relayMask: StateFlow<Int> = _relayMask.asStateFlow()

    private val _lastHeartbeatAtMs = MutableStateFlow(0L)
    val lastHeartbeatAtMs: StateFlow<Long> = _lastHeartbeatAtMs.asStateFlow()

    private val _lastGpsAtMs = MutableStateFlow(0L)
    val lastGpsAtMs: StateFlow<Long> = _lastGpsAtMs.asStateFlow()

    private val _lastMag = MutableStateFlow(EspMagSample())
    val lastMag: StateFlow<EspMagSample> = _lastMag.asStateFlow()

    private val _lastMagAtMs = MutableStateFlow(0L)
    val lastMagAtMs: StateFlow<Long> = _lastMagAtMs.asStateFlow()

    private val _bleOn = MutableStateFlow(false)
    val bleOn: StateFlow<Boolean> = _bleOn.asStateFlow()

    private val _apStatus = MutableStateFlow(EspApStatus())
    val apStatus: StateFlow<EspApStatus> = _apStatus.asStateFlow()

    private val _routerBusy = MutableStateFlow(false)
    val routerBusy: StateFlow<Boolean> = _routerBusy.asStateFlow()

    private val _routerError = MutableStateFlow<String?>(null)
    val routerError: StateFlow<String?> = _routerError.asStateFlow()

    private val _bleLearnActive = MutableStateFlow(false)
    val bleLearnActive: StateFlow<Boolean> = _bleLearnActive.asStateFlow()

    private val _bleMacs = MutableStateFlow<List<String>>(emptyList())
    val bleMacs: StateFlow<List<String>> = _bleMacs.asStateFlow()

    private val _bleKeyedMacs = MutableStateFlow<Set<String>>(emptySet())
    val bleKeyedMacs: StateFlow<Set<String>> = _bleKeyedMacs.asStateFlow()

    private val _phones = MutableStateFlow<List<EspPhoneDevice>>(emptyList())
    val phones: StateFlow<List<EspPhoneDevice>> = _phones.asStateFlow()

    private val _phoneLearnActive = MutableStateFlow(false)
    val phoneLearnActive: StateFlow<Boolean> = _phoneLearnActive.asStateFlow()

    private val _pendingPhone = MutableStateFlow<EspPhoneDevice?>(null)
    val pendingPhone: StateFlow<EspPhoneDevice?> = _pendingPhone.asStateFlow()

    private val _phoneUsbEvents = MutableSharedFlow<PhoneUsbEvent>(extraBufferCapacity = 16)
    val phoneUsbEvents: SharedFlow<PhoneUsbEvent> = _phoneUsbEvents.asSharedFlow()

    /** Paired BLE relay boards (fw 0.13+) from `bleStatus.relays`. */
    private val _bleRelays = MutableStateFlow<List<EspRelayDevice>>(emptyList())
    val bleRelays: StateFlow<List<EspRelayDevice>> = _bleRelays.asStateFlow()

    private val _bleRelayMasks = MutableStateFlow<Map<String, Int>>(emptyMap())
    val bleRelayMasks: StateFlow<Map<String, Int>> = _bleRelayMasks.asStateFlow()

    private val _bleRelayOnline = MutableStateFlow<Map<String, Long>>(emptyMap())
    val bleRelayOnline: StateFlow<Map<String, Long>> = _bleRelayOnline.asStateFlow()

    private val _bleDevices = MutableStateFlow<Map<String, EspBleDeviceRuntime>>(emptyMap())
    val bleDevices: StateFlow<Map<String, EspBleDeviceRuntime>> = _bleDevices.asStateFlow()

    private val _lastBleBtn = MutableStateFlow<EspBleBtnEvent?>(null)
    val lastBleBtn: StateFlow<EspBleBtnEvent?> = _lastBleBtn.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _lastMessageAtMs = MutableStateFlow(0L)
    val lastMessageAtMs: StateFlow<Long> = _lastMessageAtMs.asStateFlow()

    private val _connectedAtMs = MutableStateFlow(0L)
    val connectedAtMs: StateFlow<Long> = _connectedAtMs.asStateFlow()

    private val _lastUm980Response = MutableStateFlow(Um980LastResponse())
    val lastUm980Response: StateFlow<Um980LastResponse> = _lastUm980Response.asStateFlow()

    private val _um980ConfigSnapshot = MutableStateFlow(Um980ConfigSnapshot())
    val um980ConfigSnapshot: StateFlow<Um980ConfigSnapshot> = _um980ConfigSnapshot.asStateFlow()

    private val _otaBusy = MutableStateFlow(false)
    val otaBusy: StateFlow<Boolean> = _otaBusy.asStateFlow()

    private val _otaProgress = MutableStateFlow(0)
    val otaProgress: StateFlow<Int> = _otaProgress.asStateFlow()

    private val _otaError = MutableStateFlow<String?>(null)
    val otaError: StateFlow<String?> = _otaError.asStateFlow()

    /**
     * Increments on each successful OTA finish so UI can toast once and then
     * [clearOtaUiState] after a brief 100% display.
     */
    private val _otaSuccessEpoch = MutableStateFlow(0L)
    val otaSuccessEpoch: StateFlow<Long> = _otaSuccessEpoch.asStateFlow()
    private var toastedOtaSuccessEpoch = 0L

    /** Profile/SAVECONFIG/refresh batch — UI should disable UM980 controls. */
    private val _um980ConfigBusy = MutableStateFlow(false)
    val um980ConfigBusy: StateFlow<Boolean> = _um980ConfigBusy.asStateFlow()

    private val _um980TrafficLog = MutableStateFlow<List<Um980LogEntry>>(emptyList())
    val um980TrafficLog: StateFlow<List<Um980LogEntry>> = _um980TrafficLog.asStateFlow()

    private val _canLightActive = MutableStateFlow(false)
    val canLightActive: StateFlow<Boolean> = _canLightActive.asStateFlow()

    private val canRecentLock = Any()
    private val canRecentRing = ArrayDeque<CanLogEntry>(CAN_LOG_MAX)
    private val _canRecentFrames = MutableStateFlow<List<CanLogEntry>>(emptyList())
    val canRecentFrames: StateFlow<List<CanLogEntry>> = _canRecentFrames.asStateFlow()
    @Volatile private var lastCanRecentPublishElapsedMs: Long = 0L
    private const val CAN_RECENT_PUBLISH_MIN_INTERVAL_MS = 100L

    @Volatile
    private var lastUm980GeoLogAtMs = 0L
    @Volatile
    private var lastMagLogAtMs = 0L
    /** After hello with ble=true, firmware should send bleStatus; track for UI refresh. */
    @Volatile
    private var bleStatusNeededForLink = false
    @Volatile
    private var bleStatusReceivedForLink = false
    @Volatile
    private var bleHelloAtMs = 0L
    @Volatile
    private var bleStatusRefreshAttempts = 0
    /** True after [restoreBleRoster] until a live `bleStatus` replaces the disk snapshot. */
    @Volatile
    private var bleRosterFromDisk = false

    fun isUm980Online(nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = _lastGpsAtMs.value
        return last > 0L && nowMs - last <= EspCompanionProtocol.UM980_ONLINE_TIMEOUT_MS
    }

    /**
     * @param clearBleRoster when false (USB drop / watchdog force-reopen), keep BLE/phone/relay
     * UI state so Settings does not flash empty until the next `bleStatus`. Explicit [stop]
     * still clears memory; disk roster stays for the next start.
     */
    fun updateConnected(value: Boolean, clearBleRoster: Boolean = true) {
        val was = synchronized(gpioLevelLock) {
            val previous = _connected.value
            // A new link has no snapshot yet. Repeated hello on the same link must not clear it.
            if (!value || !previous) {
                _gpioInputsReady.value = false
            }
            _connected.setIfChanged(value)
            previous
        }
        if (value && !was) {
            _connectedAtMs.value = System.currentTimeMillis()
        }
        if (!value && was) {
            _lastHeartbeatAtMs.value = 0L
            _lastGpsAtMs.value = 0L
            _lastMag.value = EspMagSample()
            _lastMagAtMs.value = 0L
            lastMagLogAtMs = 0L
            _lastMessageAtMs.value = 0L
            _connectedAtMs.value = 0L
            _canLightActive.value = false
            _apStatus.value = EspApStatus()
            _routerBusy.value = false
            if (!clearBleRoster) {
                // Keep roster on screen, but require a fresh bleStatus after the next hello.
                bleStatusReceivedForLink = false
                bleStatusNeededForLink = false
                bleHelloAtMs = 0L
                bleStatusRefreshAttempts = 0
            }
            if (!_otaBusy.value) {
                clearOtaUiState()
            }
        }
        // Full wipe even when already soft-disconnected (stop() after USB callback).
        if (!value && clearBleRoster) {
            wipeBleRosterMemory()
        }
    }

    private fun wipeBleRosterMemory() {
        _deviceInfo.value = EspDeviceInfo()
        _bleOn.value = false
        _bleLearnActive.value = false
        _bleMacs.value = emptyList()
        _bleKeyedMacs.value = emptySet()
        _phones.value = emptyList()
        _phoneLearnActive.value = false
        _pendingPhone.value = null
        _bleRelays.value = emptyList()
        _bleRelayMasks.value = emptyMap()
        _bleRelayOnline.value = emptyMap()
        _bleDevices.value = emptyMap()
        _lastBleBtn.value = null
        bleRosterFromDisk = false
        clearBleStatusWait()
    }

    /**
     * Hydrate in-memory roster from disk before the first live `bleStatus`.
     * No-op when memory already has phones/relays/macs (or a live status landed).
     */
    fun restoreBleRoster(snapshot: EspBleRosterSnapshot) {
        if (bleStatusReceivedForLink) return
        if (snapshot.isEmpty) return
        val hasLive =
            _bleMacs.value.isNotEmpty() ||
                _phones.value.isNotEmpty() ||
                _bleRelays.value.isNotEmpty()
        if (hasLive) return
        applyBleRosterSnapshot(snapshot, fromDisk = true)
    }

    /**
     * Hello advertised BLE: expect a follow-up `bleStatus` on this USB link.
     * Repeated hello on a link that already applied bleStatus does not re-arm the wait.
     */
    fun markBleStatusNeeded() {
        if (bleStatusReceivedForLink) return
        bleStatusNeededForLink = true
        bleHelloAtMs = System.currentTimeMillis()
    }

    fun markBleStatusReceived() {
        bleStatusNeededForLink = false
        bleStatusReceivedForLink = true
        bleStatusRefreshAttempts = 0
        bleRosterFromDisk = false
    }

    private fun clearBleStatusWait() {
        bleStatusNeededForLink = false
        bleStatusReceivedForLink = false
        bleHelloAtMs = 0L
        bleStatusRefreshAttempts = 0
    }

    /** True when hello promised BLE but this link has not applied `bleStatus` yet. */
    fun needsBleStatusRefresh(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!bleStatusNeededForLink || bleStatusReceivedForLink) return false
        if (!_connected.value) return false
        if (!_deviceInfo.value.ble) return false
        if (bleStatusRefreshAttempts >= BLE_STATUS_REFRESH_MAX_ATTEMPTS) return false
        val helloAt = bleHelloAtMs
        return helloAt > 0L && nowMs - helloAt >= BLE_STATUS_REFRESH_AFTER_MS
    }

    /** Record one hello re-request while waiting for bleStatus. */
    fun noteBleStatusRefreshAttempt() {
        bleStatusRefreshAttempts = (bleStatusRefreshAttempts + 1).coerceAtMost(
            BLE_STATUS_REFRESH_MAX_ATTEMPTS,
        )
        bleHelloAtMs = System.currentTimeMillis()
    }

    fun bleStatusRefreshAttemptCount(): Int = bleStatusRefreshAttempts

    fun bleRosterRestoredFromDisk(): Boolean = bleRosterFromDisk


    fun updateDeviceInfo(info: EspDeviceInfo) {
        _deviceInfo.value = info
        if (info.ble) {
            _bleOn.value = info.bleOn
            replaceBleMacs(info.bleMacs)
        }
    }

    fun applyApStatus(status: EspApStatus) {
        _apStatus.value = status
        _routerError.value = null
    }

    fun setRouterBusy(busy: Boolean) {
        _routerBusy.value = busy
    }

    fun setRouterError(code: String?) {
        _routerError.value = code
    }

    fun applyBleStatus(
        on: Boolean,
        learn: Boolean,
        macs: List<String>,
        lastBat: Int = -1,
        lastRssi: Int = 0,
        lastMac: String? = null,
        phoneLearn: Boolean = false,
        phones: List<EspPhoneDevice> = emptyList(),
        keyed: List<String> = emptyList(),
        relays: List<EspRelayDevice> = emptyList(),
        hasOn: Boolean = true,
        hasLearn: Boolean = true,
        hasPhoneLearn: Boolean = true,
        hasMacs: Boolean = true,
        hasKeyed: Boolean = true,
        hasPhones: Boolean = true,
        hasRelays: Boolean = true,
    ) {
        markBleStatusReceived()
        if (hasKeyed) {
            _bleKeyedMacs.value = keyed.map(::normalizeEspBleMac).filter { it.isNotEmpty() }.toSet()
        }
        if (hasOn) {
            _bleOn.value = on
        }
        if (hasLearn) {
            _bleLearnActive.value = learn
        }
        if (hasPhoneLearn) {
            _phoneLearnActive.value = phoneLearn
            if (!phoneLearn) {
                _pendingPhone.value = null
            }
        }
        if (hasPhones) {
            _phones.value = phones
        }
        if (hasRelays) {
            _bleRelays.value = relays
            seedRelayLink(relays)
        }
        if (hasMacs) {
            replaceBleMacs(macs)
        }
        val mac = normalizeEspBleMac(lastMac.orEmpty())
        if (mac.isNotEmpty() && (lastBat in 0..100 || lastRssi != 0)) {
            _bleDevices.update { current ->
                val prev = current[mac] ?: EspBleDeviceRuntime(mac = mac)
                current + (
                    mac to prev.copy(
                        batteryPercent = if (lastBat in 0..100) lastBat else prev.batteryPercent,
                        lastRssi = if (lastRssi != 0) lastRssi else prev.lastRssi,
                    )
                )
            }
        }
        val info = _deviceInfo.value
        if (info.ble && (hasOn || hasMacs)) {
            _deviceInfo.value = info.copy(
                bleOn = if (hasOn) on else info.bleOn,
                bleMacs = if (hasMacs) _bleMacs.value else info.bleMacs,
            )
        }
        persistBleRoster()
        touchMessage()
    }

    private fun applyBleRosterSnapshot(snapshot: EspBleRosterSnapshot, fromDisk: Boolean) {
        _bleOn.value = snapshot.bleOn
        _bleKeyedMacs.value = snapshot.keyed.map(::normalizeEspBleMac).filter { it.isNotEmpty() }.toSet()
        _phones.value = snapshot.phones
        _bleRelays.value = snapshot.relays
        for (relay in snapshot.relays) {
            val key = relay.id.trim().lowercase(java.util.Locale.US)
            if (key.isEmpty()) continue
            if (!_bleRelayMasks.value.containsKey(key)) {
                _bleRelayMasks.value = _bleRelayMasks.value + (key to (relay.mask and 0xFF))
            }
        }
        replaceBleMacs(snapshot.macs)
        val info = _deviceInfo.value
        if (info.ble || snapshot.bleOn || snapshot.macs.isNotEmpty()) {
            _deviceInfo.value = info.copy(
                ble = info.ble || snapshot.bleOn ||
                    snapshot.macs.isNotEmpty() ||
                    snapshot.phones.isNotEmpty() ||
                    snapshot.relays.isNotEmpty(),
                bleOn = snapshot.bleOn,
                bleMacs = _bleMacs.value,
                phone = info.phone || snapshot.phones.isNotEmpty(),
                bleRelay = info.bleRelay || snapshot.relays.isNotEmpty(),
            )
        }
        bleRosterFromDisk = fromDisk
    }

    private fun persistBleRoster() {
        EspBleRosterStore.save(
            EspBleRosterSnapshot(
                bleOn = _bleOn.value,
                macs = _bleMacs.value,
                keyed = _bleKeyedMacs.value.toList(),
                phones = _phones.value,
                relays = _bleRelays.value.map { it.copy(online = false) },
            ),
        )
    }

    fun closePhoneLearn() {
        _phoneLearnActive.value = false
        _pendingPhone.value = null
    }

    fun setPendingPhone(phone: EspPhoneDevice) {
        if (phone.id.isBlank()) return
        _pendingPhone.value = phone
        touchMessage()
    }

    /**
     * `relayDev` report: update the channel mask and the online timestamp.
     * If `bleStatus` never arrived (CDC cut after hello), seed a roster row so the
     * BLE tab is not empty while keepalives already prove the board is paired.
     */
    fun applyRelayDev(id: String, mask: Int, flags: Int, uptimeS: Int) {
        val key = id.trim().lowercase(java.util.Locale.US)
        if (key.isEmpty()) return
        _bleRelayMasks.value = _bleRelayMasks.value + (key to (mask and 0xFF))
        _bleRelayOnline.value = _bleRelayOnline.value + (key to System.currentTimeMillis())
        val existing = _bleRelays.value
        if (existing.none { it.id.trim().lowercase(java.util.Locale.US) == key }) {
            val seeded = EspRelayDevice(
                id = key,
                name = EspBleRosterCodec.defaultRelayName(key),
                online = true,
                mask = mask and 0xFF,
            )
            _bleRelays.value = existing + seeded
            val info = _deviceInfo.value
            if (!info.bleRelay || !info.ble) {
                _deviceInfo.value = info.copy(ble = true, bleRelay = true)
            }
            if (!_bleOn.value) {
                _bleOn.value = true
            }
            persistBleRoster()
        } else {
            _bleRelays.value = existing.map { relay ->
                if (relay.id.trim().lowercase(java.util.Locale.US) == key) {
                    relay.copy(online = true, mask = mask and 0xFF)
                } else {
                    relay
                }
            }
        }
        touchMessage()
    }

    fun bleRelayMask(id: String): Int = bleRelayMaskOrNull(id) ?: 0

    /** Null until this link has a `relayDev` report. Not the same as mask 0. */
    fun bleRelayMaskOrNull(id: String): Int? {
        val key = id.trim().lowercase(java.util.Locale.US)
        val masks = _bleRelayMasks.value
        return if (masks.containsKey(key)) masks.getValue(key) else null
    }

    fun bleRelayMaskKnown(id: String): Boolean =
        _bleRelayMasks.value.containsKey(id.trim().lowercase(java.util.Locale.US))

    /**
     * Seed mask and online time from `bleStatus` so a restarted Monitor does not
     * wait for the next keepalive. An `online:false` entry drops the stamp.
     */
    private fun seedRelayLink(relays: List<EspRelayDevice>) {
        val now = System.currentTimeMillis()
        val ids = HashSet<String>(relays.size)
        val masks = _bleRelayMasks.value.toMutableMap()
        val onlineAt = _bleRelayOnline.value.toMutableMap()
        for (relay in relays) {
            val key = relay.id.trim().lowercase(java.util.Locale.US)
            if (key.isEmpty()) continue
            ids.add(key)
            if (relay.online) {
                masks[key] = relay.mask and 0xFF
                onlineAt[key] = now
            } else {
                onlineAt.remove(key)
            }
        }
        masks.keys.retainAll(ids)
        onlineAt.keys.retainAll(ids)
        _bleRelayMasks.value = masks
        _bleRelayOnline.value = onlineAt
    }

    /**
     * Online when a report arrived within two keepalives (12 s × 2).
     * `bleStatus` with `online:true` counts, because the companion already knows the link.
     */
    fun bleRelayOnline(id: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val at = _bleRelayOnline.value[id.trim().lowercase(java.util.Locale.US)] ?: return false
        return at > 0L && nowMs - at <= BLE_RELAY_ONLINE_MS
    }

    fun clearPendingPhone() {
        _pendingPhone.value = null
    }

    fun emitPhoneCommand(op: Int, seat: Int, arg: Int) {
        _phoneUsbEvents.tryEmit(PhoneUsbEvent.Command(op = op, seat = seat, arg = arg))
        touchMessage()
    }

    fun emitPhoneSnapReq() {
        _phoneUsbEvents.tryEmit(PhoneUsbEvent.SnapReq)
        touchMessage()
    }

    fun applyBleBtn(event: EspBleBtnEvent) {
        val mac = normalizeEspBleMac(event.mac)
        val normalized = if (mac == event.mac) event else event.copy(mac = mac)
        _lastBleBtn.value = normalized
        if (mac.isNotEmpty()) {
            _bleDevices.update { current ->
                val prev = current[mac] ?: EspBleDeviceRuntime(mac = mac)
                current + (
                    mac to prev.copy(
                        batteryPercent = if (normalized.bat in 0..100) {
                            normalized.bat
                        } else {
                            prev.batteryPercent
                        },
                        lastBtn = normalized.btn,
                        lastAct = normalized.act,
                        lastRssi = normalized.rssi,
                        lastAtMs = normalized.atMs,
                    )
                )
            }
        }
        touchMessage()
    }

    private fun replaceBleMacs(macs: List<String>) {
        val normalized = macs.map(::normalizeEspBleMac).filter { it.isNotEmpty() }.distinct()
        _bleMacs.value = normalized
        _bleDevices.update { current ->
            buildMap {
                for (mac in normalized) {
                    put(mac, current[mac] ?: EspBleDeviceRuntime(mac = mac))
                }
            }
        }
    }

    fun setBleLearnActive(active: Boolean) {
        _bleLearnActive.value = active
    }

    fun updateLocValues(values: LocValues) {
        _locValues.setIfChanged(values)
        _lastGpsAtMs.value = System.currentTimeMillis()
        touchMessage()
    }

    fun updateMag(sample: EspMagSample) {
        _lastMag.value = sample
        _lastMagAtMs.value = System.currentTimeMillis()
        touchMessage()
    }

    /** Throttle high-rate `t:mag` lines in the protocol log (same 5 s as GPS). */
    fun shouldLogMagSample(atMs: Long = System.currentTimeMillis()): Boolean {
        if (atMs - lastMagLogAtMs < MAG_LOG_MIN_INTERVAL_MS) return false
        lastMagLogAtMs = atMs
        return true
    }

    fun updateGpioMask(mask: Int) {
        _gpioMask.setIfChanged(mask and 0xFFFF)
        touchMessage()
    }

    /**
     * Full input mask (`t:gpio`) for this link. The first one after connect is the
     * current levels, not an edge. Ignored for automation publish when the link is down.
     */
    fun confirmGpioSnapshot(mask: Int) {
        synchronized(gpioLevelLock) {
            updateGpioMask(mask)
            _gpioInputsReady.value = _connected.value
        }
    }

    fun applyGpioEvent(channel: Int, level: Boolean) {
        if (channel !in 0..15) return
        val bit = 1 shl channel
        val next = if (level) _gpioMask.value or bit else _gpioMask.value and bit.inv()
        updateGpioMask(next)
        // Edge events only after a full snapshot; logical 1 = pressed (active-low HW).
        if (_gpioInputsReady.value && channel in 0..3) {
            AutomationTriggerEspGpioBtnEventBus.publish(
                channel = channel,
                status = if (level) {
                    AutomationHardKeyStatus.PRESSED
                } else {
                    AutomationHardKeyStatus.RELEASED
                },
            )
        }
    }

    fun updateRelayMask(mask: Int) {
        _relayMask.setIfChanged(mask and 0xFF)
        touchMessage()
    }

    fun updateHeartbeat(uptimeMs: Long) {
        _lastHeartbeatAtMs.value = System.currentTimeMillis()
        touchMessage()
    }

    /** Any parsed RX from companion (hello/hb/gps/gpio/um980/ota…). */
    fun noteRxMessage() {
        touchMessage()
    }

    fun updateLastError(message: String?) {
        _lastError.value = message
    }

    fun updateUm980Response(cmd: String, lines: List<String>, ok: Boolean) {
        _lastUm980Response.value = Um980LastResponse(
            cmd = cmd,
            lines = lines,
            ok = ok,
            atMs = System.currentTimeMillis(),
        )
        touchMessage()
        if (cmd.equals("CONFIG", ignoreCase = true) ||
            cmd.equals("MODE", ignoreCase = true) ||
            cmd.equals("MASK", ignoreCase = true) ||
            cmd.equals("VERSION", ignoreCase = true) ||
            cmd.equals("VERSIONA", ignoreCase = true) ||
            cmd.equals("UNILOGLIST", ignoreCase = true) ||
            lines.any {
                it.contains("CONFIG", ignoreCase = true) ||
                    it.contains("MODE", ignoreCase = true) ||
                    it.contains("MASK", ignoreCase = true) ||
                    it.contains("VERSION", ignoreCase = true) ||
                    it.contains("UNILOGLIST", ignoreCase = true)
            }
        ) {
            val merged = (_um980ConfigSnapshot.value.rawLines + lines).takeLast(400)
            _um980ConfigSnapshot.value = Um980Commands.parseConfigSnapshot(merged)
        }
    }

    fun replaceUm980ConfigSnapshot(snapshot: Um980ConfigSnapshot) {
        _um980ConfigSnapshot.value = snapshot
    }

    fun beginOta() {
        _otaBusy.value = true
        _otaProgress.value = 0
        _otaError.value = null
    }

    fun updateOtaProgress(percent: Int) {
        _otaProgress.value = percent.coerceIn(0, 100)
    }

    fun finishOta(error: String?) {
        _otaBusy.value = false
        if (error != null) {
            _otaError.value = error
            _lastError.value = error
        } else {
            _otaProgress.value = 100
            _otaError.value = null
            _otaSuccessEpoch.value = _otaSuccessEpoch.value + 1L
        }
    }

    /** Hide OTA progress/error after toast or on disconnect after a finished transfer. */
    /** True only the first time this success epoch is observed. Survives leaving the screen. */
    fun consumeOtaSuccess(epoch: Long): Boolean {
        if (epoch <= 0L || epoch == toastedOtaSuccessEpoch) return false
        toastedOtaSuccessEpoch = epoch
        return true
    }

    fun clearOtaUiState() {
        _otaBusy.value = false
        _otaProgress.value = 0
        _otaError.value = null
    }

    fun beginUm980ConfigBusy() {
        _um980ConfigBusy.value = true
    }

    fun finishUm980ConfigBusy() {
        _um980ConfigBusy.value = false
    }

    /**
     * Append a UM980 traffic log line (TX command or RX reply / GPS).
     * [isGeo] entries are accepted at most once per [UM980_GEO_LOG_MIN_INTERVAL_MS].
     */
    fun appendUm980TrafficLog(
        direction: Um980LogDirection,
        text: String,
        isGeo: Boolean = false,
        atMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (isGeo) {
            if (atMs - lastUm980GeoLogAtMs < UM980_GEO_LOG_MIN_INTERVAL_MS) return false
            lastUm980GeoLogAtMs = atMs
        }
        val entry = Um980LogEntry(
            atMs = atMs,
            direction = direction,
            text = trimmed.take(500),
        )
        val cur = _um980TrafficLog.value
        _um980TrafficLog.value = if (cur.size < UM980_LOG_MAX) {
            cur + entry
        } else {
            cur.drop(cur.size + 1 - UM980_LOG_MAX) + entry
        }
        return true
    }

    /** Alias for [appendUm980TrafficLog] — companion protocol lines (not high-rate CAN). */
    fun appendCompanionTrafficLog(
        direction: CompanionLogDirection,
        text: String,
        isGeo: Boolean = false,
        atMs: Long = System.currentTimeMillis(),
    ): Boolean = appendUm980TrafficLog(
        direction = when (direction) {
            CompanionLogDirection.TX -> Um980LogDirection.TX
            CompanionLogDirection.RX -> Um980LogDirection.RX
        },
        text = text,
        isGeo = isGeo,
        atMs = atMs,
    )

    fun clearUm980TrafficLog() {
        _um980TrafficLog.value = emptyList()
        lastUm980GeoLogAtMs = 0L
    }

    fun updateCanLightActive(active: Boolean) {
        _canLightActive.setIfChanged(active)
    }

    fun appendCanFrame(
        direction: CompanionLogDirection,
        frame: CanFrame,
        atMs: Long = System.currentTimeMillis(),
    ) {
        val entry = CanLogEntry(atMs = atMs, direction = direction, frame = frame)
        val snapshot: List<CanLogEntry>
        val publish: Boolean
        synchronized(canRecentLock) {
            if (canRecentRing.size >= CAN_LOG_MAX) {
                canRecentRing.removeFirst()
            }
            canRecentRing.addLast(entry)
            val now = android.os.SystemClock.elapsedRealtime()
            publish = now - lastCanRecentPublishElapsedMs >= CAN_RECENT_PUBLISH_MIN_INTERVAL_MS
            if (publish) {
                lastCanRecentPublishElapsedMs = now
                snapshot = canRecentRing.toList()
            } else {
                snapshot = emptyList()
            }
        }
        if (publish) {
            _canRecentFrames.value = snapshot
        }
    }

    fun clearCanRecentFrames() {
        synchronized(canRecentLock) {
            canRecentRing.clear()
            lastCanRecentPublishElapsedMs = 0L
        }
        _canRecentFrames.value = emptyList()
    }

    fun clearLocValues() {
        _locValues.value = LocValues()
        _lastGpsAtMs.value = 0L
    }

    fun gpioLevel(channel: Int): Boolean {
        if (channel !in 0..15) return false
        return (_gpioMask.value and (1 shl channel)) != 0
    }

    fun relayLevel(channel: Int): Boolean {
        if (channel !in 0..7) return false
        return (_relayMask.value and (1 shl channel)) != 0
    }

    private fun touchMessage() {
        _lastMessageAtMs.value = System.currentTimeMillis()
    }

    private fun <T> MutableStateFlow<T>.setIfChanged(newValue: T) {
        if (value != newValue) {
            value = newValue
        }
    }
}
