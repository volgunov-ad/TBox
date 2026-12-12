package vad.dashing.store.disk

import org.json.JSONArray
import org.json.JSONObject

data class AppReleaseInfo(
    val versionCode: Long,
    val versionName: String,
    val flavor: String,
    val apkFileName: String,
    val sha256: String,
    val apkSizeBytes: Long? = null,
    val minSupportedVersionCode: Long = 0L,
    val publishedAt: String = "",
)

data class AppReleaseManifest(
    val schemaVersion: Int,
    val releases: List<AppReleaseInfo>,
) {
    /** Flavors that are language builds (`ru` / `en`), lowercased unique order. */
    fun languageFlavors(): List<String> =
        releases
            .map { it.flavor.lowercase() }
            .filter { it == "ru" || it == "en" }
            .distinct()

    fun hasLanguageChoice(): Boolean = languageFlavors().size >= 2

    /**
     * Prefers [preferredFlavor] (`ru`/`en`), then the other language, then the first
     * release. Legacy `default`/`all` entries are treated as `ru` at parse time.
     */
    fun preferredRelease(preferredFlavor: String? = null): AppReleaseInfo? {
        if (releases.isEmpty()) return null
        val preferred = preferredFlavor?.lowercase()?.takeIf { it == "ru" || it == "en" }
        if (preferred != null) {
            releases.firstOrNull { it.flavor.equals(preferred, ignoreCase = true) }
                ?.let { return it }
            val other = if (preferred == "ru") "en" else "ru"
            releases.firstOrNull { it.flavor.equals(other, ignoreCase = true) }
                ?.let { return it }
        }
        releases.firstOrNull { it.flavor.equals("ru", ignoreCase = true) }?.let { return it }
        releases.firstOrNull { it.flavor.equals("en", ignoreCase = true) }?.let { return it }
        return releases.first()
    }

    companion object {
        fun normalizeFlavor(raw: String?): String {
            val value = raw?.trim().orEmpty()
            return when {
                value.equals("en", ignoreCase = true) -> "en"
                value.equals("ru", ignoreCase = true) -> "ru"
                // Legacy single-APK entries and blank → ru.
                value.isBlank() ||
                    value.equals("default", ignoreCase = true) ||
                    value.equals("all", ignoreCase = true) -> "ru"
                else -> value.lowercase()
            }
        }

        fun parse(json: String): AppReleaseManifest {
            val root = JSONObject(json)
            val schemaVersion = root.optInt("schemaVersion", 1)
            val releasesArray = root.optJSONArray("releases") ?: JSONArray()
            val releases = buildList {
                for (index in 0 until releasesArray.length()) {
                    val item = releasesArray.optJSONObject(index) ?: continue
                    val versionCode = item.optLong("versionCode", -1L)
                    val versionName = item.optString("versionName")
                    val flavor = normalizeFlavor(item.optString("flavor"))
                    val apkFileName = item.optString("apkFileName")
                    val sha256 = item.optString("sha256").lowercase()
                    val apkSizeBytes = item.optLong("apkSizeBytes", -1L).takeIf { it > 0L }
                    if (versionCode < 0L || versionName.isBlank() ||
                        apkFileName.isBlank() || sha256.isBlank()
                    ) {
                        continue
                    }
                    add(
                        AppReleaseInfo(
                            versionCode = versionCode,
                            versionName = versionName,
                            flavor = flavor,
                            apkFileName = apkFileName,
                            sha256 = sha256,
                            apkSizeBytes = apkSizeBytes,
                            minSupportedVersionCode = item.optLong("minSupportedVersionCode", 0L),
                            publishedAt = item.optString("publishedAt"),
                        ),
                    )
                }
            }
            return AppReleaseManifest(schemaVersion = schemaVersion, releases = releases)
        }
    }
}

fun isReleaseNewer(remoteVersionCode: Long, currentVersionCode: Long): Boolean =
    remoteVersionCode > currentVersionCode
