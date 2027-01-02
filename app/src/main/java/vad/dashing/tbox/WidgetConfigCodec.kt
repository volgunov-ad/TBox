package vad.dashing.tbox

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import vad.dashing.tbox.esp.EspBleRelayChannel
import vad.dashing.tbox.esp.EspBleRelayIds
import vad.dashing.tbox.esp.isEspBleRelayWidgetDataKey
import vad.dashing.tbox.freeform.FreeformLaunchBounds
import vad.dashing.tbox.freeform.FreeformLaunchSide
import vad.dashing.tbox.speedcam.normalizeSpeedCamOverageKmh
import vad.dashing.tbox.speedcam.DEFAULT_SPEED_CAM_OVERAGE_KMH
import vad.dashing.tbox.trip.TripMetricFormatter
import vad.dashing.tbox.trip.TripWidgetTileDisplay
import kotlin.math.roundToInt

private const val LEGACY_WIDGETS_SEPARATOR = "|"
private const val LEGACY_APP_LAUNCHER_WIDGET_DATA_KEY = "launchAppWidget"
private val REMOVED_WIDGET_DATA_KEYS = setOf(
    "wirelessChargingWidget",
    // Merged into osmSpeedLimitWidget (maps / cameras / radars).
    vad.dashing.tbox.speedcam.SPEED_CAM_WIDGET_DATA_KEY,
)
const val DEFAULT_WIDGET_SCALE = 1.0f
private const val MIN_WIDGET_SCALE = 0.1f
private const val MAX_WIDGET_SCALE = 2f
const val DEFAULT_WIDGET_SHAPE = 0
private const val MIN_WIDGET_SHAPE = 0
private const val MAX_WIDGET_SHAPE = 50

/** Corner radius in dp for main dashboard tiles (matches DashboardWidgetScaffold defaults). */
const val MAIN_DASHBOARD_DEFAULT_WIDGET_SHAPE = 12

/** Elevation in dp for main dashboard tiles. */
const val MAIN_DASHBOARD_DEFAULT_WIDGET_ELEVATION = 4

/** Elevation in dp for floating overlay tiles (flat cards). */
const val FLOATING_DASHBOARD_DEFAULT_WIDGET_ELEVATION = 0

fun normalizeWidgetScale(rawScale: Float): Float {
    if (!rawScale.isFinite()) return DEFAULT_WIDGET_SCALE
    val normalized = rawScale.coerceIn(MIN_WIDGET_SCALE, MAX_WIDGET_SCALE)
    return (normalized * 10f).roundToInt() / 10f
}

data class WidgetScaleTriplet(
    val titleScale: Float,
    val iconScale: Float,
    val textScale: Float,
)

fun parseWidgetScaleTriplet(item: JSONObject): WidgetScaleTriplet {
    val legacyScale = if (item.has("scale")) {
        normalizeWidgetScale(item.optDouble("scale", DEFAULT_WIDGET_SCALE.toDouble()).toFloat())
    } else {
        null
    }
    fun field(name: String): Float {
        return if (item.has(name)) {
            normalizeWidgetScale(item.optDouble(name, DEFAULT_WIDGET_SCALE.toDouble()).toFloat())
        } else {
            legacyScale ?: DEFAULT_WIDGET_SCALE
        }
    }
    return WidgetScaleTriplet(
        titleScale = field("titleScale"),
        iconScale = field("iconScale"),
        textScale = field("textScale"),
    )
}

private fun putWidgetScaleFields(obj: JSONObject, config: FloatingDashboardWidgetConfig) {
    val titleScale = normalizeWidgetScale(config.titleScale)
    val iconScale = normalizeWidgetScale(config.iconScale)
    val textScale = normalizeWidgetScale(config.textScale)
    if (titleScale != DEFAULT_WIDGET_SCALE) {
        obj.put("titleScale", titleScale)
    }
    if (iconScale != DEFAULT_WIDGET_SCALE) {
        obj.put("iconScale", iconScale)
    }
    if (textScale != DEFAULT_WIDGET_SCALE) {
        obj.put("textScale", textScale)
    }
}

fun normalizeWidgetShape(rawShape: Int): Int {
    return rawShape.coerceIn(MIN_WIDGET_SHAPE, MAX_WIDGET_SHAPE)
}

/** Same range as [normalizeWidgetShape]; used when [FloatingDashboardWidgetConfig.controlShape] is set. */
fun normalizeWidgetControlShape(rawShape: Int): Int = normalizeWidgetShape(rawShape)

/** Outer control padding in dp; same 0..50 range as [normalizeWidgetControlShape]. */
fun normalizeWidgetControlPadding(rawPadding: Int): Int = normalizeWidgetShape(rawPadding)

/** True when all eight control color fields are null (UI «colors by default»). */
fun FloatingDashboardWidgetConfig.usesDefaultControlColors(): Boolean {
    return controlInactiveColorLight == null &&
        controlInactiveColorDark == null &&
        controlActiveColorLight == null &&
        controlActiveColorDark == null &&
        controlInactiveBackgroundColorLight == null &&
        controlInactiveBackgroundColorDark == null &&
        controlActiveBackgroundColorLight == null &&
        controlActiveBackgroundColorDark == null
}

fun parseWidgetConfigsFromAny(rawValue: Any?): List<FloatingDashboardWidgetConfig> {
    return when (rawValue) {
        is JSONArray -> parseWidgetConfigsFromJsonArray(rawValue)
        is String -> parseWidgetConfigsFromString(rawValue)
        else -> emptyList()
    }
}

fun parseWidgetConfigsFromString(rawValue: String): List<FloatingDashboardWidgetConfig> {
    if (rawValue.isBlank()) return emptyList()
    val trimmed = rawValue.trim()
    if (trimmed.startsWith("[")) {
        return try {
            parseWidgetConfigsFromJsonArray(JSONArray(trimmed))
        } catch (_: Exception) {
            parseLegacyWidgetConfigs(trimmed)
        }
    }
    return parseLegacyWidgetConfigs(trimmed)
}

fun serializeWidgetConfigs(configs: List<FloatingDashboardWidgetConfig>): String {
    return serializeWidgetConfigsToJsonArray(configs).toString()
}

fun serializeWidgetConfigsToJsonArray(
    configs: List<FloatingDashboardWidgetConfig>
): JSONArray {
    val array = JSONArray()
    configs.forEach { config ->
        val obj = JSONObject()
        obj.put("dataKey", config.dataKey)
        obj.put("showTitle", config.showTitle)
        obj.put("showUnit", config.showUnit)
        obj.put("singleLineDualMetrics", config.singleLineDualMetrics)
        putWidgetScaleFields(obj, config)
        obj.put("shape", normalizeWidgetShape(config.shape))
        obj.put("textColorLight", config.textColorLight)
        obj.put("textColorDark", config.textColorDark)
        config.backgroundColorLight?.let { obj.put("backgroundColorLight", it) }
        config.backgroundColorDark?.let { obj.put("backgroundColorDark", it) }
        val mediaPlayers = orderedMediaPlayerPackages(config.mediaPlayers)
        if (mediaPlayers.isNotEmpty()) {
            obj.put("mediaPlayers", JSONArray(mediaPlayers))
            val selectedPlayer = normalizeMediaPlayerPackages(
                listOf(config.mediaSelectedPlayer)
            ).firstOrNull()
            if (selectedPlayer != null) {
                obj.put("mediaSelectedPlayer", selectedPlayer)
            }
        }
        obj.put("mediaAutoPlayOnInit", config.mediaAutoPlayOnInit)
        obj.put("mediaAutoPlayOnlyWhenEngineRunning", config.mediaAutoPlayOnlyWhenEngineRunning)
        obj.put("mediaKeepPlayerForeground", config.mediaKeepPlayerForeground)
        if (isMusicWidgetDataKey(config.dataKey) && config.mediaFollowPlayback) {
            obj.put("mediaFollowPlayback", true)
        }
        if (isMusicWidgetDataKey(config.dataKey) && config.mediaShowLikeButton) {
            obj.put("mediaShowLikeButton", true)
        }
        if (supportsMusicAlbumArtToggle(config.dataKey)) {
            if (config.mediaShowAlbumArt) {
                obj.put("mediaShowAlbumArt", true)
            }
            if (supportsMusicAlbumArtLayoutSettings(config.dataKey)) {
                if (config.mediaAlbumArtColumnWidthPercent !=
                    MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT
                ) {
                    obj.put(
                        "mediaAlbumArtColumnWidthPercent",
                        MusicWidgetAlbumArtDisplay.normalizeAlbumArtColumnWidthPercent(
                            config.mediaAlbumArtColumnWidthPercent,
                        ),
                    )
                }
                val albumArtSide = MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                    config.mediaAlbumArtSide,
                )
                if (albumArtSide != MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE) {
                    obj.put("mediaAlbumArtSide", albumArtSide)
                }
            }
        }
        if (supportsMusicPlayerHeaderIconSetting(config.dataKey)) {
            if (!config.mediaShowPlayerHeaderIcon) {
                obj.put("mediaShowPlayerHeaderIcon", false)
            }
        }
        if (config.dataKey == MUSIC_COVER_WIDGET_DATA_KEY && !config.mediaShowTrackInfo) {
            obj.put("mediaShowTrackInfo", false)
        }
        if (supportsMusicControlsHeightSetting(config.dataKey)) {
            val controlsHeight = MusicWidgetControlsDisplay.resolveControlsHeightPercent(
                config.dataKey,
                config.mediaControlsHeightPercent,
            )
            if (controlsHeight != MusicWidgetControlsDisplay.defaultControlsHeightPercent(config.dataKey)) {
                obj.put("mediaControlsHeightPercent", controlsHeight)
            }
        }
        val storesLauncherLaunch = widgetStoresAppLauncherLaunchSettings(
            config.dataKey,
            config.httpLaunchAppBeforeRequest && !config.httpOpenBrowser,
        )
        if (storesLauncherLaunch && config.launcherAppPackage.isNotBlank()) {
            obj.put("launcherAppPackage", config.launcherAppPackage.trim())
        }
        if (storesLauncherLaunch) {
            val launchMode = AppLauncherLaunchMode.fromStored(
                config.launcherLaunchMode.storageKey,
                config.launcherFreeformEnabled,
            )
            if (launchMode != AppLauncherLaunchMode.FULLSCREEN) {
                obj.put("launcherLaunchMode", launchMode.storageKey)
            }
            if (launchMode == AppLauncherLaunchMode.FREEFORM) {
                obj.put("launcherFreeformEnabled", true)
                obj.put("launcherFreeformSide", config.launcherFreeformSide.storageKey)
                obj.put(
                    "launcherFreeformPercent",
                    FreeformLaunchBounds.normalizePercent(config.launcherFreeformPercent),
                )
                config.launcherFreeformOverlayPage?.let { page ->
                    obj.put("launcherFreeformOverlayPage", page.coerceAtLeast(1))
                }
                if (config.launcherFreeformOverlayCrop) {
                    obj.put("launcherFreeformOverlayCrop", true)
                }
            }
            if (launchMode == AppLauncherLaunchMode.VIRTUAL_DISPLAY) {
                config.launcherVirtualDisplayId?.let { id ->
                    if (id >= 0) obj.put("launcherVirtualDisplayId", id)
                }
                config.launcherVirtualDisplayWidthPx?.let { w ->
                    config.launcherVirtualDisplayHeightPx?.let { h ->
                        if (w > 0 && h > 0) {
                            obj.put("launcherVirtualDisplayWidthPx", w)
                            obj.put("launcherVirtualDisplayHeightPx", h)
                        }
                    }
                }
                // Legacy launcherVirtualDisplayLaunchPolicy (relocate / new_instance) is
                // ignored: virtual-display launch always relocates (force-stop then start).
            }
        }
        if (config.dataKey == HTTP_REQUEST_WIDGET_DATA_KEY) {
            obj.put("httpRequestYaml", config.httpRequestYaml.ifBlank { DEFAULT_HTTP_REQUEST_WIDGET_YAML })
            obj.put("httpOpenBrowser", config.httpOpenBrowser)
            // Do not persist launch-before together with browser mode.
            if (config.httpLaunchAppBeforeRequest && !config.httpOpenBrowser) {
                obj.put("httpLaunchAppBeforeRequest", true)
                val delaySec = normalizeHttpLaunchAppDelaySec(config.httpLaunchAppDelaySec)
                if (delaySec != DEFAULT_HTTP_LAUNCH_APP_DELAY_SEC) {
                    obj.put("httpLaunchAppDelaySec", delaySec)
                }
            }
        }
        if (config.dataKey == PHONE_DIAL_WIDGET_DATA_KEY) {
            val number = config.dialPhoneNumber.trim()
            if (number.isNotEmpty()) {
                obj.put("dialPhoneNumber", number)
            }
            if (!config.dialShowNumber) {
                obj.put("dialShowNumber", false)
            }
            if (config.dialConfirmBeforeCall) {
                obj.put("dialConfirmBeforeCall", true)
            }
        }
        if (config.dataKey == FLOATING_SCREEN_WIDGET_DATA_KEY) {
            if (FloatingScreens.isKnownId(config.floatingScreenId)) {
                obj.put("floatingScreenId", config.floatingScreenId)
            }
            if (config.floatingScreenOp != FloatingScreenOp.TOGGLE) {
                obj.put("floatingScreenOp", config.floatingScreenOp.storageKey)
            }
        }
        if (config.dataKey == AUTOMATION_TRIGGER_WIDGET_DATA_KEY) {
            val automationTriggerId = normalizeAutomationTriggerId(config.automationTriggerId)
            if (automationTriggerId.isNotBlank()) {
                obj.put("automationTriggerId", automationTriggerId)
            }
        }
        if (config.dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
            val geometry = normalizeCamdWindowGeometry(
                config.camdWindowX,
                config.camdWindowY,
                config.camdWindowW,
                config.camdWindowH,
            )
            obj.put("camdWindowCameraId", normalizeCamdWindowCamera(config.camdWindowCameraId))
            obj.put("camdWindowX", geometry.x)
            obj.put("camdWindowY", geometry.y)
            obj.put("camdWindowW", geometry.w)
            obj.put("camdWindowH", geometry.h)
            val rotation = normalizeCamdRotation(config.camdWindowRotation)
            if (rotation != 0) obj.put("camdWindowRotation", rotation)
            if (config.camdWindowFlipH) obj.put("camdWindowFlipH", true)
            if (config.camdWindowFlipV) obj.put("camdWindowFlipV", true)
            if (config.camdWindowCropEnabled) {
                val crop = normalizeCamdWindowCrop(
                    config.camdWindowCropX,
                    config.camdWindowCropY,
                    config.camdWindowCropW,
                    config.camdWindowCropH,
                )
                obj.put("camdWindowCropEnabled", true)
                obj.put("camdWindowCropX", crop.x)
                obj.put("camdWindowCropY", crop.y)
                obj.put("camdWindowCropW", crop.w)
                obj.put("camdWindowCropH", crop.h)
            }
            val frameMode = normalizeCamdWindowFrameMode(config.camdWindowFrameMode)
            if (frameMode != CAMD_FRAME_MODE_AS_IS) obj.put("camdWindowFrameMode", frameMode)
            val presetName = config.camdWindowPresetName.trim()
            if (frameMode == CAMD_FRAME_MODE_PRESET && isValidCamdPresetName(presetName)) {
                obj.put("camdWindowPresetName", presetName)
            }
            if (config.camdWindowCircle) obj.put("camdWindowCircle", true)
        }
        if (config.dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
            if (config.screensaverBgColor != SCREENSAVER_BG_COLOR_DEFAULT) {
                obj.put("screensaverBgColor", config.screensaverBgColor)
            }
            config.screensaverBgImageRelPath?.let {
                if (ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(it)) {
                    obj.put("screensaverBgImageRelPath", it)
                }
            }
            if (config.screensaverClockMode != ScreensaverClockMode.DEFAULT) {
                obj.put("screensaverClockMode", config.screensaverClockMode.storageKey)
            }
            if (config.screensaverClockColor != SCREENSAVER_CLOCK_COLOR_DEFAULT) {
                obj.put("screensaverClockColor", config.screensaverClockColor)
            }
            val clockScale = normalizeScreensaverClockSizeScale(config.screensaverClockSizeScale)
            if (clockScale != SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT) {
                obj.put("screensaverClockSizeScale", clockScale.toDouble())
            }
            if (config.screensaverDismissMode != ScreensaverDismissMode.DEFAULT) {
                obj.put("screensaverDismissMode", config.screensaverDismissMode.storageKey)
            }
        }
        if (config.dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
            if (config.ambientEffectKind != AmbientEffectKind.DEFAULT) {
                obj.put("ambientEffectKind", config.ambientEffectKind.storageKey)
            }
            val opacity = normalizeAmbientEffectOpacity(config.ambientEffectOpacity)
            if (opacity != AMBIENT_EFFECT_OPACITY_DEFAULT) {
                obj.put("ambientEffectOpacity", opacity.toDouble())
            }
            val density = normalizeAmbientEffectDensity(config.ambientEffectDensity)
            if (density != AMBIENT_EFFECT_DENSITY_DEFAULT) {
                obj.put("ambientEffectDensity", density)
            }
            val fps = normalizeAmbientEffectFps(config.ambientEffectFps)
            if (fps != AMBIENT_EFFECT_FPS_DEFAULT) {
                obj.put("ambientEffectFps", fps)
            }
            val speed = normalizeAmbientEffectSpeed(config.ambientEffectSpeed)
            if (speed != AMBIENT_EFFECT_SPEED_DEFAULT) {
                obj.put("ambientEffectSpeed", speed)
            }
            val size = normalizeAmbientEffectSize(config.ambientEffectSize)
            if (size != AMBIENT_EFFECT_SIZE_DEFAULT) {
                obj.put("ambientEffectSize", size)
            }
        }
        if (supportsWidgetButtonBinding(config.dataKey)) {
            normalizeWidgetButtonBinding(config.buttonBinding)?.let { binding ->
                obj.put("buttonBinding", encodeWidgetButtonBinding(binding))
            }
        }
        if (config.appWidgetId != null) {
            obj.put("appWidgetId", config.appWidgetId)
        }
        if (config.customTitle.isNotBlank()) {
            obj.put("customTitle", config.customTitle.trim())
        }
        val acc = config.valueAccuracy
        if (acc != null && acc in 0..2) {
            obj.put("valueAccuracy", acc)
        }
        val dateTimeFormat = sanitizeDateTimeWidgetFormat(config.dataKey, config.dateTimeFormat)
        if (dateTimeFormat.isNotBlank()) {
            obj.put("dateTimeFormat", dateTimeFormat)
        }
        if (config.selectedVariant != 0) {
            obj.put("selectedVariant", config.selectedVariant)
        }
        val selectedDriveMode = normalizeDriveModeWidgetRawValue(config.selectedDriveMode)
        if (selectedDriveMode != DRIVE_MODE_WIDGET_DEFAULT_RAW_VALUE) {
            obj.put("selectedDriveMode", selectedDriveMode)
        }
        if (isDriveModeCycleWidgetDataKey(config.dataKey)) {
            val selectedDriveModes = normalizeDriveModeCycleSelection(config.selectedDriveModes)
            if (selectedDriveModes != DRIVE_MODE_CYCLE_WIDGET_DEFAULT_RAW_VALUES) {
                obj.put("selectedDriveModes", JSONArray(selectedDriveModes))
            }
        }
        obj.put(
            "useMbCanVhal",
            WidgetsRepository.resolveUseMbCanVhal(config.dataKey, config.useMbCanVhal),
        )
        if (config.stepperAdjustIconStyle != STEPPER_ADJUST_ICON_PLUS_MINUS) {
            obj.put(
                "stepperAdjustIconStyle",
                normalizeStepperAdjustIconStyle(config.stepperAdjustIconStyle),
            )
        }
        if (isHvacTempWidgetDataKey(config.dataKey)) {
            val step = normalizeHvacTempWidgetStepTenths(config.hvacTempStepTenths)
            if (step != HVAC_TEMP_WIDGET_STEP_TENTHS_DEFAULT) {
                obj.put("hvacTempStepTenths", step)
            }
        }
        config.tileBackgroundImageRelPathLight?.let {
            if (TileBackgroundImageStorage.isAllowedStoredRelPath(it)) {
                obj.put("tileBackgroundImageRelPathLight", it)
            }
        }
        config.tileBackgroundImageRelPathDark?.let {
            if (TileBackgroundImageStorage.isAllowedStoredRelPath(it)) {
                obj.put("tileBackgroundImageRelPathDark", it)
            }
        }
        if (isActiveTripWidgetDataKey(config.dataKey)) {
            if (!config.tripWidgetShowRowDividers) {
                obj.put("tripWidgetShowRowDividers", false)
            }
            if (config.tripWidgetLabelColumnWidthPercent !=
                TripWidgetTileDisplay.DEFAULT_LABEL_COLUMN_WIDTH_PERCENT
            ) {
                obj.put(
                    "tripWidgetLabelColumnWidthPercent",
                    TripWidgetTileDisplay.normalizeLabelColumnWidthPercent(
                        config.tripWidgetLabelColumnWidthPercent,
                    ),
                )
            }
        }
        if (usesTripWidgetSource(config.dataKey) &&
            config.tripWidgetSource != TRIP_WIDGET_SOURCE_CURRENT
        ) {
            obj.put("tripWidgetSource", normalizeTripWidgetSource(config.tripWidgetSource))
        }
        if (isTripMetricWidgetDataKey(config.dataKey)) {
            val fieldId = TripMetricFormatter.normalizeFieldId(config.tripMetricFieldId)
            if (fieldId != "distance") {
                obj.put("tripMetricFieldId", fieldId)
            }
        }
        if (isObdMetricWidgetDataKey(config.dataKey)) {
            val pidId = vad.dashing.tbox.obd.ElmMetricCatalog.normalizeId(config.obdPidId)
            if (pidId != vad.dashing.tbox.obd.ObdPid.RPM.id) {
                obj.put("obdPidId", pidId)
            }
        }
        if (isAverageFuelConsumptionWidgetDataKey(config.dataKey)) {
            val source = normalizeAvgFuelConsumptionSource(config.avgFuelConsumptionSource)
            if (source != AVG_FUEL_CONSUMPTION_SOURCE_MBCAN_VHAL) {
                obj.put("avgFuelConsumptionSource", source)
            }
        }
        if (isFuelLitersDisplayModeWidgetDataKey(config.dataKey)) {
            val mode = normalizeFuelLitersDisplayMode(config.fuelLitersDisplayMode)
            if (mode != FUEL_LITERS_DISPLAY_REMAINING) {
                obj.put("fuelLitersDisplayMode", mode)
            }
        }
        if (isEspRelayWidgetDataKey(config.dataKey) &&
            config.espRelayMode != EspRelayWidgetMode.DEFAULT
        ) {
            obj.put("espRelayMode", config.espRelayMode.storageKey)
        }
        if (isEspBleRelayWidgetDataKey(config.dataKey)) {
            val id = EspBleRelayIds.normalize(config.espBleRelayId)
            if (id.isNotEmpty()) obj.put("espBleRelayId", id)
            val channel = config.espBleRelayChannel
                .takeIf(EspBleRelayChannel::inRange)
                ?: EspBleRelayChannel.DEFAULT
            obj.put("espBleRelayChannel", channel)
        }
        if (isCruiseWidgetDataKey(config.dataKey) &&
            config.cruiseControlType != CruiseControlType.DEFAULT
        ) {
            obj.put("cruiseControlType", config.cruiseControlType.storageKey)
        }
        if (isAccCruiseWidgetDataKey(config.dataKey)) {
            val target = normalizeAccCruiseTargetKmh(config.accCruiseTargetKmh)
            if (target != ACC_CRUISE_TARGET_KMH_DEFAULT) {
                obj.put("accCruiseTargetKmh", target)
            }
            val increaseMs = normalizeAccCruiseStepIntervalMs(config.accCruiseIncreaseIntervalMs)
            if (increaseMs != ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT) {
                obj.put("accCruiseIncreaseIntervalMs", increaseMs)
            }
            val decreaseMs = normalizeAccCruiseStepIntervalMs(config.accCruiseDecreaseIntervalMs)
            if (decreaseMs != ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT) {
                obj.put("accCruiseDecreaseIntervalMs", decreaseMs)
            }
        }
        if (config.textAlign != DEFAULT_WIDGET_TEXT_ALIGN) {
            obj.put("textAlign", normalizeWidgetTextAlign(config.textAlign))
        }
        if (config.fontWeight != DEFAULT_WIDGET_FONT_WEIGHT) {
            obj.put("fontWeight", normalizeWidgetFontWeight(config.fontWeight))
        }
        val defaultTitlePosition = resolveDefaultTitlePositionForDataKey(config.dataKey)
        if (config.titlePosition != defaultTitlePosition) {
            obj.put("titlePosition", normalizeWidgetTitlePosition(config.titlePosition))
        }
        val paddingTop = normalizeWidgetPaddingPercent(config.paddingTopPercent)
        if (paddingTop != DEFAULT_WIDGET_PADDING_PERCENT) {
            obj.put("paddingTopPercent", paddingTop)
        }
        val paddingBottom = normalizeWidgetPaddingPercent(config.paddingBottomPercent)
        if (paddingBottom != DEFAULT_WIDGET_PADDING_PERCENT) {
            obj.put("paddingBottomPercent", paddingBottom)
        }
        val paddingStart = normalizeWidgetPaddingPercent(config.paddingStartPercent)
        if (paddingStart != DEFAULT_WIDGET_PADDING_PERCENT) {
            obj.put("paddingStartPercent", paddingStart)
        }
        val paddingEnd = normalizeWidgetPaddingPercent(config.paddingEndPercent)
        if (paddingEnd != DEFAULT_WIDGET_PADDING_PERCENT) {
            obj.put("paddingEndPercent", paddingEnd)
        }
        config.controlInactiveColorLight?.let { obj.put("controlInactiveColorLight", it) }
        config.controlInactiveColorDark?.let { obj.put("controlInactiveColorDark", it) }
        config.controlActiveColorLight?.let { obj.put("controlActiveColorLight", it) }
        config.controlActiveColorDark?.let { obj.put("controlActiveColorDark", it) }
        config.controlInactiveBackgroundColorLight?.let {
            obj.put("controlInactiveBackgroundColorLight", it)
        }
        config.controlInactiveBackgroundColorDark?.let {
            obj.put("controlInactiveBackgroundColorDark", it)
        }
        config.controlActiveBackgroundColorLight?.let {
            obj.put("controlActiveBackgroundColorLight", it)
        }
        config.controlActiveBackgroundColorDark?.let {
            obj.put("controlActiveBackgroundColorDark", it)
        }
        config.controlShape?.let { obj.put("controlShape", normalizeWidgetControlShape(it)) }
        config.controlPadding?.let { obj.put("controlPadding", normalizeWidgetControlPadding(it)) }
        if (isRoadMatchMapWidgetDataKey(config.dataKey) && config.roadMatchHeadingUp) {
            obj.put("roadMatchHeadingUp", true)
        }
        if (isRoadMatchMapWidgetDataKey(config.dataKey) && config.roadMatchMapKitBasemap) {
            obj.put("roadMatchMapKitBasemap", true)
        }
        if (isRoadMatchMapWidgetDataKey(config.dataKey)) {
            val transparency = vad.dashing.tbox.location.roadmatch.RoadMatchBasemapOpacity
                .normalize(config.roadMatchBasemapTransparencyPercent)
            if (transparency != 0) {
                obj.put("roadMatchBasemapTransparencyPercent", transparency)
            }
            if (config.speedCamShowOnMap) {
                obj.put("speedCamShowOnMap", true)
            }
        }
        if (isOsmSpeedLimitWidgetDataKey(config.dataKey)) {
            val overage = normalizeSpeedCamOverageKmh(config.speedCamOverageKmh)
            if (overage != DEFAULT_SPEED_CAM_OVERAGE_KMH) {
                obj.put("speedCamOverageKmh", overage)
            }
            if (!config.mapsCamShowCameras) {
                obj.put("mapsCamShowCameras", false)
            }
            if (!config.mapsCamShowCurrentLimit) {
                obj.put("mapsCamShowCurrentLimit", false)
            }
            if (!config.mapsCamShowAheadLimit) {
                obj.put("mapsCamShowAheadLimit", false)
            }
            val lookahead = normalizeMapsCamLookaheadM(config.mapsCamLookaheadDistanceM)
            if (lookahead != DEFAULT_MAPS_CAM_LOOKAHEAD_M) {
                obj.put("mapsCamLookaheadDistanceM", lookahead)
            }
            val hold = normalizeMapsCamRadarHoldM(config.mapsCamRadarHoldDistanceM)
            if (hold != DEFAULT_MAPS_CAM_RADAR_HOLD_M) {
                obj.put("mapsCamRadarHoldDistanceM", hold)
            }
        }
        array.put(obj)
    }
    return array
}

fun normalizeWidgetConfigs(
    configs: List<FloatingDashboardWidgetConfig>,
    widgetCount: Int
): List<FloatingDashboardWidgetConfig> {
    if (widgetCount <= 0) return emptyList()
    val normalized = configs.take(widgetCount).toMutableList()
    if (normalized.size < widgetCount) {
        normalized.addAll(
            List(widgetCount - normalized.size) { FloatingDashboardWidgetConfig(dataKey = "") }
        )
    }
    return normalized
}

fun loadWidgetsFromConfig(
    configs: List<FloatingDashboardWidgetConfig>,
    widgetCount: Int,
    context: Context,
    defaultBackgroundLight: Int = DEFAULT_WIDGET_BACKGROUND_COLOR_LIGHT_MAIN,
    defaultBackgroundDark: Int = DEFAULT_WIDGET_BACKGROUND_COLOR_DARK_MAIN
): List<DashboardWidget> {
    return (0 until widgetCount).map { index ->
        val widgetConfig = configs.getOrNull(index)
            ?: FloatingDashboardWidgetConfig(dataKey = "")
        val dataKey = widgetConfig.dataKey
            .takeUnless { it in REMOVED_WIDGET_DATA_KEYS }
            .orEmpty()
        if (dataKey.isNotEmpty() && dataKey != "null") {
            DashboardWidget(
                id = index,
                title = WidgetsRepository.getTitleForDataKey(context, dataKey),
                unit = WidgetsRepository.getUnitForDataKey(context, dataKey),
                dataKey = dataKey,
                textColorLight = widgetConfig.textColorLight,
                textColorDark = widgetConfig.textColorDark,
                backgroundColorLight = widgetConfig.backgroundColorLight ?: defaultBackgroundLight,
                backgroundColorDark = widgetConfig.backgroundColorDark ?: defaultBackgroundDark,
                valueAccuracy = widgetConfig.valueAccuracy
            )
        } else {
            DashboardWidget(
                id = index,
                title = "",
                dataKey = "",
                textColorLight = widgetConfig.textColorLight,
                textColorDark = widgetConfig.textColorDark,
                backgroundColorLight = widgetConfig.backgroundColorLight ?: defaultBackgroundLight,
                backgroundColorDark = widgetConfig.backgroundColorDark ?: defaultBackgroundDark,
                valueAccuracy = widgetConfig.valueAccuracy
            )
        }
    }
}

private fun parseWidgetConfigsFromJsonArray(
    array: JSONArray
): List<FloatingDashboardWidgetConfig> {
    val configs = mutableListOf<FloatingDashboardWidgetConfig>()
    for (i in 0 until array.length()) {
        val item = array.opt(i)
        when (item) {
            is JSONObject -> {
                val rawDataKey = item.optString("dataKey").ifBlank {
                    item.optString("type")
                }.trim()
                val dataKey = when {
                    rawDataKey == LEGACY_APP_LAUNCHER_WIDGET_DATA_KEY -> APP_LAUNCHER_WIDGET_DATA_KEY
                    rawDataKey in REMOVED_WIDGET_DATA_KEYS -> ""
                    else -> rawDataKey
                }
                val appWidgetId = item.optInt("appWidgetId", -1)
                    .takeIf { it != -1 }
                val valueAccuracy = if (item.has("valueAccuracy")) {
                    item.optInt("valueAccuracy").takeIf { it in 0..2 }
                } else {
                    null
                }
                val mediaPlayers = parseMediaPlayers(item)
                val launcherAppPackage = item.optString("launcherAppPackage", "").trim().ifBlank {
                    item.optString("appPackageName", "").trim()
                }
                val tileLight = item.optString("tileBackgroundImageRelPathLight", "").trim()
                    .takeIf { TileBackgroundImageStorage.isAllowedStoredRelPath(it) }
                val tileDark = item.optString("tileBackgroundImageRelPathDark", "").trim()
                    .takeIf { TileBackgroundImageStorage.isAllowedStoredRelPath(it) }
                val screensaverBgImage = item.optString("screensaverBgImageRelPath", "").trim()
                    .takeIf { ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(it) }
                val widgetScales = parseWidgetScaleTriplet(item)
                val camdGeometry = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
                    normalizeCamdWindowGeometry(
                        item.optInt("camdWindowX", CAMD_WINDOW_DEFAULT_X),
                        item.optInt("camdWindowY", CAMD_WINDOW_DEFAULT_Y),
                        item.optInt("camdWindowW", CAMD_WINDOW_DEFAULT_W),
                        item.optInt("camdWindowH", CAMD_WINDOW_DEFAULT_H),
                    )
                } else {
                    normalizeCamdWindowGeometry(
                        CAMD_WINDOW_DEFAULT_X,
                        CAMD_WINDOW_DEFAULT_Y,
                        CAMD_WINDOW_DEFAULT_W,
                        CAMD_WINDOW_DEFAULT_H,
                    )
                }
                val camdCropEnabled = dataKey == CAMD_WINDOW_WIDGET_DATA_KEY &&
                    item.optBoolean("camdWindowCropEnabled", false)
                val camdCrop = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
                    normalizeCamdWindowCrop(
                        item.optInt("camdWindowCropX", 0),
                        item.optInt("camdWindowCropY", 0),
                        item.optInt("camdWindowCropW", 100),
                        item.optInt("camdWindowCropH", 100),
                    )
                } else {
                    normalizeCamdWindowCrop(0, 0, 100, 100)
                }
                // Migration: tiles saved before frame modes used the rot/flip/crop fields
                // directly; such a tile keeps working in the custom mode.
                val camdFrameMode = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
                    val stored = normalizeCamdWindowFrameMode(item.optInt("camdWindowFrameMode", CAMD_FRAME_MODE_AS_IS))
                    if (item.has("camdWindowFrameMode")) {
                        stored
                    } else if (
                        normalizeCamdRotation(item.optInt("camdWindowRotation", 0)) != 0 ||
                        item.optBoolean("camdWindowFlipH", false) ||
                        item.optBoolean("camdWindowFlipV", false) ||
                        camdCropEnabled
                    ) {
                        CAMD_FRAME_MODE_CUSTOM
                    } else {
                        CAMD_FRAME_MODE_AS_IS
                    }
                } else {
                    CAMD_FRAME_MODE_AS_IS
                }
                val camdPresetName = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY &&
                    camdFrameMode == CAMD_FRAME_MODE_PRESET
                ) {
                    item.optString("camdWindowPresetName", "").trim().takeIf { isValidCamdPresetName(it) } ?: ""
                } else {
                    ""
                }
                val httpOpenBrowser = dataKey == HTTP_REQUEST_WIDGET_DATA_KEY &&
                    item.optBoolean("httpOpenBrowser", false)
                // Browser mode and launch-before are mutually exclusive (UI + tap path).
                val httpLaunchAppBeforeRequest = dataKey == HTTP_REQUEST_WIDGET_DATA_KEY &&
                    !httpOpenBrowser &&
                    item.optBoolean("httpLaunchAppBeforeRequest", false)
                val storesLauncherLaunch = widgetStoresAppLauncherLaunchSettings(
                    dataKey,
                    httpLaunchAppBeforeRequest,
                )
                configs.add(
                    FloatingDashboardWidgetConfig(
                        dataKey = dataKey,
                        showTitle = item.optBoolean("showTitle", false),
                        showUnit = item.optBoolean("showUnit", true),
                        singleLineDualMetrics = item.optBoolean("singleLineDualMetrics", false),
                        titleScale = widgetScales.titleScale,
                        iconScale = widgetScales.iconScale,
                        textScale = widgetScales.textScale,
                        shape = normalizeWidgetShape(
                            item.optInt("shape", DEFAULT_WIDGET_SHAPE)
                        ),
                        textColorLight = item.optInt(
                            "textColorLight",
                            DEFAULT_WIDGET_TEXT_COLOR_LIGHT
                        ),
                        textColorDark = item.optInt(
                            "textColorDark",
                            DEFAULT_WIDGET_TEXT_COLOR_DARK
                        ),
                        backgroundColorLight = parseBackgroundColor(item, "backgroundColorLight"),
                        backgroundColorDark = parseBackgroundColor(item, "backgroundColorDark"),
                        mediaPlayers = mediaPlayers,
                        mediaSelectedPlayer = parseSelectedMediaPlayer(item, mediaPlayers),
                        mediaAutoPlayOnInit = item.optBoolean("mediaAutoPlayOnInit", false),
                        mediaAutoPlayOnlyWhenEngineRunning = item.optBoolean(
                            "mediaAutoPlayOnlyWhenEngineRunning",
                            false
                        ),
                        mediaKeepPlayerForeground = item.optBoolean(
                            "mediaKeepPlayerForeground",
                            false
                        ),
                        mediaFollowPlayback = isMusicWidgetDataKey(dataKey) &&
                            item.optBoolean("mediaFollowPlayback", false),
                        mediaShowLikeButton = isMusicWidgetDataKey(dataKey) &&
                            item.optBoolean("mediaShowLikeButton", false),
                        mediaShowAlbumArt = supportsMusicAlbumArtToggle(dataKey) &&
                            item.optBoolean("mediaShowAlbumArt", false),
                        mediaAlbumArtColumnWidthPercent =
                            if (supportsMusicAlbumArtLayoutSettings(dataKey)) {
                                MusicWidgetAlbumArtDisplay.normalizeAlbumArtColumnWidthPercent(
                                    item.optInt(
                                        "mediaAlbumArtColumnWidthPercent",
                                        MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT,
                                    ),
                                )
                            } else {
                                MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_COLUMN_WIDTH_PERCENT
                            },
                        mediaAlbumArtSide = if (supportsMusicAlbumArtLayoutSettings(dataKey)) {
                            MusicWidgetAlbumArtDisplay.normalizeAlbumArtSide(
                                item.optInt(
                                    "mediaAlbumArtSide",
                                    MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE,
                                ),
                            )
                        } else {
                            MusicWidgetAlbumArtDisplay.DEFAULT_ALBUM_ART_SIDE
                        },
                        mediaShowPlayerHeaderIcon = if (supportsMusicPlayerHeaderIconSetting(dataKey)) {
                            item.optBoolean("mediaShowPlayerHeaderIcon", true)
                        } else {
                            true
                        },
                        mediaShowTrackInfo = if (dataKey == MUSIC_COVER_WIDGET_DATA_KEY) {
                            item.optBoolean("mediaShowTrackInfo", true)
                        } else {
                            true
                        },
                        mediaControlsHeightPercent = if (supportsMusicControlsHeightSetting(dataKey)) {
                            if (item.has("mediaControlsHeightPercent")) {
                                MusicWidgetControlsDisplay.normalizeControlsHeightPercent(
                                    item.optInt("mediaControlsHeightPercent"),
                                )
                            } else {
                                null
                            }
                        } else {
                            null
                        },
                        launcherAppPackage = if (storesLauncherLaunch) {
                            launcherAppPackage
                        } else {
                            ""
                        },
                        launcherLaunchMode = if (storesLauncherLaunch) {
                            AppLauncherLaunchMode.fromStored(
                                item.optString("launcherLaunchMode", ""),
                                item.optBoolean("launcherFreeformEnabled", false),
                            )
                        } else {
                            AppLauncherLaunchMode.DEFAULT
                        },
                        launcherFreeformEnabled = if (storesLauncherLaunch) {
                            AppLauncherLaunchMode.fromStored(
                                item.optString("launcherLaunchMode", ""),
                                item.optBoolean("launcherFreeformEnabled", false),
                            ) == AppLauncherLaunchMode.FREEFORM
                        } else {
                            false
                        },
                        launcherFreeformSide = if (storesLauncherLaunch) {
                            FreeformLaunchSide.fromStorageKey(
                                item.optString("launcherFreeformSide", ""),
                            )
                        } else {
                            FreeformLaunchSide.DEFAULT
                        },
                        launcherFreeformPercent = if (storesLauncherLaunch) {
                            FreeformLaunchBounds.normalizePercent(
                                item.optInt(
                                    "launcherFreeformPercent",
                                    FreeformLaunchBounds.DEFAULT_PERCENT,
                                ),
                            )
                        } else {
                            FreeformLaunchBounds.DEFAULT_PERCENT
                        },
                        launcherFreeformOverlayPage =
                            if (storesLauncherLaunch && item.has("launcherFreeformOverlayPage")) {
                                item.optInt("launcherFreeformOverlayPage")
                                    .takeIf { it > 0 }
                            } else {
                                null
                            },
                        launcherFreeformOverlayCrop =
                            storesLauncherLaunch &&
                                item.optBoolean("launcherFreeformOverlayCrop", false),
                        launcherVirtualDisplayId =
                            if (storesLauncherLaunch && item.has("launcherVirtualDisplayId")) {
                                item.optInt("launcherVirtualDisplayId")
                                    .takeIf { it >= 0 }
                            } else {
                                null
                            },
                        launcherVirtualDisplayWidthPx =
                            if (storesLauncherLaunch && item.has("launcherVirtualDisplayWidthPx")) {
                                item.optInt("launcherVirtualDisplayWidthPx")
                                    .takeIf { it > 0 }
                            } else {
                                null
                            },
                        launcherVirtualDisplayHeightPx =
                            if (storesLauncherLaunch && item.has("launcherVirtualDisplayHeightPx")) {
                                item.optInt("launcherVirtualDisplayHeightPx")
                                    .takeIf { it > 0 }
                            } else {
                                null
                            },
                        httpRequestYaml = if (dataKey == HTTP_REQUEST_WIDGET_DATA_KEY) {
                            item.optString("httpRequestYaml", DEFAULT_HTTP_REQUEST_WIDGET_YAML)
                                .ifBlank { DEFAULT_HTTP_REQUEST_WIDGET_YAML }
                        } else {
                            DEFAULT_HTTP_REQUEST_WIDGET_YAML
                        },
                        httpOpenBrowser = httpOpenBrowser,
                        httpLaunchAppBeforeRequest = httpLaunchAppBeforeRequest,
                        httpLaunchAppDelaySec = if (httpLaunchAppBeforeRequest) {
                            normalizeHttpLaunchAppDelaySec(
                                item.optInt(
                                    "httpLaunchAppDelaySec",
                                    DEFAULT_HTTP_LAUNCH_APP_DELAY_SEC,
                                ),
                            )
                        } else {
                            DEFAULT_HTTP_LAUNCH_APP_DELAY_SEC
                        },
                        dialPhoneNumber = if (dataKey == PHONE_DIAL_WIDGET_DATA_KEY) {
                            item.optString("dialPhoneNumber", "").trim()
                        } else {
                            ""
                        },
                        dialShowNumber = if (dataKey == PHONE_DIAL_WIDGET_DATA_KEY) {
                            item.optBoolean("dialShowNumber", true)
                        } else {
                            true
                        },
                        dialConfirmBeforeCall = if (dataKey == PHONE_DIAL_WIDGET_DATA_KEY) {
                            item.optBoolean("dialConfirmBeforeCall", false)
                        } else {
                            false
                        },
                        floatingScreenId = if (dataKey == FLOATING_SCREEN_WIDGET_DATA_KEY) {
                            item.optString("floatingScreenId", "").takeIf { FloatingScreens.isKnownId(it) }.orEmpty()
                        } else {
                            ""
                        },
                        floatingScreenOp = if (dataKey == FLOATING_SCREEN_WIDGET_DATA_KEY) {
                            FloatingScreenOp.fromStorageKey(item.optString("floatingScreenOp", ""))
                        } else {
                            FloatingScreenOp.TOGGLE
                        },
                        automationTriggerId = if (dataKey == AUTOMATION_TRIGGER_WIDGET_DATA_KEY) {
                            normalizeAutomationTriggerId(item.optString("automationTriggerId", ""))
                        } else {
                            ""
                        },
                        camdWindowCameraId = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
                            normalizeCamdWindowCamera(item.optInt("camdWindowCameraId", CAMD_WINDOW_DEFAULT_CAMERA))
                        } else {
                            CAMD_WINDOW_DEFAULT_CAMERA
                        },
                        camdWindowX = camdGeometry.x,
                        camdWindowY = camdGeometry.y,
                        camdWindowW = camdGeometry.w,
                        camdWindowH = camdGeometry.h,
                        camdWindowRotation = if (dataKey == CAMD_WINDOW_WIDGET_DATA_KEY) {
                            normalizeCamdRotation(item.optInt("camdWindowRotation", 0))
                        } else {
                            0
                        },
                        camdWindowFlipH = dataKey == CAMD_WINDOW_WIDGET_DATA_KEY &&
                            item.optBoolean("camdWindowFlipH", false),
                        camdWindowFlipV = dataKey == CAMD_WINDOW_WIDGET_DATA_KEY &&
                            item.optBoolean("camdWindowFlipV", false),
                        camdWindowCropEnabled = camdCropEnabled,
                        camdWindowCropX = camdCrop.x,
                        camdWindowCropY = camdCrop.y,
                        camdWindowCropW = camdCrop.w,
                        camdWindowCropH = camdCrop.h,
                        camdWindowFrameMode = camdFrameMode,
                        camdWindowPresetName = camdPresetName,
                        camdWindowCircle = dataKey == CAMD_WINDOW_WIDGET_DATA_KEY &&
                            item.optBoolean("camdWindowCircle", false),
                        appWidgetId = if (dataKey == WidgetsRepository.EXTERNAL_WIDGET_DATA_KEY) {
                            appWidgetId
                        } else {
                            null
                        },
                        customTitle = item.optString("customTitle", "").trim(),
                        valueAccuracy = valueAccuracy,
                        dateTimeFormat = sanitizeDateTimeWidgetFormat(
                            dataKey,
                            item.optString("dateTimeFormat", ""),
                        ),
                        selectedVariant = item.optInt("selectedVariant", 0),
                        selectedDriveMode = normalizeDriveModeWidgetRawValue(
                            item.optInt("selectedDriveMode", DRIVE_MODE_WIDGET_DEFAULT_RAW_VALUE)
                        ),
                        selectedDriveModes = if (isDriveModeCycleWidgetDataKey(dataKey)) {
                            normalizeDriveModeCycleSelection(
                                parseSelectedDriveModesJson(item.optJSONArray("selectedDriveModes")),
                            )
                        } else {
                            emptyList()
                        },
                        useMbCanVhal = when {
                            item.has("useMbCanVhal") ->
                                WidgetsRepository.resolveUseMbCanVhal(
                                    dataKey,
                                    item.getBoolean("useMbCanVhal"),
                                )
                            WidgetsRepository.defaultsUseMbCanVhalWhenKeyAbsent(dataKey) -> true
                            else -> false
                        },
                        stepperAdjustIconStyle = normalizeStepperAdjustIconStyle(
                            item.optInt("stepperAdjustIconStyle", STEPPER_ADJUST_ICON_PLUS_MINUS),
                        ),
                        hvacTempStepTenths = if (isHvacTempWidgetDataKey(dataKey)) {
                            normalizeHvacTempWidgetStepTenths(
                                item.optInt(
                                    "hvacTempStepTenths",
                                    HVAC_TEMP_WIDGET_STEP_TENTHS_DEFAULT,
                                ),
                            )
                        } else {
                            HVAC_TEMP_WIDGET_STEP_TENTHS_DEFAULT
                        },
                        tileBackgroundImageRelPathLight = tileLight,
                        tileBackgroundImageRelPathDark = tileDark,
                        tripWidgetShowRowDividers = item.optBoolean(
                            "tripWidgetShowRowDividers",
                            TripWidgetTileDisplay.DEFAULT_SHOW_ROW_DIVIDERS,
                        ),
                        tripWidgetLabelColumnWidthPercent = TripWidgetTileDisplay.normalizeLabelColumnWidthPercent(
                            item.optInt(
                                "tripWidgetLabelColumnWidthPercent",
                                TripWidgetTileDisplay.DEFAULT_LABEL_COLUMN_WIDTH_PERCENT,
                            ),
                        ),
                        tripWidgetSource = if (usesTripWidgetSource(dataKey)) {
                            normalizeTripWidgetSource(
                                item.optInt("tripWidgetSource", TRIP_WIDGET_SOURCE_CURRENT),
                            )
                        } else {
                            TRIP_WIDGET_SOURCE_CURRENT
                        },
                        tripMetricFieldId = if (isTripMetricWidgetDataKey(dataKey)) {
                            TripMetricFormatter.normalizeFieldId(
                                item.optString("tripMetricFieldId", "distance"),
                            )
                        } else {
                            "distance"
                        },
                        obdPidId = if (isObdMetricWidgetDataKey(dataKey)) {
                            vad.dashing.tbox.obd.ElmMetricCatalog.normalizeId(
                                item.optString("obdPidId", vad.dashing.tbox.obd.ObdPid.RPM.id),
                            )
                        } else {
                            vad.dashing.tbox.obd.ObdPid.RPM.id
                        },
                        avgFuelConsumptionSource = if (isAverageFuelConsumptionWidgetDataKey(dataKey)) {
                            normalizeAvgFuelConsumptionSource(
                                item.optInt(
                                    "avgFuelConsumptionSource",
                                    AVG_FUEL_CONSUMPTION_SOURCE_MBCAN_VHAL,
                                ),
                            )
                        } else {
                            AVG_FUEL_CONSUMPTION_SOURCE_MBCAN_VHAL
                        },
                        fuelLitersDisplayMode = if (isFuelLitersDisplayModeWidgetDataKey(dataKey)) {
                            normalizeFuelLitersDisplayMode(
                                item.optInt(
                                    "fuelLitersDisplayMode",
                                    FUEL_LITERS_DISPLAY_REMAINING,
                                ),
                            )
                        } else {
                            FUEL_LITERS_DISPLAY_REMAINING
                        },
                        espRelayMode = if (isEspRelayWidgetDataKey(dataKey)) {
                            EspRelayWidgetMode.fromStorageKey(
                                item.optString("espRelayMode", ""),
                            )
                        } else {
                            EspRelayWidgetMode.DEFAULT
                        },
                        espBleRelayId = if (isEspBleRelayWidgetDataKey(dataKey)) {
                            EspBleRelayIds.normalize(item.optString("espBleRelayId", ""))
                        } else {
                            ""
                        },
                        espBleRelayChannel = if (isEspBleRelayWidgetDataKey(dataKey)) {
                            item.optInt("espBleRelayChannel", EspBleRelayChannel.DEFAULT)
                                .takeIf(EspBleRelayChannel::inRange)
                                ?: EspBleRelayChannel.DEFAULT
                        } else {
                            EspBleRelayChannel.DEFAULT
                        },
                        cruiseControlType = if (isCruiseWidgetDataKey(dataKey)) {
                            CruiseControlType.fromStorageKey(
                                item.optString("cruiseControlType", ""),
                            )
                        } else {
                            CruiseControlType.DEFAULT
                        },
                        accCruiseTargetKmh = if (isAccCruiseWidgetDataKey(dataKey)) {
                            normalizeAccCruiseTargetKmh(
                                item.optInt("accCruiseTargetKmh", ACC_CRUISE_TARGET_KMH_DEFAULT),
                            )
                        } else {
                            ACC_CRUISE_TARGET_KMH_DEFAULT
                        },
                        accCruiseIncreaseIntervalMs = if (isAccCruiseWidgetDataKey(dataKey)) {
                            normalizeAccCruiseStepIntervalMs(
                                item.optInt(
                                    "accCruiseIncreaseIntervalMs",
                                    ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT,
                                ),
                            )
                        } else {
                            ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT
                        },
                        accCruiseDecreaseIntervalMs = if (isAccCruiseWidgetDataKey(dataKey)) {
                            normalizeAccCruiseStepIntervalMs(
                                item.optInt(
                                    "accCruiseDecreaseIntervalMs",
                                    ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT,
                                ),
                            )
                        } else {
                            ACC_CRUISE_STEP_INTERVAL_MS_DEFAULT
                        },
                        textAlign = normalizeWidgetTextAlign(
                            item.optInt("textAlign", DEFAULT_WIDGET_TEXT_ALIGN)
                        ),
                        fontWeight = normalizeWidgetFontWeight(
                            item.optInt("fontWeight", DEFAULT_WIDGET_FONT_WEIGHT)
                        ),
                        titlePosition = if (item.has("titlePosition")) {
                            normalizeWidgetTitlePosition(item.optInt("titlePosition"))
                        } else {
                            resolveDefaultTitlePositionForDataKey(dataKey)
                        },
                        paddingTopPercent = normalizeWidgetPaddingPercent(
                            item.optInt("paddingTopPercent", DEFAULT_WIDGET_PADDING_PERCENT)
                        ),
                        paddingBottomPercent = normalizeWidgetPaddingPercent(
                            item.optInt("paddingBottomPercent", DEFAULT_WIDGET_PADDING_PERCENT)
                        ),
                        paddingStartPercent = normalizeWidgetPaddingPercent(
                            item.optInt("paddingStartPercent", DEFAULT_WIDGET_PADDING_PERCENT)
                        ),
                        paddingEndPercent = normalizeWidgetPaddingPercent(
                            item.optInt("paddingEndPercent", DEFAULT_WIDGET_PADDING_PERCENT)
                        ),
                        controlInactiveColorLight = parseBackgroundColor(
                            item,
                            "controlInactiveColorLight",
                        ),
                        controlInactiveColorDark = parseBackgroundColor(
                            item,
                            "controlInactiveColorDark",
                        ),
                        controlActiveColorLight = parseBackgroundColor(
                            item,
                            "controlActiveColorLight",
                        ),
                        controlActiveColorDark = parseBackgroundColor(
                            item,
                            "controlActiveColorDark",
                        ),
                        controlInactiveBackgroundColorLight = parseBackgroundColor(
                            item,
                            "controlInactiveBackgroundColorLight",
                        ),
                        controlInactiveBackgroundColorDark = parseBackgroundColor(
                            item,
                            "controlInactiveBackgroundColorDark",
                        ),
                        controlActiveBackgroundColorLight = parseBackgroundColor(
                            item,
                            "controlActiveBackgroundColorLight",
                        ),
                        controlActiveBackgroundColorDark = parseBackgroundColor(
                            item,
                            "controlActiveBackgroundColorDark",
                        ),
                        controlShape = if (item.has("controlShape")) {
                            normalizeWidgetControlShape(item.optInt("controlShape"))
                        } else {
                            null
                        },
                        controlPadding = if (item.has("controlPadding")) {
                            normalizeWidgetControlPadding(item.optInt("controlPadding"))
                        } else {
                            null
                        },
                        roadMatchHeadingUp = isRoadMatchMapWidgetDataKey(dataKey) &&
                            item.optBoolean("roadMatchHeadingUp", false),
                        roadMatchMapKitBasemap = isRoadMatchMapWidgetDataKey(dataKey) &&
                            item.optBoolean("roadMatchMapKitBasemap", false),
                        roadMatchBasemapTransparencyPercent =
                            if (isRoadMatchMapWidgetDataKey(dataKey)) {
                                vad.dashing.tbox.location.roadmatch.RoadMatchBasemapOpacity.normalize(
                                    item.optInt(
                                        "roadMatchBasemapTransparencyPercent",
                                        0,
                                    ),
                                )
                            } else {
                                0
                            },
                        speedCamOverageKmh = if (isOsmSpeedLimitWidgetDataKey(dataKey)) {
                            normalizeSpeedCamOverageKmh(
                                item.optInt("speedCamOverageKmh", DEFAULT_SPEED_CAM_OVERAGE_KMH),
                            )
                        } else {
                            DEFAULT_SPEED_CAM_OVERAGE_KMH
                        },
                        speedCamRadiusM = if (isOsmSpeedLimitWidgetDataKey(dataKey)) {
                            normalizeMapsCamLookaheadM(
                                item.optInt(
                                    "mapsCamLookaheadDistanceM",
                                    item.optInt("speedCamRadiusM", DEFAULT_MAPS_CAM_LOOKAHEAD_M),
                                ),
                            )
                        } else {
                            DEFAULT_MAPS_CAM_LOOKAHEAD_M
                        },
                        speedCamShowOnMap = isRoadMatchMapWidgetDataKey(dataKey) &&
                            item.optBoolean("speedCamShowOnMap", false),
                        mapsCamShowCameras = !isOsmSpeedLimitWidgetDataKey(dataKey) ||
                            item.optBoolean("mapsCamShowCameras", true),
                        mapsCamShowCurrentLimit = !isOsmSpeedLimitWidgetDataKey(dataKey) ||
                            item.optBoolean("mapsCamShowCurrentLimit", true),
                        mapsCamShowAheadLimit = !isOsmSpeedLimitWidgetDataKey(dataKey) ||
                            item.optBoolean("mapsCamShowAheadLimit", true),
                        mapsCamLookaheadDistanceM = if (isOsmSpeedLimitWidgetDataKey(dataKey)) {
                            normalizeMapsCamLookaheadM(
                                item.optInt(
                                    "mapsCamLookaheadDistanceM",
                                    item.optInt("speedCamRadiusM", DEFAULT_MAPS_CAM_LOOKAHEAD_M),
                                ),
                            )
                        } else {
                            DEFAULT_MAPS_CAM_LOOKAHEAD_M
                        },
                        mapsCamRadarHoldDistanceM = if (isOsmSpeedLimitWidgetDataKey(dataKey)) {
                            normalizeMapsCamRadarHoldM(
                                item.optInt(
                                    "mapsCamRadarHoldDistanceM",
                                    DEFAULT_MAPS_CAM_RADAR_HOLD_M,
                                ),
                            )
                        } else {
                            DEFAULT_MAPS_CAM_RADAR_HOLD_M
                        },
                        buttonBinding = if (supportsWidgetButtonBinding(dataKey)) {
                            decodeWidgetButtonBinding(item.optJSONObject("buttonBinding"))
                        } else {
                            null
                        },
                        screensaverBgColor = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            item.optInt("screensaverBgColor", SCREENSAVER_BG_COLOR_DEFAULT)
                        } else {
                            SCREENSAVER_BG_COLOR_DEFAULT
                        },
                        screensaverBgImageRelPath = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            screensaverBgImage
                        } else {
                            null
                        },
                        screensaverClockMode = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            normalizeScreensaverClockMode(item.optString("screensaverClockMode", ""))
                        } else {
                            ScreensaverClockMode.DEFAULT
                        },
                        screensaverClockColor = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            item.optInt("screensaverClockColor", SCREENSAVER_CLOCK_COLOR_DEFAULT)
                        } else {
                            SCREENSAVER_CLOCK_COLOR_DEFAULT
                        },
                        screensaverClockSizeScale = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            normalizeScreensaverClockSizeScale(
                                item.optDouble(
                                    "screensaverClockSizeScale",
                                    SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT.toDouble(),
                                ).toFloat(),
                            )
                        } else {
                            SCREENSAVER_CLOCK_SIZE_SCALE_DEFAULT
                        },
                        screensaverDismissMode = if (dataKey == SCREENSAVER_WIDGET_DATA_KEY) {
                            normalizeScreensaverDismissMode(
                                item.optString("screensaverDismissMode", ""),
                            )
                        } else {
                            ScreensaverDismissMode.DEFAULT
                        },
                        ambientEffectKind = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectKind(item.optString("ambientEffectKind", ""))
                        } else {
                            AmbientEffectKind.DEFAULT
                        },
                        ambientEffectOpacity = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectOpacity(
                                item.optDouble(
                                    "ambientEffectOpacity",
                                    AMBIENT_EFFECT_OPACITY_DEFAULT.toDouble(),
                                ).toFloat(),
                            )
                        } else {
                            AMBIENT_EFFECT_OPACITY_DEFAULT
                        },
                        ambientEffectDensity = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectDensity(
                                item.optInt("ambientEffectDensity", AMBIENT_EFFECT_DENSITY_DEFAULT),
                            )
                        } else {
                            AMBIENT_EFFECT_DENSITY_DEFAULT
                        },
                        ambientEffectFps = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectFps(
                                item.optInt("ambientEffectFps", AMBIENT_EFFECT_FPS_DEFAULT),
                            )
                        } else {
                            AMBIENT_EFFECT_FPS_DEFAULT
                        },
                        ambientEffectSpeed = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectSpeed(
                                item.optInt("ambientEffectSpeed", AMBIENT_EFFECT_SPEED_DEFAULT),
                            )
                        } else {
                            AMBIENT_EFFECT_SPEED_DEFAULT
                        },
                        ambientEffectSize = if (dataKey == AMBIENT_EFFECT_WIDGET_DATA_KEY) {
                            normalizeAmbientEffectSize(
                                item.optInt("ambientEffectSize", AMBIENT_EFFECT_SIZE_DEFAULT),
                            )
                        } else {
                            AMBIENT_EFFECT_SIZE_DEFAULT
                        },
                    )
                )
            }
            is String -> {
                configs.add(FloatingDashboardWidgetConfig(dataKey = item.trim()))
            }
            else -> {
                configs.add(FloatingDashboardWidgetConfig(dataKey = ""))
            }
        }
    }
    return configs
}

private fun parseLegacyWidgetConfigs(rawValue: String): List<FloatingDashboardWidgetConfig> {
    if (rawValue.isBlank()) return emptyList()
    return rawValue.split(LEGACY_WIDGETS_SEPARATOR).map { dataKey ->
        val normalizedDataKey = dataKey.trim()
            .takeUnless { it in REMOVED_WIDGET_DATA_KEYS }
            .orEmpty()
        FloatingDashboardWidgetConfig(dataKey = normalizedDataKey)
    }
}

private fun parseMediaPlayers(item: JSONObject): List<String> {
    val rawPlayers = mutableListOf<String>()
    val playersArray = item.optJSONArray("mediaPlayers")
    if (playersArray != null) {
        for (idx in 0 until playersArray.length()) {
            rawPlayers.add(playersArray.optString(idx))
        }
    } else {
        val legacyPlayer = item.optString("mediaPlayer")
        if (legacyPlayer.isNotBlank()) {
            rawPlayers.add(legacyPlayer)
        }
    }

    return orderedMediaPlayerPackages(rawPlayers)
}

private fun parseSelectedDriveModesJson(playersArray: JSONArray?): List<Int> {
    if (playersArray == null) return emptyList()
    val values = mutableListOf<Int>()
    for (idx in 0 until playersArray.length()) {
        values.add(playersArray.optInt(idx))
    }
    return values
}

private fun parseSelectedMediaPlayer(
    item: JSONObject,
    mediaPlayers: List<String>
): String {
    val value = item.optString("mediaSelectedPlayer")
    val selected = canonicalMediaPlayerPackage(value).orEmpty()
    return if (selected in mediaPlayers) selected else ""
}

private fun parseBackgroundColor(item: JSONObject, key: String): Int? {
    return if (item.has(key)) item.optInt(key) else null
}
