package vad.dashing.tbox.obd

import android.content.Context
import vad.dashing.tbox.ThemeBundleExport
import vad.dashing.tbox.valueToString
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Export last-read OBD DTC / freeze-frame / monitor / VIN snapshot to Downloads as UTF-8 `.txt`.
 */
object ObdDtcExport {
    const val FILE_PREFIX = "tbox_obd_dtc_"
    const val FILE_EXTENSION = "txt"

    data class Snapshot(
        val exportedAtMs: Long = System.currentTimeMillis(),
        val protocolDescription: String? = null,
        val protocolNumber: String? = null,
        val adapterVersion: String? = null,
        val vin: String? = null,
        val vinRead: Boolean = false,
        val stored: List<ObdDtc> = emptyList(),
        val storedReadAtMs: Long = 0L,
        val storedRead: Boolean = false,
        val pending: List<ObdDtc> = emptyList(),
        val pendingReadAtMs: Long = 0L,
        val pendingRead: Boolean = false,
        val permanent: List<ObdDtc> = emptyList(),
        val permanentReadAtMs: Long = 0L,
        val permanentRead: Boolean = false,
        val freezeFrameDtc: ObdDtc? = null,
        val freezeFrameValues: Map<String, Double> = emptyMap(),
        val freezeFrameReadAtMs: Long = 0L,
        val freezeFrameRead: Boolean = false,
        val monitorSinceCleared: ObdMonitorStatus? = null,
        val monitorThisCycle: ObdMonitorStatus? = null,
        val monitorReadAtMs: Long = 0L,
        val monitorRead: Boolean = false,
    )

    fun snapshotFromRepository(nowMs: Long = System.currentTimeMillis()): Snapshot =
        Snapshot(
            exportedAtMs = nowMs,
            protocolDescription = ObdRepository.protocolDescription.value,
            protocolNumber = ObdRepository.protocolNumber.value,
            adapterVersion = ObdRepository.adapterVersion.value,
            vin = ObdRepository.vin.value,
            vinRead = ObdRepository.vinReadEverSucceeded.value,
            stored = ObdRepository.dtcCodes.value,
            storedReadAtMs = ObdRepository.dtcLastReadAtMs.value,
            storedRead = ObdRepository.dtcReadEverSucceeded.value,
            pending = ObdRepository.pendingDtcCodes.value,
            pendingReadAtMs = ObdRepository.pendingDtcLastReadAtMs.value,
            pendingRead = ObdRepository.pendingDtcReadEverSucceeded.value,
            permanent = ObdRepository.permanentDtcCodes.value,
            permanentReadAtMs = ObdRepository.permanentDtcLastReadAtMs.value,
            permanentRead = ObdRepository.permanentDtcReadEverSucceeded.value,
            freezeFrameDtc = ObdRepository.freezeFrameDtc.value,
            freezeFrameValues = ObdRepository.freezeFrameValues.value,
            freezeFrameReadAtMs = ObdRepository.freezeFrameLastReadAtMs.value,
            freezeFrameRead = ObdRepository.freezeFrameReadEverSucceeded.value,
            monitorSinceCleared = ObdRepository.monitorSinceCleared.value,
            monitorThisCycle = ObdRepository.monitorThisCycle.value,
            monitorReadAtMs = ObdRepository.monitorLastReadAtMs.value,
            monitorRead = ObdRepository.monitorReadEverSucceeded.value,
        )

    fun fileName(timestampMs: Long = System.currentTimeMillis()): String {
        val ts = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(timestampMs))
        return "$FILE_PREFIX$ts.$FILE_EXTENSION"
    }

    /**
     * [unitLabels] is pid id → already resolved unit text (`rpm` → `об/мин`).
     * Missing labels omit the unit. Numbers use the PID's [ObdPid.defaultAccuracy].
     */
    fun formatText(snapshot: Snapshot, unitLabels: Map<String, String> = emptyMap()): String {
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun ts(ms: Long): String =
            if (ms > 0L) timeFmt.format(Date(ms)) else "—"

        return buildString {
            appendLine("TBox OBD DTC export")
            appendLine("Exported: ${ts(snapshot.exportedAtMs)}")
            snapshot.adapterVersion?.takeIf { it.isNotBlank() }?.let {
                appendLine("Adapter: $it")
            }
            snapshot.protocolDescription?.takeIf { it.isNotBlank() }?.let {
                appendLine("Protocol: $it")
            }
            snapshot.protocolNumber?.takeIf { it.isNotBlank() }?.let {
                appendLine("Protocol #: $it")
            }
            appendLine(
                "VIN: " + when {
                    !snapshot.vinRead -> "(not read)"
                    snapshot.vin.isNullOrBlank() -> "(none)"
                    else -> snapshot.vin
                },
            )
            appendLine()

            appendLine("=== Monitor status ===")
            appendLine("Last read: ${if (snapshot.monitorRead) ts(snapshot.monitorReadAtMs) else "not read"}")
            if (!snapshot.monitorRead) {
                appendLine("(not read)")
            } else {
                appendMonitorBlock("Since DTCs cleared (PID 01)", snapshot.monitorSinceCleared)
                appendMonitorBlock("This drive cycle (PID 41)", snapshot.monitorThisCycle)
            }
            appendLine()

            appendLine("=== Stored (Mode 03) ===")
            appendLine("Last read: ${if (snapshot.storedRead) ts(snapshot.storedReadAtMs) else "not read"}")
            appendCodes(snapshot.stored, snapshot.storedRead)
            appendLine()

            appendLine("=== Pending (Mode 07) ===")
            appendLine("Last read: ${if (snapshot.pendingRead) ts(snapshot.pendingReadAtMs) else "not read"}")
            appendCodes(snapshot.pending, snapshot.pendingRead)
            appendLine()

            appendLine("=== Permanent (Mode 0A) ===")
            appendLine("Last read: ${if (snapshot.permanentRead) ts(snapshot.permanentReadAtMs) else "not read"}")
            appendCodes(snapshot.permanent, snapshot.permanentRead)
            appendLine()

            appendLine("=== Freeze frame (Mode 02) ===")
            appendLine("Last read: ${if (snapshot.freezeFrameRead) ts(snapshot.freezeFrameReadAtMs) else "not read"}")
            if (!snapshot.freezeFrameRead) {
                appendLine("(not read)")
            } else if (snapshot.freezeFrameDtc == null && snapshot.freezeFrameValues.isEmpty()) {
                appendLine("(empty / NO DATA)")
            } else {
                val ffCode = snapshot.freezeFrameDtc?.code
                appendLine("DTC: ${ffCode ?: "—"}")
                ffCode?.let { code ->
                    ObdDtcCatalog.description(code)?.let { appendLine("  $it") }
                }
                for ((id, value) in snapshot.freezeFrameValues.toSortedMap()) {
                    appendLine(formatFreezeFrameLine(id, value, unitLabels[id]))
                }
            }
        }
    }

    private fun StringBuilder.appendCodes(codes: List<ObdDtc>, read: Boolean) {
        when {
            !read -> appendLine("(not read)")
            codes.isEmpty() -> appendLine("(none)")
            else -> codes.forEach { dtc ->
                val desc = ObdDtcCatalog.description(dtc.code)
                if (desc != null) {
                    appendLine("${dtc.code} — $desc")
                } else {
                    appendLine(dtc.code)
                }
            }
        }
    }

    private fun StringBuilder.appendMonitorBlock(title: String, status: ObdMonitorStatus?) {
        appendLine(title)
        if (status == null) {
            appendLine("  (unavailable)")
            return
        }
        appendLine("  MIL: ${if (status.milOn) "ON" else "OFF"}")
        appendLine("  Confirmed DTCs: ${status.confirmedDtcCount}")
        appendLine("  Ignition: ${if (status.sparkIgnition) "spark" else "compression"}")
        for (m in status.monitors) {
            val state = when {
                !m.available -> "n/a"
                m.complete -> "complete"
                else -> "incomplete"
            }
            appendLine("  ${m.id}: $state")
        }
    }

    fun formatFreezeFrameLine(id: String, value: Double, unitLabel: String?): String {
        val pid = ObdPid.fromId(id)
        val label = pid?.id ?: id
        val number = valueToString(value, accuracy = pid?.defaultAccuracy ?: 1)
        val unit = unitLabel?.trim().orEmpty()
        return if (unit.isEmpty()) "$label=$number" else "$label=$number $unit"
    }

    fun unitLabels(context: Context): Map<String, String> =
        ObdPid.entries.mapNotNull { pid ->
            val res = pid.unitRes ?: return@mapNotNull null
            pid.id to context.getString(res)
        }.toMap()

    fun writeToDownloads(
        context: Context,
        snapshot: Snapshot = snapshotFromRepository(),
    ): File {
        val dest = File(ThemeBundleExport.downloadsDir(), fileName(snapshot.exportedAtMs))
        dest.writeText(formatText(snapshot, unitLabels(context)), Charsets.UTF_8)
        return dest
    }
}
