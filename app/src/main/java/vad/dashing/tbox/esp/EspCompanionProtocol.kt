package vad.dashing.tbox.esp

import org.json.JSONArray
import org.json.JSONObject
import vad.dashing.tbox.LocValues
import vad.dashing.tbox.phoneble.PhoneBleCodec
import vad.dashing.tbox.UtcTime
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.CRC32

/** NDJSON protocol v1 between HU (USB Host) and ESP32-S3 companion. */
object EspCompanionProtocol {
    const val PROTOCOL_VERSION = 1
    const val HEARTBEAT_TIMEOUT_MS = 5_000L
    const val UM980_ONLINE_TIMEOUT_MS = 3_000L

    /**
     * Link quiet too long: either no RX since last message, or never received
     * anything after open (connectedAt grace uses the same timeout).
     */
    fun shouldForceReopenLink(
        connected: Boolean,
        lastMessageAtMs: Long,
        connectedAtMs: Long,
        nowMs: Long,
        timeoutMs: Long = HEARTBEAT_TIMEOUT_MS,
    ): Boolean {
        if (!connected) return false
        return when {
            lastMessageAtMs > 0L -> nowMs - lastMessageAtMs > timeoutMs
            connectedAtMs > 0L -> nowMs - connectedAtMs > timeoutMs
            else -> false
        }
    }

    /** Matches ota_0/ota_1 size in companion partitions.csv. */
    const val OTA_MAX_IMAGE_SIZE = 0x180000L
    const val OTA_IMAGE_MAGIC: Int = 0xE9
    const val OTA_CHUNK_MAX = 1024
    private const val OTA_FRAME_MAGIC0: Byte = 0xA5.toByte()
    /** CAN-light, UM980 bridge, and OTA to companion firmware before 0.14. */
    private const val OTA_FRAME_MAGIC1: Byte = 0x5A.toByte()
    /** OTA to companion 0.14+: a failed begin cannot be decoded as CAN frames. */
    private const val OTA_FRAME_MAGIC_OTA: Byte = 0x5B.toByte()

    const val TYPE_HELLO = "hello"
    const val TYPE_HB = "hb"
    const val TYPE_GPS = "gps"
    const val TYPE_GPIO = "gpio"
    const val TYPE_GPIO_EVENT = "gpioEvent"
    const val TYPE_RELAY = "relay"
    const val TYPE_RELAY_SET = "relaySet"
    const val TYPE_UM980_CMD = "um980Cmd"
    const val TYPE_UM980_RSP = "um980Rsp"
    const val TYPE_UM980_BAUD = "um980Baud"
    const val TYPE_REBOOT = "reboot"
    const val TYPE_REBOOT_ACK = "rebootAck"
    const val TYPE_OTA_BEGIN = "otaBegin"
    const val TYPE_OTA_END = "otaEnd"
    const val TYPE_OTA_ACK = "otaAck"
    const val TYPE_OTA_DONE = "otaDone"
    const val TYPE_UM980_BRIDGE_BEGIN = "um980BridgeBegin"
    const val TYPE_UM980_BRIDGE_END = "um980BridgeEnd"
    const val TYPE_UM980_BRIDGE_ACK = "um980BridgeAck"
    const val TYPE_CAN_TX = "canTx"
    const val TYPE_CAN_BAUD = "canBaud"
    const val TYPE_CAN_FILTER = "canFilter"
    const val TYPE_CAN_LIGHT_BEGIN = "canLightBegin"
    const val TYPE_CAN_LIGHT_END = "canLightEnd"
    const val TYPE_CAN_ACK = "canAck"
    const val TYPE_CAN_RX = "canRx"
    const val TYPE_MAG = "mag"
    const val TYPE_MAG_CHIP = "magChip"
    const val TYPE_MAG_CHIP_SET = "magChipSet"
    const val TYPE_BLE_BTN = "bleBtn"
    const val TYPE_BLE_STATUS = "bleStatus"
    const val TYPE_BLE_SEEN = "bleSeen"
    const val TYPE_BLE_ACK = "bleAck"
    const val TYPE_BLE_SET = "bleSet"
    const val TYPE_BLE_LEARN_BEGIN = "bleLearnBegin"
    const val TYPE_BLE_LEARN_END = "bleLearnEnd"
    const val TYPE_BLE_ALLOW = "bleAllow"
    const val TYPE_BLE_FORGET = "bleForget"
    const val TYPE_BLE_KEY = "bleKey"
    const val TYPE_PHONE_LEARN_BEGIN = "phoneLearnBegin"
    const val TYPE_PHONE_LEARN_END = "phoneLearnEnd"
    const val TYPE_PHONE_ALLOW = "phoneAllow"
    const val TYPE_PHONE_DENY = "phoneDeny"
    const val TYPE_PHONE_FORGET = "phoneForget"
    const val TYPE_PHONE_PAIR = "phonePair"
    const val TYPE_PHONE_CMD = "phoneCmd"
    const val TYPE_PHONE_SNAP_REQ = "phoneSnapReq"
    const val TYPE_PHONE_SNAP = "phoneSnap"
    const val TYPE_RELAY_DEV = "relayDev"
    const val TYPE_RELAY_DEV_SET = "relayDevSet"
    const val TYPE_AP_CFG = "apCfg"
    const val TYPE_AP_STATUS = "apStatus"

    const val BLE_BTN_ACT_PRESS = "press"
    const val BLE_BTN_ACT_DOUBLE = "double"
    const val BLE_BTN_ACT_TRIPLE = "triple"
    const val BLE_BTN_ACT_LONG = "long"
    const val BLE_BTN_ACT_HOLD = "hold"

    val BLE_BTN_ACTIONS: List<String> = listOf(
        BLE_BTN_ACT_PRESS,
        BLE_BTN_ACT_DOUBLE,
        BLE_BTN_ACT_TRIPLE,
        BLE_BTN_ACT_LONG,
        BLE_BTN_ACT_HOLD,
    )

    const val MAG_CHIP_RM3100 = "rm3100"
    const val MAG_CHIP_MMC5983 = "mmc5983"
    const val MAG_CHIP_IST8310 = "ist8310"
    const val MAG_CHIP_QMC5883L = "qmc5883l"
    const val MAG_CHIP_HMC5883L = "hmc5883l"
    const val MAG_CHIP_HMC5983 = "hmc5983"

    val MAG_CHIP_IDS: List<String> = listOf(
        MAG_CHIP_RM3100,
        MAG_CHIP_MMC5983,
        MAG_CHIP_IST8310,
        MAG_CHIP_QMC5883L,
        MAG_CHIP_HMC5883L,
        MAG_CHIP_HMC5983,
    )

    const val GNSS_CHIP_UM980 = "um980"
    const val GNSS_CHIP_NEO_M8N = "neo-m8n"
    const val GNSS_CHIP_UBLOX = "ublox"
    const val GNSS_CHIP_NMEA = "nmea"

    const val CAN_LIGHT_FRAME_LEN = 14
    const val CAN_LIGHT_FLAG_EXT = 0x01
    const val CAN_LIGHT_FLAG_RTR = 0x02
    const val CAN_LIGHT_FLAG_TX = 0x04

    val UM980_BAUD_OPTIONS: List<Int> = listOf(
        9600, 19200, 38400, 57600, 115200, 230400, 460800,
    )

    val CAN_BAUD_OPTIONS: List<Int> = listOf(
        100_000, 125_000, 250_000, 500_000, 1_000_000,
    )

    fun encodeHello(): String = line(TYPE_HELLO)

    fun encodeRelaySet(mask: Int): String =
        line(TYPE_RELAY_SET, mapOf("mask" to (mask and 0xFF)))

    /** Wired pulse timed on the companion (firmware 0.14+). Older firmware latches the mask. */
    fun encodeRelayPulse(channel: Int, pulseMs: Int): String =
        line(
            TYPE_RELAY_SET,
            mapOf(
                "ch" to channel.coerceIn(0, 7),
                "pulseMs" to pulseMs.coerceIn(1, 65_535),
            ),
        )

    /**
     * Compare `major.minor.patch` (a leading `v` and a `-suffix` are ignored).
     * Missing parts are 0. Positive when [fw] is newer than the target.
     */
    fun compareFirmware(fw: String, major: Int, minor: Int, patch: Int): Int {
        val parts = fw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore(' ')
            .split('.')
        fun part(index: Int): Int =
            parts.getOrNull(index)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        val got = intArrayOf(part(0), part(1), part(2))
        val want = intArrayOf(major, minor, patch)
        for (i in 0..2) {
            if (got[i] != want[i]) return got[i].compareTo(want[i])
        }
        return 0
    }

    fun firmwareAtLeast(fw: String, major: Int, minor: Int, patch: Int): Boolean =
        compareFirmware(fw, major, minor, patch) >= 0

    /** True for 0.0 … 0.8.x. Empty firmware is not treated as old. */
    fun firmwareAllowsBlindOta(fw: String): Boolean {
        if (fw.isBlank()) return false
        return compareFirmware(fw, 0, 9, 0) < 0
    }

    /** Hide Wi-Fi and bridge passwords before they reach the protocol log. */
    fun redactSecrets(line: String): String =
        SECRET_FIELD.replace(line) { match -> "\"${match.groupValues[1]}\":\"***\"" }

    fun encodeUm980Cmd(cmd: String): String =
        line(TYPE_UM980_CMD, mapOf("cmd" to cmd))

    fun encodeUm980Baud(baud: Int): String =
        line(TYPE_UM980_BAUD, mapOf("baud" to baud))

    fun encodeReboot(): String = line(TYPE_REBOOT)

    fun encodeOtaBegin(size: Long, crc32: Long): String =
        line(
            TYPE_OTA_BEGIN,
            mapOf(
                "size" to size,
                "crc32" to (crc32 and 0xFFFF_FFFFL),
            ),
        )

    fun encodeOtaEnd(): String = line(TYPE_OTA_END)

    fun encodeUm980BridgeBegin(): String = line(TYPE_UM980_BRIDGE_BEGIN)

    fun encodeUm980BridgeEnd(): String = line(TYPE_UM980_BRIDGE_END)

    fun encodeCanTx(
        id: Int,
        ext: Boolean,
        data: ByteArray,
        rtr: Boolean = false,
        dlc: Int? = null,
    ): String {
        val n = (dlc ?: data.size).coerceIn(0, 8)
        val extras = mutableMapOf<String, Any>(
            "id" to formatCanIdHex(id, ext),
            "ext" to ext,
            "data" to formatCanDataHex(data.copyOf(n.coerceAtMost(data.size)), separator = ""),
            "rtr" to rtr,
            "dlc" to n,
        )
        return line(TYPE_CAN_TX, extras)
    }

    fun encodeCanBaud(baud: Int): String =
        line(TYPE_CAN_BAUD, mapOf("baud" to baud))

    fun encodeCanFilter(acceptAll: Boolean): String =
        line(TYPE_CAN_FILTER, mapOf("acceptAll" to acceptAll))

    fun encodeCanFilter(filters: List<CanFilterSpec>): String {
        val arr = JSONArray()
        for (f in filters) {
            val o = JSONObject()
            o.put("id", formatCanIdHex(f.id, f.ext))
            f.mask?.let { o.put("mask", formatCanIdHex(it, f.ext)) }
            o.put("ext", f.ext)
            arr.put(o)
        }
        return line(TYPE_CAN_FILTER, mapOf("filters" to arr))
    }

    fun encodeCanLightBegin(): String = line(TYPE_CAN_LIGHT_BEGIN)

    fun encodeCanLightEnd(): String = line(TYPE_CAN_LIGHT_END)

    fun encodeMagChipSet(chip: String): String =
        line(TYPE_MAG_CHIP_SET, mapOf("chip" to chip))

    fun encodeBleSet(on: Boolean): String =
        line(TYPE_BLE_SET, mapOf("on" to on))

    /** [key] is a normalized BTHome key ([normalizeBleKey]) or empty for a plain remote. */
    fun encodeBleLearnBegin(timeoutMs: Long = 30_000L, key: String = ""): String =
        line(
            TYPE_BLE_LEARN_BEGIN,
            if (key.isEmpty()) mapOf("timeoutMs" to timeoutMs) else mapOf("timeoutMs" to timeoutMs, "key" to key),
        )

    /** Empty [key] removes the key and the remote is accepted unencrypted again. */
    fun encodeBleKey(mac: String, key: String): String =
        line(TYPE_BLE_KEY, mapOf("mac" to mac.trim().lowercase(Locale.US), "key" to key))

    /**
     * BTHome key as 32 lowercase hex digits, "" for blank input, null if malformed.
     * Spaces, ':' and '-' between digit pairs are allowed, as the Shelly app shows them.
     */
    fun normalizeBleKey(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val groups = trimmed.split(' ', ':', '-').filter { it.isNotEmpty() }
        if (groups.any { it.length % 2 != 0 }) return null
        val hex = groups.joinToString("").lowercase(Locale.US)
        if (hex.length != 32 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
        return hex
    }

    fun encodeBleLearnEnd(): String = line(TYPE_BLE_LEARN_END)

    fun encodeBleAllow(mac: String): String =
        line(TYPE_BLE_ALLOW, mapOf("mac" to mac.trim().lowercase(Locale.US)))

    fun encodeBleForget(mac: String): String =
        line(TYPE_BLE_FORGET, mapOf("mac" to mac.trim().lowercase(Locale.US)))

    fun encodePhoneLearnBegin(timeoutMs: Long = 90_000L): String =
        line(TYPE_PHONE_LEARN_BEGIN, mapOf("timeoutMs" to timeoutMs))

    fun encodePhoneLearnEnd(): String = line(TYPE_PHONE_LEARN_END)

    fun encodePhoneAllow(id: String): String =
        line(TYPE_PHONE_ALLOW, mapOf("id" to id.trim().lowercase(Locale.US)))

    fun encodePhoneDeny(id: String): String =
        line(TYPE_PHONE_DENY, mapOf("id" to id.trim().lowercase(Locale.US)))

    fun encodePhoneForget(id: String): String =
        line(TYPE_PHONE_FORGET, mapOf("id" to id.trim().lowercase(Locale.US)))

    /** Empty [id] targets every paired BLE relay board; pulseMs > 0 is a timed pulse. */
    fun encodeRelayDevSet(id: String, mask: Int, pulseMs: Int = 0, req: Int = 0): String {
        val extras = linkedMapOf<String, Any>(
            "mask" to (mask and 0xFF),
            "pulseMs" to pulseMs.coerceIn(0, 0xFFFF),
        )
        if (id.isNotBlank()) extras["id"] = id.trim().lowercase(Locale.US)
        if (req > 0) extras["req"] = req
        return line(TYPE_RELAY_DEV_SET, extras)
    }

    fun encodePhoneSnap(gen: Int, snap: PhoneBleCodec.Snapshot): String {
        val extras = linkedMapOf<String, Any>("gen" to gen)
        snap.leftTenths?.let { extras["left"] = it }
        snap.rightTenths?.let { extras["right"] = it }
        snap.fan?.let { extras["fan"] = it }
        snap.mode?.let { extras["mode"] = it }
        snap.auto?.let { extras["auto"] = it }
        snap.blow?.let { extras["blow"] = it }
        snap.sync?.let { extras["sync"] = it }
        snap.recirc?.let { extras["recirc"] = it }
        snap.front?.let { extras["front"] = it }
        snap.ac?.let { extras["ac"] = it }
        snap.climateLayout?.let { extras["layout"] = it }
        val glass = PhoneBleCodec.packGlassHeat(snap.frontWindscreenHeat, snap.rearDefroster)
        if (glass != PhoneBleCodec.MISSING_U8) extras["glass"] = glass
        snap.seats.forEachIndexed { index, value ->
            if (value != null) extras["s$index"] = value
        }
        snap.volume?.let { extras["vol"] = it }
        snap.playing?.let { extras["play"] = it }
        snap.positionMs?.let { extras["pos"] = it }
        snap.durationMs?.let { extras["dur"] = it }
        PhoneBleCodec.clipText(snap.title, PhoneBleCodec.TITLE_MAX).takeIf { it.isNotEmpty() }
            ?.let { extras["title"] = it }
        PhoneBleCodec.clipText(snap.artist, PhoneBleCodec.ARTIST_MAX).takeIf { it.isNotEmpty() }
            ?.let { extras["artist"] = it }
        snap.windows.forEachIndexed { index, value ->
            val wire = PhoneBleCodec.windowWire(value)
            if (wire != PhoneBleCodec.MISSING_U8) extras["w$index"] = wire
        }
        snap.sunroof?.let { extras["roof"] = it }
        snap.sunshade?.let { extras["shade"] = it }
        snap.android10?.let { extras["hu"] = if (it) 10 else 9 }
        snap.outsideTenths?.let { extras["out"] = it }
        snap.insideTenths?.let { extras["in"] = it }
        return line(TYPE_PHONE_SNAP, extras)
    }

    fun encodeBleForgetAll(): String =
        line(TYPE_BLE_FORGET, mapOf("all" to true))

    fun encodeApCfg(
        on: Boolean,
        huSsid: String,
        huPsk: String,
        port: Int,
        apSsid: String,
        apPsk: String,
    ): String =
        line(
            TYPE_AP_CFG,
            mapOf(
                "on" to on,
                "huSsid" to huSsid,
                "huPsk" to huPsk,
                "port" to port,
                "apSsid" to apSsid,
                "apPsk" to apPsk,
            ),
        )

    fun isKnownMagChip(chip: String): Boolean =
        MAG_CHIP_IDS.any { it.equals(chip, ignoreCase = true) }

    fun normalizeBleBtnAct(raw: String?): String? {
        val lower = raw?.trim()?.lowercase(Locale.US) ?: return null
        return BLE_BTN_ACTIONS.firstOrNull { it == lower }
    }

    private fun normalizeMagChipId(raw: String): String? {
        val lower = raw.lowercase(Locale.US)
        return MAG_CHIP_IDS.firstOrNull { it == lower }
    }

    /**
     * Compact light-mode records: N × 14 bytes (not OTA-wrapped).
     * Host→Device TX should set [tx]; Device→Host RX leaves it clear.
     */
    fun encodeCanLightFrames(frames: List<CanFrame>, tx: Boolean = false): ByteArray {
        val out = ByteArray(frames.size * CAN_LIGHT_FRAME_LEN)
        var off = 0
        for (frame in frames) {
            val dlc = frame.dlc
            var flags = 0
            if (frame.ext) flags = flags or CAN_LIGHT_FLAG_EXT
            if (frame.rtr) flags = flags or CAN_LIGHT_FLAG_RTR
            if (tx) flags = flags or CAN_LIGHT_FLAG_TX
            out[off] = flags.toByte()
            val id = if (frame.ext) frame.id and 0x1FFF_FFFF else frame.id and 0x7FF
            out[off + 1] = ((id ushr 24) and 0xFF).toByte()
            out[off + 2] = ((id ushr 16) and 0xFF).toByte()
            out[off + 3] = ((id ushr 8) and 0xFF).toByte()
            out[off + 4] = (id and 0xFF).toByte()
            out[off + 5] = dlc.toByte()
            val copy = dlc.coerceAtMost(frame.data.size)
            if (copy > 0) {
                System.arraycopy(frame.data, 0, out, off + 6, copy)
            }
            off += CAN_LIGHT_FRAME_LEN
        }
        return out
    }

    fun decodeCanLightPayload(payload: ByteArray): List<CanFrame> {
        if (payload.size < CAN_LIGHT_FRAME_LEN) return emptyList()
        val n = payload.size / CAN_LIGHT_FRAME_LEN
        return buildList(n) {
            var off = 0
            repeat(n) {
                val flags = payload[off].toInt() and 0xFF
                val id = ((payload[off + 1].toInt() and 0xFF) shl 24) or
                    ((payload[off + 2].toInt() and 0xFF) shl 16) or
                    ((payload[off + 3].toInt() and 0xFF) shl 8) or
                    (payload[off + 4].toInt() and 0xFF)
                val dlc = (payload[off + 5].toInt() and 0xFF).coerceIn(0, 8)
                val data = if (dlc == 0) {
                    ByteArray(0)
                } else {
                    payload.copyOfRange(off + 6, off + 6 + dlc)
                }
                add(
                    CanFrame(
                        id = id,
                        ext = flags and CAN_LIGHT_FLAG_EXT != 0,
                        rtr = flags and CAN_LIGHT_FLAG_RTR != 0,
                        data = data,
                        tx = flags and CAN_LIGHT_FLAG_TX != 0,
                    ),
                )
                off += CAN_LIGHT_FRAME_LEN
            }
        }
    }

    fun formatCanIdHex(id: Int, ext: Boolean): String {
        val v = if (ext) id and 0x1FFF_FFFF else id and 0x7FF
        return if (ext) {
            String.format(Locale.US, "0x%08X", v)
        } else {
            String.format(Locale.US, "0x%03X", v)
        }
    }

    fun formatCanDataHex(data: ByteArray, separator: String = " "): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(data.size * (2 + separator.length))
        for (i in data.indices) {
            if (i > 0 && separator.isNotEmpty()) sb.append(separator)
            sb.append(String.format(Locale.US, "%02X", data[i].toInt() and 0xFF))
        }
        return sb.toString()
    }

    fun formatCanFrame(frame: CanFrame): String {
        val dir = if (frame.tx) "TX" else "RX"
        val flags = buildString {
            if (frame.ext) append(" ext")
            if (frame.rtr) append(" rtr")
        }
        val data = formatCanDataHex(frame.data)
        return "CAN $dir ${formatCanIdHex(frame.id, frame.ext)}$flags [${frame.dlc}] $data".trimEnd()
    }

    /** Hex id with optional `0x` prefix; bare digits are hex (CAN UI). */
    fun parseHexId(text: String): Int? {
        val t = text.trim().replace(" ", "")
            .removePrefix("0x")
            .removePrefix("0X")
        if (t.isEmpty()) return null
        if (t.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
        return t.toLongOrNull(radix = 16)?.toInt()
    }

    /** Data hex; ignores spaces, colons, dashes. */
    fun parseHexData(text: String): ByteArray? {
        val sb = StringBuilder(text.length)
        for (c in text) {
            when (c) {
                ' ', ':', '-', '\t', '\n', '\r' -> Unit
                in '0'..'9', in 'a'..'f', in 'A'..'F' -> sb.append(c)
                else -> return null
            }
        }
        if (sb.length % 2 != 0) return null
        if (sb.isEmpty()) return ByteArray(0)
        val n = sb.length / 2
        if (n > 8) return null
        val out = ByteArray(n)
        var i = 0
        while (i < n) {
            val hi = sb[i * 2].digitToInt(16)
            val lo = sb[i * 2 + 1].digitToInt(16)
            out[i] = ((hi shl 4) or lo).toByte()
            i++
        }
        return out
    }

    /** Same framing as legacy OTA chunks — reused for UM980 UART bridge and CAN light. */
    fun encodeBridgeChunkFrame(payload: ByteArray): ByteArray = encodeOtaChunkFrame(payload)

    /**
     * Binary frame: `0xA5 magic | u16be len | payload | u32be crc32(payload)`.
     * [otaFraming] selects magic `0x5B` (companion 0.14+). Bridge and CAN light stay `0x5A`.
     */
    fun encodeOtaChunkFrame(payload: ByteArray, otaFraming: Boolean = false): ByteArray {
        require(payload.isNotEmpty() && payload.size <= OTA_CHUNK_MAX) {
            "OTA chunk size ${payload.size}"
        }
        val out = ByteArray(4 + payload.size + 4)
        out[0] = OTA_FRAME_MAGIC0
        out[1] = if (otaFraming) OTA_FRAME_MAGIC_OTA else OTA_FRAME_MAGIC1
        out[2] = ((payload.size shr 8) and 0xFF).toByte()
        out[3] = (payload.size and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 4, payload.size)
        val crc = crc32Ieee(payload)
        val crcOff = 4 + payload.size
        out[crcOff] = ((crc shr 24) and 0xFF).toByte()
        out[crcOff + 1] = ((crc shr 16) and 0xFF).toByte()
        out[crcOff + 2] = ((crc shr 8) and 0xFF).toByte()
        out[crcOff + 3] = (crc and 0xFF).toByte()
        return out
    }

    fun crc32Ieee(data: ByteArray, offset: Int = 0, length: Int = data.size): Long {
        val crc = CRC32()
        crc.update(data, offset, length)
        return crc.value
    }

    /**
     * Pre-flight check before OTA. Returns null if OK, otherwise a stable error code:
     * `empty`, `too_large`, `bad_magic`.
     */
    fun validateFirmwareImage(size: Long, firstByte: Int): String? {
        if (size <= 0L) return "empty"
        if (size > OTA_MAX_IMAGE_SIZE) return "too_large"
        if ((firstByte and 0xFF) != OTA_IMAGE_MAGIC) return "bad_magic"
        return null
    }

    private val OTA_REPLY_MARKERS = arrayOf(
        "\"t\":\"otaAck\"",
        "\"t\":\"otaDone\"",
        "\"t\": \"otaAck\"",
        "\"t\": \"otaDone\"",
    )

    /**
     * Cuts one message out of a received line. OTA replies can arrive glued to binary
     * junk on both sides, and they are flat, so they end at the first '}'. Other messages
     * nest objects (`phones`) and must be kept whole. A line cut by older firmware is glued
     * to the next message; the last `{"v":` is where that message starts.
     */
    fun extractMessageJson(line: String): String {
        for (marker in OTA_REPLY_MARKERS) {
            val at = line.indexOf(marker)
            if (at < 0) continue
            val start = line.lastIndexOf('{', at)
            val end = line.indexOf('}', at)
            if (start >= 0 && end > start) return line.substring(start, end + 1)
        }
        val glued = line.lastIndexOf("{\"v\":")
        if (glued > 0) return line.substring(glued)
        val start = line.indexOf('{')
        return if (start < 0) line else line.substring(start)
    }

    fun parseLine(line: String): EspMessage? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        return try {
            val o = JSONObject(trimmed)
            val v = o.optInt("v", PROTOCOL_VERSION)
            if (v != PROTOCOL_VERSION) return EspMessage.UnsupportedProtocol(v)
            when (o.optString("t")) {
                TYPE_HELLO -> {
                    val magSupported = o.has("mag") || o.has("magChip")
                    val gnssChip = o.optString("gnssChip", "")
                        .ifBlank { if (o.optBoolean("um980", false)) GNSS_CHIP_UM980 else "" }
                    EspMessage.Hello(
                        fw = o.optString("fw", ""),
                        gpioInCount = o.optInt("gpioIn", 0),
                        relayCount = o.optInt("relays", 0),
                        gnss = o.optBoolean("gnss", o.optBoolean("um980", false)),
                        gnssChip = gnssChip.ifBlank { null },
                        gnssModel = o.optString("gnssModel", "").ifBlank { null },
                        um980 = o.optBoolean("um980", false),
                        baud = o.optInt("baud", 115200),
                        can = o.optBoolean("can", false),
                        canBackend = o.optString("canBackend", "").ifBlank { null },
                        canBaud = o.optInt("canBaud", 0),
                        canLight = o.optBoolean("canLight", false),
                        mag = o.optBoolean("mag", false),
                        magChip = o.optString("magChip", "").ifBlank { null },
                        magSeen = parseStringIdArray(o, "magSeen"),
                        magSupported = magSupported,
                        ble = o.optBoolean("ble", false),
                        bleOn = o.optBoolean("bleOn", false),
                        bleMacs = parseStringList(o, "bleMacs"),
                        bleKey = o.optBoolean("bleKey", false),
                        ap = o.optBoolean("ap", false),
                        phone = o.optBoolean("phone", false),
                        bleRelay = o.optBoolean("bleRelay", false),
                        relayHello = o.optBoolean("relayHello", false),
                    )
                }
                TYPE_HB -> EspMessage.Heartbeat(uptimeMs = o.optLong("uptimeMs", 0L))
                TYPE_GPS -> EspMessage.Gps(
                    fix = o.optInt("fix", 0),
                    lat = o.optDouble("lat", 0.0),
                    lon = o.optDouble("lon", 0.0),
                    alt = o.optDouble("alt", 0.0),
                    speedKmh = o.optDouble("speedKmh", 0.0).toFloat(),
                    course = o.optDouble("course", 0.0).toFloat(),
                    satsUsed = o.optInt("satsUsed", 0),
                    satsVis = o.optInt("satsVis", 0),
                    utc = o.optString("utc", "").ifBlank { null },
                    hdop = o.optDouble("hdop", 0.0).toFloat().takeIf { it > 0f },
                    pdop = o.optDouble("pdop", 0.0).toFloat().takeIf { it > 0f },
                    vdop = o.optDouble("vdop", 0.0).toFloat().takeIf { it > 0f },
                    hrms = o.optDouble("hrms", 0.0).toFloat().takeIf { it > 0f },
                    vrms = o.optDouble("vrms", 0.0).toFloat().takeIf { it > 0f },
                    diffAge = o.optDouble("diffAge", -1.0).toFloat().takeIf { it >= 0f },
                    raw = trimmed,
                )
                TYPE_GPIO -> EspMessage.Gpio(
                    mask = o.optInt("mask", 0),
                    ms = o.optLong("ms", 0L),
                )
                TYPE_GPIO_EVENT -> EspMessage.GpioEvent(
                    channel = o.optInt("ch", 0),
                    level = o.optInt("level", 0) != 0,
                    ms = o.optLong("ms", 0L),
                )
                TYPE_RELAY -> EspMessage.Relay(
                    mask = o.optInt("mask", 0),
                    latched = if (o.has("latched")) o.optInt("latched", 0) else null,
                    pulse = o.optInt("pulse", 0),
                )
                TYPE_UM980_RSP -> {
                    val arr = o.optJSONArray("lines") ?: JSONArray()
                    val lines = buildList {
                        for (i in 0 until arr.length()) {
                            add(arr.optString(i, ""))
                        }
                    }
                    EspMessage.Um980Rsp(
                        cmd = o.optString("cmd", ""),
                        lines = lines,
                        ok = o.optBoolean("ok", false),
                    )
                }
                TYPE_UM980_BAUD -> EspMessage.Um980Baud(
                    baud = o.optInt("baud", 0),
                    ok = o.optBoolean("ok", false),
                )
                TYPE_REBOOT_ACK -> EspMessage.RebootAck
                TYPE_OTA_ACK -> EspMessage.OtaAck(
                    phase = o.optString("phase", ""),
                    offset = o.optLong("offset", 0L),
                    ok = o.optBoolean("ok", false),
                    err = o.optString("err", "").ifBlank { null },
                )
                TYPE_OTA_DONE -> EspMessage.OtaDone(
                    ok = o.optBoolean("ok", false),
                    err = o.optString("err", "").ifBlank { null },
                )
                TYPE_UM980_BRIDGE_ACK -> EspMessage.Um980BridgeAck(
                    phase = o.optString("phase", ""),
                    ok = o.optBoolean("ok", false),
                    err = o.optString("err", "").ifBlank { null },
                )
                TYPE_CAN_ACK -> EspMessage.CanAck(
                    phase = o.optString("phase", ""),
                    ok = o.optBoolean("ok", false),
                    err = o.optString("err", "").ifBlank { null },
                )
                TYPE_CAN_BAUD -> EspMessage.CanBaud(
                    baud = o.optInt("baud", 0),
                    ok = o.optBoolean("ok", false),
                )
                TYPE_CAN_RX -> {
                    val idText = o.optString("id", "")
                    val id = parseHexId(idText) ?: o.optInt("id", 0)
                    val dataHex = o.optString("data", "")
                    val data = parseHexData(dataHex) ?: ByteArray(0)
                    EspMessage.CanRx(
                        frame = CanFrame(
                            id = id,
                            ext = o.optBoolean("ext", false),
                            rtr = o.optBoolean("rtr", false),
                            data = data,
                            tx = false,
                        ),
                    )
                }
                TYPE_MAG -> EspMessage.Mag(
                    chip = o.optString("chip", MAG_CHIP_RM3100),
                    hx = o.optDouble("hx", 0.0).toFloat(),
                    hy = o.optDouble("hy", 0.0).toFloat(),
                    hz = o.optDouble("hz", 0.0).toFloat(),
                    headingDeg = o.optDouble("heading", 0.0).toFloat(),
                    fs = o.optDouble("fs", 0.0).toFloat(),
                    ok = o.optBoolean("ok", false),
                )
                TYPE_MAG_CHIP -> EspMessage.MagChip(
                    chip = o.optString("chip", MAG_CHIP_RM3100),
                    ok = o.optBoolean("ok", false),
                    mag = o.optBoolean("mag", false),
                    seen = parseStringIdArray(o, "seen").ifEmpty {
                        parseStringIdArray(o, "magSeen")
                    },
                )
                TYPE_BLE_BTN -> EspMessage.BleBtn(
                    mac = o.optString("mac", "").trim().lowercase(Locale.US),
                    btn = o.optInt("btn", 0),
                    act = normalizeBleBtnAct(o.optString("act", "")) ?: "",
                    bat = o.optInt("bat", -1),
                    rssi = o.optInt("rssi", 0),
                    ms = o.optLong("ms", 0L),
                )
                TYPE_BLE_STATUS -> {
                    // fw 0.14.2+ may split bleStatus across several NDJSON lines
                    // (macs / phones / relays). Absent keys must not wipe prior chunks.
                    val hasOn = o.has("on")
                    val hasLearn = o.has("learn")
                    val hasPhoneLearn = o.has("phoneLearn")
                    val hasMacs = o.has("macs")
                    val hasKeyed = o.has("keyed")
                    val hasPhones = o.has("phones")
                    val hasRelays = o.has("relays")
                    EspMessage.BleStatus(
                        on = o.optBoolean("on", false),
                        learn = o.optBoolean("learn", false),
                        macs = if (hasMacs) parseStringList(o, "macs") else emptyList(),
                        keyed = if (hasKeyed) parseStringList(o, "keyed") else emptyList(),
                        lastBat = if (o.has("lastBat")) o.optInt("lastBat", -1) else -1,
                        lastRssi = if (o.has("lastRssi")) o.optInt("lastRssi", 0) else 0,
                        lastMac = o.optString("lastMac", "").trim().lowercase(Locale.US)
                            .ifBlank { null },
                        phoneLearn = o.optBoolean("phoneLearn", false),
                        phones = if (hasPhones) parsePhones(o) else emptyList(),
                        relays = if (hasRelays) parseRelays(o) else emptyList(),
                        hasOn = hasOn,
                        hasLearn = hasLearn,
                        hasPhoneLearn = hasPhoneLearn,
                        hasMacs = hasMacs,
                        hasKeyed = hasKeyed,
                        hasPhones = hasPhones,
                        hasRelays = hasRelays,
                    )
                }
                TYPE_PHONE_PAIR -> EspMessage.PhonePair(
                    id = o.optString("id", "").trim().lowercase(Locale.US),
                    name = o.optString("name", "").trim(),
                    kind = o.optString("kind", "phone").trim().ifBlank { "phone" },
                    rssi = o.optInt("rssi", 0),
                )
                TYPE_PHONE_CMD -> EspMessage.PhoneCmd(
                    id = o.optString("id", "").trim().lowercase(Locale.US),
                    op = o.optInt("op", 0),
                    seat = o.optInt("seat", 0),
                    arg = o.optInt("arg", 0),
                )
                TYPE_PHONE_SNAP_REQ -> EspMessage.PhoneSnapReq
                TYPE_RELAY_DEV -> EspMessage.RelayDev(
                    id = o.optString("id", "").trim().lowercase(Locale.US),
                    mask = o.optInt("mask", 0) and 0xFF,
                    flags = o.optInt("flags", 0),
                    uptimeS = o.optInt("uptime", 0) and 0xFFFF,
                )
                TYPE_BLE_SEEN -> EspMessage.BleSeen(
                    mac = o.optString("mac", "").trim().lowercase(Locale.US),
                    rssi = o.optInt("rssi", 0),
                    ms = o.optLong("ms", 0L),
                )
                TYPE_BLE_ACK -> EspMessage.BleAck(
                    phase = o.optString("phase", ""),
                    ok = o.optBoolean("ok", false),
                    err = o.optString("err", "").ifBlank { null },
                    req = if (o.has("req")) o.optInt("req") else null,
                )
                TYPE_AP_STATUS -> EspMessage.ApStatus(
                    on = o.optBoolean("on", false),
                    sta = o.optBoolean("sta", false),
                    ssid = o.optString("ssid", ""),
                    password = o.optString("psk", ""),
                    ip = o.optString("ip", ""),
                    freqMhz = o.optInt("freq", 0),
                    channel = o.optInt("ch", 0),
                    huIp = o.optString("huIp", ""),
                    panelPort = o.optInt("panel", 8765),
                )
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun gpsToLocValues(gps: EspMessage.Gps, now: Date = Date()): LocValues {
        val locateStatus = gps.fix > 0 && !(gps.lat == 0.0 && gps.lon == 0.0)
        return LocValues(
            rawValue = gps.raw,
            locateStatus = locateStatus,
            utcTime = parseUtc(gps.utc),
            longitude = gps.lon,
            latitude = gps.lat,
            altitude = gps.alt,
            visibleSatellites = gps.satsVis,
            usingSatellites = gps.satsUsed,
            speed = gps.speedKmh,
            trueDirection = gps.course,
            magneticDirection = gps.course,
            hdop = gps.hdop,
            pdop = gps.pdop,
            vdop = gps.vdop,
            hrms = gps.hrms,
            vrms = gps.vrms,
            fixQuality = gps.fix.takeIf { it >= 0 },
            diffAgeSec = gps.diffAge,
            updateTime = now,
        )
    }

    private fun parseStringIdArray(o: JSONObject, key: String): List<String> {
        val arr = o.optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val normalized = normalizeMagChipId(arr.optString(i, ""))
                if (normalized != null) add(normalized)
            }
        }.distinct()
    }

    private fun parsePhones(o: JSONObject): List<EspPhoneDevice> {
        val arr = o.optJSONArray("phones") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim().lowercase(Locale.US)
                if (id.isEmpty()) continue
                val relay = item.optInt("r", 0) == 1 || item.optBoolean("r", false)
                if (relay) continue
                add(EspPhoneDevice(id = id, name = item.optString("name", "").trim()))
            }
        }
    }

    private fun parseRelays(o: JSONObject): List<EspRelayDevice> {
        val arr = o.optJSONArray("relays") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim().lowercase(Locale.US)
                if (id.isEmpty()) continue
                add(
                    EspRelayDevice(
                        id = id,
                        name = item.optString("name", "").trim(),
                        online = item.optBoolean("online", false),
                        mask = item.optInt("mask", 0) and 0xFF,
                    ),
                )
            }
        }
    }

    private fun parseStringList(o: JSONObject, key: String): List<String> {
        val arr = o.optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val raw = arr.optString(i, "").trim().lowercase(Locale.US)
                if (raw.isNotEmpty()) add(raw)
            }
        }.distinct()
    }

    private fun parseUtc(utc: String?): UtcTime? {
        if (utc.isNullOrBlank()) return null
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val date = fmt.parse(utc) ?: return null
            val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                time = date
            }
            UtcTime(
                year = cal.get(java.util.Calendar.YEAR) % 100,
                month = cal.get(java.util.Calendar.MONTH) + 1,
                day = cal.get(java.util.Calendar.DAY_OF_MONTH),
                hour = cal.get(java.util.Calendar.HOUR_OF_DAY),
                minute = cal.get(java.util.Calendar.MINUTE),
                second = cal.get(java.util.Calendar.SECOND),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun line(type: String, extras: Map<String, Any> = emptyMap()): String {
        val o = JSONObject()
        o.put("v", PROTOCOL_VERSION)
        o.put("t", type)
        for ((k, v) in extras) {
            o.put(k, v)
        }
        return o.toString() + "\n"
    }

    private val SECRET_FIELD = Regex("\"(huPsk|apPsk|psk)\"\\s*:\\s*\"[^\"]*\"")
}

data class EspPhoneDevice(
    val id: String,
    val name: String,
    val kind: String = "",
    val rssi: Int = 0,
)

/** Paired BLE relay board from `bleStatus.relays` (fw 0.13+). */
data class EspRelayDevice(
    val id: String,
    val name: String,
    val online: Boolean = false,
    val mask: Int = 0,
)

sealed class EspMessage {
    data class Hello(
        val fw: String,
        val gpioInCount: Int,
        val relayCount: Int,
        val gnss: Boolean = false,
        val gnssChip: String? = null,
        val gnssModel: String? = null,
        val um980: Boolean,
        val baud: Int = 115200,
        val can: Boolean = false,
        val canBackend: String? = null,
        val canBaud: Int = 0,
        val canLight: Boolean = false,
        val mag: Boolean = false,
        val magChip: String? = null,
        val magSeen: List<String> = emptyList(),
        /** Firmware advertises magnetometer protocol (`mag` / `magChip` in hello). */
        val magSupported: Boolean = false,
        /** Firmware advertises Shelly Blu / BTHome BLE observer. */
        val ble: Boolean = false,
        val bleOn: Boolean = false,
        val bleMacs: List<String> = emptyList(),
        /** Firmware 0.11+ accepts BTHome keys (encrypted Shelly BLU). */
        val bleKey: Boolean = false,
        /** Firmware 0.9+ SoftAP router. */
        val ap: Boolean = false,
        /** Firmware 0.10+ phone companion channel. */
        val phone: Boolean = false,
        /** Firmware 0.13+ BLE relay boards on the phone service. */
        val bleRelay: Boolean = false,
        /**
         * This hello reply is followed by a `relay` snapshot (fw 0.14.1+).
         * Absent on older firmware, including 0.14.0 builds that do not send it.
         */
        val relayHello: Boolean = false,
    ) : EspMessage()

    data class Heartbeat(val uptimeMs: Long) : EspMessage()

    data class Gps(
        val fix: Int,
        val lat: Double,
        val lon: Double,
        val alt: Double,
        val speedKmh: Float,
        val course: Float,
        val satsUsed: Int,
        val satsVis: Int,
        val utc: String?,
        val hdop: Float? = null,
        val pdop: Float? = null,
        val vdop: Float? = null,
        val hrms: Float? = null,
        val vrms: Float? = null,
        /** Age of DGPS/RTK corrections from GGA, seconds. */
        val diffAge: Float? = null,
        val raw: String,
    ) : EspMessage()

    data class Gpio(val mask: Int, val ms: Long) : EspMessage()

    data class GpioEvent(val channel: Int, val level: Boolean, val ms: Long) : EspMessage()

    data class Relay(
        val mask: Int,
        /** Held state. Null on firmware that only reports the driven mask. */
        val latched: Int? = null,
        val pulse: Int = 0,
    ) : EspMessage()

    data class Um980Rsp(
        val cmd: String,
        val lines: List<String>,
        val ok: Boolean,
    ) : EspMessage()

    data class Um980Baud(
        val baud: Int,
        val ok: Boolean,
    ) : EspMessage()

    data object RebootAck : EspMessage()

    data class OtaAck(
        val phase: String,
        val offset: Long,
        val ok: Boolean,
        val err: String?,
    ) : EspMessage()

    data class OtaDone(
        val ok: Boolean,
        val err: String?,
    ) : EspMessage()

    data class Um980BridgeAck(
        val phase: String,
        val ok: Boolean,
        val err: String?,
    ) : EspMessage()

    data class CanAck(
        val phase: String,
        val ok: Boolean,
        val err: String?,
    ) : EspMessage()

    data class CanBaud(
        val baud: Int,
        val ok: Boolean,
    ) : EspMessage()

    data class CanRx(
        val frame: CanFrame,
    ) : EspMessage()

    data class Mag(
        val chip: String,
        val hx: Float,
        val hy: Float,
        val hz: Float,
        val headingDeg: Float,
        val fs: Float,
        val ok: Boolean,
    ) : EspMessage()

    data class MagChip(
        val chip: String,
        val ok: Boolean,
        val mag: Boolean,
        val seen: List<String> = emptyList(),
    ) : EspMessage()

    data class BleBtn(
        val mac: String,
        val btn: Int,
        val act: String,
        val bat: Int = -1,
        val rssi: Int = 0,
        val ms: Long = 0L,
    ) : EspMessage()

    data class BleStatus(
        val on: Boolean,
        val learn: Boolean,
        val macs: List<String> = emptyList(),
        /** Remotes with a BTHome key; their plain frames are dropped. */
        val keyed: List<String> = emptyList(),
        val lastBat: Int = -1,
        val lastRssi: Int = 0,
        val lastMac: String? = null,
        val phoneLearn: Boolean = false,
        val phones: List<EspPhoneDevice> = emptyList(),
        val relays: List<EspRelayDevice> = emptyList(),
        /** fw 0.14.2+ chunked bleStatus: only apply fields whose JSON keys were present. */
        val hasOn: Boolean = true,
        val hasLearn: Boolean = true,
        val hasPhoneLearn: Boolean = true,
        val hasMacs: Boolean = true,
        val hasKeyed: Boolean = true,
        val hasPhones: Boolean = true,
        val hasRelays: Boolean = true,
    ) : EspMessage()

    data class PhonePair(
        val id: String,
        val name: String,
        val kind: String = "phone",
        val rssi: Int = 0,
    ) : EspMessage()

    /** `v` is not the version this build speaks. The line is not applied. */
    data class UnsupportedProtocol(val version: Int) : EspMessage()

    data class PhoneCmd(
        val id: String,
        val op: Int,
        val seat: Int,
        val arg: Int,
    ) : EspMessage()

    data object PhoneSnapReq : EspMessage()

    /**
     * Relay board state report. flags: bit0 applied (answers a command), bit1 restored
     * at boot, bit2 pulse running.
     */
    data class RelayDev(
        val id: String,
        val mask: Int,
        val flags: Int = 0,
        val uptimeS: Int = 0,
    ) : EspMessage()

    data class BleSeen(
        val mac: String,
        val rssi: Int = 0,
        val ms: Long = 0L,
    ) : EspMessage()

    data class BleAck(
        val phase: String,
        val ok: Boolean,
        val err: String? = null,
        /** Matches relayDevSet "req". Null when the companion did not echo one. */
        val req: Int? = null,
    ) : EspMessage()

    data class ApStatus(
        val on: Boolean,
        val sta: Boolean,
        val ssid: String,
        val password: String,
        val ip: String,
        val freqMhz: Int,
        val channel: Int,
        val huIp: String,
        val panelPort: Int,
    ) : EspMessage()
}

data class CanFilterSpec(
    val id: Int,
    val mask: Int? = null,
    val ext: Boolean = false,
)

data class CanFrame(
    val id: Int,
    val ext: Boolean,
    val rtr: Boolean = false,
    val data: ByteArray,
    val tx: Boolean = false,
) {
    val dlc: Int get() = data.size.coerceIn(0, 8)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CanFrame) return false
        return id == other.id &&
            ext == other.ext &&
            rtr == other.rtr &&
            tx == other.tx &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var h = id
        h = 31 * h + ext.hashCode()
        h = 31 * h + rtr.hashCode()
        h = 31 * h + tx.hashCode()
        h = 31 * h + data.contentHashCode()
        return h
    }
}

/**
 * Accumulates USB chunks into OTA/light binary frames:
 * `0xA5 0x5A | u16be len | payload | u32be crc32(payload)`.
 */
class EspOtaFrameDecoder(
    private val maxPayload: Int = EspCompanionProtocol.OTA_CHUNK_MAX,
) {
    private val buf = ByteArray(4 + maxPayload + 4)
    private var len: Int = 0

    fun reset() {
        len = 0
    }

    fun push(chunk: ByteArray, offset: Int = 0, length: Int = chunk.size): List<ByteArray> {
        val out = ArrayList<ByteArray>(2)
        var i = offset
        val end = (offset + length).coerceAtMost(chunk.size)
        while (i < end) {
            val b = chunk[i]
            i++
            if (len == 0) {
                if (b == OTA_MAGIC0) {
                    buf[0] = b
                    len = 1
                }
                continue
            }
            if (len == 1) {
                if (b == OTA_MAGIC1) {
                    buf[1] = b
                    len = 2
                } else if (b == OTA_MAGIC0) {
                    buf[0] = b
                    len = 1
                } else {
                    len = 0
                }
                continue
            }
            if (len >= buf.size) {
                len = 0
                continue
            }
            buf[len] = b
            len++
            if (len < 4) continue
            val plen = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            if (plen <= 0 || plen > maxPayload) {
                len = 0
                continue
            }
            val need = 4 + plen + 4
            if (len < need) continue
            val payload = buf.copyOfRange(4, 4 + plen)
            val crcOff = 4 + plen
            val got = ((buf[crcOff].toLong() and 0xFF) shl 24) or
                ((buf[crcOff + 1].toLong() and 0xFF) shl 16) or
                ((buf[crcOff + 2].toLong() and 0xFF) shl 8) or
                (buf[crcOff + 3].toLong() and 0xFF)
            val expect = EspCompanionProtocol.crc32Ieee(payload)
            if (got == expect) {
                out += payload
            }
            len = 0
        }
        return out
    }

    private companion object {
        private val OTA_MAGIC0: Byte = 0xA5.toByte()
        private val OTA_MAGIC1: Byte = 0x5A.toByte()
    }
}
