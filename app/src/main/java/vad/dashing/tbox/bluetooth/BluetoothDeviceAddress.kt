package vad.dashing.tbox.bluetooth

/**
 * Bonded Bluetooth device identity for tiles and automations.
 * Addresses are stored uppercase with colons.
 */
object BluetoothDeviceAddress {
    const val NONE = "none"
    private val MAC = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    fun normalize(raw: String?): String? {
        val value = raw?.trim()?.uppercase()?.replace('-', ':').orEmpty()
        if (value.isEmpty() || value.equals(NONE, ignoreCase = true)) return null
        return value.takeIf { MAC.matches(it) }
    }

    fun matches(left: String?, right: String?): Boolean {
        val a = normalize(left) ?: return false
        val b = normalize(right) ?: return false
        return a == b
    }
}

data class BluetoothBondedDevice(
    val address: String,
    val name: String,
)

data class BluetoothRadioSnapshot(
    val enabled: Boolean,
    val connected: List<BluetoothBondedDevice>,
    /**
     * False when the adapter is missing or a bonded/connected list read failed.
     * Radio off stays available: that is an explicit empty/`none` state.
     * Widgets still read [enabled] / [connected]; automations treat unavailable as no value.
     */
    val available: Boolean = true,
) {
    fun enabledState(): String = if (enabled) "on" else "off"

    fun connectedState(): String = if (enabled && connected.isNotEmpty()) "on" else "off"

    fun connectedAddressesState(): String {
        if (!enabled || connected.isEmpty()) return BluetoothDeviceAddress.NONE
        return connected.map { it.address }.distinct().sorted().joinToString(",")
    }

    fun isConnected(address: String?): Boolean {
        val wanted = BluetoothDeviceAddress.normalize(address) ?: return false
        return connected.any { BluetoothDeviceAddress.matches(it.address, wanted) }
    }
}

object BluetoothDeviceMatch {
    /**
     * `bluetooth_device`: expected address is present among currently connected devices.
     * `none` matches only when nothing is connected (or the radio is off).
     */
    fun stateMatches(actual: String, expected: String): Boolean {
        val wanted = expected.trim()
        val open = parseConnectedAddresses(actual) ?: return actual.trim().equals(wanted, ignoreCase = true)
        if (wanted.equals(BluetoothDeviceAddress.NONE, ignoreCase = true) || wanted.isEmpty()) {
            return open.isEmpty()
        }
        val address = BluetoothDeviceAddress.normalize(wanted) ?: return false
        return open.any { BluetoothDeviceAddress.matches(it, address) }
    }

    fun parseConnectedAddresses(raw: String): Set<String>? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.equals(BluetoothDeviceAddress.NONE, ignoreCase = true)) return emptySet()
        val parts = text.split(',')
        val addresses = parts.map { BluetoothDeviceAddress.normalize(it) }
        if (addresses.any { it == null }) return null
        return addresses.filterNotNull().toSet()
    }
}
