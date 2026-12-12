package vad.dashing.tbox.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdbBakupCaptureTest {

    @Test
    fun parseListedFileName_acceptsBinAndConf() {
        assertEquals("TBOX_VP.bin", AdbBakupCapture.parseListedFileName("TBOX_VP.bin"))
        assertEquals(
            "TBOX_VP.bin",
            AdbBakupCapture.parseListedFileName("/ydsdata/bakup/TBOX_VP.bin"),
        )
        assertEquals("header.conf", AdbBakupCapture.parseListedFileName("  header.conf  "))
    }

    @Test
    fun parseListedFileName_dropsDirectoriesAndUnsafeNames() {
        assertNull(AdbBakupCapture.parseListedFileName(""))
        assertNull(AdbBakupCapture.parseListedFileName("."))
        assertNull(AdbBakupCapture.parseListedFileName(".."))
        assertNull(AdbBakupCapture.parseListedFileName("subdir/"))
        assertNull(AdbBakupCapture.parseListedFileName("/ydsdata/bakup/subdir/"))
        assertNull(AdbBakupCapture.parseListedFileName("a b.bin"))
        assertNull(AdbBakupCapture.parseListedFileName("a';id.bin"))
        assertNull(AdbBakupCapture.parseListedFileName("ls: /ydsdata/bakup: No such file or directory"))
    }

    @Test
    fun parseListedFileName_stripsAnsiColour() {
        val esc = "\u001B"
        assertEquals(
            "TBOX_VP.bin",
            AdbBakupCapture.parseListedFileName(
                "${esc}[1;32m/ydsdata/bakup/TBOX_VP.bin${esc}[0m",
            ),
        )
        assertNull(
            AdbBakupCapture.parseListedFileName("${esc}[1;34msubdir/${esc}[0m"),
        )
    }

    @Test
    fun parseListedFileNames_keepsFilesOnly() {
        val stdout = """
            TBOX_VP.bin
            subdir/
            TBOX_VP.bin
            header.conf
            a';id.bin
        """.trimIndent()
        assertEquals(
            listOf("TBOX_VP.bin", "header.conf"),
            AdbBakupCapture.parseListedFileNames(stdout),
        )
        assertTrue(AdbBakupCapture.parseListedFileNames("").isEmpty())
    }

    @Test
    fun commands_quoteTheFileName() {
        assertEquals("ls --color=never -p /ydsdata/bakup", AdbBakupCapture.listCommand())
        assertEquals("cat /ydsdata/bakup/'TBOX_VP.bin'", AdbBakupCapture.catCommand("TBOX_VP.bin"))
        assertEquals("tbox_bakup", AdbBakupCapture.DIR_NAME)
        assertFalse(AdbBakupCapture.isSafeRemoteName(".."))
    }

    @Test
    fun catCommand_rejectsShellMetacharacters() {
        for (name in listOf("a'.bin", "a;id", "../etc/passwd", "foo/bar.bin", ".", "..")) {
            assertThrows(name, IllegalArgumentException::class.java) {
                AdbBakupCapture.catCommand(name)
            }
        }
    }

    @Test
    fun sessionDirName_usesTimestamp() {
        val wallMs = 1_700_000_000_000L
        val expectedStamp =
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(wallMs))
        assertEquals(expectedStamp, AdbBakupCapture.sessionDirName(wallMs))
    }
}
