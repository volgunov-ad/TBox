package vad.dashing.tbox.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import vad.dashing.tbox.BLUETOOTH_PROFILE_HEADSET_CLIENT
import vad.dashing.tbox.automation.AutomationActionResult
import vad.dashing.tbox.obd.Elm327BluetoothPower
import vad.dashing.tbox.obd.ObdRepository
import vad.dashing.tbox.phone.PhoneCallStateRepository
import vad.dashing.tbox.phoneble.PhoneDirectRepository
import vad.dashing.tbox.ruEn

/**
 * Shared Bluetooth radio state and connect/disconnect for tiles and automations.
 *
 * Connect uses hidden [BluetoothHeadsetClient] methods confirmed on A9 and A10
 * when the phone was actually connected. A `true` return is not success: the
 * controller waits until the link state actually changes. Disconnect also calls
 * A2DP Sink `disconnect` because the probe used both.
 */
object BluetoothController {
    private const val TAG = "BluetoothController"
    private const val RADIO_WAIT_MS = 12_000L
    const val LINK_WAIT_MS = 15_000L
    private const val POLL_MS = 200L
    private const val PROFILE_A2DP_SINK = 11

    private val started = AtomicBoolean(false)
    private val commandMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _snapshot = MutableStateFlow(
        BluetoothRadioSnapshot(
            enabled = false,
            connected = emptyList(),
            radioAvailable = false,
            devicesAvailable = false,
        ),
    )
    val snapshot: StateFlow<BluetoothRadioSnapshot> = _snapshot.asStateFlow()

    private val _toggling = MutableStateFlow(false)
    val toggling: StateFlow<Boolean> = _toggling.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var headsetClientProxy: Any? = null

    @Volatile
    private var a2dpSinkProxy: Any? = null

    @Volatile
    private var headsetClientAttached = false

    @Volatile
    private var a2dpSinkAttached = false

    private val aclConnected = LinkedHashMap<String, BluetoothBondedDevice>()

    @Volatile
    var elm327Address: () -> String = { "" }

    @Volatile
    var elm327Enabled: () -> Boolean = { true }

    @Volatile
    var elm327Start: (String) -> Unit = {}

    @Volatile
    var elm327Stop: () -> Unit = {}

    @VisibleForTesting
    @Volatile
    internal var radioEnabledReaderForTests: ((BluetoothAdapter) -> Boolean)? = null

    @VisibleForTesting
    @Volatile
    internal var bondedDevicesReaderForTests: ((BluetoothAdapter) -> Set<BluetoothDevice>?)? = null

    @VisibleForTesting
    @Volatile
    internal var deviceConnectedReaderForTests: ((BluetoothDevice) -> Boolean?)? = null

    @VisibleForTesting
    internal fun resetForTests() {
        started.set(false)
        appContext = null
        radioEnabledReaderForTests = null
        bondedDevicesReaderForTests = null
        deviceConnectedReaderForTests = null
        aclConnected.clear()
        _snapshot.value = BluetoothRadioSnapshot(
            enabled = false,
            connected = emptyList(),
            radioAvailable = false,
            devicesAvailable = false,
        )
        _toggling.value = false
    }

    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!started.compareAndSet(false, true)) {
            refresh()
            return
        }
        registerReceivers(app)
        bindProfiles(app)
        refresh()
        scope.launch {
            PhoneCallStateRepository.hfpConnected.collect { refresh() }
        }
        scope.launch {
            ObdRepository.connected.collect { refresh() }
        }
    }

    fun bondedDevices(): List<BluetoothBondedDevice> {
        val adapter = adapterOrNull() ?: return emptyList()
        return bondedOf(adapter)
    }

    fun bondedLabel(address: String?): String {
        val wanted = BluetoothDeviceAddress.normalize(address) ?: return address.orEmpty()
        val bonded = bondedDevices().firstOrNull { BluetoothDeviceAddress.matches(it.address, wanted) }
        return bonded?.name?.ifBlank { wanted } ?: wanted
    }

    suspend fun setEnabled(context: Context, enabled: Boolean): AutomationActionResult {
        start(context)
        return commandMutex.withLock {
            _toggling.value = true
            try {
                setEnabledLocked(context, enabled)
            } finally {
                _toggling.value = false
                refresh()
            }
        }
    }

    suspend fun toggle(context: Context): AutomationActionResult {
        val enabled = snapshot.value.enabled
        return setEnabled(context, !enabled)
    }

    suspend fun connect(context: Context, address: String): AutomationActionResult {
        start(context)
        return commandMutex.withLock {
            _toggling.value = true
            try {
                connectLocked(context, address)
            } finally {
                _toggling.value = false
                refresh()
            }
        }
    }

    suspend fun disconnect(context: Context, address: String): AutomationActionResult {
        start(context)
        return commandMutex.withLock {
            _toggling.value = true
            try {
                disconnectLocked(context, address)
            } finally {
                _toggling.value = false
                refresh()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun setEnabledLocked(context: Context, enabled: Boolean): AutomationActionResult {
        val adapter = adapterOrNull()
            ?: return AutomationActionResult.failure(ruEn("Bluetooth недоступен на этом устройстве", "Bluetooth is unavailable on this device"))
        if (!Elm327BluetoothPower.canToggleBluetooth(context)) {
            return AutomationActionResult.failure(ruEn("Нет разрешения на Bluetooth", "Bluetooth permission is missing"))
        }
        val targetState = if (enabled) BluetoothAdapter.STATE_ON else BluetoothAdapter.STATE_OFF
        if (adapter.state == targetState) {
            return AutomationActionResult.ok(
                if (enabled) ruEn("Bluetooth уже включён", "Bluetooth is already on")
                else ruEn("Bluetooth уже выключен", "Bluetooth is already off"),
            )
        }
        val accepted = withContext(Dispatchers.Main) {
            if (enabled) runCatching { adapter.enable() }.getOrDefault(false)
            else runCatching { adapter.disable() }.getOrDefault(false)
        }
        val ok = waitUntil(RADIO_WAIT_MS) { adapter.state == targetState }
        return if (ok) {
            AutomationActionResult.ok(
                if (enabled) ruEn("Bluetooth включён", "Bluetooth on")
                else ruEn("Bluetooth выключен", "Bluetooth off"),
            )
        } else {
            AutomationActionResult.failure(
                ruEn("Таймаут переключения Bluetooth", "Bluetooth toggle timed out") +
                    if (!accepted) ruEn(" (стек отклонил команду)", " (the stack rejected the command)") else "",
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectLocked(context: Context, rawAddress: String): AutomationActionResult {
        val address = BluetoothDeviceAddress.normalize(rawAddress)
            ?: return AutomationActionResult.failure(ruEn("Выберите сопряжённое устройство", "Choose a paired device"))
        val adapter = adapterOrNull()
            ?: return AutomationActionResult.failure(ruEn("Bluetooth недоступен на этом устройстве", "Bluetooth is unavailable on this device"))
        if (!adapter.isEnabled) {
            return AutomationActionResult.failure(
                ruEn("Bluetooth выключен. Сначала включите радио отдельным действием.", "Bluetooth is off. Turn the radio on with a separate action first."),
            )
        }
        val device = bondedDevice(adapter, address)
            ?: return AutomationActionResult.failure(
                ruEn("Устройство $address больше не сопряжено", "Device $address is no longer paired"),
            )
        refresh()
        if (isSelectedElm327(address)) {
            if (!elm327Enabled()) {
                return AutomationActionResult.failure(
                    ruEn("ELM327 выключен в настройках", "ELM327 is disabled in settings"),
                )
            }
            if (isElm327Linked(address)) {
                return AutomationActionResult.ok(ruEn("Уже подключено: ${labelOf(device)}", "Already connected: ${labelOf(device)}"))
            }
            elm327Start(address)
            val ok = waitUntil(LINK_WAIT_MS) { ObdRepository.connected.value }
            refresh()
            return if (ok) {
                AutomationActionResult.ok(ruEn("ELM327 подключён", "ELM327 connected"))
            } else {
                AutomationActionResult.failure(ruEn("Таймаут подключения ELM327", "ELM327 connection timed out"))
            }
        }
        val proxy = headsetClientProxy
            ?: return AutomationActionResult.failure(
                ruEn("Профиль Headset Client недоступен", "Headset Client profile is unavailable"),
            )
        if (BluetoothProfileLink.headsetConnected(profileState(proxy, BLUETOOTH_PROFILE_HEADSET_CLIENT, headsetClientAttached, device))) {
            return AutomationActionResult.ok(ruEn("Уже подключено: ${labelOf(device)}", "Already connected: ${labelOf(device)}"))
        }
        invokeDeviceMethod(proxy, "connect", device)
        val ok = waitUntil(LINK_WAIT_MS) {
            refresh()
            BluetoothProfileLink.headsetConnected(
                profileState(proxy, BLUETOOTH_PROFILE_HEADSET_CLIENT, headsetClientAttached, device),
            )
        }
        return if (ok) {
            AutomationActionResult.ok(ruEn("Подключено: ${labelOf(device)}", "Connected: ${labelOf(device)}"))
        } else {
            AutomationActionResult.failure(
                ruEn("Таймаут подключения ${labelOf(device)}", "Connection to ${labelOf(device)} timed out"),
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun disconnectLocked(context: Context, rawAddress: String): AutomationActionResult {
        val address = BluetoothDeviceAddress.normalize(rawAddress)
            ?: return AutomationActionResult.failure(ruEn("Выберите сопряжённое устройство", "Choose a paired device"))
        val adapter = adapterOrNull()
            ?: return AutomationActionResult.failure(ruEn("Bluetooth недоступен на этом устройстве", "Bluetooth is unavailable on this device"))
        val device = bondedDevice(adapter, address)
            ?: return AutomationActionResult.failure(
                ruEn("Устройство $address больше не сопряжено", "Device $address is no longer paired"),
            )
        refresh()
        if (isSelectedElm327(address)) {
            if (!isElm327Linked(address)) {
                return AutomationActionResult.ok(ruEn("Уже отключено: ${labelOf(device)}", "Already disconnected: ${labelOf(device)}"))
            }
            elm327Stop()
            val ok = waitUntil(LINK_WAIT_MS) { !ObdRepository.connected.value }
            refresh()
            return if (ok) {
                AutomationActionResult.ok(ruEn("ELM327 отключён", "ELM327 disconnected"))
            } else {
                AutomationActionResult.failure(ruEn("Таймаут отключения ELM327", "ELM327 disconnect timed out"))
            }
        }
        val profilesReady = waitUntil(LINK_WAIT_MS) { phoneProfilesKnown(device) }
        if (!profilesReady) {
            return AutomationActionResult.failure(
                ruEn(
                    "Состояние Bluetooth-профилей неизвестно: служба профиля недоступна",
                    "Bluetooth profile state is unknown: the profile service is unavailable",
                ),
            )
        }
        refresh()
        if (disconnectSettled(device)) {
            return AutomationActionResult.ok(ruEn("Уже отключено: ${labelOf(device)}", "Already disconnected: ${labelOf(device)}"))
        }
        headsetClientProxy?.let { invokeDeviceMethod(it, "disconnect", device) }
        a2dpSinkProxy?.let { invokeDeviceMethod(it, "disconnect", device) }
        val ok = waitUntil(LINK_WAIT_MS) {
            refresh()
            disconnectSettled(device)
        }
        return if (ok) {
            AutomationActionResult.ok(ruEn("Отключено: ${labelOf(device)}", "Disconnected: ${labelOf(device)}"))
        } else if (nonMonitorLinkRemains(device)) {
            AutomationActionResult.failure(
                ruEn("Связь с ${labelOf(device)} осталась", "Link to ${labelOf(device)} remains"),
            )
        } else {
            AutomationActionResult.failure(
                ruEn("Таймаут отключения ${labelOf(device)}", "Disconnect of ${labelOf(device)} timed out"),
            )
        }
    }

    private fun disconnectSettled(device: BluetoothDevice): Boolean =
        BluetoothProfileLink.disconnectSettled(
            headsetState = profileState(
                headsetClientProxy,
                BLUETOOTH_PROFILE_HEADSET_CLIENT,
                headsetClientAttached,
                device,
            ),
            a2dpState = profileState(a2dpSinkProxy, PROFILE_A2DP_SINK, a2dpSinkAttached, device),
            linkRemains = linkRemains(device),
            monitorDirectLinkOnly = monitorDirectLinkOnly(device),
        )

    @SuppressLint("MissingPermission")
    private fun linkRemains(device: BluetoothDevice): Boolean {
        val address = BluetoothDeviceAddress.normalize(device.address) ?: return isDeviceConnected(device)
        if (isDeviceConnected(device)) return true
        if (aclConnected.keys.any { BluetoothDeviceAddress.matches(it, address) }) return true
        if (_snapshot.value.connected.any { BluetoothDeviceAddress.matches(it.address, address) }) return true
        return headsetConnectedDevices().any { BluetoothDeviceAddress.matches(it.address, address) }
    }

    private fun monitorDirectLinkOnly(device: BluetoothDevice): Boolean {
        val address = BluetoothDeviceAddress.normalize(device.address) ?: return false
        return PhoneDirectRepository.server?.isLinkedTo(address) == true
    }

    private fun nonMonitorLinkRemains(device: BluetoothDevice): Boolean =
        linkRemains(device) && !monitorDirectLinkOnly(device)

    private fun isSelectedElm327(address: String): Boolean =
        BluetoothDeviceAddress.matches(elm327Address(), address)

    private fun isElm327Linked(address: String): Boolean =
        isSelectedElm327(address) && ObdRepository.connected.value

    @SuppressLint("MissingPermission")
    @Synchronized
    fun refresh() {
        val adapter = adapterOrNull()
        if (adapter == null) {
            aclConnected.clear()
            _snapshot.value = unavailableSnapshot()
            return
        }
        val enabled = runCatching {
            radioEnabledReaderForTests?.invoke(adapter) ?: adapter.isEnabled
        }.getOrElse {
            aclConnected.clear()
            _snapshot.value = unavailableSnapshot()
            return
        }
        if (!enabled) {
            aclConnected.clear()
            _snapshot.value = BluetoothRadioSnapshot(enabled = false, connected = emptyList())
            return
        }
        val bondedRead = bondedOfOrNull(adapter)
        val bonded = bondedRead.orEmpty()
        var listReadFailed = bondedRead == null
        val bondedConnected = ArrayList<BluetoothBondedDevice>(bonded.size)
        for (device in bonded) {
            val raw = runCatching { adapter.getRemoteDevice(device.address) }.getOrNull()
            if (raw == null) {
                listReadFailed = true
                continue
            }
            val connected = isDeviceConnectedOrNull(raw)
            if (connected == null) {
                listReadFailed = true
                continue
            }
            if (connected) bondedConnected += device
        }
        val headsetRead = headsetConnectedDevicesOrNull()
        if (headsetRead == null) listReadFailed = true
        val headsetConnected = headsetRead.orEmpty()
        val hfp = PhoneCallStateRepository.snapshot.value.hfpConnected
        val hfpDevice = headsetConnected.firstOrNull()
            ?: bondedConnected.firstOrNull()
        val merged = BluetoothRadioLogic.mergeConnected(
            radioEnabled = true,
            bondedConnected = bondedConnected,
            aclConnected = aclConnected.values.toList(),
            hfpConnected = hfp,
            hfpDevice = hfpDevice,
        ).toMutableList()
        val elm = BluetoothDeviceAddress.normalize(elm327Address())
        if (elm != null && ObdRepository.connected.value && merged.none { BluetoothDeviceAddress.matches(it.address, elm) }) {
            val name = bonded.firstOrNull { BluetoothDeviceAddress.matches(it.address, elm) }?.name ?: elm
            merged += BluetoothBondedDevice(elm, name)
        }
        _snapshot.value = BluetoothRadioSnapshot(
            enabled = true,
            connected = merged,
            radioAvailable = true,
            devicesAvailable = !listReadFailed,
        )
    }

    private fun unavailableSnapshot(enabled: Boolean = false): BluetoothRadioSnapshot =
        BluetoothRadioSnapshot(
            enabled = enabled,
            connected = emptyList(),
            radioAvailable = false,
            devicesAvailable = false,
        )

    @SuppressLint("MissingPermission")
    private fun bondedOf(adapter: BluetoothAdapter): List<BluetoothBondedDevice> =
        bondedOfOrNull(adapter).orEmpty()

    @SuppressLint("MissingPermission")
    private fun bondedOfOrNull(adapter: BluetoothAdapter): List<BluetoothBondedDevice>? {
        val bonded = runCatching {
            bondedDevicesReaderForTests?.invoke(adapter) ?: adapter.bondedDevices
        }.getOrNull() ?: return null
        return bonded.mapNotNull { device ->
            val address = BluetoothDeviceAddress.normalize(device.address) ?: return@mapNotNull null
            val name = runCatching { device.name }.getOrNull().orEmpty().ifBlank { address }
            BluetoothBondedDevice(address, name)
        }
    }

    @SuppressLint("MissingPermission")
    private fun bondedDevice(adapter: BluetoothAdapter, address: String): BluetoothDevice? {
        val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        return bonded.firstOrNull { BluetoothDeviceAddress.matches(it.address, address) }
    }

    private fun isDeviceConnected(device: BluetoothDevice): Boolean =
        isDeviceConnectedOrNull(device) ?: false

    private fun isDeviceConnectedOrNull(device: BluetoothDevice): Boolean? {
        deviceConnectedReaderForTests?.let { reader ->
            return runCatching { reader(device) }.getOrNull()
        }
        return runCatching {
            device.javaClass.getMethod("isConnected").invoke(device) as? Boolean
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun headsetConnectedDevices(): List<BluetoothBondedDevice> =
        headsetConnectedDevicesOrNull().orEmpty()

    @SuppressLint("MissingPermission")
    private fun headsetConnectedDevicesOrNull(): List<BluetoothBondedDevice>? {
        val proxy = headsetClientProxy as? BluetoothProfile ?: return emptyList()
        val devices = runCatching { proxy.connectedDevices }.getOrNull() ?: return null
        return devices.mapNotNull { device ->
            val address = BluetoothDeviceAddress.normalize(device.address) ?: return@mapNotNull null
            val name = runCatching { device.name }.getOrNull().orEmpty().ifBlank { address }
            BluetoothBondedDevice(address, name)
        }
    }

    private fun invokeDeviceMethod(proxy: Any, name: String, device: BluetoothDevice): Boolean? =
        runCatching {
            val method = proxy.javaClass.getMethod(name, BluetoothDevice::class.java)
            val result = method.invoke(proxy, device)
            if (method.returnType == Void.TYPE) true else result == true
        }.onFailure { e -> Log.w(TAG, "$name failed", e) }
            .getOrNull()

    private fun bindProfiles(context: Context) {
        val adapter = adapterOrNull() ?: return
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                when (profile) {
                    BLUETOOTH_PROFILE_HEADSET_CLIENT -> {
                        headsetClientProxy = proxy
                        headsetClientAttached = proxy != null
                    }
                    PROFILE_A2DP_SINK -> {
                        a2dpSinkProxy = proxy
                        a2dpSinkAttached = proxy != null
                    }
                }
                refresh()
            }

            override fun onServiceDisconnected(profile: Int) {
                when (profile) {
                    BLUETOOTH_PROFILE_HEADSET_CLIENT -> {
                        headsetClientProxy = null
                        headsetClientAttached = false
                    }
                    PROFILE_A2DP_SINK -> {
                        a2dpSinkProxy = null
                        a2dpSinkAttached = false
                    }
                }
                refresh()
            }
        }
        runCatching { adapter.getProfileProxy(context, listener, BLUETOOTH_PROFILE_HEADSET_CLIENT) }
        runCatching { adapter.getProfileProxy(context, listener, PROFILE_A2DP_SINK) }
    }

    private fun registerReceivers(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                @Suppress("DEPRECATION")
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                when (action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> rememberAcl(device, connected = true)
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> rememberAcl(device, connected = false)
                }
                refresh()
            }
        }
        val filter = IntentFilter().apply {
            BluetoothReceiverPolicy.ACTIONS.forEach(::addAction)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            // Bluetooth process sends these protected broadcasts; NOT_EXPORTED can drop them on API 28.
            BluetoothReceiverPolicy.REGISTER_FLAGS,
        )
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun rememberAcl(device: BluetoothDevice?, connected: Boolean) {
        val address = BluetoothDeviceAddress.normalize(device?.address) ?: return
        if (connected) {
            val name = runCatching { device?.name }.getOrNull().orEmpty().ifBlank { address }
            aclConnected[address] = BluetoothBondedDevice(address, name)
        } else {
            aclConnected.remove(address)
        }
    }

    private fun adapterOrNull(): BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()

    @SuppressLint("MissingPermission")
    private fun labelOf(device: BluetoothDevice): String {
        val address = BluetoothDeviceAddress.normalize(device.address) ?: device.address
        return runCatching { device.name }.getOrNull().orEmpty().ifBlank { address }
    }

    @SuppressLint("MissingPermission")
    private fun profileState(
        proxy: Any?,
        profile: Int,
        listenerAttached: Boolean,
        device: BluetoothDevice,
    ): Int {
        if (proxy == null || !listenerAttached) return BluetoothProfileLink.STATE_UNKNOWN
        val raw = runCatching {
            val method = proxy.javaClass.getMethod("getConnectionState", BluetoothDevice::class.java)
            method.invoke(proxy, device) as? Int
        }.getOrNull()
        val connectedCount = (proxy as? BluetoothProfile)?.let { bound ->
            runCatching { bound.connectedDevices.size }.getOrNull()
        }
        val adapterState = runCatching {
            adapterOrNull()?.getProfileConnectionState(profile)
        }.getOrNull()
        return BluetoothProfileLink.confirmedProfileState(
            rawState = raw,
            connectedDeviceCount = connectedCount,
            adapterProfileState = adapterState,
            serviceListenerAttached = listenerAttached,
        )
    }

    private fun phoneProfilesKnown(device: BluetoothDevice): Boolean =
        BluetoothProfileLink.profilesKnown(
            headsetState = profileState(
                headsetClientProxy,
                BLUETOOTH_PROFILE_HEADSET_CLIENT,
                headsetClientAttached,
                device,
            ),
            a2dpState = profileState(a2dpSinkProxy, PROFILE_A2DP_SINK, a2dpSinkAttached, device),
        )

    private suspend fun waitUntil(timeoutMs: Long, predicate: () -> Boolean): Boolean =
        BluetoothWait.until(
            timeoutMs = timeoutMs,
            pollMs = POLL_MS,
            nowMs = { SystemClock.elapsedRealtime() },
            delayMs = { delay(it) },
            predicate = predicate,
        )
}
