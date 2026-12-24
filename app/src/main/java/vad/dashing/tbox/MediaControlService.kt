package vad.dashing.tbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.LinkedHashSet
import java.net.HttpURLConnection
import java.net.URL
import vad.dashing.tbox.radio.RadioPlayer
import vad.dashing.tbox.radio.RADIO_PLAYER_PACKAGE
import vad.dashing.tbox.radio.hasOtherPlayerStarted

const val MUSIC_WIDGET_DATA_KEY = "musicWidget"
const val MUSIC_COVER_WIDGET_DATA_KEY = "musicCoverWidget"
const val MUSIC_SQUARE_WIDGET_DATA_KEY = "musicSquareWidget"
const val MUSIC_BUTTONS_WIDGET_HORIZONTAL_DATA_KEY = "musicButtonsWidgetHorizontal"
const val MUSIC_BUTTONS_WIDGET_VERTICAL_DATA_KEY = "musicButtonsWidgetVertical"

/** Full music tile or buttons-only (H/V) variants that share media player config. */
fun isMusicWidgetDataKey(dataKey: String): Boolean {
    return dataKey == MUSIC_WIDGET_DATA_KEY ||
        dataKey == MUSIC_COVER_WIDGET_DATA_KEY ||
        dataKey == MUSIC_SQUARE_WIDGET_DATA_KEY ||
        dataKey == MUSIC_BUTTONS_WIDGET_HORIZONTAL_DATA_KEY ||
        dataKey == MUSIC_BUTTONS_WIDGET_VERTICAL_DATA_KEY
}

/** Music widgets that show player/track text rather than controls only. */
fun isFullMusicWidgetDataKey(dataKey: String): Boolean {
    return dataKey == MUSIC_WIDGET_DATA_KEY || dataKey == MUSIC_COVER_WIDGET_DATA_KEY
}

/** Album-art toggle in Advanced (standard column or square cell). */
fun supportsMusicAlbumArtToggle(dataKey: String): Boolean {
    return dataKey == MUSIC_WIDGET_DATA_KEY || dataKey == MUSIC_SQUARE_WIDGET_DATA_KEY
}

/** Album-art column width / side (standard music widget only). */
fun supportsMusicAlbumArtLayoutSettings(dataKey: String): Boolean {
    return dataKey == MUSIC_WIDGET_DATA_KEY
}

/** Player header icon next to title (full + square music widgets). */
fun supportsMusicPlayerHeaderIconSetting(dataKey: String): Boolean {
    return isFullMusicWidgetDataKey(dataKey) || dataKey == MUSIC_SQUARE_WIDGET_DATA_KEY
}

/** Playback controls height percent (standard + cover only; not square). */
fun supportsMusicControlsHeightSetting(dataKey: String): Boolean {
    return isFullMusicWidgetDataKey(dataKey)
}

/** After [launchPlayerApp] from a cold start, re-send play if session still not playing (matches widget auto-play verify). */
private const val LAUNCH_PLAYER_VERIFY_DELAY_MS = 4000L
/** After manual play button launch: if session exists but still paused, send one more play command. */
private const val LAUNCH_PLAYER_MANUAL_LATE_PLAY_RETRY_DELAY_MS = 7000L
/** Poll cadence for early play/session detection after external player launch. */
private const val PLAYER_LAUNCH_STATE_POLL_MS = 500L
/** Keep an automation media source subscribed until cold-start and late play retries can see the session. */
internal const val MEDIA_AUTOMATION_SOURCE_HOLD_MS =
    LAUNCH_PLAYER_MANUAL_LATE_PLAY_RETRY_DELAY_MS + PLAYER_LAUNCH_STATE_POLL_MS
/** Upper bound for a buffered album-art HTTP body before decoding. */
private const val ALBUM_ART_MAX_HTTP_BODY_BYTES = 16 * 1024 * 1024
private const val MEDIA_CONTROL_PREFS = "media_control"
private const val PREF_LAST_PLAYED_PACKAGE = "last_played_package"

enum class SupportedMediaPlayer(
    val packageName: String,
    val titleRes: Int,
    val iconRes: Int
) {
    HEAD_UNIT_RADIO(
        packageName = RADIO_PLAYER_PACKAGE,
        titleRes = R.string.media_player_head_unit_radio,
        iconRes = R.drawable.player_head_unit_radio
    ),
    BLUETOOTH_PHONE(
        packageName = "com.android.bluetooth",
        titleRes = R.string.media_player_bluetooth_phone,
        iconRes = R.drawable.player_bluetooth
    );

    companion object {
        fun fromPackage(packageName: String): SupportedMediaPlayer? {
            val normalizedPackage = packageName.trim().lowercase()
            if (normalizedPackage.isBlank()) return null
            return entries.firstOrNull { it.packageName == normalizedPackage }
        }
    }
}

data class MediaPlayerState(
    /** Non-null when [packageName] matches a built-in entry; otherwise UI uses a generic icon/label. */
    val player: SupportedMediaPlayer?,
    val artist: String = "",
    val track: String = "",
    /** Album / track artwork when MediaMetadata provides it; null → UI falls back to app icon. */
    val albumArt: ImageBitmap? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val positionUpdateTimeMs: Long = 0L,
    val isPlaying: Boolean = false,
    val hasSession: Boolean = false,
    /**
     * [SystemClock.elapsedRealtime] when this package last transitioned into a playing state.
     * Used by music widgets with follow-playback enabled.
     */
    val lastBecamePlayingElapsedRealtimeMs: Long = 0L,
    /** True when the session advertises heart ratings ([Rating.RATING_HEART]). */
    val supportsHeartRating: Boolean = false,
    /** Current heart rating from metadata (liked). */
    val isLiked: Boolean = false,
)

data class MediaWidgetState(
    val player: SupportedMediaPlayer? = null,
    val artist: String = "",
    val track: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val positionUpdateTimeMs: Long = 0L,
    val isPlaying: Boolean = false,
    val controlsAvailable: Boolean = false,
    val notificationAccessGranted: Boolean = false
)

/**
 * Canonical package name for media widget selection and MediaSession matching.
 * Accepts any plausible Android package id (launcher apps); known players use enum aliases.
 */
fun canonicalMediaPlayerPackage(raw: String): String? {
    val trimmed = raw.trim().lowercase()
    if (trimmed.isBlank()) return null
    val mapped = when (trimmed) {
        "ru.yandex.radio" -> "ru.yandex.mobile.fmradio"
        else -> trimmed
    }
    SupportedMediaPlayer.fromPackage(mapped)?.packageName?.let { return it }
    if (!mapped.contains('.')) return null
    if (mapped.length > 200) return null
    if (mapped.any { ch ->
            ch !in 'a'..'z' && ch !in '0'..'9' && ch != '.' && ch != '_'
        }
    ) {
        return null
    }
    return mapped
}

fun normalizeMediaPlayerPackages(rawPackages: Collection<String>): Set<String> {
    val out = LinkedHashSet<String>()
    for (raw in rawPackages) {
        canonicalMediaPlayerPackage(raw)?.let { out.add(it) }
    }
    return out
}

fun defaultMediaPlayerPackages(): Set<String> = emptySet()

fun orderedMediaPlayerPackages(rawPackages: Collection<String>): List<String> {
    val orderedUnique = LinkedHashSet<String>()
    for (raw in rawPackages) {
        canonicalMediaPlayerPackage(raw)?.let { orderedUnique.add(it) }
    }
    if (orderedUnique.isEmpty()) return emptyList()
    val knownOrdered = SupportedMediaPlayer.entries
        .map { it.packageName }
        .filter { it in orderedUnique }
    val knownSet = knownOrdered.toSet()
    val extras = orderedUnique.filter { it !in knownSet }
    return knownOrdered + extras
}

fun resolveMediaPlayersForWidget(config: FloatingDashboardWidgetConfig): Set<String> {
    if (!isMusicWidgetDataKey(config.dataKey)) return emptySet()
    val selected = normalizeMediaPlayerPackages(config.mediaPlayers)
    return if (selected.isEmpty()) defaultMediaPlayerPackages() else selected
}

fun resolveSelectedMediaPlayerForWidget(config: FloatingDashboardWidgetConfig): String {
    return canonicalMediaPlayerPackage(config.mediaSelectedPlayer).orEmpty()
}

/** Package playing now; the one that started last when several play at once. */
internal fun currentlyPlayingPackage(states: Map<String, MediaPlayerState>): String? =
    states.entries
        .filter { it.value.isPlaying }
        .maxByOrNull { it.value.lastBecamePlayingElapsedRealtimeMs }
        ?.key

/**
 * Player to launch when no media session took a play command: the requested one, then the
 * widget's list, then the player that played last (kept across reboots).
 */
internal fun mediaLaunchTarget(
    selectedPackages: Set<String>,
    preferredPackage: String,
    lastPlayedPackage: String?,
): String? =
    canonicalMediaPlayerPackage(preferredPackage)
        ?: orderedMediaPlayerPackages(selectedPackages).firstOrNull()
        ?: lastPlayedPackage?.let(::canonicalMediaPlayerPackage)

fun collectMediaPlayersFromWidgetConfigs(
    configs: List<FloatingDashboardWidgetConfig>
): Set<String> {
    return configs
        .asSequence()
        .filter { isMusicWidgetDataKey(it.dataKey) }
        .flatMap { resolveMediaPlayersForWidget(it).asSequence() }
        .toSet()
}

object SharedMediaControlService {
    private val launchPlayerVerifyExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        runCatching {
            TboxRepository.addLog("ERROR", "MediaControl", "Launch verify error: ${throwable.message}")
        }
    }
    private val launchPlayerVerifyScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default + launchPlayerVerifyExceptionHandler)

    private var appContext: Context? = null
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeSessionsListenerRegistered: Boolean = false
    private var listenerComponent: ComponentName? = null
    private var notificationAccessGranted: Boolean = false
    /** Registered once; expires album-art failure cooldowns when the network comes back. */
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var lastPlayedPackage: String? = null
    private var lastPlayedLoaded: Boolean = false

    private val sourceSelections = mutableMapOf<String, Set<String>>()
    private val sourceHolds = mutableMapOf<String, MediaSourceSelectionHold>()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var requestedPackages: Set<String> = emptySet()
    /** Listen to every active session, not only packages pinned by a music widget. */
    private var followActiveSessions: Boolean = false

    private val controllers = mutableMapOf<String, MediaController>()
    private val controllerCallbacks = mutableMapOf<String, MediaController.Callback>()

    private data class AlbumArtCacheEntry(
        val key: String,
        val image: ImageBitmap?,
        /**
         * [SystemClock.elapsedRealtime] of the last fully failed URI fetch cycle for [key],
         * 0 when nothing failed yet. Failures are retried after the cooldown instead of
         * being cached forever, so a cover appears once the connection recovers.
         */
        val failedAtElapsedRealtimeMs: Long = 0L,
    )

    /** Play flags of the last published sessions; null until the first snapshot after (re)start. */
    private var previousPlayingByPackage: Map<String, Boolean>? = null

    private val albumArtCache = mutableMapOf<String, AlbumArtCacheEntry>()
    /** Package → album-art URI currently being fetched (or retried). */
    private val pendingAlbumArtUriLoads = mutableMapOf<String, String>()

    private val _playerStates = MutableStateFlow<Map<String, MediaPlayerState>>(emptyMap())
    val playerStates: StateFlow<Map<String, MediaPlayerState>> = _playerStates.asStateFlow()

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener {
            activeControllers ->
        synchronized(this) {
            if (!shouldMonitorLocked()) return@OnActiveSessionsChangedListener
            syncControllersLocked(activeControllers.orEmpty())
            publishPlayerStatesLocked()
        }
    }

    /**
     * Keep MediaSession callbacks for whatever is playing, including when no music widget
     * is on screen. Album art is still loaded only for packages a widget asked for.
     */
    fun startActiveSessionMonitor(context: Context) {
        synchronized(this) {
            initializeLocked(context)
            followActiveSessions = true
            refreshRequestedPackagesLocked()
        }
    }

    fun updateSourceSelection(
        context: Context,
        sourceId: String,
        mediaPackages: Set<String>
    ) {
        if (sourceId.isBlank()) return
        synchronized(this) {
            initializeLocked(context)
            val normalized = normalizeMediaPlayerPackages(mediaPackages)
            if (normalized.isEmpty()) {
                sourceSelections.remove(sourceId)
            } else {
                sourceSelections[sourceId] = normalized
            }
            refreshRequestedPackagesLocked()
        }
    }

    fun clearSourceSelection(sourceId: String) {
        if (sourceId.isBlank()) return
        synchronized(this) {
            sourceHolds.remove(sourceId)?.cancel()
            sourceSelections.remove(sourceId)
            refreshRequestedPackagesLocked()
        }
    }

    /**
     * Release [sourceId] after [holdMs], unless a newer hold or [clearSourceSelection] cancelled it.
     * Used so play retries after a cold player launch still see the requested package.
     */
    internal fun scheduleSourceSelectionRelease(sourceId: String, holdMs: Long) {
        if (sourceId.isBlank() || holdMs <= 0L) return
        val generation: Int
        synchronized(this) {
            generation = sourceHoldLocked(sourceId).beginHold(SystemClock.elapsedRealtime(), holdMs)
        }
        launchPlayerVerifyScope.launch {
            delay(holdMs)
            synchronized(this@SharedMediaControlService) {
                val hold = sourceHolds[sourceId] ?: return@synchronized
                if (!hold.consumeRelease(generation)) return@synchronized
                sourceHolds.remove(sourceId)
                sourceSelections.remove(sourceId)
                refreshRequestedPackagesLocked()
            }
        }
    }

    /** Immediate clear unless a play/pause hold from [scheduleSourceSelectionRelease] is still active. */
    internal fun clearSourceSelectionIfNotHeld(sourceId: String) {
        if (sourceId.isBlank()) return
        synchronized(this) {
            val hold = sourceHolds[sourceId]
            if (hold != null && hold.isHeld(SystemClock.elapsedRealtime())) return
            sourceHolds.remove(sourceId)?.cancel()
            sourceSelections.remove(sourceId)
            refreshRequestedPackagesLocked()
        }
    }

    private fun sourceHoldLocked(sourceId: String): MediaSourceSelectionHold {
        return sourceHolds.getOrPut(sourceId) { MediaSourceSelectionHold() }
    }

    fun resolveWidgetState(
        selectedPackages: Set<String>,
        currentStates: Map<String, MediaPlayerState> = playerStates.value,
        preferredPackage: String = ""
    ): MediaWidgetState {
        val refreshedStates = synchronized(this) {
            updateNotificationAccessLocked()
            if (requestedPackages.isNotEmpty() &&
                notificationAccessGranted &&
                _playerStates.value.isEmpty()
            ) {
                startMonitoringLocked()
                syncControllersLocked()
                publishPlayerStatesLocked()
            }
            _playerStates.value
        }
        val effectiveStates = if (refreshedStates.isNotEmpty() || currentStates.isEmpty()) {
            refreshedStates
        } else {
            currentStates
        }
        val orderedSelected = orderedMediaPlayerPackages(selectedPackages)
        if (orderedSelected.isEmpty()) {
            return MediaWidgetState(notificationAccessGranted = isNotificationAccessGranted())
        }

        val normalizedPreferred = normalizeMediaPlayerPackages(listOf(preferredPackage)).firstOrNull()
        val prioritizedPackages = if (normalizedPreferred != null && normalizedPreferred in orderedSelected) {
            listOf(normalizedPreferred) + orderedSelected.filterNot { it == normalizedPreferred }
        } else {
            orderedSelected
        }

        val selectedState = if (normalizedPreferred != null) {
            effectiveStates[normalizedPreferred]
        } else {
            val candidates = prioritizedPackages.mapNotNull { effectiveStates[it] }
            candidates.firstOrNull { it.isPlaying }
                ?: candidates.firstOrNull { it.track.isNotBlank() || it.artist.isNotBlank() }
                ?: candidates.firstOrNull { it.hasSession }
        }

        val fallbackPlayer = selectedState?.player
            ?: SupportedMediaPlayer.fromPackage(prioritizedPackages.firstOrNull().orEmpty())

        val radioState = if (RadioPlayer.isRadioPackage(normalizedPreferred) &&
            RadioPlayer.isRadioPackage(prioritizedPackages.firstOrNull())
        ) {
            RadioPlayer.state.value
        } else {
            null
        }
        if (radioState != null) {
            return MediaWidgetState(
                player = SupportedMediaPlayer.HEAD_UNIT_RADIO,
                artist = radioState.bandLabel,
                track = if (radioState.tuningReported) radioState.trackLabel else "",
                isPlaying = radioState.isPlaying,
                controlsAvailable = radioState.backendAvailable,
                notificationAccessGranted = isNotificationAccessGranted()
            )
        }

        return MediaWidgetState(
            player = fallbackPlayer,
            artist = selectedState?.artist.orEmpty(),
            track = selectedState?.track.orEmpty(),
            durationMs = selectedState?.durationMs ?: 0L,
            positionMs = selectedState?.positionMs ?: 0L,
            playbackSpeed = selectedState?.playbackSpeed ?: 1f,
            positionUpdateTimeMs = selectedState?.positionUpdateTimeMs ?: 0L,
            isPlaying = selectedState?.isPlaying == true,
            controlsAvailable = selectedState?.hasSession == true,
            notificationAccessGranted = isNotificationAccessGranted()
        )
    }

    fun skipToPrevious(selectedPackages: Set<String>, preferredPackage: String = "") {
        if (RadioPlayer.isRadioPackage(preferredPackage) ||
            (preferredPackage.isBlank() && preferredTargetsRadio(selectedPackages))
        ) {
            RadioPlayer.commandSeekPrevious()
            return
        }
        synchronized(this) {
            syncControllersLocked()
            resolveControllerLocked(
                selectedPackages = selectedPackages,
                preferredPackage = preferredPackage,
                strictPreferred = preferredPackage.isNotBlank()
            )
                ?.transportControls
                ?.skipToPrevious()
        }
    }

    fun playPause(
        context: Context,
        selectedPackages: Set<String>,
        preferredPackage: String = "",
        keepPlayerForeground: Boolean = false, // anymani: опция независима от автозапуска
        launchWidgetConfig: FloatingDashboardWidgetConfig? = null,
    ) {
        if (RadioPlayer.isRadioPackage(preferredPackage) ||
            (preferredPackage.isBlank() && preferredTargetsRadio(selectedPackages))
        ) {
            RadioPlayer.commandPlayPause()
            return
        }
        var controllerHandled = false
        synchronized(this) {
            syncControllersLocked()
            val controller = resolveControllerLocked(
                selectedPackages = selectedPackages,
                preferredPackage = preferredPackage,
                strictPreferred = preferredPackage.isNotBlank()
            )
            if (controller != null) {
                val isPlaying = controller.playbackState.isPlayingState()
                if (isPlaying) {
                    controller.transportControls.pause()
                } else {
                    controller.transportControls.play()
                }
                controllerHandled = true
            }
        }
        if (controllerHandled) return

        val targetPackage = resolveTargetPackage(
            selectedPackages = selectedPackages,
            preferredPackage = preferredPackage
        ) ?: return
        sendMediaPlayKeyEvent(context.applicationContext, targetPackage)
        launchPlayerApp(
            context.applicationContext,
            targetPackage,
            scheduleColdStartPlayRetry = true,
            keepPlayerForeground = keepPlayerForeground, // anymani: передаём флаг при ручном запуске
            scheduleLateSessionPlayRetry = true,
            launchWidgetConfig = launchWidgetConfig,
        )
    }

    fun play(
        context: Context,
        selectedPackages: Set<String>,
        preferredPackage: String = "",
        keepPlayerForeground: Boolean = false, // anymani: опция для отключения возврата лаунчера
        launchWidgetConfig: FloatingDashboardWidgetConfig? = null,
    ) {
        if (RadioPlayer.isRadioPackage(preferredPackage) ||
            (preferredPackage.isBlank() && preferredTargetsRadio(selectedPackages))
        ) {
            RadioPlayer.commandPlay()
            return
        }
        var controllerHandled = false
        synchronized(this) {
            syncControllersLocked()
            val controller = resolveControllerLocked(
                selectedPackages = selectedPackages,
                preferredPackage = preferredPackage,
                strictPreferred = preferredPackage.isNotBlank()
            )
            if (controller != null) {
                if (!controller.playbackState.isPlayingState()) {
                    controller.transportControls.play()
                }
                controllerHandled = true
            }
        }
        if (controllerHandled) return

        val targetPackage = resolveTargetPackage(
            selectedPackages = selectedPackages,
            preferredPackage = preferredPackage
        ) ?: return
        sendMediaPlayKeyEvent(context.applicationContext, targetPackage)
        launchPlayerApp(
            context.applicationContext,
            targetPackage,
            scheduleColdStartPlayRetry = true,
            keepPlayerForeground = keepPlayerForeground, // anymani: передаём флаг в launchPlayerApp
            scheduleLateSessionPlayRetry = true,
            launchWidgetConfig = launchWidgetConfig,
        )
    }

    fun skipToNext(selectedPackages: Set<String>, preferredPackage: String = "") {
        if (RadioPlayer.isRadioPackage(preferredPackage) ||
            (preferredPackage.isBlank() && preferredTargetsRadio(selectedPackages))
        ) {
            RadioPlayer.commandSeekNext()
            return
        }
        synchronized(this) {
            syncControllersLocked()
            resolveControllerLocked(
                selectedPackages = selectedPackages,
                preferredPackage = preferredPackage,
                strictPreferred = preferredPackage.isNotBlank()
            )
                ?.transportControls
                ?.skipToNext()
        }
    }

    /** Only the radio is selected in the widget (no MediaSession player picked). */
    private fun preferredTargetsRadio(selectedPackages: Set<String>): Boolean {
        val active = selectedPackages.filterNot { RadioPlayer.isRadioPackage(it) }
        return RadioPlayer.isRadioPackage(selectedPackages.firstOrNull()) && active.isEmpty()
    }

    fun toggleHeartRating(selectedPackages: Set<String>, preferredPackage: String = "") {
        synchronized(this) {
            syncControllersLocked()
            val controller = resolveControllerLocked(
                selectedPackages = selectedPackages,
                preferredPackage = preferredPackage,
                strictPreferred = preferredPackage.isNotBlank()
            ) ?: return
            if (!controller.supportsHeartRating()) return
            val packageName = canonicalMediaPlayerPackage(controller.packageName) ?: return
            val liked = controller.metadata.extractIsLikedHeart()
            val newLiked = !liked
            controller.transportControls.setRating(Rating.newHeartRating(newLiked))
            val current = _playerStates.value
            val prev = current[packageName] ?: return
            _playerStates.value = current + (
                packageName to prev.copy(
                    supportsHeartRating = true,
                    isLiked = newLiked,
                )
            )
        }
    }

    internal fun scheduleColdStartPlayRetryIfNeeded(
        appContext: Context,
        targetPackage: String,
    ) {
        launchPlayerVerifyScope.launch {
            try {
                delay(LAUNCH_PLAYER_VERIFY_DELAY_MS)
                val needsRetry = synchronized(this@SharedMediaControlService) {
                    initializeLocked(appContext)
                    syncControllersLocked()
                    val controller = resolveControllerLocked(
                        selectedPackages = setOf(targetPackage),
                        preferredPackage = targetPackage,
                        strictPreferred = true
                    )
                    controller == null || !controller.playbackState.isPlayingState()
                }
                if (!needsRetry) return@launch
                sendMediaPlayKeyEvent(appContext, targetPackage)
                // Wake only: do not re-apply freeform / stock / VD / DCL (avoids a second UI launch
                // and tearing down an active freeform session ~4s after the first cold play).
                withContext(Dispatchers.Main) {
                    launchPackageFullscreen(appContext, targetPackage)
                }
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "MediaControl", "Cold start retry failed: ${e.message}")
            }
        }
    }

    internal fun scheduleLateSessionPlayRetryIfNeeded(appContext: Context, targetPackage: String) {
        launchPlayerVerifyScope.launch {
            try {
                val deadline = SystemClock.elapsedRealtime() + LAUNCH_PLAYER_MANUAL_LATE_PLAY_RETRY_DELAY_MS
                var shouldSendFallbackKey = false
                while (SystemClock.elapsedRealtime() < deadline) {
                    var shouldExit = false
                    synchronized(this@SharedMediaControlService) {
                        initializeLocked(appContext)
                        syncControllersLocked()
                        val controller = resolveControllerLocked(
                            selectedPackages = setOf(targetPackage),
                            preferredPackage = targetPackage,
                            strictPreferred = true
                        )
                        when {
                            controller == null -> Unit
                            controller.playbackState.isPlayingState() -> {
                                shouldExit = true
                            }
                            else -> {
                                controller.transportControls.play()
                                shouldSendFallbackKey = true
                                shouldExit = true
                            }
                        }
                    }
                    if (shouldExit) break
                    delay(PLAYER_LAUNCH_STATE_POLL_MS)
                }
                if (shouldSendFallbackKey) {
                    sendMediaPlayKeyEvent(appContext, targetPackage)
                }
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "MediaControl", "Late play retry failed: ${e.message}")
            }
        }
    }

    internal fun scheduleDeferredMainReturnOnPlaybackStartIfNeeded(
        appContext: Context,
        targetPackage: String,
        maxWaitMs: Long = DeferredMainActivityRequest.AFTER_MUSIC_WIDGET_PLAYER_LAUNCH_MS
    ) {
        launchPlayerVerifyScope.launch {
            try {
                val deadline = SystemClock.elapsedRealtime() + maxWaitMs.coerceAtLeast(0L)
                while (SystemClock.elapsedRealtime() < deadline) {
                    val isPlaying = synchronized(this@SharedMediaControlService) {
                        initializeLocked(appContext)
                        syncControllersLocked()
                        val controller = resolveControllerLocked(
                            selectedPackages = setOf(targetPackage),
                            preferredPackage = targetPackage,
                            strictPreferred = true
                        )
                        controller?.playbackState.isPlayingState()
                    }
                    if (isPlaying) {
                        DeferredMainActivityRequest.scheduleReturnAfterExternalPlayerLaunchIfMainWasVisible(
                            context = appContext,
                            delayMs = 0L
                        )
                        return@launch
                    }
                    delay(PLAYER_LAUNCH_STATE_POLL_MS)
                }
                DeferredMainActivityRequest.scheduleReturnAfterExternalPlayerLaunchIfMainWasVisible(
                    context = appContext,
                    delayMs = 0L
                )
            } catch (e: Exception) {
                TboxRepository.addLog("ERROR", "MediaControl", "Deferred main return failed: ${e.message}")
            }
        }
    }

    private fun initializeLocked(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
        val contextRef = appContext ?: return
        if (!lastPlayedLoaded) {
            lastPlayedLoaded = true
            lastPlayedPackage = contextRef
                .getSharedPreferences(MEDIA_CONTROL_PREFS, Context.MODE_PRIVATE)
                .getString(PREF_LAST_PLAYED_PACKAGE, null)
                ?.let(::canonicalMediaPlayerPackage)
        }
        if (mediaSessionManager == null) {
            mediaSessionManager = contextRef.getSystemService(MediaSessionManager::class.java)
        }
        if (listenerComponent == null) {
            listenerComponent = ComponentName(contextRef, MediaControlNotificationListenerService::class.java)
        }
        if (networkCallback == null) {
            registerAlbumArtNetworkCallbackLocked(contextRef)
        }
        updateNotificationAccessLocked()
    }

    private fun refreshRequestedPackagesLocked() {
        requestedPackages = sourceSelections.values
            .flatMap { it }
            .toSet()
        updateNotificationAccessLocked()

        if (!shouldMonitorLocked()) {
            stopMonitoringLocked()
            return
        }
        if (!notificationAccessGranted) {
            stopMonitoringLocked()
            return
        }

        startMonitoringLocked()
        syncControllersLocked()
        publishPlayerStatesLocked()
    }

    private fun startMonitoringLocked() {
        if (activeSessionsListenerRegistered) return
        if (!notificationAccessGranted) return
        val manager = mediaSessionManager ?: return
        val component = listenerComponent ?: return
        try {
            manager.addOnActiveSessionsChangedListener(activeSessionsListener, component, mainHandler)
            activeSessionsListenerRegistered = true
        } catch (_: SecurityException) {
            activeSessionsListenerRegistered = false
        }
    }

    private fun stopMonitoringLocked() {
        if (activeSessionsListenerRegistered) {
            try {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
            } catch (_: SecurityException) {
                // Ignore
            } finally {
                activeSessionsListenerRegistered = false
            }
        }

        controllers.keys.toList().forEach { packageName ->
            unregisterControllerLocked(packageName)
        }
        albumArtCache.clear()
        pendingAlbumArtUriLoads.clear()
        previousPlayingByPackage = null
        _playerStates.value = emptyMap()
    }

    /** The head unit keeps the radio audible when another player starts, so switch it off. */
    private fun stopRadioIfOtherPlayerStartedLocked(states: Map<String, MediaPlayerState>) {
        val current = states.mapValues { it.value.isPlaying }
        val started = hasOtherPlayerStarted(previousPlayingByPackage, current)
        previousPlayingByPackage = current
        if (started) {
            RadioPlayer.onOtherPlayerStarted(
                radioRequested = RADIO_PLAYER_PACKAGE in requestedPackages,
            )
        }
    }

    private fun syncControllersLocked(
        activeControllers: List<MediaController> = queryActiveControllersLocked()
    ) {
        val activeByPackage = activeControllers
            .mapNotNull { controller ->
                val canonical = canonicalMediaPlayerPackage(controller.packageName)
                    ?: return@mapNotNull null
                if (!followActiveSessions && canonical !in requestedPackages) {
                    null
                } else {
                    canonical to controller
                }
            }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, candidates) ->
                selectPreferredController(candidates)
            }

        val packagesToRemove = controllers.keys
            .filter { packageName ->
                packageName !in requestedPackages || activeByPackage[packageName] == null
            }
        packagesToRemove.forEach { unregisterControllerLocked(it) }

        activeByPackage.forEach { (packageName, controller) ->
            val existing = controllers[packageName]
            if (existing?.sessionToken != controller.sessionToken) {
                unregisterControllerLocked(packageName)
                registerControllerLocked(packageName, controller)
            }
        }
    }

    private fun selectPreferredController(candidates: List<MediaController>): MediaController {
        return candidates.firstOrNull { it.playbackState.isPlayingState() }
            ?: candidates.firstOrNull {
                val metadata = it.metadata
                metadata.extractTrackTitle().isNotBlank() || metadata.extractArtistName().isNotBlank()
            }
            ?: candidates.first()
    }

    private fun queryActiveControllersLocked(): List<MediaController> {
        updateNotificationAccessLocked()
        if (!notificationAccessGranted) return emptyList()
        val manager = mediaSessionManager ?: return emptyList()
        val component = listenerComponent ?: return emptyList()
        return try {
            manager.getActiveSessions(component).orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    private fun registerControllerLocked(packageName: String, controller: MediaController) {
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                synchronized(this@SharedMediaControlService) {
                    publishPlayerStatesLocked()
                }
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                synchronized(this@SharedMediaControlService) {
                    publishPlayerStatesLocked()
                }
            }

            override fun onSessionDestroyed() {
                synchronized(this@SharedMediaControlService) {
                    unregisterControllerLocked(packageName)
                    syncControllersLocked()
                    publishPlayerStatesLocked()
                }
            }
        }
        controller.registerCallback(callback, mainHandler)
        controllers[packageName] = controller
        controllerCallbacks[packageName] = callback
    }

    private fun unregisterControllerLocked(packageName: String) {
        val controller = controllers.remove(packageName) ?: return
        controllerCallbacks.remove(packageName)?.let { callback ->
            try {
                controller.unregisterCallback(callback)
            } catch (_: Exception) {
                // Ignore stale callback failures.
            }
        }
    }

    private fun resolveControllerLocked(
        selectedPackages: Set<String>,
        preferredPackage: String = "",
        strictPreferred: Boolean = false
    ): MediaController? {
        val selected = orderedMediaPlayerPackages(selectedPackages)
        val effectiveSelection = selected.ifEmpty {
            orderedMediaPlayerPackages(controllers.keys)
        }
        val normalizedPreferred = normalizeMediaPlayerPackages(listOf(preferredPackage)).firstOrNull()
        val prioritizedSelection = if (normalizedPreferred != null && normalizedPreferred in effectiveSelection) {
            listOf(normalizedPreferred) + effectiveSelection.filterNot { it == normalizedPreferred }
        } else {
            effectiveSelection
        }
        val candidates = prioritizedSelection.mapNotNull { packageName ->
            controllers[packageName]
        }
        if (candidates.isEmpty()) return null
        if (normalizedPreferred != null) {
            val preferredController = candidates.firstOrNull {
                canonicalMediaPlayerPackage(it.packageName) == normalizedPreferred
            }
            if (strictPreferred) {
                return preferredController
            }
            return preferredController
                ?: candidates.firstOrNull { it.playbackState.isPlayingState() }
                ?: candidates.first()
        }
        return candidates.firstOrNull { it.playbackState.isPlayingState() }
            ?: candidates.firstOrNull { canonicalMediaPlayerPackage(it.packageName) == lastPlayedPackage }
            ?: candidates.first()
    }

    private fun resolveTargetPackage(
        selectedPackages: Set<String>,
        preferredPackage: String
    ): String? = mediaLaunchTarget(selectedPackages, preferredPackage, lastPlayedPackage)

    private fun rememberLastPlayedLocked(states: Map<String, MediaPlayerState>) {
        val playing = currentlyPlayingPackage(states) ?: return
        if (playing == lastPlayedPackage) return
        val context = appContext ?: return
        if (playing == context.packageName) return
        lastPlayedPackage = playing
        context.getSharedPreferences(MEDIA_CONTROL_PREFS, Context.MODE_PRIVATE)
            .edit { putString(PREF_LAST_PLAYED_PACKAGE, playing) }
    }

    private fun shouldMonitorLocked(): Boolean =
        followActiveSessions || requestedPackages.isNotEmpty()

    private fun publishPlayerStatesLocked() {
        val orderedPackages = orderedMediaPlayerPackages(controllers.keys)
        if (orderedPackages.isEmpty()) {
            albumArtCache.clear()
            pendingAlbumArtUriLoads.clear()
            stopRadioIfOtherPlayerStartedLocked(emptyMap())
            _playerStates.value = emptyMap()
            return
        }

        val previousStates = _playerStates.value
        val nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
        val updatedStates = mutableMapOf<String, MediaPlayerState>()
        orderedPackages.forEach { packageName ->
            val player = SupportedMediaPlayer.fromPackage(packageName)
            val controller = controllers[packageName]
            val metadata = controller?.metadata
            val playbackState = controller?.playbackState
            val track = metadata.extractTrackTitle()
            val artist = metadata.extractArtistName()
            val albumArt = if (packageName in requestedPackages) {
                resolveAlbumArtLocked(packageName, metadata, track, artist)
            } else {
                albumArtCache.remove(packageName)
                pendingAlbumArtUriLoads.remove(packageName)
                null
            }
            val isPlaying = playbackState.isPlayingState()
            val previous = previousStates[packageName]
            val lastBecamePlayingElapsedRealtimeMs = when {
                isPlaying && previous?.isPlaying != true -> nowElapsedRealtimeMs
                isPlaying -> previous?.lastBecamePlayingElapsedRealtimeMs
                    ?.takeIf { it > 0L }
                    ?: nowElapsedRealtimeMs
                else -> previous?.lastBecamePlayingElapsedRealtimeMs ?: 0L
            }
            updatedStates[packageName] = MediaPlayerState(
                player = player,
                artist = artist,
                track = track,
                albumArt = albumArt,
                durationMs = metadata.extractDurationMs(),
                positionMs = playbackState.extractPositionMs(),
                playbackSpeed = playbackState.extractPlaybackSpeed(),
                positionUpdateTimeMs = playbackState.extractPositionUpdateTimeMs(),
                isPlaying = isPlaying,
                hasSession = controller != null,
                lastBecamePlayingElapsedRealtimeMs = lastBecamePlayingElapsedRealtimeMs,
                supportsHeartRating = controller.supportsHeartRating(),
                isLiked = metadata.extractIsLikedHeart(),
            )
        }

        val staleArtPackages = albumArtCache.keys.filter { it !in orderedPackages }
        staleArtPackages.forEach { albumArtCache.remove(it) }
        pendingAlbumArtUriLoads.keys.filter { it !in orderedPackages }.forEach {
            pendingAlbumArtUriLoads.remove(it)
        }

        rememberLastPlayedLocked(updatedStates)
        stopRadioIfOtherPlayerStartedLocked(updatedStates)
        _playerStates.value = updatedStates
    }

    private fun resolveAlbumArtLocked(
        packageName: String,
        metadata: MediaMetadata?,
        track: String,
        artist: String,
    ): ImageBitmap? {
        val artUri = metadata.extractAlbumArtUri()
        val cacheKey = albumArtCacheKey(track = track, artist = artist, artUri = artUri)
        val cached = albumArtCache[packageName]
        if (cached != null && cached.key == cacheKey) {
            cached.image?.let { return it }
            if (artUri.isBlank()) {
                // No artwork source in metadata at all; a later update with a URI changes the key.
                return null
            }
            // A previous fetch cycle failed (or is still running): start a new cycle once idle
            // and the cooldown is over, so a recovered connection re-fetches the cover instead
            // of the miss staying cached until the track changes.
            val idle = pendingAlbumArtUriLoads[packageName] != artUri
            if (idle && AlbumArtUriRetryPolicy.cooldownExpired(
                    failedAtElapsedRealtimeMs = cached.failedAtElapsedRealtimeMs,
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                )
            ) {
                pendingAlbumArtUriLoads[packageName] = artUri
                scheduleAlbumArtUriLoad(packageName, cacheKey, artUri, attempt = 0)
            }
            return null
        }

        val fromBitmap = metadata.extractAlbumArtImageBitmap()
        if (fromBitmap != null) {
            albumArtCache[packageName] = AlbumArtCacheEntry(cacheKey, fromBitmap)
            pendingAlbumArtUriLoads.remove(packageName)
            return fromBitmap
        }

        if (artUri.isBlank()) {
            albumArtCache[packageName] = AlbumArtCacheEntry(cacheKey, null)
            pendingAlbumArtUriLoads.remove(packageName)
            return null
        }

        albumArtCache[packageName] = AlbumArtCacheEntry(cacheKey, null)
        if (pendingAlbumArtUriLoads[packageName] != artUri) {
            pendingAlbumArtUriLoads[packageName] = artUri
            scheduleAlbumArtUriLoad(packageName, cacheKey, artUri, attempt = 0)
        }
        return null
    }

    private fun scheduleAlbumArtUriLoad(
        packageName: String,
        cacheKey: String,
        artUri: String,
        attempt: Int,
    ) {
        val context = appContext ?: run {
            pendingAlbumArtUriLoads.remove(packageName)
            return
        }
        launchPlayerVerifyScope.launch(Dispatchers.IO) {
            // runCatching: a decode OOM/exception must not kill the coroutine with the
            // pending marker still set, which would block every future fetch for this URI.
            val image = runCatching { decodeAlbumArtUriToImageBitmap(context, artUri) }.getOrNull()
            var retryDelayMs: Long? = null
            synchronized(this@SharedMediaControlService) {
                if (pendingAlbumArtUriLoads[packageName] != artUri) {
                    return@synchronized
                }
                val cached = albumArtCache[packageName]
                if (cached == null || cached.key != cacheKey) {
                    pendingAlbumArtUriLoads.remove(packageName)
                    return@synchronized
                }
                if (image != null) {
                    pendingAlbumArtUriLoads.remove(packageName)
                    albumArtCache[packageName] = AlbumArtCacheEntry(cacheKey, image)
                    if (attempt > 0) {
                        TboxRepository.addLog(
                            "INFO",
                            "MediaControl",
                            "Album art loaded for $packageName after ${attempt + 1} attempts",
                        )
                    }
                    val current = _playerStates.value
                    val prev = current[packageName] ?: return@synchronized
                    _playerStates.value = current + (packageName to prev.copy(albumArt = image))
                    return@synchronized
                }
                if (AlbumArtUriRetryPolicy.shouldRetryWithinCycle(attempt)) {
                    retryDelayMs = AlbumArtUriRetryPolicy.retryDelayMs(attempt)
                } else {
                    // Cycle failed: remember when, so later publishes retry after the
                    // cooldown instead of caching the miss forever.
                    pendingAlbumArtUriLoads.remove(packageName)
                    albumArtCache[packageName] = AlbumArtCacheEntry(
                        key = cacheKey,
                        image = null,
                        failedAtElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    )
                    val host = runCatching { artUri.toUri().host }.getOrNull()
                    TboxRepository.addLog(
                        "WARN",
                        "MediaControl",
                        "Album art fetch failed for $packageName after ${attempt + 1} " +
                            "attempts (host=$host)",
                    )
                }
            }
            retryDelayMs?.let { delayMs ->
                delay(delayMs)
                synchronized(this@SharedMediaControlService) {
                    if (pendingAlbumArtUriLoads[packageName] != artUri) return@synchronized
                    val cached = albumArtCache[packageName]
                    if (cached == null || cached.key != cacheKey) return@synchronized
                    scheduleAlbumArtUriLoad(packageName, cacheKey, artUri, attempt + 1)
                }
            }
        }
    }

    /**
     * Registers a default-network callback once so a cover whose fetch failed while the
     * connection was down is retried immediately when the network comes back, without
     * waiting for the cooldown or the next media event.
     */
    private fun registerAlbumArtNetworkCallbackLocked(context: Context) {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                synchronized(this@SharedMediaControlService) {
                    retryFailedAlbumArtLoadsLocked()
                }
            }
        }
        val registered = runCatching {
            connectivityManager.registerDefaultNetworkCallback(callback)
        }.isSuccess
        if (registered) {
            networkCallback = callback
        }
    }

    /** Network is back: expire album-art failure cooldowns and publish so they refetch now. */
    private fun retryFailedAlbumArtLoadsLocked() {
        if (albumArtCache.isEmpty()) return
        var expiredAny = false
        albumArtCache.keys.toList().forEach { packageName ->
            val entry = albumArtCache[packageName] ?: return@forEach
            if (entry.image == null &&
                entry.failedAtElapsedRealtimeMs > 0L &&
                pendingAlbumArtUriLoads[packageName] == null
            ) {
                albumArtCache[packageName] = entry.copy(failedAtElapsedRealtimeMs = 0L)
                expiredAny = true
            }
        }
        if (expiredAny) {
            publishPlayerStatesLocked()
        }
    }

    private fun isNotificationAccessGranted(): Boolean {
        return synchronized(this) { notificationAccessGranted }
    }

    private fun updateNotificationAccessLocked() {
        val context = appContext
        val component = listenerComponent
        notificationAccessGranted = if (context == null || component == null) {
            false
        } else {
            isNotificationListenerAccessGranted(context, component)
        }
    }
}

private fun PlaybackState?.isPlayingState(): Boolean {
    return when (this?.state) {
        PlaybackState.STATE_PLAYING,
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING -> true
        else -> false
    }
}

private fun MediaController?.supportsHeartRating(): Boolean {
    if (this == null) return false
    return ratingType == Rating.RATING_HEART
}

private fun MediaMetadata?.extractIsLikedHeart(): Boolean {
    if (this == null) return false
    val keys = listOf(
        MediaMetadata.METADATA_KEY_USER_RATING,
        MediaMetadata.METADATA_KEY_RATING,
    )
    for (key in keys) {
        val rating = runCatching { getRating(key) }.getOrNull() ?: continue
        if (rating.ratingStyle == Rating.RATING_HEART) {
            return rating.hasHeart()
        }
    }
    return false
}

private fun MediaMetadata?.extractTrackTitle(): String {
    if (this == null) return ""
    val title = getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
    if (title.isNotBlank()) return title
    return getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
}

private fun MediaMetadata?.extractArtistName(): String {
    if (this == null) return ""
    val artist = getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
    if (artist.isNotBlank()) return artist
    return getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
}

private fun MediaMetadata?.extractDurationMs(): Long {
    if (this == null) return 0L
    val duration = getLong(MediaMetadata.METADATA_KEY_DURATION)
    return if (duration > 0L) duration else 0L
}

private fun albumArtCacheKey(track: String, artist: String, artUri: String): String {
    // Prefer URI alone so delayed title/artist metadata updates do not invalidate an in-flight load.
    if (artUri.isNotBlank()) return "uri\u0000$artUri"
    return "meta\u0000$track\u0000$artist"
}

private fun MediaMetadata?.extractAlbumArtUri(): String {
    if (this == null) return ""
    val keys = listOf(
        MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
        MediaMetadata.METADATA_KEY_ART_URI,
        MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
    )
    for (key in keys) {
        val value = getString(key).orEmpty().trim()
        if (value.isNotBlank()) return value
    }
    return ""
}

private fun MediaMetadata?.extractAlbumArtImageBitmap(): ImageBitmap? {
    if (this == null) return null
    val keys = listOf(
        MediaMetadata.METADATA_KEY_ALBUM_ART,
        MediaMetadata.METADATA_KEY_ART,
        MediaMetadata.METADATA_KEY_DISPLAY_ICON,
    )
    for (key in keys) {
        val bitmap = runCatching { getBitmap(key) }.getOrNull() ?: continue
        // Scaling runs on the publish path (main thread): an OOM here must not kill it.
        val image = runCatching {
            bitmap.toOwnedScaledImageBitmapKeepingSource(
                MusicWidgetAlbumArtDisplay.MAX_ALBUM_ART_EDGE_PX,
            )
        }.getOrNull()
        if (image != null) return image
    }
    return null
}

private fun decodeAlbumArtUriToImageBitmap(context: Context, artUri: String): ImageBitmap? {
    val trimmed = artUri.trim()
    if (trimmed.isBlank()) return null
    val uri = runCatching { trimmed.toUri() }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase().orEmpty()
    val decoded = when (scheme) {
        "content", "file", "android.resource" -> {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
        "http", "https" -> decodeHttpAlbumArt(trimmed)
        else -> null
    } ?: return null
    val image = runCatching {
        decoded.toOwnedScaledImageBitmapKeepingSource(
            MusicWidgetAlbumArtDisplay.MAX_ALBUM_ART_EDGE_PX,
        )
    }.getOrNull()
    if (!decoded.isRecycled) {
        runCatching { decoded.recycle() }
    }
    return image
}

/**
 * Fetches an http(s) album-art body. [HttpURLConnection] does not follow redirects that
 * change the protocol (http→https is common on music CDNs), so redirects are followed
 * manually. The body is buffered and decoded with inSampleSize so a large cover never
 * decodes at full size on a memory-constrained head unit.
 */
private fun decodeHttpAlbumArt(urlString: String): Bitmap? {
    var currentUrl = urlString
    repeat(AlbumArtUriRetryPolicy.MAX_REDIRECTS + 1) {
        val connection = runCatching {
            URL(currentUrl).openConnection() as HttpURLConnection
        }.getOrNull() ?: return null
        connection.connectTimeout = AlbumArtUriRetryPolicy.CONNECT_TIMEOUT_MS
        connection.readTimeout = AlbumArtUriRetryPolicy.READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        try {
            val code = runCatching { connection.responseCode }.getOrDefault(-1)
            when {
                code in 200..299 -> {
                    val bytes = runCatching {
                        connection.inputStream.use { stream -> stream.readBytes() }
                    }.getOrNull() ?: return null
                    if (bytes.isEmpty() || bytes.size > ALBUM_ART_MAX_HTTP_BODY_BYTES) return null
                    return decodeAlbumArtBytes(bytes)
                }
                code == 301 || code == 302 || code == 303 || code == 307 || code == 308 -> {
                    val location = connection.getHeaderField("Location") ?: return null
                    val next = runCatching {
                        URL(URL(currentUrl), location).toString()
                    }.getOrNull() ?: return null
                    val nextScheme = next.toUri().scheme?.lowercase().orEmpty()
                    if (nextScheme != "http" && nextScheme != "https") return null
                    currentUrl = next
                }
                else -> return null
            }
        } finally {
            connection.disconnect()
        }
    }
    return null
}

/** Two-pass decode: bounds first, then at most ~2× [MusicWidgetAlbumArtDisplay.MAX_ALBUM_ART_EDGE_PX]. */
private fun decodeAlbumArtBytes(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    val targetEdge = MusicWidgetAlbumArtDisplay.MAX_ALBUM_ART_EDGE_PX * 2
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > targetEdge) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private fun PlaybackState?.extractPositionMs(): Long {
    val position = this?.position ?: 0L
    return if (position > 0L) position else 0L
}

private fun PlaybackState?.extractPlaybackSpeed(): Float {
    return this?.playbackSpeed?.takeIf { it > 0f } ?: 1f
}

private fun PlaybackState?.extractPositionUpdateTimeMs(): Long {
    val updateTime = this?.lastPositionUpdateTime ?: 0L
    if (updateTime > 0L) return updateTime
    return SystemClock.elapsedRealtime()
}

private fun sendMediaPlayKeyEvent(context: Context, packageName: String) {
    try {
        val keyDown = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setPackage(packageName)
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        }
        val keyUp = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setPackage(packageName)
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
        }
        context.sendOrderedBroadcast(keyDown, null)
        context.sendOrderedBroadcast(keyUp, null)
    } catch (e: Exception) {
        TboxRepository.addLog("ERROR", "MediaControl", "Media play key broadcast failed: ${e.message}")
    }
}

private fun launchPlayerApp(
    context: Context,
    packageName: String,
    scheduleColdStartPlayRetry: Boolean = true,
    keepPlayerForeground: Boolean = false, // anymani: флаг для контроля возврата лаунчера
    scheduleLateSessionPlayRetry: Boolean = false,
    launchWidgetConfig: FloatingDashboardWidgetConfig? = null,
) {
    if (context.packageManager.getLaunchIntentForPackage(packageName) == null) return
    val shouldReturnToMain =
        !keepPlayerForeground && MainActivityForegroundTracker.isMainActivityInForeground.value

    if (launchWidgetConfig != null) {
        // Widget cold play/pause: honor the music tile launch-mode picker.
        launchPackageWithLaunchMode(
            context = context,
            packageName = packageName,
            config = launchWidgetConfig,
            settingsViewModel = null,
        )
    } else {
        // Automation / phone / other callers without a widget config: plain wake only.
        // Do not runAfterExitingWindowMode or DCL-route — that fought LaunchApplication(freeform)
        // then MEDIA_PLAY and changed pre-PR startActivity behavior.
        launchPackageFullscreen(context, packageName)
    }

    // Return only if MainActivity was visible at the moment the player launch started.
    if (shouldReturnToMain) {
        SharedMediaControlService.scheduleDeferredMainReturnOnPlaybackStartIfNeeded(
            appContext = context.applicationContext,
            targetPackage = packageName
        )
    }
    if (scheduleColdStartPlayRetry) {
        SharedMediaControlService.scheduleColdStartPlayRetryIfNeeded(
            appContext = context.applicationContext,
            targetPackage = packageName,
        )
    }
    if (scheduleLateSessionPlayRetry) {
        SharedMediaControlService.scheduleLateSessionPlayRetryIfNeeded(context.applicationContext, packageName)
    }
}
