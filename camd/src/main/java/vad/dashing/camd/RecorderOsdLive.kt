package vad.dashing.camd

/**
 * Latest Monitor telemetry for the recorder OSD.
 * Written by [RecorderOsdPoller], read by [RecorderEngine] / [RecorderOsdOverlay].
 */
data class RecorderOsdLive(
    val speedKmh: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accessOk: Boolean = false,
    val statusMessage: String = "",
)

/**
 * Shared OSD state between UI, poller and the GL encode threads.
 * Settings and live telemetry are replaced atomically; engines re-read each frame/second.
 */
class RecorderOsdHub {
    @Volatile
    var settings: RecorderOsdSettings = RecorderOsdSettings()
        private set

    @Volatile
    var live: RecorderOsdLive = RecorderOsdLive()
        private set

    fun publishSettings(value: RecorderOsdSettings) {
        settings = value
    }

    fun publishLive(value: RecorderOsdLive) {
        live = value
    }

    fun stackedLines(nowMs: Long = System.currentTimeMillis()): Map<RecorderOsdCorner, List<String>> {
        val cfg = settings
        val telemetry = live
        return RecorderOsdLayout.stack(
            settings = cfg,
            dateText = if (cfg.dateEnabled) RecorderOsdFormat.dateTime(nowMs) else null,
            speedText = if (cfg.speedEnabled) RecorderOsdFormat.speedKmh(telemetry.speedKmh) else null,
            coordsText = if (cfg.coordsEnabled) {
                RecorderOsdFormat.coords(telemetry.latitude, telemetry.longitude)
            } else {
                null
            },
        )
    }
}
