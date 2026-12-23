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
    ) {
        fun stockMd5(part: Part): String = when (part) {
            Part.Launcher -> launcherStockMd5
            Part.SystemUi -> systemUiStockMd5
        }
    }

    /** The two files the patches replace. [stockName] is the stock APK in the pack folder. */
    enum class Part(val title: String, val systemPath: String, val backupPath: String, val stockName: String) {
        Launcher("лаунчер", LAUNCHER_PATH, LAUNCHER_BACKUP, "stock-launcher.apk"),
        SystemUi("верхний бар", SYSTEMUI_PATH, SYSTEMUI_BACKUP, "stock-systemui.apk"),
    }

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

    /** The copy saved on install comes first, then the pack folders. Patched APKs are not needed there. */
    fun stockCandidates(firmware: Firmware, part: Part): List<String> =
        listOf(part.backupPath) + packCandidates(firmware).map { "$it/${part.stockName}" }

    /** Root command that prints the first of [paths] with this MD5, or nothing. Has no single quotes. */
    fun findByMd5Command(paths: List<String>, md5: String): String =
        "for f in ${paths.joinToString(" ")}; do set -- $(md5sum \$f 2>/dev/null); " +
            "[ \"\$1\" = $md5 ] && echo \$f && break; done; true"

    /**
     * Files that are not stock now, each with the stock APK to put back or null when there is none.
     * [installed] is the MD5 of the file in /system, empty when it is missing.
     */
    fun restorePlan(
        firmware: Firmware,
        installed: Map<Part, String>,
        stockCopies: Map<Part, String>,
    ): Map<Part, String?> =
        Part.entries
            .filterNot { installed[it].equals(firmware.stockMd5(it), ignoreCase = true) }
            .associateWith { stockCopies[it] }

    fun names(parts: Set<Part>): String = parts.joinToString(" и ") { it.title }

    /** Where the stock APK for the rollback is. [copy] is the one the rollback would use, if any. */
    fun copyLabel(firmware: Firmware, part: Part, installed: String, copy: String?): String = when {
        copy == part.backupPath -> "сохранена на ГУ"
        installed.equals(firmware.stockMd5(part), ignoreCase = true) -> "сохранится при установке патчей"
        copy != null -> "только в папке пакета ($copy)"
        else -> "нет"
    }

    /** Which stock files to copy to the head unit and where; the caller finishes the sentence. */
    fun stockRequest(firmware: Firmware, parts: Set<Part>): String =
        "Нет штатных файлов (${names(parts)}) ни на ГУ, ни в папке пакета. " +
            "Скопируйте ${parts.joinToString(" и ") { it.stockName }} из пакета прошивки " +
            "в /sdcard/Download/${packDirName(firmware)}"

    /** What the rollback button will do, or why it is off. */
    fun restoreHint(firmware: Firmware?, plan: Map<Part, String?>): String {
        if (firmware == null) return "Кнопка неактивна: для этой прошивки штатные файлы неизвестны."
        if (plan.isEmpty()) {
            return "Кнопка неактивна: сейчас и так стоят штатные лаунчер и верхний бар."
        }
        val missing = plan.filterValues { it == null }.keys
        val found = plan.keys - missing
        return when {
            missing.isEmpty() -> "Вернёт штатные файлы: ${names(found)}. После отката перезагрузите ГУ."
            found.isEmpty() -> "Кнопка неактивна. ${stockRequest(firmware, missing)} и нажмите «Обновить»."
            else -> "Вернёт только ${names(found)}. ${stockRequest(firmware, missing)} и нажмите «Обновить»."
        }
    }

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

    /**
     * Saves the stock of both files to [WORK_DIR] before /system is opened and stops when it cannot.
     * [stockCopies] are stock APKs to save for the files that are not stock in /system now.
     */
    fun applyScript(
        firmware: Firmware,
        launcherStage: String,
        systemUiStage: String,
        stockCopies: Map<Part, String?> = emptyMap(),
    ): String =
        scriptPrologue() + """
            |LS=$launcherStage
            |SS=$systemUiStage
            |[ -f "${'$'}LS" ] || fail nostage
            |[ -f "${'$'}SS" ] || fail nostage
            |[ "${'$'}(md5 "${'$'}LS")" = "${firmware.launcherPatchedMd5}" ] || fail stage
            |[ "${'$'}(md5 "${'$'}SS")" = "${firmware.systemUiPatchedMd5}" ] || fail stage
            |backup_one $LAUNCHER_PATH $LAUNCHER_BACKUP ${firmware.launcherStockMd5} "${stockCopies[Part.Launcher].orEmpty()}"
            |backup_one $SYSTEMUI_PATH $SYSTEMUI_BACKUP ${firmware.systemUiStockMd5} "${stockCopies[Part.SystemUi].orEmpty()}"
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

    /** Puts the stock APKs from [copies] back. A file that is not in the map stays as it is. */
    fun restoreScript(firmware: Firmware, copies: Map<Part, String>): String {
        require(copies.isNotEmpty()) { "nothing to restore" }
        val check = copies.entries.joinToString("") { (part, copy) ->
            "[ \"$(md5 \"$copy\")\" = \"${firmware.stockMd5(part)}\" ] || fail stage\n"
        }
        val write = copies.entries.joinToString("") { (part, copy) ->
            "put ${part.systemPath} \"$copy\" ${firmware.stockMd5(part)} || fail \"\$R\"\n"
        }
        return scriptPrologue() + check + """
            |trap 'wp_on' EXIT
            |trap 'wp_on; exit 1' HUP INT TERM PIPE
            |WP=1
            |echo emmc_disable_all_wp > "${'$'}P" 2>/dev/null || fail wpoff
            |mount -o remount,rw / || fail remountsys
            |
        """.trimMargin() + write + """
            |wp_on
            |trap - EXIT HUP INT TERM PIPE
            |echo $RESTORED_MARKER
            |
        """.trimMargin()
    }

    /**
     * The eMMC driver drops writes to a protected /system but reports success, and the new data stays
     * readable from the page cache until reboot. put() drops the caches so MD5 is read from the eMMC.
     */
    private fun scriptPrologue(): String = """
        |P=/proc/mmc_debug
        |D=/dev/block/mmcblk0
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
        |    SRC="${'$'}1"; BAK="${'$'}2"; STOCK="${'$'}3"; COPY="${'$'}4"
        |    if [ -f "${'$'}BAK" ] && [ "${'$'}(md5 "${'$'}BAK")" = "${'$'}STOCK" ]; then return 0; fi
        |    for F in "${'$'}SRC" "${'$'}COPY"; do
        |        [ "${'$'}(md5 "${'$'}F")" = "${'$'}STOCK" ] || continue
        |        cp "${'$'}F" "${'$'}BAK.new" && sync && [ "${'$'}(md5 "${'$'}BAK.new")" = "${'$'}STOCK" ] && mv -f "${'$'}BAK.new" "${'$'}BAK" && return 0
        |        rm -f "${'$'}BAK.new"
        |        fail backup
        |    done
        |    fail nostock
        |}
        |put() {
        |    N="${'$'}1.new"
        |    rm -f "${'$'}N"
        |    cat "${'$'}2" > "${'$'}N" || { rm -f "${'$'}N"; R=write; return 1; }
        |    chown root:root "${'$'}N" && chmod 644 "${'$'}N" || { rm -f "${'$'}N"; R=perms; return 1; }
        |    chcon u:object_r:system_file:s0 "${'$'}N" 2>/dev/null
        |    sync
        |    blockdev --flushbufs "${'$'}D" 2>/dev/null
        |    echo 3 > /proc/sys/vm/drop_caches
        |    [ "${'$'}(md5 "${'$'}N")" = "${'$'}3" ] || { rm -f "${'$'}N"; R=verify; return 1; }
        |    mv -f "${'$'}N" "${'$'}1" || { rm -f "${'$'}N"; R=rename; return 1; }
        |    sync
        |    [ "${'$'}(md5 "${'$'}1")" = "${'$'}3" ] || { R=verify; return 1; }
        |}
        |
    """.trimMargin()

    fun parseMarker(output: String, marker: String): Boolean =
        output.lineSequence().any { it.trim() == marker }

    fun errorText(code: String): String = when (code) {
        "backup" -> "Патчи не записаны: не удалось сохранить копию штатных файлов в $WORK_DIR. Нужно до 110 МБ свободной памяти."
        "write", "perms", "verify", "rename" ->
            "Не удалось записать файл в /system (код $code). Что стоит сейчас, видно в строках «Лаунчер» и «Верхний бар»."
        else -> "скрипт: $code"
    }

    fun errorCode(output: String): String? =
        output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith(ERR_MARKER) }
            ?.removePrefix(ERR_MARKER)?.trim()
}
