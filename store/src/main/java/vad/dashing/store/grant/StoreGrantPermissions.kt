package vad.dashing.store.grant

import org.json.JSONArray
import org.json.JSONObject

data class StoreGrantPermission(
    val kind: String,
    val name: String,
) {
    val isAppOps: Boolean get() = kind == StoreGrantPermissions.KIND_APPOPS
}

/**
 * Catalog field [grantPermissions]: only the prepared list, never a dump of the
 * installed manifest. Commands are `pm grant` or `appops set … allow`.
 */
object StoreGrantPermissions {
    const val KIND_PM = "pm"
    const val KIND_APPOPS = "appops"

    private val PACKAGE_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    private val PERMISSION_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    private val APPOPS_RE = Regex("^[A-Z][A-Z0-9_]*$")

    private val APPOPS_BY_PERMISSION = mapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to "SYSTEM_ALERT_WINDOW",
        "android.permission.WRITE_SETTINGS" to "WRITE_SETTINGS",
        "android.permission.PACKAGE_USAGE_STATS" to "GET_USAGE_STATS",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "REQUEST_INSTALL_PACKAGES",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "MANAGE_EXTERNAL_STORAGE",
    )

    private val NOT_ADB_GRANTABLE = setOf(
        "android.permission.BLUETOOTH_PRIVILEGED",
        "android.permission.INSTALL_PACKAGES",
        "android.permission.DELETE_PACKAGES",
        // GET_APP_OPS_STATS stays denied: only a root script is documented, not
        // `adb shell pm grant` without root.
        "android.permission.GET_APP_OPS_STATS",
        "android.permission.DUMP",
        "android.permission.STATUS_BAR",
        "android.permission.WRITE_MEDIA_STORAGE",
        "android.permission.INTERACT_ACROSS_USERS",
        "android.permission.INTERACT_ACROSS_USERS_FULL",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
    )

    fun parse(raw: Any?): List<StoreGrantPermission> {
        val items: List<Any?> = when (raw) {
            is JSONArray -> buildList {
                for (i in 0 until raw.length()) add(raw.opt(i))
            }
            is Iterable<*> -> raw.toList()
            is String -> raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            else -> return emptyList()
        }
        val seen = mutableSetOf<Pair<String, String>>()
        return buildList {
            for (item in items) {
                val parsed = normalize(item) ?: continue
                val key = parsed.kind to parsed.name
                if (!seen.add(key)) continue
                add(parsed)
            }
        }
    }

    fun grantable(
        entries: List<StoreGrantPermission>,
        sdkInt: Int,
    ): List<StoreGrantPermission> =
        entries.mapNotNull { normalize(it) }.filter { availableOnSdk(it, sdkInt) }

    fun commands(
        packageName: String,
        entries: List<StoreGrantPermission>,
        sdkInt: Int,
    ): List<String> {
        if (!PACKAGE_RE.matches(packageName)) return emptyList()
        return grantable(entries, sdkInt).map { item ->
            if (item.isAppOps) {
                "appops set $packageName ${item.name} allow"
            } else {
                "pm grant $packageName ${item.name}"
            }
        }
    }

    fun shouldShowButton(
        isHeadUnit: Boolean,
        phoneDistribution: Boolean,
        installed: Boolean,
        grantPermissions: List<StoreGrantPermission>,
        adbQuietlyAvailable: Boolean,
        sdkInt: Int,
    ): Boolean {
        if (!isHeadUnit || phoneDistribution || !installed || !adbQuietlyAvailable) return false
        return grantable(grantPermissions, sdkInt).isNotEmpty()
    }

    /** Skip catalog items that do not exist on this API level. Not a grant failure. */
    internal fun availableOnSdk(item: StoreGrantPermission, sdkInt: Int): Boolean {
        val minSdk = MIN_SDK[item.name] ?: return true
        return sdkInt >= minSdk
    }

    private val MIN_SDK = mapOf(
        "android.permission.ACCESS_BACKGROUND_LOCATION" to 29,
        "android.permission.ACTIVITY_RECOGNITION" to 29,
        "android.permission.BLUETOOTH_CONNECT" to 31,
        "android.permission.BLUETOOTH_SCAN" to 31,
        "android.permission.BLUETOOTH_ADVERTISE" to 31,
        "android.permission.POST_NOTIFICATIONS" to 33,
        "android.permission.NEARBY_WIFI_DEVICES" to 33,
        "android.permission.READ_MEDIA_AUDIO" to 33,
        "android.permission.READ_MEDIA_VIDEO" to 33,
        "android.permission.READ_MEDIA_IMAGES" to 33,
        "android.permission.MANAGE_EXTERNAL_STORAGE" to 30,
        "MANAGE_EXTERNAL_STORAGE" to 30,
    )

    private fun normalize(raw: Any?): StoreGrantPermission? {
        when (raw) {
            is StoreGrantPermission -> return normalize(raw.kind, raw.name)
            is JSONObject -> {
                val kind = raw.optString("kind").ifBlank { raw.optString("op") }
                val name = raw.optString("name").ifBlank { raw.optString("permission") }
                return normalize(kind, name)
            }
            is String -> {
                val text = raw.trim()
                if (text.isEmpty()) return null
                val lower = text.lowercase()
                when {
                    lower.startsWith("pm:") -> return normalize(KIND_PM, text.substring(3).trim())
                    lower.startsWith("appops:") -> return normalize(KIND_APPOPS, text.substring(7).trim())
                    APPOPS_BY_PERMISSION.containsKey(text) ->
                        return StoreGrantPermission(KIND_APPOPS, APPOPS_BY_PERMISSION.getValue(text))
                    APPOPS_RE.matches(text) -> return normalize(KIND_APPOPS, text)
                    else -> return normalize(KIND_PM, text)
                }
            }
            else -> return null
        }
    }

    private fun normalize(kindRaw: String, nameRaw: String): StoreGrantPermission? {
        val name = nameRaw.trim()
        if (name.isEmpty() || name in NOT_ADB_GRANTABLE) return null
        APPOPS_BY_PERMISSION[name]?.let { return StoreGrantPermission(KIND_APPOPS, it) }
        val kind = kindRaw.trim().lowercase().ifBlank { KIND_PM }
        return when (kind) {
            KIND_APPOPS -> {
                val op = APPOPS_BY_PERMISSION[name] ?: name
                if (!APPOPS_RE.matches(op)) null else StoreGrantPermission(KIND_APPOPS, op)
            }
            KIND_PM, "grant" -> {
                if (!PERMISSION_RE.matches(name)) null else StoreGrantPermission(KIND_PM, name)
            }
            else -> null
        }
    }
}
