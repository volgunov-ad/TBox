package vad.dashing.camd

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Locale-aware date/time and fixed speed/coords formats for the recorder OSD. */
object RecorderOsdFormat {
    fun dateTime(nowMs: Long, locale: Locale = Locale.getDefault()): String {
        val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, locale)
        return format.format(Date(nowMs))
    }

    /** Integer km/h with unit; null when unavailable. */
    fun speedKmh(kmh: Double?): String? {
        if (kmh == null || kmh.isNaN()) return null
        return "${kmh.toInt()} км/ч"
    }

    /** lat/lon with 6 decimal places; null when either is missing. */
    fun coords(latitude: Double?, longitude: Double?): String? {
        if (latitude == null || longitude == null) return null
        if (latitude.isNaN() || longitude.isNaN()) return null
        return String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
    }

    /** Stable sample for the settings-menu preview (black-background text). */
    fun previewSample(nowMs: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String =
        listOfNotNull(
            dateTime(nowMs, locale),
            speedKmh(72.0),
            coords(55.755833, 37.617778),
        ).joinToString("\n")
}
