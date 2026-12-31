package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Test
import vad.dashing.rootsvc.policy.VdPushPolicy

class VdPushPolicyTest {
    @Test
    fun okReturnsOk() {
        val kind = VdPushPolicy.classifyResponse("OK\n")
        assertEquals(VdPushPolicy.Kind.OK, kind)
        assertEquals(VdPushPolicy.Next.RETURN_OK, VdPushPolicy.afterPush(kind, 0))
    }

    @Test
    fun deadBinderAndSocketRestartOnce() {
        assertEquals(
            VdPushPolicy.Next.RESTART_RETRY,
            VdPushPolicy.afterPush(VdPushPolicy.classifyResponse("ERR DeadObjectException"), 0),
        )
        assertEquals(
            VdPushPolicy.Next.RESTART_RETRY,
            VdPushPolicy.afterPush(VdPushPolicy.classifyResponse("ERR DeadSystemException"), 0),
        )
        assertEquals(
            VdPushPolicy.Next.RESTART_RETRY,
            VdPushPolicy.afterPush(VdPushPolicy.classifySocketFailure(false), 0),
        )
    }

    @Test
    fun iamNullWaitsRatherThanImmediateKill() {
        val kind = VdPushPolicy.classifyResponse("ERR iam_null")
        assertEquals(VdPushPolicy.Kind.IAM_NULL, kind)
        assertEquals(VdPushPolicy.Next.WAIT_IAM, VdPushPolicy.afterPush(kind, 0))
    }

    @Test
    fun firstTimeoutDoesNotRestartSecondDoes() {
        val kind = VdPushPolicy.classifySocketFailure(true)
        assertEquals(VdPushPolicy.Kind.TIMEOUT, kind)
        assertEquals(VdPushPolicy.Next.FIRST_TIMEOUT, VdPushPolicy.afterPush(kind, 1))
        assertEquals(VdPushPolicy.Next.SECOND_TIMEOUT_RESTART, VdPushPolicy.afterPush(kind, 2))
    }

    @Test
    fun android9LocalSocketTryAgainIsReadTimeout() {
        val err = java.io.IOException("Try again")
        assertEquals(true, VdPushPolicy.isReadTimeout(err))
        assertEquals(true, VdPushPolicy.isReadTimeout(java.io.IOException("EAGAIN")))
        val kind = VdPushPolicy.classifySocketFailure(VdPushPolicy.isReadTimeout(err))
        assertEquals(VdPushPolicy.Kind.TIMEOUT, kind)
        assertEquals(VdPushPolicy.Next.FIRST_TIMEOUT, VdPushPolicy.afterPush(kind, 1))
        assertEquals(
            VdPushPolicy.Next.RESTART_RETRY,
            VdPushPolicy.afterPush(
                VdPushPolicy.classifySocketFailure(
                    VdPushPolicy.isReadTimeout(java.io.IOException("Connection refused")),
                ),
                0,
            ),
        )
    }

    @Test
    fun providerAndHolderErrorsAreReturned() {
        val providerDead = VdPushPolicy.classifyResponse("ERR provider_dead")
        assertEquals(VdPushPolicy.Kind.PROVIDER_DEAD, providerDead)
        assertEquals(VdPushPolicy.Next.RETURN_ERROR, VdPushPolicy.afterPush(providerDead, 0))
        for (reply in listOf(
            "ERR holder_null",
            "ERR provider_null",
            "ERR IllegalArgumentException",
            "ERR push_failed",
        )) {
            val kind = VdPushPolicy.classifyResponse(reply)
            assertEquals(reply, VdPushPolicy.Kind.OTHER, kind)
            assertEquals(reply, VdPushPolicy.Next.RETURN_ERROR, VdPushPolicy.afterPush(kind, 0))
        }
    }
}
