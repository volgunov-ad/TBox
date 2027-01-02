package vad.dashing.camd

internal data class SnapShot(
    val path: String,
    val bytes: Long,
    val width: Int,
    val height: Int,
    val timeMs: Long,
)

internal object SnapReply {
    fun shotToken(shot: SnapShot): String =
        "${shot.path}|${shot.bytes}|${shot.width}x${shot.height}|${shot.timeMs}"

    fun success(
        req: Int,
        inputId: Int,
        shots: List<SnapShot>,
        total: Int,
        partialError: String? = null,
    ): String {
        val n = shots.size
        val state = if (partialError != null && n in 1 until total) "partial" else "shot"
        val error = if (state == "partial") " error=$partialError" else ""
        val body = shots.joinToString(",") { shotToken(it) }
        return "OK state=$state req=$req input=$inputId n=$n total=$total ttl=${SnapLimits.TTL_SEC}$error shots=$body"
    }

    fun error(code: String): String = "OK state=error error=$code"

    fun reqOf(reply: String): Int? {
        val token = reply.split(' ').firstOrNull { it.startsWith("req=") } ?: return null
        return token.removePrefix("req=").toIntOrNull()
    }
}
