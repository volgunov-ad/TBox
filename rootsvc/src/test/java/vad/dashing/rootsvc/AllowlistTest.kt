package vad.dashing.rootsvc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.client.Allowlist
import vad.dashing.rootsvc.client.RootSvcProtocol

class AllowlistTest {
    @Test
    fun ourPackagesGetScriptRun() {
        val caps = Allowlist.capsForPackages(listOf(Allowlist.PKG_CAMD))
        assertTrue(caps.contains(RootSvcProtocol.CMD_SCRIPT_RUN))
        assertTrue(caps.contains(RootSvcProtocol.CMD_SVC_CTL))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_TBOX), RootSvcProtocol.CMD_SCRIPT_RUN))
    }

    @Test
    fun monitorGetsStatusAndAdminRestart() {
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_TBOX), RootSvcProtocol.CMD_STATUS))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_TBOX), RootSvcProtocol.CMD_ADMIN_RESTART))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_STATUS))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_ADMIN_RESTART))
    }

    @Test
    fun dclGetsScriptRunAndWindowCaps() {
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_SCRIPT_RUN))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_USB_UNLOCK))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_WM_LIST))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_HELPER_ENSURE))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_PKG_HIDE))
    }

    @Test
    fun dclGetsHomeButtonWindowModes() {
        for (cmd in listOf(
            RootSvcProtocol.CMD_WM_MOVE_TO_BACK,
            RootSvcProtocol.CMD_WM_SET_WINDOWING_MODE,
            RootSvcProtocol.CMD_WM_RESTORE_FREEFORM,
        )) {
            assertTrue(cmd, Allowlist.allows(listOf(Allowlist.PKG_DCL), cmd))
            assertTrue(cmd, Allowlist.allKnownCommands().contains(cmd))
        }
    }

    @Test
    fun dclGetsVdCapsWithoutAdmin() {
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_USE))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_LAUNCH))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_INPUT))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_ENSURE_AGENT))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_ADMIN))
    }

    @Test
    fun dclGetsWmForceStop() {
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_WM_FORCE_STOP))
        assertTrue(Allowlist.allKnownCommands().contains(RootSvcProtocol.CMD_WM_FORCE_STOP))
    }

    @Test
    fun camdGetsVdUseButNotVdAdmin() {
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_CAMD), RootSvcProtocol.CMD_VD_USE))
        assertTrue(Allowlist.allows(listOf(Allowlist.PKG_CAMD), RootSvcProtocol.CMD_VD_ENSURE_AGENT))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_CAMD), RootSvcProtocol.CMD_VD_ADMIN))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_CAMD), RootSvcProtocol.CMD_VD_LAUNCH))
    }

    @Test
    fun pingAlwaysAllowed() {
        assertTrue(Allowlist.allows(emptyList(), RootSvcProtocol.CMD_PING))
        assertTrue(Allowlist.allows(listOf("com.unknown.app"), RootSvcProtocol.CMD_PING))
    }

    @Test
    fun sharedUserIdIntersectionDeniesUnknownPeer() {
        val caps = Allowlist.capsForPackages(listOf(Allowlist.PKG_CAMD, "com.evil.app"))
        assertTrue(caps.isEmpty())
    }

    @Test
    fun sharedUserIdIntersectionKeepsCommonCaps() {
        val caps = Allowlist.capsForPackages(listOf(Allowlist.PKG_CAMD, Allowlist.PKG_TBOX))
        assertTrue(caps.contains(RootSvcProtocol.CMD_USB_UNLOCK))
    }
}
