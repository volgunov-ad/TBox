package vad.dashing.tbox.bluetooth

/**
 * Phone disconnect success needs both Headset Client and A2DP Sink known down,
 * and either no Bluetooth link left or the only remaining link is Monitor's
 * own direct phone link to that same address.
 *
 * [STATE_UNKNOWN] means the profile proxy is unbound, its service is not
 * attached, the call failed, or the returned value is not a real
 * [android.bluetooth.BluetoothProfile] state. Unknown is not disconnected.
 * AOSP getConnectionState returns 0 when the proxy is not attached; that 0
 * must not be treated as disconnected.
 */
object BluetoothProfileLink {
    const val STATE_UNKNOWN = -1
    const val STATE_DISCONNECTED = 0
    const val STATE_CONNECTING = 1
    const val STATE_CONNECTED = 2
    const val STATE_DISCONNECTING = 3

    fun headsetConnected(headsetState: Int): Boolean = headsetState == STATE_CONNECTED

    fun isKnownState(state: Int): Boolean =
        state == STATE_DISCONNECTED ||
            state == STATE_CONNECTING ||
            state == STATE_CONNECTED ||
            state == STATE_DISCONNECTING

    fun profilesKnown(headsetState: Int, a2dpState: Int): Boolean =
        isKnownState(headsetState) && isKnownState(a2dpState)

    fun profilesDown(headsetState: Int, a2dpState: Int): Boolean =
        profilesKnown(headsetState, a2dpState) &&
            headsetState == STATE_DISCONNECTED &&
            a2dpState == STATE_DISCONNECTED

    /**
     * Same predicate for the first disconnect and a repeat.
     * A leftover non-Monitor link is not success, even when both profiles
     * report disconnected.
     */
    fun disconnectSettled(
        headsetState: Int,
        a2dpState: Int,
        linkRemains: Boolean,
        monitorDirectLinkOnly: Boolean,
    ): Boolean = profilesDown(headsetState, a2dpState) &&
        (!linkRemains || monitorDirectLinkOnly)

    fun alreadyDisconnected(
        headsetState: Int,
        a2dpState: Int,
        linkRemains: Boolean,
        monitorDirectLinkOnly: Boolean,
    ): Boolean = disconnectSettled(
        headsetState = headsetState,
        a2dpState = a2dpState,
        linkRemains = linkRemains,
        monitorDirectLinkOnly = monitorDirectLinkOnly,
    )

    /**
     * True when this proxy class has no service slot we can inspect, or the
     * slot is attached. False when the slot exists and is null.
     */
    fun profileServiceAttached(proxy: Any?): Boolean {
        if (proxy == null) return false
        val slot = serviceSlot(proxy) ?: return true
        return slot.attached
    }

    private data class ServiceSlot(val attached: Boolean)

    private fun serviceSlot(proxy: Any): ServiceSlot? {
        readService(proxy, "getService")?.let { return ServiceSlot(it.present) }
        fieldValue(proxy, "mService")?.let { return ServiceSlot(it.present) }
        val connector = fieldValue(proxy, "mProfileConnector") ?: return null
        if (!connector.present) return ServiceSlot(false)
        val service = connector.value ?: return ServiceSlot(false)
        readService(service, "getService")?.let { return ServiceSlot(it.present) }
        return ServiceSlot(true)
    }

    private fun readService(target: Any, method: String): FieldRead? {
        val found = runCatching { target.javaClass.getMethod(method) }.getOrNull() ?: return null
        return runCatching {
            val value = found.invoke(target)
            FieldRead(present = value != null, value = value)
        }.getOrDefault(FieldRead(present = false, value = null))
    }

    private data class FieldRead(val present: Boolean, val value: Any?)

    private fun fieldValue(target: Any, name: String): FieldRead? {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val field = runCatching { type!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                return runCatching {
                    field.isAccessible = true
                    val value = field.get(target)
                    FieldRead(present = value != null, value = value)
                }.getOrDefault(FieldRead(present = false, value = null))
            }
            type = type.superclass
        }
        return null
    }
}
