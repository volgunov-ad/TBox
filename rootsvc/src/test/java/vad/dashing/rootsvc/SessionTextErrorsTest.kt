package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import vad.dashing.rootsvc.client.Allowlist
import vad.dashing.rootsvc.client.ForceStopPolicy
import vad.dashing.rootsvc.client.RootSvcProtocol
import vad.dashing.rootsvc.client.SessionTextErrors

class SessionTextErrorsTest {
    @Test
    fun errLauncherMapsToForbiddenWithLauncherMsg() {
        val mapped = SessionTextErrors.mapError("ERR launcher")
        assertNotNull(mapped)
        assertEquals(RootSvcProtocol.ERR_FORBIDDEN, mapped!!.err)
        assertEquals("launcher", mapped.msg)
    }

    @Test
    fun forceStopOfDclIsForbiddenLauncher() {
        val reply = ForceStopPolicy.rejectReply(Allowlist.PKG_DCL)!!.trim()
        val mapped = SessionTextErrors.mapError(reply)
        assertNotNull(mapped)
        assertEquals(RootSvcProtocol.ERR_FORBIDDEN, mapped!!.err)
        assertEquals("launcher", mapped.msg)
    }

    @Test
    fun forceStopOfProtectedPackagesIsForbidden() {
        for (pkg in listOf(
            Allowlist.PKG_ROOTSVC,
            "com.wt.launcher3",
            "com.android.systemui",
        )) {
            val reply = ForceStopPolicy.rejectReply(pkg)!!.trim()
            val mapped = SessionTextErrors.mapError(reply)
            assertNotNull(pkg, mapped)
            assertEquals(pkg, RootSvcProtocol.ERR_FORBIDDEN, mapped!!.err)
        }
    }

    @Test
    fun otherErrCodesUnchanged() {
        val forbidden = SessionTextErrors.mapError("ERR forbidden")!!
        assertEquals(RootSvcProtocol.ERR_FORBIDDEN, forbidden.err)
        assertEquals("forbidden", forbidden.msg)

        val badArgs = SessionTextErrors.mapError("ERR bad_args taskId")!!
        assertEquals(RootSvcProtocol.ERR_BAD_ARGS, badArgs.err)
        assertEquals("bad_args taskId", badArgs.msg)

        val failed = SessionTextErrors.mapError("ERR bounds")!!
        assertEquals(RootSvcProtocol.ERR_FAILED, failed.err)
        assertEquals("bounds", failed.msg)
    }

    @Test
    fun okAndNonErrReturnNull() {
        assertNull(SessionTextErrors.mapError("OK"))
        assertNull(SessionTextErrors.mapError("OK 16"))
        assertNull(SessionTextErrors.mapError(null))
    }
}
