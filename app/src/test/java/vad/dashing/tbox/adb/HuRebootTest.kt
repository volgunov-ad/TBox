package vad.dashing.tbox.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HuRebootTest {
    @Test
    fun preRebootFlushDelayIsShortButNonZero() {
        assertTrue(HuReboot.PRE_REBOOT_FLUSH_DELAY_MS in 250L..2_000L)
    }

    @Test
    fun a10ShellStillDetachesSoftReboot() {
        val cmd = HuRebootAdb.SHELL_COMMAND
        assertTrue(cmd.contains("svc power reboot"))
        assertTrue(cmd.contains("setsid su 0"))
        assertEquals(HuRebootResult.Sent, HuRebootAdb.parseOutput("TBOX_REBOOT_OK\n"))
    }
}
