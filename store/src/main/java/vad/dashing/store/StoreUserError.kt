package vad.dashing.store

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException
import org.json.JSONException

/** Where a failure happened — picks the matching plain-language [StoreErrors] key. */
enum class StoreErrorContext {
    CATALOG,
    MANIFEST,
    DOWNLOAD,
    INSTALL,
    GENERIC,
}

/**
 * Maps exceptions to [StoreErrors] keys for the UI.
 * Technical detail stays in logs; the UI only sees stable keys.
 */
object StoreUserError {
    private val KNOWN_KEYS: Set<String> = setOf(
        StoreErrors.NETWORK_UNAVAILABLE,
        StoreErrors.PHONE_APK_NOT_FOR_HU,
        StoreErrors.DOWNLOADS_PERMISSION,
        StoreErrors.NO_ACTIVITY,
        StoreErrors.CHECKSUM_MISMATCH,
        StoreErrors.PACKAGE_MISMATCH,
        StoreErrors.CERT_MISMATCH,
        StoreErrors.CERT_UNREADABLE,
        StoreErrors.CERT_CONFLICTS_INSTALLED,
        StoreErrors.APK_MISSING,
        StoreErrors.DOWNLOADS_WRITE_FAILED,
        StoreErrors.FILE_CHECKSUM_MISMATCH,
        StoreErrors.FILE_WRITE_FAILED,
        StoreErrors.CATALOG_UNAVAILABLE,
        StoreErrors.CATALOG_PARSE,
        StoreErrors.DOWNLOAD_FAILED,
        StoreErrors.DOWNLOAD_TIMEOUT,
        StoreErrors.APP_INFO_UNAVAILABLE,
        StoreErrors.APP_INFO_PARSE,
        StoreErrors.APP_INFO_EMPTY,
        StoreErrors.GENERIC,
    )

    fun keyOf(error: Throwable, context: StoreErrorContext = StoreErrorContext.GENERIC): String {
        knownKeyInChain(error)?.let { return it }
        if (isTimeout(error)) return StoreErrors.DOWNLOAD_TIMEOUT
        if (isConnectivityFailure(error)) {
            return when (context) {
                StoreErrorContext.CATALOG -> StoreErrors.CATALOG_UNAVAILABLE
                StoreErrorContext.MANIFEST -> StoreErrors.APP_INFO_UNAVAILABLE
                StoreErrorContext.DOWNLOAD -> StoreErrors.DOWNLOAD_FAILED
                else -> StoreErrors.NETWORK_UNAVAILABLE
            }
        }
        if (isParseFailure(error)) {
            return when (context) {
                StoreErrorContext.CATALOG -> StoreErrors.CATALOG_PARSE
                StoreErrorContext.MANIFEST -> StoreErrors.APP_INFO_PARSE
                else -> StoreErrors.GENERIC
            }
        }
        return when (context) {
            StoreErrorContext.CATALOG -> StoreErrors.CATALOG_UNAVAILABLE
            StoreErrorContext.MANIFEST -> StoreErrors.APP_INFO_UNAVAILABLE
            StoreErrorContext.DOWNLOAD -> StoreErrors.DOWNLOAD_FAILED
            StoreErrorContext.INSTALL -> StoreErrors.GENERIC
            StoreErrorContext.GENERIC -> StoreErrors.GENERIC
        }
    }

    fun isKnownKey(message: String?): Boolean =
        !message.isNullOrBlank() && message in KNOWN_KEYS

    private fun knownKeyInChain(error: Throwable): String? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            val message = current.message?.takeIf { it.isNotBlank() }
            if (message != null && message in KNOWN_KEYS) return message
            current = current.cause
            depth++
        }
        return null
    }

    private fun isTimeout(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            when (current) {
                is SocketTimeoutException,
                is TimeoutException,
                -> return true
                is InterruptedIOException -> {
                    val message = current.message.orEmpty().lowercase()
                    if (message.contains("timeout") || message.contains("timed out")) return true
                }
                else -> {
                    val message = current.message.orEmpty().lowercase()
                    if (message.contains("timeout") || message.contains("timed out")) return true
                }
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun isConnectivityFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            when (current) {
                is UnknownHostException,
                is ConnectException,
                is NoRouteToHostException,
                -> return true
                is SocketException -> return true
                else -> Unit
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun isParseFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is JSONException) return true
            val message = current.message.orEmpty().lowercase()
            if (message.contains("json") &&
                (message.contains("parse") || message.contains("end of input") ||
                    message.contains("unterminated") || message.contains("not a json"))
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}
