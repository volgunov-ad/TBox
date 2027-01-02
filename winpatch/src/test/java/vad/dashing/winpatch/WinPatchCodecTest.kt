package vad.dashing.winpatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.winpatch.WinPatchCodec.FileState

class WinPatchCodecTest {

    @Test
    fun md5ConstantsAreLowercaseHexAndDistinct() {
        for (t in WinPatchCodec.TARGETS) {
            assertTrue(Regex("^[0-9a-f]{32}$").matches(t.stockMd5))
            assertTrue(Regex("^[0-9a-f]{32}$").matches(t.patchedMd5))
            assertTrue(t.stockMd5 != t.patchedMd5)
            for (sv in t.stockVariants) {
                assertTrue(Regex("^[0-9a-f]{32}$").matches(sv.md5))
                assertTrue(sv.md5 != t.patchedMd5)
            }
        }
    }

    @Test
    fun targetsPointAtExpectedSystemPathsAndProcesses() {
        assertEquals("/system/app/AndroidAuto/AndroidAuto.apk", WinPatchCodec.ANDROID_AUTO.systemPath)
        assertEquals("/system/app/CarPlayView/CarPlayView.apk", WinPatchCodec.CAR_PLAY.systemPath)
        assertEquals("com.adayo.androidauto", WinPatchCodec.ANDROID_AUTO.processName)
        assertEquals("com.adayo.carplay.view", WinPatchCodec.CAR_PLAY.processName)
        assertEquals("/data/local/tmp/AndroidAuto_orig_backup.apk", WinPatchCodec.ANDROID_AUTO.legacyBackupPath)
        assertEquals("/data/local/tmp/CarPlayView_orig_backup.apk", WinPatchCodec.ANDROID_AUTO.legacyBackupPath.replace("AndroidAuto", "CarPlayView"))
    }

    @Test
    fun fileStateMapsStockVariantsLegacyAndUnknown() {
        val t = WinPatchCodec.ANDROID_AUTO
        assertEquals(FileState.Missing, WinPatchCodec.fileState(null, t))
        assertEquals(FileState.Stock, WinPatchCodec.fileState("ed05e3db4ac59fbf82bf9d7018c0b01a", t))
        assertEquals(FileState.Stock, WinPatchCodec.fileState("821cf2db51435747bd974a81fd52d1bb", t))
        assertEquals(FileState.Stock, WinPatchCodec.fileState("5bbdbcb35d8c895912534ef3f9e46dee", t))
        assertEquals(FileState.Stock, WinPatchCodec.fileState(t.stockMd5.uppercase(), t))
        assertEquals("86920d2343a30d3516a18ef0e85bf117", t.patchedMd5)
        assertEquals(FileState.Patched, WinPatchCodec.fileState(t.patchedMd5, t))
        assertEquals(FileState.LegacyPatched, WinPatchCodec.fileState("f91c1def77c9105db35eed2dc0732c27", t))
        assertEquals(FileState.LegacyPatched, WinPatchCodec.fileState("c8616f493d884aa7780bb166676846fd", t))
        assertEquals(FileState.LegacyPatched, WinPatchCodec.fileState("232e13900aaa361305c72a1583279e9d", t))
        assertEquals(FileState.Unknown, WinPatchCodec.fileState("0123456789abcdef0123456789abcdef", t))
    }

    @Test
    fun stockVariantForIncrementalSelectsMatchingFirmware() {
        val aa = WinPatchCodec.ANDROID_AUTO
        assertEquals("ed05e3db4ac59fbf82bf9d7018c0b01a", aa.stockVariantForIncremental("1719404309").md5)
        assertEquals("ed05e3db4ac59fbf82bf9d7018c0b01a", aa.stockVariantForIncremental("1725521697").md5)
        assertEquals("821cf2db51435747bd974a81fd52d1bb", aa.stockVariantForIncremental("1742980640").md5)
        assertEquals("5bbdbcb35d8c895912534ef3f9e46dee", aa.stockVariantForIncremental("1763366978").md5)
        assertEquals(aa.stockVariants.last().md5, aa.stockMd5)
        assertEquals("5bbdbcb35d8c895912534ef3f9e46dee", aa.stockVariantForIncremental(null).md5)
        assertEquals("5bbdbcb35d8c895912534ef3f9e46dee", aa.stockVariantForIncremental(" ").md5)
        assertEquals("5bbdbcb35d8c895912534ef3f9e46dee", aa.stockVariantForIncremental("999999").md5)
        assertEquals(WinPatchCodec.CAR_PLAY.stockMd5, WinPatchCodec.CAR_PLAY.stockVariantForIncremental("999999").md5)
    }

    @Test
    fun parseMd5MapReadsMd5sumOutput() {
        val output = """
            abcdef0123456789abcdef0123456789  /system/app/AndroidAuto/AndroidAuto.apk
            821cf2db51435747bd974a81fd52d1bb  /data/local/tmp/winpatch/AndroidAuto.orig.apk
            md5sum: /x: No such file or directory
        """.trimIndent()
        val map = WinPatchCodec.parseMd5Map(output)
        assertEquals("abcdef0123456789abcdef0123456789", map["/system/app/AndroidAuto/AndroidAuto.apk"])
        assertEquals("821cf2db51435747bd974a81fd52d1bb", map["/data/local/tmp/winpatch/AndroidAuto.orig.apk"])
        assertEquals(2, map.size)
    }

    @Test
    fun applyScriptPreflightsBeforeWriteProtectDance() {
        val s = both(
            "/storage/emulated/0/Android/data/vad.dashing.winpatch/files/AndroidAuto_p6.apk",
            "/storage/emulated/0/Android/data/vad.dashing.winpatch/files/CarPlayView_p6.apk",
        )
        assertTrue(s.contains("[ -f \"\$1\" ] || fail \"nostage_\$4\""))
        val preflight = s.indexOf("\nstage_in ")
        val wpOff = s.indexOf("emmc_disable_all_wp")
        assertTrue(preflight >= 0 && preflight < wpOff)
        assertTrue(s.indexOf("\nensure_backup ") < wpOff)
        assertTrue(s.contains("ensure_backup ${WinPatchCodec.ANDROID_AUTO.systemPath}"))
        assertTrue(s.contains("ensure_backup ${WinPatchCodec.CAR_PLAY.systemPath}"))
        assertTrue(s.contains(WinPatchCodec.ANDROID_AUTO.legacyBackupPath))
        assertTrue(s.contains(WinPatchCodec.CAR_PLAY.legacyBackupPath))
        assertTrue(s.contains("badbackup_${'$'}NAME"))
        assertTrue(s.contains("nobackup_${'$'}NAME"))
        assertFalse(s.contains("TBOX_FW"))
    }

    @Test
    fun applyScriptCopiesStagesIntoRootOnlyWorkDir() {
        val s = both("/sdcard/aa.apk", "/sdcard/cp.apk")
        assertEquals("/data/local/tmp/winpatch/AndroidAuto_p6.apk", WinPatchCodec.ANDROID_AUTO.rootStagePath)
        assertTrue(s.contains("AA_SRC='/sdcard/aa.apk'"))
        assertTrue(s.contains("AA_STAGE=${WinPatchCodec.ANDROID_AUTO.rootStagePath}"))
        assertTrue(s.contains("CP_STAGE=${WinPatchCodec.CAR_PLAY.rootStagePath}"))
        assertTrue(
            s.contains("stage_in \"\$AA_SRC\" \"\$AA_STAGE\" ${WinPatchCodec.ANDROID_AUTO.patchedMd5} aa"),
        )
        assertTrue(s.contains("stage_in \"\$CP_SRC\" \"\$CP_STAGE\" ${WinPatchCodec.CAR_PLAY.patchedMd5} cp"))
        assertTrue(s.contains("save_copy \"\$1\" \"\$2\" \"\$3\" || fail \"stage_\$4\""))
        assertTrue(s.indexOf("\nstage_in \"\$AA_SRC\"") < s.indexOf("echo emmc_disable_all_wp"))
        assertFalse(s.contains("write_one ${WinPatchCodec.ANDROID_AUTO.systemPath} \"\$AA_SRC\""))
        assertTrue(s.contains("rm -f \"\$AA_STAGE\" \"\$CP_STAGE\""))
    }

    @Test
    fun backupsAreVerifiedCopiesAndBadBackupIsRemoved() {
        val s = both("/stage/aa.apk", "/stage/cp.apk")
        assertTrue(
            s.contains(
                "cp \"\$1\" \"\$2.tmp\" && [ \"\$(md5 \"\$2.tmp\")\" = \"\$3\" ] && mv -f \"\$2.tmp\" \"\$2\" && return 0",
            ),
        )
        assertTrue(s.contains("save_copy \"\$BUNDLED\" \"\$B\" \"\$STOCK\" || fail \"backup_\$NAME\""))
        assertTrue(s.contains("save_copy \"\$L\" \"\$B\" \"\$STOCK\" || fail \"backup_\$NAME\""))
        assertTrue(s.contains("save_copy \"\$S\" \"\$B\" \"\$STOCK\" || fail \"backup_\$NAME\""))
        assertTrue(s.contains("[ -f \"\$L\" ] && [ \"\$(md5 \"\$L\")\" = \"\$STOCK\" ]"))
        assertTrue(s.contains("{ rm -f \"\$B\"; fail \"badbackup_\$NAME\"; }"))
        assertFalse(s.contains("cp \"\$L\" \"\$B\""))
        assertFalse(s.contains("cp \"\$S\" \"\$B\""))
    }

    @Test
    fun scriptsWriteAtomicallyAndRestoreReadOnlyOnEveryExit() {
        for (s in listOf(both("/stage/aa.apk", "/stage/cp.apk"), WinPatchCodec.restoreScript(WinPatchCodec.TARGETS))) {
            assertTrue(s.contains("N=\"\$1.new\""))
            assertTrue(s.contains("cat \"\$2\" > \"\$N\""))
            assertTrue(s.contains("chcon u:object_r:system_file:s0 \"\$N\""))
            assertTrue(s.contains("[ \"\$(md5 \"\$N\")\" = \"\$3\" ] || { rm -f \"\$N\"; R=verify; return 1; }"))
            assertTrue(s.contains("mv -f \"\$N\" \"\$1\""))
            assertTrue(s.contains("has_room \"\${1%/*}\" \"\$2\" || { R=nospace; return 1; }"))
            assertTrue(s.contains("put \"\$S\" \"\$SRC\" \"\$EXPECT\" || fail \"\${R}_\$NAME\""))
            assertFalse(s.contains("cat \"\$SRC\" > \"\$S\""))
            assertTrue(s.contains("[ \"\$WP\" = 1 ] || return 0"))
            assertTrue(s.contains("mount -o remount,ro / 2>/dev/null"))
            assertTrue(s.contains("trap 'rollback; wp_on; exit 1' HUP INT TERM PIPE"))
            assertTrue(s.contains("trap - EXIT HUP INT TERM PIPE"))
            assertTrue(s.indexOf("mount -o remount,ro /") < s.indexOf("echo emmc_enable_all_wp"))
            assertTrue(s.indexOf("trap 'wp_on' EXIT") < s.indexOf("echo emmc_disable_all_wp"))
        }
    }

    @Test
    fun applyFailureRollsCorruptTargetsBackFromBackups() {
        val s = both("/stage/aa.apk", "/stage/cp.apk")
        val aa = WinPatchCodec.ANDROID_AUTO
        val cp = WinPatchCodec.CAR_PLAY
        assertTrue(s.contains("restore_one ${aa.systemPath} ${aa.backupPath} ${aa.stockMd5} ${aa.patchedMd5} || RC=1"))
        assertTrue(s.contains("restore_one ${cp.systemPath} ${cp.backupPath} ${cp.stockMd5} ${cp.patchedMd5} || RC=1"))
        assertTrue(s.contains("fail() { rollback; echo \"${WinPatchCodec.ERR_MARKER} \$1\$RB\"; exit 1; }"))
        val armed = s.indexOf("ROLLBACK=1")
        assertTrue(armed > s.indexOf("mount -o remount,rw /") && armed < s.indexOf("write_one ${aa.systemPath}"))
        assertTrue(s.indexOf("ROLLBACK=0\nrm -f") > s.indexOf("write_one ${cp.systemPath}"))
        assertFalse(WinPatchCodec.restoreScript(WinPatchCodec.TARGETS).contains("ROLLBACK=1"))
        assertEquals(
            WinPatchCodec.Outcome.Failed("verify_aa rolledback"),
            WinPatchCodec.parseOutcome("${WinPatchCodec.ERR_MARKER} verify_aa rolledback"),
        )
    }

    @Test
    fun applyScriptWritesBothTargetsAndRestartsProcesses() {
        val s = both("/stage/aa.apk", "/stage/cp.apk")
        assertTrue(s.contains("echo emmc_enable_all_wp >"))
        assertTrue(s.contains("trap 'wp_on' EXIT"))
        assertTrue(s.contains("mount -o remount,rw / || fail remountsys"))
        assertTrue(
            s.contains(
                "write_one ${WinPatchCodec.ANDROID_AUTO.systemPath} \"${'$'}AA_STAGE\" ${WinPatchCodec.ANDROID_AUTO.patchedMd5} aa",
            ),
        )
        assertTrue(
            s.contains(
                "write_one ${WinPatchCodec.CAR_PLAY.systemPath} \"${'$'}CP_STAGE\" ${WinPatchCodec.CAR_PLAY.patchedMd5} cp",
            ),
        )
        assertTrue(s.contains("chcon u:object_r:system_file:s0"))
        assertTrue(s.contains("chmod 644"))
        assertTrue(s.contains("echo 3 > /proc/sys/vm/drop_caches"))
        assertTrue(s.contains("am force-stop com.adayo.androidauto 2>/dev/null; kill \$(pidof com.adayo.androidauto) 2>/dev/null"))
        assertTrue(s.contains("am force-stop com.adayo.carplay.view 2>/dev/null; kill \$(pidof com.adayo.carplay.view) 2>/dev/null"))
        assertTrue(s.contains(WinPatchCodec.APPLIED_MARKER))
        assertFalse(s.contains(WinPatchCodec.RESTORED_MARKER))
    }

    @Test
    fun restoreScriptUsesBackupsOnly() {
        val s = WinPatchCodec.restoreScript(WinPatchCodec.TARGETS)
        assertTrue(s.contains("fail nobackup_aa"))
        assertTrue(s.contains("fail nobackup_cp"))
        assertTrue(
            s.contains(
                "write_one ${WinPatchCodec.ANDROID_AUTO.systemPath} \"${'$'}AA_BAK\" ${WinPatchCodec.ANDROID_AUTO.stockMd5} aa",
            ),
        )
        assertTrue(s.contains(WinPatchCodec.CAR_PLAY.stockMd5))
        assertTrue(s.contains(WinPatchCodec.RESTORED_MARKER))
        assertFalse(s.contains(WinPatchCodec.APPLIED_MARKER))
        assertFalse(s.contains("\nstage_in "))
        assertFalse(s.contains("AA_STAGE"))
        assertFalse(s.contains("CP_STAGE"))
    }

    @Test
    fun singleTargetApplyTouchesOnlyThatTarget() {
        val aa = WinPatchCodec.ANDROID_AUTO
        val cp = WinPatchCodec.CAR_PLAY
        val s = WinPatchCodec.applyScript(mapOf(cp to "/sdcard/cp.apk"))
        assertTrue(s.contains("CP_SRC='/sdcard/cp.apk'"))
        assertTrue(s.contains("stage_in \"\$CP_SRC\" \"\$CP_STAGE\" ${cp.patchedMd5} cp"))
        assertTrue(s.contains("ensure_backup ${cp.systemPath}"))
        assertTrue(s.contains("write_one ${cp.systemPath} \"\$CP_STAGE\" ${cp.patchedMd5} cp"))
        assertTrue(s.contains("restore_one ${cp.systemPath}"))
        assertTrue(s.contains("kill \$(pidof ${cp.processName}) 2>/dev/null"))
        assertTrue(s.contains("rm -f \"\$CP_STAGE\"\n"))
        assertFalse(s.contains(aa.systemPath))
        assertFalse(s.contains(aa.processName))
        assertFalse(s.contains("AA_"))
    }

    @Test
    fun singleTargetRestoreTouchesOnlyThatTarget() {
        val aa = WinPatchCodec.ANDROID_AUTO
        val cp = WinPatchCodec.CAR_PLAY
        val s = WinPatchCodec.restoreScript(listOf(aa))
        assertTrue(s.contains("[ -f \"\$AA_BAK\" ] || fail nobackup_aa"))
        assertTrue(s.contains("write_one ${aa.systemPath} \"\$AA_BAK\" ${aa.stockMd5} aa"))
        assertTrue(s.contains("kill \$(pidof ${aa.processName}) 2>/dev/null"))
        assertFalse(s.contains(cp.systemPath))
        assertFalse(s.contains(cp.processName))
        assertFalse(s.contains("nobackup_cp"))
    }

    @Test
    fun scriptsKeepTargetOrderAndRejectEmptySelection() {
        val s = WinPatchCodec.applyScript(
            linkedMapOf(WinPatchCodec.CAR_PLAY to "/s/cp.apk", WinPatchCodec.ANDROID_AUTO to "/s/aa.apk"),
        )
        assertTrue(s.indexOf("write_one ${WinPatchCodec.ANDROID_AUTO.systemPath}") <
            s.indexOf("write_one ${WinPatchCodec.CAR_PLAY.systemPath}"))
        assertEquals(WinPatchCodec.CAR_PLAY, WinPatchCodec.targetById("cp"))
        assertEquals(null, WinPatchCodec.targetById("x"))
        assertThrows(IllegalArgumentException::class.java) { WinPatchCodec.applyScript(emptyMap()) }
        assertThrows(IllegalArgumentException::class.java) { WinPatchCodec.restoreScript(emptyList()) }
    }

    private fun both(aaStage: String, cpStage: String): String =
        WinPatchCodec.applyScript(mapOf(WinPatchCodec.ANDROID_AUTO to aaStage, WinPatchCodec.CAR_PLAY to cpStage))

    @Test
    fun carPlayLayoutScriptWrites864ForBarsAndRestores1080ForWindow() {
        val bars = WinPatchCodec.carPlayLayoutScript(WinPatchCodec.Layout.Bars)
        assertTrue(bars.contains("\"heightPixels\":864"))
        assertTrue(bars.contains("\"heightPhysical\":156"))
        assertTrue(bars.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} bars"))
        assertTrue(bars.contains("kill \$(pidof ${WinPatchCodec.CARPLAY_SERVER})"))
        assertTrue(bars.contains(WinPatchCodec.LAYOUT_MARKER))
        assertTrue(bars.contains(WinPatchCodec.CARPLAY_CONFIG_BACKUP))
        assertTrue(bars.contains("fail nocpbackup"))
        assertFalse(bars.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} window"))
        assertLayoutScriptIsAtomic(bars, WinPatchCodec.LAYOUT_BARS)

        val window = WinPatchCodec.carPlayLayoutScript(WinPatchCodec.Layout.Window)
        assertTrue(window.contains("cp \"\$BAK\" \"\$N\""))
        assertTrue(window.contains("\"heightPixels\":1080"))
        assertTrue(window.contains("\"heightPhysical\":195"))
        assertTrue(window.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} window"))
        assertFalse(window.contains("\"heightPixels\":864"))
        assertTrue(window.contains(WinPatchCodec.LAYOUT_MARKER))
        assertLayoutScriptIsAtomic(window, WinPatchCodec.LAYOUT_WINDOW)
    }

    private fun assertLayoutScriptIsAtomic(script: String, mode: String) {
        val put = script.indexOf("settings put global ${WinPatchCodec.LAYOUT_SETTING} $mode")
        val confirmed = script.indexOf("[ \"\$GOT\" = \"$mode\" ]")
        val wpOff = script.indexOf("echo emmc_disable_all_wp")
        assertTrue(put >= 0 && confirmed > put && confirmed < wpOff)
        assertTrue(script.indexOf("trap 'on_exit' EXIT") < wpOff)
        assertTrue(script.contains("mv -f \"\$T\" \"\$S\""))
        assertFalse(script.contains("cat \"\$N\" > \"\$S\""))
        assertTrue(script.contains("cat \"\$BAK\" > \"\$S.new\""))
        assertTrue(script.contains("settings delete global ${WinPatchCodec.LAYOUT_SETTING}"))
        assertTrue(script.contains("[ \"\$COMMIT\" = 1 ] && return 0"))
        assertTrue(script.indexOf("mount -o remount,ro /") < script.indexOf("echo emmc_enable_all_wp"))
        assertTrue(script.indexOf("COMMIT=1\nSET=0\nWROTE=0\nwp_on\ntrap - EXIT") > wpOff)
        assertTrue(script.trimEnd().endsWith("echo \"\$GOT\""))
    }

    @Test
    fun parseLayoutTreatsOnlyBarsAsFullscreenBetweenBars() {
        assertEquals(WinPatchCodec.Layout.Window, WinPatchCodec.parseLayout(null))
        assertEquals(WinPatchCodec.Layout.Window, WinPatchCodec.parseLayout(""))
        assertEquals(WinPatchCodec.Layout.Window, WinPatchCodec.parseLayout("null"))
        assertEquals(WinPatchCodec.Layout.Window, WinPatchCodec.parseLayout("window"))
        assertEquals(WinPatchCodec.Layout.Window, WinPatchCodec.parseLayout("WINDOW"))
        assertEquals(WinPatchCodec.Layout.Bars, WinPatchCodec.parseLayout("bars"))
        assertEquals(WinPatchCodec.Layout.Bars, WinPatchCodec.parseLayout("  BARS  "))
        assertEquals(WinPatchCodec.Layout.Bars, WinPatchCodec.parseLayout("settings put\nbars"))
    }

    @Test
    fun applyScriptSetsConfiguredDefaultModeOnlyForAndroidAuto() {
        val aaDefault = WinPatchCodec.applyScript(mapOf(WinPatchCodec.ANDROID_AUTO to "/sdcard/aa.apk"))
        assertTrue(aaDefault.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} ${WinPatchCodec.LAYOUT_BARS}"))
        assertTrue(
            aaDefault.indexOf("wp_on\ntrap - EXIT HUP INT TERM PIPE") <
                aaDefault.indexOf("settings put global ${WinPatchCodec.LAYOUT_SETTING} ${WinPatchCodec.LAYOUT_BARS}"),
        )

        val aaWindow = WinPatchCodec.applyScript(
            stages = mapOf(WinPatchCodec.ANDROID_AUTO to "/sdcard/aa.apk"),
            aaDefaultLayout = WinPatchCodec.Layout.Window,
        )
        assertTrue(aaWindow.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} ${WinPatchCodec.LAYOUT_WINDOW}"))
        assertFalse(aaWindow.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} ${WinPatchCodec.LAYOUT_BARS}"))

        val cpOnly = WinPatchCodec.applyScript(mapOf(WinPatchCodec.CAR_PLAY to "/sdcard/cp.apk"))
        assertFalse(cpOnly.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING}"))
    }

    @Test
    fun aaLayoutToggleScriptSwitchesWithoutTouchingSystemOrWriteProtect() {
        val toWindow = WinPatchCodec.aaLayoutToggleScript(WinPatchCodec.Layout.Window)
        assertTrue(toWindow.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} window"))
        assertTrue(toWindow.contains("am force-stop ${WinPatchCodec.ANDROID_AUTO.processName}"))
        assertTrue(toWindow.contains(WinPatchCodec.LAUNCHER_LAUNCH_ACTION))
        assertTrue(toWindow.contains(WinPatchCodec.LAUNCHER_PACKAGE))
        assertTrue(toWindow.contains(WinPatchCodec.LAYOUT_MARKER))
        assertFalse(toWindow.contains("emmc_disable_all_wp"))
        assertFalse(toWindow.contains("CarPlayManagerConfig.json"))

        val toBars = WinPatchCodec.aaLayoutToggleScript(WinPatchCodec.Layout.Bars)
        assertTrue(toBars.contains("settings put global ${WinPatchCodec.LAYOUT_SETTING} bars"))
        assertTrue(toBars.contains("am start -n ${WinPatchCodec.AA_ACTIVITY}"))
        assertTrue(toBars.contains(WinPatchCodec.LAYOUT_MARKER))
        assertFalse(toBars.contains(WinPatchCodec.LAUNCHER_LAUNCH_ACTION))
        assertFalse(toBars.contains("emmc_disable_all_wp"))
        assertFalse(toBars.contains("CarPlayManagerConfig.json"))
    }

    @Test
    fun inlineRootCommandsContainNoSingleQuotes() {
        assertFalse('\'' in WinPatchCodec.aaVisibilityProbeCommand())
        assertFalse('\'' in WinPatchCodec.setDefaultBarsCommand())
        assertFalse('\'' in WinPatchCodec.setLayoutCommand(WinPatchCodec.Layout.Bars))
        assertFalse('\'' in WinPatchCodec.setLayoutCommand(WinPatchCodec.Layout.Window))
        assertFalse('\'' in WinPatchCodec.grantOverlayPermissionCommand())
        assertEquals(
            "settings put global ${WinPatchCodec.LAYOUT_SETTING} window",
            WinPatchCodec.setLayoutCommand(WinPatchCodec.Layout.Window),
        )
        assertEquals(
            "settings put global ${WinPatchCodec.LAYOUT_SETTING} bars",
            WinPatchCodec.setLayoutCommand(WinPatchCodec.Layout.Bars),
        )
    }

    @Test
    fun parseAaProbeDetectsFullscreenWindowHiddenCoveredAndClosedStates() {
        val fullscreen = """
            LAYOUT:bars
              Window #4 Window{111 u0 com.adayo.androidauto/com.adayo.androidauto.ui.AAActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              mCurrentFocus=Window{111 u0 com.adayo.androidauto/com.adayo.androidauto.ui.AAActivity}
        """.trimIndent()
        val p1 = WinPatchCodec.parseAaProbe(fullscreen)
        assertTrue(p1.aaVisible)
        assertTrue(p1.aaWindowPresent)
        assertEquals(WinPatchCodec.Layout.Bars, p1.layout)
        assertFalse(p1.layoutUnset)

        val inLauncher = """
            LAYOUT:window
              Window #3 Window{222 u0 com.adayo.androidauto/com.adayo.androidauto.ui.AAActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              Window #4 Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              mCurrentFocus=Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}
        """.trimIndent()
        val p2 = WinPatchCodec.parseAaProbe(inLauncher)
        assertTrue(p2.aaVisible)
        assertTrue(p2.aaWindowPresent)
        assertEquals(WinPatchCodec.Layout.Window, p2.layout)

        val coveredBySettings = """
            LAYOUT:window
              Window #3 Window{222 u0 com.adayo.androidauto/com.adayo.androidauto.ui.AAActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              Window #5 Window{444 u0 com.android.settings/com.android.settings.Settings}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              mCurrentFocus=Window{444 u0 com.android.settings/com.android.settings.Settings}
        """.trimIndent()
        val p3 = WinPatchCodec.parseAaProbe(coveredBySettings)
        assertFalse(p3.aaVisible)
        assertTrue(p3.aaWindowPresent)

        val aaHidden = """
            LAYOUT:null
              Window #3 Window{222 u0 com.adayo.androidauto/com.adayo.androidauto.ui.AAActivity}:
                mViewVisibility=0x8 mHaveFrame=true
                mHasSurface=false isReadyForDisplay()=false
              Window #4 Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              mCurrentFocus=Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}
        """.trimIndent()
        val p4 = WinPatchCodec.parseAaProbe(aaHidden)
        assertFalse(p4.aaVisible)
        assertTrue(p4.aaWindowPresent)
        assertTrue(p4.layoutUnset)

        val aaClosed = """
            LAYOUT:window
              Window #4 Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}:
                mViewVisibility=0x0 mHaveFrame=true
                mHasSurface=true isReadyForDisplay()=true
              mCurrentFocus=Window{333 u0 com.adayo.launcher/com.adayo.launcher.MainActivity}
        """.trimIndent()
        val p5 = WinPatchCodec.parseAaProbe(aaClosed)
        assertFalse(p5.aaVisible)
        assertFalse(p5.aaWindowPresent)
        assertEquals(WinPatchCodec.Layout.Window, p5.layout)
    }

    @Test
    fun parsesOutcomeMarkers() {
        assertEquals(WinPatchCodec.Outcome.Applied, WinPatchCodec.parseOutcome("x\n${WinPatchCodec.APPLIED_MARKER}"))
        assertEquals(WinPatchCodec.Outcome.Restored, WinPatchCodec.parseOutcome(WinPatchCodec.RESTORED_MARKER))
        assertEquals(WinPatchCodec.Outcome.Failed("verify_aa"), WinPatchCodec.parseOutcome("${WinPatchCodec.ERR_MARKER} verify_aa"))
        assertEquals(WinPatchCodec.Outcome.Failed("failed"), WinPatchCodec.parseOutcome(""))
    }
}
