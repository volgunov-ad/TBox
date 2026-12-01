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
     * fail the `.log` suffix check. Rejects `.`/`..`, names with whitespace or path
     * separators after the last `/`, and anything that is not a `.log` file.
     */
    fun parseListedFileName(line: String): String? {
        val trimmed = stripAnsiEscapes(line).trim()
        if (trimmed.isEmpty()) return null
        val name = trimmed.substringAfterLast('/')
        if (name.isEmpty() || name == "." || name == "..") return null
        if (name.any { it.isWhitespace() } || name.contains('\\')) return null
        if (!name.endsWith(".log", ignoreCase = true)) return null
        return name
    }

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

    fun catCommand(remoteName: String): String = "cat $REMOTE_DIR/$remoteName"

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
