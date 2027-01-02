package vad.dashing.camdbench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class BenchPathsTest {

    @Test
    fun runFolderOmitsCamdWhenItDidNotTakePart() {
        assertEquals(
            "huload_2026-12-24_09-38-48_tbm-1.2.62-ru",
            BenchPaths.runFolderName("2026-12-24_09-38-48", "1.2.62-ru", null),
        )
    }

    @Test
    fun runFolderAddsCamdWhenItTookPart() {
        assertEquals(
            "huload_2026-12-23_17-20-27_tbm-1.2.62-ru_camd-0.9.19",
            BenchPaths.runFolderName("2026-12-23_17-20-27", "1.2.62-ru", "0.9.19"),
        )
    }

    @Test
    fun savedRunsListsNewAndLegacyFolders() {
        val root = createTempDirectory("huload-runs").toFile()
        try {
            val neu = File(root, "huload").apply { mkdirs() }
            val old = File(root, "camdbench").apply { mkdirs() }
            File(neu, "huload_2026-12-24_09-38-48_tbm-1.2.62-ru").apply {
                mkdirs()
                File(this, "summary.tsv").writeText("format\t1\n")
            }
            File(old, "2026-12-23_17-20-27_camd-0.9.19").apply {
                mkdirs()
                File(this, "summary.tsv").writeText("format\t1\n")
            }
            File(old, "compare_skip").mkdirs()
            val names = BenchPaths.savedRuns(listOf(neu, old), "summary.tsv").map { it.name }
            assertEquals(
                listOf("huload_2026-12-24_09-38-48_tbm-1.2.62-ru", "2026-12-23_17-20-27_camd-0.9.19"),
                names,
            )
            assertTrue(names.none { it.startsWith("compare_") })
        } finally {
            root.deleteRecursively()
        }
    }
}
