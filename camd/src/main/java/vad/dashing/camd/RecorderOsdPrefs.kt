package vad.dashing.camd

import android.content.SharedPreferences

/** Corner for burned-in recorder OSD text. */
enum class RecorderOsdCorner {
    NW, NE, SW, SE;

    companion object {
        fun fromStored(raw: String?, fallback: RecorderOsdCorner = NW): RecorderOsdCorner =
            entries.firstOrNull { it.name == raw } ?: fallback
    }
}

/**
 * Persisted OSD settings for the dashcam recorder.
 * Overlay is burned into the recorded file only (not the live window).
 */
data class RecorderOsdSettings(
    val dateEnabled: Boolean = false,
    val dateCorner: RecorderOsdCorner = RecorderOsdCorner.NW,
    val speedEnabled: Boolean = false,
    val speedCorner: RecorderOsdCorner = RecorderOsdCorner.NW,
    val speedPollSec: Int = RecorderOsdPrefs.DEFAULT_SPEED_POLL_SEC,
    val coordsEnabled: Boolean = false,
    val coordsCorner: RecorderOsdCorner = RecorderOsdCorner.SW,
    val coordsPollSec: Int = RecorderOsdPrefs.DEFAULT_COORDS_POLL_SEC,
    val textScale: Float = RecorderOsdPrefs.DEFAULT_TEXT_SCALE,
    val colorIndex: Int = 0,
) {
    val needsMonitor: Boolean get() = speedEnabled || coordsEnabled
    val anyEnabled: Boolean get() = dateEnabled || speedEnabled || coordsEnabled
}

object RecorderOsdColors {
    /** ARGB presets (≤10). Index is stored in prefs. */
    val PRESETS: IntArray = intArrayOf(
        0xFFFFFFFF.toInt(), // white
        0xFFFFFF00.toInt(), // yellow
        0xFF00FFFF.toInt(), // cyan
        0xFF00FF00.toInt(), // lime
        0xFFFF9800.toInt(), // orange
        0xFFFF5252.toInt(), // red
        0xFFE040FB.toInt(), // magenta
        0xFF82B1FF.toInt(), // light blue
        0xFFB2FF59.toInt(), // light green
        0xFFBDBDBD.toInt(), // gray
    )

    fun colorAt(index: Int): Int = PRESETS[normalizeIndex(index)]

    fun normalizeIndex(index: Int): Int =
        if (index in PRESETS.indices) index else 0
}

object RecorderOsdPrefs {
    const val MIN_POLL_SEC = 1
    const val MAX_POLL_SEC = 30
    const val DEFAULT_SPEED_POLL_SEC = 2
    const val DEFAULT_COORDS_POLL_SEC = 5
    const val MIN_TEXT_SCALE = 0.5f
    const val MAX_TEXT_SCALE = 2.0f
    const val DEFAULT_TEXT_SCALE = 1.0f

    private const val PREF_DATE = "recorder_osd_date"
    private const val PREF_DATE_CORNER = "recorder_osd_date_corner"
    private const val PREF_SPEED = "recorder_osd_speed"
    private const val PREF_SPEED_CORNER = "recorder_osd_speed_corner"
    private const val PREF_SPEED_POLL = "recorder_osd_speed_poll_sec"
    private const val PREF_COORDS = "recorder_osd_coords"
    private const val PREF_COORDS_CORNER = "recorder_osd_coords_corner"
    private const val PREF_COORDS_POLL = "recorder_osd_coords_poll_sec"
    private const val PREF_SCALE = "recorder_osd_text_scale"
    private const val PREF_COLOR = "recorder_osd_color_index"
    private const val PREF_TOKEN = "recorder_osd_access_token"
    private const val PREF_PORT = "recorder_osd_api_port"

    fun clampPollSec(sec: Int, default: Int): Int =
        if (sec in MIN_POLL_SEC..MAX_POLL_SEC) sec else default.coerceIn(MIN_POLL_SEC, MAX_POLL_SEC)

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)

    fun load(prefs: SharedPreferences): RecorderOsdSettings =
        RecorderOsdSettings(
            dateEnabled = prefs.getBoolean(PREF_DATE, false),
            dateCorner = RecorderOsdCorner.fromStored(prefs.getString(PREF_DATE_CORNER, null)),
            speedEnabled = prefs.getBoolean(PREF_SPEED, false),
            speedCorner = RecorderOsdCorner.fromStored(
                prefs.getString(PREF_SPEED_CORNER, null),
                RecorderOsdCorner.NW,
            ),
            speedPollSec = clampPollSec(
                prefs.getInt(PREF_SPEED_POLL, DEFAULT_SPEED_POLL_SEC),
                DEFAULT_SPEED_POLL_SEC,
            ),
            coordsEnabled = prefs.getBoolean(PREF_COORDS, false),
            coordsCorner = RecorderOsdCorner.fromStored(
                prefs.getString(PREF_COORDS_CORNER, null),
                RecorderOsdCorner.SW,
            ),
            coordsPollSec = clampPollSec(
                prefs.getInt(PREF_COORDS_POLL, DEFAULT_COORDS_POLL_SEC),
                DEFAULT_COORDS_POLL_SEC,
            ),
            textScale = clampScale(prefs.getFloat(PREF_SCALE, DEFAULT_TEXT_SCALE)),
            colorIndex = RecorderOsdColors.normalizeIndex(prefs.getInt(PREF_COLOR, 0)),
        )

    fun save(prefs: SharedPreferences, settings: RecorderOsdSettings) {
        prefs.edit()
            .putBoolean(PREF_DATE, settings.dateEnabled)
            .putString(PREF_DATE_CORNER, settings.dateCorner.name)
            .putBoolean(PREF_SPEED, settings.speedEnabled)
            .putString(PREF_SPEED_CORNER, settings.speedCorner.name)
            .putInt(PREF_SPEED_POLL, clampPollSec(settings.speedPollSec, DEFAULT_SPEED_POLL_SEC))
            .putBoolean(PREF_COORDS, settings.coordsEnabled)
            .putString(PREF_COORDS_CORNER, settings.coordsCorner.name)
            .putInt(PREF_COORDS_POLL, clampPollSec(settings.coordsPollSec, DEFAULT_COORDS_POLL_SEC))
            .putFloat(PREF_SCALE, clampScale(settings.textScale))
            .putInt(PREF_COLOR, RecorderOsdColors.normalizeIndex(settings.colorIndex))
            .apply()
    }

    fun loadAccessToken(prefs: SharedPreferences): String =
        prefs.getString(PREF_TOKEN, "").orEmpty()

    fun loadApiPort(prefs: SharedPreferences): Int =
        prefs.getInt(PREF_PORT, 0)

    fun saveAccess(prefs: SharedPreferences, token: String?, port: Int?) {
        val editor = prefs.edit()
        if (token.isNullOrBlank()) editor.remove(PREF_TOKEN) else editor.putString(PREF_TOKEN, token)
        if (port == null || port <= 0) editor.remove(PREF_PORT) else editor.putInt(PREF_PORT, port)
        editor.apply()
    }
}
