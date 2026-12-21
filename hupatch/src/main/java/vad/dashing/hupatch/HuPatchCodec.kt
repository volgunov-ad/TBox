package vad.dashing.hupatch

/**
 * Install and rollback of the launcher and SystemUI patches, plus the log quieting
 * that does not write /system. One stock and one patched APK per firmware.
 */
object HuPatchCodec {
    const val WORK_DIR = "/data/local/tmp/hupatch"
    val PACK_ROOTS = listOf(
        "/sdcard/hupatch",
        "/storage/emulated/0/hupatch",
        "/sdcard/Download",
        "/storage/emulated/0/Download",
        "/sdcard/Download/hupatch",
        "/storage/emulated/0/Download/hupatch",
    )

    fun packDirName(firmware: Firmware): String = "hupatch-${firmware.key}"

    fun packCandidates(firmware: Firmware): List<String> =
        PACK_ROOTS.map { "$it/${packDirName(firmware)}" }
    const val LAUNCHER_PATH = "/system/app/Launcher/Launcher.apk"
    const val SYSTEMUI_PATH = "/system/priv-app/AtcSystemUI/AtcSystemUI.apk"
    const val LAUNCHER_BACKUP = "$WORK_DIR/Launcher.orig.apk"
    const val SYSTEMUI_BACKUP = "$WORK_DIR/AtcSystemUI.orig.apk"
    const val APPLY_SCRIPT = "$WORK_DIR/apply.sh"
    const val RESTORE_SCRIPT = "$WORK_DIR/restore.sh"
    const val PERF_SCRIPT = "$WORK_DIR/perf.sh"
    const val APPLIED_MARKER = "TBOX_HUPATCH_APPLIED"
    const val RESTORED_MARKER = "TBOX_HUPATCH_RESTORED"
    const val PERF_ON_MARKER = "TBOX_HUPATCH_PERF_ON"
    const val PERF_OFF_MARKER = "TBOX_HUPATCH_PERF_OFF"
    const val ERR_MARKER = "TBOX_HUPATCH_ERR"

    const val PERF_SETTING = "tbox_hupatch_perf"
    const val MENU_SETTING = "tbox_hupatch_menu"
    const val WINDOW_SETTING = "tbox_hupatch_apps_window"
    const val WHEEL_SETTING = "tbox_hupatch_heat_wheel"
    const val FRONT_SETTING = "tbox_hupatch_heat_front"
    const val REAR_SETTING = "tbox_hupatch_heat_rear"
    const val VOLT_SETTING = "tbox_hupatch_volt"
    const val DUCK_SETTING = "tbox_hupatch_duck"
    const val DUCK_PCT_SETTING = "tbox_hupatch_duck_pct"

    data class Firmware(
        val label: String,
        val incremental: String,
        val key: String,
        val launcherStockMd5: String,
        val launcherPatchedMd5: String,
        val systemUiStockMd5: String,
        val systemUiPatchedMd5: String,
    )

    /**
     * Hashes are filled after tools/hupatch/build_patches.py.
     * Empty patched hashes mean that firmware's APK is not bundled yet.
     */
    val FIRMWARES = listOf(
        Firmware("V00.03.07", "1719404309", "v0307", "61908d312dbdb5c9c88a9d882de60304", "29ef54ecf1f5217992d2e95e73eb8a14", "1d256ab9a92001fd640c11c0dde4e695", "de026253c58142539d4ae8e49b53d13a"),
        Firmware("V00.03.16", "1725521697", "v0316", "e683768aa1ea03f9e209d1e3eab7ad06", "2084098e1f4253aa3e0a1ec70bf9ebd1", "fce5937d184caaa16b8f7d42e57392cb", "b65a2603d5a42b4b7674708979a9c7dd"),
        Firmware("V00.05.09", "1742980640", "v0509", "54186856ac823470788c790e22fd4fc1", "1af65e90a64123d4ee80af2e9171b877", "7be02ab5d4f158bef034b096f4658447", "eb9b8a3565955341f981d6b84a0823b4"),
        Firmware("V00.07.12", "1763366978", "v0712", "6833a473939514c7cedd572a8f894436", "6b30879ed825b3003d0e4056a5a86a4b", "1d29093a7439d87b07e4a95753672fc3", "d1c89f8a727608802db838ff0226c8c6"),
    )

    fun firmwareFor(incremental: String): Firmware? =
        FIRMWARES.firstOrNull { it.incremental == incremental.trim() }

    fun perfOnScript(): String = """
        |am force-stop com.adayo.service.log >/dev/null 2>&1
        |pm disable com.adayo.service.log >/dev/null 2>&1
        |setprop persist.log.tag INFO
        |setprop persist.log.tag.mfiserver W
        |setprop persist.log.tag.libmfi W
        |setprop persist.log.tag.IpodPlayControl W
        |setprop persist.log.tag.AdayoStatusBarView W
        |setprop persist.log.tag.AdayoNavigationBarView W
        |setprop persist.log.tag.fgemcucomm W
        |setprop persist.log.tag.bt_l2cap F
        |setprop persist.bluetooth.btsnooplogmode disabled
        |setprop persist.bluetooth.btsnoopenable false
        |rm -rf /data/media/0/AdayoLog/dropbox
        |rm -f /data/misc/bluetooth/logs/btsnoop_hci.log
        |settings put global $PERF_SETTING on
        |echo $PERF_ON_MARKER
        |
    """.trimMargin()

    fun perfOffScript(): String = """
        |pm enable com.adayo.service.log >/dev/null 2>&1
        |setprop persist.log.tag ""
        |settings put global $PERF_SETTING off
        |echo $PERF_OFF_MARKER
        |
    """.trimMargin()

    fun applyScript(firmware: Firmware, launcherStage: String, systemUiStage: String): String =
        scriptPrologue() + """
            |LS=$launcherStage
            |SS=$systemUiStage
            |[ -f "${'$'}LS" ] || fail nostage
            |[ -f "${'$'}SS" ] || fail nostage
            |[ "${'$'}(md5 "${'$'}LS")" = "${firmware.launcherPatchedMd5}" ] || fail stage
            |[ "${'$'}(md5 "${'$'}SS")" = "${firmware.systemUiPatchedMd5}" ] || fail stage
            |backup_one $LAUNCHER_PATH $LAUNCHER_BACKUP ${firmware.launcherStockMd5}
            |backup_one $SYSTEMUI_PATH $SYSTEMUI_BACKUP ${firmware.systemUiStockMd5}
            |trap 'wp_on' EXIT
            |trap 'wp_on; exit 1' HUP INT TERM PIPE
            |WP=1
            |echo emmc_disable_all_wp > "${'$'}P" 2>/dev/null || fail wpoff
            |mount -o remount,rw / || fail remountsys
            |put $LAUNCHER_PATH "${'$'}LS" ${firmware.launcherPatchedMd5} || fail "${'$'}R"
            |put $SYSTEMUI_PATH "${'$'}SS" ${firmware.systemUiPatchedMd5} || fail "${'$'}R"
            |wp_on
            |trap - EXIT HUP INT TERM PIPE
            |echo $APPLIED_MARKER
            |
        """.trimMargin()

    fun restoreScript(firmware: Firmware, launcherStock: String, systemUiStock: String): String =
        scriptPrologue() + """
            |LS=$launcherStock
            |SS=$systemUiStock
            |if [ -f "$LAUNCHER_BACKUP" ] && [ "${'$'}(md5 "$LAUNCHER_BACKUP")" = "${firmware.launcherStockMd5}" ]; then LS=$LAUNCHER_BACKUP; fi
            |if [ -f "$SYSTEMUI_BACKUP" ] && [ "${'$'}(md5 "$SYSTEMUI_BACKUP")" = "${firmware.systemUiStockMd5}" ]; then SS=$SYSTEMUI_BACKUP; fi
            |[ -f "${'$'}LS" ] || fail nostage
            |[ -f "${'$'}SS" ] || fail nostage
            |[ "${'$'}(md5 "${'$'}LS")" = "${firmware.launcherStockMd5}" ] || fail stage
            |[ "${'$'}(md5 "${'$'}SS")" = "${firmware.systemUiStockMd5}" ] || fail stage
            |trap 'wp_on' EXIT
            |trap 'wp_on; exit 1' HUP INT TERM PIPE
            |WP=1
            |echo emmc_disable_all_wp > "${'$'}P" 2>/dev/null || fail wpoff
            |mount -o remount,rw / || fail remountsys
            |put $LAUNCHER_PATH "${'$'}LS" ${firmware.launcherStockMd5} || fail "${'$'}R"
            |put $SYSTEMUI_PATH "${'$'}SS" ${firmware.systemUiStockMd5} || fail "${'$'}R"
            |wp_on
            |trap - EXIT HUP INT TERM PIPE
            |echo $RESTORED_MARKER
            |
        """.trimMargin()

    private fun scriptPrologue(): String = """
        |P=/proc/mmc_debug
        |WP=0
        |R=write
        |wp_on() {
        |    [ "${'$'}WP" = 1 ] || return 0
        |    WP=0
        |    sync
        |    mount -o remount,ro / 2>/dev/null
        |    echo emmc_enable_all_wp > "${'$'}P" 2>/dev/null
        |}
        |fail() { echo "$ERR_MARKER ${'$'}1"; exit 1; }
        |md5() { md5sum "${'$'}1" 2>/dev/null | cut -d' ' -f1; }
        |backup_one() {
        |    SRC="${'$'}1"; BAK="${'$'}2"; STOCK="${'$'}3"
        |    if [ -f "${'$'}BAK" ] && [ "${'$'}(md5 "${'$'}BAK")" = "${'$'}STOCK" ]; then return 0; fi
        |    CUR=${'$'}(md5 "${'$'}SRC")
        |    if [ "${'$'}CUR" = "${'$'}STOCK" ]; then
        |        cp "${'$'}SRC" "${'$'}BAK" || fail backup
        |    fi
        |}
        |put() {
        |    N="${'$'}1.new"
        |    rm -f "${'$'}N"
        |    cat "${'$'}2" > "${'$'}N" || { rm -f "${'$'}N"; R=write; return 1; }
        |    chown root:root "${'$'}N" && chmod 644 "${'$'}N" || { rm -f "${'$'}N"; R=perms; return 1; }
        |    chcon u:object_r:system_file:s0 "${'$'}N" 2>/dev/null
        |    sync
        |    [ "${'$'}(md5 "${'$'}N")" = "${'$'}3" ] || { rm -f "${'$'}N"; R=verify; return 1; }
        |    mv -f "${'$'}N" "${'$'}1" || { rm -f "${'$'}N"; R=rename; return 1; }
        |    sync
        |    [ "${'$'}(md5 "${'$'}1")" = "${'$'}3" ] || { R=verify; return 1; }
        |}
        |
    """.trimMargin()

    fun parseMarker(output: String, marker: String): Boolean =
        output.lineSequence().any { it.trim() == marker }

    fun errorCode(output: String): String? =
        output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith(ERR_MARKER) }
            ?.removePrefix(ERR_MARKER)?.trim()
}
