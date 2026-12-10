package vad.dashing.tbox.wifimodem

/**
 * Maps Wi‑Fi modem HTTP exceptions to [WifiModemLinkStatus].
 *
 * Auth-failed is reserved for rejected LOGIN / wrong-password style errors
 * (ZTE goform / Olax reqproc). A blank password that the modem accepts as
 * anonymous/no-auth is a successful poll — never classified here.
 */
object WifiModemFailureClassifier {

    fun isAuthFailure(e: Throwable): Boolean =
        classify(e) == WifiModemLinkStatus.AUTH_FAILED

    fun classify(e: Throwable): WifiModemLinkStatus {
        val msg = e.message.orEmpty().lowercase()
        return when {
            "login rejected" in msg ||
                "wrong password" in msg ||
                ("auth" in msg && "fail" in msg) -> WifiModemLinkStatus.AUTH_FAILED
            msg.contains("failed to connect") ||
                msg.contains("timeout") ||
                msg.contains("unreachable") ||
                msg.contains("unable to resolve") ||
                msg.contains("network is unreachable") ||
                msg.contains("econnrefused") ||
                msg.contains("socket") -> WifiModemLinkStatus.UNREACHABLE
            e is java.net.UnknownHostException ||
                e is java.net.ConnectException ||
                e is java.net.SocketTimeoutException ||
                e is java.io.InterruptedIOException -> WifiModemLinkStatus.UNREACHABLE
            else -> WifiModemLinkStatus.ERROR
        }
    }

    /**
     * Delay before the next poll/login attempt.
     * Auth-failed waits at least [AUTH_FAILED_BACKOFF_MS] so repeated LOGIN does not lock
     * the modem, but never shorter than the configured poll interval (e.g. 60 s stays 60 s).
     * Successful empty/anonymous login never reaches this path (caller uses OK + normal interval).
     */
    fun nextPollDelayMs(
        linkStatus: WifiModemLinkStatus,
        normalIntervalMs: Long,
        authFailedBackoffMs: Long = AUTH_FAILED_BACKOFF_MS,
    ): Long =
        if (linkStatus == WifiModemLinkStatus.AUTH_FAILED) {
            maxOf(authFailedBackoffMs, normalIntervalMs)
        } else {
            normalIntervalMs
        }

    const val AUTH_FAILED_BACKOFF_MS = 30_000L
}
