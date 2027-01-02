package vad.dashing.tbox

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Dashboard tile: fullscreen decorative overlay that lets touches pass through. */
const val AMBIENT_EFFECT_WIDGET_DATA_KEY = "ambientEffectWidget"

const val AMBIENT_EFFECT_OPACITY_DEFAULT = 0.75f
const val AMBIENT_EFFECT_OPACITY_MIN = 0.15f
const val AMBIENT_EFFECT_OPACITY_MAX = 1.0f

/** Percent of the per-effect base particle count. Max stays modest for the HU. */
const val AMBIENT_EFFECT_DENSITY_DEFAULT = 80
const val AMBIENT_EFFECT_DENSITY_MIN = 40
const val AMBIENT_EFFECT_DENSITY_MAX = 120
const val AMBIENT_EFFECT_DENSITY_STEP = 10

val AMBIENT_EFFECT_FPS_OPTIONS = listOf(10, 15, 20, 30)
const val AMBIENT_EFFECT_FPS_DEFAULT = 15

/** Percent of the effect’s current motion. 100 % is the original speed. */
const val AMBIENT_EFFECT_SPEED_DEFAULT = 100
const val AMBIENT_EFFECT_SPEED_MIN = 40
const val AMBIENT_EFFECT_SPEED_MAX = 160
const val AMBIENT_EFFECT_SPEED_STEP = 10

/** Percent of the effect’s current particle size. Max stays modest for fog overdraw. */
const val AMBIENT_EFFECT_SIZE_DEFAULT = 100
const val AMBIENT_EFFECT_SIZE_MIN = 50
const val AMBIENT_EFFECT_SIZE_MAX = 150
const val AMBIENT_EFFECT_SIZE_STEP = 10

/**
 * Fog soft spots: size % above 100 does not enlarge further (slider still 50…150 for other
 * effects). Base radius before scale is
 * [AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN] … base+span; after scale the drawn radius is
 * hard-capped at [AMBIENT_EFFECT_FOG_RADIUS_MAX] so worst-case overdraw stays light on
 * A9/A10 HUs.
 */
const val AMBIENT_EFFECT_FOG_SIZE_SCALE_MAX = 1.0f
const val AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN = 90f
const val AMBIENT_EFFECT_FOG_RADIUS_BASE_SPAN = 90f
const val AMBIENT_EFFECT_FOG_RADIUS_MAX = 180f

/** Source key used when an automation / External API starts the overlay. */
const val AMBIENT_EFFECT_AUTOMATION_SOURCE = "automation"

enum class AmbientEffectKind(val storageKey: String) {
    SNOW("snow"),
    BUTTERFLIES("butterflies"),
    RAIN("rain"),
    LEAVES("leaves"),
    FIREFLIES("fireflies"),
    BUBBLES("bubbles"),
    SPARKS("sparks"),
    FOG("fog"),
    STARS("stars"),
    PETALS("petals"),
    HEARTS("hearts"),
    ;

    companion object {
        val DEFAULT = SNOW

        fun fromStorageKey(raw: String?): AmbientEffectKind {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageKey == key } ?: DEFAULT
        }
    }
}

fun isAmbientEffectWidgetDataKey(dataKey: String): Boolean =
    dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY

fun normalizeAmbientEffectKind(raw: String?): AmbientEffectKind =
    AmbientEffectKind.fromStorageKey(raw)

fun normalizeAmbientEffectOpacity(raw: Float): Float {
    if (!raw.isFinite()) return AMBIENT_EFFECT_OPACITY_DEFAULT
    val clamped = raw.coerceIn(AMBIENT_EFFECT_OPACITY_MIN, AMBIENT_EFFECT_OPACITY_MAX)
    return (clamped * 100f).roundToInt() / 100f
}

/** UI slider: 0 % = fully visible, higher = more see-through. */
fun ambientEffectTransparencyPercent(opacity: Float): Int {
    val normalized = normalizeAmbientEffectOpacity(opacity)
    return ((1f - normalized) * 100f).roundToInt().coerceIn(0, 85)
}

fun ambientEffectOpacityFromTransparencyPercent(percent: Int): Float =
    normalizeAmbientEffectOpacity(1f - percent.coerceIn(0, 85) / 100f)

fun normalizeAmbientEffectDensity(raw: Int): Int {
    val clamped = raw.coerceIn(AMBIENT_EFFECT_DENSITY_MIN, AMBIENT_EFFECT_DENSITY_MAX)
    val stepped = ((clamped - AMBIENT_EFFECT_DENSITY_MIN + AMBIENT_EFFECT_DENSITY_STEP / 2) /
        AMBIENT_EFFECT_DENSITY_STEP) * AMBIENT_EFFECT_DENSITY_STEP + AMBIENT_EFFECT_DENSITY_MIN
    return stepped.coerceIn(AMBIENT_EFFECT_DENSITY_MIN, AMBIENT_EFFECT_DENSITY_MAX)
}

fun normalizeAmbientEffectFps(raw: Int): Int =
    AMBIENT_EFFECT_FPS_OPTIONS.minByOrNull { abs(it - raw) }
        ?.takeIf { raw in 1..60 }
        ?: AMBIENT_EFFECT_FPS_DEFAULT

fun normalizeAmbientEffectSpeed(raw: Int): Int =
    normalizeAmbientEffectSteppedPercent(
        raw,
        AMBIENT_EFFECT_SPEED_MIN,
        AMBIENT_EFFECT_SPEED_MAX,
        AMBIENT_EFFECT_SPEED_STEP,
    )

fun normalizeAmbientEffectSize(raw: Int): Int =
    normalizeAmbientEffectSteppedPercent(
        raw,
        AMBIENT_EFFECT_SIZE_MIN,
        AMBIENT_EFFECT_SIZE_MAX,
        AMBIENT_EFFECT_SIZE_STEP,
    )

private fun normalizeAmbientEffectSteppedPercent(
    raw: Int,
    min: Int,
    max: Int,
    step: Int,
): Int {
    val clamped = raw.coerceIn(min, max)
    val stepped = ((clamped - min + step / 2) / step) * step + min
    return stepped.coerceIn(min, max)
}

fun ambientEffectSpeedScale(speedPercent: Int): Float =
    normalizeAmbientEffectSpeed(speedPercent) / 100f

fun ambientEffectSizeScale(sizePercent: Int): Float =
    normalizeAmbientEffectSize(sizePercent) / 100f

/** Size scale for fog only — never above [AMBIENT_EFFECT_FOG_SIZE_SCALE_MAX]. */
fun ambientEffectFogSizeScale(sizePercent: Int): Float =
    ambientEffectSizeScale(sizePercent).coerceAtMost(AMBIENT_EFFECT_FOG_SIZE_SCALE_MAX)

/**
 * Final fog circle radius after size % and the hard cap.
 * [baseRadius] is the unscaled spawn size in the [FOG_RADIUS_BASE_*] range.
 */
fun ambientEffectFogParticleRadius(baseRadius: Float, sizePercent: Int): Float {
    val scaled = baseRadius * ambientEffectFogSizeScale(sizePercent)
    return scaled.coerceIn(1f, AMBIENT_EFFECT_FOG_RADIUS_MAX)
}

fun ambientEffectFrameIntervalNs(fps: Int): Long =
    1_000_000_000L / normalizeAmbientEffectFps(fps)

fun ambientEffectBaseParticleCount(kind: AmbientEffectKind): Int = when (kind) {
    AmbientEffectKind.SNOW -> 42
    AmbientEffectKind.BUTTERFLIES -> 12
    AmbientEffectKind.RAIN -> 56
    AmbientEffectKind.LEAVES -> 24
    AmbientEffectKind.FIREFLIES -> 22
    AmbientEffectKind.BUBBLES -> 26
    AmbientEffectKind.SPARKS -> 36
    // Fewer soft spots than other effects — each fog blob is large and alpha-blended.
    AmbientEffectKind.FOG -> 6
    AmbientEffectKind.STARS -> 70
    AmbientEffectKind.PETALS -> 28
    AmbientEffectKind.HEARTS -> 16
}

fun ambientEffectParticleCount(kind: AmbientEffectKind, densityPercent: Int): Int {
    val density = normalizeAmbientEffectDensity(densityPercent)
    val scaled = (ambientEffectBaseParticleCount(kind) * density + 50) / 100
    return scaled.coerceAtLeast(1)
}

fun ambientEffectTileSourceKey(panelStorageId: String, widgetIndex: Int): String =
    "tile:$panelStorageId:$widgetIndex"

/**
 * Window flags for the decorative overlay. [WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE]
 * is required so clicks, scrolls, and widget taps reach the windows underneath.
 */
fun ambientEffectOverlayWindowFlags(): Int =
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

/**
 * Host type for the decorative overlay.
 *
 * When floating panels are on the accessibility layer and
 * [OverlayAccessibilityService] is already connected, use
 * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] so [AmbientEffectOverlayController.ensureOnTop]
 * can place the animation above those panels. Otherwise stay on
 * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY]. Never enables the accessibility service.
 */
fun ambientEffectOverlayWindowType(useAccessibilityOverlay: Boolean): Int =
    if (useAccessibilityOverlay) {
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
    } else {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    }

/**
 * True only when panels intend the a11y layer and the service token is already available.
 * Does not force-enable accessibility.
 */
fun ambientEffectUsesAccessibilityOverlay(
    panelsAboveSystemBars: Boolean,
    accessibilityServiceConnected: Boolean,
): Boolean = panelsAboveSystemBars && accessibilityServiceConnected

/** Display fields snapshotted at show — later tile edits do not affect the open session. */
data class AmbientEffectDisplaySnapshot(
    val effect: AmbientEffectKind = AmbientEffectKind.DEFAULT,
    val opacity: Float = AMBIENT_EFFECT_OPACITY_DEFAULT,
    val densityPercent: Int = AMBIENT_EFFECT_DENSITY_DEFAULT,
    val fps: Int = AMBIENT_EFFECT_FPS_DEFAULT,
    val speedPercent: Int = AMBIENT_EFFECT_SPEED_DEFAULT,
    val sizePercent: Int = AMBIENT_EFFECT_SIZE_DEFAULT,
)

fun ambientEffectDisplaySnapshotOf(config: FloatingDashboardWidgetConfig): AmbientEffectDisplaySnapshot =
    AmbientEffectDisplaySnapshot(
        effect = config.ambientEffectKind,
        opacity = normalizeAmbientEffectOpacity(config.ambientEffectOpacity),
        densityPercent = normalizeAmbientEffectDensity(config.ambientEffectDensity),
        fps = normalizeAmbientEffectFps(config.ambientEffectFps),
        speedPercent = normalizeAmbientEffectSpeed(config.ambientEffectSpeed),
        sizePercent = normalizeAmbientEffectSize(config.ambientEffectSize),
    )

fun ambientEffectDisplaySnapshotDefaults(): AmbientEffectDisplaySnapshot =
    AmbientEffectDisplaySnapshot()

/**
 * Canonical automation / External API payload for [ambient_effect_start].
 * Same Behavior fields as the tile: kind, opacity, density, fps, speed, size.
 */
fun formatAmbientEffectAutomationString(snapshot: AmbientEffectDisplaySnapshot): String {
    val effect = snapshot.effect
    val opacity = normalizeAmbientEffectOpacity(snapshot.opacity)
    val density = normalizeAmbientEffectDensity(snapshot.densityPercent)
    val fps = normalizeAmbientEffectFps(snapshot.fps)
    val speed = normalizeAmbientEffectSpeed(snapshot.speedPercent)
    val size = normalizeAmbientEffectSize(snapshot.sizePercent)
    return "kind=${effect.storageKey};opacity=${"%.2f".format(Locale.US, opacity)};density=$density;fps=$fps;speed=$speed;size=$size"
}

fun ambientEffectAutomationDefaultsString(): String =
    formatAmbientEffectAutomationString(ambientEffectDisplaySnapshotDefaults())

/**
 * How `ambient_effect_start` should treat `stringValue` before showing the overlay.
 * Blank → first ambient tile (or defaults); a present but invalid string must fail
 * instead of silently falling back to the tile.
 */
sealed class AmbientEffectStartPayload {
    data class Explicit(val snapshot: AmbientEffectDisplaySnapshot) : AmbientEffectStartPayload()
    data object FromTile : AmbientEffectStartPayload()
    data object Invalid : AmbientEffectStartPayload()
}

/**
 * Blank / whitespace → [AmbientEffectStartPayload.FromTile].
 * Valid settings string → [AmbientEffectStartPayload.Explicit].
 * Any non-blank invalid payload → [AmbientEffectStartPayload.Invalid].
 */
fun parseAmbientEffectStartPayload(raw: String): AmbientEffectStartPayload {
    val text = raw.trim()
    if (text.isEmpty()) return AmbientEffectStartPayload.FromTile
    val snapshot = parseAmbientEffectAutomationString(text)
        ?: return AmbientEffectStartPayload.Invalid
    return AmbientEffectStartPayload.Explicit(snapshot)
}

/**
 * Parse a start-action payload. Blank means "use the first ambient tile / defaults".
 * Returns null when the payload is present but not a valid settings string.
 *
 * A present key with an unparseable or out-of-range value rejects the whole string
 * (no soft field defaults for garbage like `opacity=abc`).
 */
fun parseAmbientEffectAutomationString(raw: String): AmbientEffectDisplaySnapshot? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val fields = linkedMapOf<String, String>()
    text.split(';').forEach { part ->
        val token = part.trim()
        if (token.isEmpty()) return@forEach
        val eq = token.indexOf('=')
        if (eq <= 0 || eq == token.lastIndex) return null
        val key = token.substring(0, eq).trim().lowercase()
        val value = token.substring(eq + 1).trim()
        if (key.isEmpty() || value.isEmpty() || fields.containsKey(key)) return null
        fields[key] = value
    }
    val kindRaw = fields["kind"] ?: return null
    val kind = AmbientEffectKind.entries.firstOrNull { it.storageKey == kindRaw.lowercase() }
        ?: return null
    val opacity = when (val rawOpacity = fields["opacity"]) {
        null -> AMBIENT_EFFECT_OPACITY_DEFAULT
        else -> rawOpacity.toFloatOrNull() ?: return null
    }
    if (!opacity.isFinite() || opacity < AMBIENT_EFFECT_OPACITY_MIN || opacity > AMBIENT_EFFECT_OPACITY_MAX) {
        return null
    }
    val density = when (val rawDensity = fields["density"]) {
        null -> AMBIENT_EFFECT_DENSITY_DEFAULT
        else -> rawDensity.toIntOrNull() ?: return null
    }
    if (density !in AMBIENT_EFFECT_DENSITY_MIN..AMBIENT_EFFECT_DENSITY_MAX) return null
    if (normalizeAmbientEffectDensity(density) != density) return null
    val fps = when (val rawFps = fields["fps"]) {
        null -> AMBIENT_EFFECT_FPS_DEFAULT
        else -> rawFps.toIntOrNull() ?: return null
    }
    if (fps !in AMBIENT_EFFECT_FPS_OPTIONS) return null
    val speed = when (val rawSpeed = fields["speed"]) {
        null -> AMBIENT_EFFECT_SPEED_DEFAULT
        else -> rawSpeed.toIntOrNull() ?: return null
    }
    if (speed !in AMBIENT_EFFECT_SPEED_MIN..AMBIENT_EFFECT_SPEED_MAX ||
        normalizeAmbientEffectSpeed(speed) != speed
    ) {
        return null
    }
    val size = when (val rawSize = fields["size"]) {
        null -> AMBIENT_EFFECT_SIZE_DEFAULT
        else -> rawSize.toIntOrNull() ?: return null
    }
    if (size !in AMBIENT_EFFECT_SIZE_MIN..AMBIENT_EFFECT_SIZE_MAX ||
        normalizeAmbientEffectSize(size) != size
    ) {
        return null
    }
    val unknown = fields.keys - setOf("kind", "opacity", "density", "fps", "speed", "size")
    if (unknown.isNotEmpty()) return null
    return AmbientEffectDisplaySnapshot(
        effect = kind,
        opacity = normalizeAmbientEffectOpacity(opacity),
        densityPercent = density,
        fps = fps,
        speedPercent = speed,
        sizePercent = size,
    )
}

/** True when the overlay is shown and was started by this tile's [sourceKey]. */
fun ambientEffectTileIsActive(
    shown: Boolean,
    activeSourceKey: String?,
    tileSourceKey: String,
): Boolean = shown && activeSourceKey == tileSourceKey

/**
 * Prefer a customized ambient-effect tile across dashboard → floating → main-screen panels;
 * else the first such tile; else defaults. Used by automations / External API.
 */
fun resolveAmbientEffectDisplaySnapshot(
    dashboardWidgets: List<FloatingDashboardWidgetConfig>,
    floatingPanels: List<FloatingDashboardConfig>,
    mainScreenPanels: List<MainScreenPanelConfig>,
): AmbientEffectDisplaySnapshot {
    val candidates = buildList {
        dashboardWidgets.filter { isAmbientEffectWidgetDataKey(it.dataKey) }.forEach(::add)
        floatingPanels.forEach { panel ->
            panel.widgetsConfig.filter { isAmbientEffectWidgetDataKey(it.dataKey) }.forEach(::add)
        }
        mainScreenPanels.forEach { panel ->
            panel.widgetsConfig.filter { isAmbientEffectWidgetDataKey(it.dataKey) }.forEach(::add)
        }
    }
    if (candidates.isEmpty()) return ambientEffectDisplaySnapshotDefaults()
    val defaults = ambientEffectDisplaySnapshotDefaults()
    val customized = candidates.firstOrNull { ambientEffectDisplaySnapshotOf(it) != defaults }
    return ambientEffectDisplaySnapshotOf(customized ?: candidates.first())
}

enum class AmbientEffectTapDecision {
    Hide,
    Show,
}

/**
 * One overlay at a time. A tap on the same tile that started the current overlay hides it;
 * a tap on a different tile (or after an automation start) replaces the overlay with that
 * tile's snapshot.
 */
fun ambientEffectTapDecision(
    shown: Boolean,
    activeSourceKey: String?,
    tapSourceKey: String,
): AmbientEffectTapDecision =
    if (shown && activeSourceKey == tapSourceKey) {
        AmbientEffectTapDecision.Hide
    } else {
        AmbientEffectTapDecision.Show
    }

/** Snapshot + source kept while ambient is hidden under the screensaver (audit M5). */
data class AmbientEffectScreensaverRestore(
    val snapshot: AmbientEffectDisplaySnapshot,
    val sourceKey: String,
)

/**
 * When the screensaver comes up: stash the live ambient session so it can be restored after
 * dismiss. Null when ambient was already off — leave it off after the screensaver hides.
 */
fun ambientEffectSuppressForScreensaver(
    shown: Boolean,
    snapshot: AmbientEffectDisplaySnapshot?,
    sourceKey: String?,
): AmbientEffectScreensaverRestore? {
    if (!shown) return null
    val key = sourceKey?.takeIf { it.isNotBlank() } ?: return null
    val snap = snapshot ?: return null
    return AmbientEffectScreensaverRestore(snapshot = snap, sourceKey = key)
}

/**
 * Whether an ambient [show] while the screensaver is up should mount the overlay.
 * Prefer deferring (stash only) so step/draw does not run under the screensaver.
 */
fun ambientEffectShouldDeferShowForScreensaver(screensaverShown: Boolean): Boolean =
    screensaverShown

/**
 * After screensaver hide: restore only when a prior suppress (or deferred show) left a stash.
 */
fun ambientEffectRestoreAfterScreensaver(
    pending: AmbientEffectScreensaverRestore?,
): AmbientEffectScreensaverRestore? =
    pending?.takeIf { it.sourceKey.isNotBlank() }

/**
 * Show / hide / toggle entry points for the ambient-effect tile, buttonBinding,
 * automations, and External API.
 */
object AmbientEffectActions {
    private const val TAG = "AmbientEffect"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun toggle(context: Context, snapshot: AmbientEffectDisplaySnapshot, sourceKey: String) {
        scope.launch { toggleAwait(context, snapshot, sourceKey) }
    }

    fun show(context: Context, snapshot: AmbientEffectDisplaySnapshot, sourceKey: String) {
        scope.launch { showAwait(context, snapshot, sourceKey) }
    }

    fun hide() {
        scope.launch { hideAwait() }
    }

    suspend fun toggleAwait(
        context: Context,
        snapshot: AmbientEffectDisplaySnapshot,
        sourceKey: String,
    ): Boolean {
        val decision = ambientEffectTapDecision(
            shown = AmbientEffectOverlayController.isShownOrPendingScreensaverRestore(),
            activeSourceKey = AmbientEffectOverlayController.effectiveSourceKey(),
            tapSourceKey = sourceKey,
        )
        return when (decision) {
            AmbientEffectTapDecision.Hide -> hideAwait()
            AmbientEffectTapDecision.Show -> showAwait(context, snapshot, sourceKey)
        }
    }

    suspend fun showAwait(
        context: Context,
        snapshot: AmbientEffectDisplaySnapshot,
        sourceKey: String,
    ): Boolean = when (showAwaitResult(context, snapshot, sourceKey)) {
        AmbientEffectShowResult.Shown,
        AmbientEffectShowResult.Replaced,
        -> true
        AmbientEffectShowResult.OverlayPermissionMissing,
        AmbientEffectShowResult.Failed,
        -> false
    }

    suspend fun showAwaitResult(
        context: Context,
        snapshot: AmbientEffectDisplaySnapshot,
        sourceKey: String,
    ): AmbientEffectShowResult {
        val appContext = context.applicationContext
        val result = AmbientEffectOverlayController.show(appContext, snapshot, sourceKey)
        when (result) {
            AmbientEffectShowResult.Shown,
            AmbientEffectShowResult.Replaced,
            -> Unit
            AmbientEffectShowResult.OverlayPermissionMissing -> {
                toast(appContext, R.string.ambient_effect_overlay_unavailable)
                TboxRepository.addLog("ERROR", TAG, "overlay permission missing")
            }
            AmbientEffectShowResult.Failed -> {
                toast(appContext, R.string.ambient_effect_show_failed)
                TboxRepository.addLog("ERROR", TAG, "show failed")
            }
        }
        return result
    }

    suspend fun hideAwait(): Boolean {
        AmbientEffectOverlayController.hideAwait()
        return true
    }

    private fun toast(context: Context, resId: Int) {
        mainHandler.post {
            Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
        }
    }
}
