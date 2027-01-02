package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.client.Allowlist
import vad.dashing.rootsvc.client.RootSvcProtocol
import java.io.File

/**
 * Contract checks for dclwm v16 integration that do not need the daemon dex on the test classpath.
 * Parcel/Session behavioral suites belong with daemon fixtures when DCL SessionTest is provided.
 */
class DclwmProtocolTest {
    @Test
    fun protocolSourcePinnedToV16AndRootsvcPaths() {
        val protocol = File("daemon/src/vad/dashing/dclwm/Protocol.java").readText()
        assertTrue(protocol.contains("VERSION = 16"))
        assertTrue(protocol.contains("SOCKET = \"dclwm\""))
        assertTrue(protocol.contains("VD_SOCKET = \"dclwm_vd\""))
        assertTrue(protocol.contains("VD_TX_PING = 1"))
        assertTrue(protocol.contains("VD_TX_FOCUS_DISPLAY = 9"))
        assertTrue(protocol.contains("ROOTSVC_DEX = ROOTSVC_DIR + \"/rootsvc.dex\""))
        assertTrue(protocol.contains("PID_FILE = ROOTSVC_DIR + \"/dclwm.pid\""))
        assertTrue(protocol.contains("VD_PID_FILE = ROOTSVC_DIR + \"/dclwm_vd.pid\""))
        assertTrue(protocol.contains("ROOTSVC_PROVIDER_AUTHORITY = \"vad.dashing.rootsvc.api\""))
        assertTrue(protocol.contains("VD_BINDER_DESCRIPTOR = \"vad.dashing.dclwm.IVdAgent\""))
    }

    @Test
    fun vdAgentIsMultiOwner() {
        val vd = File("daemon/src/vad/dashing/dclwm/VdAgent.java").readText()
        assertTrue(vd.contains("dcl_vd_u"))
        assertTrue(vd.contains("releaseAllSlotsForUid"))
        assertTrue(vd.contains("displayOwners"))
        assertTrue(vd.contains("onOwnerDied"))
        assertTrue(vd.contains("GLOBAL_VD_LIMIT"))
        assertTrue(vd.contains("ROOTSVC_PROVIDER_AUTHORITY"))
        assertTrue(vd.contains("System.exit(10)"))
        assertTrue(vd.contains("reason=dead_system_binder"))
        assertTrue(vd.contains("ERR provider_dead"))
        val pushIdx = vd.indexOf("writeResponse(client, push)")
        val exitIdx = vd.indexOf("exitDeadSystem(\"PUSH_BINDER\"")
        assertTrue(pushIdx >= 0 && exitIdx > pushIdx)
    }

    @Test
    fun helperCapsInputStreamsAndUsesRootsvcDex() {
        val helper = File("daemon/src/vad/dashing/dclwm/Helper.java").readText()
        assertTrue(helper.contains("startEmbedded"))
        assertTrue(helper.contains("MAX_INPUT_STREAMS"))
        assertTrue(helper.contains("Protocol.ROOTSVC_DEX"))
        assertTrue(helper.contains("createVdAgentSupervisor"))
        assertTrue(helper.contains("PUSH_BINDER"))
        assertTrue(helper.contains("push_timeout"))
        assertTrue(helper.contains("vdagent_kill_failed"))
        assertTrue(helper.contains("ProcIdentity.isVdAgentCmdline"))
        assertTrue(helper.contains("VdPushPolicy.isReadTimeout"))
        assertTrue(helper.contains("remainingTimeoutMs"))
        assertTrue(helper.contains("PingKind.TIMEOUT && socketAccepts()"))
    }

    @Test
    fun helloExposesVdDiagnosticsAndCaps() {
        assertEquals("1.1.3", RootSvcProtocol.SERVER_VERSION)
        assertEquals("dclwmProtocolVersion", RootSvcProtocol.HELLO_DCLWM_PROTOCOL_VERSION)
        assertEquals("vdBinderVersion", RootSvcProtocol.HELLO_VD_BINDER_VERSION)
        assertEquals("vdMultiClient", RootSvcProtocol.HELLO_VD_MULTI_CLIENT)
        assertTrue(Allowlist.allKnownCommands().contains(RootSvcProtocol.CMD_VD_USE))
        assertTrue(Allowlist.allKnownCommands().contains(RootSvcProtocol.CMD_VD_ENSURE_AGENT))
        assertFalse(Allowlist.allows(listOf(Allowlist.PKG_DCL), RootSvcProtocol.CMD_VD_ADMIN))
    }

    @Test
    fun providerManifestAuthority() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:authorities=\"vad.dashing.rootsvc.api\""))
        assertTrue(manifest.contains(".RootSvcApiProvider"))
    }
}
