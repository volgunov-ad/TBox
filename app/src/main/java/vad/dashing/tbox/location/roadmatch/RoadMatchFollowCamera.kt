package vad.dashing.tbox.location.roadmatch

import kotlin.math.abs

/** Smoothed chase camera of the road-match map tile. */
data class RoadMatchFollowCamera(
    val halfHeightM: Double,
    val headingDeg: Float,
    val aheadFraction: Float,
    val lat: Double,
    val lon: Double,
) {
    /**
     * One smoothing step towards [target]. Once the difference is too small to see, returns
     * [target] itself, so the caller can stop its frame loop until the target changes.
     */
    fun stepTowards(target: RoadMatchFollowCamera, dtSec: Double): RoadMatchFollowCamera {
        val zoomT = RoadMatchCanvasProjection.followBlendT(dtSec, RoadMatchCanvasProjection.FOLLOW_ZOOM_TAU_SEC)
        val headT = RoadMatchCanvasProjection.followBlendT(dtSec, RoadMatchCanvasProjection.FOLLOW_HEADING_TAU_SEC)
        val posT = RoadMatchCanvasProjection.followBlendT(dtSec, RoadMatchCanvasProjection.FOLLOW_POS_TAU_SEC)
        val jumpM = RoadMatchCanvasProjection.approxDistanceM(lat, lon, target.lat, target.lon)
        val position = if (jumpM >= RoadMatchCanvasProjection.FOLLOW_POS_SNAP_M) {
            OverlayLatLon(target.lat, target.lon)
        } else {
            RoadMatchCanvasProjection.lerpLatLon(lat, lon, target.lat, target.lon, posT.toDouble())
        }
        val next = RoadMatchFollowCamera(
            halfHeightM = RoadMatchCanvasProjection.lerpSpan(halfHeightM, target.halfHeightM, zoomT.toDouble()),
            headingDeg = RoadMatchCanvasProjection.lerpHeadingDeg(headingDeg, target.headingDeg, headT),
            aheadFraction = aheadFraction + (target.aheadFraction - aheadFraction) * headT,
            lat = position.lat,
            lon = position.lon,
        )
        return if (next.isCloseTo(target)) target else next
    }

    private fun isCloseTo(target: RoadMatchFollowCamera): Boolean =
        abs(halfHeightM - target.halfHeightM) < SETTLED_SPAN_M &&
            abs(RoadMatchCanvasProjection.shortestHeadingDeltaDeg(headingDeg, target.headingDeg)) <
            SETTLED_HEADING_DEG &&
            abs(aheadFraction - target.aheadFraction) < SETTLED_AHEAD_FRACTION &&
            RoadMatchCanvasProjection.approxDistanceM(lat, lon, target.lat, target.lon) < SETTLED_POSITION_M

    companion object {
        private const val SETTLED_SPAN_M = 0.5
        private const val SETTLED_HEADING_DEG = 0.3f
        private const val SETTLED_AHEAD_FRACTION = 0.002f
        private const val SETTLED_POSITION_M = 0.15
    }
}
