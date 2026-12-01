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
     * prints paths). Rejects `.`/`..`, names with whitespace or path separators after the
     * last `/`, and anything that is not a `.log` file.
     */
    fun parseListedFileName(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        val name = trimmed.substringAfterLast('/')
        if (name.isEmpty() || name == "." || name == "..") return null
        if (name.any { it.isWhitespace() } || name.contains('\\')) return null
        if (!name.endsWith(".log", ignoreCase = true)) return null
        return name
    }

    fun parseListedFileNames(stdout: String): List<String> =
        stdout.lineSequence()
            .mapNotNull(::parseListedFileName)
            .distinct()
            .toList()

    /** New session directory name under Downloads/`tbox_mcu_log` (`yyyyMMdd_HHmmss`). */
    fun sessionDirName(wallMs: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(wallMs))

    fun listCommand(): String = "ls $REMOTE_DIR/$REMOTE_FILE_GLOB"

    fun catCommand(remoteName: String): String = "cat $REMOTE_DIR/$remoteName"
}
