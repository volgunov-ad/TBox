package vad.dashing.tbox.crt

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import vad.dashing.tbox.toHexString

/**
 * One CRT request: [cmd] is the MCI command byte, [payload] is the body after it.
 * On CRT 3.3.9 the handler accepts `0x01…0x3F` (`yds_crt_MsgHandler`); `0x46`/`0x47` are invalid.
 */
internal data class CrtCommand(val cmd: Int, val payload: ByteArray) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CrtCommand) return false
        return cmd == other.cmd && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int = 31 * cmd + payload.contentHashCode()
}

/** Chip on the Experiments tab. [hex] is what the field is filled with; it is not sent by itself. */
internal data class CrtCommandPreset(val id: String, val hex: String)

internal val CRT_COMMAND_PRESETS: List<CrtCommandPreset> = listOf(
    CrtCommandPreset("version", "01 00 00"),
    CrtCommandPreset("did_sw", "12 00 00 01 04"),
    CrtCommandPreset("did_hw", "12 00 00 01 05"),
    CrtCommandPreset("did_vin", "12 00 00 01 0F"),
    CrtCommandPreset("pow", "10 01 01"),
    CrtCommandPreset("can", "15 01 02"),
    CrtCommandPreset("cycle", "16 01 01"),
    CrtCommandPreset("hdm", "14 03 00"),
    CrtCommandPreset("ble", "2A 05"),
    CrtCommandPreset("reboot", "2B 02"),
)

internal const val CRT_COMMAND_MAX_BYTES = 256

internal fun formatCrtCommand(command: CrtCommand): String {
    val head = "%02X".format(command.cmd)
    if (command.payload.isEmpty()) return head
    return "$head ${toHexString(command.payload)}"
}

/**
 * First token is the CRT command byte, the rest is the payload.
 * Separators are whitespace or commas. A token may carry a `0x` prefix.
 */
internal fun parseCrtCommand(raw: String): Result<CrtCommand> {
    val tokens = raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return Result.failure(IllegalStateException("empty"))
    if (tokens.size > CRT_COMMAND_MAX_BYTES) {
        return Result.failure(
            IllegalStateException("expected at most $CRT_COMMAND_MAX_BYTES bytes, got ${tokens.size}"),
        )
    }
    val bytes = try {
        tokens.map { token ->
            val hex = token.removePrefix("0x").removePrefix("0X")
            require(hex.length in 1..2) { "token '$token' is not a byte" }
            hex.toInt(16).toByte()
        }.toByteArray()
    } catch (e: NumberFormatException) {
        return Result.failure(IllegalStateException("bad hex"))
    } catch (e: IllegalArgumentException) {
        return Result.failure(IllegalStateException(e.message))
    }
    val cmd = bytes[0].toInt() and 0xFF
    val payload = if (bytes.size == 1) ByteArray(0) else bytes.copyOfRange(1, bytes.size)
    return Result.success(CrtCommand(cmd, payload))
}

/**
 * Printable tail of a CRT reply, when the body is a known text layout
 * (version `0x81`: status `00 00 00 00` then a string; GetDid `0x92`: status, `01`, DID, string).
 */
internal fun crtReplyText(cmd: Int, payload: ByteArray): String? {
    val body = when (cmd and 0xFF) {
        0x81 -> textAfterStatus(payload) ?: return null
        0x92 -> {
            if (payload.size < 7 || payload[4] != 0x01.toByte()) return null
            payload.copyOfRange(6, payload.size)
        }
        else -> return null
    }
    val text = body.toString(Charsets.UTF_8).trimEnd('\u0000').trim()
    if (text.isEmpty() || text.any { it.code !in 32..126 }) return null
    return text
}

private fun textAfterStatus(payload: ByteArray): ByteArray? {
    if (payload.size < 5) return null
    if (!payload.copyOfRange(0, 4).contentEquals(byteArrayOf(0, 0, 0, 0))) return null
    return payload.copyOfRange(4, payload.size)
}

/** Last CRT reply that matches a command armed from the Experiments tab. */
internal object CrtCommandTrace {
    data class Reply(
        val requestCmd: Int,
        val responseCmd: Int,
        val payloadHex: String,
        val text: String?,
        val atMs: Long,
    )

    private val _reply = MutableStateFlow<Reply?>(null)
    val reply: StateFlow<Reply?> = _reply.asStateFlow()

    private val lock = Any()
    private var armedCmd: Int = -1
    private var armedUntilMs: Long = 0L

    fun arm(cmd: Int, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            armedCmd = cmd and 0xFF
            armedUntilMs = nowMs + WAIT_MS
            _reply.value = null
        }
    }

    /**
     * CRT answers with the request command plus `0x80` (`0x01` → `0x81`, `0x12` → `0x92`).
     * A packet with the request command itself is accepted too.
     */
    fun onResponse(cmd: Int, payload: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        val reply = synchronized(lock) {
            val want = armedCmd
            if (want < 0 || nowMs > armedUntilMs) return
            val got = cmd and 0xFF
            if (got != want && got != (want or 0x80)) return
            armedCmd = -1
            val shown = if (payload.size > REPLY_HEX_BYTES) payload.copyOf(REPLY_HEX_BYTES) else payload
            val hex = toHexString(shown) + if (payload.size > REPLY_HEX_BYTES) {
                " … (${payload.size} B)"
            } else {
                ""
            }
            Reply(
                requestCmd = want,
                responseCmd = got,
                payloadHex = hex,
                text = crtReplyText(got, payload),
                atMs = nowMs,
            )
        }
        _reply.value = reply
    }

    internal fun resetForTest() {
        synchronized(lock) {
            armedCmd = -1
            armedUntilMs = 0L
            _reply.value = null
        }
    }

    const val WAIT_MS = 5_000L
    private const val REPLY_HEX_BYTES = 64
}
