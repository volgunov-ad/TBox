package vad.dashing.tbox.newyear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewYearGreetingSceneTest {
    private val scene = NewYearGreetingScene("С Новым годом!", 2027)

    @Test
    fun caption_appearsBetweenTheFourthAndFifthSecond() {
        assertEquals(0f, NewYearGreetingTimeline.captionAlpha(4_000), 0f)
        assertEquals(0.5f, NewYearGreetingTimeline.captionAlpha(4_500), 0.001f)
        assertEquals(1f, NewYearGreetingTimeline.captionAlpha(5_000), 0f)
        assertEquals(1f, NewYearGreetingTimeline.captionAlpha(7_999), 0f)
    }

    @Test
    fun everythingFadesInTheLastFourHundredMs() {
        assertEquals(1f, NewYearGreetingTimeline.sceneAlpha(7_600), 0f)
        assertEquals(0.5f, NewYearGreetingTimeline.sceneAlpha(7_800), 0.001f)
        assertEquals(0f, NewYearGreetingTimeline.sceneAlpha(8_000), 0f)
    }

    @Test
    fun cues_coverFireworksAndPoppersWithinFiveSeconds() {
        assertEquals(NewYearGreetingSound.entries.toSet(), scene.cues.map { it.sound }.toSet())
        assertTrue(scene.cues.all { it.atMs in 0..5_000L && it.pan in -1f..1f })
        assertEquals(scene.cues.sortedBy { it.atMs }, scene.cues)
    }

    @Test
    fun particles_stayWithinTheHeadUnitBudget() {
        val peak = (0L..NewYearGreetingTimeline.END_MS step 10).maxOf(scene::liveParticles)
        assertTrue("peak $peak", peak in 150..300)
    }
}
