package vad.dashing.tbox.obd

import android.content.Context
import androidx.annotation.StringRes
import vad.dashing.tbox.R
import java.util.concurrent.atomic.AtomicReference

/**
 * Unified ELM metric id space for the OBD widget and automations:
 * - Mode 01 / ATRV: [ObdPid.id]
 * - Jetour UDS: [JetourUdsPid.id] (`uds:HDR:CMD`)
 */
sealed class ElmMetric {
    abstract val id: String
    abstract val displayNameFallback: String
    abstract val defaultAccuracy: Int
    abstract val isDiscrete: Boolean

    data class Mode01(val pid: ObdPid) : ElmMetric() {
        override val id: String get() = pid.id
        override val displayNameFallback: String get() = pid.id
        override val defaultAccuracy: Int get() = pid.defaultAccuracy
        override val isDiscrete: Boolean get() = false
        @get:StringRes val labelRes: Int get() = pid.labelRes
        @get:StringRes val unitRes: Int? get() = pid.unitRes
    }

    data class JetourUds(val pid: JetourUdsPid) : ElmMetric() {
        override val id: String get() = pid.id
        override val displayNameFallback: String get() = pid.name
        override val defaultAccuracy: Int
            get() = when {
                pid.fr != null -> 0
                (pid.dl ?: 1) >= 2 && (pid.mul != null || pid.div != null) -> 2
                else -> 1
            }
        override val isDiscrete: Boolean get() = pid.fr != null
        val unitRes: Int? get() = JetourUdsUnits.stringRes(pid.unitIndex)
    }
}

object ElmMetricCatalog {
    const val ASSET_JETOUR = "obd/jetour_dashing_pids.json"

    private val jetour = AtomicReference<List<JetourUdsPid>>(emptyList())
    private val byId = AtomicReference<Map<String, ElmMetric>>(emptyMap())

    fun ensureLoaded(context: Context) {
        if (byId.get().isNotEmpty() && jetour.get().isNotEmpty()) return
        synchronized(this) {
            if (byId.get().isNotEmpty() && jetour.get().isNotEmpty()) return
            JetourUdsNameCatalog.ensureLoaded(context)
            val text = context.applicationContext.assets.open(ASSET_JETOUR)
                .bufferedReader().use { it.readText() }
            val parsed = JetourUdsPidCodec.parseCatalogJson(text)
            loadParsed(JetourUdsNameCatalog.applyTo(parsed))
        }
    }

    fun loadForTests(json: String) {
        loadParsed(JetourUdsPidCodec.parseCatalogJson(json))
    }

    /**
     * Test helper: parse [json], then apply already-loaded [JetourUdsNameCatalog] overlays
     * (call [JetourUdsNameCatalog.loadForTests] / [JetourUdsNameCatalog.loadEmptyForTests] first).
     */
    fun loadForTestsWithNameOverlay(json: String) {
        val parsed = JetourUdsPidCodec.parseCatalogJson(json)
        loadParsed(JetourUdsNameCatalog.applyTo(parsed))
    }

    fun resetForTests() {
        jetour.set(emptyList())
        byId.set(emptyMap())
        JetourUdsNameCatalog.resetForTests()
    }

    private fun loadParsed(uds: List<JetourUdsPid>) {
        jetour.set(uds)
        val map = LinkedHashMap<String, ElmMetric>(ObdPid.entries.size + uds.size)
        ObdPid.entries.forEach { map[it.id] = ElmMetric.Mode01(it) }
        uds.forEach { map[it.id] = ElmMetric.JetourUds(it) }
        byId.set(map)
    }

    fun all(): List<ElmMetric> {
        val map = byId.get()
        if (map.isEmpty()) {
            // Mode 01 always available even before asset load.
            return ObdPid.entries.map { ElmMetric.Mode01(it) }
        }
        return map.values.toList()
    }

    fun jetourPids(): List<JetourUdsPid> = jetour.get()

    fun fromId(id: String): ElmMetric? {
        val key = id.trim()
        byId.get()[key]?.let { return it }
        ObdPid.fromId(key)?.let { return ElmMetric.Mode01(it) }
        return null
    }

    fun fromIdOrDefault(id: String): ElmMetric =
        fromId(id) ?: ElmMetric.Mode01(ObdPid.RPM)

    fun normalizeId(id: String): String {
        val key = id.trim()
        fromId(key)?.let { return it.id }
        // Keep Jetour ids intact before [ensureLoaded]; Mode 01 falls back to RPM.
        if (JetourUdsPid.isUdsId(key)) return key
        return ObdPid.normalizeId(key)
    }

    /**
     * Key for [ObdRepository] live values / freshness.
     *
     * Always [normalizeId] — never [fromIdOrDefault]: before Jetour assets load,
     * [fromIdOrDefault] maps unknown `uds:…` to RPM, so the widget would read
     * `values["rpm"]` while the poller writes under `uds:HDR:CMD`.
     */
    fun repositoryValueId(obdPidId: String): String = normalizeId(obdPidId)

    /**
     * Metric for widget title/units. Returns null for a Jetour `uds:…` id until
     * [ensureLoaded] has populated the catalog (do not fall back to RPM).
     */
    fun resolveForDisplay(obdPidId: String): ElmMetric? {
        val key = normalizeId(obdPidId)
        fromId(key)?.let { return it }
        if (JetourUdsPid.isUdsId(key)) return null
        return ElmMetric.Mode01(ObdPid.fromIdOrDefault(key))
    }
}

/** Unit index [JetourUdsPid.unitIndex] → string resource (docs §6.2). */
object JetourUdsUnits {
    fun stringRes(unitIndex: Int?): Int? = when (unitIndex) {
        1 -> R.string.unit_kmh
        3 -> R.string.unit_km
        5 -> R.string.unit_kpa
        6 -> R.string.unit_rpm
        7 -> R.string.unit_degree
        10 -> R.string.unit_volt
        12 -> R.string.unit_l_h
        13 -> R.string.unit_nm
        14 -> R.string.unit_percent
        15 -> R.string.unit_celsius
        43 -> R.string.unit_mps2
        44 -> R.string.unit_ms_time
        48 -> R.string.unit_bar
        69 -> R.string.unit_hpa
        else -> null
    }
}
