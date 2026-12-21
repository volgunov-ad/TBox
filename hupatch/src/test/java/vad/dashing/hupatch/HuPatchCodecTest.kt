package vad.dashing.hupatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HuPatchCodecTest {
    @Test
    fun fourFirmwaresHaveDistinctStockHashes() {
        val launchers = HuPatchCodec.FIRMWARES.map { it.launcherStockMd5 }.toSet()
        val bars = HuPatchCodec.FIRMWARES.map { it.systemUiStockMd5 }.toSet()
        assertEquals(4, launchers.size)
        assertEquals(4, bars.size)
        assertEquals("V00.05.09", HuPatchCodec.firmwareFor("1742980640")?.label)
        val firmware = HuPatchCodec.firmwareFor("1742980640")!!
        assertEquals("hupatch-v0509", HuPatchCodec.packDirName(firmware))
        assertTrue(HuPatchCodec.packCandidates(firmware).any { it.endsWith("/hupatch/hupatch-v0509") })
        assertTrue(HuPatchCodec.packCandidates(firmware).contains("/sdcard/Download/hupatch/hupatch-v0509"))
    }

    @Test
    fun perfScriptsDoNotWriteSystem() {
        val on = HuPatchCodec.perfOnScript()
        assertTrue(on.contains("pm disable com.adayo.service.log"))
        assertTrue(on.contains("persist.log.tag"))
        assertFalse(on.contains("/system"))
        assertFalse(on.contains("emmc_disable_all_wp"))
        assertTrue(HuPatchCodec.perfOffScript().contains("pm enable com.adayo.service.log"))
    }

    @Test
    fun applyScriptChecksFirmwareHashesAndWriteProtect() {
        val firmware = HuPatchCodec.FIRMWARES.first().copy(
            launcherPatchedMd5 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            systemUiPatchedMd5 = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
        )
        val script = HuPatchCodec.applyScript(firmware, "/sdcard/l.apk", "/sdcard/s.apk")
        assertTrue(script.contains(firmware.launcherPatchedMd5))
        assertTrue(script.contains("emmc_disable_all_wp"))
        assertTrue(script.indexOf("backup_one") < script.indexOf("emmc_disable_all_wp"))
        assertFalse('\'' in HuPatchCodec.perfOnScript())
    }
}
