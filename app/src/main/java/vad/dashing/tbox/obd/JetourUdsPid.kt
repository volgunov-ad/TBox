package vad.dashing.tbox.obd

import org.json.JSONArray
import org.json.JSONObject

/**
 * One Jetour UDS ReadDataByIdentifier metric from `jetour_dashing_pids.json`.
 * [id] is stable for widgets/automations: `uds:<HDR>:<CMD>` (e.g. `uds:7E0:220108`).
 */
data class JetourUdsPid(
    val id: String,
    val hdr: String,
    val cmd: String,
    val name: String,
    val bcm: String,
    val acm: String,
    val mul: Double?,
    val div: Double?,
    val ofs: Double?,
    val dl: Int?,
    val fr: String?,
    val unitIndex: Int?,
) {
    fun bcmSteps(): List<String> = splitAtSteps(bcm)

    fun acmSteps(): List<String> = splitAtSteps(acm)

    /** Hex UDS request without spaces, e.g. `22D009` style from CMD `220108`. */
    fun udsRequestHex(): String = cmd.trim().uppercase()

    companion object {
        const val ID_PREFIX = "uds:"

        fun idFor(hdr: String, cmd: String): String =
            "$ID_PREFIX${hdr.trim().uppercase()}:${cmd.trim().uppercase()}"

        fun isUdsId(id: String): Boolean = id.trim().startsWith(ID_PREFIX, ignoreCase = true)

        private fun splitAtSteps(raw: String): List<String> =
            raw.split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
    }
}

object JetourUdsPidCodec {
    fun parseCatalogJson(text: String): List<JetourUdsPid> {
        val arr = JSONArray(text)
        val out = ArrayList<JetourUdsPid>(arr.length())
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pid = parseOne(obj) ?: continue
            if (!seen.add(pid.id)) continue
            out += pid
        }
        return out
    }

    fun parseOne(obj: JSONObject): JetourUdsPid? {
        val hdr = obj.optString("HDR", "").trim().uppercase()
        val cmd = obj.optString("CMD", "").trim().uppercase()
        val name = obj.optString("NM", "").trim()
        if (hdr.isEmpty() || cmd.isEmpty() || name.isEmpty()) return null
        if (cmd.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
        return JetourUdsPid(
            id = JetourUdsPid.idFor(hdr, cmd),
            hdr = hdr,
            cmd = cmd,
            name = name,
            bcm = obj.optString("BCM", "").trim(),
            acm = obj.optString("ACM", "").trim(),
            mul = obj.optDoubleOrNull("MUL"),
            div = obj.optDoubleOrNull("DIV"),
            ofs = obj.optDoubleOrNull("OFS"),
            dl = obj.optIntOrNull("DL"),
            fr = obj.optString("FR", "").trim().ifEmpty { null },
            unitIndex = obj.optIntOrNull("UN"),
        )
    }

    /**
     * Decode UDS payload bytes after SID+DID (`62 xxxx` stripped by caller → data only).
     * [data] is the DID payload (not including 62/DID).
     */
    fun decodeValue(pid: JetourUdsPid, data: List<Int>): Double? {
        if (data.isEmpty()) return null
        val width = (pid.dl ?: 1).coerceIn(1, 4)
        if (data.size < width) return null
        var raw = 0L
        for (i in 0 until width) {
            raw = (raw shl 8) or (data[i].toLong() and 0xFF)
        }
        val fr = pid.fr
        if (fr != null) {
            return evalFr(fr, raw.toDouble())
        }
        var value = raw.toDouble()
        val mul = pid.mul
        if (mul != null) value *= mul
        val div = pid.div
        if (div != null && div != 0.0) value /= div
        val ofs = pid.ofs
        if (ofs != null) value += ofs
        return value
    }

    /**
     * Supports catalog FR forms `if(A=N;X;A)` (semicolon-separated).
     * Unknown FR → treat as raw A.
     */
    internal fun evalFr(fr: String, a: Double): Double {
        val compact = fr.replace(" ", "")
        val m = Regex("""(?i)if\(A=([-+]?[0-9]+(?:\.[0-9]+)?);([-+]?[0-9]+(?:\.[0-9]+)?);A\)""")
            .matchEntire(compact)
        if (m != null) {
            val whenEq = m.groupValues[1].toDouble()
            val thenV = m.groupValues[2].toDouble()
            return if (a == whenEq) thenV else a
        }
        return a
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getDouble(key) }.getOrNull()
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getInt(key) }.getOrNull()
    }
}
