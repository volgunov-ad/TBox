package vad.dashing.tbox.adb

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helpers for TBox MCU log download (ADB tab connection → Downloads/`tbox_mcu_log`).
 *
 * The MCU (`TBOX_VP.bin`) writes its journals under `/ydsdata/mmc0/log/mculog` (`.log`
 * files) on the TBox module; the ADB connection has no sync service, so each file is
 * streamed with `cat`. See docs/TBOX_REMOTE_CONTROL_RU.md §9.
 */
object AdbMcuLogCapture {
    const val DIR_NAME = "tbox_mcu_log"
    const val REMOTE_DIR = "/ydsdata/mmc0/log/mculog"
    const val REMOTE_FILE_GLOB = "*.log"
    const val MAX_FILES = 64
    const val MAX_FILE_BYTES = 64L * 1024 * 1024

    /**
     * `ls` line → plain file name. Accepts both bare names and full paths (a globbed `ls`
     * prints paths). ANSI colour escapes are stripped first: the TBox module is an
     * OpenWrt-style Linux whose `/bin/ls` colours output (`TERM=linux`) even without a
     * tty, so a line arrives as `ESC[1;32m/ydsdata/.../x.logESC[0m` and would otherwise
     * fail the `.log` suffix check. Keeps only a `.log` basename of `[A-Za-z0-9._-]`.
     * That drops `.`/`..`, whitespace, quotes, `$`, backticks, `;`, `|`, `&`, newlines,
     * and any other shell metacharacter before `cat` single-quotes the name.
     */
    fun parseListedFileName(line: String): String? {
        val trimmed = stripAnsiEscapes(line).trim()
        if (trimmed.isEmpty()) return null
        val name = trimmed.substringAfterLast('/')
        if (!isSafeRemoteLogName(name)) return null
        return name
    }

    private val SAFE_REMOTE_LOG_NAME = Regex("[A-Za-z0-9._-]+")

    /** `.log` basename safe to single-quote into a shell command. */
    private fun isSafeRemoteLogName(name: String): Boolean =
        name.endsWith(".log", ignoreCase = true) && SAFE_REMOTE_LOG_NAME.matches(name)

    /** Removes CSI/SGR colour sequences (`ESC[...m`) and other `ESC[..` sequences. */
    fun stripAnsiEscapes(line: String): String =
        line.replace(Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]"), "")

    fun parseListedFileNames(stdout: String): List<String> =
        stdout.lineSequence()
            .mapNotNull(::parseListedFileName)
            .distinct()
            .toList()

    /** New session directory name under Downloads/`tbox_mcu_log` (`yyyyMMdd_HHmmss`). */
    fun sessionDirName(wallMs: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(wallMs))

    /**
     * Listing command. `--color=never` is required on the TBox module (OpenWrt-style
     * Linux, `/bin/ls` with `TERM=linux`): without it every line is wrapped in SGR colour
     * codes and no `.log` file is recognised.
     */
    fun listCommand(): String = "ls --color=never $REMOTE_DIR/$REMOTE_FILE_GLOB"

    /**
     * `cat` of one listed file. The file name is single-quoted. Names outside
     * `[A-Za-z0-9._-]` plus a `.log` suffix are rejected so a listing cannot inject
     * `'`, `$`, backticks, `;`, `|`, `&`, newlines, or other shell metacharacters.
     */
    fun catCommand(remoteName: String): String {
        require(isSafeRemoteLogName(remoteName)) { "unsafe MCU log file name" }
        return "cat $REMOTE_DIR/'$remoteName'"
    }

    /**
     * Human-readable reason for an empty `ls` result: the first stderr line (e.g.
     * `ls: …: No such file or directory`, `Permission denied`) and/or the non-zero exit
     * code. Empty when the listing succeeded and the directory really has no `.log` files.
     */
    fun emptyListingDetail(stderr: String, exitCode: Int?): String {
        val firstLine = stderr.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        val exit = exitCode?.takeIf { it != 0 }?.let { "exit $it" }
        return listOfNotNull(firstLine, exit).distinct().joinToString(", ").let {
            if (it.isEmpty()) "" else " ($it)"
        }
    }
}
