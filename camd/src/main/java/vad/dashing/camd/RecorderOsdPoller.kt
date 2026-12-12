package vad.dashing.camd

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import vad.dashing.tbox.localaccess.LocalAccessClient
import vad.dashing.tbox.localaccess.LocalAccessContract

/**
 * Background poll of Monitor `car_speed` / `geo_position` for the recorder OSD.
 * Runs only while recording and only for enabled overlays; renews the localaccess
 * token on 401 like mqtt.
 */
class RecorderOsdPoller(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val hub: RecorderOsdHub,
    private val onLive: (RecorderOsdLive) -> Unit = {},
) {
    @Volatile
    private var running = false
    @Volatile
    private var pairBusy = false
    private var thread: Thread? = null
    private var lastSpeedPollMs = 0L
    private var lastCoordsPollMs = 0L
    private var lastRenewMs = 0L

    fun start() {
        if (running) return
        running = true
        thread = Thread({
            try {
                loop()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                running = false
            }
        }, "camd-osd-poll").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
        lastSpeedPollMs = 0L
        lastCoordsPollMs = 0L
    }

    /**
     * Interactive consent (toggle Speed/Coords or the «Подключить» button),
     * same flow as mqtt «Отправить запрос». Concurrent calls are ignored.
     */
    fun requestAccessInteractive(onStatus: (String) -> Unit) {
        if (pairBusy) return
        pairBusy = true
        Thread({
            try {
                onStatus("Запрос доступа у TBox Monitor…")
                val result = LocalAccessClient.awaitAccess(context) {
                    onStatus("Подтвердите доступ в окне TBox Monitor")
                }
                if (result.granted) {
                    RecorderOsdPrefs.saveAccess(prefs, result.accessToken, result.port)
                    val message = if (result.serverEnabled == false) {
                        "Доступ разрешён. Включите API в TBox Monitor: Настройки → API"
                    } else {
                        "Доступ разрешён"
                    }
                    publish(hub.live.copy(accessOk = true, statusMessage = message))
                    onStatus(message)
                } else {
                    val message = localAccessMessage(result.status)
                    publish(hub.live.copy(accessOk = false, statusMessage = message))
                    onStatus(message)
                }
            } finally {
                pairBusy = false
            }
        }, "camd-osd-pair").apply { isDaemon = true; start() }
    }

    private fun loop() {
        while (running && !Thread.currentThread().isInterrupted) {
            val settings = hub.settings
            if (!settings.needsMonitor) {
                sleepQuiet(2_000L)
                continue
            }
            val now = System.currentTimeMillis()
            val needSpeed = settings.speedEnabled &&
                RecorderOsdPoll.due(now, lastSpeedPollMs, settings.speedPollSec)
            val needCoords = settings.coordsEnabled &&
                RecorderOsdPoll.due(now, lastCoordsPollMs, settings.coordsPollSec)
            if (needSpeed || needCoords) {
                pollOnce(settings, needSpeed, needCoords)
            }
            val sleep = RecorderOsdPoll.sleepMs(
                settings,
                System.currentTimeMillis(),
                lastSpeedPollMs,
                lastCoordsPollMs,
            )
            sleepQuiet(sleep.coerceAtLeast(200L))
        }
    }

    private fun pollOnce(settings: RecorderOsdSettings, needSpeed: Boolean, needCoords: Boolean) {
        var token = RecorderOsdPrefs.loadAccessToken(prefs)
        var port = RecorderOsdPrefs.loadApiPort(prefs)
        if (token.isBlank() || port <= 0) {
            if (!renewAccess(interactive = false)) {
                publish(
                    hub.live.copy(
                        accessOk = false,
                        statusMessage = "Нужен доступ к TBox Monitor (кнопка ниже)",
                        speedKmh = if (settings.speedEnabled) null else hub.live.speedKmh,
                        latitude = if (settings.coordsEnabled) null else hub.live.latitude,
                        longitude = if (settings.coordsEnabled) null else hub.live.longitude,
                    ),
                )
                markPolled(needSpeed, needCoords)
                return
            }
            token = RecorderOsdPrefs.loadAccessToken(prefs)
            port = RecorderOsdPrefs.loadApiPort(prefs)
        }
        try {
            var speed = hub.live.speedKmh
            var lat = hub.live.latitude
            var lon = hub.live.longitude
            if (needSpeed) {
                val samples = MonitorSignalsClient.fetch(
                    port = port,
                    token = token,
                    ids = listOf(RecorderOsdPoll.SIGNAL_SPEED),
                    source = RecorderOsdPoll.SOURCE_SPEED,
                )
                val sample = samples.firstOrNull { it.id == RecorderOsdPoll.SIGNAL_SPEED }
                speed = if (sample?.available == true) sample.number else null
                lastSpeedPollMs = System.currentTimeMillis()
            }
            if (needCoords) {
                // Token may have been rotated by the first call's renew path; re-read.
                token = RecorderOsdPrefs.loadAccessToken(prefs)
                port = RecorderOsdPrefs.loadApiPort(prefs)
                val samples = MonitorSignalsClient.fetch(
                    port = port,
                    token = token,
                    ids = listOf(RecorderOsdPoll.SIGNAL_COORDS),
                    source = RecorderOsdPoll.SOURCE_COORDS,
                )
                val sample = samples.firstOrNull { it.id == RecorderOsdPoll.SIGNAL_COORDS }
                if (sample?.available == true) {
                    lat = sample.latitude
                    lon = sample.longitude
                } else {
                    lat = null
                    lon = null
                }
                lastCoordsPollMs = System.currentTimeMillis()
            }
            publish(
                RecorderOsdLive(
                    speedKmh = speed,
                    latitude = lat,
                    longitude = lon,
                    accessOk = true,
                    statusMessage = "TBox Monitor подключён",
                ),
            )
        } catch (error: MonitorSignalsHttpException) {
            if (error.httpStatus == 401) {
                if (renewAccess(interactive = false)) {
                    // Retry once on the next loop pass.
                    if (needSpeed) lastSpeedPollMs = 0L
                    if (needCoords) lastCoordsPollMs = 0L
                    return
                }
            }
            Log.i(LOG_TAG, "signals: ${error.message}")
            publish(
                hub.live.copy(
                    accessOk = false,
                    statusMessage = error.message ?: "Monitor недоступен",
                ),
            )
            markPolled(needSpeed, needCoords)
        } catch (error: Exception) {
            Log.i(LOG_TAG, "signals: ${error.message ?: error.javaClass.simpleName}")
            publish(
                hub.live.copy(
                    accessOk = false,
                    statusMessage = error.message ?: "Monitor недоступен",
                ),
            )
            markPolled(needSpeed, needCoords)
        }
    }

    private fun publish(live: RecorderOsdLive) {
        hub.publishLive(live)
        onLive(live)
    }

    private fun markPolled(needSpeed: Boolean, needCoords: Boolean) {
        val now = System.currentTimeMillis()
        if (needSpeed) lastSpeedPollMs = now
        if (needCoords) lastCoordsPollMs = now
    }

    private fun renewAccess(interactive: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!interactive && now - lastRenewMs < RENEW_PERIOD_MS) return false
        lastRenewMs = now
        val result = LocalAccessClient.getAccess(context, interactive = interactive)
        if (!result.granted) {
            val status = LocalAccessClient.getStatus(context)
            publish(
                hub.live.copy(
                    accessOk = false,
                    statusMessage = localAccessMessage(status.status),
                ),
            )
            return false
        }
        RecorderOsdPrefs.saveAccess(prefs, result.accessToken, result.port)
        if (result.serverEnabled == false) {
            publish(
                hub.live.copy(
                    accessOk = false,
                    statusMessage = "Включите API в TBox Monitor: Настройки → API",
                ),
            )
            return false
        }
        return true
    }

    private fun sleepQuiet(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    companion object {
        private const val LOG_TAG = "CamdOsd"
        private const val RENEW_PERIOD_MS = 30_000L

        fun localAccessMessage(status: String): String = when (status) {
            LocalAccessContract.STATUS_DENIED -> "Доступ отклонён в TBox Monitor"
            LocalAccessContract.STATUS_PENDING -> "Ожидание подтверждения в TBox Monitor"
            LocalAccessContract.STATUS_CONSENT_REQUIRED -> "Окно TBox Monitor закрыто без ответа"
            LocalAccessContract.STATUS_UNAVAILABLE -> "TBox Monitor не запущен"
            LocalAccessContract.STATUS_UNKNOWN_CLIENT -> "TBox Monitor не узнал приложение"
            LocalAccessContract.STATUS_NOT_SUPPORTED ->
                "TBox Monitor не найден или старой версии"
            else -> "TBox Monitor: $status"
        }
    }
}
