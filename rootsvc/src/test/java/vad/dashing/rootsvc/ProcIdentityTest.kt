package vad.dashing.rootsvc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.policy.ProcIdentity

class ProcIdentityTest {
    @Test
    fun parseStatWithSpacesAndParensInComm() {
        val line = "4321 (sys tem)server) S 1 4321 4321 0 -1 4194560 100 0 0 0 10 20 0 0 20 0 1 0 987654 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0"
        assertEquals(4321, ProcIdentity.parsePid(line))
        assertEquals(987654L, ProcIdentity.parseStarttime(line))
    }

    @Test
    fun reusedPidIsDifferentIdentity() {
        val a = ProcIdentity(100, 10L)
        val b = ProcIdentity(100, 99L)
        assertFalse(a.same(b))
        assertTrue(a.same(ProcIdentity(100, 10L)))
    }

    @Test
    fun cmdlineRequiresExactArgument() {
        val raw = "app_process\u0000/system/bin\u0000vad.dashing.dclwm.VdAgent\u0000".toByteArray()
        assertTrue(ProcIdentity.isVdAgentCmdline(raw))
        val spoof = "app_process\u0000/system/bin\u0000vad.dashing.dclwm.VdAgentHelper\u0000".toByteArray()
        assertFalse(ProcIdentity.isVdAgentCmdline(spoof))
        assertFalse(
            ProcIdentity.cmdlineHasExactArg(
                "foo\u0000vad.dashing.dclwm.VdAgent\u0000bar\u0000".toByteArray(),
                "VdAgent",
            ),
        )
        assertTrue(
            ProcIdentity.cmdlineHasExactArg(
                "app_process /system/bin vad.dashing.dclwm.VdAgent",
                "vad.dashing.dclwm.VdAgent",
            ),
        )
    }
}
