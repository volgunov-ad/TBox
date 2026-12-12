package vad.dashing.tbox

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

internal object DataStoreFiles {
    private const val DATASTORE_DIR = "datastore"
    private const val DATASTORE_FILE_SUFFIX = ".preferences_pb"
    private const val BACKUP_DIR = "datastore_backup"
    private const val BACKUP_FILE_SUFFIX = ".preferences_pb.bak"
    private const val DIAGNOSTICS_DIR = "diagnostics"
    private const val CORRUPT_DIR_NAME = "corrupt"
    const val MARKER_FILE_NAME = "datastore_corruption.log"
    /** Written by HU reboot flush; cleared on next boot heal. */
    const val REBOOT_FLUSH_PENDING_NAME = "reboot_flush.pending"

    fun backupFileName(storeName: String): String = "$storeName$BACKUP_FILE_SUFFIX"

    fun mainFile(filesDir: File, storeName: String): File =
        File(File(filesDir, DATASTORE_DIR), "$storeName$DATASTORE_FILE_SUFFIX")

    fun backupFile(filesDir: File, storeName: String): File =
        File(File(filesDir, BACKUP_DIR), backupFileName(storeName))

    fun corruptDir(filesDir: File): File =
        File(File(filesDir, DIAGNOSTICS_DIR), CORRUPT_DIR_NAME)

    fun markerFile(filesDir: File): File =
        File(File(filesDir, DIAGNOSTICS_DIR), MARKER_FILE_NAME)

    fun rebootFlushPendingFile(filesDir: File): File =
        File(File(filesDir, BACKUP_DIR), REBOOT_FLUSH_PENDING_NAME)

    fun datastoreDir(filesDir: File): File = File(filesDir, DATASTORE_DIR)

    fun backupDir(filesDir: File): File = File(filesDir, BACKUP_DIR)
}

internal object DataStoreCorruptionDiagnostics {
    private const val MAX_CORRUPT_COPIES = 3

    fun copyCorruptFile(filesDir: File, storeName: String): File? = try {
        val main = DataStoreFiles.mainFile(filesDir, storeName)
        if (main.isFile) {
            val dir = DataStoreFiles.corruptDir(filesDir)
            if (dir.isDirectory || dir.mkdirs()) {
                rotateOldCopies(dir, storeName)
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val copy = main.copyTo(File(dir, "$storeName.$stamp.corrupt"), overwrite = true)
                DataStorePublicMirror.mirrorCorruptCopy(copy, storeName)
                copy
            } else {
                null
            }
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    fun appendMarker(
        filesDir: File,
        storeName: String,
        corruptCopy: File?,
        restored: Boolean,
        error: Throwable?,
    ) = try {
        val marker = DataStoreFiles.markerFile(filesDir)
        marker.parentFile?.let { it.mkdirs() }
        val corruptInfo = when {
            corruptCopy != null -> "${corruptCopy.length()}B"
            DataStoreFiles.mainFile(filesDir, storeName).isFile -> "unreadable"
            else -> "missing"
        }
        val errorInfo =
            error?.let { " error=${it.javaClass.simpleName}:${it.message ?: ""}" } ?: ""
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        marker.appendText("$stamp store=$storeName corrupt=$corruptInfo restored=$restored$errorInfo\n")
        DataStorePublicMirror.mirrorMarker(marker)
    } catch (_: Exception) {
    }

    fun appendSilentRollbackMarker(filesDir: File, storeName: String, restored: Boolean) = try {
        val marker = DataStoreFiles.markerFile(filesDir)
        marker.parentFile?.let { it.mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        marker.appendText(
            "$stamp store=$storeName silent_rollback restored=$restored\n",
        )
        DataStorePublicMirror.mirrorMarker(marker)
    } catch (_: Exception) {
    }

    private fun rotateOldCopies(dir: File, storeName: String) {
        val copies =
            dir.listFiles { file -> file.isFile && file.name.startsWith("$storeName.") } ?: return
        val excess = copies.size - MAX_CORRUPT_COPIES + 1
        if (excess > 0) {
            copies.sortedBy { it.name }.take(excess).forEach { it.delete() }
        }
    }
}

internal object DataStoreBackupManager {
    const val BACKUP_INTERVAL_MS = 5 * 60_000L

    /**
     * Ignore a leftover reboot-flush marker older than this (failed reboot that never came).
     * Boots after intentional HU reboot are well under a minute.
     */
    const val REBOOT_FLUSH_PENDING_MAX_AGE_MS = 10 * 60_000L

    private val managedStoreNames = listOf(DATASTORE_NAME, APP_DATA_NAME)

    fun startPeriodicBackup(scope: CoroutineScope) {
        scope.launch {
            val context = AppContextHolder.appContextOrNull ?: return@launch
            while (isActive) {
                delay(BACKUP_INTERVAL_MS)
                try {
                    backupAll(context)
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun backupAll(context: Context) {
        val filesDir = context.filesDir
        backupIfChanged(filesDir, DATASTORE_NAME)
        backupIfChanged(filesDir, APP_DATA_NAME)
    }

    /**
     * After [backupAll] before HU reboot: remember that `.bak` is the intended post-reboot
     * state so boot heal can undo a silent main rollback (valid-but-stale main, no
     * [CorruptionException]).
     */
    fun markRebootFlushPending(filesDir: File) {
        val pending = DataStoreFiles.rebootFlushPendingFile(filesDir)
        val parent = pending.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) return
        pending.writeText(System.currentTimeMillis().toString())
        forceSyncFileAndDir(pending)
    }

    fun clearRebootFlushPending(filesDir: File) {
        val pending = DataStoreFiles.rebootFlushPendingFile(filesDir)
        if (pending.isFile) {
            pending.delete()
        }
    }

    fun isRebootFlushPendingFresh(filesDir: File, nowMs: Long = System.currentTimeMillis()): Boolean {
        val pending = DataStoreFiles.rebootFlushPendingFile(filesDir)
        if (!pending.isFile) return false
        val writtenMs = pending.readText().trim().toLongOrNull() ?: pending.lastModified()
        val age = nowMs - writtenMs
        return age in 0..REBOOT_FLUSH_PENDING_MAX_AGE_MS
    }

    /**
     * Must run **before** the first Preferences DataStore open on a process.
     *
     * AndroidX DataStore may silently present a previous intact main after abrupt power loss
     * (rename without directory fsync). If `.bak` is fresher / was pinned by a reboot flush,
     * copy it back over main so settings such as `left_menu_layout` survive TBM «Перезагрузка ГУ».
     *
     * @return number of stores restored from `.bak`
     */
    suspend fun healSilentRollbackIfNeeded(filesDir: File): Int =
        withContext(Dispatchers.IO) {
            val pendingFresh = isRebootFlushPendingFresh(filesDir)
            var restoredCount = 0
            for (storeName in managedStoreNames) {
                if (healStoreIfNeeded(filesDir, storeName, pendingFresh)) {
                    restoredCount++
                }
            }
            clearRebootFlushPending(filesDir)
            restoredCount
        }

    /**
     * Best-effort durability for live main + bak files before an abrupt SoC reset.
     * Complements process-wide `sync` in [vad.dashing.tbox.adb.HuReboot].
     */
    fun forceSyncManagedStoreFiles(filesDir: File) {
        for (storeName in managedStoreNames) {
            forceSyncFileAndDir(DataStoreFiles.mainFile(filesDir, storeName))
            forceSyncFileAndDir(DataStoreFiles.backupFile(filesDir, storeName))
        }
        forceSyncDir(DataStoreFiles.datastoreDir(filesDir))
        forceSyncDir(DataStoreFiles.backupDir(filesDir))
    }

    suspend fun backupIfChanged(filesDir: File, storeName: String): Boolean =
        withContext(Dispatchers.IO) {
            val main = DataStoreFiles.mainFile(filesDir, storeName)
            if (!main.isFile) return@withContext false
            val backup = DataStoreFiles.backupFile(filesDir, storeName)
            if (backup.isFile && fileSignature(backup) == fileSignature(main)) {
                // Private bak unchanged; still catch up public mirror if missing
                // (e.g. storage permission granted after the last bak write).
                DataStorePublicMirror.mirrorBackupIfPublicMissing(backup, storeName)
                return@withContext false
            }
            if (readPreferencesFromFile(main) == null) return@withContext false
            // Do not clobber a fresher reboot-flush bak with a silently rolled-back main.
            if (backup.isFile &&
                isRebootFlushPendingFresh(filesDir) &&
                shouldPreferBackupOverMain(main, backup)
            ) {
                DataStorePublicMirror.mirrorBackupIfPublicMissing(backup, storeName)
                return@withContext false
            }
            atomicCopy(main, backup)
            DataStorePublicMirror.mirrorBackup(backup, storeName)
            true
        }

    suspend fun restorePreferences(filesDir: File, storeName: String): Preferences? =
        readPreferencesFromFile(DataStoreFiles.backupFile(filesDir, storeName))

    private suspend fun healStoreIfNeeded(
        filesDir: File,
        storeName: String,
        pendingFresh: Boolean,
    ): Boolean {
        val main = DataStoreFiles.mainFile(filesDir, storeName)
        val backup = DataStoreFiles.backupFile(filesDir, storeName)
        val bakPrefs = readPreferencesFromFile(backup) ?: return false
        val mainPrefs = readPreferencesFromFile(main)
        if (mainPrefs != null && preferencesEqual(mainPrefs, bakPrefs)) {
            return false
        }
        val preferBak =
            pendingFresh ||
                mainPrefs == null ||
                shouldPreferBackupOverMain(main, backup)
        if (!preferBak) return false
        atomicCopy(backup, main)
        DataStoreCorruptionDiagnostics.appendSilentRollbackMarker(
            filesDir,
            storeName,
            restored = true,
        )
        try {
            TboxRepository.addLog(
                level = "WARN",
                tag = "DataStore",
                message = "Silent rollback heal: restored $storeName from .bak",
            )
        } catch (_: Exception) {
        }
        return true
    }

    private fun shouldPreferBackupOverMain(main: File, backup: File): Boolean {
        if (!backup.isFile) return false
        if (!main.isFile) return true
        // atomicCopy stamps bak mtime from main at backup time. After a silent rollback the
        // revived main carries an older mtime than the pre-reboot bak snapshot.
        return backup.lastModified() > main.lastModified()
    }

    private fun preferencesEqual(a: Preferences, b: Preferences): Boolean =
        a.asMap() == b.asMap()

    private fun fileSignature(file: File): Pair<Long, Long> =
        Pair(file.length(), file.lastModified())

    private fun atomicCopy(source: File, target: File) {
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) return
        val tmp = File(parent, "${target.name}.tmp")
        try {
            source.copyTo(tmp, overwrite = true)
            FileChannel.open(tmp.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
            if (!tmp.renameTo(target)) {
                source.copyTo(target, overwrite = true)
                FileChannel.open(target.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
                tmp.delete()
            }
            target.setLastModified(source.lastModified())
            forceSyncDir(parent)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun forceSyncFileAndDir(file: File) {
        if (!file.isFile) return
        try {
            FileChannel.open(file.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
        } catch (_: Exception) {
        }
        forceSyncDir(file.parentFile)
    }

    private fun forceSyncDir(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: Exception) {
        }
    }
}

internal suspend fun readPreferencesFromFile(file: File): Preferences? =
    withContext(Dispatchers.IO) {
        if (!file.isFile || file.length() == 0L) return@withContext null
        val tmp =
            File(
                file.parentFile,
                "${file.nameWithoutExtension}.read_${System.nanoTime()}.preferences_pb",
            )
        try {
            file.copyTo(tmp, overwrite = true)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val store =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { tmp })
                val preferences = store.data.first()
                if (preferences.asMap().isEmpty()) null else preferences
            } finally {
                scope.cancel()
            }
        } catch (_: Exception) {
            null
        } finally {
            tmp.delete()
        }
    }

internal suspend fun handleDataStoreCorruption(
    filesDir: File,
    storeName: String,
    error: Throwable?,
): Preferences = withContext(Dispatchers.IO) {
    val corruptCopy = DataStoreCorruptionDiagnostics.copyCorruptFile(filesDir, storeName)
    val restored = DataStoreBackupManager.restorePreferences(filesDir, storeName)
    DataStoreCorruptionDiagnostics.appendMarker(
        filesDir,
        storeName,
        corruptCopy,
        restored != null,
        error,
    )
    restored ?: emptyPreferences()
}

internal fun resetOnCorruption(storeName: String): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { error ->
        Log.e("DataStore", "Corrupt $storeName, resetting", error)
        TboxRepository.addLog("ERROR", "DataStore", "Corrupt $storeName reset: ${error.message}")
        val filesDir = AppContextHolder.appContextOrNull?.filesDir
        if (filesDir != null) {
            runBlocking { handleDataStoreCorruption(filesDir, storeName, error) }
        } else {
            emptyPreferences()
        }
    }
