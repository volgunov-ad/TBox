package vad.dashing.tbox.automation

/**
 * STA SSID helpers for automations. Android quotes SSIDs (`"home"`);
 * [NONE] is the published state when the radio is off or there is no association.
 */
object WifiStaSsid {
    const val NONE = "none"
    private const val UNKNOWN = "<unknown ssid>"

    fun normalize(raw: String?): String? {
        var value = raw?.trim().orEmpty()
        if (value.length >= 2 && value.startsWith('"') && value.endsWith('"')) {
            value = value.substring(1, value.length - 1).trim()
        }
        if (value.isEmpty()) return null
        if (value.equals(UNKNOWN, ignoreCase = true)) return null
        if (value.equals(NONE, ignoreCase = true)) return null
        return value
    }

    fun matches(left: String?, right: String?): Boolean {
        val a = normalize(left) ?: return false
        val b = normalize(right) ?: return false
        return a.equals(b, ignoreCase = true)
    }

    fun findSavedNetworkId(networks: List<Pair<Int, String?>>, wanted: String): Int? {
        val target = normalize(wanted) ?: return null
        return networks.firstOrNull { entry ->
            entry.first >= 0 && matches(entry.second, target)
        }?.first
    }

    fun uniqueSsids(networks: List<String?>): List<String> =
        networks.mapNotNull(::normalize).distinctBy { it.lowercase() }

    /**
     * Association is supplicant COMPLETED. A live networkId is not enough:
     * Android 9 assigns it as soon as connecting starts. Hidden SSIDs still
     * count as associated once the supplicant is COMPLETED.
     */
    fun isAssociated(
        radioEnabled: Boolean,
        supplicantCompleted: Boolean,
    ): Boolean {
        if (!radioEnabled) return false
        return supplicantCompleted
    }

    fun clampSignalLevel(level: Int): Int = level.coerceIn(0, 4)
}

data class WifiStaSnapshot(
    val radioEnabled: Boolean,
    val associated: Boolean,
    val ssid: String?,
    val signalLevel: Int = 0,
    /**
     * False when Wi-Fi manager is missing or a radio/connection read failed.
     * Radio off stays available: that is an explicit off/`none` state.
     * Widgets still read [radioEnabled] / [associated]; automations treat unavailable as no value.
     */
    val available: Boolean = true,
) {
    fun radioState(): String = if (radioEnabled) "on" else "off"

    fun associatedState(): String = if (associated) "on" else "off"

    fun ssidState(): String = ssid ?: WifiStaSsid.NONE

    fun tileIconLevel(): Int? = when {
        !radioEnabled -> null
        !associated -> null
        else -> WifiStaSsid.clampSignalLevel(signalLevel)
    }
}
