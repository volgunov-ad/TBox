package vad.dashing.tbox.wifimodem

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import vad.dashing.tbox.APNState
import vad.dashing.tbox.NetState
import vad.dashing.tbox.NetValues
import vad.dashing.tbox.TboxRepository

/**
 * Polls a Wi‑Fi modem HTTP API and mirrors status into [TboxRepository] net/APN flows
 * (same sinks the Modem tab and net widgets already read).
 */
class WifiModemPoller(
    private val appContext: Context,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var zteClient: ZteGoformClient? = null
    private var huaweiClient: HuaweiHilinkClient? = null
    private var olaxClient: OlaxReqprocClient? = null
    private var activeModel: WifiModemModel? = null
    private var previousSnapshot: WifiModemSnapshot? = null
    private var consecutiveFailures: Int = 0
    private var lastHost: String = ""
    private var lastPassword: String = ""
    private var lastPollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS
    /** Elapsed realtime until which post-reboot downtime should not clear mirrored net data. */
    private var recoveryUntilElapsedMs: Long = 0L
    /**
     * Cleared synchronously in [stop] so an in-flight [pollOnceLocked] cannot [publish]
     * after WIFI→TBOX (audit M1).
     */
    @Volatile
    private var publishEnabled: Boolean = false

    val isRunning: Boolean
        get() = job?.isActive == true

    fun start(
        host: String,
        password: String,
        model: WifiModemModel,
        pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    ) {
        scope.launch {
            mutex.withLock {
                val effectiveHost = host.trim().ifBlank { model.defaultHost }
                val interval = pollIntervalMs.coerceIn(MIN_POLL_INTERVAL_MS, MAX_POLL_INTERVAL_MS)
                val sameEndpoint = job?.isActive == true &&
                    activeModel == model &&
                    lastHost == effectiveHost &&
                    lastPassword == password
                if (sameEndpoint && lastPollIntervalMs == interval) {
                    return@withLock
                }
                if (sameEndpoint) {
                    // Interval-only re-apply: keep clients/snapshot/link (audit M4).
                    job?.cancel()
                    job = null
                    lastPollIntervalMs = interval
                    publishEnabled = true
                    job = scope.launch {
                        TboxRepository.addLog(
                            "INFO",
                            "Wi‑Fi modem",
                            "Интервал опроса ${interval / 1000} с",
                        )
                        runPollLoop()
                    }
                    return@withLock
                }

                stopLocked()
                when (model) {
                    WifiModemModel.ZTE_MF79U -> {
                        zteClient = ZteGoformClient(host = effectiveHost, password = password)
                        huaweiClient = null
                        olaxClient = null
                    }
                    WifiModemModel.HUAWEI_E3372 -> {
                        huaweiClient = HuaweiHilinkClient(host = effectiveHost)
                        zteClient = null
                        olaxClient = null
                    }
                    WifiModemModel.OLAX_F95 -> {
                        olaxClient = OlaxReqprocClient(host = effectiveHost, password = password)
                        zteClient = null
                        huaweiClient = null
                    }
                }
                activeModel = model
                previousSnapshot = null
                consecutiveFailures = 0
                recoveryUntilElapsedMs = 0L
                lastHost = effectiveHost
                lastPassword = password
                lastPollIntervalMs = interval
                publishEnabled = true
                job = scope.launch {
                    TboxRepository.updateWifiModemLinkStatus(WifiModemLinkStatus.IDLE)
                    TboxRepository.addLog(
                        "INFO",
                        "Wi‑Fi modem",
                        "Опрос ${model.displayName} @ $effectiveHost",
                    )
                    runPollLoop()
                }
            }
        }
    }

    /**
     * Poll loop: normal interval after OK / unreachable / error; after auth-failed wait
     * at least 30 s (never shorter than [lastPollIntervalMs]) so repeated LOGIN does not
     * lock ZTE/Olax. Empty password that the modem accepts is a successful poll and keeps
     * [lastPollIntervalMs].
     */
    private suspend fun runPollLoop() {
        while (currentCoroutineContext().isActive) {
            val delayMs = mutex.withLock { pollOnceLocked() }
            delay(delayMs)
        }
    }

    fun stop() {
        publishEnabled = false
        scope.launch {
            mutex.withLock { stopLocked() }
        }
    }

    /** Enable / disable mobile data on the active Wi‑Fi modem (best-effort). */
    fun setMobileDataEnabled(enabled: Boolean) {
        scope.launch {
            mutex.withLock {
                val unbind = bindProcessToWifiNetwork()
                try {
                    when (activeModel) {
                        WifiModemModel.ZTE_MF79U -> {
                            val client = zteClient
                                ?: throw IllegalStateException("ZTE client not running")
                            client.setMobileDataEnabled(enabled)
                        }
                        WifiModemModel.HUAWEI_E3372 -> {
                            val client = huaweiClient
                                ?: throw IllegalStateException("Huawei client not running")
                            client.setMobileDataEnabled(enabled)
                        }
                        WifiModemModel.OLAX_F95 -> {
                            val client = olaxClient
                                ?: throw IllegalStateException("Olax client not running")
                            client.setMobileDataEnabled(enabled)
                        }
                        null -> throw IllegalStateException("No controllable Wi‑Fi modem active")
                    }
                    // Optimistic PPP so blank HOME polls after a toggle do not
                    // reinstate the previous apnStatus via mapper retention.
                    previousSnapshot = previousSnapshot?.withOptimisticMobileData(enabled)
                        ?: WifiModemSnapshot(
                            apnStatus = enabled,
                            apnState = APNState(apnStatus = enabled),
                            pppStatusRaw = if (enabled) "ppp_connected" else "ppp_disconnected",
                        )
                    TboxRepository.addLog(
                        "INFO",
                        "Wi‑Fi modem",
                        if (enabled) "Включение передачи данных" else "Отключение передачи данных",
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "setMobileDataEnabled failed: ${e.message}")
                    TboxRepository.addLog(
                        "WARN",
                        "Wi‑Fi modem",
                        "Ошибка управления данными: ${e.message ?: e.javaClass.simpleName}",
                    )
                } finally {
                    unbind()
                }
            }
        }
    }

    /** Reboot the active Wi‑Fi modem (best-effort). */
    fun rebootModem() {
        scope.launch {
            mutex.withLock {
                val unbind = bindProcessToWifiNetwork()
                var rebootIssued = false
                try {
                    when (activeModel) {
                        WifiModemModel.ZTE_MF79U -> {
                            val client = zteClient
                                ?: throw IllegalStateException("ZTE client not running")
                            client.rebootDevice()
                            rebootIssued = true
                        }
                        WifiModemModel.HUAWEI_E3372 -> {
                            val client = huaweiClient
                                ?: throw IllegalStateException("Huawei client not running")
                            client.rebootDevice()
                            rebootIssued = true
                        }
                        WifiModemModel.OLAX_F95 -> {
                            val client = olaxClient
                                ?: throw IllegalStateException("Olax client not running")
                            client.rebootDevice()
                            rebootIssued = true
                        }
                        null -> throw IllegalStateException("No controllable Wi‑Fi modem active")
                    }
                    TboxRepository.addLog("INFO", "Wi‑Fi modem", "Перезагрузка модема")
                } catch (e: Exception) {
                    Log.w(TAG, "rebootModem failed: ${e.message}")
                    TboxRepository.addLog(
                        "WARN",
                        "Wi‑Fi modem",
                        "Ошибка перезагрузки: ${e.message ?: e.javaClass.simpleName}",
                    )
                } finally {
                    unbind()
                    if (rebootIssued) {
                        prepareForModemRebootLocked()
                    }
                }
            }
        }
    }

    /**
     * After a reboot command the HTTP session and OkHttp sockets are dead until the
     * modem AP comes back. Recreate clients (drop connection pool), clear session,
     * and suppress mirror-clearing during the grace window so recovery can republish.
     */
    private fun prepareForModemRebootLocked() {
        recreateClientsLocked()
        previousSnapshot = null
        consecutiveFailures = 0
        recoveryUntilElapsedMs = SystemClock.elapsedRealtime() + REBOOT_RECOVERY_GRACE_MS
        TboxRepository.updateWifiModemLinkStatus(WifiModemLinkStatus.UNREACHABLE)
        TboxRepository.addLog(
            "INFO",
            "Wi‑Fi modem",
            "Ожидание возврата модема после перезагрузки",
        )
    }

    private fun recreateClientsLocked() {
        val model = activeModel ?: return
        val host = lastHost.ifBlank { model.defaultHost }
        zteClient?.invalidateSession()
        huaweiClient?.invalidateSession()
        olaxClient?.invalidateSession()
        when (model) {
            WifiModemModel.ZTE_MF79U -> {
                zteClient = ZteGoformClient(host = host, password = lastPassword)
                huaweiClient = null
                olaxClient = null
            }
            WifiModemModel.HUAWEI_E3372 -> {
                huaweiClient = HuaweiHilinkClient(host = host)
                zteClient = null
                olaxClient = null
            }
            WifiModemModel.OLAX_F95 -> {
                olaxClient = OlaxReqprocClient(host = host, password = lastPassword)
                zteClient = null
                huaweiClient = null
            }
        }
    }

    private fun inRebootRecovery(): Boolean =
        SystemClock.elapsedRealtime() < recoveryUntilElapsedMs

    private fun stopLocked() {
        publishEnabled = false
        job?.cancel()
        job = null
        zteClient?.invalidateSession()
        zteClient = null
        huaweiClient?.invalidateSession()
        huaweiClient = null
        olaxClient?.invalidateSession()
        olaxClient = null
        activeModel = null
        previousSnapshot = null
        recoveryUntilElapsedMs = 0L
        TboxRepository.updateWifiModemLinkStatus(WifiModemLinkStatus.IDLE)
    }

    /**
     * @return delay until the next poll (auth-failed → max(30 s, [lastPollIntervalMs]);
     * otherwise [lastPollIntervalMs]).
     */
    private fun pollOnceLocked(): Long {
        if (!publishEnabled) return lastPollIntervalMs
        val model = activeModel ?: return lastPollIntervalMs
        val unbind = bindProcessToWifiNetwork()
        try {
            val snap = when (model) {
                WifiModemModel.ZTE_MF79U -> {
                    val active = zteClient ?: return lastPollIntervalMs
                    val fields = try {
                        active.fetchStatus()
                    } catch (first: ZteGoformException) {
                        // Wrong password: do not LOGIN again in the same tick.
                        if (WifiModemFailureClassifier.isAuthFailure(first)) throw first
                        active.invalidateSession()
                        active.fetchStatus()
                    }
                    ZteReqprocStatusMapper.map(fields, previousSnapshot)
                }
                WifiModemModel.HUAWEI_E3372 -> {
                    val active = huaweiClient ?: return lastPollIntervalMs
                    try {
                        active.fetchStatus(previousSnapshot)
                    } catch (first: HuaweiHilinkException) {
                        if (WifiModemFailureClassifier.isAuthFailure(first)) throw first
                        active.invalidateSession()
                        active.fetchStatus(previousSnapshot)
                    }
                }
                WifiModemModel.OLAX_F95 -> {
                    val active = olaxClient ?: return lastPollIntervalMs
                    val fields = try {
                        active.fetchStatus()
                    } catch (first: OlaxReqprocException) {
                        if (WifiModemFailureClassifier.isAuthFailure(first)) throw first
                        active.invalidateSession()
                        active.fetchStatus()
                    }
                    ZteReqprocStatusMapper.map(fields, previousSnapshot)
                }
            }
            if (!publishEnabled) return lastPollIntervalMs
            previousSnapshot = snap
            consecutiveFailures = 0
            if (inRebootRecovery()) {
                recoveryUntilElapsedMs = 0L
                TboxRepository.addLog(
                    "INFO",
                    "Wi‑Fi modem",
                    "Связь с модемом восстановлена после перезагрузки",
                )
            }
            TboxRepository.updateWifiModemLinkStatus(WifiModemLinkStatus.OK)
            publish(snap)
            // Blank password accepted by the modem lands here (OK) — normal interval.
            return lastPollIntervalMs
        } catch (e: Exception) {
            if (!publishEnabled) return lastPollIntervalMs
            consecutiveFailures += 1
            val linkStatus = WifiModemFailureClassifier.classify(e)
            Log.w(TAG, "poll failed ($consecutiveFailures): ${e.message}")
            // Drop stale sessions after any failure (reboot / AP flap); ConnectException
            // otherwise leaves tokens that block recovery until a full source switch.
            zteClient?.invalidateSession()
            huaweiClient?.invalidateSession()
            olaxClient?.invalidateSession()
            // Auth-failed: keep the client (password is wrong); recreate only helps sockets.
            if (linkStatus != WifiModemLinkStatus.AUTH_FAILED &&
                (inRebootRecovery() || consecutiveFailures <= 2)
            ) {
                // Recreate OkHttp clients to flush dead keep-alive sockets after reboot.
                recreateClientsLocked()
            }
            TboxRepository.updateWifiModemLinkStatus(linkStatus)
            // Outside reboot grace: drop stale net/APN after CLEAR_AFTER_FAILURES misses.
            val clearAllowed = !inRebootRecovery()
            if (clearAllowed && consecutiveFailures >= CLEAR_AFTER_FAILURES) {
                clearNetMirror()
            }
            val nextDelayMs =
                WifiModemFailureClassifier.nextPollDelayMs(linkStatus, lastPollIntervalMs)
            if (consecutiveFailures == 1 ||
                consecutiveFailures % 6 == 0 ||
                linkStatus == WifiModemLinkStatus.AUTH_FAILED
            ) {
                TboxRepository.addLog(
                    "WARN",
                    "Wi‑Fi modem",
                    if (linkStatus == WifiModemLinkStatus.AUTH_FAILED) {
                        "Ошибка входа (повтор через ${nextDelayMs / 1000} с): " +
                            (e.message ?: e.javaClass.simpleName)
                    } else {
                        "Ошибка опроса: ${e.message ?: e.javaClass.simpleName}"
                    },
                )
            }
            return nextDelayMs
        } finally {
            unbind()
        }
    }

    private fun publish(snap: WifiModemSnapshot) {
        if (!publishEnabled) return
        TboxRepository.updateNetState(snap.netState)
        TboxRepository.updateNetValues(snap.netValues)
        TboxRepository.updateAPNState(snap.apnState)
        TboxRepository.updateAPN2State(APNState())
        TboxRepository.updateAPNStatus(snap.apnStatus)
    }

    private fun clearNetMirror() {
        if (!publishEnabled) return
        TboxRepository.updateNetState(NetState())
        TboxRepository.updateNetValues(NetValues())
        TboxRepository.updateAPNState(APNState())
        TboxRepository.updateAPN2State(APNState())
        TboxRepository.updateAPNStatus(false)
        previousSnapshot = null
    }

    /**
     * Prefer the Wi‑Fi Network for process sockets so HU "Wi‑Fi without internet"
     * does not divert LAN HTTP to mobile. Returns an undo lambda.
     */
    private fun bindProcessToWifiNetwork(): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return {}
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return {}
        val wifi = cm.allNetworks.firstOrNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } ?: return {}
        val previous: Network? = try {
            cm.boundNetworkForProcess
        } catch (_: Throwable) {
            null
        }
        return try {
            cm.bindProcessToNetwork(wifi)
            val undo: () -> Unit = {
                try {
                    cm.bindProcessToNetwork(previous)
                } catch (_: Throwable) {
                    try {
                        cm.bindProcessToNetwork(null)
                    } catch (_: Throwable) {
                    }
                }
            }
            undo
        } catch (_: Throwable) {
            {}
        }
    }

    companion object {
        private const val TAG = "WifiModemPoller"
        const val DEFAULT_POLL_INTERVAL_MS = 5_000L
        const val MIN_POLL_INTERVAL_MS = 2_000L
        const val MAX_POLL_INTERVAL_MS = 60_000L
        /** Clear mirrored net/APN after this many consecutive poll failures (not reboot grace). */
        private const val CLEAR_AFTER_FAILURES = 2
        /** Typical MiFi reboot + Wi‑Fi reassociation window. */
        private const val REBOOT_RECOVERY_GRACE_MS = 120_000L
        /** @see WifiModemFailureClassifier.AUTH_FAILED_BACKOFF_MS */
        const val AUTH_FAILED_BACKOFF_MS = WifiModemFailureClassifier.AUTH_FAILED_BACKOFF_MS
    }
}
