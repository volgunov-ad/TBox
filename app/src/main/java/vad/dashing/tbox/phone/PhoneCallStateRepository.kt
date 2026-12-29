package vad.dashing.tbox.phone

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import vad.dashing.tbox.ruEn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import vad.dashing.tbox.BLUETOOTH_PROFILE_HEADSET_CLIENT
import vad.dashing.tbox.hasAnswerPhoneCallsPermission
import vad.dashing.tbox.hasBluetoothConnectPermission
import vad.dashing.tbox.normalizeDialPhoneNumber
import vad.dashing.tbox.readAdapterHfpProfileConnected
import vad.dashing.tbox.resolveHfpClientConnected
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Observes HFP Client call state from the app process via reflection on
 * `BluetoothHeadsetClient` / `BluetoothHeadsetClientCall` (system APIs) and
 * best-effort Telecom answer/hangup.
 *
 * Capability flags ([PhoneCallSnapshot.answerSupported] / [PhoneCallSnapshot.hangupSupported])
 * are true only when the reflected methods resolve; runtime success is still not guaranteed
 * without default-dialer / privileged rights — callers must treat failures as real.
 */
object PhoneCallStateRepository {
    private const val TAG = "PhoneCallState"

    private val started = AtomicBoolean(false)
    private val _snapshot = MutableStateFlow(PhoneCallSnapshot())
    val snapshot: StateFlow<PhoneCallSnapshot> = _snapshot.asStateFlow()

    val hfpConnected = snapshot.map { it.hfpConnected }.distinctUntilChanged()
    val callState = snapshot.map { it.callState }.distinctUntilChanged()
    val callDirection = snapshot.map { it.direction }.distinctUntilChanged()
    val callNumber = snapshot.map { it.number }.distinctUntilChanged()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var headsetClientProxy: Any? = null

    @Volatile
    private var answerViaHeadsetClient: Boolean = false

    @Volatile
    private var hangupViaHeadsetClient: Boolean = false

    @Volatile
    private var answerViaTelecom: Boolean = false

    @Volatile
    private var hangupViaTelecom: Boolean = false

    /**
     * Last seen HEADSET_CLIENT profile connection from
     * `BluetoothHeadsetClient.ACTION_CONNECTION_STATE_CHANGED` (`EXTRA_STATE`).
     * Null until the first such broadcast; not updated from adapter ACL broadcasts.
     */
    @Volatile
    private var lastHeadsetClientBroadcastConnected: Boolean? = null

    private var callChangedReceiver: BroadcastReceiver? = null
    private var connectionReceiver: BroadcastReceiver? = null

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile != BLUETOOTH_PROFILE_HEADSET_CLIENT || proxy == null) return
            headsetClientProxy = proxy
            probeCapabilities()
            refreshFromProxy()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BLUETOOTH_PROFILE_HEADSET_CLIENT) return
            headsetClientProxy = null
            lastHeadsetClientBroadcastConnected = false
            publish {
                it.copy(
                    hfpConnected = computeHfpConnected(connectedDevices = 0),
                    callState = if (it.observerActive) PhoneCallState.IDLE else PhoneCallState.UNKNOWN,
                    direction = PhoneCallDirection.NONE,
                    answerSupported = answerCapability(),
                    hangupSupported = hangupCapability(),
                )
            }
        }
    }

    /** Devices currently reported by the bound `BluetoothHeadsetClient` proxy (0 if unbound). */
    fun connectedHeadsetClientDeviceCount(): Int =
        runCatching {
            (headsetClientProxy as? BluetoothProfile)?.connectedDevices?.size ?: 0
        }.getOrDefault(0)

    /** Addresses of the connected HFP devices for in-memory comparison only; empty if unbound. */
    fun connectedHeadsetClientKey(): String =
        runCatching {
            (headsetClientProxy as? BluetoothProfile)?.connectedDevices
                ?.map { it.address }
                ?.sorted()
                ?.joinToString(",")
        }.getOrNull().orEmpty()

    /**
     * Last HEADSET_CLIENT connection broadcast: `true` / `false` / `null` if never seen.
     * Used by [vad.dashing.tbox.isHfpClientConnected] when adapter profile state is stale.
     */
    fun lastHeadsetClientConnectionBroadcast(): Boolean? = lastHeadsetClientBroadcastConnected

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        appContext = context.applicationContext
        probeCapabilities()
        publish {
            it.copy(
                hfpConnected = computeHfpConnected(),
                callState = PhoneCallState.UNKNOWN,
                answerSupported = answerCapability(),
                hangupSupported = hangupCapability(),
                observerActive = false,
            )
        }
        bindHeadsetClient()
        registerReceivers()
        refreshFromProxy()
    }

    fun stop() {
        if (!started.get()) return
        val ctx = appContext
        callChangedReceiver?.let { receiver ->
            runCatching { ctx?.unregisterReceiver(receiver) }
        }
        connectionReceiver?.let { receiver ->
            runCatching { ctx?.unregisterReceiver(receiver) }
        }
        callChangedReceiver = null
        connectionReceiver = null
        val adapter = runCatching { BluetoothAdapter.getDefaultAdapter() }.getOrNull()
        val proxy = headsetClientProxy as? BluetoothProfile
        if (adapter != null && proxy != null) {
            runCatching { adapter.closeProfileProxy(BLUETOOTH_PROFILE_HEADSET_CLIENT, proxy) }
        }
        headsetClientProxy = null
        lastHeadsetClientBroadcastConnected = null
        started.set(false)
        publish {
            PhoneCallSnapshot(
                answerSupported = answerCapability(),
                hangupSupported = hangupCapability(),
            )
        }
    }

    fun answerIncomingCall(): PhoneCallControlResult {
        if (!answerCapability()) {
            return PhoneCallControlResult.Failure(
                ruEn(
                    "Ответ на звонок недоступен на этой прошивке / без привилегий",
                    "Answering is unavailable on this firmware / without privileges",
                ),
            )
        }
        val snap = _snapshot.value
        if (snap.callState != PhoneCallState.INCOMING) {
            return PhoneCallControlResult.Failure(
                ruEn("Нет входящего звонка", "No incoming call"),
            )
        }
        if (answerViaHeadsetClient && invokeHeadsetClientAnswer()) {
            return PhoneCallControlResult.Success
        }
        if (answerViaTelecom && invokeTelecom("acceptRingingCall")) {
            return PhoneCallControlResult.Success
        }
        return controlFailure(ruEn("Не удалось ответить на звонок", "Couldn't answer the call"))
    }

    fun hangupCall(): PhoneCallControlResult {
        if (!hangupCapability()) {
            return PhoneCallControlResult.Failure(
                ruEn(
                    "Сброс звонка недоступен на этой прошивке / без привилегий",
                    "Ending the call is unavailable on this firmware / without privileges",
                ),
            )
        }
        val snap = _snapshot.value
        hangupImmediateFailureMessage(snap.callState)?.let {
            return PhoneCallControlResult.Failure(it)
        }
        val unknown = snap.callState == PhoneCallState.UNKNOWN
        // UNKNOWN: still try hangup — Telecom endCall is safe with no call (S10).
        if (hangupViaHeadsetClient && invokeHeadsetClientHangup(snap.callState)) {
            return PhoneCallControlResult.Success
        }
        if (hangupViaTelecom && invokeTelecom("endCall")) {
            return PhoneCallControlResult.Success
        }
        return controlFailure(
            if (unknown) HANGUP_STATE_UNKNOWN_MESSAGE
            else ruEn("Не удалось сбросить звонок", "Couldn't end the call"),
        )
    }

    private fun controlFailure(message: String): PhoneCallControlResult.Failure {
        val ctx = appContext
        val hint = if (ctx != null && !hasAnswerPhoneCallsPermission(ctx)) {
            ruEn(
                ": нет разрешения на управление звонками (ANSWER_PHONE_CALLS)",
                ": no permission to control calls (ANSWER_PHONE_CALLS)",
            )
        } else {
            ""
        }
        return PhoneCallControlResult.Failure(message + hint)
    }

    private fun answerCapability(): Boolean = answerViaHeadsetClient || answerViaTelecom

    private fun hangupCapability(): Boolean = hangupViaHeadsetClient || hangupViaTelecom

    private fun probeCapabilities() {
        val clientClass = runCatching {
            Class.forName("android.bluetooth.BluetoothHeadsetClient")
        }.getOrNull()
        if (clientClass != null) {
            answerViaHeadsetClient = runCatching {
                clientClass.getMethod(
                    "acceptCall",
                    BluetoothDevice::class.java,
                    Int::class.javaPrimitiveType,
                )
                true
            }.getOrDefault(false) || runCatching {
                clientClass.getMethod("acceptCall", BluetoothDevice::class.java)
                true
            }.getOrDefault(false)

            hangupViaHeadsetClient = runCatching {
                clientClass.getMethod("terminateCall", BluetoothDevice::class.java, Int::class.javaPrimitiveType)
                true
            }.getOrDefault(false) || runCatching {
                clientClass.getMethod(
                    "terminateCall",
                    BluetoothDevice::class.java,
                    Class.forName(HeadsetClientCommands.HEADSET_CLIENT_CALL_CLASS),
                )
                true
            }.getOrDefault(false) || runCatching {
                clientClass.getMethod("rejectCall", BluetoothDevice::class.java)
                true
            }.getOrDefault(false)
        }

        val telecomClass = TelecomManager::class.java
        answerViaTelecom = runCatching {
            telecomClass.getMethod("acceptRingingCall")
            true
        }.getOrDefault(false)
        hangupViaTelecom = runCatching {
            telecomClass.getMethod("endCall")
            true
        }.getOrDefault(false)
    }

    private fun bindHeadsetClient() {
        val ctx = appContext ?: return
        if (!hasBluetoothConnectPermission(ctx)) {
            Log.i(TAG, "BLUETOOTH_CONNECT missing; HFP observer deferred")
            return
        }
        val adapter = runCatching { BluetoothAdapter.getDefaultAdapter() }.getOrNull() ?: return
        runCatching {
            adapter.getProfileProxy(ctx, profileListener, BLUETOOTH_PROFILE_HEADSET_CLIENT)
        }.onFailure { error ->
            Log.w(TAG, "getProfileProxy(HEADSET_CLIENT) failed: ${error.message}")
        }
    }

    private fun registerReceivers() {
        val ctx = appContext ?: return
        val callAction = headsetClientAction("ACTION_CALL_CHANGED")
            ?: "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED"
        val connAction = headsetClientAction("ACTION_CONNECTION_STATE_CHANGED")
            ?: "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED"

        callChangedReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refreshFromProxy(intent)
            }
        }
        connectionReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                applyConnectionBroadcast(intent)
                publish {
                    it.copy(
                        hfpConnected = computeHfpConnected(),
                        answerSupported = answerCapability(),
                        hangupSupported = hangupCapability(),
                    )
                }
                refreshFromProxy()
            }
        }
        val callFilter = IntentFilter(callAction)
        val connFilter = IntentFilter(connAction)
        // Adapter ACL still refreshes proxy/profile state; only HEADSET_CLIENT extras update
        // lastHeadsetClientBroadcastConnected (ACL connected ≠ HFP).
        connFilter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(callChangedReceiver, callFilter, Context.RECEIVER_NOT_EXPORTED)
                ctx.registerReceiver(connectionReceiver, connFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(callChangedReceiver, callFilter)
                @Suppress("DEPRECATION")
                ctx.registerReceiver(connectionReceiver, connFilter)
            }
        }.onFailure { error ->
            Log.w(TAG, "registerReceiver failed: ${error.message}")
        }
    }

    private fun headsetClientAction(fieldName: String): String? =
        runCatching {
            Class.forName("android.bluetooth.BluetoothHeadsetClient")
                .getField(fieldName)
                .get(null) as? String
        }.getOrNull()

    private fun refreshFromProxy(intent: Intent? = null) {
        val proxy = headsetClientProxy
        val deviceCount = connectedHeadsetClientDeviceCount()
        // Proxy with devices is live HFP even when adapter getProfileConnectionState is stale.
        if (deviceCount > 0) {
            lastHeadsetClientBroadcastConnected = true
        }
        val hfp = computeHfpConnected(connectedDevices = deviceCount)
        // null: no proxy, or getCurrentCalls is hidden / refused — an empty list would claim «idle».
        val calls = proxy?.let(::readCurrentCalls)
        if (calls == null) {
            val proxyLost = proxy == null
            publish {
                it.copy(
                    hfpConnected = hfp,
                    callState = if (proxyLost && it.observerActive) PhoneCallState.IDLE else PhoneCallState.UNKNOWN,
                    direction = if (proxyLost && it.observerActive) PhoneCallDirection.NONE else it.direction,
                    answerSupported = answerCapability(),
                    hangupSupported = hangupCapability(),
                    observerActive = false,
                )
            }
            // Still try to parse EXTRA_CALL from the broadcast without a readable proxy.
            intent?.let { applyCallExtra(it, hfpConnected = hfp, observerActive = false) }
            return
        }

        if (calls.isEmpty()) {
            val fromIntent = intent?.let { parseCallExtra(it) }
            if (fromIntent != null) {
                applyParsedCall(fromIntent, hfpConnected = hfp, observerActive = true)
            } else {
                publish {
                    it.copy(
                        hfpConnected = hfp,
                        callState = PhoneCallState.IDLE,
                        direction = PhoneCallDirection.NONE,
                        number = it.number, // keep last number
                        answerSupported = answerCapability(),
                        hangupSupported = hangupCapability(),
                        observerActive = true,
                    )
                }
            }
            return
        }

        // Prefer INCOMING > ACTIVE > DIALING/ALERTING > HELD > first.
        val preferred = pickPreferredCall(calls) ?: return
        applyParsedCall(preferred, hfpConnected = hfp, observerActive = true)
    }

    /**
     * Record HEADSET_CLIENT connection extras. Adapter ACL
     * [BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED] is ignored here (bonded/ACL ≠ HFP).
     */
    private fun applyConnectionBroadcast(intent: Intent?) {
        if (intent == null) return
        val action = intent.action.orEmpty()
        val headsetClientAction = headsetClientAction("ACTION_CONNECTION_STATE_CHANGED")
            ?: "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED"
        if (action != headsetClientAction) return
        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, Int.MIN_VALUE)
        if (state == Int.MIN_VALUE) return
        lastHeadsetClientBroadcastConnected = state == BluetoothProfile.STATE_CONNECTED
    }

    private fun computeHfpConnected(
        connectedDevices: Int = connectedHeadsetClientDeviceCount(),
    ): Boolean =
        resolveHfpClientConnected(
            adapterProfileConnected = readAdapterHfpProfileConnected(),
            headsetClientConnectedDevices = connectedDevices,
            connectionBroadcastConnected = lastHeadsetClientBroadcastConnected,
        )

    /** Test-only: inject observed call snapshot (indicator / tap-to-hangup UI tests). */
    internal fun replaceSnapshotForTest(snapshot: PhoneCallSnapshot) {
        _snapshot.value = snapshot
    }

    /** Test-only: seed HEADSET_CLIENT connection broadcast cache for HFP gate tests. */
    internal fun setHeadsetClientBroadcastConnectedForTest(connected: Boolean?) {
        lastHeadsetClientBroadcastConnected = connected
    }

    private fun applyCallExtra(intent: Intent, hfpConnected: Boolean, observerActive: Boolean) {
        val parsed = parseCallExtra(intent) ?: return
        applyParsedCall(parsed, hfpConnected = hfpConnected, observerActive = observerActive)
    }

    private fun applyParsedCall(
        parsed: ParsedCall,
        hfpConnected: Boolean,
        observerActive: Boolean,
    ) {
        val number = normalizeDialPhoneNumber(parsed.number).ifBlank { parsed.number.trim() }
        publish {
            it.copy(
                hfpConnected = hfpConnected,
                callState = parsed.state,
                direction = parsed.direction,
                number = nextObservedCallNumber(it.callState, it.number, parsed.state, number),
                answerSupported = answerCapability(),
                hangupSupported = hangupCapability(),
                observerActive = observerActive,
            )
        }
    }

    private data class ParsedCall(
        val state: PhoneCallState,
        val direction: PhoneCallDirection,
        val number: String,
        val rawCall: Any? = null,
        val device: BluetoothDevice? = null,
    )

    private fun pickPreferredCall(calls: List<ParsedCall>): ParsedCall? {
        fun rank(state: PhoneCallState): Int = when (state) {
            PhoneCallState.INCOMING -> 5
            PhoneCallState.ACTIVE -> 4
            PhoneCallState.DIALING -> 3
            PhoneCallState.HELD -> 2
            PhoneCallState.IDLE -> 1
            PhoneCallState.UNKNOWN -> 0
        }
        return calls.maxByOrNull { rank(it.state) }
    }

    /** `null` when no connected device's calls could be read (hidden API, binder error). */
    private fun readCurrentCalls(proxy: Any): List<ParsedCall>? {
        val devices = runCatching {
            @Suppress("UNCHECKED_CAST")
            (proxy as BluetoothProfile).connectedDevices as? List<BluetoothDevice>
        }.getOrNull() ?: return null
        if (devices.isEmpty()) return emptyList()
        val getCurrentCalls = runCatching {
            proxy.javaClass.getMethod("getCurrentCalls", BluetoothDevice::class.java)
        }.getOrNull() ?: return null

        var readable = false
        val results = ArrayList<ParsedCall>()
        for (device in devices) {
            val rawCalls = runCatching {
                getCurrentCalls.invoke(proxy, device) as? List<*>
            }.getOrNull() ?: continue
            readable = true
            for (raw in rawCalls) {
                if (raw == null) continue
                results += parseCallObject(raw, device)
            }
        }
        return if (readable) results else null
    }

    private fun parseCallExtra(intent: Intent): ParsedCall? {
        val extraKeys = listOf(
            "android.bluetooth.headsetclient.extra.CALL",
            runCatching {
                Class.forName("android.bluetooth.BluetoothHeadsetClient")
                    .getField("EXTRA_CALL").get(null) as? String
            }.getOrNull(),
        ).filterNotNull().distinct()
        for (key in extraKeys) {
            @Suppress("DEPRECATION")
            val raw = intent.extras?.get(key) ?: continue
            return parseCallObject(raw, device = null)
        }
        return null
    }

    private fun parseCallObject(raw: Any, device: BluetoothDevice?): ParsedCall {
        val stateInt = runCatching {
            raw.javaClass.getMethod("getState").invoke(raw) as? Int
        }.getOrNull()
        val number = runCatching {
            raw.javaClass.getMethod("getNumber").invoke(raw) as? String
        }.getOrNull().orEmpty()
        val outgoing = runCatching {
            raw.javaClass.getMethod("isOutgoing").invoke(raw) as? Boolean
        }.getOrNull()

        // BluetoothHeadsetClientCall states (AOSP):
        // 0 ACTIVE, 1 HELD, 2 DIALING, 3 ALERTING, 4 INCOMING, 5 WAITING, 6 HELD_BY_RESPONSE_AND_HOLD, 7 TERMINATED
        val state = when (stateInt) {
            0 -> PhoneCallState.ACTIVE
            1, 6 -> PhoneCallState.HELD
            2, 3 -> PhoneCallState.DIALING
            4, 5 -> PhoneCallState.INCOMING
            7 -> PhoneCallState.IDLE
            else -> PhoneCallState.UNKNOWN
        }
        val direction = when {
            state == PhoneCallState.IDLE -> PhoneCallDirection.NONE
            outgoing == true -> PhoneCallDirection.OUTGOING
            outgoing == false || state == PhoneCallState.INCOMING -> PhoneCallDirection.INCOMING
            else -> PhoneCallDirection.NONE
        }
        return ParsedCall(
            state = state,
            direction = direction,
            number = number,
            rawCall = raw,
            device = device,
        )
    }

    private fun invokeHeadsetClientAnswer(): Boolean {
        val proxy = headsetClientProxy ?: return false
        val calls = readCurrentCalls(proxy).orEmpty()
        val device = calls.firstOrNull { it.state == PhoneCallState.INCOMING }?.device
            ?: firstConnectedDevice(proxy)
            ?: return false
        return HeadsetClientCommands.accept(proxy, device)
    }

    private fun invokeHeadsetClientHangup(observedState: PhoneCallState): Boolean {
        val proxy = headsetClientProxy ?: return false
        val target = pickPreferredCall(readCurrentCalls(proxy).orEmpty())
        val device = target?.device ?: firstConnectedDevice(proxy) ?: return false
        val ringing = (target?.state ?: observedState) == PhoneCallState.INCOMING
        return HeadsetClientCommands.hangup(proxy, device, target?.rawCall, ringing)
    }

    /** `acceptRingingCall` (void) / `endCall` (boolean); a missing method or SecurityException is a failure. */
    private fun invokeTelecom(method: String): Boolean {
        val tm = appContext?.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return false
        return invokeStackCommand(tm, method, emptyArray()) == true
    }

    private fun firstConnectedDevice(proxy: Any): BluetoothDevice? =
        runCatching {
            (proxy as BluetoothProfile).connectedDevices.firstOrNull()
        }.getOrNull()

    private fun publish(transform: (PhoneCallSnapshot) -> PhoneCallSnapshot) {
        _snapshot.update(transform)
    }
}
