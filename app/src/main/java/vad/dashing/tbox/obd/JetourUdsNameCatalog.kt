package vad.dashing.tbox.obd

import android.content.Context
import vad.dashing.tbox.BuildConfig
import java.util.concurrent.atomic.AtomicReference

/**
 * Localized display names for Jetour UDS metrics ([JetourUdsPid.id]).
 *
 * Structure / decode stay in [ElmMetricCatalog.ASSET_JETOUR] (`NM` = English).
 * Each product flavor may overlay names from `assets/obd/jetour_uds_names_<flavor>.tsv`.
 * A flavor with no map entry (or a missing/empty file) keeps the English `NM` from JSON —
 * same idea as [ObdDtcCatalog] flavor assets.
 *
 * TSV columns: `uds:HDR:CMD` TAB display name. `#` comments and blank lines skipped.
 */
object JetourUdsNameCatalog {
    internal const val ASSET_RU = "obd/jetour_uds_names_ru.tsv"

    private val assetsByFlavor = mapOf(
        "ru" to ASSET_RU,
        // "en" → no overlay; English names come from JSON NM.
    )

    private val names = AtomicReference<Map<String, String>?>(null)

    fun isLoaded(): Boolean = names.get() != null

    fun size(): Int = names.get()?.size ?: 0

    /**
     * Asset path for [flavor], or null when that flavor uses JSON `NM` (English).
     */
    fun assetPathForFlavor(flavor: String = BuildConfig.FLAVOR): String? =
        assetsByFlavor[flavor.trim().lowercase()]

    fun ensureLoaded(context: Context) {
        if (names.get() != null) return
        synchronized(this) {
            if (names.get() != null) return
            val path = assetPathForFlavor()
            if (path == null) {
                names.set(emptyMap())
                return
            }
            val map = runCatching {
                context.applicationContext.assets.open(path)
                    .bufferedReader().use { parseTsv(it.lineSequence()) }
            }.getOrDefault(emptyMap())
            names.set(map)
        }
    }

    /** Overlay name for [udsId] (`uds:HDR:CMD`); null if no flavor override. */
    fun name(udsId: String): String? {
        val key = udsId.trim()
        if (key.isEmpty()) return null
        return names.get()?.get(key)
    }

    fun applyTo(pids: List<JetourUdsPid>): List<JetourUdsPid> {
        val overlay = names.get().orEmpty()
        if (overlay.isEmpty()) return pids
        return pids.map { pid ->
            val localized = overlay[pid.id] ?: return@map pid
            if (localized == pid.name) pid else pid.copy(name = localized)
        }
    }

    fun resetForTests() {
        names.set(null)
    }

    fun loadForTests(tsvLines: Sequence<String>) {
        names.set(parseTsv(tsvLines))
    }

    /** Mark as loaded with no overlays (English / empty flavor). */
    fun loadEmptyForTests() {
        names.set(emptyMap())
    }

    internal fun parseTsv(lines: Sequence<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>(128)
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val id = line.substring(0, tab).trim()
            val name = line.substring(tab + 1).trim()
            val normalized = normalizeUdsId(id) ?: continue
            if (name.isEmpty()) continue
            out.putIfAbsent(normalized, name)
        }
        return out
    }

    /** `uds:HDR:CMD` → canonical id; null if malformed. */
    internal fun normalizeUdsId(raw: String): String? {
        val id = raw.trim()
        if (!JetourUdsPid.isUdsId(id)) return null
        val rest = id.substring(JetourUdsPid.ID_PREFIX.length)
        val colon = rest.indexOf(':')
        if (colon <= 0 || colon == rest.lastIndex) return null
        return JetourUdsPid.idFor(rest.substring(0, colon), rest.substring(colon + 1))
    }
}
