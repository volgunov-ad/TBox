package vad.dashing.tbox.location.roadmatch

import vad.dashing.tbox.speedcam.SpeedCamMapMarker
import kotlin.math.abs
import kotlin.math.sin

/**
 * Decides whether the road-match map tile must chase a new pose or redraw.
 * Sub-pixel GNSS / heading noise is ignored; motion the driver can see still updates.
 */
internal object RoadMatchMapRedraw {
    const val MIN_VISIBLE_PX = 0.75f
    const val PARKED_SPEED_KMH = 2.0
    const val PARKED_HOLD_M = 3.0
    const val PARKED_HOLD_HEADING_DEG = 2.5f
    const val FOLLOW_SETTLED_SPAN_M = 0.5
    const val FOLLOW_SETTLED_HEADING_DEG = 0.3f
    const val FOLLOW_SETTLED_AHEAD = 0.002f
    const val FOLLOW_SETTLED_POSITION_M = 0.15
    /** Matches the on-tile pose marker: 6 dp radius × heading-tick length. */
    const val HEADING_TICK_LENGTH_DP = 6f * 3.6f

    fun isParked(speedKmh: Double): Boolean =
        !speedKmh.isFinite() || speedKmh < PARKED_SPEED_KMH

    fun metresPerPixel(halfHeightM: Double, canvasHeightPx: Int): Double {
        if (canvasHeightPx <= 0 || !halfHeightM.isFinite() || halfHeightM <= 0.0) {
            return Double.NaN
        }
        return (2.0 * halfHeightM) / canvasHeightPx.toDouble()
    }

    fun headingTickPx(density: Float): Float {
        val d = density.takeIf { it.isFinite() && it > 0f } ?: 1f
        return HEADING_TICK_LENGTH_DP * d
    }

    fun followNeedsStep(
        camera: RoadMatchFollowCamera?,
        target: RoadMatchFollowCamera?,
        canvasHeightPx: Int,
        density: Float,
        speedKmh: Double,
        holdParkedJitter: Boolean = true,
    ): Boolean {
        if (target == null) return camera != null
        if (camera == null) return true
        if (abs(camera.halfHeightM - target.halfHeightM) >= FOLLOW_SETTLED_SPAN_M) return true
        if (abs(camera.aheadFraction - target.aheadFraction) >= FOLLOW_SETTLED_AHEAD) return true
        if (headingNeedsRedraw(
                fromDeg = camera.headingDeg,
                toDeg = target.headingDeg,
                tickPx = headingTickPx(density),
                speedKmh = speedKmh,
                holdParkedJitter = holdParkedJitter,
            )
        ) {
            return true
        }
        return positionNeedsRedraw(
            fromLat = camera.lat,
            fromLon = camera.lon,
            toLat = target.lat,
            toLon = target.lon,
            halfHeightM = camera.halfHeightM,
            canvasHeightPx = canvasHeightPx,
            speedKmh = speedKmh,
            holdParkedJitter = holdParkedJitter,
        )
    }

    fun overlayNeedsRedraw(
        previous: RoadMatchOverlayState?,
        next: RoadMatchOverlayState,
        halfHeightM: Double,
        canvasHeightPx: Int,
        density: Float,
        speedKmh: Double,
    ): Boolean {
        if (previous == null) return true
        if (previous.shadow.visible != next.shadow.visible) return true
        if (previous.gnss.visible != next.gnss.visible) return true
        if (previous.fallbackReason != next.fallbackReason) return true
        if (previous.matchedEdge != next.matchedEdge) return true
        if (previous.neighborEdges != next.neighborEdges) return true
        if (!sameDrawnCandidates(previous.rankedCandidates, next.rankedCandidates)) return true
        val tickPx = headingTickPx(density)
        if (poseNeedsRedraw(previous.shadow, next.shadow, halfHeightM, canvasHeightPx, tickPx, speedKmh)) {
            return true
        }
        return poseNeedsRedraw(previous.gnss, next.gnss, halfHeightM, canvasHeightPx, tickPx, speedKmh)
    }

    fun speedCamNeedsRedraw(
        previous: List<SpeedCamMapMarker>,
        next: List<SpeedCamMapMarker>,
    ): Boolean = previous != next

    fun positionNeedsRedraw(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        halfHeightM: Double,
        canvasHeightPx: Int,
        speedKmh: Double,
        holdParkedJitter: Boolean = true,
    ): Boolean {
        if (!fromLat.isFinite() || !fromLon.isFinite()) return toLat.isFinite() && toLon.isFinite()
        if (!toLat.isFinite() || !toLon.isFinite()) return true
        val distM = RoadMatchCanvasProjection.approxDistanceM(fromLat, fromLon, toLat, toLon)
        if (!distM.isFinite()) return true
        if (holdParkedJitter && isParked(speedKmh) && distM < PARKED_HOLD_M) return false
        val mpp = metresPerPixel(halfHeightM, canvasHeightPx)
        if (!mpp.isFinite() || mpp <= 0.0) {
            return distM >= FOLLOW_SETTLED_POSITION_M
        }
        return (distM / mpp) >= MIN_VISIBLE_PX
    }

    fun headingNeedsRedraw(
        fromDeg: Float?,
        toDeg: Float?,
        tickPx: Float,
        speedKmh: Double,
        holdParkedJitter: Boolean = true,
    ): Boolean {
        if (fromDeg == null && toDeg == null) return false
        if (fromDeg == null || toDeg == null) return true
        if (!fromDeg.isFinite() || !toDeg.isFinite()) return fromDeg != toDeg
        val delta = abs(RoadMatchCanvasProjection.shortestHeadingDeltaDeg(fromDeg, toDeg))
        if (holdParkedJitter && isParked(speedKmh) && delta < PARKED_HOLD_HEADING_DEG) return false
        val tipPx = tickPx.coerceAtLeast(1f) * abs(sin(Math.toRadians(delta.toDouble()))).toFloat()
        return tipPx >= MIN_VISIBLE_PX || delta >= FOLLOW_SETTLED_HEADING_DEG
    }

    private fun poseNeedsRedraw(
        previous: OverlayPoseMarker,
        next: OverlayPoseMarker,
        halfHeightM: Double,
        canvasHeightPx: Int,
        tickPx: Float,
        speedKmh: Double,
    ): Boolean {
        if (previous.visible != next.visible) return true
        if (!next.visible) return false
        if (positionNeedsRedraw(
                fromLat = previous.lat,
                fromLon = previous.lon,
                toLat = next.lat,
                toLon = next.lon,
                halfHeightM = halfHeightM,
                canvasHeightPx = canvasHeightPx,
                speedKmh = speedKmh,
            )
        ) {
            return true
        }
        return headingNeedsRedraw(previous.bearingDeg, next.bearingDeg, tickPx, speedKmh)
    }

    /** Score is stored for logs; the tile colours candidates by rank and edge. */
    private fun sameDrawnCandidates(
        previous: List<OverlayRankedCandidate>,
        next: List<OverlayRankedCandidate>,
    ): Boolean {
        if (previous.size != next.size) return false
        for (i in previous.indices) {
            if (previous[i].rank != next[i].rank) return false
            if (previous[i].edge != next[i].edge) return false
        }
        return true
    }
}
