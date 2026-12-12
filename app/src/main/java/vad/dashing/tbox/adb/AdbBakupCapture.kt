package vad.dashing.tbox.adb

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helpers for TBox bakup download (ADB tab connection → Downloads/`tbox_bakup`).
 *
 * `/ydsdata/bakup` is the copy `ldr` writes after a successful VP install (typically
 * `TBOX_VP.bin`). The ADB connection has no sync service, so each file is streamed
 * with `cat`, the same way as [AdbMcuLogCapture].
 */
object AdbBakupCapture {
    const val DIR_NAME = "tbox_bakup"
    const val REMOTE_DIR = "/ydsdata/bakup"
    const val MAX_FILES = 32
    const val MAX_FILE_BYTES = 64L * 1024 * 1024

    private val SAFE_REMOTE_NAME = Regex("[A-Za-z0-9._-]+")

    /**
     * `ls -p` line → plain file name. A trailing slash marks a directory and is dropped.
     * ANSI colour escapes are stripped first, same as the MCU log listing.
     */
    fun parseListedFileName(line: String): String? {
        val trimmed = AdbMcuLogCapture.stripAnsiEscapes(line).trim()
        if (trimmed.isEmpty() || trimmed.endsWith("/")) return null
        val name = trimmed.substringAfterLast('/')
        if (!isSafeRemoteName(name)) return null
        return name
    }

    /** Basename safe to single-quote into a shell command. */
    fun isSafeRemoteName(name: String): Boolean =
        name != "." &&
            name != ".." &&
            !name.endsWith("/") &&
            SAFE_REMOTE_NAME.matches(name)

    fun parseListedFileNames(stdout: String): List<String> =
        stdout.lineSequence()
            .mapNotNull(::parseListedFileName)
            .distinct()
            .toList()

    /** New session directory name under Downloads/`tbox_bakup` (`yyyyMMdd_HHmmss`). */
    fun sessionDirName(wallMs: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(wallMs))

    /**
     * Listing command. `-p` marks directories with `/` so they are not `cat`'d.
     * `--color=never` is required on the TBox module (`/bin/ls` colours even without a tty).
     */
    fun listCommand(): String = "ls --color=never -p $REMOTE_DIR"

    /** `cat` of one listed file. The file name is single-quoted. */
    fun catCommand(remoteName: String): String {
        require(isSafeRemoteName(remoteName)) { "unsafe bakup file name" }
        return "cat $REMOTE_DIR/'$remoteName'"
    }
}
