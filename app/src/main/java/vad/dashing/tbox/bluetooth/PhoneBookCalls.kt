package vad.dashing.tbox.bluetooth

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object PhoneBookCalls {
    const val TYPE_INCOMING = 1
    const val TYPE_OUTGOING = 2
    const val TYPE_MISSED = 3

    fun typeName(typeCode: Int): String = when (typeCode) {
        TYPE_INCOMING -> "incoming"
        TYPE_OUTGOING -> "outgoing"
        TYPE_MISSED -> "missed"
        else -> "unknown"
    }

    /** Local wall time without a zone suffix. Null when the epoch is missing. */
    fun formatTime(timeMs: Long, zone: TimeZone = TimeZone.getDefault()): String? {
        if (timeMs <= 0L) return null
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        format.timeZone = zone
        return format.format(Date(timeMs))
    }

    fun timeRaw(timeMs: Long): String = timeMs.toString()

    fun sortedNewestFirst(rows: List<PhoneCallLogEntry>): List<PhoneCallLogEntry> {
        if (rows.isEmpty()) return rows
        if (rows.any { it.timeMs <= 0L }) return rows
        return rows.sortedByDescending { it.timeMs }
    }
}
