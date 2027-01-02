package vad.dashing.tbox.location.roadmatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMatchFollowCameraTest {

    private val start = RoadMatchFollowCamera(
        halfHeightM = 70.0,
        headingDeg = 350f,
        aheadFraction = 0f,
        lat = 56.3000,
        lon = 44.0000,
    )

    @Test
    fun stepTowards_reachesTargetExactlyInBoundedSteps() {
        val target = RoadMatchFollowCamera(280.0, 20f, 0.22f, 56.3002, 44.0002)
        var camera = start
        var steps = 0
        while (camera != target && steps < 200) {
            camera = camera.stepTowards(target, 0.05)
            steps++
        }
        assertEquals(target, camera)
        // About 3 s at 20 steps per second, then the frame loop can sleep.
        assertTrue("steps=$steps", steps in 2..80)
    }

    @Test
    fun stepTowards_turnsHeadingTheShortWay() {
        val next = start.stepTowards(start.copy(headingDeg = 20f), 0.05)
        assertTrue("heading=${next.headingDeg}", next.headingDeg > 350f || next.headingDeg < 20f)
    }

    @Test
    fun stepTowards_snapsPositionOnLargeJump() {
        val target = start.copy(lat = 56.31, halfHeightM = 280.0)
        val next = start.stepTowards(target, 0.05)
        assertEquals(56.31, next.lat, 0.0)
        assertTrue(next.halfHeightM < 280.0)
    }

    @Test
    fun followNeedsStep_ignoresParkedJitterAndKeepsVisibleMove() {
        val parked = start.copy(halfHeightM = 70.0, headingDeg = 10f)
        val jitter = parked.copy(
            lat = parked.lat + 1.5 / 111_320.0,
            headingDeg = 11.5f,
        )
        assertFalse(
            RoadMatchMapRedraw.followNeedsStep(
                camera = parked,
                target = jitter,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.0,
            ),
        )
        val crawl = parked.copy(lat = parked.lat + 8.0 / 111_320.0)
        assertTrue(
            RoadMatchMapRedraw.followNeedsStep(
                camera = parked,
                target = crawl,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 30.0,
            ),
        )
        assertTrue(
            RoadMatchMapRedraw.followNeedsStep(
                camera = null,
                target = parked,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.0,
            ),
        )
        val lagging = parked.copy(lat = parked.lat + 2.0 / 111_320.0)
        assertFalse(
            RoadMatchMapRedraw.followNeedsStep(
                camera = parked,
                target = lagging,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.0,
            ),
        )
        assertTrue(
            RoadMatchMapRedraw.followNeedsStep(
                camera = parked,
                target = lagging,
                canvasHeightPx = 400,
                density = 2f,
                speedKmh = 0.0,
                holdParkedJitter = false,
            ),
        )
    }
}
