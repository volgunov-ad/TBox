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
 *
 * Attachment is not read from the hidden `mService` field. A disconnected
 * reading is trusted only when the profile listener is attached and the
 * public connected-device list or adapter profile state agrees.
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
     * Confirms a proxy reading without hidden fields.
     * A non-disconnected state means the service answered.
     * A disconnected reading is trusted when the listener is attached and
     * the connected-device list was read. An empty list is unknown only when
     * the adapter reports that profile connected. Adapter connecting is shared
     * with other devices and does not make this device unknown.
     */
    fun confirmedProfileState(
        rawState: Int?,
        connectedDeviceCount: Int?,
        adapterProfileState: Int?,
        serviceListenerAttached: Boolean,
    ): Int {
        if (!serviceListenerAttached) return STATE_UNKNOWN
        if (rawState == null || !isKnownState(rawState)) return STATE_UNKNOWN
        if (rawState != STATE_DISCONNECTED) return rawState
        if (connectedDeviceCount == null || adapterProfileState == null) return STATE_UNKNOWN
        if (connectedDeviceCount > 0) return STATE_DISCONNECTED
        return if (adapterProfileState == STATE_CONNECTED) {
            STATE_UNKNOWN
        } else {
            STATE_DISCONNECTED
        }
    }
}
