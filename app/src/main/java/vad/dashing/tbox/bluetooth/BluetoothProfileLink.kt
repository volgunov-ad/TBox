package vad.dashing.tbox.bluetooth

/**
 * Phone connect/disconnect success is the Headset Client / A2DP Sink profile
 * state, not the raw ACL. Monitor's own RFCOMM link can keep [BluetoothDevice.isConnected]
 * true after calls and music are down, and ACL can rise while HFP is still connecting.
 */
object BluetoothProfileLink {
    const val STATE_DISCONNECTED = 0
    const val STATE_CONNECTING = 1
    const val STATE_CONNECTED = 2
    const val STATE_DISCONNECTING = 3

    fun headsetConnected(headsetState: Int): Boolean = headsetState == STATE_CONNECTED

    fun profilesDown(headsetState: Int, a2dpState: Int): Boolean =
        headsetState != STATE_CONNECTED &&
            headsetState != STATE_CONNECTING &&
            headsetState != STATE_DISCONNECTING &&
            a2dpState != STATE_CONNECTED &&
            a2dpState != STATE_CONNECTING &&
            a2dpState != STATE_DISCONNECTING
}
