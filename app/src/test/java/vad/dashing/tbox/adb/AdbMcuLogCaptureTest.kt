package vad.dashing.tbox.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdbMcuLogCaptureTest {

    @Test
    fun parseListedFileName_acceptsBareNameAndFullPath() {
        assertEquals("mcu_001.log", AdbMcuLogCapture.parseListedFileName("mcu_001.log"))
        assertEquals(
            "mcu_002.LOG",
            AdbMcuLogCapture.parseListedFileName("/ydsdata/mmc0/log/mculog/mcu_002.LOG"),
        )
        assertEquals("x.log", AdbMcuLogCapture.parseListedFileName("  /a/b/x.log  "))
    }

    @Test
    fun parseListedFileName_rejectsNonLogAndUnsafeNames() {
        assertNull(AdbMcuLogCapture.parseListedFileName(""))
        assertNull(AdbMcuLogCapture.parseListedFileName("   "))
        assertNull(AdbMcuLogCapture.parseListedFileName("."))
        assertNull(AdbMcuLogCapture.parseListedFileName(".."))
        assertNull(AdbMcuLogCapture.parseListedFileName("notes.txt"))
        assertNull(AdbMcuLogCapture.parseListedFileName("dir.log/"))
        assertNull(AdbMcuLogCapture.parseListedFileName("with space.log"))
        assertNull(AdbMcuLogCapture.parseListedFileName("back\\slash.log"))
        assertNull(AdbMcuLogCapture.parseListedFileName("ls: /ydsdata/mmc0/log/mculog/*.log: No such file or directory"))
        for (name in unsafeLogNames()) {
            assertNull(name, AdbMcuLogCapture.parseListedFileName(name))
            assertNull(name, AdbMcuLogCapture.parseListedFileName("/ydsdata/mmc0/log/mculog/$name"))
        }
    }

    @Test
    fun parseListedFileNames_skipsShellMetacharacters() {
        val stdout = """
            /ydsdata/mmc0/log/mculog/ok.log
            /ydsdata/mmc0/log/mculog/a';id.log
            /ydsdata/mmc0/log/mculog/${'$'}(id).log
            /ydsdata/mmc0/log/mculog/a`id`.log
            /ydsdata/mmc0/log/mculog/a;id.log
            /ydsdata/mmc0/log/mculog/a|id.log
            /ydsdata/mmc0/log/mculog/a&id.log
            ok2.log
        """.trimIndent()
        assertEquals(listOf("ok.log", "ok2.log"), AdbMcuLogCapture.parseListedFileNames(stdout))
    }

    @Test
    fun parseListedFileNames_dedupesAndSkipsNoise() {
        val stdout = """
            /ydsdata/mmc0/log/mculog/a.log
            /ydsdata/mmc0/log/mculog/a.log
            b.log

            not_a_log.txt
            /ydsdata/mmc0/log/mculog/c.log
        """.trimIndent()
        assertEquals(listOf("a.log", "b.log", "c.log"), AdbMcuLogCapture.parseListedFileNames(stdout))
        assertTrue(AdbMcuLogCapture.parseListedFileNames("").isEmpty())
    }

    @Test
    fun parseListedFileName_stripsAnsiColourFromOpenWrtLs() {
        val esc = "\u001B"
        assertEquals(
            "mculog_19700101163156.log",
            AdbMcuLogCapture.parseListedFileName("${esc}[1;32m/ydsdata/mmc0/log/mculog/mculog_19700101163156.log${esc}[0m"),
        )
        assertEquals(
            "mculog_19700102002203.log",
            AdbMcuLogCapture.parseListedFileName("${esc}[0;32mmculog_19700102002203.log${esc}[0m\r"),
        )
        assertEquals(
            listOf("mculog_19700101163156.log", "mculog_19700102002203.log", "mculog_19700120175706.log"),
            AdbMcuLogCapture.parseListedFileNames(
                "${esc}[1;32m/ydsdata/mmc0/log/mculog/mculog_19700101163156.log${esc}[0m\n" +
                    "${esc}[1;32m/ydsdata/mmc0/log/mculog/mculog_19700102002203.log${esc}[0m\n" +
                    "${esc}[1;32m/ydsdata/mmc0/log/mculog/mculog_19700120175706.log${esc}[0m\n",
            ),
        )
        assertEquals("/ydsdata/x.log", AdbMcuLogCapture.stripAnsiEscapes("${esc}[1;32m/ydsdata/x.log${esc}[0m"))
        assertNull(AdbMcuLogCapture.parseListedFileName("${esc}[1;32mnotes.txt${esc}[0m"))
    }

    @Test
    fun sessionDirName_usesTimestamp() {
        val wallMs = 1_700_000_000_000L
        val expectedStamp =
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(wallMs))
        assertEquals(expectedStamp, AdbMcuLogCapture.sessionDirName(wallMs))
    }

    @Test
    fun commands_useRemoteDirAndGlob() {
        assertEquals(
            "ls --color=never /ydsdata/mmc0/log/mculog/*.log",
            AdbMcuLogCapture.listCommand(),
        )
        assertEquals(
            "cat /ydsdata/mmc0/log/mculog/'mcu_001.log'",
            AdbMcuLogCapture.catCommand("mcu_001.log"),
        )
        assertEquals(
            "cat /ydsdata/mmc0/log/mculog/'mcu_002.LOG'",
            AdbMcuLogCapture.catCommand("mcu_002.LOG"),
        )
        assertEquals(
            "cat /ydsdata/mmc0/log/mculog/'mculog_19700101163156.log'",
            AdbMcuLogCapture.catCommand("mculog_19700101163156.log"),
        )
        assertEquals("tbox_mcu_log", AdbMcuLogCapture.DIR_NAME)
    }

    @Test
    fun catCommand_rejectsShellMetacharacters() {
        for (name in unsafeLogNames()) {
            val error = assertThrows(name, IllegalArgumentException::class.java) {
                AdbMcuLogCapture.catCommand(name)
            }
            assertEquals("unsafe MCU log file name", error.message)
        }
        for (name in listOf("../etc/passwd.log", "mcu_001.log/../../etc/passwd", "foo/bar.log")) {
            assertThrows(name, IllegalArgumentException::class.java) {
                AdbMcuLogCapture.catCommand(name)
            }
        }
    }

    @Test
    fun emptyListingDetail_reportsStderrAndExit() {
        assertEquals(
            " (ls: /ydsdata/mmc0/log/mculog/*.log: No such file or directory, exit 1)",
            AdbMcuLogCapture.emptyListingDetail(
                "ls: /ydsdata/mmc0/log/mculog/*.log: No such file or directory\n",
                exitCode = 1,
            ),
        )
        assertEquals(
            " (ls: /ydsdata/mmc0/log/mculog: Permission denied, exit 13)",
            AdbMcuLogCapture.emptyListingDetail(
                "ls: /ydsdata/mmc0/log/mculog: Permission denied\r\n",
                exitCode = 13,
            ),
        )
        assertEquals(" (exit 1)", AdbMcuLogCapture.emptyListingDetail("", exitCode = 1))
        assertEquals("", AdbMcuLogCapture.emptyListingDetail("", exitCode = 0))
        assertEquals("", AdbMcuLogCapture.emptyListingDetail("  \n", exitCode = null))
    }

    private fun unsafeLogNames(): List<String> = listOf(
        "a'.log",
        "a\".log",
        "a\$.log",
        "a`id`.log",
        "a;id.log",
        "a|id.log",
        "a&id.log",
        "a&&id.log",
        "a\nid.log",
        "a\rb.log",
        "a\tb.log",
        "a b.log",
        "a*.log",
        "a?.log",
        "a<b.log",
        "a>b.log",
        "a(b).log",
        "a[b].log",
        "a{b}.log",
        "a!b.log",
        "a#b.log",
        "a~b.log",
        "a\\b.log",
        "notes.txt",
        "",
        ".",
        "..",
    )
}
