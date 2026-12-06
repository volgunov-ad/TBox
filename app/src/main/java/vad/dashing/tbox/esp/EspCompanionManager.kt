package vad.dashing.tbox.esp

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import vad.dashing.tbox.R
import vad.dashing.tbox.LocValues
import vad.dashing.tbox.externalapi.ExternalApiConstants
import vad.dashing.tbox.hotspot.HuSoftApRouter
import vad.dashing.tbox.EspRelayWidgetMode
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.automation.AutomationEspBleBtnEvent
import vad.dashing.tbox.automation.AutomationTriggerEspBleBtnEventBus
import vad.dashing.tbox.location.LocationMockManager
import vad.dashing.tbox.phoneble.PhoneBleCodec
import vad.dashing.tbox.usbgnss.UsbGnssNmeaEnableCommands
import java.io.File
import java.io.InputStream
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns USB session lifecycle, protocol dispatch, and publishing active location
 * when [LocationSource.ESP32] is selected.
 */
class EspCompanionManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val locationSource: StateFlow<LocationSource>,
    private val mockLocation: StateFlow<Boolean>,
    private val locationMockManager: LocationMockManager,
    private val requestVtg: StateFlow<Boolean>,
    private val requestZda: StateFlow<Boolean>,
    private val requestGst: StateFlow<Boolean>,
) {
    companion object {
        private const val TAG = "EspCompanionManager"
        private const val WATCHDOG_MS = 1_000L
        private val REOPEN_BACKOFF_MS = longArrayOf(3_000L, 10_000L, 30_000L)
        /**
         * Do not "simplify" this OTA path. The rules that made 0.8 → 0.9.0
         * succeed (1 043 776 bytes on the A9 head unit) are in
         * docs/ESP32_COMPANION_RU.md, section «Что нельзя ломать».
         * In particular: 512-byte payloads, ~100 ms gap, keep the read thread,
         * send the image even if begin ack never arrives, and do not abort
         * on a single missed chunk ack.
         */
        private const val OTA_BEGIN_TIMEOUT_MS = 120_000L
        private const val OTA_DONE_TIMEOUT_MS = 120_000L
        private const val OTA_CHUNK = 512
        /** Matches firmware `s_ota_ack_every`. */
        private const val OTA_ACK_EVERY = 8
        private const val OTA_CHUNK_ACK_TIMEOUT_MS = 10_000L
        /**
         * Pause after each frame so `esp_ota_write` (including a sector erase)
         * finishes before the next frame is queued. The companion CDC RX ring
         * is 2048 bytes and a frame is 1032; the USB ACK happens when the ring
         * accepts the data, which is before the flash write returns. A second
         * frame during that window overflows the ring, the image never reaches
         * the expected size, and `otaEnd` is consumed as binary — the host
         * then waits until [OTA_DONE_TIMEOUT_MS] and reports timeout.
         */
        private const val OTA_CHUNK_GAP_MS = 100L
        /** Magic + u16be len=0. In binary mode this is "bad len" and leaves OTA. */
        private val OTA_ABORT_FRAME = byteArrayOf(0xA5.toByte(), 0x5A, 0, 0, '\n'.code.toByte())
        /** FW may block ~1.2s per UM980 cmd on older builds; keep USB open. */
        private const val UM980_CMD_GUARD_MS = 20_000L
        private const val UM980_RSP_TIMEOUT_MS = 2_500L
        private const val UM980_POST_SAVE_REFRESH_DELAY_MS = 2_000L
        private const val UM980_ENSURE_SIGNALGROUP_NONE = 0
        private const val UM980_BAUD_SETTLE_MS = 400L
        /** A lost hello reply leaves board info (UM980, BLE, CAN) empty until the next link. */
        /** Shared by blank-fw hello retry and missing-bleStatus refresh. */
        private const val HELLO_RETRY_MS = 2_000L
        /** Firmware closes the window itself; this covers a lost closing bleStatus. */
        private const val PHONE_LEARN_GRACE_MS = 5_000L
        /** All paired BLE relays quiet this long while the link is healthy → reboot companion. */
        private const val BLE_RELAY_STALE_MS = 5 * 60_000L
        /** Min interval between relay-driven companion reboots. */
        private const val BLE_RELAY_REBOOT_COOLDOWN_MS = 15 * 60_000L
    }

    private var session: EspUsbSerialSession? = null
    private var watchdogJob: Job? = null
    private var um980BatchJob: Job? = null
    private var loggedFirstLine = false
    private var lastReconnectAttemptMs = 0L
    private var reopenFailureStreak = 0
    private var lastOtaProgressLogPct = -1
    private var otaRxTraceLeft = 0
    /** One optional VTG/ZDA/GST batch per companion USB link session. */
    private var optionalNmeaEnableSentForLink = false
    private val um980BusyGeneration = AtomicInteger(0)
    private val otaMutex = Mutex()
    private val otaInbox = AtomicReference<Channel<EspMessage>?>(null)
    private val um980RspWaiter = AtomicReference<CompletableDeferred<EspMessage.Um980Rsp>?>(null)
    private val um980BaudWaiter = AtomicReference<CompletableDeferred<EspMessage.Um980Baud>?>(null)
    private val bridgeAckWaiter = AtomicReference<CompletableDeferred<EspMessage.Um980BridgeAck>?>(null)
    private val canLightAckWaiter = AtomicReference<CompletableDeferred<EspMessage.CanAck>?>(null)
    private val relayDevAckWaiter = AtomicReference<CompletableDeferred<EspMessage.BleAck>?>(null)
    private data class RelayUiWrite(val id: String, val mask: Int, val pulseMs: Int)

    private val relayDevMutex = Mutex()
    private val relayDevReq = AtomicInteger(0)
    @Volatile private var waitingRelayReq = 0
    private val relayUiQueue = Channel<RelayUiWrite>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (write in relayUiQueue) {
                relayDevMutex.withLock {
                    val req = nextRelayReq()
                    writeLine(
                        EspCompanionProtocol.encodeRelayDevSet(
                            write.id,
                            write.mask,
                            write.pulseMs,
                            req,
                        ),
                    )
                }
            }
        }
    }
    @Volatile private var um980BridgeActive: Boolean = false
    private val canLightRefCount = AtomicInteger(0)
    @Volatile private var canLightBridgeOn: Boolean = false
    /** OTA pauses the CAN-light bridge without forgetting who acquired it. */
    @Volatile private var canLightSuspendedForOta: Boolean = false
    private val canLightDecoder = EspOtaFrameDecoder()
    /** While > now, heartbeat watchdog must not tear down USB. */
    private val um980UsbGuardUntilMs = AtomicLong(0L)
    private val relayPulseJobs = arrayOfNulls<Job>(8)
    private var lastHelloRetryMs = 0L
    /** Last companion reboot we ordered because paired BLE relays went quiet. */
    private var lastBleRelayRebootMs = 0L
    private var lastBleRelayRebootLogMs = 0L
    /** One USB-watchdog reboot per session. Firmware 0.13.2+ heals advertising itself. */
    private var bleRelayRebootsThisSession = 0
    /** Last wired mask the user asked for. Re-sent after hello; the echo updates the UI. */
    @Volatile private var desiredWiredMask: Int? = null
    /** False until a `relay` line arrives. Read-modify-write would start from 0. */
    @Volatile private var wiredRelaySeen = false
    /** Phase the in-flight bridge waiter is for. A late end ack must not finish begin. */
    @Volatile private var bridgeAckPhase: String? = null
    private val phoneLearnDeadlineMs = AtomicLong(0L)

    private fun currentReopenIntervalMs(): Long {
        val idx = reopenFailureStreak.coerceIn(0, REOPEN_BACKOFF_MS.lastIndex)
        return REOPEN_BACKOFF_MS[idx]
    }

    private fun noteSuccessfulRx() {
        reopenFailureStreak = 0
    }

    fun start() {
        if (session != null) return
        Log.i(TAG, "starting companion USB session")
        TboxRepository.addLog("INFO", "Companion", "USB session starting")
        bleRelayRebootsThisSession = 0
        // HU reboot kills the process: soft-clear cannot help an empty RAM roster.
        // Show last known phones/relays/buttons until a live bleStatus (or relayDev) arrives.
        val cachedRoster = EspBleRosterStore.load(context)
        if (!cachedRoster.isEmpty) {
            EspCompanionRepository.restoreBleRoster(cachedRoster)
            Log.i(
                TAG,
                "restored BLE roster from disk macs=${cachedRoster.macs.size} " +
                    "phones=${cachedRoster.phones.size} relays=${cachedRoster.relays.size}",
            )
        }
        session = EspUsbSerialSession(
            context = context,
            onLine = { line ->
                if (!loggedFirstLine) {
                    loggedFirstLine = true
                    Log.i(TAG, "first line: ${EspCompanionProtocol.redactSecrets(line).take(120)}")
                }
                handleLine(line)
            },
            onConnectionChanged = { connected ->
                val was = EspCompanionRepository.connected.value
                // USB drops / force-reopen after reboot must not wipe BLE UI. Full clear is
                // only [stop] (user toggled companion off / service teardown).
                EspCompanionRepository.updateConnected(
                    connected,
                    clearBleRoster = false,
                )
                if (was != connected) {
                    Log.i(TAG, if (connected) "USB connected" else "USB disconnected")
                    TboxRepository.addLog(
                        "INFO",
                        "Companion",
                        if (connected) "USB connected" else "USB disconnected",
                    )
                }
                if (!connected) {
                    canLightBridgeOn = false
                    canLightDecoder.reset()
                    EspCompanionRepository.updateCanLightActive(false)
                    session?.setBridgeMode(false)
                    if (locationSource.value == LocationSource.ESP32) {
                        // Keep last fix briefly; watchdog clears on timeout.
                    }
                }
            },
            onError = { msg ->
                Log.w(TAG, msg)
                EspCompanionRepository.updateLastError(msg)
                TboxRepository.addLog("WARN", "Companion", msg)
            },
        ).also { it.start() }

        watchdogJob = scope.launch {
            while (isActive) {
                delay(WATCHDOG_MS)
                if (EspCompanionRepository.otaBusy.value) continue
                if (System.currentTimeMillis() < um980UsbGuardUntilMs.get()) continue
                val now = System.currentTimeMillis()
                val lastMsg = EspCompanionRepository.lastMessageAtMs.value
                val connectedAt = EspCompanionRepository.connectedAtMs.value
                val connected = EspCompanionRepository.connected.value
                val quietTooLong = EspCompanionProtocol.shouldForceReopenLink(
                    connected = connected,
                    lastMessageAtMs = lastMsg,
                    connectedAtMs = connectedAt,
                    nowMs = now,
                )
                if (quietTooLong) {
                    if (isUsbCritical()) {
                        writeLine(EspCompanionProtocol.encodeHello())
                        continue
                    }
                    // Reopen only our Espressif CDC handle — do not leave a half-dead
                    // "already open" session that blocks tryConnect.
                    Log.w(TAG, "link quiet >${EspCompanionProtocol.HEARTBEAT_TIMEOUT_MS}ms (force reopen)")
                    // Keep BLE/phone/relay StateFlows: a truncated bleStatus after hello often
                    // trips this reopen, and wiping the roster leaves Settings empty until the
                    // next full bleStatus (user workaround: toggle «Подключаться к компаньону»).
                    EspCompanionRepository.updateConnected(false, clearBleRoster = false)
                    optionalNmeaEnableSentForLink = false
                    EspCompanionRepository.updateLastError("ESP link timeout")
                    TboxRepository.addLog("WARN", "Companion", "USB link timeout — reopening")
                    session?.forceReopen()
                    lastReconnectAttemptMs = now
                    reopenFailureStreak = (reopenFailureStreak + 1).coerceAtMost(REOPEN_BACKOFF_MS.lastIndex)
                }
                if (EspCompanionRepository.connected.value &&
                    EspCompanionRepository.deviceInfo.value.firmwareVersion.isBlank() &&
                    now - lastHelloRetryMs >= HELLO_RETRY_MS
                ) {
                    lastHelloRetryMs = now
                    requestHello()
                }
                if (EspCompanionRepository.needsBleStatusRefresh(now) &&
                    now - lastHelloRetryMs >= HELLO_RETRY_MS
                ) {
                    lastHelloRetryMs = now
                    EspCompanionRepository.noteBleStatusRefreshAttempt()
                    val attempt = EspCompanionRepository.bleStatusRefreshAttemptCount()
                    Log.i(
                        TAG,
                        "bleStatus missing after hello — requesting hello refresh " +
                            "($attempt/$BLE_STATUS_REFRESH_MAX_ATTEMPTS)",
                    )
                    requestHello()
                }
                val learnDeadline = phoneLearnDeadlineMs.get()
                if (learnDeadline > 0L && now >= learnDeadline &&
                    phoneLearnDeadlineMs.compareAndSet(learnDeadline, 0L)
                ) {
                    if (EspCompanionRepository.phoneLearnActive.value) {
                        EspCompanionRepository.closePhoneLearn()
                        requestHello()
                    }
                }
                maybeRebootStaleBleRelays(now)
                // Periodic restore when option is on (manager only runs if enabled).
                val reconnectGap = currentReopenIntervalMs()
                if (!EspCompanionRepository.connected.value &&
                    now - lastReconnectAttemptMs >= reconnectGap &&
                    !isUsbCritical()
                ) {
                    lastReconnectAttemptMs = now
                    Log.d(TAG, "auto-reconnect attempt")
                    session?.tryConnect(force = true)
                    reopenFailureStreak = (reopenFailureStreak + 1).coerceAtMost(REOPEN_BACKOFF_MS.lastIndex)
                }
            }
        }

        applyLocationSource(locationSource.value)
    }

    fun stop() {
        Log.i(TAG, "stopping companion USB session")
        TboxRepository.addLog("INFO", "Companion", "USB session stopped")
        um980BatchJob?.cancel()
        um980BatchJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        // Service teardown must release USB even mid-transfer.
        session?.close(force = true)
        session = null
        desiredWiredMask = null
        wiredRelaySeen = false
        loggedFirstLine = false
        lastReconnectAttemptMs = 0L
        lastHelloRetryMs = 0L
        phoneLearnDeadlineMs.set(0L)
        reopenFailureStreak = 0
        optionalNmeaEnableSentForLink = false
        canLightRefCount.set(0)
        canLightBridgeOn = false
        canLightSuspendedForOta = false
        canLightDecoder.reset()
        EspCompanionRepository.updateCanLightActive(false)
        EspCompanionRepository.finishUm980ConfigBusy()
        // After soft USB drops, connected may already be false — still wipe RAM roster.
        EspCompanionRepository.updateConnected(false, clearBleRoster = true)
    }

    fun setRelayMask(mask: Int) {
        if (EspCompanionRepository.otaBusy.value) return
        val normalized = mask and 0xFF
        Log.d(TAG, "relaySet mask=0x${Integer.toHexString(normalized)}")
        desiredWiredMask = normalized
        writeLine(EspCompanionProtocol.encodeRelaySet(normalized))
    }

    /** Latch the user asked for. The echo's driven mask also includes a pulse. */
    private fun latchedWiredMask(): Int =
        desiredWiredMask ?: EspCompanionRepository.relayMask.value

    private fun wiredLatchKnown(): Boolean = desiredWiredMask != null || wiredRelaySeen

    fun toggleRelay(channel: Int) {
        if (channel !in 0..7 || !wiredLatchKnown()) return
        cancelRelayPulse(channel)
        val bit = 1 shl channel
        setRelayMask(latchedWiredMask() xor bit)
    }

    fun setRelayChannel(channel: Int, on: Boolean) {
        if (channel !in 0..7 || !wiredLatchKnown()) return
        cancelRelayPulse(channel)
        val bit = 1 shl channel
        val cur = latchedWiredMask()
        val next = if (on) cur or bit else cur and bit.inv()
        setRelayMask(next)
    }

    /** Turn channel on, then off after [durationMs] (cancels any prior pulse on that channel). */
    fun pulseRelay(channel: Int, durationMs: Long = EspRelayWidgetMode.BUTTON_PULSE_MS) {
        if (channel !in 0..7) return
        if (durationMs <= 0L) {
            setRelayChannel(channel, true)
            return
        }
        cancelRelayPulse(channel)
        val fw = EspCompanionRepository.deviceInfo.value.firmwareVersion
        if (EspCompanionProtocol.firmwareAtLeast(fw, 0, 14, 0)) {
            if (EspCompanionRepository.otaBusy.value) return
            val ms = durationMs.coerceIn(1L, 65_535L).toInt()
            Log.d(TAG, "relaySet pulse ch=$channel ${ms}ms")
            writeLine(EspCompanionProtocol.encodeRelayPulse(channel, ms))
            return
        }
        if (!wiredLatchKnown()) return
        val bit = 1 shl channel
        val onMask = EspCompanionRepository.relayMask.value or bit
        setRelayMask(onMask)
        val job = scope.launch {
            delay(durationMs)
            val offMask = EspCompanionRepository.relayMask.value and bit.inv()
            setRelayMask(offMask)
        }
        relayPulseJobs[channel] = job
        job.invokeOnCompletion {
            if (relayPulseJobs[channel] === job) {
                relayPulseJobs[channel] = null
            }
        }
    }

    private fun cancelRelayPulse(channel: Int) {
        if (channel !in relayPulseJobs.indices) return
        relayPulseJobs[channel]?.cancel()
        relayPulseJobs[channel] = null
    }

    fun requestHello() {
        writeLine(EspCompanionProtocol.encodeHello())
    }

    /**
     * Companion BLE advertising can die silently while USB heartbeats keep flowing
     * (observed after HU reboots: no relayDev for hours). The firmware self-heal is
     * the primary fix; this is the safety net for boards still on older firmware.
     */
    private fun maybeRebootStaleBleRelays(now: Long) {
        if (EspCompanionRepository.otaBusy.value) return
        if (bleRelayRebootsThisSession >= 1) return
        val info = EspCompanionRepository.deviceInfo.value
        val fw = info.firmwareVersion
        if (fw.isBlank() || EspCompanionProtocol.firmwareAtLeast(fw, 0, 13, 2)) return
        if (!info.ble || !EspCompanionRepository.bleOn.value) return
        val lastBtn = EspCompanionRepository.lastBleBtn.value?.atMs ?: 0L
        if (lastBtn > 0L && now - lastBtn < BLE_RELAY_STALE_MS) return
        if (EspCompanionRepository.phones.value.isNotEmpty()) return
        val relays = EspCompanionRepository.bleRelays.value
        if (relays.isEmpty()) return
        val online = EspCompanionRepository.bleRelayOnline.value
        val stale = relays.all { relay ->
            val key = relay.id.trim().lowercase(java.util.Locale.US)
            val last = online[key] ?: 0L
            last <= 0L || now - last > BLE_RELAY_STALE_MS
        }
        if (!stale) {
            lastBleRelayRebootMs = 0L
            return
        }
        if (lastBleRelayRebootMs != 0L && now - lastBleRelayRebootMs < BLE_RELAY_REBOOT_COOLDOWN_MS) {
            return
        }
        val sinceConnect = now - EspCompanionRepository.connectedAtMs.value
        if (sinceConnect < BLE_RELAY_STALE_MS) return
        lastBleRelayRebootMs = now
        bleRelayRebootsThisSession++
        if (now - lastBleRelayRebootLogMs >= 60_000L) {
            lastBleRelayRebootLogMs = now
            Log.w(TAG, "paired BLE relays quiet >${BLE_RELAY_STALE_MS / 1000}s — rebooting companion")
            TboxRepository.addLog(
                "WARN",
                "Companion",
                "BLE relays quiet — rebooting companion",
            )
        }
        writeLine(EspCompanionProtocol.encodeReboot())
    }

    private fun writeLine(payload: String) {
        val text = payload.trimEnd()
        if (text.isNotEmpty()) {
            CompanionProtocolLogRecorder.append(
                CompanionLogDirection.TX,
                EspCompanionProtocol.redactSecrets(text),
            )
        }
        session?.writeLine(text)
    }

    private fun writeLineOn(sess: EspUsbSerialSession, payload: String) {
        val text = payload.trimEnd()
        if (text.isNotEmpty()) {
            CompanionProtocolLogRecorder.append(
                CompanionLogDirection.TX,
                EspCompanionProtocol.redactSecrets(text),
            )
        }
        sess.writeLine(text)
    }

    fun sendUm980Cmd(cmd: String) {
        if (EspCompanionRepository.otaBusy.value) return
        if (um980BridgeActive) return
        if (EspCompanionRepository.um980ConfigBusy.value) return
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return
        Log.i(TAG, "UM980 cmd: ${trimmed.take(64)}")
        EspCompanionRepository.appendUm980TrafficLog(Um980LogDirection.TX, trimmed)
        armUm980UsbGuard()
        val sess = session ?: return
        sess.beginCriticalIo()
        try {
            writeLineOn(sess, EspCompanionProtocol.encodeUm980Cmd(trimmed))
        } finally {
            // Keep critical until guard window / rsp; end immediately for single fire-and-forget
            // after short delay via guard — release depth now, guard still blocks reconnect.
            sess.endCriticalIo()
        }
    }

    fun setUm980Baud(baud: Int) {
        if (EspCompanionRepository.otaBusy.value) return
        if (EspCompanionRepository.um980ConfigBusy.value) return
        if (baud !in EspCompanionProtocol.UM980_BAUD_OPTIONS) return
        Log.i(TAG, "UM980 baud request: $baud")
        val busyGen = um980BusyGeneration.incrementAndGet()
        EspCompanionRepository.beginUm980ConfigBusy()
        um980BatchJob?.cancel()
        um980BatchJob = scope.launch {
            val sess = session
            if (sess == null || !EspCompanionRepository.connected.value) {
                if (um980BusyGeneration.get() == busyGen) {
                    EspCompanionRepository.finishUm980ConfigBusy()
                }
                return@launch
            }
            sess.beginCriticalIo()
            try {
                if (EspCompanionRepository.isUm980Online()) {
                    val configCmd = Um980Commands.comBaudCommand(baud)
                    val configOk = awaitUm980CmdOk(sess, configCmd)
                    if (!configOk) {
                        val err = "UM980 $configCmd failed; ESP baud unchanged"
                        Log.w(TAG, err)
                        EspCompanionRepository.updateLastError(err)
                        TboxRepository.addLog("WARN", "Companion", err)
                        return@launch
                    }
                    val espOk = awaitEspBaudOk(sess, baud)
                    if (!espOk) {
                        val err = "ESP UART baud $baud rejected after UM980 CONFIG"
                        Log.w(TAG, err)
                        EspCompanionRepository.updateLastError(err)
                        TboxRepository.addLog("WARN", "Companion", err)
                        return@launch
                    }
                    delay(UM980_BAUD_SETTLE_MS)
                    val saveOk = awaitUm980CmdOk(sess, "SAVECONFIG")
                    if (!saveOk) {
                        val err = "SAVECONFIG after baud $baud failed"
                        Log.w(TAG, err)
                        EspCompanionRepository.updateLastError(err)
                        TboxRepository.addLog("WARN", "Companion", err)
                    } else {
                        Log.i(TAG, "UM980+ESP baud $baud applied and saved")
                        EspCompanionRepository.updateLastError(null)
                    }
                } else {
                    val espOk = awaitEspBaudOk(sess, baud)
                    if (!espOk) {
                        val err = "ESP UART baud $baud rejected (UM980 offline)"
                        Log.w(TAG, err)
                        EspCompanionRepository.updateLastError(err)
                    } else {
                        Log.i(TAG, "ESP UART baud $baud applied (UM980 offline, no CONFIG/SAVE)")
                        EspCompanionRepository.updateLastError(null)
                    }
                }
                armUm980UsbGuard(extraMs = 3_000L)
            } finally {
                sess.endCriticalIo()
                if (um980BusyGeneration.get() == busyGen) {
                    EspCompanionRepository.finishUm980ConfigBusy()
                }
            }
        }
    }

    /**
     * @param refreshConfigAfter after the batch, wait then read CONFIG/MODE so the snapshot matches.
     * @param ensureSignalGroup if > 0 and current snapshot group differs, send
     *   `CONFIG SIGNALGROUP N` after the batch and wait [Um980Commands.PRESET_SIGNALGROUP_REBOOT_MS]
     *   before refresh (module reboot).
     */
    fun sendUm980Commands(
        commands: List<String>,
        refreshConfigAfter: Boolean = false,
        ensureSignalGroup: Int = UM980_ENSURE_SIGNALGROUP_NONE,
    ) {
        val busyGen = um980BusyGeneration.incrementAndGet()
        EspCompanionRepository.beginUm980ConfigBusy()
        um980BatchJob?.cancel()
        um980BatchJob = scope.launch {
            val sess = session
            if (sess == null) {
                if (um980BusyGeneration.get() == busyGen) {
                    EspCompanionRepository.finishUm980ConfigBusy()
                }
                return@launch
            }
            val list = commands.map { it.trim() }.filter { it.isNotEmpty() }
            if (list.isEmpty()) {
                if (um980BusyGeneration.get() == busyGen) {
                    EspCompanionRepository.finishUm980ConfigBusy()
                }
                return@launch
            }
            Log.i(
                TAG,
                "UM980 batch: ${list.size} cmd(s) refreshAfter=$refreshConfigAfter " +
                    "ensureSg=$ensureSignalGroup",
            )
            sess.beginCriticalIo()
            try {
                runUm980CommandList(sess, list)
                var usedSignalGroupReboot = false
                if (ensureSignalGroup > 0) {
                    val current = EspCompanionRepository.um980ConfigSnapshot.value.signalGroup
                    if (current != ensureSignalGroup) {
                        Log.i(
                            TAG,
                            "UM980 ensure SIGNALGROUP $ensureSignalGroup (was $current)",
                        )
                        runUm980CommandList(
                            sess,
                            listOf("CONFIG SIGNALGROUP $ensureSignalGroup"),
                        )
                        usedSignalGroupReboot = true
                        Log.i(
                            TAG,
                            "UM980 SIGNALGROUP reboot pause ${Um980Commands.PRESET_SIGNALGROUP_REBOOT_MS}ms",
                        )
                        delay(Um980Commands.PRESET_SIGNALGROUP_REBOOT_MS)
                    }
                }
                if (refreshConfigAfter) {
                    if (!usedSignalGroupReboot) {
                        Log.i(TAG, "UM980 post-batch pause ${UM980_POST_SAVE_REFRESH_DELAY_MS}ms")
                        delay(UM980_POST_SAVE_REFRESH_DELAY_MS)
                    }
                    if (!EspCompanionRepository.otaBusy.value) {
                        Log.i(TAG, "UM980 auto refresh CONFIG/MODE/MASK/VERSION")
                        runUm980CommandList(sess, Um980Commands.refreshSnapshotCommands())
                    }
                }
                armUm980UsbGuard(
                    extraMs = if (usedSignalGroupReboot) 5_000L else 3_000L,
                )
            } finally {
                sess.endCriticalIo()
                if (um980BusyGeneration.get() == busyGen) {
                    EspCompanionRepository.finishUm980ConfigBusy()
                }
            }
        }
    }

    private suspend fun awaitUm980CmdOk(
        sess: EspUsbSerialSession,
        cmd: String,
    ): Boolean {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return false
        Log.d(TAG, "UM980 cmd: ${trimmed.take(64)}")
        EspCompanionRepository.appendUm980TrafficLog(Um980LogDirection.TX, trimmed)
        armUm980UsbGuard()
        val waiter = CompletableDeferred<EspMessage.Um980Rsp>()
        um980RspWaiter.set(waiter)
        writeLineOn(sess, EspCompanionProtocol.encodeUm980Cmd(trimmed))
        val rsp = withTimeoutOrNull(UM980_RSP_TIMEOUT_MS) { waiter.await() }
        um980RspWaiter.compareAndSet(waiter, null)
        if (rsp == null) {
            Log.w(TAG, "UM980 no response for: ${trimmed.take(40)}")
            EspCompanionRepository.appendUm980TrafficLog(
                Um980LogDirection.RX,
                "(timeout) $trimmed",
            )
            return false
        }
        val blob = rsp.lines.joinToString("\n")
        val parseFail = blob.contains("PARSING FAILD", ignoreCase = true) ||
            blob.contains("GRAMMAR ERROR", ignoreCase = true)
        if (parseFail) return false
        val hasOk = blob.contains("OK", ignoreCase = true)
        return rsp.ok || hasOk
    }

    private suspend fun awaitEspBaudOk(sess: EspUsbSerialSession, baud: Int): Boolean {
        armUm980UsbGuard()
        val waiter = CompletableDeferred<EspMessage.Um980Baud>()
        um980BaudWaiter.set(waiter)
        writeLineOn(sess, EspCompanionProtocol.encodeUm980Baud(baud))
        val ack = withTimeoutOrNull(UM980_RSP_TIMEOUT_MS) { waiter.await() }
        um980BaudWaiter.compareAndSet(waiter, null)
        if (ack == null) {
            Log.w(TAG, "ESP baud ack timeout for $baud")
            return false
        }
        return ack.ok && ack.baud == baud
    }

    private suspend fun runUm980CommandList(
        sess: EspUsbSerialSession,
        list: List<String>,
    ) {
        for (trimmed in list) {
            if (EspCompanionRepository.otaBusy.value) break
            Log.d(TAG, "UM980 cmd: ${trimmed.take(64)}")
            EspCompanionRepository.appendUm980TrafficLog(Um980LogDirection.TX, trimmed)
            armUm980UsbGuard()
            val waiter = CompletableDeferred<EspMessage.Um980Rsp>()
            um980RspWaiter.set(waiter)
            writeLineOn(sess, EspCompanionProtocol.encodeUm980Cmd(trimmed))
            val rsp = withTimeoutOrNull(UM980_RSP_TIMEOUT_MS) { waiter.await() }
            um980RspWaiter.compareAndSet(waiter, null)
            if (rsp == null) {
                Log.w(TAG, "UM980 no response for: ${trimmed.take(40)}")
                EspCompanionRepository.appendUm980TrafficLog(
                    Um980LogDirection.RX,
                    "(timeout) $trimmed",
                )
            } else {
                Log.d(TAG, "UM980 rsp ok=${rsp.ok} lines=${rsp.lines.size} cmd=${trimmed.take(40)}")
            }
            delay(80)
        }
    }

    fun rebootCompanion() {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "reboot requested")
        TboxRepository.addLog("INFO", "Companion", "Reboot requested")
        writeLine(EspCompanionProtocol.encodeReboot())
    }

    private fun armUm980UsbGuard(extraMs: Long = UM980_CMD_GUARD_MS) {
        um980UsbGuardUntilMs.set(System.currentTimeMillis() + extraMs)
    }

    private fun isUsbCritical(): Boolean {
        return EspCompanionRepository.otaBusy.value ||
            System.currentTimeMillis() < um980UsbGuardUntilMs.get() ||
            session?.isCriticalIo() == true ||
            canLightBridgeOn ||
            canLightRefCount.get() > 0
    }

    fun beginCanLight() {
        canLightRefCount.incrementAndGet()
        syncCanLightBridge()
    }

    fun endCanLight() {
        canLightRefCount.updateAndGet { n -> (n - 1).coerceAtLeast(0) }
        syncCanLightBridge()
    }

    fun sendCanTx(
        id: Int,
        ext: Boolean,
        data: ByteArray,
        rtr: Boolean = false,
    ) {
        if (EspCompanionRepository.otaBusy.value) return
        if (!EspCompanionRepository.deviceInfo.value.can) return
        val payload = data.copyOf(data.size.coerceAtMost(8))
        val frame = CanFrame(id = id, ext = ext, rtr = rtr, data = payload, tx = true)
        EspCompanionRepository.appendCanFrame(CompanionLogDirection.TX, frame)
        if (canLightBridgeOn) {
            val text = EspCompanionProtocol.formatCanFrame(frame)
            CompanionProtocolLogRecorder.append(CompanionLogDirection.TX, text)
            val records = EspCompanionProtocol.encodeCanLightFrames(listOf(frame), tx = true)
            if (records.isEmpty()) return
            session?.writeBytes(EspCompanionProtocol.encodeOtaChunkFrame(records), ota = true)
        } else {
            writeLine(EspCompanionProtocol.encodeCanTx(id, ext, payload, rtr = rtr))
        }
    }

    fun setCanBaud(baud: Int) {
        if (EspCompanionRepository.otaBusy.value) return
        if (baud !in EspCompanionProtocol.CAN_BAUD_OPTIONS) return
        Log.i(TAG, "CAN baud request: $baud")
        writeLine(EspCompanionProtocol.encodeCanBaud(baud))
    }

    fun setMagChip(chip: String) {
        if (EspCompanionRepository.otaBusy.value) return
        if (!EspCompanionProtocol.isKnownMagChip(chip)) return
        val id = chip.lowercase()
        Log.i(TAG, "mag chip request: $id")
        writeLine(EspCompanionProtocol.encodeMagChipSet(id))
    }

    private var panelPort = ExternalApiConstants.DEFAULT_PORT
    private var companionApSsid = ""
    private var companionApPsk = ""

    fun setCompanionAp(ssid: String, psk: String) {
        companionApSsid = ssid
        companionApPsk = psk
    }

    fun sendApCfg(on: Boolean, huSsid: String, huPsk: String, port: Int) {
        if (EspCompanionRepository.otaBusy.value) return
        panelPort = port.coerceIn(ExternalApiConstants.MIN_PORT, ExternalApiConstants.MAX_PORT)
        Log.i(TAG, "apCfg on=$on huSsid=$huSsid apSsid=$companionApSsid port=$panelPort")
        writeLine(
            EspCompanionProtocol.encodeApCfg(
                on,
                huSsid,
                huPsk,
                panelPort,
                companionApSsid,
                companionApPsk,
            ),
        )
    }

    fun sendRememberedApCfg() {
        val push = HuSoftApRouter.current() ?: return
        sendApCfg(true, push.ssid, push.password, panelPort)
    }

    fun setBleOn(on: Boolean) {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE set on=$on")
        writeLine(EspCompanionProtocol.encodeBleSet(on))
    }

    /** [key] is a normalized BTHome key or empty; never logged. */
    fun beginBleLearn(timeoutMs: Long = 30_000L, key: String = "") {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE learn begin timeoutMs=$timeoutMs encrypted=${key.isNotEmpty()}")
        EspCompanionRepository.setBleLearnActive(true)
        writeLine(EspCompanionProtocol.encodeBleLearnBegin(timeoutMs, key))
    }

    fun setBleKey(mac: String, key: String) {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE key mac=$mac set=${key.isNotEmpty()}")
        writeLine(EspCompanionProtocol.encodeBleKey(mac, key))
    }

    fun endBleLearn() {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE learn end")
        writeLine(EspCompanionProtocol.encodeBleLearnEnd())
    }

    fun forgetBleMac(mac: String) {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE forget mac=$mac")
        writeLine(EspCompanionProtocol.encodeBleForget(mac))
    }

    fun forgetAllBleMacs() {
        if (EspCompanionRepository.otaBusy.value) return
        Log.i(TAG, "BLE forget all")
        writeLine(EspCompanionProtocol.encodeBleForgetAll())
    }

    fun beginPhoneLearn(timeoutMs: Long = 90_000L) {
        if (EspCompanionRepository.otaBusy.value) return
        // Firmware clamps the window to 60..120 s.
        val windowMs = timeoutMs.coerceIn(60_000L, 120_000L)
        phoneLearnDeadlineMs.set(System.currentTimeMillis() + windowMs + PHONE_LEARN_GRACE_MS)
        writeLine(EspCompanionProtocol.encodePhoneLearnBegin(timeoutMs))
    }

    fun endPhoneLearn() {
        if (EspCompanionRepository.otaBusy.value) return
        phoneLearnDeadlineMs.set(0L)
        EspCompanionRepository.closePhoneLearn()
        writeLine(EspCompanionProtocol.encodePhoneLearnEnd())
    }

    fun allowPhone(id: String) {
        if (EspCompanionRepository.otaBusy.value) return
        phoneLearnDeadlineMs.set(0L)
        EspCompanionRepository.closePhoneLearn()
        writeLine(EspCompanionProtocol.encodePhoneAllow(id))
        // Firmware before 0.10.3 keeps the window open after allow.
        writeLine(EspCompanionProtocol.encodePhoneLearnEnd())
    }

    fun denyPhone(id: String) {
        if (EspCompanionRepository.otaBusy.value) return
        EspCompanionRepository.clearPendingPhone()
        writeLine(EspCompanionProtocol.encodePhoneDeny(id))
    }

    fun forgetPhone(id: String) {
        if (EspCompanionRepository.otaBusy.value) return
        writeLine(EspCompanionProtocol.encodePhoneForget(id))
    }

    /**
     * Latch one mask bit. Channel 0 is bit 0 (value 1), the only coil X1 firmware applies.
     * The current mask has to be known: a missing report is not 0, or the write would clear other bits.
     * UI writes go through [enqueueRelayDevSet] so they wait out an automation ack.
     */
    fun setBleRelayState(id: String, on: Boolean, channel: Int = EspBleRelayChannel.DEFAULT) {
        if (EspCompanionRepository.otaBusy.value) return
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) return
        val next = EspBleRelayChannel.nextLatchMask(
            EspCompanionRepository.bleRelayMaskOrNull(key),
            channel,
            on,
        ) ?: run {
            Log.i(TAG, "relayDevSet skipped, mask unknown id=$key ch=$channel")
            return
        }
        Log.i(TAG, "relayDevSet id=$key ch=$channel mask=$next")
        enqueueRelayDevSet(key, next, 0)
    }

    fun toggleBleRelay(id: String, channel: Int = EspBleRelayChannel.DEFAULT) {
        if (EspCompanionRepository.otaBusy.value) return
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) return
        val current = EspCompanionRepository.bleRelayMaskOrNull(key) ?: run {
            Log.i(TAG, "relayDevSet toggle skipped, mask unknown id=$key ch=$channel")
            return
        }
        setBleRelayState(key, !EspBleRelayChannel.isClosed(current, channel), channel)
    }

    /** Wait for the companion's relayDevSet ack. UI clicks stay fire-and-forget. */
    suspend fun setBleRelayAwait(
        id: String,
        on: Boolean,
        channel: Int = EspBleRelayChannel.DEFAULT,
    ): BleRelaySendResult {
        if (EspCompanionRepository.otaBusy.value) return BleRelaySendResult.Failed
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) return BleRelaySendResult.NoRelay
        val next = EspBleRelayChannel.nextLatchMask(
            EspCompanionRepository.bleRelayMaskOrNull(key),
            channel,
            on,
        ) ?: return BleRelaySendResult.Failed
        return awaitRelayDevAck(key, next, 0)
    }

    suspend fun pulseBleRelayAwait(
        id: String,
        durationMs: Long,
        channel: Int = EspBleRelayChannel.DEFAULT,
    ): BleRelaySendResult {
        if (EspCompanionRepository.otaBusy.value) return BleRelaySendResult.Failed
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) return BleRelaySendResult.NoRelay
        val pulse = durationMs.coerceIn(30L, 65_535L).toInt()
        return awaitRelayDevAck(key, EspBleRelayChannel.maskBit(channel), pulse)
    }

    private fun nextRelayReq(): Int {
        val n = relayDevReq.updateAndGet { (it + 1) and 0x7fffffff }
        return if (n == 0) 1 else n
    }

    /** UI writes wait out an automation that is already waiting for its own ack. */
    private fun enqueueRelayDevSet(id: String, mask: Int, pulseMs: Int) {
        relayUiQueue.trySend(RelayUiWrite(id, mask, pulseMs))
    }

    private suspend fun awaitRelayDevAck(id: String, mask: Int, pulseMs: Int): BleRelaySendResult {
        return relayDevMutex.withLock {
            val req = nextRelayReq()
            val waiter = CompletableDeferred<EspMessage.BleAck>()
            waitingRelayReq = req
            relayDevAckWaiter.set(waiter)
            writeLine(EspCompanionProtocol.encodeRelayDevSet(id, mask, pulseMs, req))
            try {
                val ack = withTimeoutOrNull(1_500L) { waiter.await() }
                    ?: return@withLock BleRelaySendResult.Offline
                when {
                    ack.ok -> BleRelaySendResult.Queued
                    ack.err == "offline" -> BleRelaySendResult.Offline
                    ack.err == "no relay" || ack.err == "missing id" || ack.err == "bad id" ->
                        BleRelaySendResult.NoRelay
                    else -> BleRelaySendResult.Failed
                }
            } finally {
                relayDevAckWaiter.compareAndSet(waiter, null)
            }
        }
    }

    fun pulseBleRelay(
        id: String,
        durationMs: Long = EspRelayWidgetMode.BUTTON_PULSE_MS,
        channel: Int = EspBleRelayChannel.DEFAULT,
    ) {
        if (EspCompanionRepository.otaBusy.value) return
        val key = EspBleRelayIds.normalize(id)
        if (key.isEmpty() || !EspBleRelayChannel.inRange(channel)) return
        val pulse = durationMs.coerceIn(30L, 65_535L).toInt()
        val mask = EspBleRelayChannel.maskBit(channel)
        Log.i(TAG, "relayDevSet pulse id=$key ch=$channel mask=$mask ${pulse}ms")
        enqueueRelayDevSet(key, mask, pulse)
    }

    fun sendPhoneSnap(gen: Int, snap: PhoneBleCodec.Snapshot) {
        if (EspCompanionRepository.otaBusy.value) return
        writeLine(EspCompanionProtocol.encodePhoneSnap(gen, snap))
    }

    fun setCanFilterAcceptAll() {
        if (EspCompanionRepository.otaBusy.value) return
        writeLine(EspCompanionProtocol.encodeCanFilter(acceptAll = true))
    }

    fun setCanFilter(id: Int, mask: Int?, ext: Boolean) {
        if (EspCompanionRepository.otaBusy.value) return
        writeLine(
            EspCompanionProtocol.encodeCanFilter(
                listOf(CanFilterSpec(id = id, mask = mask, ext = ext)),
            ),
        )
    }

    private fun syncCanLightBridge() {
        val want = canLightRefCount.get() > 0 &&
            !canLightSuspendedForOta &&
            EspCompanionRepository.deviceInfo.value.can &&
            !um980BridgeActive &&
            !EspCompanionRepository.otaBusy.value &&
            session != null &&
            EspCompanionRepository.connected.value
        if (want && !canLightBridgeOn) {
            val sess = session ?: return
            canLightDecoder.reset()
            sess.setBridgeMode(true) { raw -> onCanLightBytes(raw) }
            canLightBridgeOn = true
            writeLine(EspCompanionProtocol.encodeCanLightBegin())
            Log.i(TAG, "CAN light begin")
        } else if (!want && canLightBridgeOn) {
            canLightBridgeOn = false
            writeLine(EspCompanionProtocol.encodeCanLightEnd())
            session?.setBridgeMode(false)
            canLightDecoder.reset()
            EspCompanionRepository.updateCanLightActive(false)
            Log.i(TAG, "CAN light end")
        }
    }

    private fun onCanLightBytes(raw: ByteArray) {
        val payloads = canLightDecoder.push(raw)
        if (payloads.isEmpty()) return
        EspCompanionRepository.noteRxMessage()
        noteSuccessfulRx()
        for (payload in payloads) {
            val frames = EspCompanionProtocol.decodeCanLightPayload(payload)
            for (frame in frames) {
                val dir = if (frame.tx) CompanionLogDirection.TX else CompanionLogDirection.RX
                EspCompanionRepository.appendCanFrame(dir, frame)
                CompanionProtocolLogRecorder.append(
                    dir,
                    EspCompanionProtocol.formatCanFrame(frame),
                )
            }
        }
    }

    /**
     * Stream an ESP app image (magic 0xE9) over CDC OTA from a local cache file.
     */
    /**
     * Enter UM980 UART bridge for firmware XMODEM. [onRaw] receives CDC bytes (frames + noise).
     */
    fun beginUm980Bridge(onRaw: (ByteArray) -> Unit) {
        val sess = session ?: error("no_usb")
        if (!EspCompanionRepository.connected.value) error("no_usb")
        if (canLightBridgeOn || canLightRefCount.get() > 0) error("busy")
        um980BridgeActive = true
        sess.beginCriticalIo()
        sess.setBridgeMode(true, onRaw)
        val waiter = CompletableDeferred<EspMessage.Um980BridgeAck>()
        bridgeAckPhase = "begin"
        bridgeAckWaiter.set(waiter)
        if (!sess.writeBytes(
                EspCompanionProtocol.encodeUm980BridgeBegin().toByteArray(Charsets.UTF_8),
                ota = true,
            )
        ) {
            bridgeAckWaiter.compareAndSet(waiter, null)
            bridgeAckPhase = null
            sess.setBridgeMode(false)
            sess.endCriticalIo()
            um980BridgeActive = false
            error("no_usb")
        }
        runBlocking {
            val ack = withTimeoutOrNull(5_000L) { waiter.await() }
            if (ack == null || !ack.ok) {
                bridgeAckWaiter.compareAndSet(waiter, null)
                bridgeAckPhase = null
                sess.setBridgeMode(false)
                sess.endCriticalIo()
                um980BridgeActive = false
                error(ack?.err ?: "bridge_begin")
            }
        }
    }

    fun endUm980Bridge() {
        val sess = session
        if (sess != null && um980BridgeActive) {
            val waiter = CompletableDeferred<EspMessage.Um980BridgeAck>()
            bridgeAckPhase = "end"
            bridgeAckWaiter.set(waiter)
            runCatching {
                sess.writeBytes(
                    EspCompanionProtocol.encodeUm980BridgeEnd().toByteArray(Charsets.UTF_8),
                    ota = true,
                )
                runBlocking { withTimeoutOrNull(3_000L) { waiter.await() } }
            }
            sess.setBridgeMode(false)
            sess.endCriticalIo()
        }
        bridgeAckWaiter.set(null)
        bridgeAckPhase = null
        um980BridgeActive = false
    }

    fun writeBridgeFrame(frame: ByteArray): Boolean {
        val sess = session ?: return false
        if (!um980BridgeActive) return false
        return sess.writeBytes(frame, ota = true)
    }

    /** ESP UART baud only (no UM980 CONFIG/SAVE) — used during FW upgrade. */
    fun setUm980BaudBlocking(baud: Int): Boolean {
        if (baud !in EspCompanionProtocol.UM980_BAUD_OPTIONS) return false
        val sess = session ?: return false
        return runBlocking {
            awaitEspBaudOk(sess, baud)
        }
    }

    fun startFirmwareUpdate(file: File) {
        scope.launch {
            updateFirmware(file)
        }
    }

    suspend fun updateFirmware(file: File): Result<Unit> = otaMutex.withLock {
        val sess = session
        if (sess == null || !EspCompanionRepository.connected.value) {
            val err = "no_usb"
            Log.w(TAG, "OTA aborted: no USB")
            EspCompanionRepository.finishOta(err)
            return Result.failure(IllegalStateException(err))
        }
        if (um980BridgeActive) endUm980Bridge()
        val channel = Channel<EspMessage>(Channel.BUFFERED)
        otaInbox.set(channel)
        EspCompanionRepository.beginOta()
        lastOtaProgressLogPct = -1
        sess.beginCriticalIo()
        var phase = "begin"
        return try {
            if (canLightBridgeOn || canLightRefCount.get() > 0) {
                canLightSuspendedForOta = true
            }
            if (canLightBridgeOn) {
                val waiter = CompletableDeferred<EspMessage.CanAck>()
                canLightAckWaiter.set(waiter)
                canLightBridgeOn = false
                sess.setBridgeMode(false)
                writeLine(EspCompanionProtocol.encodeCanLightEnd())
                withTimeoutOrNull(2_000L) { waiter.await() }
                canLightAckWaiter.compareAndSet(waiter, null)
                canLightDecoder.reset()
                EspCompanionRepository.updateCanLightActive(false)
            }
            runCatching {
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "esp_ota_trace.txt",
                ).delete()
            }
            if (file.length() > EspCompanionProtocol.OTA_MAX_IMAGE_SIZE) {
                throw IllegalArgumentException("too_large")
            }
            val image = file.readBytes()
            val imageSize = image.size.toLong()
            if (image.isEmpty()) throw IllegalArgumentException("empty")
            EspCompanionProtocol.validateFirmwareImage(imageSize, image[0].toInt() and 0xFF)?.let {
                throw IllegalArgumentException(it)
            }
            val crc = EspCompanionProtocol.crc32Ieee(image)
            Log.i(TAG, "OTA begin size=$imageSize crc=0x${crc.toString(16)}")
            TboxRepository.addLog("INFO", "Companion", "OTA begin ($imageSize bytes)")
            traceOta("begin size=$imageSize")
            otaRxTraceLeft = 40
            val beginPayload = EspCompanionProtocol.encodeOtaBegin(imageSize, crc)
                .toByteArray(Charsets.UTF_8)
            if (!sess.writeBytes(beginPayload, ota = true)) {
                throw IllegalStateException("no_usb")
            }
            val beginAck = try {
                awaitOta(channel, OTA_BEGIN_TIMEOUT_MS) {
                    it is EspMessage.OtaAck && it.phase == "begin"
                } as EspMessage.OtaAck
            } catch (e: TimeoutCancellationException) {
                val fw = EspCompanionRepository.deviceInfo.value.firmwareVersion
                if (!EspCompanionProtocol.firmwareAllowsBlindOta(fw)) {
                    traceOta("no begin ack, abort")
                    throw IllegalStateException("begin_ack")
                }
                traceOta("no begin ack, writing image")
                null
            }
            if (beginAck != null && !beginAck.ok) {
                throw IllegalStateException(beginAck.err ?: "begin_failed")
            }
            if (beginAck != null) {
                Log.i(TAG, "OTA begin ack ok")
                traceOta("begin ack")
            }
            var offset = 0
            var chunksSinceAck = 0
            var missedAcks = 0
            while (offset < image.size) {
                val end = minOf(offset + OTA_CHUNK, image.size)
                val chunk = image.copyOfRange(offset, end)
                val otaMagic = EspCompanionProtocol.firmwareAtLeast(
                    EspCompanionRepository.deviceInfo.value.firmwareVersion,
                    0,
                    14,
                    0,
                )
                val frame = EspCompanionProtocol.encodeOtaChunkFrame(chunk, otaFraming = otaMagic)
                if (!sess.writeBytes(frame, ota = true)) {
                    throw IllegalStateException("no_usb")
                }
                offset = end
                chunksSinceAck++
                val pct = ((offset.toLong() * 100L) / imageSize).toInt().coerceIn(0, 99)
                EspCompanionRepository.updateOtaProgress(pct)
                logOtaProgress(pct)
                phase = "chunk@$offset"
                delay(OTA_CHUNK_GAP_MS)
                val sent = offset.toLong()
                if (chunksSinceAck >= OTA_ACK_EVERY || sent >= imageSize) {
                    try {
                        val ack = awaitOta(channel, OTA_CHUNK_ACK_TIMEOUT_MS) {
                            it is EspMessage.OtaAck && it.phase == "chunk" && it.offset >= sent
                        } as EspMessage.OtaAck
                        chunksSinceAck = 0
                        missedAcks = 0
                        traceOta("ack offset=${ack.offset}")
                        if (imageSize > 0) {
                            val ackPct = ((ack.offset * 100L) / imageSize).toInt().coerceIn(0, 99)
                            EspCompanionRepository.updateOtaProgress(ackPct)
                            logOtaProgress(ackPct)
                        }
                    } catch (e: TimeoutCancellationException) {
                        // 0.8 still emits heartbeats during OTA and sometimes drops one ack.
                        chunksSinceAck = 0
                        missedAcks++
                        traceOta("ack miss @$sent ($missedAcks)")
                        if (missedAcks >= 3) throw e
                    }
                }
            }
            phase = "end"
            traceOta("tx end offset=$offset")
            if (!sess.writeBytes(
                    EspCompanionProtocol.encodeOtaEnd().toByteArray(Charsets.UTF_8),
                    ota = true,
                )
            ) {
                throw IllegalStateException("no_usb")
            }
            val done = awaitOta(channel, OTA_DONE_TIMEOUT_MS) {
                it is EspMessage.OtaDone
            } as EspMessage.OtaDone
            if (!done.ok) {
                throw IllegalStateException(done.err ?: "ota_failed")
            }
            EspCompanionRepository.finishOta(null)
            traceOta("done ok")
            Log.i(TAG, "OTA complete, companion rebooting")
            TboxRepository.addLog("INFO", "Companion", "OTA complete, companion rebooting")
            runCatching { file.delete() }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "OTA timeout ($phase)")
            traceOta("timeout $phase")
            runCatching { sess.writeBytes(OTA_ABORT_FRAME, ota = true) }
            EspCompanionRepository.finishOta("timeout:$phase")
            TboxRepository.addLog("WARN", "Companion", "OTA timeout ($phase)")
            runCatching { file.delete() }
            Result.failure(e)
        } catch (e: Exception) {
            Log.w(TAG, "OTA failed: ${e.message}")
            traceOta("fail ${e.message}")
            runCatching { sess.writeBytes(OTA_ABORT_FRAME, ota = true) }
            EspCompanionRepository.finishOta(e.message ?: "ota_failed")
            TboxRepository.addLog("WARN", "Companion", "OTA failed: ${e.message}")
            runCatching { file.delete() }
            Result.failure(e)
        } finally {
            sess.endCriticalIo()
            otaInbox.set(null)
            channel.close()
            canLightSuspendedForOta = false
            syncCanLightBridge()
        }
    }

    private fun logOtaProgress(pct: Int) {
        val milestone = when {
            pct >= 75 -> 75
            pct >= 50 -> 50
            pct >= 25 -> 25
            else -> 0
        }
        if (milestone > lastOtaProgressLogPct) {
            lastOtaProgressLogPct = milestone
            Log.i(TAG, "OTA progress ${milestone}%")
        }
    }

    /** Same as [updateFirmware] but from an already-buffered stream (copied to bytes). */
    suspend fun updateFirmware(input: InputStream, size: Long): Result<Unit> {
        val tmp = File(context.cacheDir, "esp_ota_stream.bin")
        return try {
            input.use { src ->
                tmp.outputStream().use { dst -> src.copyTo(dst) }
            }
            if (size > 0 && tmp.length() != size) {
                // Prefer on-disk length after copy.
            }
            updateFirmware(tmp)
        } finally {
            tmp.delete()
        }
    }

    private suspend fun awaitOta(
        channel: Channel<EspMessage>,
        timeoutMs: Long,
        predicate: (EspMessage) -> Boolean,
    ): EspMessage = withTimeout(timeoutMs) {
        while (true) {
            val msg = channel.receive()
            if (predicate(msg)) return@withTimeout msg
            if (msg is EspMessage.OtaAck && !msg.ok) {
                throw IllegalStateException(msg.err ?: "ota_nack")
            }
            if (msg is EspMessage.OtaDone && !msg.ok) {
                throw IllegalStateException(msg.err ?: "ota_failed")
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private fun traceOta(message: String) {
        runCatching {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            File(dir, "esp_ota_trace.txt").appendText("$message\n")
        }
    }

    private fun handleLine(line: String) {
        if (otaRxTraceLeft > 0 && otaInbox.get() != null) {
            otaRxTraceLeft--
            traceOta("rx " + line.take(160).replace('\u0000', '?'))
        }
        val msg = EspCompanionProtocol.parseLine(EspCompanionProtocol.extractMessageJson(line)) ?: return
        EspCompanionRepository.noteRxMessage()
        noteSuccessfulRx()
        logCompanionRx(msg, line)
        when (msg) {
            is EspMessage.Hello -> {
                Log.i(
                    TAG,
                    "hello fw=${msg.fw} baud=${msg.baud} gnss=${msg.gnss} gnssChip=${msg.gnssChip} " +
                        "um980=${msg.um980} can=${msg.can} canBackend=${msg.canBackend} " +
                        "canBaud=${msg.canBaud} mag=${msg.mag} magChip=${msg.magChip} magSeen=${msg.magSeen}",
                )
                EspCompanionRepository.updateDeviceInfo(
                    EspDeviceInfo(
                        firmwareVersion = msg.fw,
                        gpioInCount = msg.gpioInCount,
                        relayCount = msg.relayCount,
                        gnss = msg.gnss,
                        gnssChip = msg.gnssChip.orEmpty(),
                        gnssModel = msg.gnssModel.orEmpty(),
                        um980 = msg.um980,
                        um980Baud = msg.baud,
                        can = msg.can,
                        canBackend = msg.canBackend.orEmpty(),
                        canBaud = if (msg.canBaud > 0) msg.canBaud else 500_000,
                        canLight = msg.canLight,
                        mag = msg.mag,
                        magChip = msg.magChip.orEmpty(),
                        magSeen = msg.magSeen,
                        magSupported = msg.magSupported,
                        ble = msg.ble,
                        bleOn = msg.bleOn,
                        bleMacs = msg.bleMacs,
                        bleKey = msg.bleKey,
                        ap = msg.ap,
                        phone = msg.phone,
                        bleRelay = msg.bleRelay,
                    )
                )
                /* Only firmware that promises a relay line may block toggles.
                 * 0.14.0 and older never set relayHello, so they stay controllable. */
                if (!msg.relayHello) {
                    wiredRelaySeen = true
                }
                sendRememberedApCfg()
                desiredWiredMask?.let { mask ->
                    writeLine(EspCompanionProtocol.encodeRelaySet(mask))
                }
                EspCompanionRepository.updateHeartbeat(0L)
                EspCompanionRepository.updateConnected(true)
                EspCompanionRepository.updateLastError(null)
                if (msg.ble) {
                    EspCompanionRepository.markBleStatusNeeded()
                }
                if (msg.um980) {
                    maybeSendOptionalNmeaEnableCommands()
                }
                syncCanLightBridge()
            }
            is EspMessage.Heartbeat -> {
                EspCompanionRepository.updateHeartbeat(msg.uptimeMs)
                EspCompanionRepository.updateConnected(true)
            }
            is EspMessage.Gps -> {
                val loc = EspCompanionProtocol.gpsToLocValues(msg, Date())
                EspCompanionRepository.updateLocValues(loc)
                // GPS traffic counts as link liveness (same as usbgps lastRead).
                EspCompanionRepository.updateHeartbeat(0L)
                maybeSendOptionalNmeaEnableCommands()
                if (locationSource.value == LocationSource.ESP32) {
                    publishActiveLocation(loc)
                }
            }
            is EspMessage.Gpio -> EspCompanionRepository.confirmGpioSnapshot(msg.mask)
            is EspMessage.GpioEvent -> {
                Log.d(TAG, "gpioEvent ch=${msg.channel} level=${msg.level}")
                EspCompanionRepository.applyGpioEvent(msg.channel, msg.level)
            }
            is EspMessage.Relay -> {
                EspCompanionRepository.updateRelayMask(msg.mask)
                msg.latched?.let { desiredWiredMask = it }
                wiredRelaySeen = true
            }
            is EspMessage.Um980Rsp -> {
                // Count as link liveness: older FW suppresses hb while collecting UART replies.
                EspCompanionRepository.updateHeartbeat(0L)
                EspCompanionRepository.updateConnected(true)
                um980RspWaiter.get()?.complete(msg)
                EspCompanionRepository.updateUm980Response(msg.cmd, msg.lines, msg.ok)
            }
            is EspMessage.Um980Baud -> {
                EspCompanionRepository.updateHeartbeat(0L)
                val info = EspCompanionRepository.deviceInfo.value
                EspCompanionRepository.updateDeviceInfo(info.copy(um980Baud = msg.baud))
                um980BaudWaiter.get()?.complete(msg)
                if (msg.ok) {
                    Log.i(TAG, "UM980 baud ok: ${msg.baud}")
                } else {
                    Log.w(TAG, "UM980 baud rejected: ${msg.baud}")
                    EspCompanionRepository.updateLastError("UM980 baud rejected: ${msg.baud}")
                }
            }
            is EspMessage.RebootAck -> {
                Log.i(TAG, "reboot ack")
                EspCompanionRepository.updateLastError(null)
                TboxRepository.addLog("INFO", "Companion", "Companion reboot acknowledged")
            }
            is EspMessage.OtaAck, is EspMessage.OtaDone -> {
                val inbox = otaInbox.get() ?: return
                if (!inbox.trySend(msg).isSuccess) {
                    // Keep the newest ack: a full buffer of chunk acks must not drop otaDone.
                    inbox.tryReceive()
                    inbox.trySend(msg)
                }
            }
            is EspMessage.Um980BridgeAck -> {
                val expected = bridgeAckPhase
                val waiting = bridgeAckWaiter.get()
                if (waiting != null && expected != null && msg.phase == expected &&
                    bridgeAckWaiter.compareAndSet(waiting, null)
                ) {
                    bridgeAckPhase = null
                    waiting.complete(msg)
                }
                if (!msg.ok) {
                    Log.w(TAG, "um980BridgeAck fail phase=${msg.phase} err=${msg.err}")
                }
            }
            is EspMessage.CanAck -> {
                when (msg.phase) {
                    "lightBegin" -> {
                        EspCompanionRepository.updateCanLightActive(msg.ok)
                        if (!msg.ok) {
                            Log.w(TAG, "canLightBegin fail err=${msg.err}")
                            EspCompanionRepository.updateLastError(msg.err ?: "can light begin")
                        } else {
                            Log.i(TAG, "CAN light active")
                        }
                    }
                    "lightEnd" -> {
                        canLightAckWaiter.getAndSet(null)?.complete(msg)
                        if (canLightRefCount.get() <= 0) {
                            EspCompanionRepository.updateCanLightActive(false)
                        }
                    }
                    else -> {
                        if (!msg.ok) {
                            Log.w(TAG, "canAck phase=${msg.phase} err=${msg.err}")
                            EspCompanionRepository.updateLastError(
                                msg.err ?: "can ${msg.phase} failed",
                            )
                        }
                    }
                }
            }
            is EspMessage.CanBaud -> {
                val info = EspCompanionRepository.deviceInfo.value
                if (msg.baud > 0) {
                    EspCompanionRepository.updateDeviceInfo(info.copy(canBaud = msg.baud))
                }
                if (msg.ok) {
                    Log.i(TAG, "CAN baud ok: ${msg.baud}")
                } else {
                    Log.w(TAG, "CAN baud rejected: ${msg.baud}")
                    EspCompanionRepository.updateLastError("CAN baud rejected: ${msg.baud}")
                }
            }
            is EspMessage.CanRx -> {
                EspCompanionRepository.appendCanFrame(CompanionLogDirection.RX, msg.frame)
                CompanionProtocolLogRecorder.append(
                    CompanionLogDirection.RX,
                    EspCompanionProtocol.formatCanFrame(msg.frame),
                )
            }
            is EspMessage.Mag -> {
                EspCompanionRepository.updateMag(
                    EspMagSample(
                        chip = msg.chip,
                        hx = msg.hx,
                        hy = msg.hy,
                        hz = msg.hz,
                        headingDeg = msg.headingDeg,
                        fs = msg.fs,
                        ok = msg.ok,
                    ),
                )
            }
            is EspMessage.MagChip -> {
                val info = EspCompanionRepository.deviceInfo.value
                EspCompanionRepository.updateDeviceInfo(
                    info.copy(
                        mag = msg.mag,
                        magChip = msg.chip,
                        magSeen = msg.seen,
                        magSupported = true,
                    ),
                )
                if (msg.ok) {
                    Log.i(TAG, "mag chip ok: ${msg.chip} mag=${msg.mag}")
                } else {
                    Log.w(TAG, "mag chip rejected: ${msg.chip}")
                    EspCompanionRepository.updateLastError("mag chip rejected: ${msg.chip}")
                }
            }
            is EspMessage.BleBtn -> {
                if (msg.btn !in 1..4 || msg.act.isEmpty()) return
                val event = EspBleBtnEvent(
                    mac = msg.mac,
                    btn = msg.btn,
                    act = msg.act,
                    bat = msg.bat,
                    rssi = msg.rssi,
                    ms = msg.ms,
                )
                EspCompanionRepository.applyBleBtn(event)
                AutomationTriggerEspBleBtnEventBus.publish(
                    AutomationEspBleBtnEvent(
                        mac = msg.mac,
                        btn = msg.btn,
                        act = msg.act,
                    ),
                )
                Log.i(TAG, "bleBtn mac=${msg.mac} btn=${msg.btn} act=${msg.act} bat=${msg.bat}")
            }
            is EspMessage.BleStatus -> {
                Log.i(
                    TAG,
                    "bleStatus on=${msg.on} macs=${msg.macs.size} phones=${msg.phones.size} " +
                        "relays=${msg.relays.size} learn=${msg.learn} " +
                        "keys=${if (msg.hasOn) "on" else ""}" +
                        "${if (msg.hasMacs) "+macs" else ""}" +
                        "${if (msg.hasPhones) "+phones" else ""}" +
                        "${if (msg.hasRelays) "+relays" else ""}",
                )
                EspCompanionRepository.applyBleStatus(
                    on = msg.on,
                    learn = msg.learn,
                    macs = msg.macs,
                    lastBat = msg.lastBat,
                    lastRssi = msg.lastRssi,
                    lastMac = msg.lastMac,
                    phoneLearn = msg.phoneLearn,
                    phones = msg.phones,
                    keyed = msg.keyed,
                    relays = msg.relays,
                    hasOn = msg.hasOn,
                    hasLearn = msg.hasLearn,
                    hasPhoneLearn = msg.hasPhoneLearn,
                    hasMacs = msg.hasMacs,
                    hasKeyed = msg.hasKeyed,
                    hasPhones = msg.hasPhones,
                    hasRelays = msg.hasRelays,
                )
            }
            is EspMessage.PhonePair -> {
                Log.i(TAG, "phonePair id=${msg.id} kind=${msg.kind} rssi=${msg.rssi}")
                EspCompanionRepository.setPendingPhone(
                    EspPhoneDevice(
                        id = msg.id,
                        name = msg.name.ifBlank { msg.id },
                        kind = msg.kind,
                        rssi = msg.rssi,
                    ),
                )
            }
            is EspMessage.PhoneCmd -> {
                val phone = EspCompanionRepository.phones.value.any { it.id == msg.id }
                val relay = EspCompanionRepository.bleRelays.value.any { it.id == msg.id }
                if (!phone || relay) {
                    Log.w(TAG, "drop phoneCmd id=${msg.id}")
                } else {
                    Log.i(TAG, "phoneCmd id=${msg.id} op=${msg.op} seat=${msg.seat} arg=${msg.arg}")
                    EspCompanionRepository.emitPhoneCommand(msg.op, msg.seat, msg.arg)
                }
            }
            is EspMessage.UnsupportedProtocol -> {
                Log.w(TAG, "unsupported companion protocol v=${msg.version}")
                EspCompanionRepository.updateLastError(
                    context.getString(R.string.esp_protocol_unsupported, msg.version),
                )
            }
            is EspMessage.PhoneSnapReq -> {
                EspCompanionRepository.emitPhoneSnapReq()
            }
            is EspMessage.RelayDev -> {
                Log.i(TAG, "relayDev id=${msg.id} mask=${msg.mask} flags=${msg.flags} up=${msg.uptimeS}")
                EspCompanionRepository.applyRelayDev(msg.id, msg.mask, msg.flags, msg.uptimeS)
            }
            is EspMessage.BleSeen -> {
                Log.i(TAG, "bleSeen mac=${msg.mac} rssi=${msg.rssi}")
            }
            is EspMessage.ApStatus -> {
                EspCompanionRepository.applyApStatus(
                    EspApStatus(
                        on = msg.on,
                        sta = msg.sta,
                        ssid = msg.ssid,
                        password = msg.password,
                        ip = msg.ip,
                        freqMhz = msg.freqMhz,
                        channel = msg.channel,
                        huIp = msg.huIp,
                        panelPort = msg.panelPort,
                    ),
                )
                Log.i(TAG, "apStatus on=${msg.on} sta=${msg.sta} ip=${msg.ip} freq=${msg.freqMhz}")
            }
            is EspMessage.BleAck -> {
                if (msg.phase == "relayDevSet") {
                    val waiter = relayDevAckWaiter.get()
                    if (waiter != null && (msg.req == null || msg.req == waitingRelayReq)) {
                        if (relayDevAckWaiter.compareAndSet(waiter, null)) waiter.complete(msg)
                    }
                }
                when (msg.phase) {
                    "relayDevSet" -> {
                        if (!msg.ok) {
                            Log.w(TAG, "relayDevSet err=${msg.err}")
                        }
                    }
                    "learnBegin" -> {
                        if (msg.ok) EspCompanionRepository.setBleLearnActive(true)
                        else {
                            EspCompanionRepository.setBleLearnActive(false)
                            EspCompanionRepository.updateLastError(msg.err ?: "ble learn begin")
                        }
                    }
                    "learnEnd" -> EspCompanionRepository.setBleLearnActive(false)
                    else -> {
                        if (!msg.ok) {
                            Log.w(TAG, "bleAck phase=${msg.phase} err=${msg.err}")
                            EspCompanionRepository.updateLastError(
                                msg.err ?: "ble ${msg.phase} failed",
                            )
                        }
                    }
                }
            }
        }
    }

    /** File + live traffic: skip hb; throttle gps to 5 s. */
    private fun logCompanionRx(msg: EspMessage, rawLine: String) {
        when (msg) {
            is EspMessage.Heartbeat -> return
            is EspMessage.Gps -> {
                val text = formatGpsLog(msg)
                if (EspCompanionRepository.appendUm980TrafficLog(
                        direction = Um980LogDirection.RX,
                        text = text,
                        isGeo = true,
                    )
                ) {
                    CompanionProtocolLogRecorder.append(CompanionLogDirection.RX, text)
                }
            }
            is EspMessage.Mag -> {
                if (!EspCompanionRepository.shouldLogMagSample()) return
                val text = formatMagLog(msg)
                EspCompanionRepository.appendCompanionTrafficLog(CompanionLogDirection.RX, text)
                CompanionProtocolLogRecorder.append(CompanionLogDirection.RX, text)
            }
            is EspMessage.Um980Rsp -> {
                val text = formatUm980RspLog(msg)
                EspCompanionRepository.appendUm980TrafficLog(Um980LogDirection.RX, text)
                CompanionProtocolLogRecorder.append(CompanionLogDirection.RX, rawLine.trim())
            }
            is EspMessage.CanRx -> {
                // CAN frames go to canRecentFrames / file via handleLine, not the UM980 ring.
            }
            else -> {
                val text = rawLine.trim()
                if (text.isEmpty()) return
                val safe = EspCompanionProtocol.redactSecrets(text)
                EspCompanionRepository.appendCompanionTrafficLog(CompanionLogDirection.RX, safe)
                CompanionProtocolLogRecorder.append(CompanionLogDirection.RX, safe)
            }
        }
    }

    private fun formatGpsLog(msg: EspMessage.Gps): String {
        return "gps fix=${msg.fix} lat=${msg.lat} lon=${msg.lon} " +
            "sats=${msg.satsUsed}/${msg.satsVis} spd=${msg.speedKmh}"
    }

    private fun formatMagLog(msg: EspMessage.Mag): String {
        return "mag chip=${msg.chip} hdg=${msg.headingDeg} fs=${msg.fs} ok=${msg.ok}"
    }

    private fun formatUm980RspLog(msg: EspMessage.Um980Rsp): String {
        val head = when {
            !msg.ok -> "FAIL"
            msg.lines.any { it.contains("PARSING FAILD", ignoreCase = true) ||
                it.contains("GRAMMAR ERROR", ignoreCase = true) } -> "ERR"
            else -> "OK"
        }
        val body = msg.lines.joinToString(" | ").ifBlank { "(no lines)" }
        val cmd = msg.cmd.ifBlank { "?" }
        return "$cmd $head: $body"
    }

    /**
     * Once per companion USB link: enable optional Unicore NMEA sentences from companion prefs.
     * Does not SAVECONFIG (same as USB [vad.dashing.tbox.usbgnss.UsbGnssNmeaEnableCommands]).
     */
    private fun maybeSendOptionalNmeaEnableCommands() {
        if (optionalNmeaEnableSentForLink) return
        if (EspCompanionRepository.otaBusy.value) return
        val lines = vad.dashing.tbox.usbgnss.UsbGnssNmeaEnableCommands.buildUnicoreLines(
            requestVtg = requestVtg.value,
            requestZda = requestZda.value,
            requestGst = requestGst.value,
        )
        optionalNmeaEnableSentForLink = true
        if (lines.isEmpty()) return
        Log.i(TAG, "UM980 optional NMEA enable: ${lines.joinToString()}")
        sendUm980Commands(lines, refreshConfigAfter = false)
    }

    /** Called from [vad.dashing.tbox.BackgroundService] after clearing the active location slot. */
    fun applyLocationSource(source: LocationSource) {
        when (source) {
            LocationSource.ANDROID -> {
                // Android GNSS is owned by BackgroundService (works without companion USB).
                locationMockManager.stopMockLocation()
            }
            LocationSource.ESP32 -> {
                val loc = EspCompanionRepository.locValues.value
                if (loc.updateTime != null) {
                    publishActiveLocation(loc)
                }
            }
            LocationSource.TBOX -> {
                // TBox path continues to update via BackgroundService.ansLOCValues
            }
            LocationSource.USB -> {
                // Direct USB NMEA is owned by BackgroundService / UsbNmeaLocationSource.
            }
            LocationSource.PHONE -> {
                // Phone GPS over RFCOMM is owned by PhoneDirectServer / PhoneTelemetryRepository.
            }
        }
        if (source == LocationSource.ANDROID && mockLocation.value) {
            locationMockManager.stopMockLocation()
        }
    }

    private fun publishActiveLocation(loc: LocValues) {
        TboxRepository.updateLocationUpdateTime()
        val prev = TboxRepository.locValues.value
        if (loc.rawValue != prev.rawValue ||
            loc.latitude != prev.latitude ||
            loc.longitude != prev.longitude ||
            loc.speed != prev.speed ||
            loc.locateStatus != prev.locateStatus
        ) {
            TboxRepository.updateLocValues(loc)
        }
        // Location truth is owned by BackgroundService (liveUsable / GeoDisplayState).
    }

    /** Called from TBox LOC path when source is TBOX (location already in TboxRepository). */
    fun onTboxLocValues(loc: LocValues) {
        if (locationSource.value != LocationSource.TBOX) return
        // Mock pushes are owned by MockLocationJob.
    }
}

/** Result of a relayDevSet that waited for the companion ack. */
enum class BleRelaySendResult {
    Queued,
    Offline,
    NoRelay,
    Failed,
}
