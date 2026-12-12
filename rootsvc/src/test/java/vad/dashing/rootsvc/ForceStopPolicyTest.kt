package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.client.Allowlist
import vad.dashing.rootsvc.client.ForceStopPolicy

class ForceStopPolicyTest {
    @Test
    fun blocksDclLauncherAndRootsvc() {
        assertTrue(ForceStopPolicy.isForbidden(Allowlist.PKG_DCL))
        assertTrue(ForceStopPolicy.isForbidden(Allowlist.PKG_ROOTSVC))
        assertTrue(ForceStopPolicy.isForbidden("com.wt.launcher3"))
        assertTrue(ForceStopPolicy.isForbidden("com.android.launcher3"))
        assertEquals("ERR launcher\n", ForceStopPolicy.rejectReply(Allowlist.PKG_DCL))
        assertEquals("ERR forbidden\n", ForceStopPolicy.rejectReply(Allowlist.PKG_ROOTSVC))
        assertEquals("ERR forbidden\n", ForceStopPolicy.rejectReply("com.wt.launcher3"))
    }

    @Test
    fun blocksCriticalSystemPackages() {
        assertTrue(ForceStopPolicy.isForbidden("android"))
        assertTrue(ForceStopPolicy.isForbidden("com.android.systemui"))
        assertTrue(ForceStopPolicy.isForbidden("com.autopai.system.settings"))
        assertTrue(ForceStopPolicy.isForbidden("com.google.android.inputmethod.latin"))
        assertTrue(ForceStopPolicy.isForbidden("com.android.system"))
        assertTrue(ForceStopPolicy.isForbidden("com.android.system.foo"))
        assertEquals("ERR forbidden\n", ForceStopPolicy.rejectReply("com.android.systemui"))
    }

    @Test
    fun allowsOrdinaryThirdPartyPackages() {
        assertFalse(ForceStopPolicy.isForbidden("ru.rutube.app"))
        assertFalse(ForceStopPolicy.isForbidden("vad.dashing.tbox"))
        assertFalse(ForceStopPolicy.isForbidden("com.android.settings"))
        assertFalse(ForceStopPolicy.isForbidden("com.android.providers.media"))
        assertNull(ForceStopPolicy.rejectReply("ru.rutube.app"))
    }
}
