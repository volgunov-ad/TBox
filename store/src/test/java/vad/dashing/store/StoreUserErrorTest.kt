package vad.dashing.store

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreUserErrorTest {
    @Test
    fun knownKeyPassthrough() {
        assertEquals(
            StoreErrors.CHECKSUM_MISMATCH,
            StoreUserError.keyOf(IOException(StoreErrors.CHECKSUM_MISMATCH)),
        )
        assertEquals(
            StoreErrors.APP_INFO_EMPTY,
            StoreUserError.keyOf(
                IOException("wrapper", IOException(StoreErrors.APP_INFO_EMPTY)),
                StoreErrorContext.MANIFEST,
            ),
        )
    }

    @Test
    fun catalogCloudHttpBecomesUnavailable() {
        val error = IOException(
            "Cloud fetchText /release/apps/catalog.json failed (auto): " +
                "Yandex Disk download failed: HTTP 404",
        )
        assertEquals(
            StoreErrors.CATALOG_UNAVAILABLE,
            StoreUserError.keyOf(error, StoreErrorContext.CATALOG),
        )
    }

    @Test
    fun downloadCloudHttpBecomesDownloadFailed() {
        val error = IOException("Mail.ru download failed: HTTP 503")
        assertEquals(
            StoreErrors.DOWNLOAD_FAILED,
            StoreUserError.keyOf(error, StoreErrorContext.DOWNLOAD),
        )
    }

    @Test
    fun timeoutMapsRegardlessOfCloudMessage() {
        assertEquals(
            StoreErrors.DOWNLOAD_TIMEOUT,
            StoreUserError.keyOf(
                SocketTimeoutException("timeout"),
                StoreErrorContext.CATALOG,
            ),
        )
        assertEquals(
            StoreErrors.DOWNLOAD_TIMEOUT,
            StoreUserError.keyOf(
                IOException("Cloud download failed", SocketTimeoutException("read timed out")),
                StoreErrorContext.DOWNLOAD,
            ),
        )
    }

    @Test
    fun connectivityMapsByContext() {
        assertEquals(
            StoreErrors.CATALOG_UNAVAILABLE,
            StoreUserError.keyOf(UnknownHostException("host"), StoreErrorContext.CATALOG),
        )
        assertEquals(
            StoreErrors.APP_INFO_UNAVAILABLE,
            StoreUserError.keyOf(ConnectException("refused"), StoreErrorContext.MANIFEST),
        )
        assertEquals(
            StoreErrors.NETWORK_UNAVAILABLE,
            StoreUserError.keyOf(ConnectException("refused"), StoreErrorContext.GENERIC),
        )
    }

    @Test
    fun parseMapsByContext() {
        assertEquals(
            StoreErrors.CATALOG_PARSE,
            StoreUserError.keyOf(JSONException("Expected '{'"), StoreErrorContext.CATALOG),
        )
        assertEquals(
            StoreErrors.APP_INFO_PARSE,
            StoreUserError.keyOf(
                IOException(StoreErrors.APP_INFO_PARSE, JSONException("bad")),
                StoreErrorContext.MANIFEST,
            ),
        )
    }

    @Test
    fun rawExceptionNeverReturnedAsKey() {
        val key = StoreUserError.keyOf(
            IOException("Yandex Disk API failed: HTTP 500"),
            StoreErrorContext.GENERIC,
        )
        assertEquals(StoreErrors.GENERIC, key)
        assertTrue(StoreUserError.isKnownKey(key))
    }
}
