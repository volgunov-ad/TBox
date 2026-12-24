package vad.dashing.tbox.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.R
import vad.dashing.tbox.normalizeWidgetScale
import vad.dashing.tbox.location.GeoCoordinateParse
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.location.roadmatch.OverlayEdgePolyline
import vad.dashing.tbox.location.roadmatch.OverlayPoseMarker
import vad.dashing.tbox.location.roadmatch.RoadGraphStore
import vad.dashing.tbox.location.roadmatch.RoadMatchCanvasProjection
import vad.dashing.tbox.location.roadmatch.RoadMatchCanvasViewport
import vad.dashing.tbox.location.roadmatch.RoadMatchFollowCamera
import vad.dashing.tbox.location.roadmatch.RoadMatchLeashMath
import vad.dashing.tbox.location.roadmatch.RoadMatchMapRedraw
import vad.dashing.tbox.location.roadmatch.RoadMatchManualSeed
import vad.dashing.tbox.location.roadmatch.RoadMatchManualSeedRepository
import vad.dashing.tbox.location.roadmatch.RoadMatchOverlayBuilder
import vad.dashing.tbox.location.roadmatch.RoadMatchOverlayRepository
import vad.dashing.tbox.location.roadmatch.RoadMatchOverlayState
import vad.dashing.tbox.location.roadmatch.RoadMatchSeedBearing
import vad.dashing.tbox.location.roadmatch.RoadMatchSeedMath
import vad.dashing.tbox.location.roadmatch.RoadMatchSetGestureKind
import vad.dashing.tbox.speedcam.SpeedCamMapCoverage
import vad.dashing.tbox.speedcam.SpeedCamMapMarker
import vad.dashing.tbox.speedcam.SpeedCamRepository
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Heading tick from the pose center, in marker radii. */
private const val HEADING_LINE_LENGTH_RADII = 3.6f
private const val HEADING_LINE_STROKE_RADII = 0.95f
private const val PASTE_COORDS_ERROR_MS = 2_000L
/** Pause between camera steps; with the frame wait this gives about 20 steps per second. */
private const val FOLLOW_FRAME_DELAY_MS = 40L
private const val FOLLOW_MAX_STEP_SEC = 0.1
/** Default heading-up triangle; UNIT size is used only when larger. */
internal const val HEADING_UP_LATCH_BASE_ICON_DP = 18f
internal const val HEADING_UP_LATCH_HIT_TO_ICON = 28f / 18f

internal fun headingUpLatchIconDp(unitFontSizeDp: Float, iconScale: Float): Float {
    val scale = iconScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val floor = HEADING_UP_LATCH_BASE_ICON_DP * scale
    val fromUnit = unitFontSizeDp.takeIf { it.isFinite() && it > 0f } ?: floor
    return maxOf(floor, fromUnit)
}
private val PASTE_COORDS_ERROR_COLOR = Color(0xFFE53935)
/** Best ranked candidate — lime, distinct from the shadow marker `#35C46A`. */
private val CANDIDATE_BEST_COLOR = Color(0xFF4AE07A)
private val CANDIDATE_WORST_COLOR = Color(0xFF8B9098)

/**
 * Phase F2a + F3: road-match map tile without basemap, network, MapKit, or Android GPS.
 * Follow mode renders F1 data. Set-mode pins the shadow and pans/zooms the map under it.
 */
@Composable
fun DashboardRoadMatchMapWidgetItem(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    enableInnerInteractions: Boolean = true,
    isEditMode: Boolean = false,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean = true,
    titleOverride: String = "",
    headingUp: Boolean = false,
    onHeadingUpChange: (Boolean) -> Unit = {},
    mapKitBasemap: Boolean = false,
    basemapTransparencyPercent: Int = 0,
    mapkitApiKey: String = "",
) {
    val live by RoadMatchOverlayRepository.state.collectAsStateWithLifecycle()
    val speedKmh by remember {
        GeoDisplayRepository.state.map { it.speedKmh }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = GeoDisplayRepository.state.value.speedKmh)
    val nearbyForMap by remember {
        SpeedCamRepository.state.map { it.nearbyForMap }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = SpeedCamRepository.state.value.nearbyForMap)
    val controls = LocalWidgetControlAppearance.current
    val defaultTitle = stringResource(R.string.data_title_road_match_map_widget)
    val title = titleOverride.trim().ifBlank { defaultTitle }
    val noData = stringResource(
        when (live.fallbackReason) {
            "no_graph" -> R.string.road_match_map_widget_no_graph
            "no_edge" -> R.string.road_match_map_widget_no_edge
            else -> R.string.road_match_map_widget_no_data
        },
    )
    val setLabel = stringResource(R.string.road_match_map_widget_set)
    val applyLabel = stringResource(R.string.road_match_map_widget_apply)
    val cancelLabel = stringResource(R.string.road_match_map_widget_cancel)
    val pasteLabel = stringResource(R.string.road_match_map_widget_paste_coords)
    val headingUpLabel = stringResource(R.string.road_match_map_widget_heading_up)
    val context = LocalContext.current

    var setMode by remember { mutableStateOf(false) }
    var draftLat by remember { mutableDoubleStateOf(0.0) }
    var draftLon by remember { mutableDoubleStateOf(0.0) }
    var draftBearing by remember { mutableFloatStateOf(0f) }
    var halfHeightM by remember { mutableDoubleStateOf(RoadMatchCanvasProjection.MIN_HALF_SPAN_M) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var pasteFailed by remember { mutableStateOf(false) }
    var pasteFailGen by remember { mutableIntStateOf(0) }
    var displayedHalfHeight by remember {
        mutableDoubleStateOf(RoadMatchCanvasProjection.MIN_HALF_SPAN_M)
    }
    var displayedHeading by remember { mutableFloatStateOf(0f) }
    var displayedAheadFrac by remember { mutableFloatStateOf(0f) }
    var displayedLat by remember { mutableDoubleStateOf(Double.NaN) }
    var displayedLon by remember { mutableDoubleStateOf(Double.NaN) }
    var setRotationDeg by remember { mutableFloatStateOf(0f) }
    var heldOverlay by remember { mutableStateOf(live) }
    var heldSpeedCam by remember { mutableStateOf(nearbyForMap) }
    val density = LocalDensity.current.density
    val onCanvasSize = remember {
        { size: IntSize -> canvasSize = size }
    }

    val canOfferSet = enableInnerInteractions && !isEditMode && live.shadow.visible
    LaunchedEffect(enableInnerInteractions, isEditMode) {
        if (!enableInnerInteractions || isEditMode) {
            setMode = false
        }
    }
    LaunchedEffect(pasteFailGen) {
        if (pasteFailGen == 0) return@LaunchedEffect
        pasteFailed = true
        delay(PASTE_COORDS_ERROR_MS)
        pasteFailed = false
    }

    val aspect = if (canvasSize.height > 0) {
        canvasSize.width.toFloat() / canvasSize.height.toFloat()
    } else {
        1f
    }
    val graphsSize = RoadGraphStore.cachedGraphs().size
    val neighborCell = if (setMode) {
        Pair((draftLat * 8_000.0).toInt(), (draftLon * 8_000.0).toInt())
    } else {
        null
    }
    val setNeighbors = remember(neighborCell, graphsSize, live.matchedEdge?.edgeId) {
        if (neighborCell == null) {
            emptyList()
        } else {
            RoadMatchOverlayBuilder.neighborsAround(
                graphs = RoadGraphStore.cachedGraphs(),
                lat = draftLat,
                lon = draftLon,
                excludeEdgeId = live.matchedEdge?.edgeId,
                excludeRegionId = live.matchedEdge?.regionId,
            )
        }
    }
    val overlayForDraw = if (setMode) live else heldOverlay
    val displayState = if (setMode) {
        live.copy(
            shadow = OverlayPoseMarker(
                lat = draftLat,
                lon = draftLon,
                bearingDeg = draftBearing,
                visible = true,
            ),
            neighborEdges = setNeighbors,
            rankedCandidates = emptyList(),
        )
    } else {
        overlayForDraw
    }
    val speedKmhLatest by rememberUpdatedState(speedKmh.toDouble())
    val canvasHeightLatest by rememberUpdatedState(canvasSize.height)
    val densityLatest by rememberUpdatedState(density)
    val targetHalfLatest by rememberUpdatedState(
        RoadMatchCanvasProjection.followHalfSpanM(speedKmh.toDouble()),
    )
    val targetHeadingLatest by rememberUpdatedState(
        if (headingUp) {
            displayState.shadow.bearingDeg ?: displayedHeading
        } else {
            0f
        },
    )
    val targetAheadLatest by rememberUpdatedState(
        if (headingUp) RoadMatchCanvasProjection.HEADING_UP_AHEAD_FRACTION else 0f,
    )
    val targetLatLatest by rememberUpdatedState(displayState.shadow.lat)
    val targetLonLatest by rememberUpdatedState(displayState.shadow.lon)
    val shadowVisibleLatest by rememberUpdatedState(displayState.shadow.visible)
    LaunchedEffect(setMode) {
        if (setMode) {
            return@LaunchedEffect
        }
        fun followTarget(): RoadMatchFollowCamera? = if (!shadowVisibleLatest) {
            null
        } else {
            RoadMatchFollowCamera(
                halfHeightM = targetHalfLatest,
                headingDeg = targetHeadingLatest,
                aheadFraction = targetAheadLatest,
                lat = targetLatLatest,
                lon = targetLonLatest,
            )
        }
        var camera: RoadMatchFollowCamera? = null
        var lastNs = 0L
        var chasing = false
        while (isActive) {
            val target = followTarget()
            if (target == null) {
                camera = null
                chasing = false
                snapshotFlow { followTarget() }.first { it != null }
                lastNs = 0L
                continue
            }
            val canvasH = canvasHeightLatest
            val dens = densityLatest
            val speed = speedKmhLatest
            if (!chasing) {
                if (!RoadMatchMapRedraw.followNeedsStep(camera, target, canvasH, dens, speed)) {
                    // Idle: ignore parked GNSS jitter until the pose leaves the hold
                    // or moves by a visible pixel.
                    snapshotFlow { followTarget() }.first { next ->
                        next == null ||
                            RoadMatchMapRedraw.followNeedsStep(
                                camera,
                                next,
                                canvasHeightLatest,
                                densityLatest,
                                speedKmhLatest,
                            )
                    }
                    lastNs = 0L
                    continue
                }
                chasing = true
            } else if (
                !RoadMatchMapRedraw.followNeedsStep(
                    camera,
                    target,
                    canvasH,
                    dens,
                    speed,
                    holdParkedJitter = false,
                )
            ) {
                // Already chasing: finish settling even if speed dropped below 2 km/h.
                chasing = false
                lastNs = 0L
                continue
            }
            val current = camera
            if (current != null) delay(FOLLOW_FRAME_DELAY_MS)
            val next = withFrameNanos { now ->
                val dt = if (lastNs == 0L) {
                    FOLLOW_FRAME_DELAY_MS / 1_000.0
                } else {
                    ((now - lastNs).toDouble() / 1_000_000_000.0).coerceIn(0.0, FOLLOW_MAX_STEP_SEC)
                }
                lastNs = now
                current?.stepTowards(target, dt) ?: target
            }
            camera = next
            displayedHalfHeight = next.halfHeightM
            displayedHeading = next.headingDeg
            displayedAheadFrac = next.aheadFraction
            displayedLat = next.lat
            displayedLon = next.lon
        }
    }
    val viewport = if (setMode) {
        RoadMatchCanvasProjection.viewportAt(
            centerLat = draftLat,
            centerLon = draftLon,
            halfHeightM = halfHeightM,
            aspectRatio = aspect,
            rotationDeg = setRotationDeg,
        )
    } else {
        RoadMatchCanvasProjection.viewport(
            state = displayState,
            aspectRatio = aspect,
            halfHeightM = displayedHalfHeight,
            headingDeg = displayedHeading,
            aheadFraction = displayedAheadFrac,
            followLat = displayedLat,
            followLon = displayedLon,
        )
    }
    SideEffect {
        if (setMode ||
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = heldOverlay,
                next = live,
                halfHeightM = displayedHalfHeight,
                canvasHeightPx = canvasSize.height,
                density = density,
                speedKmh = speedKmh.toDouble(),
            )
        ) {
            heldOverlay = live
        }
        if (setMode || RoadMatchMapRedraw.speedCamNeedsRedraw(heldSpeedCam, nearbyForMap)) {
            heldSpeedCam = nearbyForMap
        }
    }

    fun enterSetMode() {
        val shadow = live.shadow
        if (!shadow.visible) return
        draftLat = shadow.lat
        draftLon = shadow.lon
        draftBearing = shadow.bearingDeg ?: 0f
        halfHeightM = RoadMatchSeedMath.clampSetHalfSpanM(
            viewport?.halfHeightM ?: RoadMatchCanvasProjection.MIN_HALF_SPAN_M,
        )
        setRotationDeg = if (headingUp) displayedHeading else 0f
        pasteFailed = false
        setMode = true
    }

    fun applySetMode() {
        val seed = RoadMatchManualSeed.create(draftLat, draftLon, draftBearing) ?: return
        RoadMatchManualSeedRepository.request(seed)
        setRotationDeg = 0f
        setMode = false
    }

    fun cancelSetMode() {
        setMode = false
        setRotationDeg = 0f
        pasteFailed = false
    }

    fun pasteCoordinatesFromClipboard() {
        val parsed = GeoCoordinateParse.parse(clipboardText(context))
        if (parsed == null) {
            pasteFailGen += 1
            return
        }
        pasteFailed = false
        draftLat = parsed.lat
        draftLon = parsed.lon
        // Align draft course to nearest edge (≤30 m, oneway-aware); else keep ring bearing.
        draftBearing = RoadMatchSeedBearing.snapOrKeep(
            lat = parsed.lat,
            lon = parsed.lon,
            currentBearingDeg = draftBearing,
        )
    }

    DashboardWidgetScaffold(
        onClick = onClick,
        onLongClick = if (setMode) ({}) else onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor,
        cardGesturesEnabled = !setMode,
    ) { availableHeight, resolvedTextColor ->
        Box(modifier = Modifier.fillMaxSize()) {
            val draftLatLatest by rememberUpdatedState(draftLat)
            val draftLonLatest by rememberUpdatedState(draftLon)
            val halfHeightLatest by rememberUpdatedState(halfHeightM)
            val setRotationLatest by rememberUpdatedState(setRotationDeg)
            val gestureModifier = if (setMode) {
                Modifier.pointerInput(setMode) {
                    detectRoadMatchSetGestures(
                        rotationDeg = { setRotationLatest },
                        onHeading = { bearing -> draftBearing = bearing },
                        onPanZoom = { pan, zoom ->
                            val widthPx = size.width.toFloat()
                            val heightPx = size.height.toFloat()
                            val rot = setRotationLatest
                            var span = halfHeightLatest
                            if (zoom != 1f) {
                                span = RoadMatchSeedMath.applyPinchZoom(span, zoom)
                                halfHeightM = span
                            }
                            if (pan.x != 0f || pan.y != 0f) {
                                val vp = RoadMatchCanvasProjection.viewportAt(
                                    centerLat = draftLatLatest,
                                    centerLon = draftLonLatest,
                                    halfHeightM = span,
                                    aspectRatio = widthPx / heightPx.coerceAtLeast(1f),
                                    rotationDeg = rot,
                                )
                                val (eastM, northM) = RoadMatchSeedMath.panToEastNorthM(
                                    panXpx = pan.x,
                                    panYpx = pan.y,
                                    widthPx = widthPx,
                                    heightPx = heightPx,
                                    halfWidthM = vp.halfWidthM,
                                    halfHeightM = vp.halfHeightM,
                                    rotationDeg = rot,
                                )
                                val moved = RoadMatchSeedMath.shiftCenter(
                                    lat = draftLatLatest,
                                    lon = draftLonLatest,
                                    eastM = eastM,
                                    northM = northM,
                                )
                                draftLat = moved.lat
                                draftLon = moved.lon
                            }
                        },
                    )
                }
            } else {
                Modifier
            }
            if (BuildConfig.MAPKIT_ENABLED && mapKitBasemap &&
                viewport != null && canvasSize.height > 0
            ) {
                RoadMatchMapKitBasemap(
                    viewport = viewport,
                    viewHeightPx = canvasSize.height,
                    transparencyPercent = basemapTransparencyPercent,
                    userMapkitApiKey = mapkitApiKey,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (showTitle) 18.dp else 6.dp),
                )
            }
            RoadMatchMapHeldCanvas(
                overlay = displayState,
                viewport = viewport,
                markers = if (setMode) nearbyForMap else heldSpeedCam,
                displayedLat = displayedLat,
                displayedLon = displayedLon,
                setMode = setMode,
                draftBearing = draftBearing,
                setRotationDeg = setRotationDeg,
                resolvedTextColor = resolvedTextColor,
                showTitle = showTitle,
                gestureModifier = gestureModifier,
                onCanvasSize = onCanvasSize,
            )

            if (showTitle) {
                val titleStyle = calculateResponsiveTextStyle(
                    containerHeight = availableHeight,
                    textType = TextType.TITLE,
                    forWidgetTitle = true,
                ).copy(fontWeight = FontWeight.SemiBold)
                Text(
                    text = title,
                    color = resolvedTextColor,
                    style = titleStyle,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            if (!displayState.shadow.visible) {
                val noDataStyle = calculateResponsiveTextStyle(
                    containerHeight = availableHeight,
                    textType = TextType.UNIT,
                )
                Text(
                    text = noData,
                    color = resolvedTextColor.copy(alpha = 0.72f),
                    style = noDataStyle,
                    maxLines = 2,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(8.dp),
                )
            }
            if (!setMode && displayState.shadow.visible) {
                HeadingUpLatchButton(
                    color = if (headingUp) controls.activeContent else controls.inactiveContent,
                    enabled = canOfferSet,
                    availableHeight = availableHeight,
                    contentDescription = headingUpLabel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    onClick = { onHeadingUpChange(!headingUp) },
                )
            }
            if (canOfferSet && !setMode) {
                SeedActionText(
                    text = setLabel,
                    color = resolvedTextColor,
                    availableHeight = availableHeight,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    onClick = { enterSetMode() },
                )
            } else if (setMode) {
                SeedActionText(
                    text = pasteLabel,
                    color = if (pasteFailed) PASTE_COORDS_ERROR_COLOR else resolvedTextColor,
                    availableHeight = availableHeight,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    onClick = { pasteCoordinatesFromClipboard() },
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SeedActionText(
                        text = cancelLabel,
                        color = resolvedTextColor,
                        availableHeight = availableHeight,
                        onClick = { cancelSetMode() },
                    )
                    SeedActionText(
                        text = applyLabel,
                        color = resolvedTextColor,
                        availableHeight = availableHeight,
                        onClick = { applySetMode() },
                    )
                }
            }
        }
    }
}

@Composable
private fun RoadMatchMapHeldCanvas(
    overlay: RoadMatchOverlayState,
    viewport: RoadMatchCanvasViewport?,
    markers: List<SpeedCamMapMarker>,
    displayedLat: Double,
    displayedLon: Double,
    setMode: Boolean,
    draftBearing: Float,
    setRotationDeg: Float,
    resolvedTextColor: Color,
    showTitle: Boolean,
    gestureModifier: Modifier,
    onCanvasSize: (IntSize) -> Unit,
) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(if (showTitle) 18.dp else 6.dp)
            .onSizeChanged(onCanvasSize)
            .then(gestureModifier),
    ) {
        val vp = viewport ?: return@Canvas
        overlay.neighborEdges.forEach {
            drawOverlayEdge(
                edge = it,
                viewport = vp,
                color = resolvedTextColor.copy(alpha = 0.28f),
                widthPx = 1.5.dp.toPx(),
            )
        }
        val worstRank = overlay.rankedCandidates.maxOfOrNull { it.rank } ?: 1
        overlay.rankedCandidates
            .sortedByDescending { it.rank }
            .forEach { cand ->
                val t = RoadMatchOverlayBuilder.rankStrength(cand.rank, worstRank)
                drawOverlayEdge(
                    edge = cand.edge,
                    viewport = vp,
                    color = lerp(CANDIDATE_WORST_COLOR, CANDIDATE_BEST_COLOR, t),
                    widthPx = (2.2f + 0.6f * t).dp.toPx(),
                )
            }
        overlay.matchedEdge?.let {
            drawOverlayEdge(
                edge = it,
                viewport = vp,
                color = Color(0xFF2180F3),
                widthPx = 3.5.dp.toPx(),
            )
        }
        if (setMode) {
            val minDim = min(size.width, size.height)
            val ringR = RoadMatchSeedMath.headingRingRadiusPx(minDim)
            drawHeadingRing(
                center = Offset(size.width * 0.5f, size.height * 0.5f),
                radiusPx = ringR,
                color = Color(0xFF35C46A),
                bearingDeg = draftBearing,
                rotationDeg = setRotationDeg,
            )
        }
        // Follow: pin the pose to the smoothed follow base so it stays fixed on
        // screen while roads/GNSS (true geo) slide under the chase camera.
        // Set-mode: pose is already the viewport center (draft).
        val poseForDraw = if (setMode || !displayedLat.isFinite() || !displayedLon.isFinite()) {
            overlay.shadow
        } else {
            overlay.shadow.copy(lat = displayedLat, lon = displayedLon)
        }
        drawPoseMarker(
            marker = poseForDraw,
            viewport = vp,
            color = Color(0xFF35C46A),
            radiusPx = 6.dp.toPx(),
        )
        if (overlay.gnss.visible) {
            drawGnssRingMarker(
                marker = overlay.gnss,
                viewport = vp,
                color = Color(0xFFF3A721),
                radiusPx = 7.dp.toPx(),
            )
        }
        markers.forEach { cam ->
            drawSpeedCamCoverage(cam = cam, viewport = vp)
        }
        markers.forEach { cam ->
            val center = toOffset(cam.lat, cam.lon, vp)
            val r = if (cam.isAlertTarget) 5.5.dp.toPx() else 3.5.dp.toPx()
            val color = if (cam.isAlertTarget) {
                Color(0xFFE53935)
            } else {
                Color(0xFFB0BEC5)
            }
            drawCircle(color = Color.Black.copy(alpha = 0.35f), radius = r + 1.5f, center = center)
            drawCircle(color = color, radius = r, center = center)
        }
    }
}

@Composable
private fun HeadingUpLatchButton(
    color: Color,
    enabled: Boolean,
    availableHeight: Dp,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unitStyle = calculateResponsiveTextStyle(
        containerHeight = availableHeight,
        textType = TextType.UNIT,
    )
    val iconScale = normalizeWidgetScale(LocalWidgetIconScale.current)
    val unitDp = with(LocalDensity.current) { unitStyle.fontSize.toDp() }
    val iconDp = headingUpLatchIconDp(unitDp.value, iconScale).dp
    val hitDp = iconDp * HEADING_UP_LATCH_HIT_TO_ICON
    Box(
        modifier = modifier
            .size(hitDp)
            .semantics { this.contentDescription = contentDescription }
            .then(
                if (enabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(iconDp)) {
            val path = Path()
            path.moveTo(size.width * 0.50f, size.height * 0.08f)
            path.lineTo(size.width * 0.92f, size.height * 0.92f)
            path.lineTo(size.width * 0.08f, size.height * 0.92f)
            path.close()
            drawPath(path = path, color = color)
        }
    }
}

@Composable
private fun SeedActionText(
    text: String,
    color: Color,
    availableHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = calculateResponsiveTextStyle(
        containerHeight = availableHeight,
        textType = TextType.UNIT,
    )
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/**
 * F3 set-mode gestures with intent latch: the first pointer-down chooses Heading vs
 * PanZoom, and that choice sticks until all pointers are up — even if the finger
 * later crosses the heading ring boundary.
 */
private suspend fun PointerInputScope.detectRoadMatchSetGestures(
    rotationDeg: () -> Float,
    onHeading: (bearingDeg: Float) -> Unit,
    onPanZoom: (pan: Offset, zoom: Float) -> Unit,
) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val widthPx = size.width.toFloat()
        val heightPx = size.height.toFloat()
        if (widthPx <= 0f || heightPx <= 0f) return@awaitEachGesture
        val minDim = min(widthPx, heightPx)
        val dx0 = down.position.x - widthPx * 0.5f
        val dy0 = down.position.y - heightPx * 0.5f
        val kind = RoadMatchSeedMath.resolveSetGestureKind(dx0, dy0, minDim)

        var pastTouchSlop = false
        var pan = Offset.Zero
        var zoom = 1f
        do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            if (canceled) break

            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()
            val centroidSize = event.calculateCentroidSize(useCurrent = false)

            if (!pastTouchSlop) {
                zoom *= zoomChange
                pan += panChange
                val zoomMotion = abs(1f - zoom) * centroidSize
                val panMotion = pan.getDistance()
                if (zoomMotion > touchSlop || panMotion > touchSlop) {
                    pastTouchSlop = true
                    // Spend accumulated slop so the first reported delta is relative
                    // to the threshold, matching detectTransformGestures.
                    if (panMotion > 0f) {
                        val capped = pan - (pan / panMotion) * touchSlop
                        pan = capped
                    }
                    if (kind == RoadMatchSetGestureKind.Heading) {
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            val dx = centroid.x - widthPx * 0.5f
                            val dy = centroid.y - heightPx * 0.5f
                            if (RoadMatchSeedMath.isUsableBearingPointer(dx, dy)) {
                                onHeading(
                                    RoadMatchSeedMath.bearingFromCanvasDelta(
                                        dx,
                                        dy,
                                        rotationDeg(),
                                    ),
                                )
                            }
                        }
                    } else {
                        onPanZoom(pan, zoom)
                    }
                    event.changes.forEach { change ->
                        if (change.positionChanged()) change.consume()
                    }
                    pan = Offset.Zero
                    zoom = 1f
                }
            } else {
                when (kind) {
                    RoadMatchSetGestureKind.Heading -> {
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            val dx = centroid.x - widthPx * 0.5f
                            val dy = centroid.y - heightPx * 0.5f
                            if (RoadMatchSeedMath.isUsableBearingPointer(dx, dy)) {
                                onHeading(
                                    RoadMatchSeedMath.bearingFromCanvasDelta(
                                        dx,
                                        dy,
                                        rotationDeg(),
                                    ),
                                )
                            }
                        }
                    }
                    RoadMatchSetGestureKind.PanZoom -> {
                        if (panChange != Offset.Zero || zoomChange != 1f) {
                            onPanZoom(panChange, zoomChange)
                        }
                    }
                }
                event.changes.forEach { change ->
                    if (change.positionChanged()) change.consume()
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

private val SPEED_CAM_BEAM_PRIMARY = Color(0xFFE53935)
private val SPEED_CAM_BEAM_OPPOSITE = Color(0xFF5C6BC0)
private val SPEED_CAM_BEAM_ALL = Color(0xFFAB47BC)

private fun DrawScope.drawSpeedCamCoverage(
    cam: SpeedCamMapMarker,
    viewport: RoadMatchCanvasViewport,
) {
    val beams = SpeedCamMapCoverage.beamsFor(
        lat = cam.lat,
        lon = cam.lon,
        dirType = cam.dirType,
        directionDeg = cam.directionDeg,
    )
    for (beam in beams) {
        val fill = when (beam.kind) {
            SpeedCamMapCoverage.BeamKind.PRIMARY -> SPEED_CAM_BEAM_PRIMARY.copy(alpha = 0.34f)
            SpeedCamMapCoverage.BeamKind.OPPOSITE -> SPEED_CAM_BEAM_OPPOSITE.copy(alpha = 0.34f)
            SpeedCamMapCoverage.BeamKind.ALL -> SPEED_CAM_BEAM_ALL.copy(alpha = 0.28f)
        }
        when (beam.kind) {
            SpeedCamMapCoverage.BeamKind.ALL -> {
                val center = beam.points.firstOrNull() ?: continue
                val c = toOffset(center.lat, center.lon, viewport)
                val edge = RoadMatchLeashMath.destination(
                    center.lat,
                    center.lon,
                    0f,
                    beam.radiusM,
                )
                val edgePx = toOffset(edge.first, edge.second, viewport)
                val radiusPx = (edgePx - c).getDistance().coerceAtLeast(4f)
                drawCircle(color = fill, radius = radiusPx, center = c)
            }
            else -> {
                if (beam.points.size < 3) continue
                val path = Path()
                beam.points.forEachIndexed { index, point ->
                    val p = toOffset(point.lat, point.lon, viewport)
                    if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                path.close()
                drawPath(path = path, color = fill)
            }
        }
    }
}

private fun DrawScope.toOffset(
    lat: Double,
    lon: Double,
    viewport: RoadMatchCanvasViewport,
): Offset {
    val p = viewport.project(lat, lon)
    return Offset(p.x * size.width, p.y * size.height)
}

private fun DrawScope.drawOverlayEdge(
    edge: OverlayEdgePolyline,
    viewport: RoadMatchCanvasViewport,
    color: Color,
    widthPx: Float,
) {
    if (edge.points.size < 2) return
    val path = Path()
    edge.points.forEachIndexed { index, point ->
        val p = toOffset(point.lat, point.lon, viewport)
        if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = widthPx, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPoseMarker(
    marker: OverlayPoseMarker,
    viewport: RoadMatchCanvasViewport,
    color: Color,
    radiusPx: Float,
) {
    if (!marker.visible) return
    val center = toOffset(marker.lat, marker.lon, viewport)
    drawCircle(color = Color.Black.copy(alpha = 0.34f), radius = radiusPx + 2f, center = center)
    drawCircle(color = color, radius = radiusPx, center = center)
    drawHeadingTick(
        center = center,
        screenBearingDeg = marker.bearingDeg?.let { viewport.screenBearingDeg(it) },
        color = color,
        radiusPx = radiusPx,
    )
}

/** Hollow ring so GNSS stays readable when it sits on the green shadow. */
private fun DrawScope.drawGnssRingMarker(
    marker: OverlayPoseMarker,
    viewport: RoadMatchCanvasViewport,
    color: Color,
    radiusPx: Float,
) {
    if (!marker.visible) return
    val center = toOffset(marker.lat, marker.lon, viewport)
    val stroke = (radiusPx * 0.35f).coerceAtLeast(2.5f)
    drawCircle(
        color = Color.Black.copy(alpha = 0.40f),
        radius = radiusPx + 1.5f,
        center = center,
        style = Stroke(width = stroke + 1.5f),
    )
    drawCircle(
        color = color,
        radius = radiusPx,
        center = center,
        style = Stroke(width = stroke),
    )
    drawHeadingTick(
        center = center,
        screenBearingDeg = marker.bearingDeg?.let { viewport.screenBearingDeg(it) },
        color = color,
        radiusPx = radiusPx,
    )
}

private fun DrawScope.drawHeadingRing(
    center: Offset,
    radiusPx: Float,
    color: Color,
    bearingDeg: Float,
    rotationDeg: Float = 0f,
) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.28f),
        radius = radiusPx,
        center = center,
        style = Stroke(width = 5.5f),
    )
    drawCircle(
        color = color.copy(alpha = 0.88f),
        radius = radiusPx,
        center = center,
        style = Stroke(width = 3.5f),
    )
    val (dx, dy) = RoadMatchSeedMath.headingRingTickOffset(bearingDeg, radiusPx, rotationDeg)
    val onRing = Offset(center.x + dx, center.y + dy)
    val innerR = (radiusPx - 11f).coerceAtLeast(radiusPx * 0.72f)
    val outerR = radiusPx + 13f
    val (idx, idy) = RoadMatchSeedMath.headingRingTickOffset(bearingDeg, innerR, rotationDeg)
    val (odx, ody) = RoadMatchSeedMath.headingRingTickOffset(bearingDeg, outerR, rotationDeg)
    drawLine(
        color = Color.Black.copy(alpha = 0.35f),
        start = Offset(center.x + idx, center.y + idy),
        end = Offset(center.x + odx, center.y + ody),
        strokeWidth = 8.5f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(center.x + idx, center.y + idy),
        end = Offset(center.x + odx, center.y + ody),
        strokeWidth = 5.5f,
        cap = StrokeCap.Round,
    )
    drawCircle(color = color, radius = 5.5f, center = onRing)
}

private fun clipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context).toString()
}

private fun DrawScope.drawHeadingTick(
    center: Offset,
    screenBearingDeg: Float?,
    color: Color,
    radiusPx: Float,
) {
    val bearing = screenBearingDeg ?: return
    val angle = Math.toRadians(bearing.toDouble())
    val length = radiusPx * HEADING_LINE_LENGTH_RADII
    val tip = Offset(
        x = center.x + (sin(angle) * length).toFloat(),
        y = center.y - (cos(angle) * length).toFloat(),
    )
    drawLine(
        color = color,
        start = center,
        end = tip,
        strokeWidth = (radiusPx * HEADING_LINE_STROKE_RADII).coerceAtLeast(3.5f),
        cap = StrokeCap.Round,
    )
}
