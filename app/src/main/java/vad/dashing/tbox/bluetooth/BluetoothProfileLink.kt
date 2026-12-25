package vad.dashing.tbox.bluetooth

/**
 * Phone connect/disconnect success is the Headset Client / A2DP Sink profile
 * state, not the raw ACL. Monitor's own RFCOMM link can keep [BluetoothDevice.isConnected]
 * true after calls and music are down, and ACL can rise while HFP is still connecting.
 *
 * [STATE_UNKNOWN] means the profile proxy is unbound, the call failed, or the
 * returned value is not a real [android.bluetooth.BluetoothProfile] state.
 * Unknown is not disconnected.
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
     * Disconnect success, including a repeat call, is both phone profiles
     * known and down. ACL or [android.bluetooth.BluetoothDevice.isConnected]
     * may stay up because of Monitor's RFCOMM link; that listing is not a
     * failed disconnect and must not change the result of a repeat.
     */
    fun disconnectSettled(headsetState: Int, a2dpState: Int): Boolean =
        profilesDown(headsetState, a2dpState)

    fun alreadyDisconnected(headsetState: Int, a2dpState: Int): Boolean =
        disconnectSettled(headsetState, a2dpState)
}
