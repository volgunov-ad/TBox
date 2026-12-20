package vad.dashing.tbox.obd

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Owns ELM327 Bluetooth lifecycle, Mode 01 + selective Jetour UDS polling for
 * interested metric ids, and on-demand Mode 02 / 03 / 04 / 07 / 09 / 0A requests.
 */
class Elm327Manager(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    companion object {
        private const val TAG = "Elm327Manager"
        private const val BETWEEN_PIDS_MS = 40L

        /** Consecutive transacts without an ELM `>` prompt before forcing a reconnect. */
        private const val SILENT_FAILURE_LIMIT = 3

        /** Open-but-silent session is dropped after this window while polling is active. */
        private const val STALE_LINK_MS = 30_000L

        private const val RAW_QUEUE_LIMIT = 16
        private const val RAW_AT_TIMEOUT_MS = 4_000L
        private const val RAW_OBD_TIMEOUT_MS = 10_000L

        /** Full UDS payload: `62 D0 09` header + 32 SoftwareConfiguration bytes. */
        private const val MCU_CONFIG_DATA_BYTES = 32
        private const val MCU_CONFIG_PAYLOAD_BYTES = 3 + MCU_CONFIG_DATA_BYTES
    }

    /** Transact timed out / got no prompt repeatedly — the RFCOMM link is silently dead. */
    private class Elm327DeadLinkException(message: String) : Exception(message)

    private val sessionMutex = Mutex()
    private var session: Elm327BluetoothSession? = null
    /** In-flight connect/init session; closed immediately on [stop] to abort hung RFCOMM. */
    private val connectingSession = AtomicReference<Elm327BluetoothSession?>(null)
    private var loopJob: Job? = null
    private val loopGeneration = AtomicInteger(0)
    private var deviceAddress: String = ""
    private var pairingPin: String = ""
    @Volatile private var reopenFailureStreak = 0
    /** True after RFCOMM init succeeded at least once for this [start]. */
    @Volatile private var hadSuccessfulLink = false
    @Volatile private var bondAttemptIndex = 0
    @Volatile private var silentFailureStreak = 0
    @Volatile private var lastGoodTransactMs = 0L
    /** ATRV keepalive while nothing is polling. At most once per [STALE_LINK_MS]. */
    @Volatile private var lastKeepaliveMs = 0L
    /** Consecutive NO DATA / UNABLE TO CONNECT replies across polled PIDs. */
    @Volatile private var noDataStreak = 0
    /** ATDP/ATDPN already re-read after a real Mode 01 reply on this session. */
    @Volatile private var protocolRefreshedAfterData = false
    /** [Elm327BluetoothPower.ensureEnabled] is used at most once per [start]. */
    @Volatile private var btAutoEnableUsed = false
    @Volatile private var lastPairingAttemptMs = 0L
    private val interestedPidIds = AtomicReference<Set<String>>(emptySet())
    private val dtcRequestPending = AtomicBoolean(false)
    private val pendingDtcRequestPending = AtomicBoolean(false)
    private val permanentDtcRequestPending = AtomicBoolean(false)
    private val clearDtcRequestPending = AtomicBoolean(false)
    private val discoveryRequestPending = AtomicBoolean(false)
    private val freezeFrameRequestPending = AtomicBoolean(false)
    private val monitorStatusRequestPending = AtomicBoolean(false)
    private val vinRequestPending = AtomicBoolean(false)
    private val diagPackRequestPending = AtomicBoolean(false)
    private val mcuConfigRequestPending = AtomicBoolean(false)
    private val adapterResetPending = AtomicBoolean(false)
    private val rawQueue = ArrayDeque<String>()
    private val rawQueueLock = Any()

    /**
     * Invoked on IO after a successful Mode 01 support discovery.
     * [pids] are raw Mode 01 PID bytes reported by the ECU.
     */
    var onPidDiscoverySuccess: (suspend (pids: Set<Int>, atMs: Long) -> Unit)? = null

    /**
     * Invoked when auto-pairing succeeds with a concrete PIN (including one found by
     * trying defaults). Used to persist the PIN for the next launch.
     */
    var onPairingPinResolved: (suspend (pin: String) -> Unit)? = null

    @Volatile
    private var running = false

    fun start(address: String) {
        val mac = address.trim().uppercase()
        if (mac.isEmpty()) {
            ObdRepository.setLastError("no_device")
            ObdRepository.setStatus("no_device")
            return
        }
        if (running && mac == deviceAddress && loopJob?.isActive == true) return
        stopInternal(clearInterest = false)
        val generation = loopGeneration.incrementAndGet()
        deviceAddress = mac
        hadSuccessfulLink = false
        reopenFailureStreak = 0
        bondAttemptIndex = 0
        lastPairingAttemptMs = 0L
        silentFailureStreak = 0
        lastGoodTransactMs = 0L
        lastKeepaliveMs = 0L
        noDataStreak = 0
        protocolRefreshedAfterData = false
        btAutoEnableUsed = false
        running = true
        ObdRepository.setLastError(null)
        ObdRepository.setStatus("starting")
        runCatching { ElmMetricCatalog.ensureLoaded(context) }
        loopJob = scope.launch(Dispatchers.IO + ElmLoopGen(generation)) {
            runLoop(generation)
        }
    }

    fun setPairingPin(pin: String) {
        val normalized = pin.trim()
        if (normalized == pairingPin) return
        pairingPin = normalized
        lastPairingAttemptMs = 0L
    }

    fun stop() {
        stopInternal(clearInterest = true)
        ObdRepository.setStatus("stopped")
    }

    private fun stopInternal(clearInterest: Boolean) {
        running = false
        loopGeneration.incrementAndGet()
        loopJob?.cancel()
        loopJob = null
        if (clearInterest) {
            interestedPidIds.set(emptySet())
        }
        connectingSession.getAndSet(null)?.close()
        // Detach under the same lock that stores a session, then close only that socket.
        // The close itself stays off this caller so a hung RFCOMM read cannot block start().
        val detached = runBlocking {
            sessionMutex.withLock {
                val current = session
                session = null
                current
            }
        }
        if (detached != null) {
            scope.launch(Dispatchers.IO) { detached.close() }
        }
        ObdRepository.resetConnectionState()
    }

    fun setInterestedPids(pidIds: Set<String>) {
        runCatching { ElmMetricCatalog.ensureLoaded(context) }
        interestedPidIds.set(pidIds.map { ElmMetricCatalog.normalizeId(it) }.toSet())
    }

    fun requestStoredDtcs() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDtcError("not_connected")
            return
        }
        dtcRequestPending.set(true)
    }

    fun requestPendingDtcs() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDtcError("not_connected")
            return
        }
        pendingDtcRequestPending.set(true)
    }

    fun requestClearDtcs() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDtcError("not_connected")
            return
        }
        clearDtcRequestPending.set(true)
    }

    fun requestPidDiscovery() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDiscoveryError("not_connected")
            return
        }
        discoveryRequestPending.set(true)
    }

    fun requestFreezeFrame() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setFreezeFrameError("not_connected")
            return
        }
        freezeFrameRequestPending.set(true)
    }

    fun requestMonitorStatus() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setMonitorError("not_connected")
            return
        }
        monitorStatusRequestPending.set(true)
    }

    fun requestPermanentDtcs() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDtcError("not_connected")
            return
        }
        permanentDtcRequestPending.set(true)
    }

    fun requestVin() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setVinError("not_connected")
            return
        }
        vinRequestPending.set(true)
    }

    /**
     * One-shot diagnostic pack: monitors → stored/pending/permanent DTC → freeze frame → VIN.
     * Does not export a file (UI exports after completion).
     */
    fun requestDiagPack() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setDiagPackError("not_connected")
            return
        }
        diagPackRequestPending.set(true)
    }

    /**
     * Full read of the MCU SoftwareConfiguration (UDS `22 D0 09`). Mirrors the
     * proven manual sequence: configure the clone ELM flow control first
     * (`ATFC SH 74A` / `ATFC SD 300000` / `ATFC SM 1` — the clone ships in
     * `ATFC SM 0` and never sends flow control, so ISO-TP multiframes are cut
     * off after the first frame), open the diagnostic session on the physical
     * tester ID (`ATSH 74A` → `ATCRA 75A` → `10 03`) and keep `ATSH 74A` for
     * `22 D0 09`. A live button dump that switched to functional `ATSH 7DF`
     * before the read got UDS `7F 22 22` (conditionsNotCorrect); the earlier
     * positive first-frame dump stayed physical (`22 DE AD` → `7F 22 31`).
     * Tight chain without UI-paced gaps: MCU S3 ~5 s. Assembles the ISO-TP
     * multiframe (`62 D0 09` + 32 bytes). (`22 DE AD` is MCU_Error_Record_1.)
     */
    fun requestMcuConfig() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setMcuConfigError("not_connected")
            return
        }
        mcuConfigRequestPending.set(true)
    }

    /** Re-init the live session. [Elm327Protocol.INIT_COMMANDS] already starts with ATZ. */
    fun requestAdapterReset() {
        if (!ObdRepository.connected.value) {
            ObdRepository.setLastError("not_connected")
            return
        }
        adapterResetPending.set(true)
    }

    /**
     * Queue a raw ELM command (AT or hex). Executed by [runLoop] between polls;
     * raw response is appended to [ObdRepository.rawLog]. Empty lines are ignored.
     */
    fun enqueueRawCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        synchronized(rawQueueLock) {
            if (rawQueue.size >= RAW_QUEUE_LIMIT) rawQueue.removeFirst()
            rawQueue.addLast(trimmed)
        }
    }

    private fun rawQueueHasPending(): Boolean =
        synchronized(rawQueueLock) { rawQueue.isNotEmpty() }

    private fun pollRawQueue(): List<String> {
        val drained = mutableListOf<String>()
        synchronized(rawQueueLock) {
            while (rawQueue.isNotEmpty()) drained += rawQueue.removeFirst()
        }
        return drained
    }

    private suspend fun runRawCommands(sess: Elm327BluetoothSession) {
        for (command in pollRawQueue()) {
            if (!running) return
            ObdRepository.setRawBusy(true)
            ObdRepository.appendRawLog("> $command")
            try {
                val timeoutMs = if (command.startsWith("AT", ignoreCase = true)) {
                    RAW_AT_TIMEOUT_MS
                } else {
                    RAW_OBD_TIMEOUT_MS
                }
                val raw = withContext(Dispatchers.IO) {
                    timedTransact(sess, command, timeoutMs = timeoutMs)
                }
                ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(raw).ifBlank { "(no response)" })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ObdRepository.appendRawLog("!! ${e.message ?: e.javaClass.simpleName}")
            } finally {
                ObdRepository.setRawBusy(false)
            }
        }
    }

    private fun hasHighPriorityRequest(): Boolean =
        dtcRequestPending.get() ||
            pendingDtcRequestPending.get() ||
            permanentDtcRequestPending.get() ||
            clearDtcRequestPending.get() ||
            discoveryRequestPending.get() ||
            freezeFrameRequestPending.get() ||
            monitorStatusRequestPending.get() ||
            vinRequestPending.get() ||
            diagPackRequestPending.get() ||
            mcuConfigRequestPending.get() ||
            adapterResetPending.get()

    private suspend fun runLoop(generation: Int) {
        while (scope.isActive && running && generation == loopGeneration.get()) {
            try {
                ensureSession(generation)
                if (generation != loopGeneration.get()) return
                val sess = sessionMutex.withLock { session }
                if (sess == null) {
                    delay(ObdPollBackoff.LOOP_IDLE_MS)
                    continue
                }
                if (diagPackRequestPending.getAndSet(false)) {
                    runDiagPack(sess)
                }
                if (mcuConfigRequestPending.getAndSet(false)) {
                    runReadMcuConfig(sess)
                }
                if (adapterResetPending.getAndSet(false)) {
                    runAdapterReset(sess)
                }
                if (discoveryRequestPending.getAndSet(false)) {
                    runPidDiscovery(sess)
                }
                if (clearDtcRequestPending.getAndSet(false)) {
                    clearDtcs(sess)
                }
                if (dtcRequestPending.getAndSet(false)) {
                    readDtcs(sess, kind = DtcKind.STORED)
                }
                if (pendingDtcRequestPending.getAndSet(false)) {
                    readDtcs(sess, kind = DtcKind.PENDING)
                }
                if (permanentDtcRequestPending.getAndSet(false)) {
                    readDtcs(sess, kind = DtcKind.PERMANENT)
                }
                if (freezeFrameRequestPending.getAndSet(false)) {
                    readFreezeFrame(sess)
                }
                if (monitorStatusRequestPending.getAndSet(false)) {
                    readMonitorStatus(sess)
                }
                if (vinRequestPending.getAndSet(false)) {
                    readVin(sess)
                }
                runRawCommands(sess)
                // On-demand handlers swallow exceptions into their own error flows;
                // re-check the dead-link streak here so the loop still reconnects.
                if (silentFailureStreak >= SILENT_FAILURE_LIMIT) {
                    throw Elm327DeadLinkException("no ELM response x$silentFailureStreak")
                }
                pollInterested(sess)
                maybeIdleKeepalive(sess, generation)
                delay(ObdPollBackoff.LOOP_IDLE_MS)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (generation != loopGeneration.get()) return
                Log.w(TAG, "loop error: ${e.message}")
                ObdRepository.setConnected(false)
                ObdRepository.setLastError(e.message ?: e.javaClass.simpleName)
                ObdRepository.setStatus("reconnecting")
                sessionMutex.withLock {
                    if (generation != loopGeneration.get()) return@withLock
                    session?.close()
                    session = null
                }
                val wait = Elm327ReconnectPolicy.backoffMs(hadSuccessfulLink, reopenFailureStreak)
                Log.i(
                    TAG,
                    "reconnect in ${wait}ms (hadLink=$hadSuccessfulLink streak=$reopenFailureStreak)",
                )
                reopenFailureStreak++
                delay(wait)
            }
        }
    }

    private suspend fun ensureSession(generation: Int) {
        sessionMutex.withLock {
            val existing = session
            if (existing != null && existing.isOpen) {
                // A socket can stay "connected" after a silent RFCOMM drop. While
                // polling is active, a long window without any adapter response
                // means the link is dead — drop it and reconnect below.
                val polling = interestedPidIds.get().isNotEmpty()
                val silentForMs = System.currentTimeMillis() - lastGoodTransactMs
                if (!polling || silentForMs <= STALE_LINK_MS) return
                existing.close()
                session = null
                Log.w(TAG, "stale ELM link: ${silentForMs}ms without response; reconnecting")
                ObdRepository.setConnected(false)
                ObdRepository.setStatus("reconnecting")
            }
        }
        // Do not hold [sessionMutex] across connect/init — otherwise stop() cannot close a hung socket.
        if (!awaitConnectPermission(generation)) return
        ensureBluetoothRadio()
        if (!running || generation != loopGeneration.get() || !Elm327BluetoothPower.isEnabled()) return
        ObdRepository.setStatus("connecting")
        ObdRepository.setConnected(false)
        maybePairDevice()
        if (!running) return
        val s = Elm327BluetoothSession(deviceAddress)
        connectingSession.set(s)
        val rfcommAttempts = Elm327ReconnectPolicy.rfcommAttemptCount(
            hadSuccessfulLink,
            reopenFailureStreak,
        )
        val connectTimeoutMs = Elm327ReconnectPolicy.connectTimeoutMs(
            hadSuccessfulLink,
            reopenFailureStreak,
        )
        try {
            protocolRefreshedAfterData = false
            withContext(Dispatchers.IO) {
                s.open(maxAttempts = rfcommAttempts, connectTimeoutMs = connectTimeoutMs)
                if (!running || generation != loopGeneration.get()) {
                    s.close()
                    return@withContext
                }
                val initRsp = s.runInit()
                Log.i(TAG, "init: $initRsp")
                var identity = initRsp
                if (!Elm327Protocol.looksLikeElm327(identity)) {
                    val ati = s.transact("ATI", timeoutMs = 4_000L)
                    identity = identity + "\n" + ati
                    if (!Elm327Protocol.looksLikeElm327(ati)) {
                        error("not_elm327")
                    }
                }
                ObdRepository.setAdapterVersion(Elm327Protocol.parseAdapterVersion(identity))
                refreshProtocolInfo(s)
            }
            if (!running || generation != loopGeneration.get()) {
                s.close()
                return
            }
            val stored = sessionMutex.withLock {
                if (!running || generation != loopGeneration.get()) {
                    s.close()
                    false
                } else {
                    session = s
                    true
                }
            }
            if (!stored) return
            reopenFailureStreak = 0
            hadSuccessfulLink = true
            silentFailureStreak = 0
            noDataStreak = 0
            lastGoodTransactMs = System.currentTimeMillis()
            ObdRepository.setConnected(true)
            ObdRepository.setStatus("connected")
            ObdRepository.setLastError(null)
        } catch (e: Exception) {
            s.close()
            throw e
        } finally {
            connectingSession.compareAndSet(s, null)
        }
    }

    /**
     * API 31+ needs BLUETOOTH_CONNECT. Without it, wait instead of throwing
     * SecurityException on every reconnect.
     */
    private suspend fun awaitConnectPermission(generation: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        if (hasBluetoothConnect()) return true
        while (scope.isActive && running && generation == loopGeneration.get()) {
            if (hasBluetoothConnect()) return true
            ObdRepository.setStatus("no_permission")
            ObdRepository.setConnected(false)
            ObdRepository.setLastError("no_permission")
            delay(5_000L)
        }
        return false
    }

    @SuppressLint("InlinedApi")
    private fun hasBluetoothConnect(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * One [Elm327BluetoothPower.ensureEnabled] per [start]. If the radio is still off
     * (the user switched it off), wait without calling enable() again.
     */
    private suspend fun ensureBluetoothRadio() {
        if (!btAutoEnableUsed) {
            btAutoEnableUsed = true
            if (!Elm327BluetoothPower.isEnabled()) {
                ObdRepository.setStatus("enabling_bt")
                Elm327BluetoothPower.ensureEnabled(context)
                if (!running) return
            }
        }
        if (Elm327BluetoothPower.isEnabled()) return
        ObdRepository.setStatus("bt_off")
        ObdRepository.setConnected(false)
        while (scope.isActive && running && !Elm327BluetoothPower.isEnabled()) {
            withTimeoutOrNull(5_000L) {
                Elm327BluetoothPower.enabledFlow(context).first { enabled -> enabled }
            }
        }
    }

    private suspend fun maybePairDevice() {
        if (Elm327BtPairing.isBonded(deviceAddress)) return
        val now = System.currentTimeMillis()
        val retryMs = Elm327ReconnectPolicy.bondRetryMs(hadSuccessfulLink, reopenFailureStreak)
        if (now - lastPairingAttemptMs < retryMs) return
        lastPairingAttemptMs = now
        val pin = Elm327ReconnectPolicy.pinForAttempt(pairingPin, bondAttemptIndex)
        bondAttemptIndex++
        ObdRepository.setStatus("pairing")
        val result = Elm327BtPairing.ensureBonded(
            context = context,
            address = deviceAddress,
            pins = listOf(pin),
            bondTimeoutMs = Elm327ReconnectPolicy.bondTimeoutMs(
                hadSuccessfulLink,
                reopenFailureStreak,
            ),
        )
        Log.i(
            TAG,
            "pairing ensureBonded=${result.success} pinLen=${pin.length} for $deviceAddress",
        )
        val resolved = result.usedPin?.trim().orEmpty()
        if (result.success && resolved.isNotEmpty() && resolved != pairingPin) {
            pairingPin = resolved
            onPairingPinResolved?.invoke(resolved)
        }
        ObdRepository.setStatus("connecting")
        // Still attempt RFCOMM even if bonding failed — some stacks allow insecure connect.
        if (!result.success) {
            Log.w(TAG, "not bonded; trying insecure RFCOMM anyway")
        }
    }

    private suspend fun pollInterested(sess: Elm327BluetoothSession) {
        val ids = interestedPidIds.get()
        if (ids.isEmpty()) {
            noDataStreak = 0
            return
        }
        if (!awaitPollBackoff(ids)) {
            if (interestedPidIds.get().isEmpty()) noDataStreak = 0
            return
        }
        runCatching { ElmMetricCatalog.ensureLoaded(context) }
        val metrics = ids.mapNotNull { ElmMetricCatalog.fromId(it) }
        val mode01 = metrics.filterIsInstance<ElmMetric.Mode01>()
        val uds = metrics.filterIsInstance<ElmMetric.JetourUds>()
        for (metric in mode01) {
            if (!running || hasHighPriorityRequest()) {
                return
            }
            if (interestedPidIds.get().isEmpty()) {
                noDataStreak = 0
                return
            }
            val pid = metric.pid
            withContext(Dispatchers.IO) {
                when (pid) {
                    ObdPid.ADAPTER_VOLTAGE -> {
                        val raw = timedTransact(sess, Elm327Protocol.ADAPTER_VOLTAGE_REQUEST)
                        val v = Elm327Protocol.parseAdapterVoltage(raw)
                        if (v != null) {
                            ObdRepository.setAdapterVoltage(v)
                            ObdRepository.putValue(pid.id, v)
                        }
                        noDataStreak = ObdPollBackoff.nextStreak(
                            noDataStreak,
                            noDataOrUnable = v == null && ObdPollBackoff.isNoDataOrUnable(raw),
                            goodData = v != null,
                        )
                    }
                    else -> {
                        val modePid = pid.mode01Pid ?: return@withContext
                        val raw = timedTransact(sess, Elm327Protocol.mode01Request(modePid))
                        val data = Elm327Protocol.parseMode01DataBytes(raw, modePid)
                        val value = data?.let { pid.decodeMode01(it) }
                        if (value != null) {
                            ObdRepository.putValue(pid.id, value)
                        }
                        noDataStreak = ObdPollBackoff.nextStreak(
                            noDataStreak,
                            noDataOrUnable = value == null && ObdPollBackoff.isNoDataOrUnable(raw),
                            goodData = value != null,
                        )
                    }
                }
            }
            delay(BETWEEN_PIDS_MS)
        }
        if (uds.isNotEmpty()) {
            pollJetourUds(sess, uds.map { it.pid })
            if (running && coroutineContext.isActive) {
                restoreObdAdapterDefaults(sess)
            }
        }
    }

    /**
     * Selective Jetour UDS reads for widget/automation interest. Groups by HDR,
     * applies BCM once per group, then ACM / [restoreObdAdapterDefaults] after.
     */
    private suspend fun pollJetourUds(
        sess: Elm327BluetoothSession,
        pids: List<JetourUdsPid>,
    ) {
        if (pids.isEmpty()) return
        val byHdr = pids.groupBy { it.hdr }
        val setupOk = withContext(Dispatchers.IO) {
            // Jetour / CarScanner path: force ISO 15765-4 CAN 11/500 and a
            // slightly longer adaptive timeout (ATST64 ≈ 400 ms) before Mode 22.
            val sp6 = timedTransact(sess, "ATSP6", timeoutMs = RAW_AT_TIMEOUT_MS)
            if (Elm327Protocol.isElmError(sp6)) return@withContext false
            val stCmd = Elm327Protocol.JETOUR_UDS_TIMEOUT_COMMAND
            val st = timedTransact(sess, stCmd, timeoutMs = RAW_AT_TIMEOUT_MS)
            if (!Elm327Protocol.jetourUdsAdapterSetupOk(sp6, st)) {
                val shown = Elm327Protocol.normalizeResponse(st).ifBlank { "(no response)" }
                ObdRepository.appendRawLog("> $stCmd")
                ObdRepository.appendRawLog(shown)
                Log.w(TAG, "$stCmd rejected: $shown")
                return@withContext false
            }
            true
        }
        if (!setupOk) return
        for ((hdr, group) in byHdr) {
            if (!running || hasHighPriorityRequest()) return
            val sample = group.first()
            val resp = jetourResponseId(sample)
            suspend fun atOk(cmd: String): Boolean {
                val raw = timedTransact(sess, cmd, timeoutMs = RAW_AT_TIMEOUT_MS)
                return !Elm327Protocol.isElmError(raw)
            }
            if (!atOk("ATSH $hdr")) continue
            if (!atOk("ATCRA $resp")) continue
            for (step in sample.bcmSteps()) {
                if (step.equals("1001", ignoreCase = true) ||
                    step.equals("10 01", ignoreCase = true)
                ) {
                    timedTransact(sess, "10 01", timeoutMs = RAW_OBD_TIMEOUT_MS)
                } else if (step.startsWith("AT", ignoreCase = true)) {
                    // Catalog uses ATFCSH720 / ATFCSD300000 / ATFCSM1 compact forms.
                    timedTransact(sess, normalizeAtCommand(step), timeoutMs = RAW_AT_TIMEOUT_MS)
                } else {
                    timedTransact(sess, step, timeoutMs = RAW_OBD_TIMEOUT_MS)
                }
            }
            for (pid in group) {
                if (!running || hasHighPriorityRequest()) return
                if (pid.id !in interestedPidIds.get()) continue
                val req = spacedHex(pid.udsRequestHex())
                val raw = timedTransact(sess, req, timeoutMs = RAW_OBD_TIMEOUT_MS)
                val joined = Elm327Protocol.normalizeResponse(raw)
                val nrc = Elm327Protocol.formatUdsNegativeResponseCode(joined)
                val payload = if (nrc == null) {
                    Elm327Protocol.parseIsoTpMultiframe(raw)
                } else {
                    null
                }
                // Positive RDBI: 62 + DID(2) + data…
                val didHi = pid.cmd.substring(2, 4).toIntOrNull(16)
                val didLo = pid.cmd.substring(4, 6).toIntOrNull(16)
                val data = if (
                    payload != null &&
                    payload.size >= 3 &&
                    payload[0] == 0x62 &&
                    didHi != null &&
                    didLo != null &&
                    payload[1] == didHi &&
                    payload[2] == didLo
                ) {
                    payload.drop(3)
                } else {
                    null
                }
                val value = data?.let { JetourUdsPidCodec.decodeValue(pid, it) }
                if (value != null) {
                    ObdRepository.putValue(pid.id, value)
                }
                noDataStreak = ObdPollBackoff.nextStreak(
                    noDataStreak,
                    noDataOrUnable = value == null && ObdPollBackoff.isNoDataOrUnable(raw),
                    goodData = value != null,
                )
                delay(BETWEEN_PIDS_MS)
            }
            for (step in sample.acmSteps()) {
                timedTransact(sess, normalizeAtCommand(step), timeoutMs = RAW_AT_TIMEOUT_MS)
            }
        }
    }

    private fun jetourResponseId(pid: JetourUdsPid): String {
        val cra = pid.bcmSteps().firstOrNull {
            it.startsWith("ATCRA", ignoreCase = true)
        }?.removePrefix("ATCRA")?.removePrefix("atcra")?.trim()?.uppercase()
        if (!cra.isNullOrEmpty()) return cra
        val hdr = pid.hdr.toIntOrNull(16) ?: return pid.hdr
        val delta = when (pid.hdr) {
            "7E0", "7E1" -> 0x08
            else -> 0x10
        }
        return "%03X".format(hdr + delta)
    }

    private fun normalizeAtCommand(cmd: String): String {
        val u = cmd.trim().uppercase()
        return when {
            u.startsWith("ATFCSH") -> "ATFC SH " + u.removePrefix("ATFCSH")
            u.startsWith("ATFCSD") -> "ATFC SD " + u.removePrefix("ATFCSD")
            u.startsWith("ATFCSM") -> "ATFC SM " + u.removePrefix("ATFCSM")
            u.startsWith("ATCRA") && u.length > 5 && u[5] != ' ' ->
                "ATCRA " + u.removePrefix("ATCRA")
            u.startsWith("ATSH") && u.length > 4 && u[4] != ' ' ->
                "ATSH " + u.removePrefix("ATSH")
            else -> cmd.trim()
        }
    }

    private fun spacedHex(compact: String): String =
        compact.chunked(2).joinToString(" ")


    /**
     * [ObdPollBackoff.BACKOFF_MS] in [ObdPollBackoff.LOOP_IDLE_MS] slices.
     * Returns false when a higher-priority request, the raw queue, a stop, or a
     * new interest set should run before the rest of the wait.
     */
    private suspend fun awaitPollBackoff(idsAtStart: Set<String>): Boolean {
        var remaining = ObdPollBackoff.roundDelayMs(noDataStreak)
        while (remaining > 0L) {
            val slice = minOf(ObdPollBackoff.LOOP_IDLE_MS, remaining)
            delay(slice)
            remaining -= slice
            if (ObdPollBackoff.shouldAbortBackoffWait(
                    running = running,
                    highPriority = hasHighPriorityRequest(),
                    rawQueueNonEmpty = rawQueueHasPending(),
                    interestUnchanged = interestedPidIds.get() == idsAtStart,
                )
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Idle link (no widgets, no pending request) still has to notice a dead socket.
     * ATRV at most once per [STALE_LINK_MS]; silent timeouts use the usual streak.
     */
    private suspend fun maybeIdleKeepalive(sess: Elm327BluetoothSession, generation: Int) {
        if (generation != loopGeneration.get()) return
        if (interestedPidIds.get().isNotEmpty()) return
        if (hasHighPriorityRequest() || rawQueueHasPending()) return
        val now = System.currentTimeMillis()
        if (lastGoodTransactMs == 0L) return
        if (now - lastGoodTransactMs < STALE_LINK_MS) return
        if (now - lastKeepaliveMs < STALE_LINK_MS) return
        lastKeepaliveMs = now
        withContext(Dispatchers.IO) {
            timedTransact(sess, Elm327Protocol.ADAPTER_VOLTAGE_REQUEST)
        }
    }

    private suspend fun transactMode02(
        sess: Elm327BluetoothSession,
        pid: Int,
        timeoutMs: Long,
    ): String {
        val raw = withContext(Dispatchers.IO) {
            timedTransact(sess, Elm327Protocol.mode02Request(pid), timeoutMs = timeoutMs)
        }
        if (!Elm327Protocol.mode02ShouldRetryLegacy(raw)) return raw
        return withContext(Dispatchers.IO) {
            timedTransact(sess, Elm327Protocol.mode02LegacyRequest(pid), timeoutMs = timeoutMs)
        }
    }

    private suspend fun timedTransact(
        sess: Elm327BluetoothSession,
        command: String,
        timeoutMs: Long = 4_000L,
    ): String {
        val generation = coroutineContext[ElmLoopGen]?.id
        if (generation != null && generation != loopGeneration.get()) {
            throw CancellationException("elm loop superseded")
        }
        val t0 = System.currentTimeMillis()
        val raw = sess.transact(command, timeoutMs = timeoutMs)
        val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(0L)
        if (generation != null && generation != loopGeneration.get()) {
            throw CancellationException("elm loop superseded")
        }
        if (Elm327Protocol.isSilentTimeout(raw, elapsed, timeoutMs)) {
            // No `>` prompt: the adapter never answered. Count it — a silently dead
            // RFCOMM link throws no IOException, so without this the loop hangs forever.
            silentFailureStreak++
            ObdRepository.noteBusError(elapsed)
            if (silentFailureStreak >= SILENT_FAILURE_LIMIT) {
                throw Elm327DeadLinkException("no ELM response x$silentFailureStreak ($command)")
            }
        } else {
            silentFailureStreak = 0
            lastGoodTransactMs = System.currentTimeMillis()
            if (Elm327Protocol.isElmError(raw)) {
                ObdRepository.noteBusError(elapsed)
            } else {
                ObdRepository.noteBusOk(elapsed)
            }
            maybeRefreshProtocolAfterMode01(sess, command, raw)
        }
        return raw
    }

    /** ATDP right after ATSP0 still says AUTO. Read it again after real Mode 01 data. */
    private suspend fun maybeRefreshProtocolAfterMode01(
        sess: Elm327BluetoothSession,
        command: String,
        raw: String,
    ) {
        if (protocolRefreshedAfterData) return
        val compact = command.trim().uppercase().replace(" ", "")
        if (!compact.startsWith("01")) return
        if (Elm327Protocol.isElmError(raw)) return
        val bytes = Elm327Protocol.assembleObdPayloadBytes(raw)
        if (bytes.windowed(2).none { it[0] == 0x41 }) return
        protocolRefreshedAfterData = true
        refreshProtocolInfo(sess)
    }

    private suspend fun refreshProtocolInfo(sess: Elm327BluetoothSession) {
        try {
            val desc = timedTransact(sess, Elm327Protocol.PROTOCOL_DESC_REQUEST, timeoutMs = 3_000L)
            ObdRepository.setProtocolDescription(Elm327Protocol.parseAtTextResponse(desc))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Elm327DeadLinkException) {
            throw e
        } catch (_: Exception) {
        }
        try {
            val num = timedTransact(sess, Elm327Protocol.PROTOCOL_NUM_REQUEST, timeoutMs = 3_000L)
            ObdRepository.setProtocolNumber(Elm327Protocol.parseAtTextResponse(num))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Elm327DeadLinkException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private enum class DtcKind { STORED, PENDING, PERMANENT }

    private suspend fun readDtcs(sess: Elm327BluetoothSession, kind: DtcKind) {
        ObdRepository.setDtcReading(true)
        try {
            val cmd = when (kind) {
                DtcKind.STORED -> Elm327Protocol.STORED_DTC_REQUEST
                DtcKind.PENDING -> Elm327Protocol.PENDING_DTC_REQUEST
                DtcKind.PERMANENT -> Elm327Protocol.PERMANENT_DTC_REQUEST
            }
            val raw = withContext(Dispatchers.IO) {
                timedTransact(sess, cmd, timeoutMs = 8_000L)
            }
            val parsed = when (kind) {
                DtcKind.STORED -> Elm327Protocol.parseStoredDtcs(raw)
                DtcKind.PENDING -> Elm327Protocol.parsePendingDtcs(raw)
                DtcKind.PERMANENT -> Elm327Protocol.parsePermanentDtcs(raw)
            }
            parsed.fold(
                onSuccess = { codes ->
                    when (kind) {
                        DtcKind.STORED -> ObdRepository.setDtcSuccess(codes)
                        DtcKind.PENDING -> ObdRepository.setPendingDtcSuccess(codes)
                        DtcKind.PERMANENT -> ObdRepository.setPermanentDtcSuccess(codes)
                    }
                },
                onFailure = { e -> ObdRepository.setDtcError(e.message ?: "dtc_failed") },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setDtcError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setDtcReading(false)
        }
    }

    private suspend fun clearDtcs(sess: Elm327BluetoothSession) {
        ObdRepository.setDtcClearing(true)
        try {
            val raw = withContext(Dispatchers.IO) {
                timedTransact(sess, Elm327Protocol.CLEAR_DTC_REQUEST, timeoutMs = 8_000L)
            }
            Elm327Protocol.parseClearDtcsResponse(raw).fold(
                onSuccess = { ObdRepository.clearDtcListsAfterSuccessfulClear() },
                onFailure = { e -> ObdRepository.setDtcError(e.message ?: "clear_failed") },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setDtcError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setDtcClearing(false)
        }
    }

    private suspend fun runPidDiscovery(sess: Elm327BluetoothSession) {
        ObdRepository.setDiscoveryRunning(true)
        ObdRepository.setDiscoveryError(null)
        try {
            val supported = linkedSetOf<Int>()
            var bitfieldPid = 0x00
            var pages = 0
            while (running && pages < 8) {
                pages++
                val raw = withContext(Dispatchers.IO) {
                    timedTransact(
                        sess,
                        Elm327Protocol.mode01Request(bitfieldPid),
                        timeoutMs = 8_000L,
                    )
                }
                val parsed = Elm327Protocol.parsePidSupportBitfield(raw, bitfieldPid)
                val page = parsed.getOrElse { e ->
                    ObdRepository.setDiscoveryError(e.message ?: "discovery_failed")
                    return
                }
                supported.addAll(page.supportedPids)
                val next = page.nextBitfieldPid ?: break
                bitfieldPid = next
                delay(BETWEEN_PIDS_MS)
            }
            val atMs = System.currentTimeMillis()
            Log.i(TAG, "PID discovery: ${supported.size} pids")
            onPidDiscoverySuccess?.invoke(supported, atMs)
            ObdRepository.setDiscoveryError(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setDiscoveryError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setDiscoveryRunning(false)
        }
    }

    /**
     * Mode 02 freeze frame: causative DTC (`0202`), support bitfields, then known [ObdPid] values.
     */
    private suspend fun readFreezeFrame(sess: Elm327BluetoothSession) {
        ObdRepository.setFreezeFrameReading(true)
        ObdRepository.setFreezeFrameError(null)
        try {
            val dtcRaw = transactMode02(
                sess,
                Elm327Protocol.FREEZE_FRAME_DTC_PID,
                timeoutMs = 8_000L,
            )
            val dtc = Elm327Protocol.parseFreezeFrameDtc(dtcRaw).getOrElse { e ->
                ObdRepository.setFreezeFrameError(e.message ?: "ff_dtc_failed")
                return
            }

            val supportedFf = discoverMode02SupportedPids(sess)
            val knownByModePid = ObdPid.entries
                .mapNotNull { pid -> pid.mode01Pid?.let { modePid -> modePid to pid } }
                .toMap()
            val toRead = when {
                supportedFf != null ->
                    supportedFf.filter {
                        it != Elm327Protocol.FREEZE_FRAME_DTC_PID && it in knownByModePid
                    }
                // Have a causative DTC but no Mode 02 bitfield — try every known decoder.
                dtc != null -> knownByModePid.keys.toList()
                else -> emptyList()
            }

            val values = linkedMapOf<String, Double>()
            for (modePid in toRead) {
                if (!running) break
                val obdPid = knownByModePid[modePid] ?: continue
                val raw = transactMode02(sess, modePid, timeoutMs = 6_000L)
                val data = Elm327Protocol.parseMode02DataBytes(raw, modePid) ?: continue
                val value = obdPid.decodeMode01(data) ?: continue
                values[obdPid.id] = value
                delay(BETWEEN_PIDS_MS)
            }

            Log.i(TAG, "freeze frame: dtc=${dtc?.code} values=${values.size}")
            ObdRepository.setFreezeFrameSuccess(dtc = dtc, values = values)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setFreezeFrameError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setFreezeFrameReading(false)
        }
    }

    /**
     * Walk Mode 02 support pages (`0200` / `0220`…).
     * Returns null when the first page fails (e.g. NO DATA / no freeze frame support).
     */
    private suspend fun discoverMode02SupportedPids(sess: Elm327BluetoothSession): Set<Int>? {
        val supported = linkedSetOf<Int>()
        var bitfieldPid = 0x00
        var pages = 0
        while (running && pages < 8) {
            pages++
            val raw = transactMode02(sess, bitfieldPid, timeoutMs = 8_000L)
            val page = Elm327Protocol.parseMode02PidSupportBitfield(raw, bitfieldPid).getOrElse {
                return if (pages == 1) null else supported
            }
            supported.addAll(page.supportedPids)
            val next = page.nextBitfieldPid ?: break
            bitfieldPid = next
            delay(BETWEEN_PIDS_MS)
        }
        return supported
    }

    /** Mode 01 PID `01` + `41` readiness / MIL status. */
    private suspend fun readMonitorStatus(sess: Elm327BluetoothSession) {
        ObdRepository.setMonitorReading(true)
        ObdRepository.setMonitorError(null)
        try {
            val raw01 = withContext(Dispatchers.IO) {
                timedTransact(sess, Elm327Protocol.mode01Request(0x01), timeoutMs = 8_000L)
            }
            val since = Elm327Protocol.parseMonitorStatus(raw01, 0x01).getOrElse { e ->
                ObdRepository.setMonitorError(e.message ?: "monitor_01_failed")
                return
            }
            delay(BETWEEN_PIDS_MS)
            val raw41 = withContext(Dispatchers.IO) {
                timedTransact(sess, Elm327Protocol.mode01Request(0x41), timeoutMs = 8_000L)
            }
            val cycle = Elm327Protocol.parseMonitorStatus(raw41, 0x41).getOrNull()
            Log.i(
                TAG,
                "monitor: mil=${since.milOn} dtcCount=${since.confirmedDtcCount} spark=${since.sparkIgnition} cycle=${cycle != null}",
            )
            ObdRepository.setMonitorSuccess(sinceCleared = since, thisCycle = cycle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setMonitorError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setMonitorReading(false)
        }
    }

    private suspend fun readVin(sess: Elm327BluetoothSession) {
        ObdRepository.setVinReading(true)
        ObdRepository.setVinError(null)
        try {
            val raw = withContext(Dispatchers.IO) {
                timedTransact(sess, Elm327Protocol.VIN_REQUEST, timeoutMs = 10_000L)
            }
            Elm327Protocol.parseVin(raw).fold(
                onSuccess = { ObdRepository.setVinSuccess(it) },
                onFailure = { e -> ObdRepository.setVinError(e.message ?: "vin_failed") },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setVinError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setVinReading(false)
        }
    }

    /**
     * MCU SoftwareConfiguration read: configure the clone ELM ISO-TP flow
     * control (`ATFC SH 74A` — FC frames from the physical tester ID; `ATFC SD
     * 300000` — BS 0 / ST 0; `ATFC SM 1` — auto-FC on First Frame; the clone
     * ships in SM 0 and never sends FC, so multiframe answers are cut off
     * after the first frame), open the UDS session physically
     * (`ATSP6` → `ATSH 74A` → `ATCRA 75A` → `10 03`) and keep `ATSH 74A` for
     * `22 D0 09`. Live dumps: physical read returns `023 0:62D009…`; switching
     * to functional `ATSH 7DF` before the DID got `7F 22 22`. S3 ~5 s forbids
     * UI-paced gaps. UDS payload `62 D0 09` + 32 bytes; shorter = truncated.
     * `ATSP6` is required (init leaves `ATSP0`). Every exit restores OBD
     * defaults (`ATAR`, `ATFC SM 0`, `ATSH 7DF`, `ATSP0`, `ATST32`) — bare `ATCRA` is
     * `?` on this clone and left the 75A filter stuck.
     */
    private suspend fun runReadMcuConfig(sess: Elm327BluetoothSession) {
        ObdRepository.setMcuConfigReading(true)
        ObdRepository.setMcuConfigError(null)
        try {
            val setupSteps = listOf(
                "ATSP6" to RAW_AT_TIMEOUT_MS,
                "ATSH 74A" to RAW_AT_TIMEOUT_MS,
                "ATCRA 75A" to RAW_AT_TIMEOUT_MS,
                "ATFC SH 74A" to RAW_AT_TIMEOUT_MS,
                "ATFC SD 300000" to RAW_AT_TIMEOUT_MS,
                "ATFC SM 1" to RAW_AT_TIMEOUT_MS,
            )
            for ((cmd, timeoutMs) in setupSteps) {
                val raw = withContext(Dispatchers.IO) {
                    timedTransact(sess, cmd, timeoutMs = timeoutMs)
                }
                ObdRepository.appendRawLog("> $cmd")
                ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(raw).ifBlank { "(no response)" })
                if (Elm327Protocol.isElmError(raw)) {
                    ObdRepository.setMcuConfigError("fc_setup_failed")
                    return
                }
            }
            var sessionOpened = withContext(Dispatchers.IO) {
                timedTransact(sess, "10 03", timeoutMs = RAW_OBD_TIMEOUT_MS)
            }
            ObdRepository.appendRawLog("> 10 03")
            ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(sessionOpened).ifBlank { "(no response)" })
            if (Elm327Protocol.isElmError(sessionOpened)) {
                // First attempt doubles as bus init; on a sleeping bus the clone ELM
                // answers UNABLE TO CONNECT — one immediate retry usually brings it up.
                sessionOpened = withContext(Dispatchers.IO) {
                    timedTransact(sess, "10 03", timeoutMs = RAW_OBD_TIMEOUT_MS)
                }
                ObdRepository.appendRawLog("> 10 03 (retry)")
                ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(sessionOpened).ifBlank { "(no response)" })
                if (Elm327Protocol.isElmError(sessionOpened)) {
                    ObdRepository.setMcuConfigError("session_open_failed")
                    return
                }
            }
            // Stay on physical ATSH 74A (set in setup). Functional 7DF → NRC 0x22.
            val rawLines = withContext(Dispatchers.IO) {
                sess.transactLines("22 D0 09", timeoutMs = RAW_OBD_TIMEOUT_MS)
            }
            ObdRepository.appendRawLog("> 22 D0 09")
            for (line in rawLines) ObdRepository.appendRawLog(line)
            val joined = rawLines.joinToString("\n")
            if (Elm327Protocol.isElmError(joined)) {
                ObdRepository.setMcuConfigError("read_failed")
                return
            }
            val nrc = Elm327Protocol.formatUdsNegativeResponseCode(joined)
            if (nrc != null) {
                ObdRepository.setMcuConfigError(nrc)
                return
            }
            val payload = Elm327Protocol.parseIsoTpMultiframe(joined)
            if (payload == null || payload.size < 3 || payload[0] != 0x62 || payload[1] != 0xD0 || payload[2] != 0x09) {
                ObdRepository.setMcuConfigError("unexpected_response")
                return
            }
            if (payload.size < MCU_CONFIG_PAYLOAD_BYTES) {
                // Parser only saw the first frame — continuation frames were lost.
                ObdRepository.setMcuConfigError("truncated_response")
                return
            }
            val configBytes = payload.drop(3).take(MCU_CONFIG_DATA_BYTES)
            ObdRepository.setMcuConfigSuccess(configBytes.map { it.toByte() }.toByteArray())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setMcuConfigError(e.message ?: e.javaClass.simpleName)
        } finally {
            try {
                if (running && coroutineContext.isActive) {
                    restoreObdAdapterDefaults(sess)
                }
            } finally {
                ObdRepository.setMcuConfigReading(false)
            }
        }
    }

    /** Clear UDS/IHU adapter state and return the init-profile timeout (`ATST32`). */
    private suspend fun restoreObdAdapterDefaults(sess: Elm327BluetoothSession) {
        // ATAR: this clone rejects bare ATCRA with `?` and leaves CRA 75A stuck.
        // ATST32: Jetour UDS leaves ATST64 (≈400 ms); Mode 01 must use the ATZ default.
        for (cmd in Elm327Protocol.RESTORE_OBD_ADAPTER_COMMANDS) {
            if (!running) return
            val raw = withContext(Dispatchers.IO) {
                timedTransact(sess, cmd, timeoutMs = RAW_AT_TIMEOUT_MS)
            }
            ObdRepository.appendRawLog("> $cmd")
            ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(raw).ifBlank { "(no response)" })
        }
        protocolRefreshedAfterData = false
    }

    private suspend fun runAdapterReset(sess: Elm327BluetoothSession) {
        ObdRepository.setRawBusy(true)
        try {
            for (cmd in Elm327Protocol.INIT_COMMANDS) {
                if (!running) return
                val timeoutMs = if (cmd.equals("ATZ", ignoreCase = true)) 8_000L else RAW_AT_TIMEOUT_MS
                ObdRepository.appendRawLog("> $cmd")
                val raw = withContext(Dispatchers.IO) {
                    timedTransact(sess, cmd, timeoutMs = timeoutMs)
                }
                ObdRepository.appendRawLog(Elm327Protocol.normalizeResponse(raw).ifBlank { "(no response)" })
                if (cmd.equals("ATZ", ignoreCase = true)) delay(800)
            }
            noDataStreak = 0
            protocolRefreshedAfterData = false
            refreshProtocolInfo(sess)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.appendRawLog("!! ${e.message ?: e.javaClass.simpleName}")
            if (e is Elm327DeadLinkException) throw e
        } finally {
            ObdRepository.setRawBusy(false)
        }
    }

    /**
     * Full diagnostic snapshot for service / export: monitors, all DTC lists, freeze frame, VIN.
     */
    private suspend fun runDiagPack(sess: Elm327BluetoothSession) {
        ObdRepository.setDiagPackRunning(true)
        ObdRepository.setDiagPackError(null)
        try {
            readMonitorStatus(sess)
            if (!running) return
            delay(BETWEEN_PIDS_MS)
            readDtcs(sess, DtcKind.STORED)
            if (!running) return
            delay(BETWEEN_PIDS_MS)
            readDtcs(sess, DtcKind.PENDING)
            if (!running) return
            delay(BETWEEN_PIDS_MS)
            readDtcs(sess, DtcKind.PERMANENT)
            if (!running) return
            delay(BETWEEN_PIDS_MS)
            readFreezeFrame(sess)
            if (!running) return
            delay(BETWEEN_PIDS_MS)
            readVin(sess)
            ObdRepository.setDiagPackCompleted()
            Log.i(TAG, "diag pack completed")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ObdRepository.setDiagPackError(e.message ?: e.javaClass.simpleName)
        } finally {
            ObdRepository.setDiagPackRunning(false)
        }
    }
}

/** Generation of the [Elm327Manager] loop that is allowed to store a session and bump streaks. */
private class ElmLoopGen(val id: Int) : AbstractCoroutineContextElement(ElmLoopGen) {
    companion object Key : CoroutineContext.Key<ElmLoopGen>
}

/**
 * Aggregates OBD PID interest from multiple dashboard surfaces (tab / main / floating).
 */
object ObdInterestAggregator {
    private val sources = mutableMapOf<String, Set<String>>()
    private val lock = Any()

    @Volatile
    private var manager: Elm327Manager? = null

    fun attach(manager: Elm327Manager?) {
        synchronized(lock) {
            this.manager = manager
            pushLocked()
        }
    }

    fun setSourcePids(sourceId: String, pidIds: Set<String>) {
        synchronized(lock) {
            val next = sourcesAfterUpdate(sources, sourceId, pidIds)
            sources.clear()
            sources.putAll(next)
            pushLocked()
        }
    }

    fun clearSource(sourceId: String) {
        setSourcePids(sourceId, emptySet())
    }

    fun requestStoredDtcs() {
        synchronized(lock) {
            manager?.requestStoredDtcs()
        }
    }

    fun requestPendingDtcs() {
        synchronized(lock) {
            manager?.requestPendingDtcs()
        }
    }

    fun requestClearDtcs() {
        synchronized(lock) {
            manager?.requestClearDtcs()
        }
    }

    fun requestPidDiscovery() {
        synchronized(lock) {
            manager?.requestPidDiscovery()
        }
    }

    fun requestFreezeFrame() {
        synchronized(lock) {
            manager?.requestFreezeFrame()
        }
    }

    fun requestMonitorStatus() {
        synchronized(lock) {
            manager?.requestMonitorStatus()
        }
    }

    fun requestPermanentDtcs() {
        synchronized(lock) {
            manager?.requestPermanentDtcs()
        }
    }

    fun requestVin() {
        synchronized(lock) {
            manager?.requestVin()
        }
    }

    fun requestDiagPack() {
        synchronized(lock) {
            manager?.requestDiagPack()
        }
    }

    fun enqueueRawCommand(command: String) {
        synchronized(lock) {
            manager?.enqueueRawCommand(command)
        }
    }

    fun requestMcuConfig() {
        synchronized(lock) {
            manager?.requestMcuConfig()
        }
    }

    fun requestAdapterReset() {
        synchronized(lock) {
            manager?.requestAdapterReset()
        }
    }

    private fun pushLocked() {
        manager?.setInterestedPids(unionPids(sources))
    }

    internal fun resetForTests() {
        synchronized(lock) {
            sources.clear()
            manager = null
        }
    }
}

internal fun sourcesAfterUpdate(
    sources: Map<String, Set<String>>,
    sourceId: String,
    pidIds: Set<String>,
): Map<String, Set<String>> {
    val next = sources.toMutableMap()
    if (pidIds.isEmpty()) {
        next.remove(sourceId)
    } else {
        // Preserve Jetour UDS ids (`uds:…`); ObdPid.normalizeId maps unknowns to rpm.
        next[sourceId] = pidIds.map { ElmMetricCatalog.normalizeId(it) }.toSet()
    }
    return next
}

internal fun unionPids(sources: Map<String, Set<String>>): Set<String> =
    sources.values.flatten().toSet()
