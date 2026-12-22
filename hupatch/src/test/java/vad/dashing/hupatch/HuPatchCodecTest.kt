package vad.dashing.hupatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.hupatch.HuPatchCodec.Part

class HuPatchCodecTest {
    private val v0509 = HuPatchCodec.firmwareFor("1742980640")!!
    private val patched = mapOf(
        Part.Launcher to v0509.launcherPatchedMd5,
        Part.SystemUi to v0509.systemUiPatchedMd5,
    )
    private val backups = Part.entries.associateWith { it.backupPath }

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

    @Test
    fun applyScriptSavesStockOfBothFilesBeforeOpeningSystem() {
        val script = HuPatchCodec.applyScript(
            v0509,
            "/sdcard/l.apk",
            "/sdcard/s.apk",
            mapOf(Part.SystemUi to "/sdcard/stock-systemui.apk"),
        )
        val wpOff = script.indexOf("echo emmc_disable_all_wp")
        val launcher = script.indexOf(
            "\nbackup_one ${HuPatchCodec.LAUNCHER_PATH} ${HuPatchCodec.LAUNCHER_BACKUP} ${v0509.launcherStockMd5} \"\"\n",
        )
        val systemUi = script.indexOf(
            "\nbackup_one ${HuPatchCodec.SYSTEMUI_PATH} ${HuPatchCodec.SYSTEMUI_BACKUP} ${v0509.systemUiStockMd5} " +
                "\"/sdcard/stock-systemui.apk\"\n",
        )
        assertTrue(launcher in 0 until wpOff)
        assertTrue(systemUi in 0 until wpOff)
        assertTrue(script.contains("[ \"\$(md5 \"\$BAK.new\")\" = \"\$STOCK\" ] && mv -f \"\$BAK.new\" \"\$BAK\""))
        assertTrue(script.contains("    fail nostock\n"))
    }

    @Test
    fun writtenFileIsCheckedOnEmmcBeforeItReplacesTheOldOne() {
        val apply = HuPatchCodec.applyScript(v0509, "/sdcard/l.apk", "/sdcard/s.apk")
        for (script in listOf(apply, HuPatchCodec.restoreScript(v0509, backups))) {
            val steps = listOf(
                "cat \"\$2\" > \"\$N\"",
                "blockdev --flushbufs",
                "echo 3 > /proc/sys/vm/drop_caches",
                "[ \"\$(md5 \"\$N\")\" = \"\$3\" ]",
                "mv -f \"\$N\" \"\$1\"",
            ).map { script.indexOf(it) }
            assertTrue(steps.first() >= 0)
            assertEquals(steps.sorted(), steps)
        }
    }

    @Test
    fun restoreScriptWritesOnlyTheGivenFiles() {
        val script = HuPatchCodec.restoreScript(v0509, mapOf(Part.Launcher to HuPatchCodec.LAUNCHER_BACKUP))
        val write = "put ${HuPatchCodec.LAUNCHER_PATH} \"${HuPatchCodec.LAUNCHER_BACKUP}\" ${v0509.launcherStockMd5} || fail"
        assertTrue(script.indexOf("mount -o remount,rw /") in 0 until script.indexOf(write))
        assertTrue(script.indexOf("|| fail stage") in 0 until script.indexOf("echo emmc_disable_all_wp"))
        assertTrue(script.contains("trap 'wp_on' EXIT"))
        assertFalse(script.contains(HuPatchCodec.SYSTEMUI_PATH))
        assertThrows(IllegalArgumentException::class.java) { HuPatchCodec.restoreScript(v0509, emptyMap()) }
    }

    @Test
    fun stockForRollbackIsFoundWithoutPatchedApks() {
        val paths = HuPatchCodec.stockCandidates(v0509, Part.SystemUi)
        assertEquals(HuPatchCodec.SYSTEMUI_BACKUP, paths.first())
        assertTrue("/sdcard/Download/hupatch-v0509/stock-systemui.apk" in paths)
        // RootShell.root rejects single quotes.
        assertFalse('\'' in HuPatchCodec.findByMd5Command(paths, v0509.systemUiStockMd5))
    }

    @Test
    fun restorePlanSkipsStockFilesAndKeepsThoseWithoutCopy() {
        val stock = mapOf(Part.Launcher to v0509.launcherStockMd5, Part.SystemUi to v0509.systemUiStockMd5)
        assertTrue(HuPatchCodec.restorePlan(v0509, stock, backups).isEmpty())
        assertEquals(backups, HuPatchCodec.restorePlan(v0509, patched, backups))
        // A missing launcher is restored too; there is no stock APK for the bar.
        assertEquals(
            mapOf(Part.Launcher to HuPatchCodec.LAUNCHER_BACKUP, Part.SystemUi to null),
            HuPatchCodec.restorePlan(v0509, patched + (Part.Launcher to ""), backups - Part.SystemUi),
        )
    }

    @Test
    fun restoreHintSaysWhyTheButtonIsOffAndWhatToCopy() {
        assertTrue(HuPatchCodec.restoreHint(null, emptyMap()).startsWith("Кнопка неактивна"))
        assertTrue(HuPatchCodec.restoreHint(v0509, emptyMap()).startsWith("Кнопка неактивна"))
        assertFalse(HuPatchCodec.restoreHint(v0509, backups).contains("неактивна"))

        val none = HuPatchCodec.restoreHint(v0509, mapOf(Part.Launcher to null, Part.SystemUi to null))
        assertTrue(none.startsWith("Кнопка неактивна"))
        assertTrue(none.contains("stock-launcher.apk и stock-systemui.apk"))
        assertTrue(none.contains("/sdcard/Download/hupatch-v0509"))

        val one = HuPatchCodec.restoreHint(v0509, backups + (Part.SystemUi to null))
        assertTrue(one.startsWith("Вернёт только лаунчер."))
        assertTrue(one.contains("stock-systemui.apk"))
        assertFalse(one.contains("stock-launcher.apk"))
    }

    @Test
    fun copyLabelTellsWhereTheStockApkIs() {
        fun label(md5: String, copy: String?) = HuPatchCodec.copyLabel(v0509, Part.Launcher, md5, copy)
        assertEquals("сохранена на ГУ", label(v0509.launcherPatchedMd5, HuPatchCodec.LAUNCHER_BACKUP))
        assertEquals("сохранится при установке патчей", label(v0509.launcherStockMd5, null))
        assertEquals("только в папке пакета (/sdcard/x.apk)", label(v0509.launcherPatchedMd5, "/sdcard/x.apk"))
        assertEquals("нет", label(v0509.launcherPatchedMd5, null))
    }
}
