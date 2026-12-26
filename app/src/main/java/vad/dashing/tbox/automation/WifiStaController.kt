package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.SupplicantState
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Client-mode (STA) Wi-Fi for automations. SoftAP is out of scope as a feature,
 * but an active SoftAP often blocks [WifiManager.setWifiEnabled] on API 28.
 *
 * On API 29+ AOSP rejects [WifiManager.setWifiEnabled] for apps with targetSdk ≥ 29;
 * we still try OEM paths and a [Settings.Global.WIFI_ON] write when
 * [Manifest.permission.WRITE_SECURE_SETTINGS] is granted.
 */
object WifiStaController {
    private const val TAG = "WifiSta"
    private const val RADIO_WAIT_MS = 12_000L
    private const val ASSOCIATE_WAIT_MS = 15_000L
    private const val POLL_MS = 200L
    private const val SOFT_AP_SETTLE_MS = 700L
    private const val SIGNAL_LEVELS = 5

    private val started = AtomicBoolean(false)
    private val _snapshot = MutableStateFlow(unavailableSnapshot())
    val snapshotsFlow: StateFlow<WifiStaSnapshot> = _snapshot.asStateFlow()

    private val _toggling = MutableStateFlow(false)
    val toggling: StateFlow<Boolean> = _toggling.asStateFlow()

    @Volatile
    private var wifiRef: WifiManager? = null

    @VisibleForTesting
    @Volatile
    internal var radioEnabledReaderForTests: ((WifiManager) -> Boolean)? = null

    @VisibleForTesting
    @Volatile
    internal var connectionInfoReaderForTests: ((WifiManager) -> android.net.wifi.WifiInfo?)? = null

    @VisibleForTesting
    internal fun resetForTests() {
        started.set(false)
        wifiRef = null
        radioEnabledReaderForTests = null
        connectionInfoReaderForTests = null
        _snapshot.value = unavailableSnapshot()
        _toggling.value = false
    }

    fun start(context: Context) {
        val app = context.applicationContext
        val wifi = wifiManager(app)
        wifiRef = wifi
        if (wifi == null) {
            _snapshot.value = unavailableSnapshot()
            return
        }
        if (!started.compareAndSet(false, true)) {
            _snapshot.value = readSnapshot(wifi)
            return
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                wifiRef?.let { _snapshot.value = readSnapshot(it) }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
        }
        app.registerReceiver(receiver, filter)
        _snapshot.value = readSnapshot(wifi)
    }

    fun snapshots(context: Context): Flow<WifiStaSnapshot> {
        start(context)
        if (wifiManager(context) == null) return flowOf(unavailableSnapshot())
        return snapshotsFlow
    }

    fun snapshot(context: Context): WifiStaSnapshot {
        start(context)
        val wifi = wifiManager(context) ?: return unavailableSnapshot()
        return readSnapshot(wifi)
    }

    fun savedSsids(context: Context): List<String> =
        WifiStaSsid.uniqueSsids(configuredNetworks(context).map { it.second })

    suspend fun setRadioEnabled(context: Context, enabled: Boolean): AutomationActionResult {
        val app = context.applicationContext
        val wifi = wifiManager(app)
            ?: return AutomationActionResult.failure(ruEn("Wi-Fi недоступен на этом устройстве", "Wi-Fi is unavailable on this device"))
        start(app)
        _toggling.value = true
        try {
            if (isRadioEnabled(wifi) == enabled) {
                return AutomationActionResult.ok(if (enabled) ruEn("Wi-Fi уже включён", "Wi-Fi is already on") else ruEn("Wi-Fi уже выключен", "Wi-Fi is already off"))
            }

            var softApStopped = false
            var accepted = setWifiEnabledCompat(wifi, enabled)
            if (!accepted && isWifiApEnabledCompat(wifi)) {
                Log.i(TAG, "setWifiEnabled($enabled) rejected; stopping SoftAP and retrying")
                softApStopped = stopSoftApCompat(app, wifi)
                if (softApStopped) {
                    delay(SOFT_AP_SETTLE_MS)
                    accepted = setWifiEnabledCompat(wifi, enabled)
                }
            }
            if (!accepted) {
                // Some HUs honour WIFI_ON when WRITE_SECURE_SETTINGS is granted.
                if (writeWifiOnSetting(app, enabled)) {
                    Log.i(TAG, "wrote Settings.Global.WIFI_ON=${if (enabled) 1 else 0}; retry setWifiEnabled")
                    setWifiEnabledCompat(wifi, enabled)
                    accepted = true // wait for radio state even if the API still returns false
                }
            }

            if (!accepted) {
                return AutomationActionResult.failure(
                    WifiStaToggleDiagnostics.failureMessage(
                        airplane = isAirplaneModeOn(app),
                        softApEnabled = isWifiApEnabledCompat(wifi),
                        sdkInt = Build.VERSION.SDK_INT,
                    ),
                )
            }

            val ok = waitUntil(RADIO_WAIT_MS) { isRadioEnabled(wifi) == enabled }
            wifiRef?.let { _snapshot.value = readSnapshot(it) }
            return if (ok) {
                val base = if (enabled) ruEn("Wi-Fi включён", "Wi-Fi on") else ruEn("Wi-Fi выключен", "Wi-Fi off")
                val suffix = if (softApStopped) ruEn(" (точка доступа ГУ выключена)", " (HU hotspot is off)") else ""
                AutomationActionResult.ok(base + suffix)
            } else {
                AutomationActionResult.failure(
                    ruEn("Таймаут переключения Wi-Fi", "Wi-Fi toggle timed out") +
                        if (isAirplaneModeOn(app)) ruEn(" (режим полёта)", " (airplane mode)") else "",
                )
            }
        } finally {
            _toggling.value = false
        }
    }

    suspend fun connectToSaved(context: Context, ssid: String): AutomationActionResult {
        val wanted = WifiStaSsid.normalize(ssid)
            ?: return AutomationActionResult.failure(ruEn("Выберите сохранённую сеть", "Choose a saved network"))
        val wifi = wifiManager(context)
            ?: return AutomationActionResult.failure(ruEn("Wi-Fi недоступен на этом устройстве", "Wi-Fi is unavailable on this device"))
        if (!isRadioEnabled(wifi)) {
            val enabled = setRadioEnabled(context, true)
            if (!enabled.success) return enabled
        }
        val already = readSnapshot(wifi)
        if (already.associated && WifiStaSsid.matches(already.ssid, wanted)) {
            return AutomationActionResult.ok(ruEn("Уже подключено к $wanted", "Already connected to $wanted"))
        }
        val netId = WifiStaSsid.findSavedNetworkId(configuredNetworks(context), wanted)
            ?: return AutomationActionResult.failure(ruEn("Сеть «$wanted» не сохранена на ГУ", "Network “$wanted” is not saved on the HU"))
        if (!enableNetworkCompat(wifi, netId) || !reconnectCompat(wifi)) {
            return AutomationActionResult.failure(ruEn("Не удалось запросить подключение к $wanted", "Could not request a connection to $wanted"))
        }
        val ok = waitUntil(ASSOCIATE_WAIT_MS) {
            val snap = readSnapshot(wifi)
            snap.associated && WifiStaSsid.matches(snap.ssid, wanted)
        }
        return if (ok) {
            AutomationActionResult.ok(ruEn("Подключено к $wanted", "Connected to $wanted"))
        } else {
            AutomationActionResult.failure(ruEn("Таймаут подключения к $wanted", "Connection to $wanted timed out"))
        }
    }

    fun disconnectCurrent(context: Context): AutomationActionResult {
        val wifi = wifiManager(context)
            ?: return AutomationActionResult.failure(ruEn("Wi-Fi недоступен на этом устройстве", "Wi-Fi is unavailable on this device"))
        if (!isRadioEnabled(wifi)) {
            return AutomationActionResult.ok(ruEn("Wi-Fi выключен", "Wi-Fi off"))
        }
        val snap = readSnapshot(wifi)
        if (!snap.associated) {
            return AutomationActionResult.ok(ruEn("Уже нет подключения к точке доступа", "Already disconnected from the hotspot"))
        }
        val netId = currentNetworkId(wifi)
        // disconnect() alone lets the stack immediately rejoin the same saved network.
        if (netId >= 0) {
            disableNetworkCompat(wifi, netId)
        }
        disconnectCompat(wifi)
        return AutomationActionResult.ok(ruEn("Отключено от точки доступа", "Disconnected from the hotspot"))
    }

    private fun radioOffSnapshot(): WifiStaSnapshot =
        WifiStaSnapshot(radioEnabled = false, associated = false, ssid = null)

    private fun unavailableSnapshot(radioEnabled: Boolean = false): WifiStaSnapshot =
        WifiStaSnapshot(
            radioEnabled = radioEnabled,
            associated = false,
            ssid = null,
            radioAvailable = false,
            connectionAvailable = false,
            ssidAvailable = false,
        )

    private fun connectionUnavailableSnapshot(): WifiStaSnapshot =
        WifiStaSnapshot(
            radioEnabled = true,
            associated = false,
            ssid = null,
            radioAvailable = true,
            connectionAvailable = false,
            ssidAvailable = false,
        )

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    internal fun readSnapshot(wifi: WifiManager): WifiStaSnapshot {
        val enabled = isRadioEnabledOrNull(wifi) ?: return unavailableSnapshot()
        if (!enabled) return radioOffSnapshot()
        val info = runCatching {
            connectionInfoReaderForTests?.invoke(wifi) ?: wifi.connectionInfo
        }.getOrElse {
            return connectionUnavailableSnapshot()
        }
        val rawSsid = info?.ssid
        val ssid = WifiStaSsid.normalize(rawSsid)
        val completed = info?.supplicantState == SupplicantState.COMPLETED
        val associated = WifiStaSsid.isAssociated(
            radioEnabled = true,
            supplicantCompleted = completed,
        )
        val rssi = info?.rssi ?: -127
        val level = runCatching {
            @Suppress("DEPRECATION")
            WifiManager.calculateSignalLevel(rssi, SIGNAL_LEVELS)
        }.getOrDefault(0)
        val hiddenSsid = associated && ssid == null
        return WifiStaSnapshot(
            radioEnabled = true,
            associated = associated,
            ssid = ssid.takeIf { associated },
            signalLevel = if (associated) WifiStaSsid.clampSignalLevel(level) else 0,
            ssidAvailable = !hiddenSsid,
        )
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun configuredNetworks(context: Context): List<Pair<Int, String?>> {
        val wifi = wifiManager(context) ?: return emptyList()
        val configs = runCatching { wifi.configuredNetworks }.getOrNull().orEmpty()
        return configs.map { config -> config.networkId to config.SSID }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun currentNetworkId(wifi: WifiManager): Int =
        runCatching { wifi.connectionInfo?.networkId ?: -1 }.getOrDefault(-1)

    private fun wifiManager(context: Context): WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @Suppress("DEPRECATION")
    private fun isRadioEnabled(wifi: WifiManager): Boolean =
        isRadioEnabledOrNull(wifi) ?: false

    @Suppress("DEPRECATION")
    private fun isRadioEnabledOrNull(wifi: WifiManager): Boolean? =
        runCatching {
            radioEnabledReaderForTests?.invoke(wifi) ?: wifi.isWifiEnabled
        }.getOrNull()

    private fun isAirplaneModeOn(context: Context): Boolean =
        runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0,
            ) != 0
        }.getOrDefault(false)

    private fun hasWriteSecureSettings(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS,
        ) == PackageManager.PERMISSION_GRANTED

    private fun writeWifiOnSetting(context: Context, enabled: Boolean): Boolean {
        if (!hasWriteSecureSettings(context)) return false
        return runCatching {
            Settings.Global.putInt(
                context.contentResolver,
                Settings.Global.WIFI_ON,
                if (enabled) 1 else 0,
            )
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun setWifiEnabledCompat(wifi: WifiManager, enabled: Boolean): Boolean {
        return runCatching { wifi.setWifiEnabled(enabled) }
            .onFailure { e -> Log.w(TAG, "setWifiEnabled($enabled) threw", e) }
            .getOrDefault(false)
            .also { ok ->
                if (!ok) Log.w(TAG, "setWifiEnabled($enabled) returned false")
            }
    }

    @Suppress("DEPRECATION")
    private fun isWifiApEnabledCompat(wifi: WifiManager): Boolean {
        return runCatching {
            val method = wifi.javaClass.getMethod("isWifiApEnabled")
            method.invoke(wifi) as? Boolean ?: false
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun stopSoftApCompat(context: Context, wifi: WifiManager): Boolean {
        val viaWifiManager = runCatching {
            val method = wifi.javaClass.getMethod(
                "setWifiApEnabled",
                WifiConfiguration::class.java,
                Boolean::class.javaPrimitiveType,
            )
            method.invoke(wifi, null, false) as? Boolean ?: false
        }.onFailure { e -> Log.w(TAG, "setWifiApEnabled(false) failed", e) }
            .getOrDefault(false)
        if (viaWifiManager) return true

        // ConnectivityManager.stopTethering is @SystemApi on recent SDKs — call via reflection.
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching {
            val tetherWifi = ConnectivityManager::class.java.getField("TETHERING_WIFI").getInt(null)
            val stop = ConnectivityManager::class.java.getMethod("stopTethering", Int::class.javaPrimitiveType)
            stop.invoke(cm, tetherWifi)
            true
        }.onFailure { e -> Log.w(TAG, "stopTethering(WIFI) failed", e) }
            .getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun enableNetworkCompat(wifi: WifiManager, netId: Int): Boolean =
        runCatching { wifi.enableNetwork(netId, true) }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun disableNetworkCompat(wifi: WifiManager, netId: Int): Boolean =
        runCatching { wifi.disableNetwork(netId) }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun reconnectCompat(wifi: WifiManager): Boolean =
        runCatching { wifi.reconnect() }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun disconnectCompat(wifi: WifiManager): Boolean =
        runCatching { wifi.disconnect() }.getOrDefault(false)

    private suspend fun waitUntil(timeoutMs: Long, predicate: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return true
            delay(POLL_MS)
        }
        return predicate()
    }
}
