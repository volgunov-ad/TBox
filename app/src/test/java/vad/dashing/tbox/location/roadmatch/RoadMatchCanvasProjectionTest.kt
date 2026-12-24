package vad.dashing.tbox.location.roadmatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMatchCanvasProjectionTest {

    @Test
    fun followHalfSpan_isMinAtLowSpeedAndMaxOnHighway() {
        assertEquals(
            RoadMatchCanvasProjection.MIN_HALF_SPAN_M,
            RoadMatchCanvasProjection.followHalfSpanM(0.0),
            0.01,
        )
        assertEquals(
            RoadMatchCanvasProjection.MIN_HALF_SPAN_M,
            RoadMatchCanvasProjection.followHalfSpanM(15.0),
            0.01,
        )
        assertEquals(
            RoadMatchCanvasProjection.MAX_HALF_SPAN_M,
            RoadMatchCanvasProjection.followHalfSpanM(120.0),
            0.01,
        )
        assertEquals(
            RoadMatchCanvasProjection.MAX_HALF_SPAN_M,
            RoadMatchCanvasProjection.followHalfSpanM(180.0),
            0.01,
        )
        val mid = RoadMatchCanvasProjection.followHalfSpanM(67.5)
        assertEquals(175.0, mid, 0.5)
    }

    @Test
    fun lerpHeading_takesShortestPathAcrossNorth() {
        val stepped = RoadMatchCanvasProjection.lerpHeadingDeg(350f, 10f, 0.5f)
        assertEquals(0f, stepped, 0.2f)
        assertEquals(10f, RoadMatchCanvasProjection.shortestHeadingDeltaDeg(350f, 0f), 0.01f)
        assertEquals(-10f, RoadMatchCanvasProjection.shortestHeadingDeltaDeg(10f, 0f), 0.01f)
    }

    @Test
    fun headingUp_putsShadowBelowCenterAndAheadAbove() {
        val shadow = OverlayPoseMarker(55.75, 37.61, 90f, visible = true)
        val state = RoadMatchOverlayState(active = true, shadow = shadow)
        val half = 100.0
        val vp = RoadMatchCanvasProjection.viewport(
            state = state,
            aspectRatio = 1f,
            halfHeightM = half,
            headingDeg = 90f,
            aheadFraction = RoadMatchCanvasProjection.HEADING_UP_AHEAD_FRACTION,
        )!!
        val shadowPt = vp.project(shadow.lat, shadow.lon)
        assertEquals(0.5f, shadowPt.x, 0.02f)
        val expectedY = 0.5f + RoadMatchCanvasProjection.HEADING_UP_AHEAD_FRACTION / 2f
        assertEquals(expectedY, shadowPt.y, 0.02f)
        assertTrue(shadowPt.y > 0.5f)

        val ahead = RoadMatchSeedMath.shiftCenter(
            lat = shadow.lat,
            lon = shadow.lon,
            eastM = 40.0,
            northM = 0.0,
        )
        val aheadPt = vp.project(ahead.lat, ahead.lon)
        assertTrue(aheadPt.y < shadowPt.y)
        assertEquals(0.5f, aheadPt.x, 0.04f)
    }

    @Test
    fun headingEast_mapsEastToScreenUp() {
        val shadow = OverlayPoseMarker(55.75, 37.61, 90f, visible = true)
        val state = RoadMatchOverlayState(active = true, shadow = shadow)
        val vp = RoadMatchCanvasProjection.viewport(
            state = state,
            aspectRatio = 1f,
            halfHeightM = 100.0,
            headingDeg = 90f,
            aheadFraction = 0f,
        )!!
        val east = RoadMatchSeedMath.shiftCenter(shadow.lat, shadow.lon, eastM = 30.0, northM = 0.0)
        val eastPt = vp.project(east.lat, east.lon)
        val north = RoadMatchSeedMath.shiftCenter(shadow.lat, shadow.lon, eastM = 0.0, northM = 30.0)
        val northPt = vp.project(north.lat, north.lon)
        assertTrue(eastPt.y < 0.5f)
        assertEquals(0.5f, eastPt.x, 0.03f)
        assertTrue(northPt.x < 0.5f)
        assertEquals(0.5f, northPt.y, 0.03f)
    }

    @Test
    fun screenBearing_followsMapRotation() {
        val northUp = RoadMatchCanvasViewport(
            centerLat = 55.75,
            centerLon = 37.61,
            halfWidthM = 100.0,
            halfHeightM = 100.0,
            rotationDeg = 0f,
        )
        assertEquals(90f, northUp.screenBearingDeg(90f), 0.01f)
        assertEquals(0f, northUp.screenBearingDeg(0f), 0.01f)

        val headingEast = northUp.copy(rotationDeg = 90f)
        assertEquals(0f, headingEast.screenBearingDeg(90f), 0.01f)
        assertEquals(270f, headingEast.screenBearingDeg(0f), 0.01f)
        assertEquals(180f, headingEast.screenBearingDeg(270f), 0.01f)

        val headingWest = northUp.copy(rotationDeg = 270f)
        assertEquals(0f, headingWest.screenBearingDeg(270f), 0.01f)
        assertEquals(90f, headingWest.screenBearingDeg(0f), 0.01f)
    }

    @Test
    fun followBlendT_isZeroAtDtZeroAndApproachesOne() {
        assertEquals(0f, RoadMatchCanvasProjection.followBlendT(0.0, 0.4), 0.0f)
        val step = RoadMatchCanvasProjection.followBlendT(0.016, 0.4)
        assertTrue(step in 0.02f..0.08f)
        val longStep = RoadMatchCanvasProjection.followBlendT(2.0, 0.4)
        assertTrue(longStep > 0.95f)
    }

    @Test
    fun lerpLatLon_blendsAlongEastNorthMetres() {
        val fromLat = 55.75
        val fromLon = 37.61
        val target = RoadMatchSeedMath.shiftCenter(fromLat, fromLon, eastM = 40.0, northM = 20.0)
        val mid = RoadMatchCanvasProjection.lerpLatLon(
            fromLat,
            fromLon,
            target.lat,
            target.lon,
            0.5,
        )
        val expected = RoadMatchSeedMath.shiftCenter(fromLat, fromLon, eastM = 20.0, northM = 10.0)
        assertEquals(expected.lat, mid.lat, 1e-7)
        assertEquals(expected.lon, mid.lon, 1e-7)
        assertEquals(
            0.0,
            RoadMatchCanvasProjection.approxDistanceM(fromLat, fromLon, fromLat, fromLon),
            0.01,
        )
        assertTrue(
            RoadMatchCanvasProjection.approxDistanceM(
                fromLat,
                fromLon,
                target.lat,
                target.lon,
            ) in 40.0..50.0,
        )
    }

    @Test
    fun viewport_followLatLon_overridesShadowBase() {
        val shadow = OverlayPoseMarker(55.75, 37.61, 0f, visible = true)
        val state = RoadMatchOverlayState(active = true, shadow = shadow)
        val follow = RoadMatchSeedMath.shiftCenter(shadow.lat, shadow.lon, eastM = 0.0, northM = 50.0)
        val vp = RoadMatchCanvasProjection.viewport(
            state = state,
            aspectRatio = 1f,
            halfHeightM = 100.0,
            headingDeg = 0f,
            aheadFraction = 0f,
            followLat = follow.lat,
            followLon = follow.lon,
        )!!
        assertEquals(follow.lat, vp.centerLat, 1e-9)
        assertEquals(follow.lon, vp.centerLon, 1e-9)
        val shadowPt = vp.project(shadow.lat, shadow.lon)
        assertTrue(shadowPt.y > 0.5f)
    }

    @Test
    fun followBase_staysAtFixedScreenSpotWhileTrueShadowLeads() {
        // Screen-locked pose: draw at follow base; true geo shadow leads ahead on the map.
        val trueShadow = OverlayPoseMarker(55.75, 37.61, 0f, visible = true)
        val state = RoadMatchOverlayState(active = true, shadow = trueShadow)
        val follow = RoadMatchSeedMath.shiftCenter(
            trueShadow.lat,
            trueShadow.lon,
            eastM = 0.0,
            northM = -30.0,
        )
        val half = 100.0
        val ahead = RoadMatchCanvasProjection.HEADING_UP_AHEAD_FRACTION
        val vp = RoadMatchCanvasProjection.viewport(
            state = state,
            aspectRatio = 1f,
            halfHeightM = half,
            headingDeg = 0f,
            aheadFraction = ahead,
            followLat = follow.lat,
            followLon = follow.lon,
        )!!
        val locked = vp.project(follow.lat, follow.lon)
        assertEquals(0.5f, locked.x, 0.02f)
        assertEquals(0.5f + ahead / 2f, locked.y, 0.02f)
        val truePt = vp.project(trueShadow.lat, trueShadow.lon)
        assertTrue(truePt.y < locked.y)
    }

    @Test
    fun overlayNeedsRedraw_skipsParkedPoseNoise() {
        val shadow = OverlayPoseMarker(55.75, 37.61, 90f, visible = true)
        val previous = RoadMatchOverlayState(active = true, shadow = shadow)
        val noisy = previous.copy(
            shadow = shadow.copy(
                lat = shadow.lat + 1.2 / 111_320.0,
                bearingDeg = 91.2f,
            ),
        )
        assertFalse(
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = previous,
                next = noisy,
                halfHeightM = 70.0,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.4,
            ),
        )
        val moved = previous.copy(
            shadow = shadow.copy(lat = shadow.lat + 12.0 / 111_320.0),
        )
        assertTrue(
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = previous,
                next = moved,
                halfHeightM = 70.0,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 40.0,
            ),
        )
        assertTrue(
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = previous,
                next = previous.copy(fallbackReason = "no_edge"),
                halfHeightM = 70.0,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.0,
            ),
        )
    }

    @Test
    fun overlayNeedsRedraw_ignoresCandidateScoreWhenRankAndEdgeStay() {
        val edge = OverlayEdgePolyline(
            edgeId = 42L,
            regionId = "r",
            highwayClass = "residential",
            points = listOf(OverlayLatLon(55.75, 37.61), OverlayLatLon(55.76, 37.62)),
        )
        val previous = RoadMatchOverlayState(
            active = true,
            rankedCandidates = listOf(OverlayRankedCandidate(edge = edge, rank = 1, score = 1.0)),
        )
        val sameDraw = previous.copy(
            rankedCandidates = listOf(OverlayRankedCandidate(edge = edge, rank = 1, score = 1.0001)),
        )
        assertFalse(
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = previous,
                next = sameDraw,
                halfHeightM = 70.0,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 40.0,
            ),
        )
        val rankChanged = previous.copy(
            rankedCandidates = listOf(OverlayRankedCandidate(edge = edge, rank = 2, score = 1.0)),
        )
        assertTrue(
            RoadMatchMapRedraw.overlayNeedsRedraw(
                previous = previous,
                next = rankChanged,
                halfHeightM = 70.0,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 40.0,
            ),
        )
    }
}
