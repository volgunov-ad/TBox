package vad.dashing.tbox.uda

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import vad.dashing.tbox.obd.JetourUdsPid
import vad.dashing.tbox.obd.JetourUdsPidCodec
import vad.dashing.tbox.toHexString

/**
 * Trial Jetour UDS reads from the Experiments tab.
 *
 * Catalog rows are the live speed and battery entries in
 * `assets/obd/jetour_dashing_pids.json`. That file has no live engine RPM DID.
 *
 * UDA DiagReq envelope and [UdaProtocol.DiagType.ReadDid] already exist.
 * The ReadDid data bytes are not described in this repo: the probe sends the
 * two DID bytes (the same width as the known ReadDtc payload) and keeps the
 * raw reply. A decoded number is shown only when those bytes contain
 * `62` + DID + a catalog-width payload.
 *
 * CanTP PassThrough (`0x28`) is named in [UdaProtocol] and is not sent:
 * this app has no CanTP payload builder.
 */
data class TrialUdsParam(
    val hdr: String,
    val cmd: String,
    val catalogName: String,
    val mul: Double?,
    val div: Double?,
    val ofs: Double?,
    val dl: Int?,
    val unitIndex: Int?,
) {
    val id: String get() = JetourUdsPid.idFor(hdr, cmd)

    fun toPid(): JetourUdsPid = JetourUdsPid(
        id = id,
        hdr = hdr,
        cmd = cmd,
        name = catalogName,
        bcm = "1001",
        acm = "",
        mul = mul,
        div = div,
        ofs = ofs,
        dl = dl,
        fr = null,
        unitIndex = unitIndex,
    )

    fun didHi(): Int = cmd.substring(2, 4).toInt(16)

    fun didLo(): Int = cmd.substring(4, 6).toInt(16)
}

object TrialUdsCatalog {
    const val ASSET_PATH = "obd/jetour_dashing_pids.json"

    /** CFG name EMS. Mapping this id to catalog header `7E0` is not recorded in the repo. */
    const val EMS_ECU_ID = 3

    val SPEED_HIGH_RES = TrialUdsParam(
        hdr = "7E0",
        cmd = "220108",
        catalogName = "[ECM] Vehicle speed (high res)",
        mul = 78.12,
        div = 10000.0,
        ofs = null,
        dl = 2,
        unitIndex = 1,
    )
    val SPEED_SCAN_TOOL = TrialUdsParam(
        hdr = "7E0",
        cmd = "220148",
        catalogName = "[ECM] Vehicle speed (output to scan tool)",
        mul = 78.12,
        div = 10000.0,
        ofs = null,
        dl = 2,
        unitIndex = 1,
    )
    val BATTERY_VOLTAGE = TrialUdsParam(
        hdr = "7E0",
        cmd = "22010A",
        catalogName = "[ECM] Battery voltage",
        mul = 0.0391,
        div = 100.0,
        ofs = null,
        dl = 2,
        unitIndex = 10,
    )

    val probed: List<TrialUdsParam> = listOf(SPEED_HIGH_RES, SPEED_SCAN_TOOL, BATTERY_VOLTAGE)

    fun find(hdr: String, cmd: String): TrialUdsParam? {
        val h = hdr.trim().uppercase()
        val c = cmd.trim().uppercase()
        return probed.firstOrNull { it.hdr == h && it.cmd == c }
    }

    fun matchesCatalogRow(param: TrialUdsParam, catalog: List<JetourUdsPid>): Boolean {
        val row = catalog.firstOrNull { it.id == param.id } ?: return false
        return row.hdr == param.hdr &&
            row.cmd == param.cmd &&
            row.name == param.catalogName &&
            row.mul == param.mul &&
            row.div == param.div &&
            row.ofs == param.ofs &&
            row.dl == param.dl &&
            row.unitIndex == param.unitIndex
    }
}

object UdaUdsProbe {
    const val READ_DID_PAYLOAD_KNOWN = false
    const val CANTP_SEND_PATH_IN_APP = false

    fun udsRequestBytes(param: TrialUdsParam): ByteArray {
        val cmd = param.cmd
        require(cmd.length == 6 && cmd.startsWith("22")) { "catalog CMD must be 22xxxx, got $cmd" }
        return byteArrayOf(
            0x22,
            param.didHi().toByte(),
            param.didLo().toByte(),
        )
    }

    /** ISO-TP single frame for the catalog UDS request: PCI length + `22` + DID. */
    fun isoTpSingleFrame(param: TrialUdsParam): ByteArray {
        val uds = udsRequestBytes(param)
        return byteArrayOf(uds.size.toByte()) + uds
    }

    /**
     * Unconfirmed ReadDid data. ReadDtc stores the bytes after `19 02`;
     * this probe stores the two DID bytes after `22`.
     */
    fun readDidProbePayload(param: TrialUdsParam): ByteArray =
        byteArrayOf(param.didHi().toByte(), param.didLo().toByte())

    fun buildReadDidProbe(param: TrialUdsParam, ecuId: Int = TrialUdsCatalog.EMS_ECU_ID): ByteArray =
        UdaProtocol.buildDiagReq(
            type = UdaProtocol.DiagType.ReadDid,
            payload = readDidProbePayload(param),
            ecuParam = ecuId,
        )

    /**
     * Decode only a positive `62` + DID reply with enough data bytes for the
     * catalog width. Any other layout stays raw.
     */
    fun decodeIfCatalogMatch(param: TrialUdsParam, raw: ByteArray): Double? {
        val data = positiveDidData(param, raw) ?: return null
        return JetourUdsPidCodec.decodeValue(param.toPid(), data)
    }

    fun positiveDidData(param: TrialUdsParam, raw: ByteArray): List<Int>? {
        val hi = param.didHi()
        val lo = param.didLo()
        val width = (param.dl ?: 1).coerceIn(1, 4)
        var i = 0
        while (i + 3 + width <= raw.size) {
            if ((raw[i].toInt() and 0xFF) == 0x62 &&
                (raw[i + 1].toInt() and 0xFF) == hi &&
                (raw[i + 2].toInt() and 0xFF) == lo
            ) {
                return (0 until width).map { raw[i + 3 + it].toInt() and 0xFF }
            }
            i++
        }
        return null
    }
}

/** Last Experiments UDS probe, including raw UDA packets. */
object UdaUdsProbeTrace {
    data class Snapshot(
        val hdr: String,
        val cmd: String,
        val requestHex: String,
        val packets: List<String>,
        val decoded: Double?,
        val decodeNote: String,
        val atMs: Long,
        val waiting: Boolean,
    )

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    private val lock = Any()
    private var armed: TrialUdsParam? = null
    private var armedUntilMs: Long = 0L
    private val packets = ArrayList<String>()

    fun arm(param: TrialUdsParam, request: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            armed = param
            armedUntilMs = nowMs + WAIT_MS
            packets.clear()
            _snapshot.value = Snapshot(
                hdr = param.hdr,
                cmd = param.cmd,
                requestHex = toHexString(request),
                packets = emptyList(),
                decoded = null,
                decodeNote = "waiting",
                atMs = nowMs,
                waiting = true,
            )
        }
    }

    fun onTimeout(nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val param = armed ?: return
            if (nowMs < armedUntilMs && packets.isEmpty()) {
                publishLocked(param, waiting = false, note = "timeout", decoded = null, nowMs = nowMs)
            } else if (packets.isEmpty()) {
                publishLocked(param, waiting = false, note = "timeout", decoded = null, nowMs = nowMs)
            }
            armed = null
        }
    }

    fun onPacket(cmd: Int, payload: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val param = armed ?: return
            if (nowMs > armedUntilMs) {
                armed = null
                return
            }
            packets += "0x%02X %s".format(cmd and 0xFF, toHexString(payload))
            val decoded = decodeFromPackets(param, payload)
            val note = when {
                decoded != null -> "decoded"
                else -> "raw"
            }
            publishLocked(param, waiting = true, note = note, decoded = decoded, nowMs = nowMs)
        }
    }

    internal fun resetForTest() {
        synchronized(lock) {
            armed = null
            armedUntilMs = 0L
            packets.clear()
            _snapshot.value = null
        }
    }

    private fun decodeFromPackets(param: TrialUdsParam, latest: ByteArray): Double? {
        UdaUdsProbe.decodeIfCatalogMatch(param, latest)?.let { return it }
        val result = UdaDiag.parseResult(latest) ?: return null
        return UdaUdsProbe.decodeIfCatalogMatch(param, result.data)
    }

    private fun publishLocked(
        param: TrialUdsParam,
        waiting: Boolean,
        note: String,
        decoded: Double?,
        nowMs: Long,
    ) {
        val requestHex = _snapshot.value?.requestHex.orEmpty()
        _snapshot.value = Snapshot(
            hdr = param.hdr,
            cmd = param.cmd,
            requestHex = requestHex,
            packets = packets.toList(),
            decoded = decoded,
            decodeNote = note,
            atMs = nowMs,
            waiting = waiting,
        )
    }

    const val WAIT_MS = 8_000L
}
