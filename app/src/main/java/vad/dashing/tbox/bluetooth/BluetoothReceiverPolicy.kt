package vad.dashing.tbox.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.core.content.ContextCompat

/**
 * API 28 drops ACL and bond broadcasts when the receiver is NOT_EXPORTED,
 * because the Bluetooth process does not hold Monitor's signature permission.
 * These actions are protected broadcasts, so exporting the receiver is safe.
 */
object BluetoothReceiverPolicy {
    const val REGISTER_FLAGS: Int = ContextCompat.RECEIVER_EXPORTED

    val ACTIONS: List<String> = listOf(
        BluetoothAdapter.ACTION_STATE_CHANGED,
        BluetoothDevice.ACTION_ACL_CONNECTED,
        BluetoothDevice.ACTION_ACL_DISCONNECTED,
        BluetoothDevice.ACTION_BOND_STATE_CHANGED,
    )
}
