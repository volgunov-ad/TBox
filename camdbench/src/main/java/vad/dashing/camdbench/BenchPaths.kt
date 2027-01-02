package vad.dashing.camdbench

import java.io.File

/**
 * Download folders and run names. New runs go to [RESULTS_DIR]; [LEGACY_RESULTS_DIR]
 * is still listed so measurements from before 1.5.0 stay comparable.
 */
object BenchPaths {

    const val RESULTS_DIR = "huload"
    const val LEGACY_RESULTS_DIR = "camdbench"
    const val GRAB_LOG = "camd-grab-log.txt"

    fun folderToken(versionName: String): String {
        val trimmed = versionName.trim().ifBlank { "none" }
        return trimmed.replace(Regex("[^A-Za-z0-9._+-]"), "-")
    }

    /**
     * `huload_<stamp>_tbm-<tbm>` and, when camd took part, `_camd-<camd>`.
     * [camdVersionName] is null when camd did not take part.
     */
    fun runFolderName(stamp: String, tbmVersionName: String, camdVersionName: String?): String {
        val base = "huload_${stamp}_tbm-${folderToken(tbmVersionName)}"
        return if (camdVersionName != null) "${base}_camd-${folderToken(camdVersionName)}" else base
    }

    /** Directories that contain `summary.tsv`, newest name first. */
    fun savedRuns(roots: Iterable<File>, summaryName: String): List<File> =
        roots.flatMap { root ->
            root.listFiles()?.filter { File(it, summaryName).isFile }.orEmpty()
        }.sortedByDescending { it.name }
}
