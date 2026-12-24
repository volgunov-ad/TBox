package vad.dashing.tbox.bluetooth

/**
 * Pure merge of Bluetooth connection hints. Adapter profile state can be stale
 * on the HU stacks, so a live HFP snapshot is a fallback for "something is connected".
 */
object BluetoothRadioLogic {
    fun mergeConnected(
        radioEnabled: Boolean,
        bondedConnected: List<BluetoothBondedDevice>,
        aclConnected: List<BluetoothBondedDevice>,
        hfpConnected: Boolean,
        hfpDevice: BluetoothBondedDevice?,
    ): List<BluetoothBondedDevice> {
        if (!radioEnabled) return emptyList()
        val byAddress = LinkedHashMap<String, BluetoothBondedDevice>()
        fun add(device: BluetoothBondedDevice) {
            val address = BluetoothDeviceAddress.normalize(device.address) ?: return
            val existing = byAddress[address]
            val name = device.name.ifBlank { existing?.name.orEmpty() }.ifBlank { address }
            byAddress[address] = BluetoothBondedDevice(address, name)
        }
        bondedConnected.forEach(::add)
        aclConnected.forEach(::add)
        if (hfpConnected && hfpDevice != null) add(hfpDevice)
        return byAddress.values.toList()
    }

    fun tileVisual(snapshot: BluetoothRadioSnapshot): BluetoothTileVisual = when {
        !snapshot.enabled -> BluetoothTileVisual.OFF
        snapshot.connected.isEmpty() -> BluetoothTileVisual.ON
        else -> BluetoothTileVisual.CONNECTED
    }
}

enum class BluetoothTileVisual { OFF, ON, CONNECTED }

enum class WifiTileVisual { OFF, ON, CONNECTED }

object WifiRadioLogic {
    fun tileVisual(radioEnabled: Boolean, associated: Boolean): WifiTileVisual = when {
        !radioEnabled -> WifiTileVisual.OFF
        !associated -> WifiTileVisual.ON
        else -> WifiTileVisual.CONNECTED
    }
}
