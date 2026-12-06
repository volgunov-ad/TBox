package vad.dashing.tbox.adb

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import vad.dashing.rootsvc.client.FallbackContract
import vad.dashing.rootsvc.client.RootSvcClient
import vad.dashing.rootsvc.client.RootSvcProtocol
import vad.dashing.tbox.BackgroundService
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.DataStoreBackupManager
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.mbcan.MbCanKnownVehiclePropertyId

/**
 * Head-unit reboot from Settings → System.
 *
 * Before any reboot path: refresh DataStore `.bak` ([DataStoreBackupManager.backupAll]),
 * pin a reboot-flush marker, fsync store files, wait briefly, and best-effort `sync`
 * so settings survive an abrupt SoC reset (boot heal undoes silent main rollback).
 *
 * - **A9:** prefer rootsvc [RootSvcProtocol.CMD_POWER_REBOOT] (`svc power reboot`);
 *   else mbCAN [MbCanKnownVehiclePropertyId.SYSTEM_REBOOT].
 * - **A10:** localhost ADB + `su` ([HuRebootAdb]).
 */
internal object HuReboot {
    private const val TAG = "HU_REBOOT"
    private const val CLIENT = "vad.dashing.tbox"

    /** Pause after `.bak` refresh so pending DataStore rename/fsync can settle. */
    const val PRE_REBOOT_FLUSH_DELAY_MS = 750L

    private const val ROOTSVC_REBOOT_TIMEOUT_MS = 5_000L

    /**
     * Copy live DataStore files into private (+ public) `.bak`, pin a reboot-flush marker,
     * force-sync store files, then delay and process-wide `sync`.
     * Safe to call even when no main files exist yet.
     */
    suspend fun flushSettingsBeforeReboot(context: Context) {
        val app = context.applicationContext
        try {
            DataStoreBackupManager.backupAll(app)
            DataStoreBackupManager.markRebootFlushPending(app.filesDir)
            DataStoreBackupManager.forceSyncManagedStoreFiles(app.filesDir)
            TboxRepository.addLog(
                level = "INFO",
                tag = TAG,
                message = "DataStore backupAll + reboot-flush marker before HU reboot",
            )
        } catch (error: Exception) {
            TboxRepository.addLog(
                level = "WARN",
                tag = TAG,
                message = "backupAll before HU reboot failed: ${error.message}",
            )
        }
        delay(PRE_REBOOT_FLUSH_DELAY_MS)
        syncFilesystemBestEffort()
    }

    private fun discardRebootFlushIfRebootAborted(context: Context) {
        try {
            DataStoreBackupManager.clearRebootFlushPending(context.applicationContext.filesDir)
        } catch (_: Exception) {
        }
    }

    /**
     * A9: soft reboot via rootsvc when available; otherwise mbCAN SYSTEM_REBOOT.
     * [mbCanAvailable] gates the mbCAN fallback only.
     */
    suspend fun rebootAndroid9(context: Context, mbCanAvailable: Boolean): HuRebootResult {
        flushSettingsBeforeReboot(context)
        val soft = tryRootsvcSoftReboot()
        if (soft != null) {
            if (soft is HuRebootResult.Failed) {
                discardRebootFlushIfRebootAborted(context)
            }
            return soft
        }
        if (!mbCanAvailable) {
            discardRebootFlushIfRebootAborted(context)
            val detail = "rootsvc unavailable and mbCAN not bound"
            TboxRepository.addLog(level = "ERROR", tag = TAG, message = "HU reboot A9: $detail")
            return HuRebootResult.Failed(detail)
        }
        requestMbCanSystemReboot(context)
        TboxRepository.addLog(
            level = "INFO",
            tag = TAG,
            message = "HU reboot A9 via mbCAN SYSTEM_REBOOT (rootsvc soft path unavailable)",
        )
        return HuRebootResult.Sent
    }

    private fun requestMbCanSystemReboot(context: Context) {
        try {
            context.startService(
                Intent(context, BackgroundService::class.java).apply {
                    action = BackgroundService.ACTION_MBCAN_COMMAND
                    putExtra(
                        BackgroundService.EXTRA_MBCAN_COMMAND_TYPE,
                        BackgroundService.MBCAN_COMMAND_SET_PROPERTY,
                    )
                    putExtra(
                        BackgroundService.EXTRA_MBCAN_PROPERTY_ID,
                        MbCanKnownVehiclePropertyId.SYSTEM_REBOOT,
                    )
                    putExtra(
                        BackgroundService.EXTRA_MBCAN_VALUE,
                        MbCanKnownVehiclePropertyId.SYSTEM_REBOOT_VALUE,
                    )
                },
            )
        } catch (_: Exception) {
        }
    }

    /** A10: flush then localhost ADB soft reboot. */
    suspend fun rebootAndroid10(context: Context): HuRebootResult {
        flushSettingsBeforeReboot(context)
        val result = HuRebootAdb.reboot(context)
        if (result !is HuRebootResult.Sent) {
            discardRebootFlushIfRebootAborted(context)
        }
        return result
    }

    /**
     * @return non-null when rootsvc handled the request (success or hard failure);
     *   null when the caller should fall back to mbCAN.
     */
    private suspend fun tryRootsvcSoftReboot(): HuRebootResult? =
        withContext(Dispatchers.IO) {
            val result =
                RootSvcClient.call(
                    RootSvcProtocol.CMD_POWER_REBOOT,
                    null,
                    ROOTSVC_REBOOT_TIMEOUT_MS,
                    CLIENT,
                    BuildConfig.VERSION_NAME,
                )
            if (FallbackContract.shouldFallback(result, RootSvcProtocol.CMD_POWER_REBOOT)) {
                TboxRepository.addLog(
                    level = "INFO",
                    tag = TAG,
                    message =
                        "HU reboot A9 rootsvc fallback → mbCAN: ${result.kind}" +
                            (result.reason?.let { " $it" } ?: "") +
                            (result.err?.let { " err=$it" } ?: ""),
                )
                return@withContext null
            }
            if (result.isOk()) {
                TboxRepository.addLog(
                    level = "INFO",
                    tag = TAG,
                    message = "HU reboot A9 via rootsvc power.reboot (svc power reboot)",
                )
                return@withContext HuRebootResult.Sent
            }
            val detail =
                result.msg
                    ?: result.err
                    ?: result.reason
                    ?: result.kind.name
            TboxRepository.addLog(
                level = "ERROR",
                tag = TAG,
                message = "HU reboot A9 rootsvc failed: $detail",
            )
            HuRebootResult.Failed(detail.take(120))
        }

    private suspend fun syncFilesystemBestEffort() =
        withContext(Dispatchers.IO) {
            try {
                ProcessBuilder("sync").redirectErrorStream(true).start().waitFor()
            } catch (_: Exception) {
                // Best-effort; reboot paths still proceed.
            }
        }
}
