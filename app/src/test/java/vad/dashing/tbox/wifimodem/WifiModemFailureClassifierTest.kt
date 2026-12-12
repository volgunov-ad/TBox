package vad.dashing.tbox.wifimodem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class WifiModemFailureClassifierTest {

    @Test
    fun zteWrongPasswordIsAuthFailed() {
        val e = ZteGoformException("login rejected (wrong password?): result=3 body={\"result\":\"3\"}")
        assertEquals(WifiModemLinkStatus.AUTH_FAILED, WifiModemFailureClassifier.classify(e))
        assertTrue(WifiModemFailureClassifier.isAuthFailure(e))
    }

    @Test
    fun olaxWrongPasswordIsAuthFailed() {
        val e = OlaxReqprocException("login rejected (wrong password?): result=3 body={\"result\":\"3\"}")
        assertEquals(WifiModemLinkStatus.AUTH_FAILED, WifiModemFailureClassifier.classify(e))
        assertTrue(WifiModemFailureClassifier.isAuthFailure(e))
    }

    @Test
    fun genericAuthFailMessageIsAuthFailed() {
        val e = RuntimeException("auth failed for admin")
        assertEquals(WifiModemLinkStatus.AUTH_FAILED, WifiModemFailureClassifier.classify(e))
    }

    @Test
    fun sessionExpiredIsNotAuthFailed() {
        val e = ZteGoformException("session expired (not login)")
        assertEquals(WifiModemLinkStatus.ERROR, WifiModemFailureClassifier.classify(e))
        assertFalse(WifiModemFailureClassifier.isAuthFailure(e))
    }

    @Test
    fun huaweiHttpAndSessionErrorsAreNotAuthFailed() {
        assertEquals(
            WifiModemLinkStatus.ERROR,
            WifiModemFailureClassifier.classify(HuaweiHilinkException("GET /api/device/information HTTP 401")),
        )
        assertEquals(
            WifiModemLinkStatus.ERROR,
            WifiModemFailureClassifier.classify(
                HuaweiHilinkException("GET /api/monitoring/status error XML: <error><code>125002</code></error>"),
            ),
        )
        assertFalse(
            WifiModemFailureClassifier.isAuthFailure(
                HuaweiHilinkException("SesTokInfo missing SesInfo/TokInfo"),
            ),
        )
    }

    @Test
    fun connectTimeoutIsUnreachable() {
        assertEquals(
            WifiModemLinkStatus.UNREACHABLE,
            WifiModemFailureClassifier.classify(ConnectException("failed to connect to /192.168.0.1")),
        )
        assertEquals(
            WifiModemLinkStatus.UNREACHABLE,
            WifiModemFailureClassifier.classify(SocketTimeoutException("timeout")),
        )
    }

    @Test
    fun authFailedUsesAtLeastThirtySecondBackoff() {
        assertEquals(
            30_000L,
            WifiModemFailureClassifier.nextPollDelayMs(
                WifiModemLinkStatus.AUTH_FAILED,
                normalIntervalMs = 5_000L,
            ),
        )
    }

    @Test
    fun authFailedDoesNotShortenConfiguredInterval() {
        assertEquals(
            60_000L,
            WifiModemFailureClassifier.nextPollDelayMs(
                WifiModemLinkStatus.AUTH_FAILED,
                normalIntervalMs = 60_000L,
            ),
        )
    }

    @Test
    fun okUnreachableErrorUseNormalInterval() {
        val normal = 5_000L
        for (status in listOf(
            WifiModemLinkStatus.OK,
            WifiModemLinkStatus.IDLE,
            WifiModemLinkStatus.UNREACHABLE,
            WifiModemLinkStatus.ERROR,
        )) {
            assertEquals(
                status.name,
                normal,
                WifiModemFailureClassifier.nextPollDelayMs(status, normalIntervalMs = normal),
            )
        }
    }

    @Test
    fun emptyPasswordSuccessPathNeverClassifiedAsAuthFailed() {
        // Successful LOGIN with blank password is not an exception; classifier is unused.
        // Guard: blank-password success messages must not look like auth failure if mis-routed.
        assertFalse(
            WifiModemFailureClassifier.isAuthFailure(
                RuntimeException("login ok result=0"),
            ),
        )
        assertEquals(
            5_000L,
            WifiModemFailureClassifier.nextPollDelayMs(
                WifiModemLinkStatus.OK,
                normalIntervalMs = 5_000L,
            ),
        )
    }
}
