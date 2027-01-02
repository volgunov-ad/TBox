package vad.dashing.camd

/**
 * Classifies dashcam segment open/write failures and decides when to stop the
 * create-every-~3s skip loop. Persistent media I/O ([isMediaIoFailure]) parks
 * immediately; other failures park after [MAX_TRANSIENT_FAILURES] in a row.
 * Pure logic — unit-tested without Android / MediaMuxer.
 */
internal object RecorderSegmentFault {
    /** Transient (non-EIO) skips before parking like a media wait. */
    const val MAX_TRANSIENT_FAILURES = 3

    /** Backoff between transient segment skips (keeps prior 0.9.1 behaviour). */
    const val TRANSIENT_BACKOFF_MS = 3_000L

    /** Park poll while waiting for media / after I/O fault (same as folder wait). */
    const val MEDIA_WAIT_MS = 5_000L

    /**
     * True for open/write failures that mean the volume or folder is unhealthy
     * (EIO, ENOSPC, generic I/O / open failed) — not a one-off muxer glitch.
     */
    fun isMediaIoFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (looksLikeMediaIo(current.message) || looksLikeMediaIo(current.toString())) {
                return true
            }
            // android.system.ErrnoException exposes errno; avoid a hard dependency here.
            val errno = runCatching {
                current!!.javaClass.getField("errno").getInt(current)
            }.getOrNull()
            if (errno != null && (errno == ERRNO_EIO || errno == ERRNO_ENOSPC || errno == ERRNO_EROFS)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    fun shouldPark(consecutiveFailures: Int, mediaIo: Boolean): Boolean =
        mediaIo || consecutiveFailures >= MAX_TRANSIENT_FAILURES

    /**
     * RU line under the recorder switch / in STATUS-facing message while parked.
     * Keeps the technical detail for logcat readers without looking like “сегмент пропущен”.
     */
    fun waitingMessage(inputId: Int, mediaIo: Boolean, detail: String): String {
        val short = detail.trim().ifBlank { "ошибка записи" }
        return if (mediaIo) {
            "камера $inputId: ошибка носителя — смените папку или флешку ($short)"
        } else {
            "камера $inputId: запись на носитель не удаётся — жду носитель ($short)"
        }
    }

    /** Skip-loop message while still retrying transient failures (status stays RECORDING). */
    fun skipMessage(inputId: Int, detail: String): String =
        "камера $inputId: сегмент пропущен — ${detail.trim().ifBlank { "ошибка сегмента" }}"

    private fun looksLikeMediaIo(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.lowercase()
        return "eio" in lower ||
            "enospc" in lower ||
            "erofs" in lower ||
            "i/o error" in lower ||
            "io error" in lower ||
            "i/o-ошибк" in lower ||
            "open failed" in lower ||
            "no space" in lower ||
            "read-only file system" in lower
    }

    // Linux/Android errno values (OsConstants) — kept numeric for JVM unit tests.
    private const val ERRNO_EIO = 5
    private const val ERRNO_ENOSPC = 28
    private const val ERRNO_EROFS = 30
}
